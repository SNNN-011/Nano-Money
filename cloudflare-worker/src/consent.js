// Only the private Durable Object binding can access this class.
// Each account has a separate object. The worker sends neither credentials nor payloads.
const DAY = 86_400_000;
const CHALLENGE_MS = 5 * 60_000;

// prod-v3 binds the disclosure and app to these retention periods.
// Changing these values also requires new user notices and a policy revision.
const settings = {months:12, days:90};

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
      const ledger = previous ?? {history: []};
      let changed = false;
      if (ledger.pending && ledger.pending.until <= now) {
        delete ledger.pending;
        changed = true;
      }
      const close = (at, reason) => {
        const active = ledger.active;
        if (active && active.historyDays > 0) {
          ledger.history.push({policy:active.policy, grantedAt:active.grantedAt,
            endedAt:at, reason, purgeAt:at + active.historyDays * DAY});
        }
        delete ledger.active;
        changed = true;
      };
      if (ledger.active && ledger.active.expiresAt <= now) close(ledger.active.expiresAt, 'expired');
      const kept = ledger.history.filter(row => row.purgeAt > now);
      if (kept.length !== ledger.history.length) {
        ledger.history = kept;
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
        else if (!activeForPolicy() && ledger.history.length >= 128) status = 429;
        else {
          delete ledger.pending;
          if (!activeForPolicy()) {
            if (ledger.active) close(now, 'replaced');
            ledger.active = {policy, grantedAt:now, expiresAt:addMonths(now,settings.months),
              historyDays:settings.days};
          }
          changed = true;
        }
      } else if (op === 'revoke') {
        if (ledger.active) close(now, 'revoked');
        if (ledger.pending) {
          delete ledger.pending;
          changed = true;
        }
      } else if (!['check','status','history','cleanup'].includes(op)) status = 503;
      if (changed || op === 'cleanup') {
        const deadlines = [ledger.pending?.until,ledger.active?.expiresAt,
          ...ledger.history.map(row=>row.purgeAt)].filter(Number.isFinite);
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
        if (op === 'history') result.history = ledger.history.map(({policy,grantedAt,endedAt,reason}) =>
          ({policy,grantedAt,endedAt,reason}));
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
