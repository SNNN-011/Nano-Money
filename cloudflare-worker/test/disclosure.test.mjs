import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import vm from 'node:vm';
import {handleMobile} from '../src/mobile.js';

const config = {
  FIREBASE_PROJECT_ID:'nano-money-a44b0',AI_ACCESS_MODE:'public',AI_PRIMARY_PROVIDER:'vikey',
  AI_MODEL:'deepseek/deepseek-v4.1-flash',AI_POLICY_REVISION:'1',
  AI_CLOUD_ENABLED:'false',AI_PRIVACY_APPROVED_POLICY:'',PROVIDER_API_KEY:'secret-marker',
  AI_CONSENT:{},DAILY_QUOTA:{},RATE_LIMIT_PER_DAY:'5',PROVIDER_ATTEMPTS_PER_DAY:'100'
};
const publicPath='/v1/public/ai-policy';
function send(env,path=publicPath,method='GET',policy='') {
  return handleMobile(new Request('https://invalid.test'+path,{method,
    headers:{Authorization:'Bearer fake','X-Nano-AI-Policy':policy}}),env,
    async()=>({sub:'a',email_verified:true,email:'a@example.invalid',firebase:{sign_in_provider:'google.com'}}));
}
test('public GET needs no user session, upstream call or quota and never exposes secrets',async t=>{
  const network=t.mock.method(globalThis,'fetch',()=>assert.fail('network'));
  const res=await handleMobile(new Request('https://invalid.test'+publicPath,{headers:{Origin:'https://catbit.yasin-anr.my.id'}}),config);
  assert.equal(res.status,200);
  assert.equal(res.headers.get('cache-control'),'no-store');
  assert.equal(res.headers.get('access-control-allow-origin'),'https://catbit.yasin-anr.my.id');
  const info=await res.json();
  assert.equal(info.enabled,false);
  assert.equal(info.daily,5);
  assert.equal(info.global,100);
  assert.ok(!JSON.stringify(info).includes('secret-marker'));
  assert.equal((await send(config,publicPath,'POST')).status,405);
  assert.equal((await send({...config,AI_CLOUD_ENABLED:'true'},'/v1/ai-policy')).status,503);
  for(const v of [{AI_MODEL:'bad'},{AI_POLICY_PROFILE:'{'},{AI_POLICY_PROFILE:{}},{AI_PRIMARY_PROVIDER:'other'}]){
    assert.equal((await send({...config,...v})).status,503);
  }
  assert.equal(network.mock.callCount(),0);
});

test('both routes match app and website, policy edits invalidate approval and previous consent',async t=>{
  const network=t.mock.method(globalThis,'fetch',()=>assert.fail('network'));
  for (const env of [config,{...config,AI_PRIMARY_PROVIDER:'deepseek',AI_MODEL:'deepseek-flash'}]){
    const {enabled,privateTest,...info}=await (await send(env)).json();
    assert.equal(enabled,false);
    assert.match(info.policy,/^prod-v4:/);
    assert.match(info.profile.consent,/12 bulan/);
    assert.match(info.profile.consent,/tanpa riwayat/);
    assert.doesNotMatch(info.profile.consent,/90 hari/);
    const active={...env,AI_CLOUD_ENABLED:'true',AI_PRIVACY_APPROVED_POLICY:info.policy};
    assert.equal((await (await send(active)).json()).enabled,true);
    const app=await send(active,'/v1/ai-policy');
    const body=await app.text();
    assert.ok(Buffer.byteLength(body)<2048);
    assert.deepEqual(JSON.parse(body),info);
    assert.equal((await handleMobile(new Request('https://invalid.test/v1/ai-policy'),active)).status,401);
    const updated={...active,AI_POLICY_PROFILE:JSON.stringify({...info.profile,provider:info.provider,
      model:info.model,revision:'1',retention:'Revisi khusus uji',extra:'ignored'})};
    const next=await (await send(updated)).json();
    assert.equal(next.enabled,false);
    assert.notEqual(next.policy,info.policy);
    assert.equal(next.profile.extra,undefined);
    const reviewed={...updated,AI_PRIVACY_APPROVED_POLICY:next.policy};
    for(const alias of ['nano-chat','nano-receipt']){
      assert.equal((await send(reviewed,'/v1beta/models/'+alias+':generateContent','POST',info.policy)).status,409);
    }
    assert.equal((await send({...reviewed,AI_MODEL:info.model+'-new'})).status,503);
  }
  assert.equal(network.mock.callCount(),0);
});

