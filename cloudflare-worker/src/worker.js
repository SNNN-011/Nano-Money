import { createRemoteJWKSet, jwtVerify } from 'jose';
import { checkAndIncrement, DEFAULT_MAX_BYTES, isAllowedToken, readJsonBody, validateRequest } from './ratelimit.js';
import { callProvider, getProviderRoutes, validDeepSeekInput } from './providers.js';

// Endpoint resmi JWKS dari Google untuk memverifikasi token Firebase Auth
const FIREBASE_JWKS_URI = 'https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com';
const JWKS = createRemoteJWKSet(new URL(FIREBASE_JWKS_URI));

// Liveness. 503 "high demand" bersifat sementara, jadi masih layak dicoba ulang.
// 429 juga. 500 tidak: dari pengukuran, 500 pada model gemma muncul konsisten dan
// hanya menambah satu putaran penuh sebelum pindah ke model lain.
const RETRYABLE_STATUS = new Set([429, 503]);
const MAX_ATTEMPTS_PER_MODEL = 2;

// Batas waktu per panggilan ke Gemini. Tanpa ini satu request bisa menggantung
// 40 detik (terukur), dan seluruh rantai ikut tertahan.
const ATTEMPT_TIMEOUT_MS = 8000;

// Jatah waktu yang disisakan untuk model TERAKHIR di rantai. Tanpa ini, dua
// model yang menggantung (masing-masing sampai ATTEMPT_TIMEOUT_MS) menghabiskan
// seluruh anggaran, dan model terakhir tidak pernah dicoba sama sekali —
// padahal model itulah yang tersisa sebagai harapan terakhir. 5 detik dipilih
// dari pengukuran: model paling andal membalas sekitar 3 detik.
const RESERVE_FOR_LAST_MODEL_MS = 5000;

// Batas total waktu seluruh rantai fallback. App Android memutus request di
// ~20 detik, jadi seluruh percobaan + jeda retry harus selesai sebelum itu.
const TOTAL_BUDGET_MS = 16_000;

// Batas maksimum tidur saat menghormati header Retry-After dari Gemini;
// Retry-After besar tidak boleh menahan request sampai app timeout.
const MAX_RETRY_AFTER_MS = 2000;

export { DailyQuota } from './ratelimit.js';

function positiveLimit(raw, fallback) {
  const number = Number(raw);
  return Number.isSafeInteger(number) && number > 0 ? number : fallback;
}

/**
 * Routing model ada di `providers.js`: aplikasi mengirim alias logis
 * (`nano-chat`/`nano-receipt`), Worker memetakannya ke provider+model.
 * Id model Gemini lama tetap dipetakan di sana untuk APK lama.
 */

/**
 * Memverifikasi token Firebase Auth.
 * @param {string} idToken Token dari header Authorization
 * @param {string} projectId ID Project Firebase Anda
 * @returns {object|null} Payload JWT jika valid, null jika invalid
 */
export async function verifyFirebaseToken(idToken, projectId) {
  try {
    const { payload } = await jwtVerify(idToken, JWKS, {
      issuer: `https://securetoken.google.com/${projectId}`,
      audience: projectId,
      algorithms: ['RS256'],
      requiredClaims: ['exp','iat','sub','auth_time'],
    });
    if (!payload.sub || !payload.auth_time) return null;
    return payload;
  } catch {
    return null;
  }
}

export function jsonResponse(body, status) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { 'Content-Type': 'application/json', 'Cache-Control': 'no-store' },
  });
}

/** Sanggup menunggu sedikit sebelum mencoba ulang model yang sedang sibuk. */
function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

/**
 * Mengubah header Retry-After menjadi milidetik. Gemini mengirim jumlah detik
 * ("12"), tapi spesifikasi HTTP juga mengizinkan tanggal; kalau tidak bisa
 * diParse, kembalikan null supaya pemanggil memakai backoff default.
 * @param {string|null|undefined} value
 * @returns {number|null}
 */
export function parseRetryAfterMs(value) {
  if (!value) return null;
  const seconds = Number(value);
  // Angka negatif ditolak di sini; kalau jatuh ke Date.parse, string seperti
  // "-5" malah dianggap tahun dan menghasilkan nilai besar yang salah.
  if (Number.isFinite(seconds)) return seconds >= 0 ? Math.round(seconds * 1000) : null;
  const dateMs = Date.parse(value);
  if (Number.isNaN(dateMs)) return null;
  return Math.max(0, dateMs - Date.now());
}

