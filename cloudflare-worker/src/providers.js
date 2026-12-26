/**
 * Adapter provider AI untuk Worker.
 *
 * Aplikasi Android hanya mengirim alias logis di segmen model path:
 * `/v1beta/models/<alias>:generateContent`, misalnya `nano-chat` dan
 * `nano-receipt`. Nama itu BUKAN model provider tertentu. Di sinilah alias
 * dipetakan ke provider+model tujuan, request aplikasi diterjemahkan ke
 * format provider, dan respons provider diterjemahkan kembali ke bentuk
 * Gemini yang selama ini dibaca aplikasi (`candidates[0].content.parts[0].text`).
 *
 * Produksi hanya menerima DeepSeek langsung setelah persetujuan versi yang sesuai.
 * Jangan memperluas tujuan pemrosesan tanpa disclosure dan persetujuan baru.
 * Modul ini bebas dari runtime Cloudflare supaya bisa diuji dengan
 * `node --test`. `fetch` global dipakai langsung; test boleh men-stub-nya.
 */

const GEMINI_BASE = 'https://generativelanguage.googleapis.com';

/**
 * Rantai Gemini lama untuk APK lama yang masih mengirim id model Gemini
 * langsung. Nama di kiri harus persis sama dengan yang pernah dikirim
 * `AiModelConfig` lama di Android; urutan kanan adalah id asli di Gemini API.
 *
 * Catatan: `gemma-4-26b-it` TIDAK ada di Gemini API (selalu 404). Yang ada
 * `gemma-4-26b-a4b-it`. Salah tulis di sini membuat seluruh request gagal.
 */
const GEMINI_CHAINS = {
  'gemma-4-31b-it': ['gemma-4-31b-it', 'gemini-3.1-flash-lite', 'gemini-3.5-flash-lite'],
  'gemini-3.1-flash-lite': ['gemini-3.1-flash-lite', 'gemma-4-31b-it', 'gemini-3.5-flash-lite'],
  'gemini-3.5-flash-lite': ['gemini-3.5-flash-lite', 'gemini-3.1-flash-lite', 'gemma-4-31b-it'],
};

/** Rantai default Gemini untuk nama yang tidak dikenal (perilaku lama). */
const DEFAULT_GEMINI_CHAIN = ['gemini-3.1-flash-lite', 'gemma-4-31b-it'];

/** Rantai Gemini untuk alias aplikasi saat ini; provider compat ditambahkan bila terkonfigurasi. */
const ALIAS_GEMINI_CHAIN = ['gemini-3.1-flash-lite', 'gemma-4-31b-it', 'gemini-3.5-flash-lite'];

/**
 * Rantai khusus struk (vision). gemma dikeluarkan dari jalur ini karena
 * konsisten timeout pada gambar di log staging; 2.5-flash yang stabil dan
 * cepat ditaruh pertama, flash-lite menjadi fallback.
 */
const RECEIPT_GEMINI_CHAIN = ['gemini-2.5-flash', 'gemini-3.1-flash-lite', 'gemini-3.5-flash-lite'];

const geminiEntry = (model) => ({ provider: 'gemini', model });

/**
 * Satu entri OpenAI-compatible hanya dibuat bila API key tersedia. Tanpa key,
 * melewatkan entri ini lebih baik daripada membakar satu percobaan untuk
 * mendapat 401 yang pasti.
 */
function openAiCompatibleEntry(env) {
  if (!env?.OPENAI_COMPAT_API_KEY) return null;
  return {
    provider: 'openai-compatible',
    model: env.OPENAI_COMPAT_MODEL || 'gpt-4o-mini',
  };
}

/**
 * Memetakan model/alias dari aplikasi ke urutan percobaan provider+model.
 *
 * @param {object} env Binding/variabel Worker (`AI_PRIMARY_PROVIDER`,
 *   `OPENAI_COMPAT_MODEL`, `OPENAI_COMPAT_BASE_URL`, secret provider)
 * @param {string} requestedModel Alias (`nano-chat`/`nano-receipt`), id model
 *   Gemini lama, atau nama lain untuk default lama
 * @returns {Array<{ provider: string, model: string }>}
 */