test('site renders only current metadata, handles unavailable or malformed data',async()=>{
  const source=readFileSync(new URL('../../docs/site-config.js',import.meta.url),'utf8');
  const status={},detail={};
  const document={querySelectorAll:q=>q==='[data-ai-status]'?[status]:q==='[data-ai-profile]'?[detail]:[],
    addEventListener(){}};
  let response=await send(config);
  const context=vm.createContext({document,window:{addEventListener(){}},AbortSignal,
    fetch:async(url,opts)=>{
      assert.equal(url,'https://nano-money.yasinhacker135.workers.dev'+publicPath);
      assert.equal(opts.credentials,'omit');return response.clone();
    }});
  vm.runInContext(source,context);
  await context.refreshPolicy();
  assert.match(status.textContent,/nonaktif.*Vikey/);
  assert.match(detail.textContent,/ke Vikey untuk diteruskan ke penyedia model/);
  assert.match(detail.textContent,/tanpa riwayat/);
  const local = JSON.parse(readFileSync(new URL('./fixtures/catbit9.local.json',import.meta.url),'utf8'));
  assert.equal(local.AI_CLOUD_ENABLED,'false');
  assert.equal(local.AI_PRIVACY_APPROVED_POLICY,'');
  const legacy=await (await send({...local,AI_POLICY_REVISION:'consent2',AI_POLICY_PROFILE:undefined})).json();
  legacy.profile.retention='legacy-claim';
  response=Response.json(legacy);
  await context.refreshPolicy();
  assert.match(detail.textContent,/ke Vikey untuk diteruskan/);
  assert.doesNotMatch(detail.textContent,/legacy-claim/);
  for (const mode of ['private','public']) {
    response=await send({...local,AI_ACCESS_MODE:mode});
    const current=await response.clone().json();
    assert.match(current.revision,/^catbit9b_/);
    assert.notEqual(current.policy,legacy.policy);
    assert.deepEqual(current.profile,(await (await send({...local,AI_ACCESS_MODE:mode,AI_POLICY_PROFILE:undefined})).json()).profile);
    await context.refreshPolicy();
    assert.match(detail.textContent,/ke Vikey untuk diteruskan ke penyedia model/);
    assert.match(detail.textContent,/12 bulan/);
    assert.doesNotMatch(detail.textContent,/pelatihan|10 menit|7 hari|30 hari|90 hari|cache|melatih/i);
  }
  const missing=await (await send(config)).json();
  delete missing.profile.consent;
  response=Response.json(missing);
  await context.refreshPolicy();
  assert.match(status.textContent,/belum dapat dipastikan/);
  const privateConfig={...config,AI_ACCESS_MODE:'private',AI_TESTER_SHA256:'a'.repeat(64)};
  const candidate=await (await send(privateConfig)).json();
  response=await send({...privateConfig,AI_CLOUD_ENABLED:'true',AI_PRIVACY_APPROVED_POLICY:candidate.policy});
  await context.refreshPolicy();
  assert.match(status.textContent,/belum dibuka untuk umum/);
  assert.match(detail.textContent,/data buatan/);
  const direct={...config,AI_PRIMARY_PROVIDER:'deepseek',AI_MODEL:'deepseek-flash'};
  const info=await (await send(direct)).json();
  response=await send({...direct,AI_CLOUD_ENABLED:'true',AI_PRIVACY_APPROVED_POLICY:info.policy});
  await context.refreshPolicy();
  assert.match(status.textContent,/Cloud aktif.*DeepSeek langsung/);
  assert.doesNotMatch(detail.textContent,/Vikey/);
  for (response of [Response.json({...info,policy:'wrong'}),new Response('',{status:404}),new Response('invalid')]){
    await context.refreshPolicy();
    assert.match(status.textContent,/belum dapat dipastikan/);
    assert.doesNotMatch(detail.textContent,/DeepSeek|Vikey/);
  }
});
