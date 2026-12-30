'use strict';

const assert = require('node:assert');
const fs = require('node:fs');
const http = require('node:http');
const path = require('node:path');
const vm = require('node:vm');
const express = require('express');
const {
  SETTINGS_KEY,
  MAX_NEEDS,
  MAX_UPDATES,
  sanitizeId,
  normalizeState,
  computeSummary,
  createOpsInboxRouter
} = require('../lib/ops-inbox');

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

function createMockPool() {
  const store = new Map();
  return {
    async query(sql, params = []) {
      const s = String(sql).replace(/\s+/g, ' ').trim();
      if (/^SELECT value FROM system_settings WHERE key = \$1/i.test(s)) {
        const hit = store.get(params[0]);
        return { rows: hit ? [{ value: hit }] : [] };
      }
      if (/^INSERT INTO system_settings/i.test(s)) {
        store.set(params[0], JSON.parse(params[1]));
        return { rows: [], rowCount: 1 };
      }
      return { rows: [], rowCount: 0 };
    }
  };
}

function httpReq(port, method, reqPath, { role, body } = {}) {
  return new Promise((resolve, reject) => {
    const payload = body === undefined ? null : JSON.stringify(body);
    const headers = {};
    if (role) headers['x-test-role'] = role;
    if (payload) {
      headers['Content-Type'] = 'application/json';
      headers['Content-Length'] = Buffer.byteLength(payload);
    }
    const req = http.request({ host: '127.0.0.1', port, method, path: reqPath, headers }, (res) => {
      let data = '';
      res.setEncoding('utf8');
      res.on('data', (c) => { data += c; });
      res.on('end', () => {
        let json = null;
        try { json = JSON.parse(data); } catch (_) {}
        resolve({ status: res.statusCode, headers: res.headers, body: data, json });
      });
    });
    req.on('error', reject);
    if (payload) req.write(payload);
    req.end();
  });
}

