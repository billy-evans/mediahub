'use strict';

const express = require('express');
const {
  SETTINGS_KEY: INBOX_SETTINGS_KEY,
  MAX_NOTES,
  normalizeState: normalizeInboxState,
  computeSummary
} = require('./ops-inbox');

const CHATS_SETTINGS_KEY = 'ops_inbox_chats';
const SECRETS_SETTINGS_KEY = 'ops_inbox_secrets';
const DEFAULT_MODEL = 'gemini-2.5-flash';
const MAX_THREADS = 20;
const MAX_MESSAGES_PER_THREAD = 60;
const MAX_MESSAGE_LEN = 4000;
const MAX_NOTE_LEN = 2000;
const DEFAULT_TIMEOUT_MS = 20000;
const ID_RE = /^[a-zA-Z0-9_-]{1,64}$/;

function sanitizeId(raw) {
  const s = String(raw || '').trim();
  return ID_RE.test(s) ? s : '';
}

function makeId(prefix) {
  const rand = Math.random().toString(36).slice(2, 8);
  return `${prefix}-${Date.now()}-${rand}`.slice(0, 64);
}

function cleanStr(val, maxLen = 200) {
  if (typeof val !== 'string') return '';
  return val.trim().slice(0, maxLen);
}

function cleanIso(val) {
  if (typeof val === 'string' && val.trim()) return val.trim().slice(0, 40);
  return new Date().toISOString();
}

function normalizeMessage(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const role = raw.role === 'model' ? 'model' : (raw.role === 'user' ? 'user' : '');
  const text = cleanStr(raw.text, MAX_MESSAGE_LEN);
  if (!role || !text) return null;
  return {
    id: sanitizeId(raw.id) || makeId('msg'),
    role,
    text,
    createdAt: cleanIso(raw.createdAt)
  };
}

function normalizeThread(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const id = sanitizeId(raw.id) || makeId('chat');
  const title = cleanStr(raw.title, 120) || 'New Chat';
  const messages = Array.isArray(raw.messages)
    ? raw.messages.map(normalizeMessage).filter(Boolean).slice(-MAX_MESSAGES_PER_THREAD)
    : [];
  const lastMsgAt = messages.length ? messages[messages.length - 1].createdAt : null;
  return {
    id,
    title,
    updatedAt: cleanIso(raw.updatedAt || lastMsgAt),
    messages
  };
}

function normalizeChatsState(raw) {
  const src = raw && typeof raw === 'object' ? raw : {};
  const threads = Array.isArray(src.threads)
    ? src.threads.map(normalizeThread).filter(Boolean).slice(0, MAX_THREADS)
    : [];
  return { threads };
}

function redactSecrets(text, apiKey) {
  let out = String(text || '');
  if (apiKey) {
    out = out.split(apiKey).join('[REDACTED]');
  }
  out = out.replace(/([?&]key=)[^&\s]+/gi, '$1[REDACTED]');
  return out;
}

function buildSystemInstruction({ swarmContext, health, inboxState }) {
  const parts = [
    'You are the MediaHub Ops Assistant — an independent frontend Gemini advisor living inside MediaHub Ops Inbox, bridged to the backend Antigravity engineering swarm.',
    'Be concise, practical, and technically accurate. When the admin asks for code changes, deployments, or server actions, explain clearly and remind them they can click "Send to Backend Swarm" on any message to hand it off.'
  ];
  if (swarmContext) {
    parts.push(`Live Swarm Context:\n${swarmContext}`);
  }
  if (health && typeof health === 'object') {
    parts.push(
      `Live Server Health: ok=${Boolean(health.ok)}, dbOk=${Boolean(health.dbOk)}, uptimeSec=${Number(health.uptimeSec) || 0}`
    );
  }
  if (inboxState && typeof inboxState === 'object') {
    const sum = computeSummary(inboxState);
    const lines = [
      `Ops Inbox Summary: ${sum.openNeeds} open needs, ${sum.unansweredQuestions} unanswered questions, ${sum.unreadNotes} pending notes.`
    ];
    if (Array.isArray(inboxState.needs) && inboxState.needs.length) {
      lines.push(
        'Open Needs: ' + inboxState.needs.slice(0, 5).map((n) => n.title).join('; ')
      );
    }
    if (Array.isArray(inboxState.questions) && inboxState.questions.length) {
      const openQs = inboxState.questions.filter((q) => !q.reply).slice(0, 5);
      if (openQs.length) {
        lines.push('Open Questions: ' + openQs.map((q) => q.prompt).join('; '));
      }
    }
    if (Array.isArray(inboxState.updates) && inboxState.updates.length) {
      lines.push(
        'Recent Updates: ' + inboxState.updates.slice(0, 5).map((u) => `${u.version}: ${u.summary}`).join(' | ')
      );
    }
    parts.push(lines.join('\n'));
  }
  return parts.join('\n\n');
}

