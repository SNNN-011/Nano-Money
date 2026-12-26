import {test} from 'node:test';
import assert from 'node:assert/strict';
import {readFileSync} from 'node:fs';
import {createHash} from 'node:crypto';
import {runFixture, quotaProbe, TestSlots, measure} from '../src/synthetic.js';
import {DailyQuota} from '../src/ratelimit.js';

const jpeg = readFileSync(new URL('../src/receipt-synthetic.jpg',import.meta.url));
const usage = {prompt_tokens:1000,prompt_cache_hit_tokens:100,prompt_cache_miss_tokens:900,completion_tokens:300};
function namespace(Obj) {
  const objects = new Map();
  return {idFromName:n=>n, get(id) {
    if (!objects.has(id)) {
      let lock = Promise.resolve();
      const db = new Map();
      const storage = { transaction(fn) {
        lock = lock.then(()=>fn({get:k=>db.get(k),put:(k,v)=>db.set(k,v)}));
        return lock;
      }};
      const obj = new Obj({storage});
      objects.set(id,{fetch:(url,init)=>obj.fetch(new Request(url,init))});
    }
    return objects.get(id);
  }};
}
const config = ()=>({DAILY_QUOTA:namespace(DailyQuota), TEST_SLOTS:namespace(TestSlots),
  DEEPSEEK_API_KEY:'do-not-send',VIKEY_API_KEY:'test-key',GEMINI_API_KEY:'unused-test'});
test('synthetic fixture JPEG is the reviewed artifact and usage excludes direct pricing',()=>{
  assert.equal(createHash('sha256').update(jpeg).digest('hex'),'903a71d76605f147861f3d346690792a2a4daA91c98f58518eb7605f730e2013'.toLowerCase());
  assert.deepEqual(measure(usage),{input:1000,hit:100,output:300});
  for(const bad of [null,{}, {...usage,prompt_tokens:0},{...usage,completion_tokens:-1}]) assert.equal(measure(bad),null);
});
test('private synthetic requests are single-use under concurrency, including after daily reset',async t=>{
  const env=config();
  const requests=[];
  t.mock.method(globalThis,'fetch',async (url,init)=>{
    const body=JSON.parse(init.body);
    assert.equal(init.headers.Authorization,"Bearer test-key");
    requests.push({url,body,redirect:init.redirect});
    const content=body.max_tokens===512 ?
      {amount:17000,type:'expense',category:'Transportasi',date:1797224400000,description:'Ojek'} :
      {title:'Kedai Senja',date:'2026-12-14',items:['Nasi Goreng','Es Teh'].map((name,i)=>({name,amount:[18500,6000][i],category:'Makanan',type:'expense'}))};
    return Response.json({usage,choices:[{finish_reason:'stop',message:{content:JSON.stringify(content)}}]});
  });
  assert.deepEqual(await quotaProbe(env.DAILY_QUOTA),{account:true,global:true});
  assert.equal(requests.length,0);
  for (const name of ['chat','receipt']) {
    const out=await Promise.all(Array.from({length:8},()=>runFixture(env,name,jpeg)));
    assert.equal(out.filter(r=>r.status==='already-reserved').length,7);
    const ok=out.find(r=>r.status==='passed');
    assert.equal(ok?.globalCount,name==='chat'?1:2);
    assert.equal(ok?.usage.input,1000);
    assert.doesNotMatch(JSON.stringify(out),/Nasi Goreng|Ojek|test-key|base64/);
  }
  env.DAILY_QUOTA=namespace(DailyQuota);
  assert.equal((await runFixture(env,'chat')).status,'already-reserved');
  assert.equal((await runFixture(env,'receipt',jpeg)).status,'already-reserved');
  assert.equal(requests.length,2);
  for (const {url,redirect,body} of requests) {
    assert.equal(url,'https://api.vikey.ai/v1/chat/completions');
    assert.equal(redirect,'manual');
    assert.equal(body.model,'deepseek/deepseek-v4.1-flash');
    assert.equal(body.thinking.type,'disabled');
    assert.equal(body.response_format.type,'json_object');
  }
  assert.deepEqual(requests.map(r=>r.body.max_tokens),[512,2048]);
  assert.equal(requests[1].body.messages[0].content[1].image_url.url,'data:image/jpeg;base64,'+jpeg.toString('base64'));
});
test('missing key, bad image or quota failure does not spend, timeout and upstream errors never retry',async t=>{
  let sent=0;
  t.mock.method(globalThis,'fetch',async()=>{
    sent++;
    if(sent===1) throw new Error('sensitive');
    return new Response('sensitive',{status:503});
  });
  const env=config();
  for(const [settings,name,photo] of [[{...env,VIKEY_API_KEY:''},'chat'],[env,'receipt',new Uint8Array()],[env,'other'],[{...config(),DAILY_QUOTA:null},'chat']]){
    await runFixture(settings,name,photo);
  }
  assert.equal(sent,0);
  for(const name of ['chat','receipt']){
    const r=await runFixture(env,name,jpeg);
    assert.equal(r.status,name==='chat'?'unconfirmed-no-retry':'rejected');
    assert.doesNotMatch(JSON.stringify(r),/sensitive/);
    assert.equal((await runFixture(env,name,jpeg)).status,'already-reserved');
  }
  assert.equal(sent,2);
});
