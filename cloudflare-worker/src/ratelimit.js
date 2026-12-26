export const DEFAULT_MAX_BYTES = 8_000_000;
export const DEFAULT_ACTION = 'generateContent';

export function dayKey(nowMs) {
  return new Date(nowMs).toISOString().slice(0, 10);
}

export async function checkAndIncrement(namespace, bucket, limit) {
  if (!namespace) return null;
  try {
    const counter = namespace.get(namespace.idFromName(bucket));
    const response = await counter.fetch('https://quota.internal/consume', {
      method: 'POST',
      body: JSON.stringify({ limit }),
    });
    if (!response.ok) return null;
    const result = await response.json();
    return typeof result?.allowed === 'boolean' && Number.isSafeInteger(result?.count)
      ? result
      : null;
  } catch {
    return null;
  }
}

export class DailyQuota {
  constructor(state) {
    this.storage = state.storage;
  }

  async fetch(request) {
    const { limit } = await request.json();
    if (!Number.isSafeInteger(limit) || limit <= 0) {
      return new Response('Invalid limit', { status: 400 });
    }
    const today = dayKey(Date.now());
    const result = await this.storage.transaction(async (transaction) => {
      const stored = await transaction.get('counter');
      const count = stored?.day === today ? stored.count : 0;
      if (count >= limit) return { allowed: false, count, limit };
      await transaction.put('counter', { day: today, count: count + 1 });
      // Remove idle quota state even if the same user never returns.
      const expiry = Date.parse(today + 'T00:00:00Z') + 86_400_000;
      if (typeof transaction.setAlarm === 'function') await transaction.setAlarm(expiry);
      return { allowed: true, count: count + 1, limit };
    });
    return Response.json(result);
  }

  async alarm() {
    await this.storage.transaction(async tx => {
      const stored = await tx.get('counter');
      if (stored && stored.day < dayKey(Date.now())) await tx.delete('counter');
    });
  }
}

export async function readJsonBody(request, maxBytes = DEFAULT_MAX_BYTES) {
  if (!request.body) return { status: 400 };
  const reader = request.body.getReader();
  const decoder = new TextDecoder('utf-8', { fatal: true });
  const parts = [];
  let size = 0;
  try {
    while (true) {
      const { value, done } = await reader.read();
      if (done) break;
      size += value.byteLength;
      if (size > maxBytes) {
        await reader.cancel().catch(() => {});
        return { status: 413 };
      }
      parts.push(decoder.decode(value, { stream: true }));
    }
    parts.push(decoder.decode());
    const body = JSON.parse(parts.join(''));
    return body && typeof body === 'object' && !Array.isArray(body)
      ? { body }
      : { status: 400 };
  } catch {
    await reader.cancel().catch(() => {});
    return { status: 400 };
  } finally {
    reader.releaseLock();
  }
}

/**
 * Regex path endpoint Gemini. Di-anchor `$` supaya segmen ekstra seperti
 * `/v1beta/models/x:generateContent/extra` tidak ikut lolos.
 */
const MODEL_PATH_RE = /^\/v1beta\/models\/([^:\/?]+)(?::([^\/?]+))?$/;

/**
 * Validasi method, path, dan ukuran body sebelum request diteruskan ke Gemini.
 *
 * @param {string} method HTTP method dari klien
 * @param {string} pathname Path tanpa query string
 * @param {string|null|undefined} contentLength Nilai header Content-Length; null/undefined = lewatkan
 * @param {number} [maxBytes] Batas body (default 8 MB)
 * @returns {{ ok: true, model: string, action: string } | { ok: false, status: number, error: string }}
 */
export function validateRequest(method, pathname, contentLength, maxBytes = DEFAULT_MAX_BYTES) {
  if (method !== 'POST') {
    return { ok: false, status: 405, error: `Method ${method} tidak diizinkan; gunakan POST` };
  }

  const match = pathname.match(MODEL_PATH_RE);
  if (!match) {
    return { ok: false, status: 400, error: 'Bad Request: Endpoint harus /v1beta/models/<model>:<action>' };
  }

  const model = match[1];
  const action = match[2] || DEFAULT_ACTION;
  if (action !== DEFAULT_ACTION) {
    return { ok: false, status: 400, error: `Bad Request: action "${action}" tidak didukung (hanya ${DEFAULT_ACTION})` };
  }

  // Batas utama diterapkan saat stream dibaca; header mempercepat penolakan.
  if (contentLength !== null && contentLength !== undefined && contentLength !== '') {
    if (!/^\d+$/.test(contentLength)) {
      return { ok: false, status: 400, error: 'Content-Length tidak valid' };
    }
    const len = Number(contentLength);
    if (len > maxBytes) {
      return { ok: false, status: 413, error: `Payload terlalu besar: ${len} byte (maks ${maxBytes})` };
    }
  }

  return { ok: true, model, action };
}

/**
 * Memeriksa apakah payload token Firebase boleh memakai proxy ini.
 *
 * Syarat: email sudah diverifikasi DAN provider login adalah Google, kecuali
 * escape hatch `allowAnyProvider` (env ALLOW_ANY_PROVIDER=true) dipakai — mis.
 * untuk testing akun non-Google.
 *
 * @param {object|null|undefined} payload Payload JWT hasil verifikasi Firebase
 * @param {boolean} [allowAnyProvider] Lewati syarat provider (escape hatch)
 * @returns {boolean}
 */
export function isAllowedToken(payload, allowAnyProvider = false) {
  if (!payload) return false;
  if (payload.email_verified !== true) return false;
  if (allowAnyProvider === true) return true;
  return payload.firebase?.sign_in_provider === 'google.com';
}
