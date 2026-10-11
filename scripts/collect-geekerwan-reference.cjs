const fs = require('node:fs');
const path = require('node:path');
const {randomUUID} = require('node:crypto');
const {auditDatasets} = require('./reference-audit.cjs');
function saveResearchResult(result, destination) {
  const audit = auditDatasets([{file:path.basename(destination),data:result}]);
  if (audit.errors.length) throw Error('Reference validation failed: ' + JSON.stringify(audit.errors));
  fs.mkdirSync(path.dirname(destination), {recursive:true});
  const temporary = destination + '.tmp-' + randomUUID();
  try {
    fs.writeFileSync(temporary, JSON.stringify(result,null,2)+'\n', {flag:'wx'});
    fs.renameSync(temporary,destination);
  } finally {
    if (fs.existsSync(temporary)) fs.unlinkSync(temporary);
  }
}
async function main() {
  const js = fs.readFileSync('docs/reference-research/raw/socpk-research.js', 'utf8');
  const encoded = js.match(/Wm="data:application\/wasm;base64,([^"]+)"/)[1];
  const module = await WebAssembly.compile(Buffer.from(encoded, 'base64'));
  if (WebAssembly.Module.imports(module).length) throw Error('Unexpected codec imports');
  const { exports: codec } = await WebAssembly.instantiate(module, {});
  const page = JSON.parse(fs.readFileSync('docs/reference-research/raw/socpk-battery-page-research.json', 'utf8'));
  const data = JSON.parse(fs.readFileSync('docs/reference-research/raw/socpk-battery-data-research.json', 'utf8'));
  if (page.dataVersion !== data.dataVersion) throw Error('Version mismatch');
  const lookup = new Map(data.series.map(row => [row.id, row.p]));
  const excludedBrands = new Set(['苹果', '华为']);
  const rows = [];
  for (const row of page.series) {
    if (excludedBrands.has(row.group)) continue;
    const bytes = Buffer.from(lookup.get(row.id), 'base64');
    if (bytes.length > codec.inputCap()) throw Error('Oversized chart value');
    new Uint8Array(codec.memory.buffer, codec.inputPtr(), bytes.length).set(bytes);
    const length = codec.decode(bytes.length);
    if (length !== 1 || bytes[0] === 1) throw Error('Unexpected non-scalar chart value');
    const minutes = new Float64Array(codec.memory.buffer, codec.outputPtr(), length)[0];
    if (!Number.isFinite(minutes) || minutes <= 0) throw Error('Invalid runtime');
    rows.push({id:row.id, brand:row.group, model:row.name, system_version:row.meta.systemVersion,
      runtime_minutes:minutes, rated_energy_wh:row.meta.ratedEnergyWh ?? null,
      evidence_url:row.meta.videoUrl, scenario:'mixed_test_5.0', comparison_enabled:false});
  }
  const result = {source:'极客湾', source_url:'https://socpk.com/chart/battery-life-5-0',
    metadata_url:'https://socpk.com/api/pages/battery-life-5-0',
    chart_data_url:'https://socpk.com/api/pages/battery-life-5-0/data',
    retrieved_at:fs.statSync('docs/reference-research/raw/socpk-battery-page-research.json').mtime.toISOString(),
    normalized_at:new Date().toISOString(), source_data_version:page.dataVersion,
    excluded_brands:[...excludedBrands], exclusion_reason:'outside_current_APA_Android_report_scope',
    test_date:null, brightness_nits:null, network:null, ambient_temperature_c:null,
    sponsorship_status:'not_verified_per_record',
    related_method_video:{url:'https://www.bilibili.com/video/BV1LR336sEFX/',
      publisher_disclosure:'declared_no_ads_and_self_purchased_retail_devices',
      disclosure_evidence_url:'https://www.bilibili.com/list/25876945?bvid=BV1LR336sEFX&oid=116981621589924',
      scope:'that_video_only_not_automatically_all_current_chart_records'},
    status:'research_only_methods_pending', records:rows};
  if (new Set(rows.map(row => row.id)).size !== rows.length) throw Error('Duplicate source ID');
  saveResearchResult(result,'docs/reference-research/geekerwan-5.0-sample.json');
  console.log(JSON.stringify({sourceRecords:page.series.length, savedSamples:rows.length,
    uniqueModels:new Set(rows.map(row=>row.brand+' '+row.model)).size,
    brands:new Set(rows.map(row=>row.brand)).size,
    k60Present:page.series.some(row=>/K60/.test(row.name))}));
}
module.exports = {saveResearchResult};
if (require.main === module) main().catch(error=>{ console.error(error.message); process.exitCode=1; });
