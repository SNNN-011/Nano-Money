import test from 'node:test';
import assert from 'node:assert/strict';
import worker, { accountLimit } from '../src/worker.js';
import { DailyQuota } from '../src/ratelimit.js';
import { getProviderRoutes, validDeepSeekInput, callProvider } from '../src/providers.js';

const env = {
  FIREBASE_PROJECT_ID: 'nano-money-a44b0', AI_PRIMARY_PROVIDER: 'deepseek', AI_CLOUD_ENABLED: 'true',
  DEEPSEEK_API_KEY: 'mock', GEMINI_API_KEY: 'mock-other', OPENAI_COMPAT_API_KEY: 'mock-compat',
};
const route = { provider: 'deepseek', model: 'deepseek-flash' };
const chat = {
  systemInstruction: { parts: [{ text: 'Return json {"amount":1}' }] },
  contents: [{ role: 'user', parts: [{ text: 'makan 5 ribu' }] }],
};
const receipt = { contents: [{ role: 'user', parts: [
  { text: 'Return JSON {"items":[]}' }, { inlineData: { mimeType: 'image/jpeg', data: '/9j/AA==' } },
] }] };

test('production routes are exclusive, including with old provider keys', () => {
  for (const alias of ['nano-chat', 'nano-receipt']) {
    assert.deepEqual(getProviderRoutes(env, alias), [route]);
    for (const change of [{ DEEPSEEK_API_KEY: '' }, { AI_CLOUD_ENABLED: 'false' }, { AI_PRIMARY_PROVIDER: 'gemini' }]) {
      assert.deepEqual(getProviderRoutes({ ...env, ...change }, alias), []);
    }
  }
  for (const alias of ['gemini-3.1-flash-lite', 'unknown', 'constructor']) {
    assert.deepEqual(getProviderRoutes(env, alias), []);
  }
});

test('staging does not expand recipients when an unused key exists', () => {
  const staging = { FIREBASE_PROJECT_ID: 'project-9e61ee1c-c3c3-4ade-b9e', OPENAI_COMPAT_API_KEY: 'mock' };
  assert.ok(getProviderRoutes(staging, 'nano-receipt').every(r => r.provider === 'gemini'));
});

test('disabled production and clients without new policy never reach provider', async () => {
  const req = new Request('https://test.invalid/v1beta/models/nano-chat:generateContent', { method: 'POST' });
  assert.equal((await worker.fetch(req, { ...env, AI_CLOUD_ENABLED: 'false' })).status, 503);
  assert.equal((await worker.fetch(req, env)).status, 403);
  req.headers.set('X-Nano-AI-Policy', 'deepseek-v1');
  assert.equal((await worker.fetch(req, env)).status, 401);
});

test('only bounded text and inline JPEG receipt shapes are permitted', () => {
  assert.ok(validDeepSeekInput(chat, 'nano-chat'));
  assert.ok(validDeepSeekInput(receipt, 'nano-receipt'));
  assert.equal(validDeepSeekInput(chat, 'nano-receipt'), false);
  assert.equal(validDeepSeekInput(receipt, 'nano-chat'), false);
  const long = structuredClone(chat);
  long.contents[0].parts[0].text = 'a'.repeat(16385);
  assert.equal(validDeepSeekInput(long, 'nano-chat'), false);
  for (const data of ['https://example.test/picture', 'AAAA', '/9j/AAAA'.repeat(700001)]) {
    const invalid = structuredClone(receipt);
    invalid.contents[0].parts[1].inlineData.data = data;
    assert.equal(validDeepSeekInput(invalid, 'nano-receipt'), false);
  }
});

for (const [input, limit] of [[chat, 512], [receipt, 2048]]) {
  test('direct DeepSeek accepts the Android format and bounds output at ' + limit, async t => {
    let calls = 0;
    t.mock.method(globalThis, 'fetch', async (url, init) => {
      calls++;
      assert.equal(url, 'https://api.deepseek.com/chat/completions');
      assert.equal(init.redirect, 'manual');
      assert.equal(init.headers.Authorization, 'Bearer mock');
      const payload = JSON.parse(init.body);
      assert.equal(payload.model, 'deepseek-flash');
      assert.equal(payload.max_tokens, limit);
      assert.equal(payload.thinking.type, 'disabled');
      assert.equal(payload.response_format.type, 'json_object');
      assert.equal(payload.tools, undefined);
      if (limit === 2048) assert.match(payload.messages[0].content[1].image_url.url, /^data:image\/jpeg;base64,/);
      return Response.json({ choices: [{ finish_reason: 'stop', message: { content: '{"amount":5000}', reasoning_content: 'internal' } }] });
    });
    const response = await callProvider(route, { ...input, tools: [{}], max_tokens: 99999 }, 'application/json', env, 'generateContent', 8000);
    assert.equal(calls, 1);
    assert.deepEqual(await response.json(), { candidates: [{ content: { parts: [{ text: '{"amount":5000}' }] } }] });
  });
}

