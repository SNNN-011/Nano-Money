import { WorkflowEntrypoint } from 'cloudflare:workers';
import { runFixture, quotaProbe } from './synthetic.js';
import receipt from './receipt-synthetic.jpg';
export { TestSlots } from './synthetic.js';
export { DailyQuota } from './ratelimit.js';

export {default} from './mobile.js';

// HTTP traffic cannot trigger the historical synthetic workflow.
const once = { retries: { limit: 0, delay: '1 second' }, timeout: '40 seconds' };
export class DeepSeekStaging extends WorkflowEntrypoint {
  async run(event, step) {
    if (event.payload?.mode === 'quota') {
      return step.do('quota-only', once, () => quotaProbe(this.env.DAILY_QUOTA));
    }
    if (event.payload?.mode !== 'vikey-pair-v2' || !this.env.VIKEY_API_KEY?.trim()) {
      return {status:'not-ready'};
    }
    const chat = await step.do('synthetic-chat', once, () => runFixture(this.env,'chat'));
    // Avoid spending a second credit on auth/configuration errors.
    if (!['passed','review'].includes(chat.status)) return {chat, receipt:{status:'not-started'}};
    const photo = await step.do('synthetic-receipt', once, () => runFixture(this.env,'receipt',receipt));
    return {chat,receipt:photo};
  }
}