function createInboxChatRouter(deps = {}) {
  const pool = deps.pool;
  const requireAdmin = deps.requireAdmin || ((_req, _res, next) => next());
  const logAuditEvent = deps.logAuditEvent || (async () => {});
  const fetchFn = deps.fetchFn || globalThis.fetch;
  const model = cleanStr(deps.model, 80) || DEFAULT_MODEL;
  const timeoutMs = Number.isFinite(deps.timeoutMs) ? Math.max(500, deps.timeoutMs) : DEFAULT_TIMEOUT_MS;
  const getHealthSnapshot = deps.getHealthSnapshot || (async () => ({
    ok: true,
    uptimeSec: Math.round(process.uptime()),
    dbOk: Boolean(pool)
  }));
  const envApiKeyFn = deps.envApiKeyFn || (() => String(process.env.GEMINI_API_KEY || '').trim());

  const router = express.Router();

  function noStore(_req, res, next) {
    res.setHeader('Cache-Control', 'no-store');
    next();
  }

  async function readSetting(key) {
    if (!pool) return null;
    try {
      const { rows } = await pool.query(
        'SELECT value FROM system_settings WHERE key = $1 LIMIT 1',
        [key]
      );
      return rows.length ? rows[0].value : null;
    } catch (_) {
      return null;
    }
  }

  async function writeSetting(key, value) {
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ($1, $2::jsonb, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [key, JSON.stringify(value)]
    );
  }

  async function readChats() {
    const val = await readSetting(CHATS_SETTINGS_KEY);
    return normalizeChatsState(val);
  }

  async function writeChats(state) {
    const clean = normalizeChatsState(state);
    await writeSetting(CHATS_SETTINGS_KEY, clean);
    return clean;
  }

  async function resolveApiKey() {
    const secrets = await readSetting(SECRETS_SETTINGS_KEY);
    const stored = secrets && typeof secrets.geminiApiKey === 'string' ? secrets.geminiApiKey.trim() : '';
    if (stored) return stored;
    return String(envApiKeyFn() || '').trim();
  }

  // GET /api/inbox/chats
  router.get('/api/inbox/chats', requireAdmin, noStore, async (_req, res) => {
    try {
      const [apiKey, state] = await Promise.all([resolveApiKey(), readChats()]);
      res.json({
        configured: Boolean(apiKey),
        model,
        threads: state.threads
      });
    } catch (err) {
      res.status(500).json({ error: redactSecrets(err.message) });
    }
  });

  // POST /api/inbox/chats
  router.post('/api/inbox/chats', requireAdmin, noStore, async (req, res) => {
    try {
      const title = cleanStr(req.body?.title, 120) || 'New Chat';
      const now = new Date().toISOString();
      const thread = normalizeThread({
        id: makeId('chat'),
        title,
        updatedAt: now,
        messages: []
      });
      const state = await readChats();
      const nextThreads = [thread, ...state.threads].slice(0, MAX_THREADS);
      await writeChats({ threads: nextThreads });
      res.json({ ok: true, thread });
    } catch (err) {
      res.status(500).json({ error: redactSecrets(err.message) });
    }
  });

  // DELETE /api/inbox/chats/:id
  router.delete('/api/inbox/chats/:id', requireAdmin, noStore, async (req, res) => {
    try {
      const id = sanitizeId(req.params.id);
      if (!id) return res.status(400).json({ error: 'Invalid chat thread id' });
      const state = await readChats();
      const nextThreads = state.threads.filter((t) => t.id !== id);
      if (nextThreads.length === state.threads.length) {
        return res.status(404).json({ error: 'Chat thread not found' });
      }
      const saved = await writeChats({ threads: nextThreads });
      res.json({ ok: true, threads: saved.threads });
    } catch (err) {
      res.status(500).json({ error: redactSecrets(err.message) });
    }
  });

  // POST /api/inbox/chats/:id/message
  router.post('/api/inbox/chats/:id/message', requireAdmin, noStore, async (req, res) => {
    let apiKey = '';
    try {
      const id = sanitizeId(req.params.id);
      if (!id) return res.status(400).json({ error: 'Invalid chat thread id' });

      const text = cleanStr(req.body?.text, MAX_MESSAGE_LEN);
      if (!text) return res.status(400).json({ error: 'Message text is required' });

      apiKey = await resolveApiKey();
      if (!apiKey) {
        return res.status(400).json({
          error: 'Gemini API key is not configured. Add it in Gemini API Key Settings.'
        });
      }

      if (typeof fetchFn !== 'function') {
        return res.status(500).json({ error: 'Fetch client unavailable' });
      }

      const [chatState, rawInbox, health] = await Promise.all([
        readChats(),
        readSetting(INBOX_SETTINGS_KEY),
        getHealthSnapshot().catch(() => null)
      ]);

      const idx = chatState.threads.findIndex((t) => t.id === id);
      if (idx < 0) return res.status(404).json({ error: 'Chat thread not found' });

      const inboxState = normalizeInboxState(rawInbox || {});
      const thread = chatState.threads[idx];
      const userMsg = normalizeMessage({
        id: makeId('msg'),
        role: 'user',
        text,
        createdAt: new Date().toISOString()
      });

      const historyWindow = [...thread.messages.slice(-24), userMsg].map((m) => ({
        role: m.role === 'model' ? 'model' : 'user',
        parts: [{ text: m.text }]
      }));

      const systemInstruction = buildSystemInstruction({
        swarmContext: inboxState.swarmContext || '',
        health,
        inboxState
      });

      const endpoint = `https://generativelanguage.googleapis.com/v1beta/models/${encodeURIComponent(model)}:generateContent`;
      const geminiRes = await fetchFn(endpoint, {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          'x-goog-api-key': apiKey
        },
        body: JSON.stringify({
          systemInstruction: {
            parts: [{ text: systemInstruction }]
          },
          contents: historyWindow
        }),
        signal: AbortSignal.timeout(timeoutMs)
      });

      const payload = await geminiRes.json().catch(() => ({}));
      if (!geminiRes.ok) {
        const upstreamMsg = payload?.error?.message || `Gemini API returned HTTP ${geminiRes.status}`;
        return res.status(502).json({ error: redactSecrets(upstreamMsg, apiKey) });
      }

      const parts = payload?.candidates?.[0]?.content?.parts;
      const replyText = Array.isArray(parts)
        ? parts.map((p) => (typeof p?.text === 'string' ? p.text : '')).join('').trim()
        : '';

      if (!replyText) {
        return res.status(502).json({ error: 'Gemini returned an empty response.' });
      }

      const replyMsg = normalizeMessage({
        id: makeId('msg'),
        role: 'model',
        text: replyText,
        createdAt: new Date().toISOString()
      });

      const nextTitle = thread.title === 'New Chat'
        ? cleanStr(text.replace(/\s+/g, ' '), 60) || 'New Chat'
        : thread.title;

      const updatedThread = normalizeThread({
        ...thread,
        title: nextTitle,
        updatedAt: replyMsg.createdAt,
        messages: [...thread.messages, userMsg, replyMsg].slice(-MAX_MESSAGES_PER_THREAD)
      });

      const otherThreads = chatState.threads.filter((t) => t.id !== id);
      await writeChats({ threads: [updatedThread, ...otherThreads].slice(0, MAX_THREADS) });

      res.json({ ok: true, thread: updatedThread, reply: replyMsg });
    } catch (err) {
      const msg = err && err.name === 'TimeoutError'
        ? 'Gemini request timed out. Please try again.'
        : redactSecrets(err && err.message ? err.message : 'Chat request failed', apiKey);
      res.status(502).json({ error: msg });
    }
  });

  // POST /api/inbox/chats/:id/send-to-swarm
  router.post('/api/inbox/chats/:id/send-to-swarm', requireAdmin, noStore, async (req, res) => {
    try {
      const id = sanitizeId(req.params.id);
      if (!id) return res.status(400).json({ error: 'Invalid chat thread id' });

      const chatState = await readChats();
      const thread = chatState.threads.find((t) => t.id === id);
      if (!thread) return res.status(404).json({ error: 'Chat thread not found' });

      let sourceText = cleanStr(req.body?.text, MAX_MESSAGE_LEN);
      if (!sourceText && req.body?.messageId) {
        const msgId = sanitizeId(req.body.messageId);
        const found = msgId ? thread.messages.find((m) => m.id === msgId) : null;
        if (!found) return res.status(404).json({ error: 'Message not found in thread' });
        sourceText = found.text;
      }
      if (!sourceText && thread.messages.length) {
        sourceText = thread.messages[thread.messages.length - 1].text;
      }
      if (!sourceText) {
        return res.status(400).json({ error: 'No message text available to send to swarm' });
      }

      const rawInbox = await readSetting(INBOX_SETTINGS_KEY);
      const inboxState = normalizeInboxState(rawInbox || {});
      const noteText = `[FROM FRONTEND GEMINI] ${sourceText}`.slice(0, MAX_NOTE_LEN);
      const note = {
        id: makeId('note'),
        text: noteText,
        ack: false,
        createdAt: new Date().toISOString()
      };
      const nextInbox = normalizeInboxState({
        ...inboxState,
        notes: [note, ...inboxState.notes].slice(0, MAX_NOTES)
      });
      await writeSetting(INBOX_SETTINGS_KEY, nextInbox);
      await logAuditEvent(req, 'OPS_INBOX_CHAT_HANDOFF', `Sent chat message from "${id}" to backend swarm`).catch(() => {});

      res.json({ ok: true, note });
    } catch (err) {
      res.status(500).json({ error: redactSecrets(err.message) });
    }
  });

  // PUT /api/inbox/chat/config
  router.put('/api/inbox/chat/config', requireAdmin, noStore, async (req, res) => {
    try {
      if (typeof req.body?.apiKey !== 'string') {
        return res.status(400).json({ error: 'apiKey string is required' });
      }
      const trimmed = req.body.apiKey.trim().slice(0, 256);
      await writeSetting(SECRETS_SETTINGS_KEY, {
        geminiApiKey: trimmed,
        updatedAt: new Date().toISOString()
      });
      const effectiveKey = await resolveApiKey();
      await logAuditEvent(
        req,
        'OPS_INBOX_CHAT_CONFIG',
        trimmed ? 'Updated Gemini API key override in Ops Inbox' : 'Cleared Gemini API key override in Ops Inbox'
      ).catch(() => {});

      // NEVER return raw apiKey in response
      res.json({ ok: true, configured: Boolean(effectiveKey) });
    } catch (err) {
      res.status(500).json({ error: redactSecrets(err.message) });
    }
  });

  return {
    router,
    readChats,
    writeChats,
    resolveApiKey
  };
}

module.exports = {
  CHATS_SETTINGS_KEY,
  SECRETS_SETTINGS_KEY,
  DEFAULT_MODEL,
  MAX_THREADS,
  MAX_MESSAGES_PER_THREAD,
  MAX_MESSAGE_LEN,
  DEFAULT_TIMEOUT_MS,
  ID_RE,
  normalizeChatsState,
  redactSecrets,
  buildSystemInstruction,
  createInboxChatRouter
};