export function getProviderRoutes(env = {}, requestedModel) {
  // Never allow an old Gemini key or old APK to silently authorize a new recipient.
  if (env.AI_CLOUD_ENABLED === 'false') return [];
  if (env.FIREBASE_PROJECT_ID === 'project-9e61ee1c-c3c3-4ade-b9e' &&
      env.AI_PRIMARY_PROVIDER && env.AI_PRIMARY_PROVIDER !== 'gemini') return [];
  if (env.FIREBASE_PROJECT_ID === 'nano-money-a44b0' || env.AI_PRIMARY_PROVIDER === 'deepseek') {
    if (env.AI_PRIMARY_PROVIDER !== 'deepseek' || env.AI_CLOUD_ENABLED !== 'true' ||
        !env.DEEPSEEK_API_KEY || !['nano-chat', 'nano-receipt'].includes(requestedModel)) return [];
    return [{ provider: 'deepseek', model: 'deepseek-flash' }];
  }
  if (env.FIREBASE_PROJECT_ID === 'project-9e61ee1c-c3c3-4ade-b9e') {
    // The staging APK only discloses Google Gemini.
    env = {};
  }
  if (requestedModel === 'nano-chat' || requestedModel === 'nano-receipt') {
    const baseChain = requestedModel === 'nano-receipt' ? RECEIPT_GEMINI_CHAIN : ALIAS_GEMINI_CHAIN;
    const geminiChain = baseChain.map(geminiEntry);
    const compat = openAiCompatibleEntry(env);
    if (!compat) return geminiChain;
    return env.AI_PRIMARY_PROVIDER === 'openai-compatible'
      ? [compat, ...geminiChain]
      : [...geminiChain, compat];
  }

  const legacy = Object.hasOwn(GEMINI_CHAINS, requestedModel) ? GEMINI_CHAINS[requestedModel] : null;
  if (legacy) return legacy.map(geminiEntry);
  return DEFAULT_GEMINI_CHAIN.map(geminiEntry);
}

/**
 * Menerjemahkan body ala Gemini yang dikirim aplikasi menjadi body
 * Chat Completions ala OpenAI-compatible.
 *
 * `systemInstruction` menjadi pesan system. Bagian teks digabung; bagian
 * gambar `inlineData` menjadi `image_url` data URI supaya provider
 * OpenAI-compatible yang mendukung vision bisa membacanya.
 */
export function geminiRequestToOpenAI(body, model) {
  const messages = [];

  const systemText = (body?.systemInstruction?.parts ?? [])
    .map((part) => part?.text)
    .filter((text) => typeof text === 'string' && text.length > 0)
    .join('\n');
  if (systemText) messages.push({ role: 'system', content: systemText });

  for (const content of body?.contents ?? []) {
    const parts = content?.parts ?? [];
    const role = content?.role === 'model' ? 'assistant' : 'user';
    if (parts.every((part) => !part?.inlineData)) {
      const text = parts.map((part) => part?.text ?? '').join('');
      if (text) messages.push({ role, content: text });
      continue;
    }
    const openAiParts = [];
    for (const part of parts) {
      if (part?.inlineData) {
        const mimeType = part.inlineData.mimeType || 'image/jpeg';
        openAiParts.push({
          type: 'image_url',
          image_url: { url: `data:${mimeType};base64,${part.inlineData.data ?? ''}` },
        });
      } else if (typeof part?.text === 'string') {
        openAiParts.push({ type: 'text', text: part.text });
      }
    }
    if (openAiParts.length > 0) messages.push({ role, content: openAiParts });
  }

  const out = { model, messages };
  if (typeof body?.generationConfig?.temperature === 'number') {
    out.temperature = body.generationConfig.temperature;
  }
  if (body?.generationConfig?.responseMimeType === 'application/json') {
    out.response_format = { type: 'json_object' };
  }
  return out;
}

/**
 * Membungkus payload Chat Completions menjadi bentuk respons Gemini yang
 * dibaca aplikasi. Konten provider bisa string atau array bagian teks.
 */
