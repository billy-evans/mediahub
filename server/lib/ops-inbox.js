'use strict';

const express = require('express');
const path = require('path');

const SETTINGS_KEY = 'ops_inbox_state';
const ID_RE = /^[a-zA-Z0-9_-]{1,64}$/;
const MAX_NEEDS = 50;
const MAX_QUESTIONS = 50;
const MAX_NOTES = 50;
const MAX_UPDATES = 100;
const MAX_TEXT_LEN = 2000;
const MAX_SWARM_CONTEXT_LEN = 6000;

const DEFAULT_OPS_INBOX_STATE = Object.freeze({
  needs: [],
  questions: [],
  notes: [],
  updates: [],
  swarmContext: ''
});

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

function normalizeNeed(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const title = cleanStr(raw.title, 200);
  if (!title) return null;
  return {
    id: sanitizeId(raw.id) || makeId('need'),
    title,
    detail: cleanStr(raw.detail, MAX_TEXT_LEN),
    optional: Boolean(raw.optional),
    createdAt: cleanIso(raw.createdAt)
  };
}

function normalizeQuestion(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const prompt = cleanStr(raw.prompt, 400);
  if (!prompt) return null;
  const options = Array.isArray(raw.options)
    ? raw.options.map((o) => cleanStr(o, 80)).filter(Boolean).slice(0, 8)
    : [];
  const reply = raw.reply === null || raw.reply === undefined ? null : (cleanStr(raw.reply, MAX_TEXT_LEN) || null);
  return {
    id: sanitizeId(raw.id) || makeId('q'),
    prompt,
    options,
    reply,
    repliedAt: reply ? cleanIso(raw.repliedAt) : null,
    createdAt: cleanIso(raw.createdAt)
  };
}

function normalizeNote(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const text = cleanStr(raw.text, MAX_TEXT_LEN);
  if (!text) return null;
  return {
    id: sanitizeId(raw.id) || makeId('note'),
    text,
    ack: Boolean(raw.ack),
    createdAt: cleanIso(raw.createdAt)
  };
}

function normalizeUpdate(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const summary = cleanStr(raw.summary, MAX_TEXT_LEN);
  if (!summary) return null;
  return {
    id: sanitizeId(raw.id) || makeId('upd'),
    version: cleanStr(raw.version, 40) || 'update',
    summary,
    optional: Boolean(raw.optional),
    rollbackCmd: cleanStr(raw.rollbackCmd, 500),
    createdAt: cleanIso(raw.createdAt)
  };
}

function normalizeState(raw) {
  const src = raw && typeof raw === 'object' ? raw : {};
  return {
    needs: Array.isArray(src.needs) ? src.needs.map(normalizeNeed).filter(Boolean).slice(0, MAX_NEEDS) : [],
    questions: Array.isArray(src.questions) ? src.questions.map(normalizeQuestion).filter(Boolean).slice(0, MAX_QUESTIONS) : [],
    notes: Array.isArray(src.notes) ? src.notes.map(normalizeNote).filter(Boolean).slice(0, MAX_NOTES) : [],
    updates: Array.isArray(src.updates) ? src.updates.map(normalizeUpdate).filter(Boolean).slice(0, MAX_UPDATES) : [],
    swarmContext: cleanStr(src.swarmContext, MAX_SWARM_CONTEXT_LEN)
  };
}

function computeSummary(state) {
  const s = state || DEFAULT_OPS_INBOX_STATE;
  return {
    openNeeds: (s.needs || []).length,
    unansweredQuestions: (s.questions || []).filter((q) => !q.reply).length,
    unreadNotes: (s.notes || []).filter((n) => !n.ack).length
  };
}

