'use strict';

/**
 * Cross-device Google TV Streamer 4K remote bridge verification.
 *
 * Exercises the live staging server (127.0.0.1:3001) over real HTTP + SSE:
 *   - auth gating on the SSE/command surface
 *   - zero-friction bootstrap session minting
 *   - "Play on Google TV" handoff with an exact mid-watch timestamp
 *   - live subtitle ±100ms offset shifting with clamping
 *   - device SSE stream actually receiving dispatched commands
 *
 * Run: node tests/tv-remote.test.js
 */

const assert = require('node:assert');
const http = require('node:http');

const BASE_HOST = process.env.MH_TV_HOST || '127.0.0.1';
const BASE_PORT = parseInt(process.env.MH_TV_PORT || '3001', 10);

const results = [];
let failures = 0;

function record(name, ok, error) {
  results.push({ name, ok, error });
  if (!ok) failures++;
}

async function check(name, fn) {
  try {
    await fn();
    record(name, true);
  } catch (err) {
    record(name, false, err.message);
  }
}

function request(method, path, { token, body, headers = {} } = {}) {
  return new Promise((resolve, reject) => {
    const payload = body === undefined ? null : JSON.stringify(body);
    const reqHeaders = { ...headers };
    if (payload) {
      reqHeaders['Content-Type'] = 'application/json';
      reqHeaders['Content-Length'] = Buffer.byteLength(payload);
    }
    if (token) reqHeaders['Cookie'] = `mh_session=${token}`;
    const req = http.request(
      { host: BASE_HOST, port: BASE_PORT, method, path, headers: reqHeaders },
      (res) => {
        let data = '';
        res.setEncoding('utf8');
        res.on('data', (c) => { data += c; });
        res.on('end', () => {
          let json = null;
          try { json = JSON.parse(data); } catch (_e) { /* non-JSON body */ }
          resolve({ status: res.statusCode, headers: res.headers, body: data, json });
        });
      }
    );
    req.on('error', reject);
    if (payload) req.write(payload);
    req.end();
  });
}

/** Open the device SSE stream and collect data lines for the full window. */
function openDeviceStream(token, flavour, collectMs) {
  return new Promise((resolve, reject) => {
    const events = [];
    let status = 0;
    let settled = false;
    const req = http.request(
      {
        host: BASE_HOST, port: BASE_PORT, method: 'GET',
        path: `/api/tv/remote/events?role=device&flavour=${encodeURIComponent(flavour || 'staging')}`,
        headers: token ? { Cookie: `mh_session=${token}` } : {}
      },
      (res) => {
        status = res.statusCode;
        let buf = '';
        res.setEncoding('utf8');
        res.on('data', (chunk) => {
          buf += chunk;
          let idx;
          while ((idx = buf.indexOf('\n\n')) !== -1) {
            const frame = buf.slice(0, idx);
            buf = buf.slice(idx + 2);
            for (const line of frame.split('\n')) {
              if (line.startsWith('data: ')) {
                try { events.push(JSON.parse(line.slice(6))); } catch (_e) { /* ignore */ }
              }
            }
          }
        });
      }
    );
    const finish = () => {
      if (settled) return;
      settled = true;
      req.destroy();
      resolve({ status, events });
    };
    req.on('error', () => finish());
    setTimeout(finish, collectMs);
    req.end();
  });
}

