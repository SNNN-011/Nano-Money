// Run from the repository root after the production Wrangler dry-run.
// An optional explicit path allows reusing Wrangler's installed Miniflare offline.
const path = require('node:path');
const localModules = path.resolve('cloudflare-worker/node_modules');
const {Miniflare} = require(process.argv[2] || require.resolve('miniflare', {
  paths: [localModules, path.join(localModules, 'wrangler')]
}));
const fs = require('node:fs');
const assert = require('node:assert/strict');
const config = fs.readFileSync('cloudflare-worker/wrangler.toml','utf8').split('[vars]')[1].split('[')[0];
const bindings = Object.fromEntries([...config.matchAll(/^([A-Z0-9_]+)\s*=\s*"([^"]*)"/gm)].map(m=>[m[1],m[2]]));
assert.equal(bindings.AI_CLOUD_ENABLED,'false');
assert.equal(bindings.AI_PRIMARY_PROVIDER,'deepseek');
assert.equal(bindings.FIREBASE_PROJECT_ID,'nano-money-a44b0');
const account = Number(bindings.RATE_LIMIT_PER_DAY);
const globalLimit = Number(bindings.PROVIDER_ATTEMPTS_PER_DAY);
assert.ok([account,globalLimit].every(v=>Number.isSafeInteger(v) && v>0 && v<=1000),'Use bounded simulation values');
(async()=>{
const mf = new Miniflare({
 host:'127.0.0.1',port:0,modules:true,compatibilityDate:'2024-03-20',
 script: fs.readFileSync('build/worker-preview/production/worker.js','utf8'),
 bindings,
 durableObjects:{DAILY_QUOTA:{className:'DailyQuota',useSQLite:true}},
 durableObjectsPersist:false,
 outboundService:async()=>{throw new Error('External requests disabled for local test')},
});
try{
 const result = await mf.dispatchFetch('http://localhost/v1beta/models/nano-chat:generateContent',{method:'POST'});
 assert.equal(result.status,503);console.log('Worker offline guard OK',result.status);
 const q=await mf.getDurableObjectNamespace('DAILY_QUOTA');
 const consume=async(name,limit)=>{const r=await q.get(q.idFromName(name)).fetch('https://quota.internal/consume',{method:'POST',body:JSON.stringify({limit})});assert.equal(r.status,200);return r.json()};
 for(const [name,limit,count] of [['synthetic-free',account,account+20],['synthetic-global',globalLimit,globalLimit+15],['synthetic-second',account,1]]){
 const outcomes=await Promise.all(Array.from({length:count},()=>consume(name,limit)));
 const wins=outcomes.filter(x=>x.allowed).map(x=>x.count);
 assert.equal(wins.length,Math.min(limit,count));assert.equal(new Set(wins).size,wins.length);
 console.log(name,'accepted',wins.length,'rejected',count-wins.length,'distinct counters',new Set(wins).size);
 }
} finally{await mf.dispose()}
})().catch(e=>{console.error(e.name, String(e.message).slice(0,200));process.exitCode=1})
