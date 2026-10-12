const fs = require('node:fs');
const path = require('node:path');
const {createHash}=require('node:crypto');
const BRAND_ALIASES = new Map([
  ['苹果','Apple'],['apple','Apple'],['华为','Huawei'],['huawei','Huawei'],
  ['荣耀','Honor'],['honor','Honor'],['红米','Redmi'],['redmi','Redmi'],
  ['小米','Xiaomi'],['xiaomi','Xiaomi'],['一加','OnePlus'],['oneplus','OnePlus'],
  ['真我','Realme'],['realme','Realme'],['vivo','vivo'],['iqoo','iQOO'],['oppo','OPPO'],
]);
const text = value => typeof value === 'string' && value.trim().length > 0;
const knownText = value => text(value) && !['unknown','not_verified','not verified','n/a','na','未知','待核对','待核实','未确认'].includes(value.trim().toLowerCase());
const canonical = value => text(value) ? value.trim().normalize('NFKC').toLowerCase().replace(/\s+/g,' ') : '';
const known = (parent, row, field) => Object.hasOwn(row,field) ? row[field] : parent[field] ?? null;
function brandFor(row) {
  if (text(row.brand)) return BRAND_ALIASES.get(canonical(row.brand)) ?? row.brand.trim();
  const model = canonical(row.model);
  // Resolve only full, known prefixes. A shorthand such as 17pm is deliberately ambiguous.
  for (const [alias, brand] of BRAND_ALIASES) {
    if (model === alias || model.startsWith(alias + ' ')) return brand;
  }
  return null;
}
function normalizeRecord(parent, row) {
  const result = {...row, publisher:parent.source ?? null, brand:brandFor(row)};
  for (const field of ['source_url','method_version','test_date','brightness_nits','network',
    'ambient_temperature_c','sponsorship_status','resolution_refresh_setting']) {
    result[field] = known(parent,row,field);
  }
  // A batch disclosure can supply pending context, never individual commercial approval.
  if (!Object.hasOwn(row,'sponsorship_status') && result.sponsorship_status === 'independent_reviewed') {
    result.sponsorship_status = 'not_verified_per_record';
  }
  result.runtime_minutes = Object.hasOwn(row,'runtime_minutes') ? row.runtime_minutes : row.runtime_minutes_until_shutdown ?? null;
  result.scenario = row.scenario ?? null;
  // An explicit mixed_test_5.0 label identifies that method, not a video-only measurement.
  if (!Object.hasOwn(row,'method_version') && !text(result.method_version) && row.scenario === 'mixed_test_5.0') {
    result.method_version = 'Geekerwan 5.0';
  }
  return result;
}
function validUrl(value) {
  if (!text(value)) return false;
  try { const url = new URL(value); return url.protocol === 'https:' && !url.username && !url.password; }
  catch { return false; }
}
function validDate(value) {
  if (!text(value) || !/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  const time = new Date(value + 'T00:00:00Z');
  return Number.isFinite(time.getTime()) && time.toISOString().slice(0,10) === value;
}
function auditDatasets(datasets) {
  const errors = [], records = [], sourceIds = new Set(), fingerprints = new Set();
  const addError = (code,file,index,field) => errors.push({code,file,index,field});
  for (const {file,data} of datasets) {
    if (!data || !Array.isArray(data.records) || data.records.length === 0) {
      addError('INVALID_DATASET',file,null,'records'); continue;
    }
    data.records.forEach((raw,index) => {
      if (!raw || typeof raw !== 'object' || Array.isArray(raw)) {
        addError('INVALID_RECORD',file,index,'record'); return;
      }
      const row = normalizeRecord(data,raw), errorStart = errors.length, gaps = [], exclusions = [];
      const requireField = (ok,field) => { if (!ok) gaps.push(field); };
      requireField(text(row.publisher),'publisher');
      requireField(text(row.brand) && text(row.model),'device_identity');
      if (['Apple','Huawei'].includes(row.brand)) {
        exclusions.push('outside_APA_scope'); addError('OUT_OF_SCOPE',file,index,'brand');
      }
      for (const field of ['source_url','evidence_url','sample_evidence_url','sponsorship_evidence_url']) {
        if (row[field] != null && !validUrl(row[field])) addError('INVALID_URL',file,index,field);
      }
      requireField(validUrl(row.source_url),'source_url');
      requireField(validUrl(row.evidence_url),'per_record_evidence');
      for (const [field,value] of Object.entries(row)) {
        const numeric = ['runtime_minutes','rated_energy_wh','battery_capacity_mah','brightness_nits',
          'ambient_temperature_c','volume_percent','temperature_tolerance_c'].includes(field) || field.startsWith('remaining_percent_');
        if (!numeric || value == null) continue;
        const positive = ['runtime_minutes','rated_energy_wh','battery_capacity_mah','brightness_nits'].includes(field);
        const percent = field.startsWith('remaining_percent_') || field === 'volume_percent';
        if (typeof value !== 'number' || !Number.isFinite(value) || (positive && value <= 0) ||
          (percent && (value < 0 || value > 100)) || (field === 'temperature_tolerance_c' && value < 0)) {
          addError('INVALID_NUMBER',file,index,field);
        }
      }
      requireField(typeof row.runtime_minutes === 'number' && Number.isFinite(row.runtime_minutes) && row.runtime_minutes > 0,'runtime_minutes');
      for (const field of ['test_date','publication_date']) {
        if (row[field] != null && !validDate(row[field])) addError('INVALID_DATE',file,index,field);
      }
      requireField(validDate(row.test_date),'test_date');
      requireField(text(row.system_version),'system_version');
      requireField(knownText(row.method_version),'method_version');
      requireField(knownText(row.scenario),'scenario');
      requireField(typeof row.brightness_nits === 'number' && row.brightness_nits > 0,'brightness_nits');
      requireField(knownText(row.network),'network');
      requireField(typeof row.ambient_temperature_c === 'number' && Number.isFinite(row.ambient_temperature_c),'ambient_temperature_c');
      requireField(knownText(row.resolution_refresh_setting),'resolution_refresh_setting');
      if (['brand_commissioned','sponsored','advertisement'].includes(row.sponsorship_status)) exclusions.push('commercial_content');
      requireField(row.sponsorship_status === 'independent_reviewed' && validUrl(row.sponsorship_evidence_url),'commercial_review');
      if (row.sample_status === 'article_describes_early_test_version' || (text(row.review_status) && row.review_status.startsWith('excluded_'))) exclusions.push('non_retail_or_excluded');
      requireField(row.sample_status === 'verified_retail' && validUrl(row.sample_evidence_url),'retail_sample_review');
      requireField(row.review_status === 'approved','manual_review');
      if (row.observed_brightness_reduction === true) {
        // Initial nits are not maintained test conditions. Resolve separately rather than guessing.
        gaps.push('brightness_changed_during_test');
      }
      if (raw.id != null) {
        const id = JSON.stringify([row.publisher,raw.id]);
        if (sourceIds.has(id)) addError('DUPLICATE_SOURCE_ID',file,index,'id');
        sourceIds.add(id);
      }
      const fingerprint = JSON.stringify([row.publisher,row.source_url,canonical(row.brand),canonical(row.model),
        row.system_version,row.method_version,row.scenario,row.test_date]);
      if (fingerprints.has(fingerprint)) addError('DUPLICATE_RECORD',file,index,'record');
      fingerprints.add(fingerprint);
      if (typeof raw.comparison_enabled !== 'boolean') addError('INVALID_ENABLEMENT',file,index,'comparison_enabled');
      if (errors.length > errorStart) gaps.push('data_validation');
      const status = exclusions.length ? 'excluded' : gaps.length ? 'pending' : 'ready';
      if (raw.comparison_enabled === true && status !== 'ready') addError('UNSAFE_ENABLEMENT',file,index,'comparison_enabled');
      records.push({file,index,brand:row.brand,model:row.model,publisher:row.publisher,
        source_url:row.source_url,evidence_url:row.evidence_url ?? null,system_version:row.system_version ?? null,
        method_version:row.method_version,scenario:row.scenario,test_date:row.test_date,
        status,comparison_enabled:raw.comparison_enabled === true,gaps,exclusions});
    });
  }
  const gapCounts = {};
  for (const row of records) for (const gap of row.gaps) gapCounts[gap] = (gapCounts[gap] ?? 0) + 1;
  return {schema_version:1, summary:{records:records.length,
    uniqueModels:new Set(records.map(r=>JSON.stringify([canonical(r.brand),canonical(r.model)]))).size,
    ready:records.filter(r=>r.status==='ready').length,pending:records.filter(r=>r.status==='pending').length,
    excluded:records.filter(r=>r.status==='excluded').length,enabled:records.filter(r=>r.comparison_enabled).length,
    gapCounts}, errors, records};
}
function renderMarkdown(result) {
  const cell = value => String(value ?? '未知').replace(/[\r\n|]/g,' ');
  const s = result.summary;
  return '# 续航参考数据核查队列\n\n' +
    `研究记录 ${s.records} 条；独立机型 ${s.uniqueModels} 款；待审 ${s.pending} 条；排除 ${s.excluded} 条；完整审核 ${s.ready} 条；比较开关开启 ${s.enabled} 条。\n\n` +
    '此表由本地元数据生成，不证明来源真实、公正或设备可比。ready 只表示声明字段齐全，仍须人工审阅；不自动开启 App 比较，不将混合测试用于视频、游戏或待机判断。\n\n' +
    '| 机型 | 作者 | 系统 / 方法 | 状态 | 待核对字段 / 排除原因 | 来源 |\n| --- | --- | --- | --- | --- | --- |\n' +
    result.records.map(r=>`| ${cell(r.brand)} ${cell(r.model)} | ${cell(r.publisher)} | ${cell(r.system_version)} / ${cell(r.method_version)} | ${r.status} | ${cell([...r.exclusions,...r.gaps].join(', '))} | ${cell(r.source_url)} |`).join('\n') + '\n';
}
function loadDatasets(dir) {
  return fs.readdirSync(dir).filter(file=>file.endsWith('.json') && file !== 'audit.json').sort()
    .map(file=>({file,data:JSON.parse(fs.readFileSync(path.join(dir,file),'utf8'))}));
}
function buildApprovedCatalog(datasets) {
  const audit=auditDatasets(datasets);
  if(audit.errors.length) throw Error('Invalid research cannot be exported: '+JSON.stringify(audit.errors));
  const records=[];
  for(const {data} of datasets) for(const raw of data.records) {
    if(raw.comparison_enabled!==true) continue;
    const row=normalizeRecord(data,raw);
    const fields=['brand','model','system_version','method_version','scenario','runtime_minutes','publisher','source_url','test_date',
      'brightness_nits','network','ambient_temperature_c','resolution_refresh_setting','sample_status','sponsorship_status',
      'review_status','evidence_url','sample_evidence_url','sponsorship_evidence_url'];
    records.push({...Object.fromEntries(fields.map(k=>[k,row[k]??null])),id:'reference:'+records.length,
      battery_variant:raw.battery_variant ?? (raw.battery_capacity_mah ? raw.battery_capacity_mah+'mAh' : null)});
  }
  const core={schemaVersion:1,researchRecordCount:audit.summary.records,publishers:[...new Set(datasets.map(d=>d.data.source))].sort(),records};
  return {...core,catalogRevision:createHash('sha256').update(JSON.stringify(core)).digest('hex')};
}
function artifactContents(result) {
  return [['audit.json',JSON.stringify(result,null,2)+'\n'],['REVIEW_QUEUE.md',renderMarkdown(result)]];
}
function writeAuditArtifacts(result,dir) {
  if (result.errors.length) throw Error('Invalid audit; previous artifacts preserved');
  for (const [file,content] of artifactContents(result)) fs.writeFileSync(path.join(dir,file),content);
}
function checkAuditArtifacts(result,dir) {
  const errors = [];
  for (const [file,expected] of artifactContents(result)) {
    const name = path.join(dir,file);
    if (!fs.existsSync(name) || fs.readFileSync(name,'utf8').replace(/\r\n/g,'\n') !== expected) {
      errors.push({code:'STALE_AUDIT_ARTIFACT',file});
    }
  }
  return errors;
}
function main() {
  const root = path.resolve(__dirname,'..'), dir = path.join(root,'docs/reference-research');
  const result = auditDatasets(loadDatasets(dir));
  if (process.argv.includes('--write') && !result.errors.length) {
    writeAuditArtifacts(result,dir);
  }
  if (process.argv.includes('--check')) {
    result.errors.push(...checkAuditArtifacts(result,dir));
    if(!result.errors.length) {
      const expected=JSON.stringify(buildApprovedCatalog(loadDatasets(dir)),null,2)+'\n';
      const asset=path.join(root,'app/src/main/assets/approved-battery-reference-v1.json');
      if(!fs.existsSync(asset) || fs.readFileSync(asset,'utf8').replace(/\r\n/g,'\n')!==expected) result.errors.push({code:'STALE_APPROVED_CATALOG'});
    }
  }
  if(process.argv.includes('--export') && !result.errors.length) {
    const asset=path.join(root,'app/src/main/assets/approved-battery-reference-v1.json');
    fs.mkdirSync(path.dirname(asset),{recursive:true});
    const temporary=asset+'.new';
    fs.writeFileSync(temporary,JSON.stringify(buildApprovedCatalog(loadDatasets(dir)),null,2)+'\n');
    fs.renameSync(temporary,asset);
  }
  console.log(JSON.stringify({summary:result.summary,errors:result.errors},null,2));
  if (result.errors.length) process.exitCode = 1;
}
module.exports = {normalizeRecord,auditDatasets,renderMarkdown,loadDatasets,writeAuditArtifacts,checkAuditArtifacts,buildApprovedCatalog};
if (require.main === module) main();