(async () => {
  // --- 1. Auth gating ------------------------------------------------------
  await check('GET /api/tv/remote/state rejects anonymous', async () => {
    const r = await request('GET', '/api/tv/remote/state');
    assert.strictEqual(r.status, 401, `expected 401, got ${r.status}`);
  });

  await check('POST /api/tv/remote/command rejects anonymous', async () => {
    const r = await request('POST', '/api/tv/remote/command', { body: { command: 'pause' } });
    assert.strictEqual(r.status, 401, `expected 401, got ${r.status}`);
  });

  await check('GET /api/tv/remote/events (web) rejects anonymous', async () => {
    const r = await request('GET', '/api/tv/remote/events');
    assert.strictEqual(r.status, 401, `expected 401, got ${r.status}`);
  });

  // --- 2. Bootstrap session ------------------------------------------------
  let token = null;
  await check('POST /api/tv/bootstrap-session mints an operator session', async () => {
    const r = await request('POST', '/api/tv/bootstrap-session', { body: { username: 'admin', device: 'unit-test' } });
    assert.strictEqual(r.status, 200, `expected 200, got ${r.status}`);
    assert.ok(r.json && r.json.token && r.json.token.length >= 32, 'missing token');
    assert.strictEqual(r.json.username, 'admin');
    assert.ok(r.json.profileId > 0, 'profile id not resolved');
    token = r.json.token;
  });

  if (!token) {
    // Fall back to a directly minted token so downstream checks still run.
    try {
      const cp = require('node:child_process');
      const out = cp.execSync(`node ${require('node:path').join(__dirname, '..', 'scripts', 'staging-session.js')} admin 1`, { encoding: 'utf8' });
      token = JSON.parse(out).token;
    } catch (_e) { /* leave null */ }
  }

  await check('Authenticated GET /api/tv/remote/state returns a snapshot', async () => {
    const r = await request('GET', '/api/tv/remote/state', { token });
    assert.strictEqual(r.status, 200, `expected 200, got ${r.status}`);
    assert.strictEqual(r.json.type, 'tv-state');
    assert.ok(typeof r.json.online === 'boolean', 'online flag missing');
    assert.ok(typeof r.json.subtitleOffsetMs === 'number', 'subtitle offset missing');
  });

  // --- 3. Play-on-TV handoff ----------------------------------------------
  const HANDOFF_SEC = 2052; // 34:12
  await check('POST /api/tv/remote/command dispatches a mid-watch handoff', async () => {
    const r = await request('POST', '/api/tv/remote/command', {
      token,
      body: { command: 'play', tmdbId: 27205, mediaType: 'movie', title: 'Inception', infoHash: 'hash0001', isLocal: true, positionSec: HANDOFF_SEC }
    });
    assert.strictEqual(r.status, 200, `expected 200, got ${r.status}`);
    assert.strictEqual(r.json.ok, true);
    assert.strictEqual(r.json.command, 'play');
    assert.strictEqual(r.json.state.positionSec, HANDOFF_SEC, 'handoff timestamp not preserved');
    assert.strictEqual(r.json.state.title, 'Inception');
    assert.strictEqual(r.json.state.playbackState, 'playing');
  });

  await check('Invalid command is rejected with 400', async () => {
    const r = await request('POST', '/api/tv/remote/command', { token, body: { command: 'self-destruct' } });
    assert.strictEqual(r.status, 400, `expected 400, got ${r.status}`);
  });

  await check('Pause / resume transitions update playback state', async () => {
    const p = await request('POST', '/api/tv/remote/command', { token, body: { command: 'pause' } });
    assert.strictEqual(p.json.state.playbackState, 'paused');
    assert.strictEqual(p.json.state.isPlaying, false);
    const r = await request('POST', '/api/tv/remote/command', { token, body: { command: 'resume' } });
    assert.strictEqual(r.json.state.playbackState, 'playing');
  });

  // --- 4. Subtitle offset shifting ----------------------------------------
  await check('Subtitle offset -100ms/+100ms nets to zero and clamps', async () => {
    await request('POST', '/api/tv/remote/command', { token, body: { command: 'subtitleOffset', valueMs: 0 } });
    const minus = await request('POST', '/api/tv/remote/command', { token, body: { command: 'subtitleOffset', deltaMs: -100 } });
    assert.strictEqual(minus.json.state.subtitleOffsetMs, -100, 'expected -100ms');
    const plus = await request('POST', '/api/tv/remote/command', { token, body: { command: 'subtitleOffset', deltaMs: 100 } });
    assert.strictEqual(plus.json.state.subtitleOffsetMs, 0, 'expected 0ms after +100ms');
    const big = await request('POST', '/api/tv/remote/command', { token, body: { command: 'subtitleOffset', deltaMs: 999999 } });
    assert.strictEqual(big.json.state.subtitleOffsetMs, 60000, 'upper clamp failed');
    await request('POST', '/api/tv/remote/command', { token, body: { command: 'subtitleOffset', valueMs: 0 } });
  });

  await check('seek command updates the shared playhead', async () => {
    const r = await request('POST', '/api/tv/remote/command', { token, body: { command: 'seek', positionSec: 900 } });
    assert.strictEqual(r.status, 200);
    assert.strictEqual(r.json.state.positionSec, 900);
  });

  // --- 5. Device SSE delivery ---------------------------------------------
  await check('Device SSE stream receives dispatched commands', async () => {
    const streamPromise = openDeviceStream(token, 'staging', 4000);
    await new Promise((r) => setTimeout(r, 400));
    await request('POST', '/api/tv/remote/command', {
      token, body: { command: 'search', query: 'christopher nolan' }
    });
    await request('POST', '/api/tv/remote/command', {
      token, body: { command: 'play', tmdbId: 157336, mediaType: 'movie', title: 'Interstellar', positionSec: 0 }
    });
    const { events, status } = await streamPromise;
    assert.ok(status === 200, `device stream status ${status}`);
    const kinds = events.map((e) => e.type);
    assert.ok(kinds.includes('tv-connected'), 'missing tv-connected frame');
    const cmdEvents = events.filter((e) => e.type === 'tv-command');
    assert.ok(cmdEvents.length >= 2, `expected >=2 commands, got ${cmdEvents.length}`);
    assert.ok(cmdEvents.some((e) => e.command === 'search' && e.query === 'christopher nolan'), 'search command not delivered');
    assert.ok(cmdEvents.some((e) => e.command === 'play' && e.title === 'Interstellar'), 'play command not delivered');
  });

  // --- Report --------------------------------------------------------------
  console.log('\n=== TV Remote Bridge Verification ===');
  for (const r of results) {
    console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name}${r.ok ? '' : `  — ${r.error}`}`);
  }
  console.log(`\n${results.length - failures}/${results.length} checks passed.`);
  process.exit(failures ? 1 : 0);
})().catch((err) => {
  console.error('[tv-remote] fatal:', err.stack || err.message);
  process.exit(1);
});
