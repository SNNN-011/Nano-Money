// Offline test of the Wrangler dry-run bundle. No request goes to a provider.
const { Miniflare } = require(process.argv[2] || 'miniflare');
const fs = require('node:fs');
const assert = require('node:assert/strict');
const dir = 'build/worker-preview/deepseek-private/';
const script = fs.readFileSync(dir + 'staging-workflow.js','utf8');
const image = script.match(/import receipt from "\.\/([^"]+\.jpg)"/)[1];
const date = fs.readFileSync('cloudflare-worker/wrangler.deepseek-staging.toml','utf8')
  .match(/compatibility_date = "([\d-]+)"/)[1];
const harness = `
import {DeepSeekStaging} from './staging-workflow.js';
export {DailyQuota, TestSlots} from './staging-workflow.js';
export default {async fetch(request, env) {
  const step = { do(name, options, run) {
    if (options.retries.limit !== 0) throw new Error('Unexpected retries');
    return run();
  }};
  const result = await DeepSeekStaging.prototype.run.call({env},
    {payload:{mode:'vikey-pair-v2'}},step);
  return Response.json(result);
}};`;

async function check(redirect) {
  const seen = [];
  const mf = new Miniflare({
    host:'127.0.0.1',port:0,compatibilityDate:date,
    modules:[
      {type:'ESModule',path:dir+'test.js',contents:harness},
      {type:'ESModule',path:dir+'staging-workflow.js',contents:script},
      {type:'Data',path:dir+image,contents:fs.readFileSync(dir+image)},
    ],
    bindings:{VIKEY_API_KEY:'mock-only'},
    durableObjects:{DAILY_QUOTA:{className:'DailyQuota',useSQLite:true},TEST_SLOTS:{className:'TestSlots',useSQLite:true}},
    durableObjectsPersist:false,
    outboundService:async req=>{
      seen.push(req.url);
      assert.equal(req.headers.get('authorization'),'Bearer mock-only');
      if (redirect) return new Response(null,{status:307,headers:{Location:'https://example.invalid/blocked'}});
      const body = await req.json();
      const receipt = body.max_tokens === 2048;
      if (receipt) assert.match(body.messages[0].content[1].image_url.url,/^data:image\/jpeg;base64,\/9j\//);
      const result = receipt ?
        {title:'Kedai Senja',date:'2026-12-14',items:['Nasi Goreng','Es Teh'].map((name,i)=>({name,amount:[18500,6000][i],type:'expense',category:'Makanan'}))} :
        {amount:17000,date:1797224400000,type:'expense',category:'Transportasi',description:'Ojek'};
      return Response.json({usage:{prompt_tokens:50,completion_tokens:10},choices:[{finish_reason:'stop',message:{content:JSON.stringify(result)}}]});
    }
  });
  try {
    const run = async()=> (await mf.dispatchFetch('http://localhost/')).json();
    const result = await run();
    assert.equal(result.chat.status,redirect?'rejected':'passed');
    assert.equal(result.receipt.status,redirect?'not-started':'passed');
    assert.equal((await run()).chat.status,'already-reserved');
    assert.deepEqual(seen,Array(redirect?1:2).fill('https://api.vikey.ai/v1/chat/completions'));
    console.log('Offline workerd',date,redirect?'307 blocked':'chat and JPEG passed','replay blocked');
  } finally {await mf.dispose()}
}
check(false).then(()=>check(true)).catch(e=>{console.error(e);process.exitCode=1});
