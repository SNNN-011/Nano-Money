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
 * Jadi alur ganti provider nantinya:
 * 1. Tambah/ubah satu adapter di file ini bila format provider baru berbeda.
 * 2. Atur routing lewat env: `AI_PRIMARY_PROVIDER`, `OPENAI_COMPAT_MODEL`,
 *    `OPENAI_COMPAT_BASE_URL`, dan secret `OPENAI_COMPAT_API_KEY`.
 * 3. Redeploy Worker. APK tidak perlu diubah selama provider barunya memakai
 *    adapter yang sudah ada.
 *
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
  if (requestedModel === 'nano-chat' || requestedModel === 'nano-receipt') {
    const geminiChain = ALIAS_GEMINI_CHAIN.map(geminiEntry);
    const compat = openAiCompatibleEntry(env);
    if (!compat) return geminiChain;
    return env.AI_PRIMARY_PROVIDER === 'openai-compatible'
      ? [compat, ...geminiChain]
      : [...geminiChain, compat];
  }

  const legacy = GEMINI_CHAINS[requestedModel];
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

  if (entry.provider === 'openai-compatible') {
    const base = (env.OPENAI_COMPAT_BASE_URL || 'https://api.openai.com/v1').replace(/\/+$/, '');
    const response = await fetch(`${base}/chat/completions`, {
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
  targetUrl.searchParams.set('key', env.GEMINI_API_KEY);
  const headers = new Headers();
  if (contentType) headers.set('Content-Type', contentType);
  return fetch(
    new Request(targetUrl.toString(), {
      method: 'POST',
      headers,
      body: JSON.stringify(geminiBody),
    }),
    { signal },
  );
}
