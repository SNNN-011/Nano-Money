// Offline smoke test of the production bundle using a temporary SQLite Durable Object.
const fs = require('node:fs');
const assert = require('node:assert/strict');
const {Miniflare} = require(process.argv[2] || 'miniflare');
const script = fs.readFileSync(process.argv[3] || 'build/worker-preview/consent/mobile.js', 'utf8');

async function main() {
  const mf = new Miniflare({
    host:'127.0.0.1', port:0, compatibilityDate:'2024-03-20', modules:true, script,
    durableObjects:{
      DAILY_QUOTA:{className:'DailyQuota',useSQLite:true},
      AI_CONSENT:{className:'AiConsent',useSQLite:true}
    },
    durableObjectsPersist:false,
    outboundService:async()=>{throw Error('No external requests permitted');}
  });
  try {
    const ns = await mf.getDurableObjectNamespace('AI_CONSENT');
    const ledger = ns.get(ns.idFromName('synthetic-local-only'));
    const policy = 'prod-v4:vikey:deepseek/deepseek-v4.1-flash:local';
    const action = async (op,challenge) => {
      const res = await ledger.fetch('https://consent.internal/', {
        method:'POST',body:JSON.stringify({op,policy,challenge})
      });
      assert.equal(res.status,200);
      return res.json();
    };
    const {challenge}=await action('prepare');
    const simultaneous = await Promise.all([action('grant',challenge),action('grant',challenge)]);
    assert.deepEqual(simultaneous.map(x=>x.status).sort(),[200,409]);
    assert.equal((await action('check')).active,true);
    await action('revoke');
    assert.equal((await action('check')).active,false);
    assert.deepEqual((await action('history')).history,[]);
    assert.equal((await action('erase')).erased,true);
    assert.deepEqual((await action('history')).history,[]);
    console.log('SQLite local OK: concurrent grant, replay, revoke, erase');
  } finally {
    await mf.dispose();
  }
}
main().catch(e=>{ console.error(e.message); process.exitCode=1; });
