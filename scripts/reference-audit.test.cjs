const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const os = require('node:os');
const { auditDatasets, normalizeRecord, loadDatasets, writeAuditArtifacts, checkAuditArtifacts, buildApprovedCatalog } = require('./reference-audit.cjs');
const { saveResearchResult } = require('./collect-geekerwan-reference.cjs');

const approved = () => ({ brand:'vivo', model:'X100', system_version:'OriginOS 4',
  source_url:'https://example.org/test', evidence_url:'https://example.org/record',
  method_version:'mixed-1', scenario:'mixed', test_date:'2026-01-10',
  runtime_minutes:400, brightness_nits:350, network:'Wi-Fi', ambient_temperature_c:25,
  resolution_refresh_setting:'1080p 120Hz', sample_status:'verified_retail',
  sample_evidence_url:'https://example.org/retail', sponsorship_status:'independent_reviewed',
  sponsorship_evidence_url:'https://example.org/disclosure', review_status:'approved',
  comparison_enabled:false });
const audit = (...records) => auditDatasets([{file:'test.json', data:{source:'Publisher', records}}]);

test('checked-in research remains pending, with retail exclusion separate', () => {
  const names = ['geekerwan-5.0-sample.json','xiaobai-historical-candidates.json','android-additions.json'];
  const datasets = names.map(file => ({file, data:JSON.parse(fs.readFileSync(path.join(__dirname,'../docs/reference-research',file),'utf8'))}));
  const result = auditDatasets(datasets);
  assert.equal(result.errors.length,0);
  assert.equal(result.summary.records,70);
  assert.equal(result.summary.ready,0);
  assert.equal(result.summary.enabled,0);
  assert.equal(result.summary.excluded,1);
  assert.equal(result.summary.uniqueModels,70);
});
test('approval alone cannot turn incomplete research into a baseline', () => {
  const record = approved(); delete record.test_date; delete record.network;
  record.publication_date = '2026-01-10'; record.comparison_enabled = true;
  const result = audit(record);
  assert.equal(result.records[0].status,'pending');
  assert.ok(result.records[0].gaps.includes('test_date'));
  assert.ok(result.records[0].gaps.includes('network'));
  assert.ok(result.errors.some(error => error.code === 'UNSAFE_ENABLEMENT'));
});
test('video-wide no-ad claim cannot approve every chart record', () => {
  const record = approved(); record.sponsorship_status = 'not_verified_per_record';
  delete record.sponsorship_evidence_url;
  const result = auditDatasets([{file:'x',data:{source:'P',related_method_video:{publisher_disclosure:'declared_no_ads_and_self_purchased_retail_devices'},records:[record]}}]);
  assert.equal(result.records[0].status,'pending');
  assert.ok(result.records[0].gaps.includes('commercial_review'));
});
test('dataset-level commercial approval cannot become per-device approval', () => {
  const record = approved(); delete record.sponsorship_status; record.comparison_enabled = true;
  const result = auditDatasets([{file:'x',data:{source:'P',sponsorship_status:'independent_reviewed',records:[record]}}]);
  assert.equal(result.records[0].status,'pending');
  assert.ok(result.records[0].gaps.includes('commercial_review'));
  assert.ok(result.errors.some(e=>e.code==='UNSAFE_ENABLEMENT'));
});
test('reviewed mixed test becomes ready only for its recorded scenario; never auto-enabled', () => {
  const result = audit(approved());
  assert.equal(result.records[0].status,'ready');
  assert.equal(result.records[0].scenario,'mixed');
  assert.equal(result.summary.enabled,0);
});
test('Apple Huawei aliases are rejected; Honor remains in scope', () => {
  for (const brand of ['苹果','Apple','APPLE','华为','Huawei','HUAWEI']) {
    const result = audit({...approved(),brand});
    assert.ok(result.errors.some(error => error.code === 'OUT_OF_SCOPE'));
  }
  assert.equal(audit({...approved(),brand:'荣耀'}).errors.length,0);
});
test('missing brand can be resolved from full model prefix without merging variants', () => {
  assert.equal(normalizeRecord({source:'P'},{model:'Redmi K60 Pro'}).brand,'Redmi');
  const result = audit({...approved(),model:'X100 Pro'}, {...approved(),model:'X100 Pro+'});
  assert.equal(result.summary.uniqueModels,2);
  assert.equal(audit({...approved(),brand:undefined,model:'17pm'}).records[0].status,'pending');
});
test('explicit unknown record fields override parent defaults', () => {
  const row = normalizeRecord({source:'P',network:'Wi-Fi',method_version:'3.0'}, {...approved(),network:null,method_version:null});
  assert.equal(row.network,null); assert.equal(row.method_version,null);
});
test('duplicate source IDs and identical evidence rows fail while retests stay distinct', () => {
  assert.ok(audit({...approved(),id:1},{...approved(),id:1,model:'X100 Pro'}).errors.some(e=>e.code==='DUPLICATE_SOURCE_ID'));
  assert.ok(audit(approved(),approved()).errors.some(e=>e.code==='DUPLICATE_RECORD'));
  assert.equal(audit(approved(),{...approved(),system_version:'OriginOS 5'}).errors.length,0);
});
test('numeric corruption, invalid dates and unsafe sources cannot qualify', () => {
  for (const runtime_minutes of [0,-1,Infinity,'400']) {
    assert.ok(audit({...approved(),runtime_minutes}).errors.some(e=>e.code==='INVALID_NUMBER'));
  }
  assert.ok(audit({...approved(),test_date:'2026-02-30'}).errors.some(e=>e.code==='INVALID_DATE'));
  for (const source_url of ['file:///private','javascript:alert(1)','https://user:secret@example.org/x']) {
    assert.ok(audit({...approved(),source_url}).errors.some(e=>e.code==='INVALID_URL'));
  }
  assert.ok(audit({...approved(),remaining_percent_after_3h_mixed:101}).errors.some(e=>e.code==='INVALID_NUMBER'));
});
test('brand commissions and engineering samples stay excluded even with an approval label', () => {
  for (const patch of [{sponsorship_status:'brand_commissioned'},{sample_status:'article_describes_early_test_version'}]) {
    const result = audit({...approved(),...patch,comparison_enabled:true});
    assert.equal(result.records[0].status,'excluded');
    assert.ok(result.errors.some(e=>e.code==='UNSAFE_ENABLEMENT'));
  }
});
test('missing records and malformed enablement fail rather than disappearing silently', () => {
  assert.ok(auditDatasets([{file:'x',data:{source:'P'}}]).errors.some(e=>e.code==='INVALID_DATASET'));
  assert.ok(audit({...approved(),comparison_enabled:'false'}).errors.some(e=>e.code==='INVALID_ENABLEMENT'));
});
test('malformed review status is pending rather than crashing the audit', () => {
  const result = audit({...approved(),review_status:42});
  assert.equal(result.records[0].status,'pending');
});
test('confirmed dimming blocks a baseline even if other review fields are approved', () => {
  const result = audit({...approved(),observed_brightness_reduction:true,comparison_enabled:true});
  assert.equal(result.records[0].status,'pending');
  assert.ok(result.errors.some(e=>e.code==='UNSAFE_ENABLEMENT'));
});
test('new top-level datasets are audited automatically, generated and raw files are not inputs', () => {
  assert.equal(typeof loadDatasets,'function');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(),'apa-reference-test-'));
  try {
    fs.writeFileSync(path.join(dir,'new-brand.json'), JSON.stringify({source:'P',records:[approved()]}));
    fs.writeFileSync(path.join(dir,'audit.json'), '{}');
    fs.mkdirSync(path.join(dir,'raw')); fs.writeFileSync(path.join(dir,'raw','private.json'),'{}');
    assert.deepEqual(loadDatasets(dir).map(d=>d.file),['new-brand.json']);
    fs.writeFileSync(path.join(dir,'broken.json'),'{');
    assert.throws(()=>loadDatasets(dir),SyntaxError);
  } finally { fs.rmSync(dir,{recursive:true,force:true}); }
});
test('collection validation prevents corrupted imports from overwriting saved research', () => {
  assert.equal(typeof saveResearchResult,'function');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(),'apa-reference-test-'));
  const target = path.join(dir,'source.json');
  try {
    fs.writeFileSync(target,'previous verified research\n');
    assert.throws(()=>saveResearchResult({source:'P',records:[{...approved(),runtime_minutes:-4}]},target));
    assert.equal(fs.readFileSync(target,'utf8'),'previous verified research\n');
    saveResearchResult({source:'P',records:[approved()]},target);
    assert.equal(JSON.parse(fs.readFileSync(target,'utf8')).records[0].runtime_minutes,400);
    assert.deepEqual(fs.readdirSync(dir),['source.json']);
  } finally { fs.rmSync(dir,{recursive:true,force:true}); }
});
test('audit failures preserve saved artifacts', () => {
  assert.equal(typeof writeAuditArtifacts,'function');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(),'apa-reference-test-'));
  try {
    fs.writeFileSync(path.join(dir,'audit.json'),'previous audit');
    const bad = audit({...approved(),runtime_minutes:-1});
    assert.throws(()=>writeAuditArtifacts(bad,dir));
    assert.equal(fs.readFileSync(path.join(dir,'audit.json'),'utf8'),'previous audit');
    assert.deepEqual(fs.readdirSync(dir),['audit.json']);
  } finally { fs.rmSync(dir,{recursive:true,force:true}); }
});
test('Windows checkout line endings are accepted while stale contents are rejected', () => {
  assert.equal(typeof checkAuditArtifacts,'function');
  const dir = fs.mkdtempSync(path.join(os.tmpdir(),'apa-reference-test-'));
  try {
    const result = audit(approved()); writeAuditArtifacts(result,dir);
    for (const file of ['audit.json','REVIEW_QUEUE.md']) {
      const name = path.join(dir,file);
      fs.writeFileSync(name,fs.readFileSync(name,'utf8').replace(/\n/g,'\r\n'));
    }
    assert.deepEqual(checkAuditArtifacts(result,dir),[]);
    fs.writeFileSync(path.join(dir,'audit.json'),'{}');
    assert.deepEqual(checkAuditArtifacts(result,dir).map(e=>e.file),['audit.json']);
  } finally { fs.rmSync(dir,{recursive:true,force:true}); }
});
test('product catalog contains only reviewed AND explicitly enabled records', () => {
  assert.equal(typeof buildApprovedCatalog,'function');
  const record=approved();const enabled={...approved(),model:'X100 Pro',comparison_enabled:true};
  const catalog=buildApprovedCatalog([{file:'test.json',data:{source:'P',records:[record,enabled]}}]);
  assert.equal(catalog.researchRecordCount,2);assert.equal(catalog.records.length,1);
  assert.equal(catalog.records[0].model,'X100 Pro');
  assert.equal(catalog.records[0].sponsorship_status,'independent_reviewed');
  assert.equal(catalog.records[0].runtime_minutes,400);
  assert.throws(()=>buildApprovedCatalog([{file:'x',data:{source:'P',records:[{...approved(),brand:'Apple',comparison_enabled:true}]}}]));
});
test('unknown condition labels cannot qualify as usable baseline metadata', () => {
  const result=audit({...approved(),network:'unknown',comparison_enabled:true});
  assert.equal(result.records[0].status,'pending');
  assert.ok(result.errors.some(e=>e.code==='UNSAFE_ENABLEMENT'));
});
