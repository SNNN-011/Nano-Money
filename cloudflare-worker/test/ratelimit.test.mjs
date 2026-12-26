import test from 'node:test';
import assert from 'node:assert/strict';

import {
  checkAndIncrement,
  dayKey,
  isAllowedToken,
  DailyQuota,
  readJsonBody,
  validateRequest,
} from '../src/ratelimit.js';

function quotaNamespace() {
  const counters = new Map();
  return {
    idFromName: name => name,
    get(name) {
      if (!counters.has(name)) {
        let tail = Promise.resolve();
        const values = new Map();
        const storage = {
          transaction(callback) {
            const current = tail.then(() => callback({
              get: async key => values.get(key),
              put: async (key, value) => values.set(key, value),
            }));
            tail = current.catch(() => {});
            return current;
          },
        };
        const quota = new DailyQuota({ storage });
        counters.set(name, { fetch: (url, init) => quota.fetch(new Request(url, init)) });
      }
      return counters.get(name);
    },
  };
}

test('kuota membatasi request bersamaan dan memisahkan akun', async () => {
  const namespace = quotaNamespace();
  const results = await Promise.all(
    Array.from({ length: 12 }, () => checkAndIncrement(namespace, 'user:one', 3))
  );
  assert.equal(results.filter(result => result.allowed).length, 3);
  assert.deepEqual(await checkAndIncrement(namespace, 'user:two', 3), { allowed: true, count: 1, limit: 3 });
});

test('kuota yang gagal tidak dianggap lolos', async () => {
  assert.equal(await checkAndIncrement(undefined, 'user:one', 3), null);
  const failing = { idFromName() { throw new Error('Unavailable'); } };
  assert.equal(await checkAndIncrement(failing, 'user:one', 3), null);
});

test('hari UTC berganti pada tengah malam', () => {
  assert.equal(dayKey(Date.UTC(2026, 9, 15, 23, 59)), '2026-10-15');
  assert.equal(dayKey(Date.UTC(2026, 9, 16)), '2026-10-16');
});

test('batas byte berlaku untuk stream dan JSON valid dipertahankan', async () => {
  const bounded = new Response(JSON.stringify({ test: 'ok' }));
  assert.deepEqual(await readJsonBody(bounded, 64), { body: { test: 'ok' } });
  const oversized = new Response(JSON.stringify({ test: 'large' }));
  assert.deepEqual(await readJsonBody(oversized, 8), { status: 413 });
});

test('validateRequest: GET ditolak 405', () => {
  const res = validateRequest('GET', '/v1beta/models/gemini-3.1-flash-lite:generateContent', null);
  assert.equal(res.ok, false);
  assert.equal(res.status, 405);
});

test('validateRequest: action selain generateContent ditolak 400', () => {
  const res = validateRequest('POST', '/v1beta/models/gemini-3.1-flash-lite:embedContent', null);
  assert.equal(res.ok, false);
  assert.equal(res.status, 400);
});

test('validateRequest: path dengan segmen ekstra ditolak 400', () => {
  const res = validateRequest('POST', '/v1beta/models/gemini-3.1-flash-lite:generateContent/extra', null);
  assert.equal(res.ok, false);
  assert.equal(res.status, 400);
});

test('validateRequest: body melebihi batas ditolak 413', () => {
  const res = validateRequest('POST', '/v1beta/models/gemini-3.1-flash-lite:generateContent', String(8_000_001));
  assert.equal(res.ok, false);
  assert.equal(res.status, 413);
});

test('validateRequest: POST + generateContent lolos', () => {
  const res = validateRequest('POST', '/v1beta/models/gemini-3.1-flash-lite:generateContent', '1024');
  assert.equal(res.ok, true);
  assert.equal(res.model, 'gemini-3.1-flash-lite');
  assert.equal(res.action, 'generateContent');
});

test('validateRequest: tanpa :action memakai default generateContent', () => {
  const res = validateRequest('POST', '/v1beta/models/gemini-3.1-flash-lite', null);
  assert.equal(res.ok, true);
  assert.equal(res.action, 'generateContent');
});

test('isAllowedToken: email belum terverifikasi ditolak', () => {
  assert.equal(
    isAllowedToken({ email_verified: false, firebase: { sign_in_provider: 'google.com' } }),
    false
  );
});

test('isAllowedToken: provider email/password ditolak', () => {
  assert.equal(
    isAllowedToken({ email_verified: true, firebase: { sign_in_provider: 'password' } }),
    false
  );
});

test('isAllowedToken: Google lolos', () => {
  assert.equal(
    isAllowedToken({ email_verified: true, firebase: { sign_in_provider: 'google.com' } }),
    true
  );
});

test('isAllowedToken: escape hatch allowAnyProvider meloloskan non-Google', () => {
  assert.equal(
    isAllowedToken({ email_verified: true, firebase: { sign_in_provider: 'password' } }, true),
    true
  );
});
