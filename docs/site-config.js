// Tanggal berlaku diisi sekali saat penerbitan pertama disetujui. Jangan gunakan tanggal kunjungan.
const details = {
  privacyEmail: "admin@yasin-anr.my.id",
  effectiveDate: "14 Desember 2026",
  firestoreLocation: "asia-southeast2",
  diagnostics: "Pengumpulan Firebase Analytics dan Crashlytics dinonaktifkan secara bawaan. Remote Config tidak dapat mengaktifkan keduanya",
  supportRetention: "90 hari setelah permintaan selesai. Bila ada sengketa atau kewajiban hukum, bagian yang diperlukan disimpan sampai alasan itu berakhir",
};

const privacyEmail = details.privacyEmail.trim();
const validEmail = /^[a-z0-9._+-]+@[a-z0-9.-]+\.[a-z]{2,}$/i.test(privacyEmail);
const ready = validEmail && /^\d{1,2} [A-Za-z]+ \d{4}$/.test(details.effectiveDate) && Object.values(details).every((value) => value.trim() !== "");

for (const element of document.querySelectorAll("[data-detail]")) {
  const field = element.dataset.detail;
  const value = field === "privacyEmail" ? (validEmail ? privacyEmail : "") : details[field]?.trim();
  if (value) element.textContent = value;
}

for (const link of document.querySelectorAll("[data-email-subject]")) {
  if (!validEmail) continue;
  link.href = "mailto:" + privacyEmail + "?subject=" + encodeURIComponent(link.dataset.emailSubject);
  link.hidden = false;
}

for (const notice of document.querySelectorAll("[data-missing-email]")) notice.hidden = validEmail;
for (const notice of document.querySelectorAll("[data-draft]")) notice.hidden = ready;

// One read-only request. Never send account cookies, a referrer or form data.
function displayPolicy(summary, detail) {
  for (const el of document.querySelectorAll('[data-ai-status]')) el.textContent = summary;
  for (const el of document.querySelectorAll('[data-ai-profile]')) el.textContent = detail;
}

let requestNumber = 0;
async function refreshPolicy() {
  const id = ++requestNumber;
  const unavailable = 'Status AI Cloud belum dapat dipastikan. Periksa kembali sebelum menyetujui pengiriman.';
  displayPolicy(unavailable, 'Rincian penyedia belum tersedia.');
  try {
    const response = await fetch('https://nano-money.yasinhacker135.workers.dev/v1/public/ai-policy', {
      credentials: 'omit', referrerPolicy: 'no-referrer', cache: 'no-store', redirect: 'error',
      signal: AbortSignal.timeout(8000)
    });
    if (!response.ok) return;
    const {enabled,privateTest,provider,model,revision,policy,profile,daily,global} = await response.json();
    if (id !== requestNumber) return;
    const vikey = provider === 'vikey';
    if (typeof enabled !== 'boolean' || (!vikey && provider !== 'deepseek') ||
        typeof model !== 'string' || !(vikey ? /^deepseek\/deepseek-[a-z0-9.-]{1,64}$/ : /^deepseek-[a-z0-9.-]{1,64}$/).test(model) ||
        typeof revision !== 'string' || !/^[a-zA-Z0-9_-]{1,32}$/.test(revision) ||
        !['prod-v2','prod-v3','prod-v4'].some(version => policy === [version,provider,model,revision].join(':')) ||
        ![daily,global].every(n=>Number.isSafeInteger(n) && n>0) ||
        profile?.name !== (vikey ? 'Vikey → DeepSeek' : 'DeepSeek langsung')) return;
    const fields = [profile.processing,profile.retention,profile.training,profile.deletion];
    if (policy.startsWith("prod-v4:")) fields.push(profile.consent);
    if (!fields.every(v=>typeof v==='string' && v.trim().length>0)) return;
    if (privateTest !== undefined && (typeof privateTest !== 'boolean' || (privateTest && enabled))) return;
    const status = enabled ? 'AI Cloud aktif.' : privateTest ?
      'AI Cloud belum dibuka untuk umum. Uji pribadi terbatas pada satu akun dengan data buatan.' :
      'AI Cloud nonaktif. Rute yang disiapkan belum menerima permintaan AI.';
    // The previous live revision contains third-party claims. Keep only the route during rollout.
    const detail = vikey && revision.startsWith('consent2_')
      ? 'Catbit mengirim chat dan foto struk yang kamu pilih ke Vikey untuk diteruskan ke penyedia model.'
      : fields.join(' ');
    displayPolicy(status+' Cloudflare Worker → '+profile.name+' · '+model+'. Batas gabungan chat dan scan per hari UTC adalah '+daily+
      ' permintaan per akun dan '+global+' percobaan untuk seluruh layanan.', detail+' Revisi '+revision+'.');
  } catch { /* Keep the unavailable message on timeout, invalid JSON or network failure. */ }
}

if (document.querySelectorAll('[data-ai-status]').length) {
  refreshPolicy();
  window.addEventListener('pageshow', e => { if (e.persisted) refreshPolicy(); });
  document.addEventListener('visibilitychange', () => { if (!document.hidden) refreshPolicy(); });
}
