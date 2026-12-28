import {consentNotice} from './consent.js';
import {configuredRoute, mobileRoute} from './providers.js';
import {accountLimit} from './worker.js';

// Only explicitly public fields may enter this object. Never serialize the environment.
const profiles = {
  vikey: {
    name: 'Vikey → DeepSeek',
    processing: "Catbit mengirim teks chat, konteks klarifikasi dan kategori terkait melalui Cloudflare Worker ke Vikey untuk diteruskan ke penyedia model. Saat kamu memindai struk, Catbit mengirim foto yang kamu pilih dan instruksi pembacaan melalui jalur yang sama. Data bisa diproses di luar Indonesia. Tutupi data orang lain.",
    retention: "Worker Catbit tidak menulis isi chat, foto, jawaban AI atau isi pesan kesalahan penyedia ke log aplikasi. Catbit mencatat hitungan kuota harian dan bukti izin secara terpisah.",
    training: "Catbit memakai jawaban AI untuk menampilkan usulan transaksi yang bisa kamu periksa sebelum disimpan.",
    deletion: "Cabut izin di Chat untuk menghentikan pengiriman baru. Jika offline, buka kembali Chat saat online agar pencabutan diterima server. Data yang sudah dikirim tidak dapat ditarik kembali.",
  },
  deepseek: {
    name: 'DeepSeek langsung',
    processing: 'Worker mengirim permintaan langsung ke DeepSeek Open Platform. Lokasi pemrosesan belum dikonfirmasi dan dapat berada di luar Indonesia.',
    retention: "Worker Catbit tidak menulis isi chat, foto, jawaban AI atau isi pesan kesalahan penyedia ke log aplikasi. Catbit mencatat hitungan kuota harian dan bukti izin secara terpisah.",
    training: "Catbit memakai jawaban AI untuk menampilkan usulan transaksi yang bisa kamu periksa sebelum disimpan.",
    deletion: "Cabut izin di Chat untuk menghentikan pengiriman baru. Jika offline, buka kembali Chat saat online agar pencabutan diterima server. Data yang sudah dikirim tidak dapat ditarik kembali."
  }
};

const encoder = new TextEncoder();
export async function productionPolicy(env) {
  const base = configuredRoute(env);
  if (!base || env.FIREBASE_PROJECT_ID !== 'nano-money-a44b0' || base.revision.length > 11) return null;
  const {provider,model} = base;
  const profile = {...profiles[provider]};
  // Optional JSON variable for a reviewed notice. Pin the override to the exact route.
  const custom = env.AI_POLICY_PROFILE;
  if (custom !== undefined) {
    let data;
    try { data = typeof custom === 'string' ? JSON.parse(custom) : custom; } catch { return null; }
    if (data?.provider !== provider || data.model !== model || data.revision !== base.revision) return null;
    for (const key of ['processing','retention','training','deletion']) {
      const value = data[key];
      if (typeof value !== 'string' || !value.trim() || /[\u0000-\u001f\u007f]/.test(value)) return null;
      profile[key] = value.trim();
    }
  }
  profile.consent = consentNotice;
  const privateMode = env.AI_ACCESS_MODE === 'private';
  if (privateMode) {
    profile.processing = 'Uji pribadi untuk satu akun. Gunakan data buatan saja, termasuk kategori. Jangan kirim struk asli. ' + profile.processing;
  }
  const daily = accountLimit({RATE_LIMIT_PER_DAY:env.RATE_LIMIT_PER_DAY});
  const global = Number(env.PROVIDER_ATTEMPTS_PER_DAY);
  if (!daily || !Number.isSafeInteger(global) || global <= 0) return null;
  // A change to any public policy text invalidates the approval and the user's old consent.
  const bytes = encoder.encode(JSON.stringify([env.AI_ACCESS_MODE ?? null,profile]));
  if (bytes.length > 1650) return null;
  const hash = new Uint8Array(await crypto.subtle.digest('SHA-256',bytes));
  const revision = base.revision + '_' + Array.from(hash.slice(0,10),x=>x.toString(16).padStart(2,'0')).join('');
  const policy = ['prod-v4',provider,model,revision].join(':');
  const info = {provider,model,revision,policy,profile,daily,global};
  if (encoder.encode(JSON.stringify(info)).length > 2000) return null;
  const approved = Boolean(mobileRoute(env) && env.DAILY_QUOTA && env.AI_CONSENT &&
    env.AI_PRIVACY_APPROVED_POLICY === policy);
  const enabled = approved && env.AI_ACCESS_MODE === 'public';
  const privateEnabled = approved && privateMode &&
    typeof env.AI_TESTER_SHA256 === 'string' && /^[a-f0-9]{64}$/.test(env.AI_TESTER_SHA256);
  return {info,enabled,privateEnabled};
}

const websiteOrigins = new Set([
  'https://snnn-011.github.io',
  'https://catbit.yasin-anr.my.id'
]);

export function publicPolicy(request, state) {
  const headers = {'Cache-Control':'no-store','Vary':'Origin','X-Content-Type-Options':'nosniff'};
  const origin = request.headers.get('Origin');
  if (websiteOrigins.has(origin)) headers['Access-Control-Allow-Origin'] = origin;
  if (request.method !== 'GET') return new Response(null,{status:405,headers:{...headers,Allow:'GET'}});
  return Response.json(state ? {...state.info,enabled:state.enabled,privateTest:state.privateEnabled} : {enabled:false},
    {status:state ? 200 : 503,headers});
}
