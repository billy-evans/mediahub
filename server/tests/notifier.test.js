'use strict';

const assert = require('node:assert');
const { createNotifier, DEFAULT_COOLDOWN_MS } = require('../lib/notifier');

let passed = 0;
let failed = 0;

async function test(name, fn) {
  try {
    await fn();
    passed++;
    console.log(`PASS  ${name}`);
  } catch (err) {
    failed++;
    console.error(`FAIL  ${name}\n  ${err && err.stack ? err.stack : err}`);
  }
}

(async () => {
  await test('Unconfigured notifier is a complete no-op and never calls fetch', async () => {
    let fetchCalls = 0;
    const n = createNotifier({
      discordWebhookUrl: '',
      ntfyTopic: '',
      fetchFn: async () => { fetchCalls++; return { ok: true, status: 200 }; }
    });
    assert.strictEqual(n.isConfigured(), false);
    assert.strictEqual(n.startHealthWatchdog(), null);

    const r1 = await n.notify({ key: 'k1', title: 'Test', message: 'Hello' });
    assert.strictEqual(r1.sent, false);
    assert.strictEqual(r1.reason, 'unconfigured');

    const r2 = await n.checkHealth();
    assert.strictEqual(r2.checked, false);
    assert.strictEqual(fetchCalls, 0);
  });

  await test('Sends properly formatted Discord webhook & ntfy payloads with timeout signal', async () => {
    const calls = [];
    const n = createNotifier({
      discordWebhookUrl: 'https://discord.example/api/webhooks/123/abc',
      ntfyTopic: 'mediahub-ops-test',
      ntfyBaseUrl: 'https://ntfy.example',
      nowFn: () => 1_700_000_000_000,
      fetchFn: async (url, init) => {
        calls.push({ url, init });
        return { ok: true, status: 200 };
      }
    });
    assert.strictEqual(n.isConfigured(), true);

    const res = await n.notify({
      key: 'test-alert',
      title: 'Disk Alert',
      message: 'Mount /mnt/media-drive at 7% free',
      severity: 'error'
    });
    assert.strictEqual(res.sent, true);
    assert.strictEqual(calls.length, 2);

    const discordCall = calls.find((c) => c.url.includes('discord.example'));
    const ntfyCall = calls.find((c) => c.url.includes('ntfy.example'));
    assert.ok(discordCall, 'Expected Discord webhook call');
    assert.ok(ntfyCall, 'Expected ntfy call');
    assert.ok(discordCall.init.signal, 'Expected AbortSignal timeout on Discord');
    assert.ok(ntfyCall.init.signal, 'Expected AbortSignal timeout on ntfy');

    const discordBody = JSON.parse(discordCall.init.body);
    assert.strictEqual(discordBody.username, 'MediaHub Ops');
    assert.strictEqual(discordBody.embeds[0].title, 'Disk Alert');
    assert.strictEqual(discordBody.embeds[0].color, 0xef4444);

    assert.strictEqual(ntfyCall.url, 'https://ntfy.example/mediahub-ops-test');
    assert.strictEqual(ntfyCall.init.headers.Title, 'Disk Alert');
    assert.strictEqual(ntfyCall.init.headers.Priority, 'urgent');
    assert.strictEqual(ntfyCall.init.body, 'Mount /mnt/media-drive at 7% free');
  });

  await test('Cooldown suppresses duplicate health alerts within 6h and allows after expiry', async () => {
    let now = 1_700_000_000_000;
    let fetchCalls = 0;
    const n = createNotifier({
      ntfyTopic: 'ops-cooldown',
      nowFn: () => now,
      statDiskFn: (p) => (p === '/' ? { path: '/', freeBytes: 5e9, totalBytes: 100e9, freePercent: 5 } : null),
      latestBackupAgeHoursFn: () => 40.5,
      fetchFn: async () => { fetchCalls++; return { ok: true, status: 200 }; }
    });

    const first = await n.checkHealth();
    assert.strictEqual(first.checked, true);
    assert.strictEqual(first.alerts.length, 2);
    assert.strictEqual(first.alerts[0].result.sent, true);
    assert.strictEqual(first.alerts[1].result.sent, true);
    assert.strictEqual(fetchCalls, 2);

    // 1 hour later -> suppressed by 6h cooldown
    now += 60 * 60 * 1000;
    const second = await n.checkHealth();
    assert.strictEqual(second.alerts[0].result.reason, 'cooldown');
    assert.strictEqual(second.alerts[1].result.reason, 'cooldown');
    assert.strictEqual(fetchCalls, 2);

    // After 6h cooldown -> fires again
    now += DEFAULT_COOLDOWN_MS;
    const third = await n.checkHealth();
    assert.strictEqual(third.alerts[0].result.sent, true);
    assert.strictEqual(third.alerts[1].result.sent, true);
    assert.strictEqual(fetchCalls, 4);
  });

  await test('notifyBuildPublished fires immediately (zero cooldown) and swallows network/timeout errors', async () => {
    let attempts = 0;
    const n = createNotifier({
      discordWebhookUrl: 'https://discord.example/api/webhooks/1/2',
      ntfyTopic: 'ops-releases',
      fetchFn: async () => {
        attempts++;
        throw new Error('Simulated timeout');
      }
    });

    const res = await n.notifyBuildPublished('tv', 'v2.0.0', 'Shared Queue auto-flow');
    assert.strictEqual(res.sent, false);
    assert.strictEqual(attempts, 2);
  });

  await test('Two-channel Discord routing sends ops health to DISCORD_WEBHOOK_URL and releases to DISCORD_MEDIAHUB_WEBHOOK_URL', async () => {
    const calls = [];
    const n = createNotifier({
      discordWebhookUrl: 'https://discord.example/api/webhooks/ops/111',
      discordMediaHubWebhookUrl: 'https://discord.example/api/webhooks/mediahub/222',
      ntfyTopic: '',
      statDiskFn: (p) => (p === '/' ? { path: '/', freeBytes: 2e9, totalBytes: 100e9, freePercent: 2 } : null),
      latestBackupAgeHoursFn: () => 5,
      fetchFn: async (url, init) => {
        calls.push({ url, body: JSON.parse(init.body) });
        return { ok: true, status: 200 };
      }
    });

    await n.checkHealth();
    await n.notifyBuildPublished('desktop', 'v3.2.0', 'Native Gemini Chat + TV Inspector');

    assert.strictEqual(calls.length, 2);
    assert.strictEqual(calls[0].url, 'https://discord.example/api/webhooks/ops/111');
    assert.strictEqual(calls[0].body.username, 'MediaHub Ops');
    assert.strictEqual(calls[1].url, 'https://discord.example/api/webhooks/mediahub/222');
    assert.strictEqual(calls[1].body.username, 'MediaHub Releases');
  });

  await test('DISCORD_MEDIAHUB_WEBHOOK_URL unset falls back to DISCORD_WEBHOOK_URL; mediahub-only config works', async () => {
    const fallbackCalls = [];
    const nFallback = createNotifier({
      discordWebhookUrl: 'https://discord.example/api/webhooks/ops/111',
      discordMediaHubWebhookUrl: '',
      ntfyTopic: '',
      fetchFn: async (url) => { fallbackCalls.push(url); return { ok: true, status: 200 }; }
    });
    const r1 = await nFallback.notifyBuildPublished('mobile', 'v2.0.0', 'Play Store ready');
    assert.strictEqual(r1.sent, true);
    assert.deepStrictEqual(fallbackCalls, ['https://discord.example/api/webhooks/ops/111']);

    const mediaOnlyCalls = [];
    const nMediaOnly = createNotifier({
      discordWebhookUrl: '',
      discordMediaHubWebhookUrl: 'https://discord.example/api/webhooks/mediahub/222',
      ntfyTopic: '',
      fetchFn: async (url) => { mediaOnlyCalls.push(url); return { ok: true, status: 200 }; }
    });
    assert.strictEqual(nMediaOnly.isConfigured(), true);
    const r2 = await nMediaOnly.notifyBuildPublished('tv', 'v3.2.0', 'Release');
    assert.strictEqual(r2.sent, true);
    assert.deepStrictEqual(mediaOnlyCalls, ['https://discord.example/api/webhooks/mediahub/222']);
  });

  console.log(`\n${passed}/${passed + failed} notifier tests passed.`);
  if (failed > 0) process.exit(1);
})();
