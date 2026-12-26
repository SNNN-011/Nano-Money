import {test} from 'node:test';
import assert from 'node:assert/strict';
import {AiConsent} from '../src/consent.js';
import {handleMobile} from '../src/mobile.js';
import {productionPolicy} from '../src/disclosure.js';

const user = {sub:'account-one',email_verified:true,email:'private@example.invalid',
  firebase:{sign_in_provider:'google.com'}};

async function fixture(t) {
  const outbound = t.mock.method(globalThis,'fetch',()=>assert.fail('unexpected network'));
  const records = new Map();
  const namespace = {
    idFromName: key=>key,
    get(key) {
      if (!records.has(key)) {
        const storage = {
          transaction: async fn=>fn(storage),
          get:async()=>structuredClone(storage.value),
          put:async(_,v)=>{storage.value=structuredClone(v);},
          delete:async()=>{delete storage.value;},
          setAlarm:async time=>{storage.alarmAt=time;},
          deleteAlarm:async()=>{delete storage.alarmAt;}
        };
        const instance = new AiConsent({storage});
        records.set(key,{storage,instance});
      }
      return {fetch:(url,init)=>records.get(key).instance.fetch(new Request(url,init))};
    }
  };
  const env = {FIREBASE_PROJECT_ID:'nano-money-a44b0',AI_ACCESS_MODE:'public',
    AI_PRIMARY_PROVIDER:'vikey',AI_MODEL:'deepseek/deepseek-v4.1-flash',
    AI_POLICY_REVISION:'proof1',AI_CLOUD_ENABLED:'true',PROVIDER_API_KEY:'fake-key',
    DAILY_QUOTA:{},RATE_LIMIT_PER_DAY:'5',PROVIDER_ATTEMPTS_PER_DAY:'100',AI_CONSENT:namespace};
  const policy = (await productionPolicy(env)).info.policy;
  env.AI_PRIVACY_APPROVED_POLICY = policy;
  const invoke = async (op,options={})=>{
    const path = op.startsWith('nano-') ? 'v1beta/models/'+op+':generateContent' : 'v1/ai-consent/'+op;
    const headers = {Authorization:'Bearer synthetic-token','X-Nano-AI-Policy':options.policy??policy};
    if (options.challenge) headers['X-Catbit-Challenge']=options.challenge;
    const request = new Request('https://test.invalid/'+path,{headers,
      method:options.method??(['status','history'].includes(op)?'GET':'POST'),body:options.body});
    return handleMobile(request,{...env,...options.changes},async()=>options.user??user);
  };
  const grant = async ()=>{
    const {challenge} = await (await invoke('prepare')).json();
    const res = await invoke('grant',{challenge});
    assert.equal(res.status,200);
    assert.equal((await res.json()).policy,policy);
    return challenge;
  };
  t.after(()=>assert.equal(outbound.mock.callCount(),0));
  return {records,env,policy,invoke,grant};
}

test('proof contains only policy and server timing, isolated by verified account',async t=>{
  const {invoke,grant,records,policy} = await fixture(t);
  for (const op of ['status','grant','history','revoke','erase']) {
    assert.equal((await invoke(op,{user:{...user,email_verified:false}})).status,403);
  }
  assert.equal((await invoke('prepare',{body:'{"chat":"private","amount":700,"photo":"private"}'})).status,400);
  assert.equal((await invoke('prepare',{policy:'invalid'})).status,409);
  assert.equal(records.size,0);
  const challenge = await grant();
  assert.equal((await invoke('grant',{challenge})).status,409);
  const data = records.values().next().value.storage.value;
  assert.deepEqual(Object.keys(data.active).sort(),['expiresAt','grantedAt','policy']);
  assert.equal(data.active.policy,policy);
  assert.doesNotMatch(JSON.stringify(data),/account-one|private@|fake-key|synthetic-token|photo|amount|chat/);
  const other = {...user,sub:'other'};
  assert.equal((await (await invoke('status',{user:other})).json()).current,null);
  assert.equal((await (await invoke('status')).json()).active,true);
  assert.equal((await invoke('status',{changes:{AI_CONSENT:null}})).status,503);
});

