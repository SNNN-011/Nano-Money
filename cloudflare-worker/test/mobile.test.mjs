import {productionPolicy} from '../src/disclosure.js';
import {test} from 'node:test';
import assert from 'node:assert/strict';
import {createHash} from 'node:crypto';
import {handleMobile} from '../src/mobile.js';
import {mobileRoute} from '../src/providers.js';
import {readFileSync} from 'node:fs';
const email='synthetic@example.invalid';
const user={sub:'123',email,email_verified:true,firebase:{sign_in_provider:'google.com'}};
// These quota/adapter tests supply a previously granted proof. Ledger tests use the real class.
const granted = {idFromName:k=>k,get:()=>({fetch:async()=>Response.json({active:true,status:200})})};
const env={AI_CONSENT:granted,FIREBASE_PROJECT_ID:'project-9e61ee1c-c3c3-4ade-b9e',AI_PRIMARY_PROVIDER:'vikey',
 AI_MODEL:'deepseek/deepseek-v4.1-flash',AI_POLICY_REVISION:'1',AI_CLOUD_ENABLED:'true',
 VIKEY_API_KEY:'vk-test',DEEPSEEK_API_KEY:'ds-test',GEMINI_API_KEY:'must-not-use',
 TESTER_SHA256:createHash('sha256').update(email).digest('hex'),RATE_LIMIT_PER_DAY:'10',PROVIDER_ATTEMPTS_PER_DAY:'100'};