/**
 * Jatah waktu untuk satu percobaan model.
 *
 * Model yang bukan terakhir tidak boleh memakai seluruh sisa anggaran: sisakan
 * RESERVE_FOR_LAST_MODEL_MS supaya model terakhir di rantai tetap kebagian
 * percobaan sebelum anggaran habis.
 *
 * @param {number} remainingMs Sisa anggaran total saat ini
 * @param {boolean} isLastModel Apakah ini model terakhir di rantai
 * @returns {number} Milidetik untuk percobaan ini (minimal 1 detik)
 */
export function attemptBudgetMs(remainingMs, isLastModel, attemptTimeoutMs = ATTEMPT_TIMEOUT_MS, reserveMs = RESERVE_FOR_LAST_MODEL_MS) {
  const reserve = isLastModel ? 0 : reserveMs;
  return Math.max(1000, Math.min(attemptTimeoutMs, remainingMs - reserve));
}

// Only a verified Firebase custom claim from the future billing backend can grant premium.
// No client-supplied quota, header, profile or Firestore document is trusted.
export function accountLimit(env, verified, nowSeconds = Math.floor(Date.now() / 1000)) {
  const free = positiveLimit(env.RATE_LIMIT_PER_DAY, 0);
  if (!free || env.PREMIUM_QUOTA_ENABLED !== 'true' ||
      verified?.nano_plan !== 'premium' ||
      !Number.isSafeInteger(verified?.nano_premium_until) ||
      verified.nano_premium_until <= nowSeconds) return free;
  return Math.max(free, positiveLimit(env.PREMIUM_RATE_LIMIT_PER_DAY, free));
}

