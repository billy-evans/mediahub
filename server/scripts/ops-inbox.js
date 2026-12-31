#!/usr/bin/env node
'use strict';

const fs = require('fs');
const path = require('path');
const { Pool } = require('pg');
const {
  SETTINGS_KEY,
  MAX_UPDATES,
  normalizeState,
  computeSummary
} = require('../lib/ops-inbox');
const {
  CHATS_SETTINGS_KEY,
  normalizeChatsState
} = require('../lib/inbox-chat');
const { createNotifier } = require('../lib/notifier');

function loadDotEnv(envPath) {
  if (!fs.existsSync(envPath)) return;
  const lines = fs.readFileSync(envPath, 'utf8').split(/\r?\n/);
  for (const line of lines) {
    const trimmed = line.trim();
    if (!trimmed || trimmed.startsWith('#')) continue;
    const eq = trimmed.indexOf('=');
    if (eq <= 0) continue;
    const key = trimmed.slice(0, eq).trim();
    let val = trimmed.slice(eq + 1).trim();
    if ((val.startsWith('"') && val.endsWith('"')) || (val.startsWith("'") && val.endsWith("'"))) {
      val = val.slice(1, -1);
    }
    if (process.env[key] === undefined) process.env[key] = val;
  }
}

loadDotEnv(path.join(__dirname, '..', '.env'));

function createDbPool() {
  return new Pool({
    host: process.env.PG_HOST || '127.0.0.1',
    port: Number(process.env.PG_PORT) || 5432,
    database: process.env.PG_DB || 'hubdb',
    user: process.env.PG_USER || 'mediahub',
    password: process.env.PG_PASSWORD || ''
  });
}

async function readState(pool) {
  const { rows } = await pool.query(
    'SELECT value FROM system_settings WHERE key = $1 LIMIT 1',
    [SETTINGS_KEY]
  );
  return normalizeState(rows[0]?.value || {});
}

async function writeState(pool, state) {
  const clean = normalizeState(state);
  await pool.query(
    `INSERT INTO system_settings (key, value, updated_at)
     VALUES ($1, $2::jsonb, CURRENT_TIMESTAMP)
     ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
    [SETTINGS_KEY, JSON.stringify(clean)]
  );
  return clean;
}

async function readChatsSummary(pool) {
  const { rows } = await pool.query(
    'SELECT value FROM system_settings WHERE key = $1 LIMIT 1',
    [CHATS_SETTINGS_KEY]
  );
  const state = normalizeChatsState(rows[0]?.value || {});
  return state.threads.map((t) => ({
    id: t.id,
    title: t.title,
    updatedAt: t.updatedAt,
    messageCount: t.messages.length,
    latestMessages: t.messages.slice(-2)
  }));
}

function parseFlags(argv) {
  const out = {};
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a === '--optional') {
      out.optional = true;
    } else if (a === '--notify') {
      out.notify = true;
    } else if (a.startsWith('--') && i + 1 < argv.length) {
      out[a.slice(2)] = argv[++i];
    }
  }
  return out;
}

(async () => {
  const [cmd, ...rest] = process.argv.slice(2);
  if (!cmd || !['read', 'seed', 'push-update', 'ack-notes', 'sync-context'].includes(cmd)) {
    console.error('Usage: node scripts/ops-inbox.js <read|seed <file|->|push-update --version vX --summary "..." [--optional] [--rollback "..."]|ack-notes|sync-context <text|->>');
    process.exit(1);
  }

  const pool = createDbPool();
  try {
    if (cmd === 'read') {
      const [state, chats] = await Promise.all([readState(pool), readChatsSummary(pool)]);
      console.log(JSON.stringify({ ...state, summary: computeSummary(state), chats }, null, 2));
    } else if (cmd === 'sync-context') {
      const text = rest[0] === '-' ? fs.readFileSync(0, 'utf8') : rest.join(' ');
      if (!text || !text.trim()) throw new Error('Provide context text or "-" for stdin');
      const state = await readState(pool);
      const saved = await writeState(pool, { ...state, swarmContext: text.trim() });
      console.log(JSON.stringify({ ok: true, swarmContextLength: saved.swarmContext.length }));
    } else if (cmd === 'seed') {
      const src = rest[0];
      if (!src) throw new Error('Provide JSON file path or "-" for stdin');
      const raw = src === '-' ? fs.readFileSync(0, 'utf8') : fs.readFileSync(src, 'utf8');
      const saved = await writeState(pool, JSON.parse(raw));
      console.log(JSON.stringify({ ok: true, summary: computeSummary(saved) }));
    } else if (cmd === 'push-update') {
      const flags = parseFlags(rest);
      if (!flags.summary) throw new Error('--summary is required');
      const state = await readState(pool);
      const entry = {
        id: `upd-${Date.now()}`,
        version: flags.version || 'update',
        summary: flags.summary,
        optional: Boolean(flags.optional),
        rollbackCmd: flags.rollback || '',
        createdAt: new Date().toISOString()
      };
      const saved = await writeState(pool, {
        ...state,
        updates: [entry, ...state.updates].slice(0, MAX_UPDATES)
      });
      let notifyResult = null;
      if (flags.notify) {
        const notifier = createNotifier();
        notifyResult = await notifier.notifyBuildPublished('mediahub', entry.version, entry.summary);
      }
      console.log(JSON.stringify({ ok: true, update: saved.updates[0], notify: notifyResult, summary: computeSummary(saved) }));
    } else if (cmd === 'ack-notes') {
      const state = await readState(pool);
      const nextNotes = state.notes.map((n) => ({ ...n, ack: true }));
      const saved = await writeState(pool, { ...state, notes: nextNotes });
      console.log(JSON.stringify({ ok: true, acked: nextNotes.length, summary: computeSummary(saved) }));
    }
  } finally {
    await pool.end();
  }
})().catch((err) => {
  console.error(err.message || err);
  process.exit(1);
});
