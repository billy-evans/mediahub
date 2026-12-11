'use strict';

/**
 * Unit-level verification for the Discord notifier with a fully mocked fetch.
 * Proves credential parsing, guild member lookup, DM channel creation, message
 * delivery, chunking and error propagation without needing a live token.
 *
 * Run: node tests/discord-notifier.test.js
 */

const assert = require('node:assert');
const fs = require('fs');
const path = require('path');

const ROOT = path.join(__dirname, '..');
const TARGET_CACHE = path.join(ROOT, 'data', 'discord-target.json');

// Start each run from a clean cache so lookup paths are actually exercised.
if (fs.existsSync(TARGET_CACHE)) fs.unlinkSync(TARGET_CACHE);

// These checks prove the *lookup* paths (guild search, then member paging).
// Passing targetUserId: '' explicitly overrides the production value pinned in
// .env.discord, otherwise the notifier would short-circuit to the env id.
const LOOKUP_TARGET = { targetUserId: '' };

const { DiscordNotifier } = require('../lib/discord-notifier');

const calls = [];
let scenario = 'member_search';

global.fetch = async (url, init = {}) => {
  const endpoint = url.replace('https://discord.com/api/v10', '');
  calls.push({ endpoint, method: init.method || 'GET', body: init.body ? JSON.parse(init.body) : null });

  const json = (status, payload) => ({
    ok: status >= 200 && status < 300,
    status,
    statusText: String(status),
    text: async () => JSON.stringify(payload)
  });

  if (endpoint === '/users/@me') return json(200, { id: 'bot-1', username: 'mediahub-bot' });
  if (endpoint === '/users/@me/guilds') return json(200, [{ id: 'g1', name: 'Guild One' }, { id: 'g2', name: 'Guild Two' }]);
  if (endpoint.startsWith('/guilds/g1/members/search')) {
    if (scenario === 'no_search') return json(403, { message: 'Missing Access', code: 50001 });
    return json(200, [{ user: { id: 'u1', username: 'someone_else' } }]);
  }
  if (endpoint.startsWith('/guilds/g2/members/search')) {
    if (scenario === 'no_search') return json(403, { message: 'Missing Access', code: 50001 });
    return json(200, [{ user: { id: 'u2', username: 'example_operator' } }]);
  }
  if (endpoint.startsWith('/guilds/g1/members?') || endpoint.startsWith('/guilds/g2/members?')) {
    if (scenario === 'no_search') {
      return json(200, [{ user: { id: 'u2', username: 'example_operator' } }]);
    }
    return json(200, []);
  }
  if (endpoint === '/users/@me/channels') return json(200, { id: 'dm-1' });
  if (endpoint === '/channels/dm-1/messages') return json(200, { id: 'msg-1' });
  return json(404, { message: 'unexpected endpoint' });
};

function silence() {
  return { log() {}, warn() {}, error() {} };
}

(async () => {
  const results = [];
  const check = (name, fn) => {
    try {
      fn();
      results.push({ name, ok: true });
    } catch (err) {
      results.push({ name, ok: false, error: err.message });
    }
  };

  // 1. member search across guilds resolves the operator
  {
    scenario = 'member_search';
    calls.length = 0;
    const n = new DiscordNotifier({ token: 'T', targetUsername: 'example_operator', logger: silence(), ...LOOKUP_TARGET });
    await n.send('hello operator');
    check('resolves target via guild member search', () => {
      const target = n.resolvedUser;
      assert.equal(target.id, 'u2');
      assert.equal(target.username, 'example_operator');
      assert.equal(target.source, 'member_search');
    });
    check('creates DM channel and posts message', () => {
      const dm = calls.find((c) => c.endpoint === '/users/@me/channels');
      assert.ok(dm, 'DM channel call missing');
      assert.deepEqual(dm.body, { recipient_id: 'u2' });
      const msg = calls.find((c) => c.endpoint === '/channels/dm-1/messages');
      assert.ok(msg, 'message call missing');
      assert.equal(msg.body.content, 'hello operator');
    });
    check('caches resolved target for later runs', () => {
      const cached = JSON.parse(fs.readFileSync(TARGET_CACHE, 'utf8'));
      assert.equal(cached.id, 'u2');
    });
  }

  // 2. privileged intent unavailable -> falls back to member enumeration
  {
    scenario = 'no_search';
    calls.length = 0;
    if (fs.existsSync(TARGET_CACHE)) fs.unlinkSync(TARGET_CACHE);
    const n = new DiscordNotifier({ token: 'T', targetUsername: 'example_operator', logger: silence(), ...LOOKUP_TARGET });
    await n.send('fallback path');
    check('falls back to member enumeration when search is forbidden', () => {
      assert.equal(n.resolvedUser.id, 'u2');
      assert.equal(n.resolvedUser.source, 'member_page');
    });
  }

  // 3. long content is chunked under Discord's 2000-char limit
  {
    scenario = 'member_search';
    calls.length = 0;
    const n = new DiscordNotifier({ token: 'T', targetUsername: 'example_operator', targetUserId: 'u2', logger: silence() });
    await n.send('x'.repeat(4200));
    check('chunks long messages', () => {
      const msgs = calls.filter((c) => c.endpoint === '/channels/dm-1/messages');
      assert.equal(msgs.length, 3);
      for (const m of msgs) assert.ok(m.body.content.length <= 2000);
    });
  }

  // 4. HTTP failures propagate with status
  {
    scenario = 'member_search';
    const n = new DiscordNotifier({ token: 'T', targetUsername: 'example_operator', targetUserId: 'u2', logger: silence() });
    const originalFetch = global.fetch;
    global.fetch = async () => ({
      ok: false, status: 401, statusText: 'Unauthorized', text: async () => JSON.stringify({ message: '401: Unauthorized' })
    });
    let thrown = null;
    try {
      await n.send('will fail');
    } catch (err) {
      thrown = err;
    }
    global.fetch = originalFetch;
    check('propagates Discord HTTP errors', () => {
      assert.ok(thrown, 'expected an error');
      assert.equal(thrown.status, 401);
      assert.match(thrown.message, /Unauthorized/);
    });
  }

  // 5. missing token is a loud configuration error
  {
    const n = new DiscordNotifier({ token: '', logger: silence() });
    let thrown = null;
    try {
      await n.send('nope');
    } catch (err) {
      thrown = err;
    }
    check('rejects missing bot token', () => {
      assert.ok(thrown);
      assert.equal(n.configured, false);
      assert.match(thrown.message, /DISCORD_BOT_TOKEN/);
    });
  }

  const failed = results.filter((r) => !r.ok);
  for (const r of results) console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name}${r.ok ? '' : ` — ${r.error}`}`);

  // Never leave the mocked 'u2' fixture behind: the real notifier reads this
  // cache first, so a stale fixture would redirect production DMs.
  if (fs.existsSync(TARGET_CACHE)) fs.unlinkSync(TARGET_CACHE);

  if (failed.length) {
    console.error(`\n${failed.length}/${results.length} checks failed`);
    process.exit(1);
  }
  console.log(`\nAll ${results.length} notifier checks passed.`);
})().catch((err) => {
  console.error(err);
  process.exit(1);
});