test('blank, truncated and malformed output is rejected', async t => {
  for (const [finish_reason, content] of [['stop', '  '], ['length', '{}'], ['stop', 'invalid'], ['stop', '[]']]) {
    const mock = t.mock.method(globalThis, 'fetch', async () => Response.json({ choices: [{ finish_reason, message: { content } }] }));
    const response = await callProvider(route, chat, 'application/json', env, 'generateContent', 8000);
    assert.equal(response.status, 502);
    mock.mock.restore();
  }
});

test('premium requires activation, a signed plan, a valid future expiry and a configured limit', () => {
  const quota = { RATE_LIMIT_PER_DAY: '10', PREMIUM_RATE_LIMIT_PER_DAY: '30', PREMIUM_QUOTA_ENABLED: 'true' };
  const claims = { nano_plan: 'premium', nano_premium_until: 200 };
  assert.equal(accountLimit(quota, claims, 100), 30);
  assert.equal(accountLimit(quota, claims, 200), 10);
  assert.equal(accountLimit(quota, { nano_plan: 'premium' }, 100), 10);
  assert.equal(accountLimit(quota, { premium: true }, 100), 10);
  assert.equal(accountLimit({ ...quota, PREMIUM_QUOTA_ENABLED: 'false' }, claims, 100), 10);
  assert.equal(accountLimit({ ...quota, PREMIUM_RATE_LIMIT_PER_DAY: '0' }, claims, 100), 10);
  assert.equal(accountLimit({}, claims), 0);
});

test('alarm removes an expired counter without deleting a new UTC day', async () => {
  const data = new Map();
  let alarmTime;
  const tx = {
    get: key => data.get(key), put: (key, value) => data.set(key, value),
    delete: key => data.delete(key), setAlarm: time => { alarmTime = time; },
  };
  const quota = new DailyQuota({ storage: { transaction: fn => fn(tx) } });
  await quota.fetch({ json: async () => ({ limit: 10 }) });
  assert.ok(alarmTime > Date.now());
  await quota.alarm();
  assert.equal(data.get('counter').count, 1);
  data.set('counter', { day: '2020-01-01', count: 4 });
  await quota.alarm();
  assert.equal(data.has('counter'), false);
});

test('disabled or mismatched environments cannot forward data', async () => {
  const req = new Request('https://test.invalid/v1beta/models/nano-chat:generateContent', { method: 'POST' });
  for (const settings of [
    { ...env, FIREBASE_PROJECT_ID: 'unknown' },
    { ...env, FIREBASE_PROJECT_ID: 'project-9e61ee1c-c3c3-4ade-b9e' },
    { ...env, FIREBASE_PROJECT_ID: 'project-9e61ee1c-c3c3-4ade-b9e', AI_PRIMARY_PROVIDER: 'gemini', AI_CLOUD_ENABLED: 'false' },
  ]) {
    assert.equal((await worker.fetch(req, settings)).status, 503);
  }
});

test('quota simulation admits ten free calls per account and one hundred globally', async () => {
  const counters = new Map();
  const consume = async (name, limit) => {
    if (!counters.has(name)) {
      const data = new Map();
      const tx = { get: k => data.get(k), put: (k, v) => data.set(k, v), setAlarm: () => {} };
      counters.set(name, new DailyQuota({ storage: { transaction: fn => fn(tx) } }));
    }
    const res = await counters.get(name).fetch({ json: async () => ({ limit }) });
    return (await res.json()).allowed;
  };
  const config = { RATE_LIMIT_PER_DAY: '10', PROVIDER_ATTEMPTS_PER_DAY: '100' };
  let sent = 0;
  for (let i = 0; i < 11; i++) {
    for (let j = 0; j < 11; j++) {
      const admitted = await consume('user:' + i, accountLimit(config, {}));
      assert.equal(admitted, j < 10);
      if (admitted && await consume('provider-attempts', Number(config.PROVIDER_ATTEMPTS_PER_DAY))) sent++;
    }
  }
  assert.equal(sent, 100);
});