export function openAIResponseToGemini(payload) {
  const content = payload?.choices?.[0]?.message?.content;
  let text = '';
  if (typeof content === 'string') {
    text = content;
  } else if (Array.isArray(content)) {
    text = content.map((part) => part?.text ?? '').join('');
  }
  return { candidates: [{ content: { parts: [{ text }] } }] };
}

function mobileProviderKey(env, provider) {
  if (env.FIREBASE_PROJECT_ID === 'nano-money-a44b0') return env.PROVIDER_API_KEY;
  return provider === 'vikey' ? env.VIKEY_API_KEY : env.DEEPSEEK_API_KEY;
}

// One immutable route per request. The app can select only the task alias.
export function mobileRoute(env) {
  const route = configuredRoute(env);
  if (!route || env.AI_CLOUD_ENABLED !== 'true' || !mobileProviderKey(env,route.provider)?.trim()) return null;
  return route;
}

export function configuredRoute(env) {
  const { AI_PRIMARY_PROVIDER:provider, AI_MODEL:model, AI_POLICY_REVISION:revision } = env;
  if (typeof revision !== 'string' ||
      !/^[a-zA-Z0-9_-]{1,32}$/.test(revision) || typeof model !== 'string') return null;
  if (provider === 'vikey') {
    if (!/^deepseek\/deepseek-[a-z0-9.-]{1,64}$/.test(model)) return null;
  } else if (provider === 'deepseek') {
    if (!/^deepseek-[a-z0-9.-]{1,64}$/.test(model)) return null;
  } else return null;
  const namespace = env.FIREBASE_PROJECT_ID === 'nano-money-a44b0' ? 'prod-v3' : 'stage-v1';
  return {provider,model,revision,policy:[namespace,provider,model,revision].join(':')};
}

export function callMobileProvider(route,body,env) {
  if (mobileRoute(env)?.policy !== route.policy) throw new Error('Route changed');
  const vikey = route.provider === 'vikey';
  return requestFlash(vikey ? 'https://api.vikey.ai/v1/chat/completions' : 'https://api.deepseek.com/chat/completions',
    mobileProviderKey(env, route.provider), route.model, body, AbortSignal.timeout(16000));
}

export async function callDeepSeek(entry, geminiBody, env, signal, recordUsage) {
  if (!env.DEEPSEEK_API_KEY || entry.model !== 'deepseek-flash') throw new Error('Invalid DeepSeek configuration');
  return requestFlash('https://api.deepseek.com/chat/completions', env.DEEPSEEK_API_KEY, entry.model, geminiBody, signal, recordUsage);
}

export function callVikey(geminiBody, env, signal, recordUsage) {
  if (!env.VIKEY_API_KEY?.trim()) throw new Error('Missing Vikey secret');
  return requestFlash('https://api.vikey.ai/v1/chat/completions', env.VIKEY_API_KEY,
    'deepseek/deepseek-v4.1-flash', geminiBody, signal, recordUsage);
}

async function requestFlash(endpoint, key, model, geminiBody, signal, recordUsage) {
  const input = geminiRequestToOpenAI(geminiBody, model);
  const receipt = input.messages.some(m => Array.isArray(m.content));
  const body = {
    model,
    messages: input.messages,
    thinking: { type: 'disabled' },
    response_format: { type: 'json_object' },
    temperature: 0.1,
    max_tokens: receipt ? 2048 : 512,
  };
  const response = await fetch(endpoint, {
    method: 'POST', redirect: 'manual', signal,
    headers: { Authorization: `Bearer ${key}`, 'Content-Type': 'application/json' },
    body: JSON.stringify(body),
  });
  // Older Workers runtimes reject redirect: 'error' before any network I/O.
  // Never forward credentials, Location or a redirect body to another origin.
  if (response.status >= 300 && response.status < 400) {
    await response.body?.cancel().catch(() => {});
    return new Response(null, { status: 502 });
  }
  if (!response.ok) return response;
  const data = await response.json().catch(() => null);
  if (recordUsage) recordUsage(data?.usage);
  const choice = data?.choices?.[0];
  const content = choice?.message?.content;
  if (choice?.finish_reason !== 'stop' || typeof content !== 'string' || !content.trim()) {
    return new Response(null, { status: 502 });
  }
  try {
    const parsed = JSON.parse(content);
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) throw new Error();
  } catch {
    return new Response(null, { status: 502 });
  }
  return Response.json(openAIResponseToGemini(data), { headers: { 'Cache-Control': 'no-store' } });
}

