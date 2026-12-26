// Offline integration for the exact Wrangler mobile bundle. Only fake credentials and a local JWKS.
const {Miniflare}=require(process.argv[2]||'miniflare');
const fs=require('node:fs'), crypto=require('node:crypto'), assert=require('node:assert/strict');
const dir='build/worker-preview/mobile/';
const script=fs.readFileSync(dir+'staging-workflow.js','utf8');
const image=script.match(/import receipt from "\.\/([^"]+\.jpg)"/)[1];
const cfg=fs.readFileSync('cloudflare-worker/wrangler.deepseek-staging.toml','utf8');
const bindings=Object.fromEntries([...cfg.matchAll(/^([A-Z0-9_]+) = "([^"]+)"/gm)].map(m=>[m[1],m[2]]));
bindings.VIKEY_API_KEY='dummy';
const email='dummy@example.invalid';
bindings.TESTER_SHA256=crypto.createHash('sha256').update(email).digest('hex');
const {publicKey,privateKey}=crypto.generateKeyPairSync('rsa',{modulusLength:2048});
const jwk={...publicKey.export({format:'jwk'}),kid:'dummy',alg:'RS256',use:'sig'};
const b64=obj=>Buffer.from(JSON.stringify(obj)).toString('base64url');
function fixture(overrides){
 const aud=bindings.FIREBASE_PROJECT_ID, now=Math.floor(Date.now()/1000);
 const data=b64({kid:'dummy',alg:'RS256'})+'.'+b64({sub:'tester',aud,iss:'https://securetoken.google.com/'+aud,iat:now,auth_time:now,exp:now+600,email,email_verified:true,firebase:{sign_in_provider:'google.com'},...overrides});
 return data+'.'+crypto.sign('sha256',Buffer.from(data),privateKey).toString('base64url');
}
let calls=0;
const mf=new Miniflare({host:'127.0.0.1',port:0,compatibilityDate:'2025-10-01',
 modules:[{type:'ESModule',path:dir+'staging-workflow.js',contents:script},{type:'Data',path:dir+image,contents:fs.readFileSync(dir+image)}],
 bindings,durableObjects:{DAILY_QUOTA:{className:'DailyQuota',useSQLite:true},TEST_SLOTS:{className:'TestSlots',useSQLite:true}},
 durableObjectsPersist:false,outboundService:async req=>{
 if(req.url.startsWith('https://www.googleapis.com/service_accounts/'))return Response.json({keys:[jwk]});
 calls++;assert.equal(req.url,'https://api.vikey.ai/v1/chat/completions');
 assert.equal(req.headers.get('authorization'),'Bearer dummy');
 const payload=await req.json();assert.equal(payload.model,bindings.AI_MODEL);
 return Response.json({choices:[{finish_reason:'stop',message:{content:'{"amount":17000}'}}]});
 }});
(async()=>{try{
const request=(token,task,policy)=>{
 const headers={Authorization:'Bearer '+token};
 if(!task)return mf.dispatchFetch('https://test.invalid/v1/ai-policy',{headers});
 const chat=task==='nano-chat';
 const parts=[{text:'JSON example'}];if(!chat)parts.push({inlineData:{mimeType:'image/jpeg',data:fs.readFileSync(dir+image).toString('base64')}});
 const body=JSON.stringify({contents:[{role:'user',parts}],systemInstruction:chat?{parts:[{text:'JSON only'}]}:undefined});
 return mf.dispatchFetch('https://test.invalid/v1beta/models/'+task+':generateContent',{method:'POST',headers:{...headers,'X-Nano-AI-Policy':policy},body});
};
for(const claims of [{aud:'wrong'},{exp:1},{email:'other@example.invalid'},{email_verified:false}])
 assert.ok([401,403].includes((await request(fixture(claims))).status));
const token=fixture({}),meta=await request(token);assert.equal(meta.status,200);
const {policy}=await meta.json();assert.equal(policy,'stage-v1:vikey:deepseek/deepseek-v4.1-flash:1');
assert.equal((await request(token,'nano-chat','gemini-staging-v1')).status,409);
assert.equal(calls,0);
for(const task of ['nano-chat','nano-receipt']){
 const res=await request(token,task,policy);assert.equal(res.status,200);
 assert.equal((await res.json()).candidates[0].content.parts[0].text,'{"amount":17000}');
}
assert.equal(calls,2); console.log('PASS workerd offline: signed test claims, policy, chat, JPEG and SQLite');
}finally{await mf.dispose()}})().catch(e=>{console.error(e);process.exitCode=1});