export default {
  async fetch(request, env) {
    const projectId = env.FIREBASE_PROJECT_ID;
    if (!projectId) {
      return jsonResponse({ error: 'Server error: FIREBASE_PROJECT_ID belum diset di Worker' }, 500);
    }

    const direct = projectId === 'nano-money-a44b0';
    const staging = projectId === 'project-9e61ee1c-c3c3-4ade-b9e';
    if ((!direct && !staging) || env.AI_CLOUD_ENABLED === 'false' ||
        (staging && env.AI_PRIMARY_PROVIDER && env.AI_PRIMARY_PROVIDER !== 'gemini')) {
      return jsonResponse({ error: 'AI Cloud belum tersedia.' }, 503);
    }
    if (direct && (env.AI_CLOUD_ENABLED !== 'true' || env.AI_PRIMARY_PROVIDER !== 'deepseek' ||
        !env.DEEPSEEK_API_KEY)) return jsonResponse({ error: 'AI Cloud belum tersedia.' }, 503);
    // Compatibility guard, not a replacement for Firebase authentication or consent in the app.
    if (direct && request.headers.get('X-Nano-AI-Policy') !== 'deepseek-v1') {
      return jsonResponse({ error: 'Perbarui aplikasi dan periksa izin AI Cloud.' }, 403);
    }
    const authHeader = request.headers.get('Authorization');
    if (!authHeader || !authHeader.startsWith('Bearer ')) {
      return jsonResponse({ error: 'Unauthorized: Header Authorization (Bearer token) tidak ditemukan' }, 401);
    }

    const decodedToken = await verifyFirebaseToken(authHeader.substring(7), projectId);
    if (!decodedToken || !decodedToken.sub) {
      return jsonResponse({ error: 'Unauthorized: Token tidak valid atau sudah expired' }, 401);
    }
    const uid = decodedToken.sub;

    // Hanya token dari login Google dengan email terverifikasi yang boleh memakai
    // proxy ini. ALLOW_ANY_PROVIDER=true adalah escape hatch (mis. akun testing
    // non-Google); default tetap Google-only.
    if (!isAllowedToken(decodedToken, !direct && env.ALLOW_ANY_PROVIDER === 'true')) {
      return jsonResponse({ error: 'Forbidden: Token harus dari login Google dengan email terverifikasi' }, 403);
    }

    const url = new URL(request.url);
    const validation = validateRequest(
      request.method,
      url.pathname,
      request.headers.get('Content-Length'),
      DEFAULT_MAX_BYTES
    );
    if (!validation.ok) {
      return jsonResponse({ error: validation.error }, validation.status);
    }

    const requestedModel = validation.model;
    const action = validation.action;

    const routes = getProviderRoutes(env, requestedModel);
    if (!routes.length) return jsonResponse({ error: 'Model tidak didukung.' }, 400);
    const daily = direct ? accountLimit(env, decodedToken) : positiveLimit(env.RATE_LIMIT_PER_DAY, 100);
    const globalLimit = positiveLimit(env.PROVIDER_ATTEMPTS_PER_DAY, direct ? 0 : 1000);
    if (!daily || !globalLimit) return jsonResponse({ error: 'Kuota AI belum disiapkan.' }, 503);
    const quota = await checkAndIncrement(
      env.DAILY_QUOTA,
      'user:' + uid,
      daily,
    );
    if (!quota) return jsonResponse({ error: 'Layanan kuota AI sedang tidak tersedia.' }, 503);
    if (!quota.allowed) return jsonResponse({ error: 'Kuota harian habis (UTC).', ...quota }, 429);

    const parsed = await readJsonBody(request);
    if (parsed.status) {
      return jsonResponse(
        { error: parsed.status === 413 ? 'Body melebihi ukuran maksimum.' : 'Body harus JSON valid.' },
        parsed.status,
      );
    }

    const geminiBody = parsed.body;
    const contentType = 'application/json';
    if (direct && !validDeepSeekInput(geminiBody, requestedModel)) {
      return jsonResponse({ error: 'Format transaksi atau foto tidak didukung.' }, 400);
    }
    // Timeout bisa diperbesar per-env (mis. staging dari colo jauh) tanpa
    // mengubah default produksi bila var tidak diset.
    const attemptTimeoutMs = positiveLimit(env.AI_ATTEMPT_TIMEOUT_MS, ATTEMPT_TIMEOUT_MS);
    const totalBudgetMs = positiveLimit(env.AI_TOTAL_BUDGET_MS, TOTAL_BUDGET_MS);
    const reserveMs = positiveLimit(env.AI_RESERVE_MS, RESERVE_FOR_LAST_MODEL_MS);

    // Production uses a single direct call. Only staging may retry another model.
    // Never forward the upstream error body or identity to logs or the client.
    // Setiap percobaan memakai jatah waktu dari attemptBudgetMs() supaya model
    // yang menggantung tidak menelan seluruh anggaran milik rantai.
    let attempts = 0;
    let lastResponse = null;
    const startMs = Date.now();

    routeLoop:
    for (const entry of routes) {
      const maxAttempts = direct ? 1 : MAX_ATTEMPTS_PER_MODEL;
      for (let attempt = 1; attempt <= maxAttempts; attempt++) {
        // Sisa anggaran waktu; kalau habis, berhenti daripada menahan request
        // sampai app menyerah duluan.
        const remaining = totalBudgetMs - (Date.now() - startMs);
        if (remaining <= 0) break routeLoop;

        const isLastRoute = entry === routes[routes.length - 1];

        const budget = await checkAndIncrement(env.DAILY_QUOTA, 'provider-attempts', globalLimit);
        if (!budget) return jsonResponse({ error: 'Layanan kuota AI sedang tidak tersedia.' }, 503);
        if (!budget.allowed) return jsonResponse({ error: 'Kuota layanan AI harian habis (UTC).' }, 429);

        attempts++;
        let response;
        try {
          response = await callProvider(
            entry,
            geminiBody,
            contentType,
            env,
            action,
            attemptBudgetMs(remaining, isLastRoute, attemptTimeoutMs, reserveMs),
          );
        } catch {
          lastResponse = null;
          break;
        }

        if (response.ok) return response;

        const status = response.status;

        // Never log or echo upstream bodies, URLs, user identifiers or transaction data.
        await response.body?.cancel().catch(() => {});
        lastResponse = response;

        if (!RETRYABLE_STATUS.has(status)) break;

        if (attempt < maxAttempts) {
          // Hormati Retry-After kalau ada, tapi jangan lebih lama dari sisa
          // anggaran waktu dan batas maksimum.
          const retryAfterMs = parseRetryAfterMs(response.headers?.get?.('Retry-After'));
          const sleepMs = Math.min(
            retryAfterMs ?? 300 * attempt,
            MAX_RETRY_AFTER_MS,
            Math.max(0, totalBudgetMs - (Date.now() - startMs))
          );
          if (sleepMs > 0) await sleep(sleepMs);
        }
      }
    }

    console.warn('AI request failed', { attempts, status: lastResponse?.status ?? 0 });
    return jsonResponse({ error: 'Layanan AI belum dapat memproses permintaan.' }, 502);
  },
};
