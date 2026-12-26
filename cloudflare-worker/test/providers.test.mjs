import test from 'node:test';
import assert from 'node:assert/strict';

import {
  callProvider,
  geminiRequestToOpenAI,
  getProviderRoutes,
  openAIResponseToGemini,
} from '../src/providers.js';

test('alias aplikasi default ke Gemini tanpa perlu kunci provider lain', () => {
  const routes = getProviderRoutes({}, 'nano-chat');
  assert.deepEqual(routes[0], { provider: 'gemini', model: 'gemini-3.1-flash-lite' });
  assert.ok(routes.every((route) => route.provider === 'gemini'));
});

test('provider OpenAI-compatible menjadi fallback bila kuncinya ada', () => {
  const routes = getProviderRoutes(
    { OPENAI_COMPAT_API_KEY: 'rahasia', OPENAI_COMPAT_MODEL: 'model-compat' },
    'nano-receipt',
  );
  assert.equal(routes[0].provider, 'gemini');
  assert.deepEqual(routes.at(-1), { provider: 'openai-compatible', model: 'model-compat' });
});

test('AI_PRIMARY_PROVIDER membalik provider utama tanpa mengubah aplikasi', () => {
  const routes = getProviderRoutes(
    { AI_PRIMARY_PROVIDER: 'openai-compatible', OPENAI_COMPAT_API_KEY: 'rahasia' },
    'nano-chat',
  );
  assert.deepEqual(routes[0], { provider: 'openai-compatible', model: 'gpt-4o-mini' });
  assert.equal(routes[1].provider, 'gemini');
});

test('id model Gemini lama tetap dipetakan ke rantai Gemini untuk APK lama', () => {
  const routes = getProviderRoutes({}, 'gemini-3.1-flash-lite');
  assert.deepEqual(
    routes.map((route) => route.model),
    ['gemini-3.1-flash-lite', 'gemma-4-31b-it', 'gemini-3.5-flash-lite'],
  );
  assert.ok(routes.every((route) => route.provider === 'gemini'));
});

test('request Gemini diterjemahkan ke Chat Completions', () => {
  const out = geminiRequestToOpenAI(
    {
      systemInstruction: { parts: [{ text: 'Aturan sistem' }] },
      contents: [{ role: 'user', parts: [{ text: 'beli eskrim 20rb' }] }],
      generationConfig: { temperature: 0.1, responseMimeType: 'application/json' },
    },
    'model-compat',
  );
  assert.equal(out.model, 'model-compat');
  assert.deepEqual(out.messages[0], { role: 'system', content: 'Aturan sistem' });
  assert.deepEqual(out.messages[1], { role: 'user', content: 'beli eskrim 20rb' });
  assert.equal(out.temperature, 0.1);
  assert.deepEqual(out.response_format, { type: 'json_object' });
});

test('gambar inlineData diterjemahkan menjadi image_url data URI', () => {
  const out = geminiRequestToOpenAI(
    {
      contents: [
        {
          role: 'user',
          parts: [
            { text: 'Baca struk ini' },
            { inlineData: { mimeType: 'image/jpeg', data: 'QUJD' } },
          ],
        },
      ],
    },
    'model-vision',
  );
  assert.deepEqual(out.messages[0].content[1], {
    type: 'image_url',
    image_url: { url: 'data:image/jpeg;base64,QUJD' },
  });
});

test('respons OpenAI-compatible dibungkus kembali ke bentuk Gemini', () => {
  assert.deepEqual(
    openAIResponseToGemini({ choices: [{ message: { content: '{"amount":20000}' } }] }),
    { candidates: [{ content: { parts: [{ text: '{"amount":20000}' }] } }] },
  );
  assert.deepEqual(
    openAIResponseToGemini({ choices: [{ message: { content: [{ text: 'a' }, { text: 'b' }] } }] }),
    { candidates: [{ content: { parts: [{ text: 'ab' }] } }] },
  );
});

test('callProvider OpenAI-compatible memakai base URL dan kunci dari env', async () => {
  const originalFetch = globalThis.fetch;
  let seenUrl;
  let seenInit;
  globalThis.fetch = async (url, init) => {
    seenUrl = url;
    seenInit = init;
    return new Response(
      JSON.stringify({ choices: [{ message: { content: '{"amount":1}' } }] }),
      { status: 200, headers: { 'Content-Type': 'application/json' } },
    );
  };
  try {
    const response = await callProvider(
      { provider: 'openai-compatible', model: 'model-compat' },
      { contents: [{ role: 'user', parts: [{ text: 'halo' }] }] },
      'application/json',
      {
        OPENAI_COMPAT_API_KEY: 'kunci-compat',
        OPENAI_COMPAT_BASE_URL: 'https://api.example.test/v1/',
      },
      'generateContent',
      5_000,
    );
    assert.equal(response.ok, true);
    assert.equal(seenUrl, 'https://api.example.test/v1/chat/completions');
    assert.equal(seenInit.headers.Authorization, 'Bearer kunci-compat');
    const body = await response.json();
    assert.equal(body.candidates[0].content.parts[0].text, '{"amount":1}');
  } finally {
    globalThis.fetch = originalFetch;
  }
});

test('callProvider Gemini meneruskan body dan memakai kunci server', async () => {
  const originalFetch = globalThis.fetch;
  let seenRequest;
  globalThis.fetch = async (input) => {
    seenRequest = input;
    return new Response(JSON.stringify({ candidates: [] }), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    });
  };
  try {
    const geminiBody = { contents: [{ role: 'user', parts: [{ text: 'halo' }] }] };
    const response = await callProvider(
      { provider: 'gemini', model: 'gemini-3.1-flash-lite' },
      geminiBody,
      'application/json',
      { GEMINI_API_KEY: 'kunci-server' },
      'generateContent',
      5_000,
    );
    assert.equal(response.ok, true);
    const url = new URL(seenRequest.url);
    assert.equal(url.pathname, '/v1beta/models/gemini-3.1-flash-lite:generateContent');
    assert.equal(url.search, '');
    assert.equal(seenRequest.headers.get('x-goog-api-key'), 'kunci-server');
    assert.deepEqual(await seenRequest.json(), geminiBody);
  } finally {
    globalThis.fetch = originalFetch;
  }
});