(async () => {
  await test('sanitizeId & normalizeState enforce strict IDs, text truncation, and array caps', async () => {
    assert.strictEqual(sanitizeId('need_1-abc'), 'need_1-abc');
    assert.strictEqual(sanitizeId('../etc/passwd'), '');
    assert.strictEqual(sanitizeId('a'.repeat(65)), '');

    const bigNeeds = Array.from({ length: 65 }, (_, i) => ({ id: `n-${i}`, title: `Need ${i}` }));
    const bigUpdates = Array.from({ length: 120 }, (_, i) => ({ id: `u-${i}`, version: `v${i}`, summary: `Update ${i}` }));
    const norm = normalizeState({
      needs: [...bigNeeds, { title: '   ' }],
      questions: [{ id: 'q1', prompt: 'Pick one', options: ['A', 'B', ''], reply: null }],
      notes: [{ id: 'note1', text: 'x'.repeat(2500), ack: false }],
      updates: bigUpdates
    });
    assert.strictEqual(norm.needs.length, MAX_NEEDS);
    assert.strictEqual(norm.updates.length, MAX_UPDATES);
    assert.strictEqual(norm.notes[0].text.length, 2000);
    assert.deepStrictEqual(norm.questions[0].options, ['A', 'B']);
    assert.deepStrictEqual(computeSummary(norm), {
      openNeeds: MAX_NEEDS,
      unansweredQuestions: 1,
      unreadNotes: 1
    });
  });

  const pool = createMockPool();
  const inbox = createOpsInboxRouter({
    pool,
    requireAdmin: (req, res, next) => {
      if (!req.user) return res.status(401).json({ error: 'Authentication required' });
      if (!req.user.isAdmin) return res.status(403).json({ error: 'Admin required' });
      next();
    }
  });
  const app = express();
  app.use(express.json());
  app.use((req, _res, next) => {
    if (req.headers['x-test-role'] === 'admin') req.user = { id: 1, username: 'admin', isAdmin: true };
    else if (req.headers['x-test-role'] === 'user') req.user = { id: 2, username: 'viewer', isAdmin: false };
    next();
  });
  app.use(inbox.router);
  const server = http.createServer(app);
  await new Promise((r) => server.listen(0, '127.0.0.1', r));
  const port = server.address().port;

  try {
    await test('Auth gating rejects anonymous (401) and non-admin (403) callers with no-store header', async () => {
      const r1 = await httpReq(port, 'GET', '/api/inbox');
      assert.strictEqual(r1.status, 401);
      const r2 = await httpReq(port, 'GET', '/api/inbox', { role: 'user' });
      assert.strictEqual(r2.status, 403);
      const r3 = await httpReq(port, 'GET', '/api/inbox', { role: 'admin' });
      assert.strictEqual(r3.status, 200);
      assert.ok(String(r3.headers['cache-control']).includes('no-store'));
      assert.deepStrictEqual(r3.json.summary, { openNeeds: 0, unansweredQuestions: 0, unreadNotes: 0 });
    });

    await test('Full Ops Inbox state, needs/done, questions/reply, notes CRUD, and updates push work end-to-end', async () => {
      const seeded = await httpReq(port, 'PUT', '/api/inbox/state', {
        role: 'admin',
        body: {
          needs: [{ id: 'need-1', title: 'Test Action', detail: 'Verify release', optional: true }],
          questions: [{ id: 'q-os', prompt: 'Preferred laptop OS?', options: ['Linux', 'Windows'] }],
          notes: [],
          updates: []
        }
      });
      assert.strictEqual(seeded.status, 200);
      assert.strictEqual(seeded.json.summary.openNeeds, 1);
      assert.strictEqual(seeded.json.summary.unansweredQuestions, 1);

      const badReply = await httpReq(port, 'POST', '/api/inbox/questions/q-os/reply', {
        role: 'admin',
        body: { reply: '   ' }
      });
      assert.strictEqual(badReply.status, 400);

      const replied = await httpReq(port, 'POST', '/api/inbox/questions/q-os/reply', {
        role: 'admin',
        body: { reply: 'Linux' }
      });
      assert.strictEqual(replied.status, 200);
      assert.strictEqual(replied.json.questions[0].reply, 'Linux');
      assert.ok(replied.json.questions[0].repliedAt);
      assert.strictEqual(replied.json.summary.unansweredQuestions, 0);

      const done = await httpReq(port, 'POST', '/api/inbox/needs/need-1/done', { role: 'admin' });
      assert.strictEqual(done.status, 200);
      assert.strictEqual(done.json.summary.openNeeds, 0);

      const missingDone = await httpReq(port, 'POST', '/api/inbox/needs/need-1/done', { role: 'admin' });
      assert.strictEqual(missingDone.status, 404);

      const addedNote = await httpReq(port, 'POST', '/api/inbox/notes', {
        role: 'admin',
        body: { text: 'Prioritize Firefox polish' }
      });
      assert.strictEqual(addedNote.status, 200);
      assert.strictEqual(addedNote.json.summary.unreadNotes, 1);
      const noteId = addedNote.json.note.id;

      const delNote = await httpReq(port, 'DELETE', `/api/inbox/notes/${encodeURIComponent(noteId)}`, { role: 'admin' });
      assert.strictEqual(delNote.status, 200);
      assert.strictEqual(delNote.json.summary.unreadNotes, 0);

      const upd = await httpReq(port, 'POST', '/api/inbox/updates', {
        role: 'admin',
        body: { version: 'v2.4.0', summary: 'Added Ops Inbox', optional: false, rollbackCmd: 'git revert HEAD' }
      });
      assert.strictEqual(upd.status, 200);
      assert.strictEqual(upd.json.updates.length, 1);
      assert.strictEqual(upd.json.updates[0].rollbackCmd, 'git revert HEAD');
    });
  } finally {
    server.close();
  }

  await test('public/inbox.html inline JS parses cleanly and pairs -webkit-backdrop-filter', async () => {
    const html = fs.readFileSync(path.join(__dirname, '..', 'public', 'inbox.html'), 'utf8');
    const scripts = [...html.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi)];
    assert.ok(scripts.length >= 1);
    scripts.forEach((m, i) => new vm.Script(m[1], { filename: `inbox.html#${i + 1}` }));
    const bf = (html.match(/(?<!-webkit-)backdrop-filter:/g) || []).length;
    const wbf = (html.match(/-webkit-backdrop-filter:/g) || []).length;
    assert.strictEqual(bf, wbf, `backdrop-filter (${bf}) must match -webkit-backdrop-filter (${wbf})`);
    assert.ok(html.includes('document.activeElement'), 'Must preserve focused inputs during poll');
    assert.ok(html.includes('drafts'), 'Must preserve typed drafts across poll');
    assert.ok(html.includes('id="filterUpdatesOptionalBtn"'), 'Missing Optional Only updates filter pill');
    assert.ok(html.includes('e.ctrlKey || e.metaKey'), 'Missing Ctrl/Cmd+Enter submit support');
    assert.strictEqual(SETTINGS_KEY, 'ops_inbox_state');
  });

  console.log(`\n${passed}/${passed + failed} ops-inbox tests passed.`);
  if (failed > 0) process.exit(1);
})();