const text={systemInstruction:{parts:[{text:'JSON only'}]},contents:[{role:'user',parts:[{text:'example'}]}]};
const receipt={contents:[{role:'user',parts:[{text:'JSON only'},{inlineData:{mimeType:'image/jpeg',data:readFileSync(new URL('../src/receipt-synthetic.jpg',import.meta.url)).toString('base64')}}]}]};
function quota() {
 const counts=new Map();
 return {counts,idFromName:k=>k,get:k=>({fetch:async(_,init)=>{
 const {limit}=JSON.parse(init.body);const count=(counts.get(k)||0)+1;
 counts.set(k,count);return Response.json({count,allowed:count<=limit});
 }})};
}
function invoke(config,claims=user,alias='',policy=mobileRoute(env).policy) {
 const req=new Request('https://test.invalid/'+(alias?'v1beta/models/'+alias+':generateContent':'v1/ai-policy'),
 {method:alias?'POST':'GET',headers:{Authorization:'Bearer fake','X-Nano-AI-Policy':policy},
 body:alias?JSON.stringify(alias==='nano-receipt'?receipt:text):undefined});
 return handleMobile(req,config,async(_,p)=>{assert.equal(p,config.FIREBASE_PROJECT_ID);return claims;});
}
test('access is restricted before metadata or AI, config is not a billable call',async t=>{
 const f=t.mock.method(globalThis,'fetch',()=>{throw Error()});
 const q=quota(), c={...env,DAILY_QUOTA:q};
 for(const bad of [null,{...user,email_verified:false},{...user,email:'other'},{...user,firebase:{sign_in_provider:'anonymous'}}]){
   for(const alias of ['','nano-chat'])assert.equal((await invoke(c,bad,alias)).status,bad?403:401);
 }
 const meta=await invoke(c);assert.deepEqual(await meta.json(),mobileRoute(env));
 assert.equal(meta.headers.get('cache-control'),'no-store');
 for(const v of [{AI_CLOUD_ENABLED:'false'},{AI_MODEL:'google/gemini'},{VIKEY_API_KEY:''},{FIREBASE_PROJECT_ID:'nano-money-a44b0'}])
   assert.equal((await invoke({...c,...v})).status,503);
 assert.equal((await invoke(c,user,'gemini-3')).status,400);
 for(const v of [{AI_POLICY_REVISION:'2'},{AI_MODEL:'deepseek/deepseek-v4.1-flash-1017'},{AI_PRIMARY_PROVIDER:'deepseek',AI_MODEL:'deepseek-flash'}])
   assert.equal((await invoke({...c,...v},user,'nano-chat')).status,409);
 assert.equal(q.counts.size,0);assert.equal(f.mock.callCount(),0);
});
test('production needs approved route, shares five requests across tasks, and rejects premium',async t=>{
 const calls=t.mock.method(globalThis,'fetch',async()=>Response.json({choices:[{finish_reason:'stop',message:{content:'{"amount":17}'}}]}));
 const c={...env,FIREBASE_PROJECT_ID:'nano-money-a44b0',AI_ACCESS_MODE:'public',PROVIDER_API_KEY:'production-test-key',RATE_LIMIT_PER_DAY:'5',
   PROVIDER_ATTEMPTS_PER_DAY:'6',DAILY_QUOTA:quota(),PREMIUM_QUOTA_ENABLED:'true',PREMIUM_RATE_LIMIT_PER_DAY:'20'};
 assert.equal(mobileRoute({...c,PROVIDER_API_KEY:''}),null);
 const route=(await productionPolicy(c)).info;
 const approved={...c,AI_PRIVACY_APPROVED_POLICY:route.policy};
 const account={...user,email:'different@example.invalid',nano_plan:'premium',nano_premium_until:9999999999};
 assert.equal((await invoke(c,account)).status,503);
 assert.equal((await invoke({...approved,AI_CLOUD_ENABLED:'false'},account,'nano-chat',route.policy)).status,503);
 assert.equal((await invoke({...approved,AI_MODEL:'deepseek/deepseek-flash'},account)).status,503);
 assert.equal((await invoke({...approved,DAILY_QUOTA:null},account)).status,503);
 assert.equal((await invoke(approved,{...account,email_verified:false})).status,403);
 const meta=await invoke(approved,account);
 assert.deepEqual(await meta.json(),route);
 assert.match(route.policy,/^prod-v3:vikey:deepseek\/deepseek-v4\.1-flash:1_[a-f0-9]{20}$/);
 assert.equal(meta.headers.get('cache-control'),'no-store');
 assert.equal((await invoke(approved,account,'nano-chat',mobileRoute(env).policy)).status,409);
 assert.equal(c.DAILY_QUOTA.counts.size,0);
 assert.equal(calls.mock.callCount(),0);
 for (const alias of ['nano-chat','nano-receipt','nano-chat','nano-receipt','nano-chat']) {
   assert.equal((await invoke(approved,account,alias,route.policy)).status,200);
 }
 assert.equal((await invoke(approved,account,'nano-receipt',route.policy)).status,429);
 assert.equal((await invoke(approved,{...account,sub:'next'},'nano-chat',route.policy)).status,200);
 assert.equal((await invoke(approved,{...account,sub:'next'},'nano-chat',route.policy)).status,429);
 assert.equal(calls.mock.callCount(),6);
 for (const call of calls.mock.calls) {
   assert.equal(call.arguments[1].headers.Authorization,'Bearer production-test-key');
 }
 const direct={...approved,AI_PRIMARY_PROVIDER:'deepseek',AI_MODEL:'deepseek-flash'};
 assert.equal((await invoke(direct,account)).status,503);
 const directRoute=(await productionPolicy(direct)).info;
 assert.equal((await invoke({...direct,AI_PRIVACY_APPROVED_POLICY:directRoute.policy},account,'nano-chat',route.policy)).status,409);
 assert.equal(calls.mock.callCount(),6);
});