test('revoke remains available when provider disabled or account no longer on private allowlist',async t=>{
  const {invoke,grant,policy,records} = await fixture(t);
  for (const alias of ['nano-chat','nano-receipt']) {
    assert.equal((await invoke(alias,{body:'{}'})).status,409);
  }
  await grant();
  assert.equal((await invoke('nano-chat',{body:'{}'})).status,400);
  const {challenge}=await (await invoke('prepare')).json();
  const off={AI_CLOUD_ENABLED:'false',PROVIDER_API_KEY:'',AI_ACCESS_MODE:'private',AI_TESTER_SHA256:'different'};
  for (let i=0;i<2;i++) assert.equal((await invoke('revoke',{changes:off})).status,200);
  assert.equal((await invoke('grant',{challenge})).status,409);
  const response = await invoke('history',{changes:off});
  assert.equal(response.status,200);
  const {history,current}=await response.json();
  assert.equal(current,null);
  assert.deepEqual(history,[]);
  assert.equal(records.values().next().value.storage.value,undefined);
  assert.equal(records.values().next().value.storage.alarmAt,undefined);
  assert.equal((await invoke('nano-receipt',{body:'{}'})).status,409);
  assert.equal((await invoke('erase')).status,403);
  const recent={...user,auth_time:Math.floor(Date.now()/1000)};
  assert.equal((await invoke('erase',{user:recent,changes:off})).status,200);
  assert.equal(records.values().next().value.storage.value,undefined);
});

test('expiry uses calendar months and both expiry and revocation clear proof immediately',async t=>{
  let now = Date.UTC(2028,1,29,10);
  t.mock.method(Date,'now',()=>now);
  const {invoke,grant,records}=await fixture(t);
  const {challenge}=await (await invoke('prepare')).json();
  now+=300000;
  assert.equal((await invoke('grant',{challenge})).status,409);
  await grant();
  const {storage,instance}=records.values().next().value;
  assert.equal(storage.alarmAt,Date.UTC(2029,1,28,10,5));
  now=storage.alarmAt;
  await instance.alarm();
  assert.equal(storage.alarmAt,undefined);
  assert.equal(storage.value,undefined);
  await grant();
  await invoke('revoke');
  assert.equal(storage.alarmAt,undefined);
  assert.equal(storage.value,undefined);
});

test('withdrawal during quota processing stops the provider call',async t=>{
  const {invoke,grant,env}=await fixture(t);
  await grant();
  env.DAILY_QUOTA={idFromName:k=>k,get:()=>({fetch:async()=>{
    await invoke('revoke');
    return Response.json({allowed:true,count:1});
  }})};
  const body=JSON.stringify({systemInstruction:{parts:[{text:'JSON only'}]},
    contents:[{role:'user',parts:[{text:'example'}]}]});
  assert.equal((await invoke('nano-chat',{body})).status,409);
});

test('legacy records are purged at first access or alarm even before the old deadline',async t=>{
  const {invoke,records,policy}=await fixture(t);
  await invoke('status');
  const {storage,instance}=records.values().next().value;
  const legacy=policy.replace('prod-v4:','prod-v3:');
  for (const op of ['status','cleanup','revoke','history']) {
    storage.value={active:{policy:legacy,expiresAt:Date.now()+9999999,historyDays:90},
      pending:{policy:legacy,challenge:'old',until:Date.now()+60000},
      history:[{policy:legacy,purgeAt:Date.now()+9999999}]};
    if(op==='cleanup') await instance.alarm();
    else assert.equal((await invoke(op)).status,200);
    assert.equal(storage.value,undefined);
    assert.equal(storage.alarmAt,undefined);
  }
});

test('policy replacement never inherits the grant or keeps an old history',async t=>{
  const {grant,records,policy}=await fixture(t);
  await grant();
  const {storage,instance}=records.values().next().value;
  const next=policy+'a';
  const {challenge}=await instance.update('prepare',next);
  assert.equal(storage.value.active,undefined);
  assert.equal((await instance.update('grant',next,challenge)).active,true);
  assert.deepEqual(Object.keys(storage.value),['active']);
  assert.equal(storage.value.active.policy,next);
  assert.equal((await instance.update('status',next)).active,true);
});
