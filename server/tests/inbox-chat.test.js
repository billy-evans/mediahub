'use strict';

const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const express = require('express');
const {
  createInboxChatRouter,
  CHATS_SETTINGS_KEY,
  SECRETS_SETTINGS_KEY,
  DEFAULT_MODEL,
  MAX_THREADS,
  MAX_MESSAGES_PER_THREAD
} = require('../lib/inbox-chat');
const { SETTINGS_KEY: INBOX_SETTINGS_KEY } = require('../lib/ops-inbox');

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

function createMockPool(initial = {}) {
  const store = new Map(Object.entries(initial));
  return {
    store,
    async query(sql, params = []) {
      const s = String(sql).trim();
      if (s.startsWith('SELECT value FROM system_settings')) {
        const key = params[0];
        if (!store.has(key)) return { rows: [] };
        return { rows: [{ value: store.get(key) }] };
      }
      if (s.startsWith('INSERT INTO system_settings')) {
        const key = params[0];
        const val = typeof params[1] === 'string' ? JSON.parse(params[1]) : params[1];
        store.set(key, val);
        return { rows: [] };
      }
      return { rows: [] };
    }
  };
}

async function withServer(router, fn) {
  const app = express();
  app.use(express.json());
  app.use(router);
  const server = await new Promise((resolve) => {
    const s = app.listen(0, '127.0.0.1', () => resolve(s));
  });
  const port = server.address().port;
  const baseUrl = `http://127.0.0.1:${port}`;
  try {
    await fn(baseUrl);
  } finally {
    await new Promise((resolve) => server.close(resolve));
  }
}