/**
 * Memanggil satu provider+model dengan body ala Gemini.
 *
 * Provider Gemini meneruskan body apa adanya (perilaku lama). Provider
 * OpenAI-compatible menerjemahkan request dan, bila sukses, responsnya.
 * Respons provider yang gagal dikembalikan apa adanya supaya log dan logika
 * retry Worker tetap melihat status/body asli provider.
 */
export async function callProvider(entry, geminiBody, contentType, env, action, timeoutMs) {
  const signal = AbortSignal.timeout(timeoutMs);

  if (entry.provider === 'deepseek') return callDeepSeek(entry, geminiBody, env, signal);

  if (entry.provider === 'openai-compatible') {
    const base = (env.OPENAI_COMPAT_BASE_URL || 'https://api.openai.com/v1').replace(/\/+$/, '');
    const endpoint = new URL(base);
    if (endpoint.protocol !== 'https:' || endpoint.username || endpoint.password || endpoint.search || endpoint.hash) {
      throw new Error('Invalid provider URL');
    }
    const response = await fetch(`${base}/chat/completions`, {
      redirect: 'error',
      method: 'POST',
      headers: {
        Authorization: `Bearer ${env.OPENAI_COMPAT_API_KEY}`,
        'Content-Type': 'application/json',
      },
      body: JSON.stringify(geminiRequestToOpenAI(geminiBody, entry.model)),
      signal,
    });
    if (!response.ok) return response;
    const payload = await response.json().catch(() => null);
    return new Response(JSON.stringify(openAIResponseToGemini(payload)), {
      status: 200,
      headers: { 'Content-Type': 'application/json' },
    });
  }

  const targetUrl = new URL(`${GEMINI_BASE}/v1beta/models/${entry.model}:${action}`);
  const headers = new Headers();
  headers.set('x-goog-api-key', env.GEMINI_API_KEY);
  if (contentType) headers.set('Content-Type', contentType);
  return fetch(
    new Request(targetUrl.toString(), {
      method: 'POST',
      headers,
      body: JSON.stringify(geminiBody),
    }),
    { signal, redirect: 'error' },
  );
}

// Only accept the two bounded shapes sent by Android. No external URLs, arbitrary tools,
// multi-turn histories, user-supplied token limits or uploads to a persistent file store.
export function validDeepSeekInput(body, alias) {
  if (!['nano-chat', 'nano-receipt'].includes(alias)) return false;
  if (!Array.isArray(body?.contents) || body.contents.length !== 1) return false;
  const message = body.contents[0];
  const receipt = alias === 'nano-receipt';
  if (message?.role !== 'user' || !Array.isArray(message.parts) ||
      message.parts.length !== (receipt ? 2 : 1)) return false;
  const [part, photo] = message.parts;
  const textOnly = p => typeof p?.text === 'string' && p.text.trim().length > 0 && p.inlineData == null;
  if (!textOnly(part)) return false;
  const system = body.systemInstruction?.parts;
  if (receipt ? body.systemInstruction != null :
      (!Array.isArray(system) || system.length !== 1 || !textOnly(system[0]))) return false;
  const prompt = (system?.[0]?.text ?? '') + part.text;
  if (!/json/i.test(prompt) || new TextEncoder().encode(prompt).length > 16_384) return false;
  if (!receipt) return true;
  const image = photo?.inlineData;
  return photo?.text == null && image?.mimeType === 'image/jpeg' &&
    typeof image.data === 'string' && image.data.length <= 5_600_000 &&
    image.data.length % 4 === 0 && image.data.startsWith('/9j/') &&
    /^[A-Za-z0-9+/]+={0,2}$/.test(image.data);
}
