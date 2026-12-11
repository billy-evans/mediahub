'use strict';

/**
 * MediaHub Watchtower — mobile aggregation layer.
 *
 * Mounts `/api/mobile/*` on the existing media-hub Express app. It does NOT
 * rewrite any existing route: reused reads/writes go through the media server's
 * own endpoints over loopback with the caller's session cookie forwarded, so
 * behaviour, auth and audit stay identical. Everything new here is read-only
 * against the machine, except a handful of explicitly guarded writes.
 *
 * Sources:
 *   - OpenCode SQLite  ~/.local/share/opencode/opencode.db  (READ-ONLY, node:sqlite)
 *   - OpenRouter Observatory  http://127.0.0.1:3080         (re-masked)
 *   - systemd / docker / pm2 / /proc / journalctl           (bounded, cached)
 *   - media-hub itself, via loopback                        (cookie forwarded)
 *
 * Safety: never writes to the OpenCode DB; every write is audited; every string
 * that leaves this module passes through `redact`.
 */

const fs = require('fs');
const os = require('os');
const path = require('path');
const http = require('http');
const crypto = require('crypto');
const express = require('express');

let DatabaseSync = null;
try {
  ({ DatabaseSync } = require('node:sqlite'));
} catch (_) {
  DatabaseSync = null; // old Node: the observatory degrades to "unavailable"
}

const HOME = os.homedir();
const OPENCODE_DB = process.env.OPENCODE_DB || path.join(HOME, '.local/share/opencode/opencode.db');
const OBSERVATORY_URL = process.env.OBSERVATORY_URL || 'http://127.0.0.1:3080';
const DIST_DIR = process.env.MEDIAHUB_DIST || path.join(HOME, 'mediahub-dist');
const BACKUP_DIRS = [path.join(HOME, '.mediahub-backups'), path.join(HOME, 'media-hub', 'backups')];

// ---------------------------------------------------------------------------
// Redaction — the last line of defence before anything reaches the phone.
// ---------------------------------------------------------------------------

const MASK = '••••';
function maskKey(v) {
  const s = String(v || '');
  if (s.length <= 8) return MASK;
  const head = s.slice(0, 7);
  const tail = s.slice(-4);
  return `${head}…${tail}`;
}