(async () => {
  await test('Auth gating rejects non-admin requests with 403 and sets Cache-Control: no-store on admin responses', async () => {
    const pool = createMockPool();
    const requireAdmin = (req, res, next) => {
      if (req.headers['x-admin'] === '1') return next();
      return res.status(403).json({ error: 'Admin required' });
    };
    const { router } = createInboxChatRouter({ pool, requireAdmin, envApiKeyFn: () => '' });
    await withServer(router, async (base) => {
      const denied = await fetch(`${base}/api/inbox/chats`);
      assert.strictEqual(denied.status, 403);

      const allowed = await fetch(`${base}/api/inbox/chats`, { headers: { 'x-admin': '1' } });
      assert.strictEqual(allowed.status, 200);
      assert.strictEqual(allowed.headers.get('cache-control'), 'no-store');
      const data = await allowed.json();
      assert.strictEqual(data.configured, false);
      assert.strictEqual(data.model, DEFAULT_MODEL);
      assert.deepStrictEqual(data.threads, []);
    });
  });

  await test('PUT /api/inbox/chat/config stores key in ops_inbox_secrets and NEVER returns raw key', async () => {
    const pool = createMockPool();
    const SECRET = 'AIzaSyTEST-NEVER-LEAK-KEY-987654';
    const { router } = createInboxChatRouter({ pool, envApiKeyFn: () => '' });
    await withServer(router, async (base) => {
      const putRes = await fetch(`${base}/api/inbox/chat/config`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ apiKey: SECRET })
      });
      assert.strictEqual(putRes.status, 200);
      const putText = await putRes.text();
      assert.ok(!putText.includes(SECRET), 'PUT response must never leak raw API key');
      const putData = JSON.parse(putText);
      assert.strictEqual(putData.ok, true);
      assert.strictEqual(putData.configured, true);
      assert.strictEqual(pool.store.get(SECRETS_SETTINGS_KEY).geminiApiKey, SECRET);

      const getRes = await fetch(`${base}/api/inbox/chats`);
      const getText = await getRes.text();
      assert.ok(!getText.includes(SECRET), 'GET /api/inbox/chats must never leak raw API key');
      const getData = JSON.parse(getText);
      assert.strictEqual(getData.configured, true);

      // Clearing override falls back to empty env key -> configured: false
      const clearRes = await fetch(`${base}/api/inbox/chat/config`, {
        method: 'PUT',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ apiKey: '' })
      });
      const clearData = await clearRes.json();
      assert.strictEqual(clearData.ok, true);
      assert.strictEqual(clearData.configured, false);
    });
  });

  await test('Thread CRUD, Gemini payload injection (swarmContext + health + inbox), redaction on error, and send-to-swarm', async () => {
    const SECRET = 'AIzaSyMOCK-SECRET-KEY-12345';
    const pool = createMockPool({
      [INBOX_SETTINGS_KEY]: {
        needs: [{ id: 'n1', title: 'Approve v3.2.0', detail: '', optional: false, createdAt: '2026-12-31T00:00:00Z' }],
        questions: [],
        notes: [],
        updates: [{ id: 'u1', version: 'v3.1.0', summary: 'Emulator & Mobile Cinema', optional: false, rollbackCmd: '', createdAt: '2026-12-31T00:00:00Z' }],
        swarmContext: 'MediaHub v3.2.0 flagship release active across 6 platforms.'
      }
    });

    const geminiCalls = [];
    const mockFetch = async (url, init) => {
      geminiCalls.push({ url, init });
      const body = JSON.parse(init.body);
      if (body.contents.some((c) => c.parts[0].text.includes('TRIGGER_ERR'))) {
        return {
          ok: false,
          status: 500,
          json: async () => ({ error: { message: `Upstream error for key=${SECRET}` } })
        };
      }
      return {
        ok: true,
        status: 200,
        json: async () => ({
          candidates: [{ content: { parts: [{ text: 'All 6 platforms are healthy and synced!' }] } }]
        })
      };
    };

    const { router } = createInboxChatRouter({
      pool,
      fetchFn: mockFetch,
      envApiKeyFn: () => SECRET,
      getHealthSnapshot: async () => ({ ok: true, uptimeSec: 420, dbOk: true })
    });

    await withServer(router, async (base) => {
      // Create thread
      const createRes = await fetch(`${base}/api/inbox/chats`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ title: 'New Chat' })
      });
      assert.strictEqual(createRes.status, 200);
      const created = await createRes.json();
      assert.strictEqual(created.ok, true);
      const threadId = created.thread.id;

      // Send message -> calls Gemini with x-goog-api-key + systemInstruction
      const msgRes = await fetch(`${base}/api/inbox/chats/${threadId}/message`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text: 'How is MediaHub looking?' })
      });
      assert.strictEqual(msgRes.status, 200);
      const msgData = await msgRes.json();
      assert.strictEqual(msgData.ok, true);
      assert.strictEqual(msgData.reply.role, 'model');
      assert.strictEqual(msgData.reply.text, 'All 6 platforms are healthy and synced!');
      assert.strictEqual(msgData.thread.title, 'How is MediaHub looking?');
      assert.strictEqual(msgData.thread.messages.length, 2);

      assert.strictEqual(geminiCalls.length, 1);
      assert.ok(geminiCalls[0].url.includes('generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent'));
      assert.strictEqual(geminiCalls[0].init.headers['x-goog-api-key'], SECRET);
      assert.ok(geminiCalls[0].init.signal, 'Expected AbortSignal timeout');
      const sentBody = JSON.parse(geminiCalls[0].init.body);
      const sysText = sentBody.systemInstruction.parts[0].text;
      assert.ok(sysText.includes('MediaHub v3.2.0 flagship release'), 'Should inject swarmContext');
      assert.ok(sysText.includes('uptimeSec=420'), 'Should inject live health');
      assert.ok(sysText.includes('Approve v3.2.0'), 'Should inject open needs');

      // Error redacts API key
      const errRes = await fetch(`${base}/api/inbox/chats/${threadId}/message`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text: 'TRIGGER_ERR' })
      });
      assert.strictEqual(errRes.status, 502);
      const errText = await errRes.text();
      assert.ok(!errText.includes(SECRET), 'Error response must redact API key');
      assert.ok(errText.includes('[REDACTED]'));

      // Send to backend swarm
      const handoffRes = await fetch(`${base}/api/inbox/chats/${threadId}/send-to-swarm`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ messageId: msgData.reply.id })
      });
      assert.strictEqual(handoffRes.status, 200);
      const handoff = await handoffRes.json();
      assert.strictEqual(handoff.ok, true);
      assert.ok(handoff.note.text.startsWith('[FROM FRONTEND GEMINI] '));
      const storedInbox = pool.store.get(INBOX_SETTINGS_KEY);
      assert.strictEqual(storedInbox.notes.length, 1);
      assert.strictEqual(storedInbox.notes[0].text, handoff.note.text);

      // Delete thread
      const delRes = await fetch(`${base}/api/inbox/chats/${threadId}`, { method: 'DELETE' });
      assert.strictEqual(delRes.status, 200);
      const delData = await delRes.json();
      assert.strictEqual(delData.ok, true);
      assert.strictEqual(delData.threads.length, 0);
    });
  });

  await test('Unconfigured chat returns clean 400 and enforces thread/message caps & strict ID validation', async () => {
    const existingThreads = Array.from({ length: MAX_THREADS + 5 }, (_, i) => ({
      id: `chat-${i}`,
      title: `Thread ${i}`,
      updatedAt: '2026-12-31T00:00:00Z',
      messages: Array.from({ length: MAX_MESSAGES_PER_THREAD + 10 }, (__, j) => ({
        id: `m-${j}`,
        role: j % 2 === 0 ? 'user' : 'model',
        text: `Message ${j}`,
        createdAt: '2026-12-31T00:00:00Z'
      }))
    }));
    const pool = createMockPool({
      [CHATS_SETTINGS_KEY]: { threads: existingThreads }
    });
    const { router } = createInboxChatRouter({ pool, envApiKeyFn: () => '' });

    await withServer(router, async (base) => {
      const getRes = await fetch(`${base}/api/inbox/chats`);
      const data = await getRes.json();
      assert.strictEqual(data.threads.length, MAX_THREADS);
      assert.strictEqual(data.threads[0].messages.length, MAX_MESSAGES_PER_THREAD);

      const unconfRes = await fetch(`${base}/api/inbox/chats/chat-0/message`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text: 'Hello' })
      });
      assert.strictEqual(unconfRes.status, 400);

      const badIdRes = await fetch(`${base}/api/inbox/chats/bad..id!$/message`, {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text: 'Hello' })
      });
      assert.strictEqual(badIdRes.status, 400);
    });
  });

  await test('public/inbox.html inline script parses cleanly with vm.Script and contains Gemini Chat UI hooks', async () => {
    const html = fs.readFileSync(path.join(__dirname, '..', 'public', 'inbox.html'), 'utf8');
    assert.ok(html.includes('id="geminiChatPanel"'), 'Missing geminiChatPanel');
    assert.ok(html.includes('id="chatKeyDrawer"'), 'Missing chatKeyDrawer');
    assert.ok(html.includes('data-send-to-swarm'), 'Missing Send to Backend Swarm button');
    assert.ok(html.includes('apple-mobile-web-app-capable'), 'Missing iOS PWA meta');

    const matches = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)];
    assert.ok(matches.length > 0, 'Expected inline script block in inbox.html');
    for (const m of matches) {
      new vm.Script(m[1], { filename: 'public/inbox.html' });
    }
  });

  console.log(`\n${passed}/${passed + failed} inbox-chat tests passed.`);
  if (failed > 0) process.exit(1);
})();
