// Only the private Durable Object binding can access this class.
// Each account has a separate object. The worker sends neither credentials nor payloads.
const CHALLENGE_MS = 5 * 60_000;
const MONTHS = 12;

// This disclosure is part of the signed-in route and its policy fingerprint.
export const consentNotice = `Izin berlaku maksimal ${MONTHS} bulan. Catbit menyimpan versi kebijakan dan waktu izin per akun, tanpa chat, foto atau transaksi. Saat server menerima pencabutan, mengganti izin atau memproses kedaluwarsa, bukti lama dihapus dari data aktif tanpa riwayat. Pemulihan teknis Cloudflare dapat mencakup 30 hari sebelumnya.`;

function addMonths(time, months) {
  const date = new Date(time);
  const day = date.getUTCDate();
  date.setUTCDate(1);
  date.setUTCMonth(date.getUTCMonth() + months + 1, 0);
  date.setUTCDate(Math.min(day, date.getUTCDate()));
  return date.getTime();
}

export class AiConsent {
  constructor(state) {
    this.storage = state.storage;
  }

  async fetch(request) {
    const {op, policy, challenge} = await request.json();
    return Response.json(await this.update(op, policy, challenge));
  }

  async alarm() {
    await this.update('cleanup');
  }

  async update(op, policy, challenge) {
    return this.storage.transaction(async tx => {
      const now = Date.now();
      if (op === 'erase') {
        await tx.delete('ledger');
        await tx.deleteAlarm();
        return {status:200,active:false,erased:true};
      }
      const previous = await tx.get('ledger');
      const ledger = previous ?? {};
      // Migrate v3 in place on the next operation or scheduled alarm.
      // Never convert a v3 grant or pending challenge into a v4 permission.
      let changed = false;
      if ('history' in ledger) {
        delete ledger.history;
        changed = true;
      }
      const obsolete = row => !row.policy?.startsWith('prod-v4:') ||
        (policy && row.policy !== policy);
      if (ledger.pending && (ledger.pending.until <= now || obsolete(ledger.pending))) {
        delete ledger.pending;
        changed = true;
      }
      if (ledger.active && (ledger.active.expiresAt <= now || obsolete(ledger.active))) {
        delete ledger.active;
        changed = true;
      }
      const activeForPolicy = () => !!ledger.active && ledger.active.policy === policy;
      let status = 200;
      if (op === 'prepare') {
        // One short-lived nonce per account; a stale dialog cannot regrant after withdrawal.
        ledger.pending = {challenge:crypto.randomUUID(), policy, until:now + CHALLENGE_MS};
        changed = true;
      } else if (op === 'grant') {
        if (!ledger.pending || challenge !== ledger.pending.challenge ||
            policy !== ledger.pending.policy) status = 409;
        else {
          delete ledger.pending;
          if (!activeForPolicy()) {
            ledger.active = {policy, grantedAt:now, expiresAt:addMonths(now,MONTHS)};
          }
          changed = true;
        }
      } else if (op === 'revoke') {
        if (ledger.active) {
          delete ledger.active;
          changed = true;
        }
        if (ledger.pending) {
          delete ledger.pending;
          changed = true;
        }
      } else if (!['check','status','history','cleanup'].includes(op)) status = 503;
      if (changed || op === 'cleanup') {
        const deadlines = [ledger.pending?.until,ledger.active?.expiresAt].filter(Number.isFinite);
        if (deadlines.length) {
          await tx.put('ledger',ledger);
          await tx.setAlarm(Math.min(...deadlines));
        } else if (previous) {
          await tx.delete('ledger');
          await tx.deleteAlarm();
        }
      }
      const active = activeForPolicy();
      const result = {status,active};
      if (op === 'grant' && active && status === 200) result.policy = ledger.active.policy;
      if (op === 'prepare' && status === 200) result.challenge = ledger.pending.challenge;
      if (op === 'status' || op === 'history') {
        result.current = ledger.active ? {policy:ledger.active.policy,grantedAt:ledger.active.grantedAt,
          expiresAt:ledger.active.expiresAt} : null;
        if (op === 'history') result.history = [];
      }
      return result;
    });
  }
}

// Never pass an untrusted policy string, URI, token, or request body to storage.
export async function consentFor(env, uid, op, policy, challenge) {
  try {
    const namespace = env.AI_CONSENT;
    const id = namespace.idFromName('catbit:consent:v1:' + uid);
    const response = await namespace.get(id).fetch('https://consent.internal/', {
      method:'POST', body:JSON.stringify({op,policy,challenge})
    });
    if (!response.ok) return null;
    const result = await response.json();
    return typeof result?.active === 'boolean' && Number.isInteger(result.status) ? result : null;
  } catch {
    return null;
  }
}