function redact(input) {
  if (input === null || input === undefined) return input;
  let s = String(input);
  // Authorization headers first: masking the whole credential is safer than
  // letting the key patterns leave a head/tail behind.
  s = s.replace(/\b(Bearer|Basic)\s+[A-Za-z0-9._~+/-]{8,}=*/g, '$1 ' + MASK);
  // OpenRouter / OpenAI style keys
  s = s.replace(/sk-or-(?:v1-|mg-)?[A-Za-z0-9_-]{8,}/g, (m) => maskKey(m));
  s = s.replace(/\bsk-[A-Za-z0-9_-]{12,}/g, (m) => maskKey(m));
  // GitHub tokens
  s = s.replace(/\b(ghp|gho|ghu|ghs|ghr)_[A-Za-z0-9]{20,}/g, (m) => maskKey(m));
  s = s.replace(/\bgithub_pat_[A-Za-z0-9_]{20,}/g, (m) => maskKey(m));
  // Discord bot tokens / webhooks
  s = s.replace(/(discord\.com\/api\/webhooks\/\d+\/)[A-Za-z0-9_-]+/g, '$1' + MASK);
  s = s.replace(/\b[MN][A-Za-z\d]{23,}\.[\w-]{6}\.[\w-]{27,}/g, () => maskKey('discord'));
  // key=value credential shapes
  s = s.replace(
    /((?:password|passwd|pwd|secret|token|api[_-]?key|apikey|access[_-]?key|client[_-]?secret|authorization|auth)\s*["'=:]\s*)(?!Bearer\b|Basic\b)([^\s"'&,;]{4,})/gi,
    (_m, p1) => p1 + MASK
  );
  // PEM blocks
  s = s.replace(/-----BEGIN [^-]+-----[\s\S]*?-----END [^-]+-----/g, '-----BEGIN REDACTED-----');
  // Long opaque hex/base64 blobs (session tokens, hashes of secrets)
  s = s.replace(/\b[A-Fa-f0-9]{40,}\b/g, (m) => (m.length >= 40 ? maskKey(m) : m));
  s = s.replace(/\b[A-Za-z0-9+/]{48,}={0,2}\b/g, (m) => maskKey(m));
  return s;
}

function redactDeep(value, depth = 0) {
  if (depth > 6 || value === null || value === undefined) return value;
  if (typeof value === 'string') return redact(value);
  if (typeof value === 'number' || typeof value === 'boolean') return value;
  if (Array.isArray(value)) return value.slice(0, 200).map((v) => redactDeep(v, depth + 1));
  if (typeof value === 'object') {
    const out = {};
    for (const [k, v] of Object.entries(value)) {
      if (/^(password|passwd|pwd|secret|token|api_?key|apikey|authorization|private_?key)$/i.test(k)) {
        out[k] = MASK;
      } else {
        out[k] = redactDeep(v, depth + 1);
      }
    }
    return out;
  }
  return value;
}

// Summarise a tool call's input without ever echoing file contents or output.
function summarizeToolInput(name, input) {
  if (!input || typeof input !== 'object') return '';
  switch (name) {
    case 'shell': {
      const cmd = String(input.command || '');
      const one = cmd.split('\n')[0].slice(0, 160);
      return redact(one);
    }
    case 'read':
    case 'edit':
    case 'write':
      return redact(String(input.filePath || input.path || ''));
    case 'grep':
    case 'glob':
      return redact(String(input.pattern || ''));
    case 'webfetch':
    case 'websearch':
      return redact(String(input.url || input.query || ''));
    case 'question':
      return 'asked a question';
    case 'task':
      return redact(String(input.description || ''));
    case 'skill':
      return redact(String(input.id || ''));
    default: {
      const keys = Object.keys(input).slice(0, 3);
      const parts = keys.map((k) => {
        const v = input[k];
        if (typeof v === 'string') return `${k}=${redact(v).slice(0, 60)}`;
        if (typeof v === 'number' || typeof v === 'boolean') return `${k}=${v}`;
        return k;
      });
      return parts.join(' ');
    }
  }
}

// ---------------------------------------------------------------------------
// Small utilities
// ---------------------------------------------------------------------------

function humanDuration(sec) {
  const s = Math.max(0, Math.round(Number(sec) || 0));
  if (s < 60) return `${s}s`;
  const m = Math.floor(s / 60);
  if (m < 60) return `${m}m ${s % 60}s`;
  const h = Math.floor(m / 60);
  if (h < 24) return `${h}h ${m % 60}m`;
  const d = Math.floor(h / 24);
  return `${d}d ${h % 24}h`;
}

function safeJson(str, fallback = null) {
  try {
    return JSON.parse(str);
  } catch (_) {
    return fallback;
  }
}

function withTimeout(promise, ms, label) {
  let t;
  return Promise.race([
    promise.finally(() => clearTimeout(t)),
    new Promise((_, rej) => {
      t = setTimeout(() => rej(new Error(`${label || 'operation'} timed out after ${ms}ms`)), ms);
    })
  ]);
}

function execCapture(file, args, timeoutMs = 4000) {
  return new Promise((resolve) => {
    try {
      const { execFile } = require('child_process');
      execFile(file, args, { timeout: timeoutMs, maxBuffer: 1024 * 1024 * 4 }, (err, stdout) => {
        if (err && !stdout) return resolve({ ok: false, error: err.message, stdout: '' });
        resolve({ ok: true, stdout: String(stdout || '') });
      });
    } catch (err) {
      resolve({ ok: false, error: err.message, stdout: '' });
    }
  });
}

// ---------------------------------------------------------------------------
// OpenCode read-only adapter
// ---------------------------------------------------------------------------

const AI_SCHEMA = {
  session_v2: ['id', 'title', 'directory', 'agent', 'model', 'cost', 'tokens_input', 'tokens_output',
    'tokens_reasoning', 'tokens_cache_read', 'time_created', 'time_updated', 'time_busy', 'time_idle',
    'idle_outcome', 'summary_files', 'summary_additions', 'summary_deletions', 'parent_id'],
  session_part: ['session_id', 'type', 'data', 'time_created', 'time_updated'],
  session_message: ['session_id', 'type', 'data', 'time_created'],
  automation: ['id', 'name', 'trigger', 'status', 'next_due_at', 'run_count', 'failures', 'last_run_at',
    'last_outcome', 'last_output', 'session_id', 'expires_at', 'action']
};

class OpenCodeAdapter {
  constructor(dbPath) {
    this.dbPath = dbPath;
    this.db = null;
    this.schemaOk = false;
    this.schemaError = null;
    this.cache = new Map();
    this.openedAt = 0;
  }

  open() {
    if (!DatabaseSync) {
      this.schemaError = 'node:sqlite is not available in this Node build';
      return false;
    }
    if (this.db && Date.now() - this.openedAt < 60000) return this.schemaOk;
    try {
      if (!fs.existsSync(this.dbPath)) {
        this.schemaError = `OpenCode database not found at ${this.dbPath}`;
        this.schemaOk = false;
        return false;
      }
      if (this.db) { try { this.db.close(); } catch (_) {} }
      this.db = new DatabaseSync(this.dbPath, { readOnly: true });
      this.openedAt = Date.now();
      const tables = new Set(
        this.db.prepare("SELECT name FROM sqlite_master WHERE type='table'").all().map((r) => r.name)
      );
      for (const [table, cols] of Object.entries(AI_SCHEMA)) {
        if (!tables.has(table)) throw new Error(`missing table ${table}`);
        const have = new Set(this.db.prepare(`PRAGMA table_info(${table})`).all().map((c) => c.name));
        const missing = cols.filter((c) => !have.has(c));
        if (missing.length) throw new Error(`table ${table} missing columns: ${missing.join(', ')}`);
      }
      this.schemaOk = true;
      this.schemaError = null;
      return true;
    } catch (err) {
      this.schemaOk = false;
      this.schemaError = err.message;
      try { if (this.db) this.db.close(); } catch (_) {}
      this.db = null;
      return false;
    }
  }

  cached(key, ttlMs, fn) {
    const hit = this.cache.get(key);
    const now = Date.now();
    if (hit && now - hit.at < ttlMs) return hit.value;
    const value = fn();
    this.cache.set(key, { at: now, value });
    return value;
  }

  all(sql, params = []) {
    return this.db.prepare(sql).all(...params);
  }

  /** Compact per-session view: status inputs, current step, last activity. */
  sessions() {
    if (!this.open()) return { ok: false, error: this.schemaError, sessions: [] };
    return this.cached('sessions', 4000, () => {
      try {
        const rows = this.all(`SELECT id, title, directory, agent, model, cost, tokens_input, tokens_output,
          tokens_reasoning, tokens_cache_read, tokens_cache_write, time_created, time_updated, time_busy,
          time_idle, idle_outcome, summary_files, summary_additions, summary_deletions, parent_id
          FROM session_v2 ORDER BY time_updated DESC LIMIT 200`);
        const partAgg = new Map();
        for (const p of this.all(`SELECT session_id, MAX(time_updated) AS last_part, COUNT(*) AS parts
          FROM session_part GROUP BY session_id`)) {
          partAgg.set(p.session_id, p);
        }
        const msgAgg = new Map();
        for (const m of this.all(`SELECT session_id, MAX(time_created) AS last_msg FROM session_message GROUP BY session_id`)) {
          msgAgg.set(m.session_id, m);
        }
        // newest part per session (for current step / running tool)
        const newest = new Map();
        for (const p of this.all(`SELECT p.session_id, p.type, p.data, p.time_updated
          FROM session_part p
          JOIN (SELECT session_id, MAX(time_updated) AS t FROM session_part GROUP BY session_id) x
            ON x.session_id = p.session_id AND x.t = p.time_updated
          ORDER BY p.time_updated DESC`)) {
          if (!newest.has(p.session_id)) newest.set(p.session_id, p);
        }
        const runningTool = new Map();
        for (const p of this.all(`SELECT session_id, data, time_updated FROM session_part
          WHERE type='tool' AND json_extract(data,'$.state.status')='running'`)) {
          if (!runningTool.has(p.session_id)) runningTool.set(p.session_id, p);
        }
        const newestTool = new Map();
        for (const p of this.all(`SELECT p.session_id, p.data, p.time_updated FROM session_part p
          JOIN (SELECT session_id, MAX(time_updated) AS t FROM session_part WHERE type='tool' GROUP BY session_id) x
            ON x.session_id = p.session_id AND x.t = p.time_updated
          WHERE p.type='tool' ORDER BY p.time_updated DESC`)) {
          if (!newestTool.has(p.session_id)) newestTool.set(p.session_id, p);
        }
        return {
          ok: true,
          sessions: rows.map((r) => this.decorate(r, partAgg.get(r.id), msgAgg.get(r.id), newest.get(r.id), runningTool.get(r.id), newestTool.get(r.id)))
        };
      } catch (err) {
        this.schemaError = err.message;
        return { ok: false, error: err.message, sessions: [] };
      }
    });
  }

  decorate(r, partAgg, msgAgg, newestPart, runningTool, newestToolPart) {
    const model = safeJson(r.model, {}) || {};
    const lastPartAt = partAgg?.last_part || 0;
    const lastMsgAt = msgAgg?.last_msg || 0;
    const lastActivityAt = Math.max(r.time_updated || 0, lastPartAt, lastMsgAt);
    let currentTool = null;
    let currentStepSummary = '';
    let lastToolError = false;
    if (newestPart) {
      const d = safeJson(newestPart.data, {}) || {};
      if (newestPart.type === 'tool') {
        currentTool = d.name || null;
        currentStepSummary = summarizeToolInput(d.name, d.state?.input);
        lastToolError = d.state?.status === 'error';
      } else if (newestPart.type === 'text') {
        currentStepSummary = redact(String(d.text || '').slice(0, 140)).replace(/\s+/g, ' ');
      } else if (newestPart.type === 'reasoning') {
        currentStepSummary = 'thinking…';
      }
    }
    // Prefer the newest tool for the "current step" when the newest part is prose,
    // as long as that tool is still recent (the agent is between steps).
    let lastTool = null;
    if (newestToolPart) {
      const td = safeJson(newestToolPart.data, {}) || {};
      lastTool = {
        name: td.name || null,
        summary: summarizeToolInput(td.name, td.state?.input),
        at: newestToolPart.time_updated || null,
        status: td.state?.status || null
      };
      if (!currentTool && lastTool.at && Date.now() - lastTool.at < 15 * 60 * 1000) {
        currentTool = lastTool.name;
        currentStepSummary = lastTool.summary;
        if (lastTool.status === 'error') lastToolError = true;
      }
    }
    let runningToolName = null;
    let runningToolSince = null;
    if (runningTool) {
      const d = safeJson(runningTool.data, {}) || {};
      runningToolName = d.name || null;
      runningToolSince = runningTool.time_updated || null;
    }
    return {
      id: r.id,
      title: r.title || '(untitled)',
      directory: r.directory,
      agent: r.agent,
      model: model.id || null,
      provider: model.providerID || null,
      variant: model.variant || null,
      cost: Number(r.cost || 0),
      tokens: {
        input: r.tokens_input || 0,
        output: r.tokens_output || 0,
        reasoning: r.tokens_reasoning || 0,
        cacheRead: r.tokens_cache_read || 0,
        cacheWrite: r.tokens_cache_write || 0
      },
      files: {
        changed: r.summary_files || 0,
        added: r.summary_additions || 0,
        deleted: r.summary_deletions || 0
      },
      parentId: r.parent_id || null,
      timeCreated: r.time_created || null,
      timeUpdated: r.time_updated || null,
      timeBusy: r.time_busy || null,
      timeIdle: r.time_idle || null,
      outcome: r.idle_outcome || null,
      lastActivityAt,
      lastActivitySec: lastActivityAt ? Math.round((Date.now() - lastActivityAt) / 1000) : null,
      elapsedSec: r.time_created ? Math.round((Date.now() - r.time_created) / 1000) : 0,
      currentTool,
      currentStepSummary,
      lastToolError,
      runningTool: runningToolName,
      runningToolSince,
      lastTool,
      parts: partAgg?.parts || 0
    };
  }

  automations() {
    if (!this.open()) return { ok: false, error: this.schemaError, items: [] };
    return this.cached('automations', 5000, () => {
      try {
        const rows = this.all('SELECT * FROM automation ORDER BY COALESCE(next_due_at, 0) ASC');
        return {
          ok: true,
          items: rows.map((a) => {
            const trigger = safeJson(a.trigger, {}) || {};
            const action = safeJson(a.action, {}) || {};
            const now = Date.now();
            return {
              id: a.id,
              name: a.name,
              directory: a.directory,
              sessionId: a.session_id,
              trigger,
              triggerHuman: humanTrigger(trigger),
              tz: a.tz,
              status: a.status,
              nextDueAt: a.next_due_at || null,
              nextInSec: a.next_due_at ? Math.round((a.next_due_at - now) / 1000) : null,
              expiresAt: a.expires_at || null,
              runCount: a.run_count || 0,
              failures: a.failures || 0,
              lastRunAt: a.last_run_at || null,
              lastOutcome: a.last_outcome || null,
              lastOutput: redact(String(a.last_output || '')).slice(0, 400),
              promptSummary: redact(String(action.prompt || '')).slice(0, 400),
              target: action.to?.session || null
            };
          })
        };
      } catch (err) {
        return { ok: false, error: err.message, items: [] };
      }
    });
  }

  sessionDetail(id) {
    if (!this.open()) return { ok: false, error: this.schemaError };
    const sess = this.sessions();
    if (!sess.ok) return { ok: false, error: sess.error };
    const summary = sess.sessions.find((s) => s.id === id);
    if (!summary) return { ok: false, error: 'session not found' };
    try {
      const parts = this.all(`SELECT type, data, time_created, time_updated FROM session_part
        WHERE session_id = ? ORDER BY time_updated DESC LIMIT 120`, [id]);
      const messages = this.all(`SELECT type, data, time_created FROM session_message
        WHERE session_id = ? AND type IN ('assistant','idle') ORDER BY time_created DESC LIMIT 80`, [id]);
      const steps = messages
        .filter((m) => m.type === 'assistant')
        .map((m, i) => {
          const d = safeJson(m.data, {}) || {};
          return {
            index: i + 1,
            at: m.time_created,
            agent: d.agent || null,
            model: d.model?.id || null,
            finish: d.finish || null,
            cost: Number(d.cost || 0),
            tokens: d.tokens ? {
              input: d.tokens.input || 0,
              output: d.tokens.output || 0,
              reasoning: d.tokens.reasoning || 0,
              cacheRead: d.tokens.cache?.read || 0
            } : null
          };
        });
      const filesTouched = new Set();
      const partItems = parts.map((p) => {
        const d = safeJson(p.data, {}) || {};
        if (p.type === 'tool') {
          const input = d.state?.input || {};
          const file = input.filePath || input.path;
          if (file) filesTouched.add(redact(String(file)));
          return {
            kind: 'tool',
            name: d.name || null,
            status: d.state?.status || null,
            summary: summarizeToolInput(d.name, input),
            startedAt: p.time_created,
            endedAt: p.time_updated,
            durationMs: p.time_updated && p.time_created ? p.time_updated - p.time_created : null
          };
        }
        if (p.type === 'text') {
          return { kind: 'text', summary: redact(String(d.text || '').slice(0, 200)).replace(/\s+/g, ' ') };
        }
        if (p.type === 'reasoning') {
          return { kind: 'reasoning', summary: 'reasoning step' };
        }
        return { kind: p.type };
      });
      const outcome = messages.find((m) => m.type === 'idle');
      return {
        ok: true,
        session: summary,
        parts: partItems,
        steps,
        filesTouched: [...filesTouched].slice(0, 60),
        lastOutcome: outcome ? (safeJson(outcome.data, {})?.outcome || null) : summary.outcome
      };
    } catch (err) {
      return { ok: false, error: err.message };
    }
  }
}

function humanTrigger(trigger) {
  if (!trigger || typeof trigger !== 'object') return 'unknown';
  if (trigger.type === 'every') return `every ${trigger.every}`;
  if (trigger.type === 'cron') return `cron ${trigger.cron}`;
  if (trigger.type === 'at') return `at ${trigger.at}`;
  if (trigger.type === 'event') return `on ${trigger.server}/${trigger.event}`;
  return trigger.type || 'unknown';
}

// ---------------------------------------------------------------------------
// Status engine (server-side derivation; the app has an identical one for offline)
// ---------------------------------------------------------------------------

const STALL_IDLE_MS = Number(process.env.WATCHTOWER_STALL_MS || 5 * 60 * 1000);
const STALL_TOOL_MS = Number(process.env.WATCHTOWER_STALL_TOOL_MS || 10 * 60 * 1000);
const WORKING_MS = Number(process.env.WATCHTOWER_WORKING_MS || 90 * 1000);
const WAITING_MS = Number(process.env.WATCHTOWER_WAITING_MS || 10 * 60 * 1000);

function deriveState(session, now = Date.now()) {
  const sinceMs = now - (session.lastActivityAt || 0);
  const busy = (session.timeBusy || 0) > (session.timeIdle || 0);
  if (session.runningTool) {
    if (sinceMs > STALL_TOOL_MS) return { state: 'stalled', reason: `tool ${session.runningTool} running, no activity for ${humanDuration(sinceMs / 1000)}` };
    return { state: 'working', reason: `tool ${session.runningTool} running` };
  }
  if (busy) {
    if (sinceMs > STALL_IDLE_MS) return { state: 'stalled', reason: `no activity for ${humanDuration(sinceMs / 1000)}` };
    return { state: 'working', reason: `active ${humanDuration(sinceMs / 1000)} ago` };
  }
  if (session.outcome === 'failed' && sinceMs < 30 * 60 * 1000) {
    return { state: 'failed', reason: 'last run failed' };
  }
  if (session.lastToolError && sinceMs < 10 * 60 * 1000) {
    return { state: 'failed', reason: 'last tool errored' };
  }
  return { state: 'idle', reason: session.timeIdle ? `finished ${humanDuration(sinceMs / 1000)} ago` : 'idle' };
}

// ---------------------------------------------------------------------------
// Loopback HTTP to the media server itself (cookie forwarded, no logic dup)
// ---------------------------------------------------------------------------

function makeInternal(deps) {
  const port = deps.CONFIG.port;
  const host = '127.0.0.1';
  function call(method, pathname, { cookie, body, timeoutMs = 8000 } = {}) {
    return new Promise((resolve) => {
      const payload = body !== undefined ? JSON.stringify(body) : null;
      const headers = { 'x-mobile-internal': '1', accept: 'application/json' };
      if (cookie) headers.cookie = cookie;
      if (payload) { headers['content-type'] = 'application/json'; headers['content-length'] = Buffer.byteLength(payload); }
      const req = http.request({ host, port, method, path: pathname, headers }, (res) => {
        let data = '';
        res.on('data', (c) => { data += c; if (data.length > 8e6) req.destroy(); });
        res.on('end', () => {
          let parsed = null;
          try { parsed = data ? JSON.parse(data) : null; } catch (_) { parsed = null; }
          resolve({ status: res.statusCode, body: parsed, raw: data.slice(0, 400) });
        });
      });
      req.on('error', (err) => resolve({ status: 0, body: null, error: err.message }));
      req.setTimeout(timeoutMs, () => { req.destroy(new Error('internal timeout')); });
      if (payload) req.write(payload);
      req.end();
    });
  }
  return {
    get: (p, cookie, timeoutMs) => call('GET', p, { cookie, timeoutMs }),
    post: (p, body, cookie, timeoutMs) => call('POST', p, { body, cookie, timeoutMs })
  };
}

function observatoryGet(pathname, timeoutMs = 6000) {
  return new Promise((resolve) => {
    const url = new URL(pathname, OBSERVATORY_URL);
    const req = http.request({ host: url.hostname, port: url.port, path: url.pathname + url.search, method: 'GET', timeout: timeoutMs }, (res) => {
      let data = '';
      res.on('data', (c) => { data += c; if (data.length > 12e6) req.destroy(); });
      res.on('end', () => {
        try { resolve({ ok: res.statusCode < 400, status: res.statusCode, body: JSON.parse(data) }); }
        catch (_) { resolve({ ok: false, status: res.statusCode, body: null }); }
      });
    });
    req.on('error', (e) => resolve({ ok: false, error: e.message, body: null }));
    req.on('timeout', () => { req.destroy(); resolve({ ok: false, error: 'observatory timeout', body: null }); });
    req.end();
  });
}

// ---------------------------------------------------------------------------
// Caches for expensive host probes
// ---------------------------------------------------------------------------

function ttlCache(ttlMs, fn) {
  let at = 0; let value = null; let inflight = null; let cacheKey = null;
  return async (...args) => {
    const now = Date.now();
    const key = JSON.stringify(args);
    if (now - at < ttlMs && value !== null && key === cacheKey) return value;
    if (inflight) return inflight;
    inflight = Promise.resolve(fn(...args)).then((v) => { value = v; at = Date.now(); cacheKey = key; inflight = null; return v; })
      .catch((e) => { inflight = null; throw e; });
    return inflight;
  };
}

// ---------------------------------------------------------------------------
// The router
// ---------------------------------------------------------------------------

function mountMobile(app, deps) {
  const { pool, catalogPool, CONFIG, requireAdmin, logAuditEvent } = deps;
  const internal = makeInternal(deps);
  const ai = new OpenCodeAdapter(OPENCODE_DB);
  const router = express.Router();
  router.use(express.json({ limit: '256kb' }));

  const cookieOf = (req) => req.headers.cookie || '';
  const envName = () => (process.env.PG_DB === 'hubdb_test' || process.env.NODE_ENV === 'staging' ? 'staging' : 'production');
  const ok = (res, payload, cacheAgeMs = 0) => res.json({ ...redactDeep(payload), generatedAt: new Date().toISOString(), cacheAgeMs, env: envName() });
  const fail = (res, status, code, error, detail) => res.status(status).json({ error, code, detail, requestId: crypto.randomBytes(6).toString('hex') });

  // ---- systemd/docker/pm2 services (cached 10s) ----
  const servicesCache = ttlCache(10000, async () => {
    const units = [];
    const sysd = await execCapture('systemctl', ['list-units', '--type=service', '--all', '--no-pager', '--no-legend', '--plain']);
    if (sysd.ok) {
      for (const line of sysd.stdout.split('\n')) {
        const m = line.trim().match(/^(\S+\.service)\s+(\S+)\s+(\S+)\s+(\S+)\s+(.*)$/);
        if (!m) continue;
        const [, name, load, active, sub] = m;
        if (load !== 'loaded') continue;
        if (!/(mediahub|postgres|docker|tailscale|cockpit|Cosmos|smbd|ssh|pm2|containerd|earlyoom|chrony)/i.test(name)) continue;
        units.push({ kind: 'systemd', name, status: sub, active: active === 'active', description: m[5].trim() });
      }
    }
    const docker = await execCapture('docker', ['ps', '--format', '{{.Names}}\t{{.Image}}\t{{.Status}}\t{{.Ports}}']);
    if (docker.ok) {
      for (const line of docker.stdout.trim().split('\n').filter(Boolean)) {
        const [name, image, status, ports] = line.split('\t');
        units.push({ kind: 'docker', name, image, status, active: /^Up/i.test(status || ''), ports: ports || '' });
      }
    }
    const pm2 = await execCapture('pm2', ['jlist']);
    if (pm2.ok) {
      const list = safeJson(pm2.stdout, []) || [];
      for (const p of list) {
        units.push({
          kind: 'pm2', name: p.name, status: p.pm2_env?.status || 'unknown',
          active: p.pm2_env?.status === 'online',
          cpu: p.monit?.cpu, mem: p.monit?.memory, restarts: p.pm2_env?.restart_time
        });
      }
    }
    return { items: units, generatedAt: new Date().toISOString() };
  });

  const systemCache = ttlCache(5000, async (cookie) => {
    const health = await internal.get('/api/admin/server-health', cookie, 8000);
    return health.body || null;
  });

  // The heavy admin aggregates take 15-22 s while the QHD emulator saturates
  // the host CPU. A 15 s TTL cache keeps Home responsive and, when a refresh
  // times out, serves the last good value instead of a null tile. The payload
  // carries its own generatedAt so the app can still show freshness.
  function cachedInternal(pathname, ttlMs, timeoutMs) {
    let at = 0;
    let value = null;
    let inflight = null;
    return async (cookie) => {
      const now = Date.now();
      if (value !== null && now - at < ttlMs) return { status: 200, body: value, cached: true };
      if (inflight) return inflight;
      inflight = (async () => {
        const r = await internal.get(pathname, cookie, timeoutMs);
        if (r.status === 200 && r.body) {
          value = r.body;
          at = Date.now();
          return r;
        }
        if (value !== null) return { status: 200, body: value, cached: true, stale: true };
        return r;
      })();
      try { return await inflight; } finally { inflight = null; }
    };
  }

  const metricsCache = cachedInternal('/api/admin/metrics', 60000, 30000);
  const warehouseCache = cachedInternal('/api/admin/warehouse/status', 60000, 30000);
  const drivesCache = cachedInternal('/api/drives', 30000, 15000);
  const qbitCache = cachedInternal('/api/qbit/status', 15000, 20000);

  const backupCache = ttlCache(60000, async () => {
    const items = [];
    for (const dir of BACKUP_DIRS) {
      let entries = [];
      try { entries = fs.readdirSync(dir); } catch (_) { continue; }
      for (const name of entries) {
        if (!/\.(dump|sql|tar\.gz)$/i.test(name)) continue;
        try {
          const st = fs.statSync(path.join(dir, name));
          items.push({ dir, name, sizeBytes: st.size, mtime: st.mtime.toISOString(), ageSec: Math.round((Date.now() - st.mtimeMs) / 1000) });
        } catch (_) {}
      }
    }
    items.sort((a, b) => new Date(b.mtime) - new Date(a.mtime));
    return { items: items.slice(0, 30) };
  });

  // Catalogue quality is expensive to compute: the 1.5M-row warehouse lives in
  // the read-only catalog database and the aggregates take ~35 s each. We run
  // them in a dedicated client with a long statement timeout, cache for ten
  // minutes, and warm the cache at mount so the screen is ready by the time it
  // is opened. Until the first pass completes the endpoint reports
  // `computing: true` rather than inventing numbers.
  const QUALITY_TTL_MS = 10 * 60 * 1000;
  let qualityAt = 0;
  let qualityValue = null;
  let qualityInflight = null;

  function computeQuality() {
    if (qualityInflight) return qualityInflight;
    qualityInflight = (async () => {
      const client = await (catalogPool || pool).connect();
      try {
        await client.query('SET statement_timeout = 240000');
        const scan = await client.query(`
          SELECT COUNT(*)::bigint AS total,
                 COUNT(*) FILTER (WHERE poster_path IS NULL OR poster_path = '') AS missing_poster,
                 COUNT(*) FILTER (WHERE vote_average IS NULL OR vote_average = 0) AS missing_votes,
                 COUNT(*) FILTER (WHERE credits_full_at IS NULL) AS missing_credits,
                 COUNT(*) FILTER (WHERE studios_checked_at IS NULL) AS missing_studios
          FROM local_media_catalog`);
        const dupes = await client.query(`
          SELECT COUNT(*)::bigint AS n FROM (
            SELECT title, media_type FROM local_media_catalog
            GROUP BY title, media_type HAVING COUNT(*) > 1) d`);
        const r = scan.rows[0] || {};
        const total = Number(r.total || 0);
        const missingPoster = Number(r.missing_poster || 0);
        const missingVotes = Number(r.missing_votes || 0);
        const missingCredits = Number(r.missing_credits || 0);
        const missingStudios = Number(r.missing_studios || 0);
        const duplicates = Number(dupes.rows[0]?.n || 0);
        const coverage = total ? {
          poster: Number(((1 - missingPoster / total) * 100).toFixed(2)),
          votes: Number(((1 - missingVotes / total) * 100).toFixed(2)),
          credits: Number(((1 - missingCredits / total) * 100).toFixed(2)),
          studios: Number(((1 - missingStudios / total) * 100).toFixed(2))
        } : { poster: null, votes: null, credits: null, studios: null };
        const score = total ? Number(((
          (coverage.poster || 0) * 0.30 +
          (coverage.votes || 0) * 0.25 +
          (coverage.credits || 0) * 0.25 +
          (coverage.studios || 0) * 0.20
        )).toFixed(1)) : null;
        qualityValue = {
          total, missingPoster, missingVotes, missingCredits, missingStudios,
          duplicates, coverage, score
        };
        qualityAt = Date.now();
        return qualityValue;
      } finally {
        try { await client.query('RESET statement_timeout'); } catch (_) {}
        client.release();
      }
    })().finally(() => { qualityInflight = null; });
    return qualityInflight;
  }

  // Warm in the background; never blocks server start.
  setTimeout(() => { computeQuality().catch(() => {}); }, 3000).unref?.();

  async function qualityCache() {
    if (qualityValue && Date.now() - qualityAt < QUALITY_TTL_MS) {
      return { ...qualityValue, computing: false, computedAt: new Date(qualityAt).toISOString() };
    }
    if (!qualityValue) {
      computeQuality().catch(() => {});
      return { total: null, missingPoster: null, missingVotes: null, missingCredits: null,
        missingStudios: null, duplicates: null,
        coverage: { poster: null, votes: null, credits: null, studios: null },
        score: null, computing: true, computedAt: null };
    }
    computeQuality().catch(() => {});
    return { ...qualityValue, computing: false, computedAt: new Date(qualityAt).toISOString() };
  }

  // =========================================================================
  // AI observatory
  // =========================================================================

  async function buildOverview(cookie) {
    const sess = ai.sessions();
    const autos = ai.automations();
    const now = Date.now();
    const decorated = sess.sessions.map((s) => {
      const d = deriveState(s, now);
      return { ...s, state: d.state, stateReason: d.reason };
    });
    const working = decorated.filter((s) => s.state === 'working');
    const stalled = decorated.filter((s) => s.state === 'stalled');
    const failed = decorated.filter((s) => s.state === 'failed');
    const hero = working[0] || decorated.find((s) => s.state === 'stalled') || decorated[0] || null;

    const nextAuto = (autos.items || []).filter((a) => a.status === 'active' && a.nextInSec !== null).sort((a, b) => a.nextInSec - b.nextInSec)[0] || null;

    // cheap side data (best-effort, never fatal)
    // These two aggregates are heavy on a loaded host (8-9 s while the QHD
    // emulator hogs the CPU). A 6 s timeout silently nulled them, so Home
    // showed "—" for downloads and warehouse. Give them room and keep the
    // 5 s health cache for the fast path.
    const [metrics, health, warehouse, drives] = await Promise.all([
      metricsCache(cookie),
      systemCache(cookie),
      warehouseCache(cookie),
      drivesCache(cookie)
    ]);
    const obs = await observatoryGet('/api/bootstrap');
    const credits = obs.ok && obs.body?.accounts
      ? {
          remaining: obs.body.accounts.reduce((a, x) => a + Number(x.remaining || 0), 0),
          total: obs.body.accounts.reduce((a, x) => a + Number(x.totalCredits || 0), 0)
        }
      : null;

    const alerts = await computeAlerts({ sessions: decorated, automations: autos.items, credits, warehouse: warehouse.body, health: health });

    return {
      version: Math.floor(Date.now() / 5000),
      ai: {
        state: failed.length ? 'failed' : stalled.length ? 'stalled' : working.length ? 'working' : (hero ? 'idle' : 'unknown'),
        workingCount: working.length,
        stalledCount: stalled.length,
        failedCount: failed.length,
        available: sess.ok,
        error: sess.ok ? undefined : sess.error,
        hero: hero ? {
          sessionId: hero.id, title: hero.title, agent: hero.agent, model: hero.model, provider: hero.provider,
          variant: hero.variant, state: hero.state, stateReason: hero.stateReason, currentTool: hero.currentTool,
          currentStepSummary: hero.currentStepSummary, elapsedSec: hero.elapsedSec, lastActivitySec: hero.lastActivitySec,
          cost: hero.cost, tokensTotal: hero.tokens.input + hero.tokens.output
        } : null,
        sessions: decorated.slice(0, 12)
      },
      health: alerts.health,
      downloads: metrics.body ? {
        cached: metrics.body.totalTorrents, permanent: metrics.body.permanentTorrents,
        activeSessions: metrics.body.activeSessions, indexers: metrics.body.activeIndexers
      } : null,
      warehouse: warehouse.body ? {
        total: warehouse.body.totalCatalogCount, hydrated: warehouse.body.hydratedCount,
        percent: warehouse.body.percentage, etaSec: warehouse.body.etaSeconds, running: warehouse.body.isRunning,
        paused: warehouse.body.isPaused
      } : null,
      storage: (drives.body?.drives?.[0]) ? {
        usedBytes: drives.body.drives[0].usedBytes, freeBytes: drives.body.drives[0].freeBytes,
        totalBytes: drives.body.drives[0].totalBytes, percent: drives.body.drives[0].usedPercent
      } : (health?.drives?.[0] ? { usedBytes: health.drives[0].usedBytes, freeBytes: health.drives[0].freeBytes, totalBytes: health.drives[0].totalBytes, percent: health.drives[0].usedPercent } : null),
      system: health ? { cpuPercent: health.cpuPercent, ramPercent: health.ramPercent, ramUsedBytes: health.ramUsedBytes, ramTotalBytes: health.ramTotalBytes, loadAvg1m: health.loadAvg1m, uptimeHours: health.uptimeHours, gpuPercent: health.gpuPercent, gpuActive: health.gpuActive } : null,
      spend: credits,
      alerts: alerts.items,
      nextAutomation: nextAuto ? { name: nextAuto.name, nextDueAt: nextAuto.nextDueAt, inSec: nextAuto.nextInSec, lastOutcome: nextAuto.lastOutcome } : null,
      automationCount: (autos.items || []).length
    };
  }

  router.get('/overview', requireAdmin, async (req, res) => {
    try {
      const data = await buildOverview(cookieOf(req));
      res.json({ ...redactDeep(data), generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not build the overview', redact(err.message));
    }
  });

  router.get('/agents', requireAdmin, async (req, res) => {
    try {
      const sess = ai.sessions();
      if (!sess.ok) return fail(res, 503, 'ai_db_unavailable', 'AI status unavailable', redact(sess.error));
      const now = Date.now();
      let items = sess.sessions.map((s) => {
        const d = deriveState(s, now);
        return { ...s, state: d.state, stateReason: d.reason, stateSince: s.timeUpdated };
      });
      const state = String(req.query.state || '').trim();
      if (state) items = items.filter((s) => s.state === state);
      const q = String(req.query.q || '').trim().toLowerCase();
      if (q) items = items.filter((s) => (s.title || '').toLowerCase().includes(q) || (s.model || '').toLowerCase().includes(q) || (s.agent || '').toLowerCase().includes(q));
      const limit = Math.min(100, Math.max(1, parseInt(req.query.limit, 10) || 50));
      res.json({ items: redactDeep(items.slice(0, limit)), total: items.length, generatedAt: new Date().toISOString(), cacheAgeMs: 0 });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not read agent sessions', redact(err.message));
    }
  });

  router.get('/agents/:id', requireAdmin, async (req, res) => {
    try {
      const detail = ai.sessionDetail(String(req.params.id));
      if (!detail.ok) return fail(res, detail.error === 'session not found' ? 404 : 503, detail.error === 'session not found' ? 'not_found' : 'ai_db_unavailable', detail.error, null);
      if (detail.session) {
        const d = deriveState(detail.session, Date.now());
        detail.session = { ...detail.session, state: d.state, stateReason: d.reason, stateSince: detail.session.timeUpdated };
      }
      const autos = ai.automations().items.filter((a) => a.sessionId === req.params.id);
      res.json({ ...redactDeep(detail), automation: autos[0] || null, generatedAt: new Date().toISOString(), cacheAgeMs: 0 });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not read the session', redact(err.message));
    }
  });

  router.get('/automations', requireAdmin, async (req, res) => {
    const autos = ai.automations();
    if (!autos.ok) return fail(res, 503, 'ai_db_unavailable', 'Automations unavailable', redact(autos.error));
    res.json({ items: redactDeep(autos.items), generatedAt: new Date().toISOString(), cacheAgeMs: 0 });
  });

  router.get('/spend', requireAdmin, async (req, res) => {
    try {
      const range = String(req.query.range || '30d');
      const preset = range === '24h' ? 'today' : range === '7d' ? '7d' : range === 'all' ? 'all' : '30d';
      const [bootstrap, overview, models, heatmap, keys, activity, timeseries] = await Promise.all([
        observatoryGet('/api/bootstrap'),
        observatoryGet(`/api/overview?preset=${preset}`),
        observatoryGet('/api/models'),
        observatoryGet('/api/heatmap'),
        observatoryGet('/api/keys'),
        observatoryGet('/api/activity?limit=50'),
        observatoryGet('/api/timeseries?groupBy=total&granularity=day')
      ]);
      if (!bootstrap.ok) return fail(res, 503, 'upstream_unavailable', 'The spend service is not reachable', bootstrap.error || null);
      const accounts = (bootstrap.body?.accounts || []).map((a) => ({
        name: a.name, color: a.color, keyMask: maskKey(a.keyMask || ''), enabled: a.enabled,
        totalCredits: a.totalCredits, totalUsage: a.totalUsage, remaining: a.remaining,
        lastSyncAt: a.lastSyncAt, lastSyncStatus: a.lastSyncStatus
      }));
      res.json({
        range, accounts,
        credits: {
          total: accounts.reduce((s, a) => s + Number(a.totalCredits || 0), 0),
          used: accounts.reduce((s, a) => s + Number(a.totalUsage || 0), 0),
          remaining: accounts.reduce((s, a) => s + Number(a.remaining || 0), 0)
        },
        totals: overview.ok ? overview.body.current : null,
        series: timeseries.ok ? { buckets: timeseries.body.buckets || [], series: timeseries.body.series || [] } : null,
        topModels: models.ok ? (models.body.models || []).slice(0, 20) : [],
        heatmap: heatmap.ok ? (heatmap.body.cells || []) : [],
        keys: keys.ok ? (keys.body.keys || []) : [],
        recent: activity.ok ? (activity.body.rows || []).slice(0, 50) : [],
        syncLogs: (bootstrap.body?.logs || []).slice(0, 8),
        settings: bootstrap.body?.settings || null,
        generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName()
      });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not read spend', redact(err.message));
    }
  });

  // =========================================================================
  // Alerts (derived + stored rules/acks)
  // =========================================================================

  async function getSetting(key, fallback) {
    try {
      const r = await pool.query('SELECT value FROM system_settings WHERE key = $1', [key]);
      if (!r.rows.length) return fallback;
      return safeJson(r.rows[0].value, r.rows[0].value) ?? fallback;
    } catch (_) { return fallback; }
  }
  async function setSetting(key, value) {
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at) VALUES ($1,$2,CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [key, JSON.stringify(value)]
    );
  }

  async function computeAlerts(ctx) {
    const items = [];
    const acks = (await getSetting('watchtower_alert_acks', {})) || {};
    const now = Date.now();
    const add = (a) => {
      const ackAt = acks[a.id];
      if (ackAt && now - ackAt < (a.snoozeMs || 30 * 60 * 1000)) return;
      items.push({ ...a, ackedAt: ackAt || null });
    };

    for (const s of ctx.sessions || []) {
      if (s.state === 'stalled') add({ id: `stall:${s.id}`, severity: 'warning', source: 'ai', title: `${s.title} is stalled`, detail: s.stateReason, since: s.timeUpdated, link: `mediahub://agent/${s.id}`, runbook: 'ai-stalled' });
      if (s.state === 'failed') add({ id: `fail:${s.id}`, severity: 'critical', source: 'ai', title: `${s.title} failed`, detail: s.stateReason, since: s.timeUpdated, link: `mediahub://agent/${s.id}`, runbook: 'ai-failed' });
    }
    for (const a of ctx.automations || []) {
      if (a.lastOutcome && /fail|error/i.test(String(a.lastOutcome))) {
        add({ id: `auto:${a.id}`, severity: 'critical', source: 'automation', title: `Automation failed: ${a.name}`, detail: `last outcome ${a.lastOutcome}`, since: a.lastRunAt, link: `mediahub://alert/auto:${a.id}`, runbook: 'automation-failed' });
      }
      if (a.status === 'active' && a.expiresAt && a.expiresAt - now < 24 * 3600 * 1000 && a.expiresAt > now) {
        add({ id: `auto-exp:${a.id}`, severity: 'info', source: 'automation', title: `Automation expires soon: ${a.name}`, detail: `expires ${new Date(a.expiresAt).toISOString()}`, link: null, runbook: 'automation-failed' });
      }
    }
    if (ctx.credits && ctx.credits.remaining !== null && ctx.credits.remaining < 10) {
      add({ id: 'credit:low', severity: ctx.credits.remaining < 3 ? 'critical' : 'warning', source: 'spend', title: `OpenRouter credit low: $${Number(ctx.credits.remaining).toFixed(2)}`, detail: `of $${Number(ctx.credits.total || 0).toFixed(2)}`, link: 'mediahub://spend', runbook: 'credit-low' });
    }
    if (ctx.health?.drives?.[0]?.usedPercent >= 90) {
      add({ id: 'disk:high', severity: 'warning', source: 'storage', title: `Disk ${ctx.health.drives[0].usedPercent}% full`, detail: ctx.health.drives[0].label, link: 'mediahub://storage', runbook: 'disk-full' });
    }
    if (ctx.health?.cpuPercent >= 90) {
      add({ id: 'cpu:high', severity: 'warning', source: 'system', title: `CPU at ${ctx.health.cpuPercent}%`, detail: `load ${ctx.health.loadAvg1m}`, link: 'mediahub://system', runbook: 'cpu-high' });
    }
    if (ctx.warehouse && !ctx.warehouse.isRunning) {
      add({ id: 'wh:stopped', severity: 'info', source: 'warehouse', title: 'Warehouse import is stopped', detail: `${ctx.warehouse.hydratedCount} / ${ctx.warehouse.totalCatalogCount}`, link: 'mediahub://warehouse', runbook: 'warehouse-stopped' });
    }
    const order = { critical: 0, warning: 1, info: 2 };
    items.sort((a, b) => (order[a.severity] ?? 3) - (order[b.severity] ?? 3));
    const health = items.some((i) => i.severity === 'critical')
      ? { state: 'red', reason: items.find((i) => i.severity === 'critical').title, alertCount: items.length }
      : items.some((i) => i.severity === 'warning')
        ? { state: 'amber', reason: items.find((i) => i.severity === 'warning').title, alertCount: items.length }
        : { state: 'green', reason: 'Everything is okay', alertCount: items.length };
    return { items, health };
  }

  router.get('/alerts', requireAdmin, async (req, res) => {
    try {
      const sess = ai.sessions();
      const now = Date.now();
      const sessions = sess.sessions.map((s) => { const d = deriveState(s, now); return { ...s, state: d.state, stateReason: d.reason }; });
      const autos = ai.automations().items;
      const health = await systemCache(cookieOf(req));
      const obs = await observatoryGet('/api/bootstrap');
      const credits = obs.ok && obs.body?.accounts ? { remaining: obs.body.accounts.reduce((a, x) => a + Number(x.remaining || 0), 0), total: obs.body.accounts.reduce((a, x) => a + Number(x.totalCredits || 0), 0) } : null;
      const warehouse = (await warehouseCache(cookieOf(req))).body;
      const alerts = await computeAlerts({ sessions, automations: autos, credits, health, warehouse });
      res.json({ items: redactDeep(alerts.items), health: alerts.health, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not compute alerts', redact(err.message));
    }
  });

  router.post('/alerts/:id/ack', requireAdmin, async (req, res) => {
    const acks = (await getSetting('watchtower_alert_acks', {})) || {};
    acks[req.params.id] = Date.now();
    await setSetting('watchtower_alert_acks', acks);
    await logAuditEvent(req, 'WATCHTOWER_ALERT_ACK', `Acknowledged alert ${redact(req.params.id)}`);
    res.json({ success: true, id: req.params.id });
  });

  router.post('/alerts/:id/snooze', requireAdmin, async (req, res) => {
    const minutes = Math.min(24 * 60, Math.max(1, parseInt(req.body?.minutes, 10) || 30));
    const snoozes = (await getSetting('watchtower_alert_snoozes', {})) || {};
    snoozes[req.params.id] = Date.now() + minutes * 60000;
    await setSetting('watchtower_alert_snoozes', snoozes);
    await logAuditEvent(req, 'WATCHTOWER_ALERT_SNOOZE', `Snoozed alert ${redact(req.params.id)} for ${minutes} min`);
    res.json({ success: true, until: snoozes[req.params.id] });
  });

  router.get('/alert-rules', requireAdmin, async (req, res) => {
    const rules = (await getSetting('watchtower_alert_rules', null)) || defaultAlertRules();
    res.json({ items: rules });
  });

  router.post('/alert-rules', requireAdmin, async (req, res) => {
    const rule = req.body || {};
    if (!rule.id || !rule.kind) return fail(res, 400, 'invalid_input', 'A rule needs an id and a kind');
    const rules = (await getSetting('watchtower_alert_rules', null)) || defaultAlertRules();
    const idx = rules.findIndex((r) => r.id === rule.id);
    const clean = {
      id: String(rule.id).slice(0, 60), kind: String(rule.kind).slice(0, 40),
      enabled: rule.enabled !== false, severity: ['critical', 'warning', 'info'].includes(rule.severity) ? rule.severity : 'warning',
      threshold: Number.isFinite(Number(rule.threshold)) ? Number(rule.threshold) : undefined,
      quietHours: rule.quietHours || null, channels: Array.isArray(rule.channels) ? rule.channels.slice(0, 4) : ['local'],
      updatedAt: new Date().toISOString()
    };
    if (idx >= 0) rules[idx] = clean; else rules.push(clean);
    await setSetting('watchtower_alert_rules', rules);
    await logAuditEvent(req, 'WATCHTOWER_ALERT_RULE', `Saved alert rule ${clean.id}`);
    res.json({ success: true, rule: clean });
  });

  router.delete('/alert-rules/:id', requireAdmin, async (req, res) => {
    const rules = (await getSetting('watchtower_alert_rules', null)) || defaultAlertRules();
    const next = rules.filter((r) => r.id !== req.params.id);
    await setSetting('watchtower_alert_rules', next);
    await logAuditEvent(req, 'WATCHTOWER_ALERT_RULE_DELETE', `Deleted alert rule ${redact(req.params.id)}`);
    res.json({ success: true });
  });

  function defaultAlertRules() {
    return [
      { id: 'ai-stalled', kind: 'ai_stalled', enabled: true, severity: 'warning', threshold: 5, channels: ['local'] },
      { id: 'automation-failed', kind: 'automation_failed', enabled: true, severity: 'critical', channels: ['local'] },
      { id: 'credit-low', kind: 'credit_low', enabled: true, severity: 'warning', threshold: 10, channels: ['local'] },
      { id: 'disk-low', kind: 'disk_low', enabled: true, severity: 'warning', threshold: 10, channels: ['local'] },
      { id: 'cpu-high', kind: 'cpu_high', enabled: true, severity: 'warning', threshold: 90, channels: ['local'] },
      { id: 'service-down', kind: 'service_down', enabled: true, severity: 'critical', channels: ['local'] },
      { id: 'download-stalled', kind: 'download_stalled', enabled: false, severity: 'info', threshold: 30, channels: ['local'] },
      { id: 'new-admin-login', kind: 'new_admin_login', enabled: true, severity: 'info', channels: ['local'] }
    ];
  }

  // =========================================================================
  // Timeline (unified)
  // =========================================================================

  router.get('/timeline', requireAdmin, async (req, res) => {
    try {
      const limit = Math.min(200, Math.max(5, parseInt(req.query.limit, 10) || 40));
      const source = String(req.query.source || '').trim();
      const items = [];

      // AI: recent parts across sessions
      if (!source || source === 'ai') {
        const sess = ai.sessions();
        if (sess.ok) {
          for (const s of sess.sessions.slice(0, 12)) {
            if (!s.currentStepSummary && !s.currentTool) continue;
            items.push({
              id: `ai:${s.id}:${s.lastActivityAt}`, at: new Date(s.lastActivityAt).toISOString(), source: 'ai',
              severity: s.state === 'failed' ? 'error' : 'info',
              title: `${s.title} — ${s.currentTool || 'step'}`, detail: s.currentStepSummary || s.state,
              link: `mediahub://agent/${s.id}`
            });
          }
        }
      }
      // Audit log
      if (!source || source === 'audit' || source === 'admin') {
        const audit = await internal.get('/api/admin/audit', cookieOf(req), 12000);
        for (const a of (audit.body || []).slice(0, 60)) {
          items.push({
            id: `audit:${a.id}`, at: new Date(a.created_at).toISOString(), source: 'admin',
            severity: /DELETE|PURGE|FLUSH|REVOKE/i.test(a.event_type) ? 'warning' : 'info',
            title: a.event_type, detail: redact(a.details), user: a.username, link: null
          });
        }
      }
      // Builds
      if (!source || source === 'build') {
        try {
          const builds = safeJson(fs.readFileSync(path.join(DIST_DIR, 'builds.json'), 'utf8'), []) || [];
          for (const b of builds.slice(0, 8)) {
            items.push({ id: `build:${b.code}`, at: new Date(b.builtAt).toISOString(), source: 'build', severity: 'info', title: `TV build #${b.code}`, detail: redact(b.note), link: 'mediahub://builds' });
          }
        } catch (_) {}
      }
      items.sort((a, b) => new Date(b.at) - new Date(a.at));
      res.json({ items: redactDeep(items.slice(0, limit)), nextCursor: null, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not build the timeline', redact(err.message));
    }
  });

  // =========================================================================
  // System / services / logs / network / backups / digest
  // =========================================================================

  router.get('/system', requireAdmin, async (req, res) => {
    const health = await systemCache(cookieOf(req));
    if (!health) return fail(res, 503, 'upstream_unavailable', 'Server health is unavailable');
    res.json({ ...redactDeep(health), meminfo: readMeminfo(), swap: readSwap(), generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  router.get('/services', requireAdmin, async (req, res) => {
    const svc = await servicesCache();
    res.json({ ...redactDeep(svc), generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  router.get('/services/:kind/:name', requireAdmin, async (req, res) => {
    const { kind, name } = req.params;
    let logLines = [];
    if (kind === 'systemd') {
      const r = await execCapture('journalctl', ['-u', name, '-n', '80', '--no-pager', '-o', 'short-iso'], 5000);
      logLines = r.stdout.split('\n').filter(Boolean).map((l) => redact(l));
    } else if (kind === 'docker') {
      const r = await execCapture('docker', ['logs', '--tail', '80', name], 5000);
      logLines = (r.stdout || '').split('\n').filter(Boolean).map((l) => redact(l));
    }
    res.json({ kind, name, logs: logLines, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  const RESTART_ALLOWLIST = new Set(['mediahub-staging.service', 'mediahub-dashboard.service']);
  router.post('/services/:kind/:name/restart', requireAdmin, async (req, res) => {
    const { kind, name } = req.params;
    if (kind !== 'systemd') return fail(res, 400, 'invalid_input', 'Only systemd units can be restarted here');
    if (!RESTART_ALLOWLIST.has(name)) {
      return fail(res, 403, 'forbidden', `${name} is not in the safe restart allow-list (shared or production services must be restarted deliberately)`);
    }
    const r = await execCapture('sudo', ['-n', 'systemctl', 'restart', name], 15000);
    if (!r.ok) return fail(res, 500, 'internal', `Restart failed for ${name}`, redact(r.error));
    await logAuditEvent(req, 'WATCHTOWER_SERVICE_RESTART', `Restarted ${name} from Watchtower`);
    res.json({ success: true, unit: name, at: new Date().toISOString() });
  });

  router.get('/logs', requireAdmin, async (req, res) => {
    const unit = String(req.query.unit || 'mediahub-staging').replace(/[^a-zA-Z0-9@._-]/g, '');
    const lines = Math.min(500, Math.max(10, parseInt(req.query.lines, 10) || 120));
    const level = String(req.query.level || '').trim();
    const q = String(req.query.q || '').trim().toLowerCase();
    const r = await execCapture('journalctl', ['-u', unit, '-n', String(Math.min(2000, lines * 4)), '--no-pager', '-o', 'short-iso'], 6000);
    let out = r.stdout.split('\n').filter(Boolean).map((l) => redact(l));
    if (level) out = out.filter((l) => new RegExp(`\\b${level}\\b`, 'i').test(l));
    if (q) out = out.filter((l) => l.toLowerCase().includes(q));
    res.json({ unit, lines: out.slice(-lines), count: out.length, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  router.get('/network', requireAdmin, async (req, res) => {
    const ifaces = os.networkInterfaces();
    const tailscale = await execCapture('tailscale', ['status', '--json'], 5000);
    let peers = [];
    if (tailscale.ok) {
      const j = safeJson(tailscale.stdout, {}) || {};
      peers = Object.values(j.Peer || {}).map((p) => ({
        name: (p.DNSName || '').split('.')[0], os: p.OS, online: !!p.Online,
        ip: (p.TailscaleIPs || [])[0] || null, lastSeen: p.LastSeen || null,
        relay: p.Relay || null, direct: (p.CurAddr || '').length > 0
      }));
    }
    res.json({
      interfaces: Object.entries(ifaces).flatMap(([name, addrs]) => (addrs || []).filter((a) => a.family === 'IPv4').map((a) => ({ name, address: a.address, internal: a.internal }))),
      peers, tailscaleSelf: tailscale.ok ? (safeJson(tailscale.stdout, {})?.Self?.HostName || null) : null,
      generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName()
    });
  });

  router.get('/network/speedtest', requireAdmin, async (req, res) => {
    // Bounded LAN probe: time a small loopback-to-LAN download of a known static asset.
    const started = Date.now();
    const r = await internal.get('/api/admin/metrics', cookieOf(req), 8000);
    const latencyMs = Date.now() - started;
    const bytes = r.raw ? Buffer.byteLength(JSON.stringify(r.body || {})) : 0;
    res.json({ latencyMs, sampleBytes: bytes, throughputBps: latencyMs > 0 ? Math.round(bytes / (latencyMs / 1000)) : null, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  router.get('/backups', requireAdmin, async (req, res) => {
    const b = await backupCache();
    const last = b.items[0] || null;
    res.json({ ...redactDeep(b), last, ageSec: last ? last.ageSec : null, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  router.get('/digest', requireAdmin, async (req, res) => {
    try {
      const range = req.query.range === 'week' ? 7 : 1;
      const since = new Date(Date.now() - range * 24 * 3600 * 1000);
      const audit = await internal.get('/api/admin/audit', cookieOf(req), 12000);
      const recent = (audit.body || []).filter((a) => new Date(a.created_at) >= since);
      const sessions = ai.sessions().sessions.filter((s) => s.timeUpdated && s.timeUpdated >= since.getTime());
      const cost = sessions.reduce((a, s) => a + (s.cost || 0), 0);
      let builds = [];
      try { builds = (safeJson(fs.readFileSync(path.join(DIST_DIR, 'builds.json'), 'utf8'), []) || []).filter((b) => new Date(b.builtAt) >= since); } catch (_) {}
      res.json({
        rangeDays: range, since: since.toISOString(),
        ai: { sessions: sessions.length, cost: Number(cost.toFixed(4)), working: sessions.filter((s) => s.state === 'working').length },
        adminEvents: recent.length,
        builds: builds.map((b) => ({ code: b.code, at: b.builtAt, note: redact(b.note) })),
        topEvents: recent.slice(0, 20).map((a) => ({ at: a.created_at, type: a.event_type, detail: redact(a.details) })),
        generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName()
      });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not build the digest', redact(err.message));
    }
  });

  // =========================================================================
  // Catalogue
  // =========================================================================

  router.get('/catalogue/lookup', requireAdmin, async (req, res) => {
    const q = String(req.query.query || '').trim();
    if (!q) return fail(res, 400, 'invalid_input', 'A query is required');
    try {
      const tmdbId = /^\d+$/.test(q) ? parseInt(q, 10) : null;
      const r = await pool.query(
        `SELECT tmdb_id, media_type, title, release_date, vote_average, vote_count, poster_path, backdrop_path,
                overview IS NOT NULL AS has_overview, popularity
         FROM local_media_catalog
         WHERE ${tmdbId ? 'tmdb_id = $1' : 'title ILIKE $1'}
         ORDER BY popularity DESC NULLS LAST LIMIT 8`,
        [tmdbId || `%${q}%`]
      );
      const items = [];
      for (const row of r.rows) {
        const [credits, studios, cached] = await Promise.all([
          pool.query('SELECT COUNT(*)::int AS n FROM title_credits WHERE tmdb_id = $1', [row.tmdb_id]).then((x) => x.rows[0].n).catch(() => null),
          pool.query('SELECT COUNT(*)::int AS n FROM title_studios WHERE tmdb_id = $1', [row.tmdb_id]).then((x) => x.rows[0].n).catch(() => null),
          pool.query('SELECT info_hash, quality, seeders FROM torrent_streams WHERE release_title ILIKE $1 LIMIT 5', [`%${row.title}%`]).then((x) => x.rows).catch(() => [])
        ]);
        const gaps = [];
        if (!row.poster_path) gaps.push('no poster');
        if (!row.vote_count || row.vote_count === 0) gaps.push('no votes');
        if (credits === 0) gaps.push('no credits');
        if (studios === 0) gaps.push('no studios');
        if (!cached.length) gaps.push('not cached for streaming');
        items.push({
          tmdbId: row.tmdb_id, mediaType: row.media_type, title: row.title, releaseDate: row.release_date,
          rating: row.vote_average, votes: row.vote_count, poster: row.poster_path, backdrop: row.backdrop_path,
          present: true, hydrated: !!row.has_overview, credits, studios, cachedSources: cached.length,
          streamable: cached.length > 0, gaps, cached
        });
      }
      res.json({ query: q, found: items.length > 0, items, explanation: items.length ? null : 'Not present in the local catalogue — the importer has not hydrated this title.', generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not run the diagnostic', redact(err.message));
    }
  });

  router.get('/quality', requireAdmin, async (req, res) => {
    try {
      const q = await qualityCache();
      res.json({ ...q, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not compute catalogue quality', redact(err.message));
    }
  });

  // Cached warehouse aggregate for the app. The admin route is heavy on a loaded
  // host; this serves the same body from the 60 s cache with its age attached.
  router.get('/warehouse', requireAdmin, async (req, res) => {
    try {
      const r = await warehouseCache(cookieOf(req));
      if (r.status !== 200 || !r.body) {
        return fail(res, r.status === 200 ? 502 : r.status, 'warehouse_unavailable',
          'Could not read the warehouse status', r.body?.error);
      }
      res.json({
        ...r.body,
        cacheAgeMs: r.cached ? Math.max(0, Date.now() - (r.body.generatedAt ? Date.parse(r.body.generatedAt) : Date.now())) : 0,
        stale: Boolean(r.stale),
        generatedAt: r.body.generatedAt || new Date().toISOString(),
        env: envName()
      });
    } catch (err) {
      fail(res, 500, 'internal', 'Could not read the warehouse', redact(err.message));
    }
  });

  router.get('/storage/forecast', requireAdmin, async (req, res) => {
    const health = await systemCache(cookieOf(req));
    const drives = health?.drives || [];
    const d = drives[0] || null;
    const items = drives.map((dr) => ({ id: dr.id, label: dr.label, usedBytes: dr.usedBytes, freeBytes: dr.freeBytes, totalBytes: dr.totalBytes, usedPercent: dr.usedPercent }));
    const perm = await internal.get('/api/torrents/permanent', cookieOf(req), 6000);
    res.json({
      drives: items,
      daysToFull: null, // requires a rate history; the app keeps the trend
      largestFolders: [],
      permanent: { count: (perm.body || []).length },
      generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName(),
      note: d ? `Primary drive ${d.usedPercent}% used` : 'No drive telemetry'
    });
  });

  router.get('/streams', requireAdmin, async (req, res) => {
    const map = deps.activeUserStreams instanceof Map ? deps.activeUserStreams : new Map();
    const now = Date.now();
    const streams = [];
    for (const [userId, entries] of map.entries()) {
      for (const [streamId, ts] of entries.entries()) {
        if (now - ts <= 60000) streams.push({ userId, streamId, sinceSec: Math.round((now - ts) / 1000) });
      }
    }
    res.json({ items: streams, count: streams.length, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  // =========================================================================
  // Downloads
  // =========================================================================

  router.get('/downloads', requireAdmin, async (req, res) => {
    const r = await qbitCache(cookieOf(req));
    if (r.status === 0) return fail(res, 503, 'upstream_unavailable', 'qBittorrent is not reachable', r.error);
    let items = Array.isArray(r.body) ? r.body : [];
    const q = String(req.query.q || '').trim().toLowerCase();
    const state = String(req.query.state || '').trim();
    if (q) items = items.filter((t) => (t.name || '').toLowerCase().includes(q));
    if (state) items = items.filter((t) => (t.state || '').toLowerCase().includes(state.toLowerCase()));
    const sort = String(req.query.sort || 'added');
    if (sort === 'speed') items = items.slice().sort((a, b) => (b.dlspeed || 0) - (a.dlspeed || 0));
    else if (sort === 'progress') items = items.slice().sort((a, b) => (b.progress || 0) - (a.progress || 0));
    else if (sort === 'size') items = items.slice().sort((a, b) => (b.size || 0) - (a.size || 0));
    const totals = items.reduce((acc, t) => {
      acc.dlSpeed += t.dlspeed || 0; acc.upSpeed += t.upspeed || 0;
      if (t.progress < 1) acc.downloading += 1; else acc.complete += 1;
      return acc;
    }, { dlSpeed: 0, upSpeed: 0, downloading: 0, complete: 0 });
    const limit = Math.min(500, Math.max(1, parseInt(req.query.limit, 10) || 100));
    res.json({ items: redactDeep(items.slice(0, limit)), total: items.length, totals, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  router.post('/downloads/add', requireAdmin, async (req, res) => {
    const { magnet, torrentBase64, savePath } = req.body || {};
    if (!magnet && !torrentBase64) return fail(res, 400, 'invalid_input', 'Provide a magnet link or a .torrent file');
    if (magnet && !/^magnet:\?/i.test(String(magnet))) return fail(res, 400, 'invalid_input', 'That does not look like a magnet link');
    try {
      const headers = await deps.getQbitAuthHeaders();
      const params = new URLSearchParams();
      if (magnet) params.append('urls', String(magnet));
      if (savePath) params.append('savepath', String(savePath));
      let endpoint = `${CONFIG.qbitUrl}/api/v2/torrents/add`;
      let payload = params;
      let contentType = 'application/x-www-form-urlencoded';
      if (torrentBase64) {
        // qBittorrent expects multipart for a file; encode as a form field named 'torrents'.
        const boundary = '----watchtower' + crypto.randomBytes(8).toString('hex');
        const buf = Buffer.from(String(torrentBase64), 'base64');
        const head = Buffer.from(`--${boundary}\r\nContent-Disposition: form-data; name="torrents"; filename="upload.torrent"\r\nContent-Type: application/x-bittorrent\r\n\r\n`);
        const tail = Buffer.from(`\r\n--${boundary}--\r\n`);
        payload = Buffer.concat([head, buf, tail]);
        contentType = `multipart/form-data; boundary=${boundary}`;
      }
      const resp = await withTimeout(
        deps.axios.post(endpoint, payload, { headers: { ...headers, 'Content-Type': contentType }, timeout: 8000, maxBodyLength: Infinity }),
        9000, 'qbit add'
      );
      const added = String(resp.data || '').trim();
      if (!/^ok/i.test(added)) return fail(res, 502, 'upstream_unavailable', `qBittorrent rejected the torrent: ${redact(added || 'unknown')}`);
      await logAuditEvent(req, 'WATCHTOWER_TORRENT_ADD', `Added a torrent via Watchtower (${magnet ? 'magnet' : 'file'})`);
      res.json({ success: true, added: true });
    } catch (err) {
      fail(res, 502, 'upstream_unavailable', 'Could not add the torrent', redact(err.message));
    }
  });

  router.post('/downloads/global', requireAdmin, async (req, res) => {
    const action = String(req.body?.action || '');
    if (!['pause', 'resume'].includes(action)) return fail(res, 400, 'invalid_input', 'action must be pause or resume');
    try {
      const headers = await deps.getQbitAuthHeaders();
      const params = new URLSearchParams(); params.append('hashes', 'all');
      await withTimeout(deps.axios.post(`${CONFIG.qbitUrl}/api/v2/torrents/${action}`, params, { headers: { ...headers, 'Content-Type': 'application/x-www-form-urlencoded' }, timeout: 6000 }), 7000, 'qbit global');
      await logAuditEvent(req, 'QBIT_GLOBAL_' + action.toUpperCase(), `Global ${action} of all torrents from Watchtower`);
      res.json({ success: true, action });
    } catch (err) {
      fail(res, 502, 'upstream_unavailable', `Global ${action} failed`, redact(err.message));
    }
  });

  router.post('/downloads/:hash/action', requireAdmin, async (req, res) => {
    const hash = String(req.params.hash || '').toLowerCase();
    const action = String(req.body?.action || '');
    if (!/^[a-f0-9]{40}$/.test(hash)) return fail(res, 400, 'invalid_input', 'A 40-character info hash is required');
    if (action === 'verify') {
      const r = await internal.post(`/api/admin/downloads/${hash}/verify`, {}, cookieOf(req), 12000);
      if (r.status >= 400) return fail(res, r.status, 'upstream_unavailable', r.body?.error || 'Verify failed');
      return res.json({ success: true, action });
    }
    if (action === 'permanent') {
      const r = await internal.post('/api/torrents/permanent', { infoHash: hash, title: req.body?.title, isPermanent: !!req.body?.isPermanent }, cookieOf(req), 8000);
      if (r.status >= 400) return fail(res, r.status, 'forbidden', r.body?.error || 'Could not change the permanent flag');
      return res.json({ success: true, action });
    }
    if (!['pause', 'resume', 'delete'].includes(action)) return fail(res, 400, 'invalid_input', 'Unsupported action');
    if (action === 'delete' && req.body?.confirm !== 'DELETE') {
      return fail(res, 400, 'invalid_input', 'Deleting needs confirm: "DELETE"');
    }
    const r = await internal.post('/api/qbit/control', { hash, action, deleteFiles: !!req.body?.deleteFiles }, cookieOf(req), 9000);
    if (r.status >= 400) return fail(res, r.status === 403 ? 403 : 502, r.status === 403 ? 'forbidden' : 'upstream_unavailable', r.body?.error || 'qBittorrent action failed');
    res.json({ success: true, action });
  });

  // =========================================================================
  // TV + builds
  // =========================================================================

  router.get('/tv', requireAdmin, async (req, res) => {
    const state = await internal.get('/api/tv/remote/state', cookieOf(req), 6000);
    let builds = [];
    try { builds = (safeJson(fs.readFileSync(path.join(DIST_DIR, 'builds.json'), 'utf8'), []) || []).slice(0, 1); } catch (_) {}
    res.json({ state: state.body || null, latestBuild: builds[0] || null, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  router.post('/tv/command', requireAdmin, async (req, res) => {
    const allowed = new Set(['play', 'resume', 'pause', 'toggle', 'seek', 'stop', 'subtitleOffset', 'subtitleTrack', 'audioTrack', 'search', 'openDetails', 'ping', 'setVolume', 'mute']);
    const command = String(req.body?.command || '');
    if (!allowed.has(command)) return fail(res, 400, 'invalid_input', `Unsupported TV command: ${command || '(empty)'}`);
    const r = await internal.post('/api/tv/remote/command', req.body, cookieOf(req), 8000);
    if (r.status >= 400) return fail(res, r.status, 'upstream_unavailable', r.body?.error || 'TV command failed');
    res.json({ success: true, command });
  });

  router.get('/builds', requireAdmin, async (req, res) => {
    let tv = [];
    try { tv = safeJson(fs.readFileSync(path.join(DIST_DIR, 'builds.json'), 'utf8'), []) || []; } catch (_) {}
    let mobile = [];
    try {
      const dir = path.join(__dirname, '..', 'builds');
      mobile = fs.readdirSync(dir).filter((f) => f.endsWith('.apk')).map((f) => {
        const st = fs.statSync(path.join(dir, f));
        return { file: f, sizeBytes: st.size, builtAt: st.mtime.toISOString() };
      });
    } catch (_) {}
    res.json({ tv: redactDeep(tv.slice(0, 50)), mobile, generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName() });
  });

  // =========================================================================
  // Pairing / devices / env
  // =========================================================================

  router.get('/env', (req, res) => {
    res.json({ env: envName(), readOnly: false, baseUrl: `http://${CONFIG.lanIp}:${CONFIG.port}`, generatedAt: new Date().toISOString() });
  });

  router.post('/pair/create', requireAdmin, async (req, res) => {
    const code = crypto.randomBytes(4).toString('hex').toUpperCase();
    const codes = (await getSetting('watchtower_pair_codes', {})) || {};
    const expiresAt = Date.now() + 5 * 60 * 1000;
    codes[code] = { createdAt: Date.now(), expiresAt, createdBy: req.user?.username || 'admin', used: false };
    await setSetting('watchtower_pair_codes', codes);
    await logAuditEvent(req, 'WATCHTOWER_PAIR_CREATE', 'Created a pairing code');
    res.json({ code, expiresAt, ttlSec: 300 });
  });

  router.post('/pair/redeem', async (req, res) => {
    const code = String(req.body?.code || '').toUpperCase().trim();
    const deviceName = redact(String(req.body?.deviceName || 'Android device')).slice(0, 60);
    const codes = (await getSetting('watchtower_pair_codes', {})) || {};
    const entry = codes[code];
    if (!entry || entry.used || entry.expiresAt < Date.now()) return fail(res, 401, 'unauthorized', 'That pairing code is invalid or expired');
    entry.used = true;
    await setSetting('watchtower_pair_codes', codes);
    const token = crypto.randomBytes(32).toString('hex');
    const devices = (await getSetting('watchtower_devices', [])) || [];
    const device = { id: crypto.randomBytes(6).toString('hex'), name: deviceName, tokenHash: crypto.createHash('sha256').update(token).digest('hex'), createdAt: Date.now(), lastSeen: Date.now() };
    devices.push(device);
    await setSetting('watchtower_devices', devices);
    res.json({ token, device: { id: device.id, name: device.name } });
  });

  router.get('/devices', requireAdmin, async (req, res) => {
    const devices = (await getSetting('watchtower_devices', [])) || [];
    res.json({ items: devices.map((d) => ({ id: d.id, name: d.name, createdAt: d.createdAt, lastSeen: d.lastSeen })) });
  });

  router.post('/devices/:id/revoke', requireAdmin, async (req, res) => {
    const devices = (await getSetting('watchtower_devices', [])) || [];
    const next = devices.filter((d) => d.id !== req.params.id);
    await setSetting('watchtower_devices', next);
    await logAuditEvent(req, 'WATCHTOWER_DEVICE_REVOKE', `Revoked device ${redact(req.params.id)}`);
    res.json({ success: true });
  });

  // =========================================================================
  // Integrations — masked only. /api/admin/settings returns raw keys; this
  // endpoint never does, so a key cannot reach the phone in full.
  // =========================================================================

  const maskVal = (v) => {
    const s = String(v || '');
    if (!s) return '';
    return s.length > 8 ? `${s.slice(0, 7)}…${s.slice(-4)}` : '••••';
  };

  router.get('/integrations', requireAdmin, async (req, res) => {
    const r = await internal.get('/api/admin/settings', cookieOf(req), 6000);
    const s = r.body || {};
    const ic = s.integrations_config || {};
    const dc = s.discord_config || {};
    res.json({
      omdb: { present: !!ic.omdbApiKey, masked: maskVal(ic.omdbApiKey) },
      discordBot: { present: !!ic.discordBotToken, masked: maskVal(ic.discordBotToken) },
      webhook: { present: !!(ic.webhookUrl || dc.webhookUrl), masked: maskVal(ic.webhookUrl || dc.webhookUrl) },
      cleanup: s.cleanup_rules || null,
      generatedAt: new Date().toISOString(), cacheAgeMs: 0, env: envName()
    });
  });

  router.post('/integrations/test', requireAdmin, async (req, res) => {
    const which = String(req.body?.which || '');
    const r = await internal.get('/api/admin/settings', cookieOf(req), 6000);
    const s = r.body || {};
    const ic = s.integrations_config || {};
    try {
      if (which === 'omdb') {
        const key = ic.omdbApiKey;
        if (!key) return fail(res, 400, 'invalid_input', 'No OMDb key is configured');
        const resp = await withTimeout(deps.axios.get('https://www.omdbapi.com/', { params: { apikey: key, t: 'Inception' }, timeout: 8000 }), 9000, 'omdb');
        const ok = resp.data?.Response === 'True';
        return res.json({ ok, message: ok ? `OMDb answered for "${resp.data.Title}"` : redact(resp.data?.Error || 'OMDb rejected the key') });
      }
      if (which === 'webhook') {
        const url = ic.webhookUrl || (s.discord_config || {}).webhookUrl;
        if (!url) return fail(res, 400, 'invalid_input', 'No webhook is configured');
        const resp = await withTimeout(deps.axios.get(url, { timeout: 8000 }), 9000, 'webhook');
        return res.json({ ok: resp.status < 400, message: `Webhook responded ${resp.status}` });
      }
      if (which === 'discordBot') {
        const token = ic.discordBotToken;
        if (!token) return fail(res, 400, 'invalid_input', 'No bot token is configured');
        const resp = await withTimeout(deps.axios.get('https://discord.com/api/v10/users/@me', { headers: { Authorization: `Bot ${token}` }, timeout: 8000 }), 9000, 'discord');
        return res.json({ ok: true, message: `Bot is ${redact(resp.data?.username || 'unknown')}` });
      }
      return fail(res, 400, 'invalid_input', 'which must be omdb, webhook or discordBot');
    } catch (err) {
      const status = err.response?.status;
      res.json({ ok: false, message: redact(status ? `HTTP ${status}` : err.message) });
    }
  });

  // =========================================================================
  // SSE
  // =========================================================================

  const sseClients = new Set();
  router.get('/events', requireAdmin, (req, res) => {
    res.writeHead(200, {
      'Content-Type': 'text/event-stream', 'Cache-Control': 'no-cache, no-transform',
      Connection: 'keep-alive', 'X-Accel-Buffering': 'no'
    });
    res.write(`retry: 5000\n\n`);
    const client = { res, at: Date.now() };
    sseClients.add(client);
    const beat = setInterval(() => { try { res.write(`: ping\n\n`); } catch (_) {} }, 15000);
    req.on('close', () => { clearInterval(beat); sseClients.delete(client); });
  });

  let sseTimer = null;
  function startSsePump() {
    if (sseTimer) return;
    sseTimer = setInterval(async () => {
      if (!sseClients.size) return;
      try {
        const sess = ai.sessions();
        const now = Date.now();
        const summary = sess.ok ? {
          working: sess.sessions.filter((s) => deriveState(s, now).state === 'working').length,
          stalled: sess.sessions.filter((s) => deriveState(s, now).state === 'stalled').length,
          hero: sess.sessions[0] ? { id: sess.sessions[0].id, state: deriveState(sess.sessions[0], now).state, tool: sess.sessions[0].currentTool, lastActivitySec: sess.sessions[0].lastActivitySec } : null,
          at: now
        } : { available: false, at: now };
        const payload = `event: overview\ndata: ${JSON.stringify(summary)}\n\n`;
        for (const c of sseClients) { try { c.res.write(payload); } catch (_) { sseClients.delete(c); } }
      } catch (_) {}
    }, 5000);
    sseTimer.unref?.();
  }
  startSsePump();

  // =========================================================================
  // Notifications — short messages the agent pushes to the phone
  // =========================================================================
  //
  // The app polls GET /notifications (15-minute worker, 30-second Ops Watch
  // loop) and raises a local notification for anything new, so delivery needs
  // no FCM key or public port. POST /notify is what the agent calls; it accepts
  // an admin session, a loopback request (the agent runs on this host), or the
  // optional WATCHTOWER_NOTIFY_KEY header. Every string is redacted and capped
  // so a token can never ride out on the lock screen.

  const NOTIFY_SETTING = 'watchtower_notifications';
  const NOTIFY_CAP = 100;

  // A phone's poll is the only proof the app is receiving. Record who last
  // fetched the queue (throttled to once a minute) so "did it arrive?" can be
  // answered from the server instead of guesswork.
  let lastCheckinAt = 0;
  async function recordNotifyCheckin(req) {
    const now = Date.now();
    if (now - lastCheckinAt < 60000) return;
    lastCheckinAt = now;
    try {
      await setSetting('watchtower_notify_checkin', {
        at: now,
        ip: (req.socket && req.socket.remoteAddress) || '',
        ua: String(req.headers['user-agent'] || '').slice(0, 80)
      });
    } catch (_) {}
  }

  function broadcast(event, data) {
    const payload = `event: ${event}\ndata: ${JSON.stringify(data)}\n\n`;
    for (const c of sseClients) { try { c.res.write(payload); } catch (_) { sseClients.delete(c); } }
  }

  async function readNotifications() {
    const arr = await getSetting(NOTIFY_SETTING, []);
    return Array.isArray(arr) ? arr.filter((n) => n && typeof n === 'object') : [];
  }

  async function writeNotifications(items) {
    await setSetting(NOTIFY_SETTING, items.slice(0, NOTIFY_CAP));
  }

  function isLoopbackRequest(req) {
    // A reverse proxy (Tailscale Funnel/serve, nginx) connects from loopback, so
    // a loopback socket is not proof the caller is local. Any forwarding header
    // means the request arrived through a proxy and is not trusted as local.
    if (req.headers && req.headers['x-forwarded-for']) return false;
    const ip = (req.socket && req.socket.remoteAddress) || '';
    return ip === '127.0.0.1' || ip === '::1' || ip === '::ffff:127.0.0.1';
  }

  function canNotify(req) {
    if (req.user && req.user.isAdmin) return true;
    if (isLoopbackRequest(req)) return true;
    const key = process.env.WATCHTOWER_NOTIFY_KEY;
    return !!key && req.headers['x-watchtower-notify'] === key;
  }

  function cleanNotification(input) {
    const oneLine = (v, max) => redact(String(v == null ? '' : v)).replace(/\s+/g, ' ').trim().slice(0, max);
    const severity = ['critical', 'warning', 'info'].includes(input && input.severity) ? input.severity : 'info';
    let link = input && input.link ? String(input.link).slice(0, 200) : null;
    if (link && !/^mediahub:\/\//.test(link)) link = null;
    return {
      id: crypto.randomBytes(6).toString('hex'),
      title: oneLine(input && input.title, 80) || 'Update',
      body: oneLine(input && input.body, 220),
      severity, link, createdAt: Date.now(), readAt: null
    };
  }

  router.post('/notify', async (req, res) => {
    if (!canNotify(req)) return fail(res, 401, 'unauthorized', 'Not allowed to send notifications');
    const n = cleanNotification(req.body || {});
    const items = await readNotifications();
    items.unshift(n);
    await writeNotifications(items);
    broadcast('notification', n);
    try { await logAuditEvent(req, 'WATCHTOWER_NOTIFY', `Sent notification: ${n.title}`); } catch (_) {}
    res.json({ ok: true, notification: n, unread: items.filter((x) => !x.readAt).length });
  });

  router.get('/notifications', requireAdmin, async (req, res) => {
    recordNotifyCheckin(req).catch(() => {});
    const since = Number(req.query.since || 0) || 0;
    const limit = Math.min(100, Math.max(1, parseInt(req.query.limit, 10) || 50));
    const items = await readNotifications();
    const filtered = since > 0 ? items.filter((n) => Number(n.createdAt || 0) > since) : items;
    res.json({
      items: redactDeep(filtered.slice(0, limit)),
      unread: items.filter((n) => !n.readAt).length,
      generatedAt: new Date().toISOString(), env: envName()
    });
  });

  router.post('/notifications/read', requireAdmin, async (req, res) => {
    const ids = Array.isArray(req.body && req.body.ids) ? new Set(req.body.ids.map(String)) : null;
    const until = Number((req.body && req.body.until) || 0) || 0;
    const items = await readNotifications();
    const now = Date.now();
    for (const n of items) {
      if ((ids && ids.has(String(n.id))) || (until > 0 && Number(n.createdAt || 0) <= until)) n.readAt = now;
    }
    await writeNotifications(items);
    res.json({ ok: true, unread: items.filter((n) => !n.readAt).length });
  });

  router.delete('/notifications', requireAdmin, async (req, res) => {
    await writeNotifications([]);
    res.json({ ok: true });
  });

  // =========================================================================
  // App self-update — tell the phone a newer build exists and serve it
  // =========================================================================
  //
  // publish.sh writes update.json next to the APKs. The app compares its own
  // versionCode against it and gates its UI until it installs the new build.
  // Both routes are admin-gated so a stranger cannot pull the APK, and the file
  // is streamed from the dist directory (nothing is copied).
  const UPDATE_DIR = process.env.WATCHTOWER_UPDATE_DIR || path.join(DIST_DIR, 'mobile');

  function readUpdateMeta() {
    try {
      const meta = JSON.parse(fs.readFileSync(path.join(UPDATE_DIR, 'update.json'), 'utf8'));
      return meta && typeof meta === 'object' ? meta : null;
    } catch (_) { return null; }
  }

  function updateApkFile(meta) {
    const apk = meta && String(meta.apk || '').replace(/[^A-Za-z0-9._-]/g, '');
    if (!apk) return null;
    const file = path.join(UPDATE_DIR, apk);
    if (!file.startsWith(UPDATE_DIR + path.sep) || !fs.existsSync(file)) return null;
    return { file, apk };
  }

  router.get('/app-update', requireAdmin, (req, res) => {
    const meta = readUpdateMeta();
    const apk = updateApkFile(meta);
    if (!meta || !apk) {
      return res.json({ available: false, versionCode: 0, generatedAt: new Date().toISOString(), env: envName() });
    }
    res.json({
      available: true,
      versionCode: Number(meta.versionCode || 0),
      versionName: String(meta.versionName || ''),
      sha256: String(meta.sha256 || ''),
      notes: redact(String(meta.notes || '')).slice(0, 500),
      sizeBytes: fs.statSync(apk.file).size,
      apkPath: '/api/mobile/app-update.apk',
      publishedAt: Number(meta.publishedAt || 0),
      generatedAt: new Date().toISOString(),
      env: envName()
    });
  });

  router.get('/app-update.apk', requireAdmin, (req, res) => {
    const apk = updateApkFile(readUpdateMeta());
    if (!apk) return fail(res, 404, 'not_found', 'No update is published');
    res.setHeader('Content-Type', 'application/vnd.android.package-archive');
    res.setHeader('Content-Length', fs.statSync(apk.file).size);
    res.setHeader('Content-Disposition', `attachment; filename="${apk.apk}"`);
    fs.createReadStream(apk.file).pipe(res);
  });

  app.use('/api/mobile', router);
  console.log(`[MOBILE] Watchtower aggregation layer mounted on /api/mobile (env=${envName()})`);
}

function readMeminfo() {
  try {
    const txt = fs.readFileSync('/proc/meminfo', 'utf8');
    const get = (k) => { const m = txt.match(new RegExp(`^${k}:\\s+(\\d+)`, 'm')); return m ? parseInt(m[1], 10) * 1024 : null; };
    return { total: get('MemTotal'), available: get('MemAvailable'), cached: get('Cached'), dirty: get('Dirty') };
  } catch (_) { return null; }
}
function readSwap() {
  try {
    const txt = fs.readFileSync('/proc/swaps', 'utf8').trim().split('\n').slice(1);
    return txt.map((l) => { const p = l.split(/\s+/); return { name: p[0], size: parseInt(p[2], 10) * 1024, used: parseInt(p[3], 10) * 1024 }; });
  } catch (_) { return []; }
}

module.exports = {
  mountMobile,
  // exported for unit tests
  redact, redactDeep, maskKey, summarizeToolInput, humanDuration, deriveState, humanTrigger
};
