import {consentFor} from './consent.js';
export {AiConsent} from './consent.js';
import {productionPolicy, publicPolicy} from './disclosure.js';
import { accountLimit, verifyFirebaseToken, jsonResponse } from './worker.js';
import { mobileRoute, callMobileProvider, validDeepSeekInput } from './providers.js';
import { checkAndIncrement, isAllowedToken, readJsonBody, validateRequest } from './ratelimit.js';

export { DailyQuota } from './ratelimit.js';

const productionProject = 'nano-money-a44b0';
const stagingProject = 'project-9e61ee1c-c3c3-4ade-b9e';
const error = (status, message) => jsonResponse({error:message},status);

async function isVerifiedTester(email, expected) {
  if (typeof email !== "string" || !email.trim() || !expected) return false;
  const bytes = new TextEncoder().encode(email.trim().toLowerCase());
  const hash = new Uint8Array(await crypto.subtle.digest('SHA-256',bytes));
  return Array.from(hash, v=>v.toString(16).padStart(2,'0')).join('') === expected;
}

// Only the default handler is exposed to Cloudflare. Tests inject signed-claim fixtures here.
export async function handleMobile(request, env, verify = verifyFirebaseToken) {
  const url = new URL(request.url);
  const config = url.pathname === '/v1/ai-policy' && request.method === 'GET';
  const project = env.FIREBASE_PROJECT_ID;
  const production = project === productionProject;
  const state = production ? await productionPolicy(env) : null;
  if (production && url.pathname === '/v1/public/ai-policy') return publicPolicy(request,state);
  const route = mobileRoute(env);
  const operation = production && /^\/v1\/ai-consent\/(prepare|grant|status|revoke|history|erase)$/.exec(url.pathname)?.[1];
  const rights = ['revoke','status','history','erase'].includes(operation);
  // An authenticated user can still withdraw when inference is disabled, or access has changed.
  if (!rights && ((!production && project !== stagingProject) || !route ||
      (production && !state?.enabled && !state?.privateEnabled))) {
    return error(503,'AI Cloud belum tersedia.');
  }
  const token = request.headers.get('Authorization')?.match(/^Bearer ([^\s]+)$/)?.[1];
  if (!token) return error(401,'Masuk dengan Google.');
  const claims = await verify(token, project);
  if (typeof claims?.sub !== 'string' || !claims.sub || claims.sub.length > 128) return error(401,'Sesi tidak valid.');
  if (!isAllowedToken(claims, false) ||
      (production && !rights && state.privateEnabled && !await isVerifiedTester(claims.email,env.AI_TESTER_SHA256)) ||
      (!production && !await isVerifiedTester(claims.email,env.TESTER_SHA256))) {
    return error(403,'Akun tidak diizinkan.');
  }
  if (operation) {
    const readOnly = ['status','history'].includes(operation);
    if (request.method !== (readOnly ? 'GET' : 'POST')) return error(405,'Metode salah.');
    if (url.search || request.headers.has('Content-Encoding') ||
        (request.body && !(await request.body.getReader().read()).done)) {
      return error(400,'Kirim tindakan tanpa data tambahan.');
    }
    if (operation === 'erase') {
      const age = Math.floor(Date.now()/1000) - claims.auth_time;
      if (!Number.isSafeInteger(claims.auth_time) || age < 0 || age > 300) return error(403,'Verifikasi ulang akun.');
    }
    const policy = state?.info.policy;
    if (!rights && request.headers.get('X-Nano-AI-Policy') !== policy) {
      return error(409,'Kebijakan berubah.');
    }
    const nonce = request.headers.get('X-Catbit-Challenge');
    if (operation === 'grant' && !/^[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}$/.test(nonce || '')) {
      return error(400,'Konfirmasi izin tidak valid.');
    }
    const result = await consentFor(env, claims.sub, operation, policy, operation === 'grant' ? nonce : undefined);
    if (!result) return error(503,'Status izin belum tersedia.');
    return jsonResponse(result,result.status);
  }
  const daily = accountLimit(production ? { RATE_LIMIT_PER_DAY: env.RATE_LIMIT_PER_DAY } : env,claims);
  const global = Number(env.PROVIDER_ATTEMPTS_PER_DAY);
  if (!env.DAILY_QUOTA || !daily || !Number.isSafeInteger(global) || global<=0) {
    return error(503,'Kuota tidak tersedia.');
  }
  const notice = state?.info ?? route;
  if (config) return jsonResponse(notice,200);
  const task = validateRequest(request.method,url.pathname,request.headers.get('Content-Length'));
  if (!task.ok || !['nano-chat','nano-receipt'].includes(task.model)) return error(400,'Permintaan tidak didukung.');
  if (request.headers.get('X-Nano-AI-Policy') !== notice.policy) return error(409,'Tinjau kembali izin AI Cloud.');
  if (production) {
    const proof = await consentFor(env, claims.sub, 'check', notice.policy);
    if (!proof || proof.status !== 200) return error(503,'Status izin belum tersedia.');
    if (!proof.active) return error(409,'Izin AI Cloud dibutuhkan.');
  }
  const parsed=await readJsonBody(request);
  if (parsed.status || !validDeepSeekInput(parsed.body,task.model)) return error(parsed.status || 400,'Format transaksi tidak sesuai.');
  const account=await checkAndIncrement(env.DAILY_QUOTA,'mobile:user:'+claims.sub,daily);
  if (!account) return error(503,'Kuota tidak tersedia.');
  if (!account.allowed) return error(429,'Kuota akun habis (UTC).');
  const budget=await checkAndIncrement(env.DAILY_QUOTA,'mobile:provider-attempts',global);
  if (!budget) return error(503,'Kuota tidak tersedia.');
  if (!budget.allowed) return error(429,'Kuota layanan habis (UTC).');
  // Stop if consent was withdrawn during upload or quota processing.
  if (production) {
    const proof = await consentFor(env, claims.sub, 'check', notice.policy);
    if (!proof || proof.status !== 200) return error(503,'Status izin belum tersedia.');
    if (!proof.active) return error(409,'Izin AI Cloud sudah berakhir.');
  }
  try {
    const response=await callMobileProvider(route,parsed.body,env);
    if (response.ok) return response;
    await response.body?.cancel().catch(()=>{});
  } catch { /* Never expose provider data or retry a billable request. */ }
  return error(502,'Permintaan AI gagal.');
}

export default { fetch(request, env) { return handleMobile(request,env); } };