test('both aliases follow current provider and only that provider even on failure',async t=>{
 const calls=[];
 t.mock.method(globalThis,'fetch',async(url,init)=>{
 const body=JSON.parse(init.body);
 calls.push([url,init.headers.Authorization,body.model,init.redirect]);
 return new Response('private',{status:503});
 });
 for(const [c,host,key] of [[env,'api.vikey.ai/v1','vk-test'],[{...env,AI_PRIMARY_PROVIDER:'deepseek',AI_MODEL:'deepseek-flash'},'api.deepseek.com','ds-test']]){
   for(const alias of ['nano-chat','nano-receipt']){
     const res=await invoke({...c,DAILY_QUOTA:quota()},user,alias,mobileRoute(c).policy);
     assert.equal(res.status,502);assert.doesNotMatch(await res.text(),/private/);
     assert.deepEqual(calls.shift(),['https://'+host+'/chat/completions','Bearer '+key,c.AI_MODEL,'manual']);
     assert.equal(calls.length,0);
   }
 }
});
test('account and global limits fail closed, premium requires a verified claim and opt-in',async t=>{
 const f=t.mock.method(globalThis,'fetch',async()=>Response.json({choices:[{finish_reason:'stop',message:{content:'{"amount":17}'}}]}));
 const c={...env,DAILY_QUOTA:quota(),RATE_LIMIT_PER_DAY:'1',PROVIDER_ATTEMPTS_PER_DAY:'2',PREMIUM_RATE_LIMIT_PER_DAY:'5'};
 const send=(changes={},claims=user)=>invoke({...c,...changes},claims,'nano-chat');
 assert.equal((await send({DAILY_QUOTA:null})).status,503);
 assert.equal((await send()).status,200);
 const premium={...user,nano_plan:'premium',nano_premium_until:Math.floor(Date.now()/1000)+1000};
 assert.equal((await send({},premium)).status,429);
 assert.equal((await send({PREMIUM_QUOTA_ENABLED:'true'},premium)).status,200);
 assert.equal((await send({PREMIUM_QUOTA_ENABLED:'true'},premium)).status,429);
 assert.equal(f.mock.callCount(),2);
});

test('private production enforces verified tester for policy and both tasks before quota',async t=>{
 const upstream=t.mock.method(globalThis,'fetch',async()=>Response.json({choices:[{finish_reason:'stop',message:{content:'{"amount":17}'}}]}));
 const q=quota();
 const c={...env,FIREBASE_PROJECT_ID:'nano-money-a44b0',AI_ACCESS_MODE:'private',
   PROVIDER_API_KEY:'fixture',AI_TESTER_SHA256:env.TESTER_SHA256,DAILY_QUOTA:q};
 const {info}=await productionPolicy(c);
 c.AI_PRIVACY_APPROVED_POLICY=info.policy;
 assert.match(info.profile.processing,/data buatan/);
 const pub=await handleMobile(new Request('https://test.invalid/v1/public/ai-policy'),c);
 const exposed=await pub.json();
 assert.equal(exposed.enabled,false);
 assert.equal(exposed.privateTest,true);
 for(const hidden of [email,c.AI_TESTER_SHA256,c.PROVIDER_API_KEY])assert.ok(!JSON.stringify(exposed).includes(hidden));
 for(const task of ['','nano-chat','nano-receipt']){
   for(const overrides of [{email:'other@example.invalid'},{email:undefined},{email_verified:false},{firebase:{sign_in_provider:'password'}}]){
     assert.equal((await invoke(c,{...user,...overrides},task,info.policy)).status,403);
   }
   for(const changes of [{AI_TESTER_SHA256:undefined},{AI_TESTER_SHA256:'bad'},{AI_ACCESS_MODE:'public'},
       {AI_ACCESS_MODE:'typo'},{AI_ACCESS_MODE:undefined},{AI_CLOUD_ENABLED:'false'},{AI_PRIVACY_APPROVED_POLICY:''}]){
     assert.equal((await invoke({...c,...changes},user,task,info.policy)).status,503);
   }
 }
 assert.equal((await invoke(c,user,'nano-chat','previous')).status,409);
 assert.deepEqual(await (await invoke(c,user)).json(),info);
 assert.equal(q.counts.size,0);assert.equal(upstream.mock.callCount(),0);
 for(const task of ['nano-chat','nano-receipt'])assert.equal((await invoke(c,user,task,info.policy)).status,200);
 assert.equal(upstream.mock.callCount(),2);
});