function createOpsInboxRouter(deps = {}) {
  const pool = deps.pool;
  const requireAdmin = deps.requireAdmin || ((_req, _res, next) => next());
  const logAuditEvent = deps.logAuditEvent || (async () => {});
  const publicDir = deps.publicDir || path.join(__dirname, '..', 'public');

  const router = express.Router();

  async function readState() {
    if (!pool) return normalizeState(DEFAULT_OPS_INBOX_STATE);
    try {
      const { rows } = await pool.query(
        'SELECT value FROM system_settings WHERE key = $1 LIMIT 1',
        [SETTINGS_KEY]
      );
      if (rows.length && rows[0].value) {
        return normalizeState(rows[0].value);
      }
    } catch (_) {}
    return normalizeState(DEFAULT_OPS_INBOX_STATE);
  }

  async function writeState(state) {
    const clean = normalizeState(state);
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ($1, $2::jsonb, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [SETTINGS_KEY, JSON.stringify(clean)]
    );
    return clean;
  }

  function noStore(_req, res, next) {
    res.setHeader('Cache-Control', 'no-store');
    next();
  }

  // Static page (auth handled cleanly in JS; no private data in HTML)
  router.get('/inbox', (_req, res) => {
    res.sendFile(path.join(publicDir, 'inbox.html'));
  });
  router.get('/inbox.html', (_req, res) => {
    res.sendFile(path.join(publicDir, 'inbox.html'));
  });

  // Read full Ops Inbox state + badge counts
  router.get('/api/inbox', requireAdmin, noStore, async (_req, res) => {
    try {
      const state = await readState();
      res.json({ ...state, summary: computeSummary(state) });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Mark a "Needs From You" item done (removes from active needs)
  router.post('/api/inbox/needs/:id/done', requireAdmin, noStore, async (req, res) => {
    try {
      const id = sanitizeId(req.params.id);
      if (!id) return res.status(400).json({ error: 'Invalid need id' });
      const state = await readState();
      const nextNeeds = state.needs.filter((n) => n.id !== id);
      if (nextNeeds.length === state.needs.length) {
        return res.status(404).json({ error: 'Need item not found' });
      }
      const saved = await writeState({ ...state, needs: nextNeeds });
      await logAuditEvent(req, 'OPS_INBOX_NEED_DONE', `Marked inbox need "${id}" done`).catch(() => {});
      res.json({ ok: true, ...saved, summary: computeSummary(saved) });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Save reply to a question (quick-tap option chip or free text)
  router.post('/api/inbox/questions/:id/reply', requireAdmin, noStore, async (req, res) => {
    try {
      const id = sanitizeId(req.params.id);
      if (!id) return res.status(400).json({ error: 'Invalid question id' });
      const reply = cleanStr(req.body?.reply, MAX_TEXT_LEN);
      if (!reply) return res.status(400).json({ error: 'Reply text is required' });

      const state = await readState();
      const idx = state.questions.findIndex((q) => q.id === id);
      if (idx < 0) return res.status(404).json({ error: 'Question not found' });

      const nextQuestions = [...state.questions];
      nextQuestions[idx] = {
        ...nextQuestions[idx],
        reply,
        repliedAt: new Date().toISOString()
      };
      const saved = await writeState({ ...state, questions: nextQuestions });
      await logAuditEvent(req, 'OPS_INBOX_QUESTION_REPLY', `Replied to inbox question "${id}"`).catch(() => {});
      res.json({ ok: true, ...saved, summary: computeSummary(saved) });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Drop a free-form note / request / priority
  router.post('/api/inbox/notes', requireAdmin, noStore, async (req, res) => {
    try {
      const text = cleanStr(req.body?.text, MAX_TEXT_LEN);
      if (!text) return res.status(400).json({ error: 'Note text is required' });

      const state = await readState();
      const note = normalizeNote({
        id: makeId('note'),
        text,
        ack: false,
        createdAt: new Date().toISOString()
      });
      const saved = await writeState({ ...state, notes: [note, ...state.notes].slice(0, MAX_NOTES) });
      await logAuditEvent(req, 'OPS_INBOX_NOTE_ADD', 'Added note to Ops Inbox').catch(() => {});
      res.json({ ok: true, note, ...saved, summary: computeSummary(saved) });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Delete a note
  router.delete('/api/inbox/notes/:id', requireAdmin, noStore, async (req, res) => {
    try {
      const id = sanitizeId(req.params.id);
      if (!id) return res.status(400).json({ error: 'Invalid note id' });
      const state = await readState();
      const nextNotes = state.notes.filter((n) => n.id !== id);
      if (nextNotes.length === state.notes.length) {
        return res.status(404).json({ error: 'Note not found' });
      }
      const saved = await writeState({ ...state, notes: nextNotes });
      res.json({ ok: true, ...saved, summary: computeSummary(saved) });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Push a new release/update entry
  router.post('/api/inbox/updates', requireAdmin, noStore, async (req, res) => {
    try {
      const update = normalizeUpdate({
        id: req.body?.id,
        version: req.body?.version,
        summary: req.body?.summary,
        optional: req.body?.optional,
        rollbackCmd: req.body?.rollbackCmd,
        createdAt: new Date().toISOString()
      });
      if (!update) return res.status(400).json({ error: 'Update summary is required' });

      const state = await readState();
      const saved = await writeState({ ...state, updates: [update, ...state.updates].slice(0, MAX_UPDATES) });
      res.json({ ok: true, update, ...saved, summary: computeSummary(saved) });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  // Replace full Ops Inbox state (admin/swarm sync)
  router.put('/api/inbox/state', requireAdmin, noStore, async (req, res) => {
    try {
      if (!req.body || typeof req.body !== 'object' || Array.isArray(req.body)) {
        return res.status(400).json({ error: 'State object is required' });
      }
      const saved = await writeState(req.body);
      res.json({ ok: true, ...saved, summary: computeSummary(saved) });
    } catch (err) {
      res.status(500).json({ error: err.message });
    }
  });

  return {
    router,
    readState,
    writeState
  };
}

module.exports = {
  SETTINGS_KEY,
  ID_RE,
  MAX_NEEDS,
  MAX_QUESTIONS,
  MAX_NOTES,
  MAX_UPDATES,
  DEFAULT_OPS_INBOX_STATE,
  sanitizeId,
  normalizeState,
  computeSummary,
  createOpsInboxRouter
};
