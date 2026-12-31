'use strict';

const assert = require('node:assert');
const http = require('node:http');
const express = require('express');
const {
  createTvControlPlane,
  DEFAULT_DESIGN_CONFIG,
  DEFAULT_DESIGN_METRICS,
  DESIGN_METRICS_SCHEMA,
  DESIGN_SCREEN_GROUPS,
  DESIGN_SCREENS_META,
  ALLOWED_LAYOUTS,
  DESIGN_CATALOG,
  normalizeDesignConfig,
  normalizeDesignOverride,
  normalizeMetrics,
  mergeEffectiveDesign,
  isValidLanAdbTarget
} = require('../lib/tv-control');
const {
  createDownloadProbe,
  extractTechSpecsFromProbe,
  matchDriveForPath
} = require('../lib/download-probe');
const { routeStatement } = require('../lib/pools');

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
    record(name, false, err && err.stack ? err.message : String(err));
  }
}

function createMockPool() {
  const settings = new Map();
  const devices = new Map();
  const logs = [];
  let logSeq = 1;
  const profiles = [
    { id: 1, user_id: 1, name: 'Main', avatar_color: '#e50914', is_default: true, username: 'admin' },
    { id: 2, user_id: 1, name: 'Kids', avatar_color: '#3b82f6', is_default: false, username: 'admin' }
  ];

  return {
    async query(sql, params = []) {
      const s = String(sql).replace(/\s+/g, ' ').trim();
      if (/^CREATE TABLE/i.test(s)) return { rows: [], rowCount: 0 };

      if (/INSERT INTO system_settings/i.test(s)) {
        if (/VALUES \('tv_control_global_design'/i.test(s)) {
          const val = JSON.parse(params[0]);
          if (/ON CONFLICT .* DO NOTHING/i.test(s)) {
            if (!settings.has('tv_control_global_design')) {
              settings.set('tv_control_global_design', { value: val, updated_at: new Date().toISOString() });
            }
          } else {
            settings.set('tv_control_global_design', { value: val, updated_at: new Date().toISOString() });
          }
          return { rows: [], rowCount: 1 };
        }
        if (/VALUES \('tv_control_design_history'/i.test(s)) {
          settings.set('tv_control_design_history', { value: JSON.parse(params[0]), updated_at: new Date().toISOString() });
          return { rows: [], rowCount: 1 };
        }
        if (/VALUES \('tv_control_presets'/i.test(s)) {
          const val = params[0] ? JSON.parse(params[0]) : [];
          if (/ON CONFLICT .* DO NOTHING/i.test(s)) {
            if (!settings.has('tv_control_presets')) {
              settings.set('tv_control_presets', { value: val, updated_at: new Date().toISOString() });
            }
          } else {
            settings.set('tv_control_presets', { value: val, updated_at: new Date().toISOString() });
          }
          return { rows: [], rowCount: 1 };
        }
        if (/VALUES \('tv_control_shared_queue'/i.test(s)) {
          const val = params[0] ? JSON.parse(params[0]) : [];
          if (/ON CONFLICT .* DO NOTHING/i.test(s)) {
            if (!settings.has('tv_control_shared_queue')) {
              settings.set('tv_control_shared_queue', { value: val, updated_at: new Date().toISOString() });
            }
          } else {
            settings.set('tv_control_shared_queue', { value: val, updated_at: new Date().toISOString() });
          }
          return { rows: [], rowCount: 1 };
        }
      }

      if (/SELECT .* FROM system_settings WHERE key = 'tv_control_global_design'/i.test(s)) {
        const hit = settings.get('tv_control_global_design');
        return { rows: hit ? [hit] : [] };
      }
      if (/SELECT .* FROM system_settings WHERE key = 'tv_control_design_history'/i.test(s)) {
        const hit = settings.get('tv_control_design_history');
        return { rows: hit ? [hit] : [] };
      }
      if (/SELECT .* FROM system_settings WHERE key = 'tv_control_presets'/i.test(s)) {
        const hit = settings.get('tv_control_presets');
        return { rows: hit ? [hit] : [] };
      }
      if (/SELECT .* FROM system_settings WHERE key = 'tv_control_shared_queue'/i.test(s)) {
        const hit = settings.get('tv_control_shared_queue');
        return { rows: hit ? [hit] : [] };
      }

      if (/INSERT INTO tv_control_devices/i.test(s)) {
        const [
          deviceId, friendlyName, modelName, appVersion, buildCode, flavour,
          lastIp, userId, username, activeProfileId
        ] = params;
        const hasProfileName = params.length >= 12;
        const activeProfileName = hasProfileName ? params[10] : '';
        const lastState = hasProfileName ? JSON.parse(params[11] || '{}') : {};
        const existing = devices.get(deviceId);
        const now = new Date().toISOString();
        const row = existing ? {
          ...existing,
          friendly_name: existing.friendly_name === '' && friendlyName ? friendlyName : existing.friendly_name,
          model_name: modelName || existing.model_name,
          app_version: appVersion || existing.app_version,
          build_code: buildCode > 0 ? buildCode : existing.build_code,
          flavour: flavour || existing.flavour,
          last_ip: lastIp || existing.last_ip,
          user_id: userId ?? existing.user_id,
          username: username || existing.username,
          active_profile_id: activeProfileId > 0 ? activeProfileId : existing.active_profile_id,
          active_profile_name: activeProfileName || existing.active_profile_name,
          last_state: { ...(existing.last_state || {}), ...lastState },
          last_seen_at: now
        } : {
          device_id: deviceId,
          friendly_name: friendlyName || '',
          model_name: modelName || '',
          app_version: appVersion || '',
          build_code: buildCode || 0,
          flavour: flavour || 'native-tv',
          adb_target: '',
          last_ip: lastIp || '',
          user_id: userId ?? null,
          username: username || '',
          active_profile_id: activeProfileId || 0,
          active_profile_name: activeProfileName || '',
          design_override: null,
          settings_override: null,
          last_state: lastState,
          created_at: now,
          last_seen_at: now
        };
        devices.set(deviceId, row);
        return { rows: [row], rowCount: 1 };
      }

      if (/SELECT \* FROM tv_control_devices WHERE device_id = \$1/i.test(s)) {
        const hit = devices.get(params[0]);
        return { rows: hit ? [hit] : [] };
      }
      if (/SELECT \* FROM tv_control_devices ORDER BY/i.test(s)) {
        return { rows: [...devices.values()] };
      }
      if (/SELECT device_id, friendly_name, design_override, settings_override FROM tv_control_devices/i.test(s)) {
        return { rows: [...devices.values()] };
      }
      if (/SELECT device_id, adb_target FROM tv_control_devices/i.test(s)) {
        return { rows: [...devices.values()].filter((d) => d.adb_target) };
      }
      if (/UPDATE tv_control_devices SET design_override = NULL/i.test(s)) {
        for (const d of devices.values()) d.design_override = null;
        return { rows: [], rowCount: devices.size };
      }
      if (/UPDATE tv_control_devices SET friendly_name = \$2/i.test(s)) {
        const [id, fn, adb, des, setOv] = params;
        const d = devices.get(id);
        if (!d) return { rows: [], rowCount: 0 };
        d.friendly_name = fn;
        d.adb_target = adb;
        d.design_override = des ? JSON.parse(des) : null;
        d.settings_override = setOv ? JSON.parse(setOv) : null;
        return { rows: [d], rowCount: 1 };
      }
      if (/UPDATE tv_control_devices SET last_state = \$2/i.test(s)) {
        const d = devices.get(params[0]);
        if (d) d.last_state = JSON.parse(params[1]);
        return { rows: [], rowCount: d ? 1 : 0 };
      }
      if (/UPDATE tv_control_devices SET last_seen_at/i.test(s)) {
        const d = devices.get(params[0]);
        if (d) d.last_seen_at = new Date().toISOString();
        return { rows: [], rowCount: d ? 1 : 0 };
      }
      if (/DELETE FROM tv_control_devices WHERE device_id = \$1/i.test(s)) {
        const existed = devices.delete(params[0]);
        return { rows: [], rowCount: existed ? 1 : 0 };
      }
      if (/INSERT INTO tv_control_logs/i.test(s)) {
        const entry = {
          id: logSeq++,
          device_id: params[0],
          device_name: params[1],
          command: params[2],
          payload: JSON.parse(params[3] || '{}'),
          issued_by: params[4],
          status: params[5],
          created_at: new Date().toISOString()
        };
        logs.unshift(entry);
        return { rows: [entry], rowCount: 1 };
      }
      if (/SELECT \* FROM tv_control_logs/i.test(s)) {
        return { rows: logs.slice(0, 50) };
      }
      if (/FROM user_profiles/i.test(s)) {
        return { rows: profiles };
      }
      return { rows: [], rowCount: 0 };
    }
  };
}

function httpRequest(port, method, reqPath, { roleHeader, body } = {}) {
  return new Promise((resolve, reject) => {
    const payload = body === undefined ? null : JSON.stringify(body);
    const headers = {};
    if (roleHeader) headers['x-test-role'] = roleHeader;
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

function openSse(port, reqPath, roleHeader) {
  return new Promise((resolve, reject) => {
    const events = [];
    const waiters = [];
    const req = http.request(
      { host: '127.0.0.1', port, method: 'GET', path: reqPath, headers: roleHeader ? { 'x-test-role': roleHeader } : {} },
      (res) => {
        if (res.statusCode !== 200) {
          res.resume();
          return resolve({ status: res.statusCode, events, close: () => req.destroy() });
        }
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
                try {
                  const parsed = JSON.parse(line.slice(6));
                  events.push(parsed);
                  while (waiters.length) waiters.shift()(parsed);
                } catch (_) {}
              }
            }
          }
        });
        const waitFor = (pred, timeoutMs = 1500) => {
          const hit = events.find(pred);
          if (hit) return Promise.resolve(hit);
          return new Promise((resWait, rejWait) => {
            const t = setTimeout(() => rejWait(new Error('SSE waitFor timeout')), timeoutMs);
            const checkNext = () => {
              const found = events.find(pred);
              if (found) {
                clearTimeout(t);
                resWait(found);
              } else {
                waiters.push(checkNext);
              }
            };
            waiters.push(checkNext);
          });
        };
        resolve({ status: res.statusCode, events, waitFor, close: () => req.destroy() });
      }
    );
    req.on('error', reject);
    req.end();
  });
}

(async () => {
  // --- 1. Design Catalog & Normalization ---
  await check('Design catalog covers all 20 layout fields (104 layouts) with metadata, groups, and metricsSchema', async () => {
    assert.strictEqual(DEFAULT_DESIGN_CONFIG.version, 2);
    const expectedCounts = {
      downloadsLayout: 8,
      navShellLayout: 5,
      homeLayout: 6,
      detailLayout: 5,
      detailEpisodesLayout: 6,
      detailSuggestedLayout: 6,
      detailCastLayout: 6,
      detailInfoLayout: 5,
      searchLayout: 7,
      browseLayout: 7,
      myListLayout: 5,
      sourcesLayout: 5,
      seasonEpisodesLayout: 5,
      fullCreditsLayout: 4,
      personLayout: 4,
      studioLayout: 4,
      settingsLayout: 4,
      partyLayout: 4,
      profilesLayout: 4,
      playerHudLayout: 4
    };
    const keys = Object.keys(ALLOWED_LAYOUTS);
    assert.strictEqual(keys.length, 20);
    for (const [field, expectedCount] of Object.entries(expectedCounts)) {
      assert.strictEqual(ALLOWED_LAYOUTS[field].length, expectedCount, `unexpected layout count for ${field}`);
      assert.ok(ALLOWED_LAYOUTS[field].includes(DEFAULT_DESIGN_CONFIG[field]), `default missing from ${field}`);
    }

    for (const [field, allowed] of Object.entries(ALLOWED_LAYOUTS)) {
      const items = DESIGN_CATALOG[field];
      assert.ok(Array.isArray(items), `missing catalog list for ${field}`);
      assert.strictEqual(items.length, allowed.length, `count mismatch for ${field}`);
      for (const id of allowed) {
        const entry = items.find((i) => i.id === id);
        assert.ok(entry, `missing catalog entry ${field}.${id}`);
        assert.ok(entry.name && entry.screen && entry.tagline && entry.description && Array.isArray(entry.highlights) && entry.previewKind);
      }
      const meta = DESIGN_SCREENS_META[field];
      assert.ok(meta && meta.key === field && meta.label && meta.group && meta.description && meta.navigateAction);
    }

    const groupedKeys = [
      ...DESIGN_SCREEN_GROUPS.core,
      ...DESIGN_SCREEN_GROUPS.title,
      ...DESIGN_SCREEN_GROUPS.secondary,
      ...DESIGN_SCREEN_GROUPS.shell
    ];
    assert.strictEqual(groupedKeys.length, 20);
    assert.deepStrictEqual(new Set(groupedKeys), new Set(keys));

    assert.strictEqual(DESIGN_METRICS_SCHEMA.length, Object.keys(DEFAULT_DESIGN_METRICS).length);
    for (const item of DESIGN_METRICS_SCHEMA) {
      assert.ok(item.key && item.label && item.unit && item.description && typeof item.step === 'number');
      assert.strictEqual(item.defaultValue, DEFAULT_DESIGN_METRICS[item.key]);
    }
  });

  await check('normalizeDesignConfig, unconstrained metrics, and deep-merge mergeEffectiveDesign behave cleanly', async () => {
    const norm = normalizeDesignConfig({
      version: 2,
      downloadsLayout: 'technical-ledger',
      homeLayout: 'bogus-layout',
      navShellLayout: 'left-sidebar-rail',
      searchLayout: 'search-cinema-split',
      detailEpisodesLayout: 'episodes-accordion-expand',
      playerHudLayout: 'player-minimal-pill',
      metrics: {
        buttonScale: 4.5,
        buttonPaddingH: 0,
        cardScale: 0.05,
        cardGap: 0,
        cardCornerRadius: 36,
        textScale: -2,
        previewPanelRatio: 0.65,
        screenPaddingH: 120,
        gridColumns: 9
      },
      screenMetrics: {
        searchLayout: { previewPanelRatio: 0.52, cardGap: 0, textScale: -1 },
        bogusScreen: { cardScale: 2.0 },
        downloadsLayout: { cardScale: 0 }
      }
    });
    assert.strictEqual(norm.version, 2);
    assert.strictEqual(norm.downloadsLayout, 'technical-ledger');
    assert.strictEqual(norm.homeLayout, DEFAULT_DESIGN_CONFIG.homeLayout);
    assert.strictEqual(norm.navShellLayout, 'left-sidebar-rail');
    assert.strictEqual(norm.searchLayout, 'search-cinema-split');
    assert.strictEqual(norm.detailEpisodesLayout, 'episodes-accordion-expand');
    assert.strictEqual(norm.playerHudLayout, 'player-minimal-pill');
    assert.strictEqual(norm.metrics.buttonScale, 4.5);
    assert.strictEqual(norm.metrics.buttonPaddingH, 0);
    assert.strictEqual(norm.metrics.cardScale, 0.05);
    assert.strictEqual(norm.metrics.cardGap, 0);
    assert.strictEqual(norm.metrics.cardCornerRadius, 36);
    assert.strictEqual(norm.metrics.textScale, DEFAULT_DESIGN_METRICS.textScale);
    assert.strictEqual(norm.metrics.previewPanelRatio, 0.65);
    assert.strictEqual(norm.metrics.screenPaddingH, 120);
    assert.strictEqual(norm.metrics.gridColumns, 9);
    assert.deepStrictEqual(norm.screenMetrics, {
      searchLayout: { previewPanelRatio: 0.52, cardGap: 0 }
    });

    // Reject NaN, Infinity, booleans, empty strings
    const sanitized = normalizeMetrics({
      buttonScale: NaN,
      chipScale: Infinity,
      cardScale: false,
      cardGap: '',
      sectionSpacing: null,
      gridColumns: 3.9
    });
    assert.strictEqual(sanitized.buttonScale, DEFAULT_DESIGN_METRICS.buttonScale);
    assert.strictEqual(sanitized.chipScale, DEFAULT_DESIGN_METRICS.chipScale);
    assert.strictEqual(sanitized.cardScale, DEFAULT_DESIGN_METRICS.cardScale);
    assert.strictEqual(sanitized.cardGap, DEFAULT_DESIGN_METRICS.cardGap);
    assert.strictEqual(sanitized.sectionSpacing, DEFAULT_DESIGN_METRICS.sectionSpacing);
    assert.strictEqual(sanitized.gridColumns, 3);

    // Deep merge deviceOverride onto globalDesign
    const merged = mergeEffectiveDesign(norm, {
      homeLayout: 'home-editorial-stack',
      detailLayout: 'invalid',
      metrics: { textScale: 1.35 },
      screenMetrics: {
        searchLayout: { cardScale: 1.25 },
        detailCastLayout: { gridColumns: 5 }
      }
    });
    assert.strictEqual(merged.homeLayout, 'home-editorial-stack');
    assert.strictEqual(merged.detailLayout, DEFAULT_DESIGN_CONFIG.detailLayout);
    assert.strictEqual(merged.downloadsLayout, 'technical-ledger');
    assert.strictEqual(merged.metrics.buttonScale, 4.5);
    assert.strictEqual(merged.metrics.textScale, 1.35);
    assert.strictEqual(merged.screenMetrics.searchLayout.previewPanelRatio, 0.52);
    assert.strictEqual(merged.screenMetrics.searchLayout.cardScale, 1.25);
    assert.strictEqual(merged.screenMetrics.searchLayout.textScale, 1.35);
    assert.strictEqual(merged.screenMetrics.searchLayout.buttonScale, 4.5);
    assert.strictEqual(merged.screenMetrics.detailCastLayout.gridColumns, 5);
    assert.strictEqual(merged.screenMetrics.detailCastLayout.textScale, 1.35);
    assert.strictEqual(normalizeDesignOverride({ detailLayout: 'invalid', metrics: { cardScale: -1 } }), null);
  });

  await check('isValidLanAdbTarget strictly enforces RFC1918 IPv4:port and blocks injection', async () => {
    assert.strictEqual(isValidLanAdbTarget('192.168.1.50:5555'), true);
    assert.strictEqual(isValidLanAdbTarget('10.0.0.15:5555'), true);
    assert.strictEqual(isValidLanAdbTarget('172.16.0.1:5555'), true);
    assert.strictEqual(isValidLanAdbTarget('172.31.255.254:5555'), true);

    assert.strictEqual(isValidLanAdbTarget('8.8.8.8:5555'), false);
    assert.strictEqual(isValidLanAdbTarget('172.32.0.1:5555'), false);
    assert.strictEqual(isValidLanAdbTarget('192.168.1.50'), false);
    assert.strictEqual(isValidLanAdbTarget('192.168.1.300:5555'), false);
    assert.strictEqual(isValidLanAdbTarget('192.168.1.50:70000'), false);
    assert.strictEqual(isValidLanAdbTarget('192.168.1.50:5555; rm -rf /'), false);
    assert.strictEqual(isValidLanAdbTarget('$(whoami):5555'), false);
  });

  // --- 2. TV Control Plane HTTP + SSE + ADB Fallback ---
  const pool = createMockPool();
  const adbCalls = [];
  const tvControl = createTvControlPlane({
    pool,
    requireAuth: (req, res, next) => {
      if (!req.user) return res.status(401).json({ error: 'Authentication required' });
      next();
    },
    requireAdmin: (req, res, next) => {
      if (!req.user) return res.status(401).json({ error: 'Authentication required' });
      if (!req.user.isAdmin) return res.status(403).json({ error: 'Admin required' });
      next();
    },
    tvResolveAuth: async (req) => req.user || null,
    isPrivateLanRequest: () => false,
    execFileFn: async (cmd, args) => {
      adbCalls.push({ cmd, args });
      if (args.includes('screencap')) {
        return { stdout: Buffer.concat([Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]), Buffer.alloc(64, 0x42)]), stderr: '' };
      }
      if (args.includes('logcat')) {
        return { stdout: '12-23 15:00:01.000 I/MediaHubTV: Connected SSE\n12-23 15:00:02.000 D/MediaHubTV: Heartbeat OK\n', stderr: '' };
      }
      return { stdout: '', stderr: '' };
    }
  });
  await tvControl.ensureSchema(pool);

  const app = express();
  app.use(express.json());
  app.use((req, _res, next) => {
    const r = req.headers['x-test-role'];
    if (r === 'admin') req.user = { id: 1, username: 'admin', isAdmin: true, activeProfileId: 1 };
    else if (r === 'user') req.user = { id: 2, username: 'guest', isAdmin: false, activeProfileId: 2 };
    next();
  });
  app.use(tvControl.router);

  const server = http.createServer(app);
  await new Promise((resolve) => server.listen(0, '127.0.0.1', resolve));
  const port = server.address().port;

  try {
    await check('Auth gating rejects anonymous and non-admin callers on control routes', async () => {
      const r1 = await httpRequest(port, 'GET', '/api/tv/control/catalog');
      assert.strictEqual(r1.status, 401);
      const r2 = await httpRequest(port, 'GET', '/api/tv/control/devices', { roleHeader: 'user' });
      assert.strictEqual(r2.status, 403);
      const r3 = await httpRequest(port, 'GET', '/api/tv/control/events?role=web', { roleHeader: 'user' });
      assert.strictEqual(r3.status, 403);
    });

    await check('GET /api/tv/control/catalog returns catalog, defaults, metricsSchema, screenGroups, and screensMeta', async () => {
      const r = await httpRequest(port, 'GET', '/api/tv/control/catalog', { roleHeader: 'user' });
      assert.strictEqual(r.status, 200);
      assert.deepStrictEqual(r.json.defaults, DEFAULT_DESIGN_CONFIG);
      assert.deepStrictEqual(r.json.metricsDefaults, DEFAULT_DESIGN_METRICS);
      assert.strictEqual(r.json.catalog.downloadsLayout.length, 8);
      assert.strictEqual(r.json.catalog.searchLayout.length, 7);
      assert.strictEqual(r.json.metricsSchema.length, 13);
      assert.deepStrictEqual(r.json.screenGroups, DESIGN_SCREEN_GROUPS);
      assert.deepStrictEqual(r.json.screensMeta.detailEpisodesLayout.navigateAction, {
        command: 'navigate',
        screen: 'sampleDetail',
        detailTab: 'episodes'
      });
    });

    await check('Presets CRUD API requires admin and persists named presets in system_settings', async () => {
      const anon = await httpRequest(port, 'GET', '/api/tv/control/presets');
      assert.strictEqual(anon.status, 401);
      const nonAdmin = await httpRequest(port, 'GET', '/api/tv/control/presets', { roleHeader: 'user' });
      assert.strictEqual(nonAdmin.status, 403);

      const initial = await httpRequest(port, 'GET', '/api/tv/control/presets', { roleHeader: 'admin' });
      assert.strictEqual(initial.status, 200);
      assert.deepStrictEqual(initial.json.presets, []);

      const bad = await httpRequest(port, 'POST', '/api/tv/control/presets', {
        roleHeader: 'admin',
        body: { name: '   ', design: {} }
      });
      assert.strictEqual(bad.status, 400);

      const created = await httpRequest(port, 'POST', '/api/tv/control/presets', {
        roleHeader: 'admin',
        body: {
          name: 'Cinema Studio',
          description: 'Full dossier search with minimal HUD',
          design: {
            searchLayout: 'search-full-dossier',
            playerHudLayout: 'player-minimal-pill',
            metrics: { cardScale: 1.15, cardGap: 18 },
            screenMetrics: { searchLayout: { previewPanelRatio: 0.48 } }
          }
        }
      });
      assert.strictEqual(created.status, 200);
      assert.strictEqual(created.json.ok, true);
      assert.strictEqual(created.json.preset.id, 'cinema-studio');
      assert.strictEqual(created.json.preset.design.playerHudLayout, 'player-minimal-pill');
      assert.strictEqual(created.json.preset.design.metrics.cardScale, 1.15);
      assert.strictEqual(created.json.presets.length, 1);

      // Updating same named preset overwrites cleanly without duplicates
      const updated = await httpRequest(port, 'POST', '/api/tv/control/presets', {
        roleHeader: 'admin',
        body: {
          name: 'Cinema Studio',
          description: 'Updated description',
          design: { searchLayout: 'search-cinema-split' }
        }
      });
      assert.strictEqual(updated.status, 200);
      assert.strictEqual(updated.json.presets.length, 1);
      assert.strictEqual(updated.json.preset.design.searchLayout, 'search-cinema-split');

      const missingDel = await httpRequest(port, 'DELETE', '/api/tv/control/presets/does-not-exist', { roleHeader: 'admin' });
      assert.strictEqual(missingDel.status, 404);

      const del = await httpRequest(port, 'DELETE', '/api/tv/control/presets/cinema-studio', { roleHeader: 'admin' });
      assert.strictEqual(del.status, 200);
      assert.strictEqual(del.json.ok, true);
      assert.strictEqual(del.json.presets.length, 0);
    });

    await check('Multi-TV Shared Up-Next Queue CRUD, reorder, and playNextQueued broadcast work end-to-end', async () => {
      // Auth gating
      const anonGet = await httpRequest(port, 'GET', '/api/tv/control/queue');
      assert.strictEqual(anonGet.status, 401);
      const userGet = await httpRequest(port, 'GET', '/api/tv/control/queue', { roleHeader: 'user' });
      assert.strictEqual(userGet.status, 200);
      assert.deepStrictEqual(userGet.json.queue, []);
      const userPost = await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'user',
        body: { tmdbId: 693134, mediaType: 'movie', title: 'Dune: Part Two' }
      });
      assert.strictEqual(userPost.status, 403);
      const userDel = await httpRequest(port, 'DELETE', '/api/tv/control/queue', { roleHeader: 'user' });
      assert.strictEqual(userDel.status, 403);

      // Validation rejects invalid payloads
      const badTitle = await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'admin',
        body: { tmdbId: 693134, mediaType: 'movie', title: '   ' }
      });
      assert.strictEqual(badTitle.status, 400);
      const badId = await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'admin',
        body: { tmdbId: -5, mediaType: 'movie', title: 'Bad ID' }
      });
      assert.strictEqual(badId.status, 400);

      // Empty queue playNextQueued returns 400
      const emptyPlay = await httpRequest(port, 'POST', '/api/tv/control/devices/all/command', {
        roleHeader: 'admin',
        body: { command: 'playNextQueued' }
      });
      assert.strictEqual(emptyPlay.status, 400);

      // Add movie + TV show
      const add1 = await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'admin',
        body: { tmdbId: 693134, mediaType: 'movie', title: 'Dune: Part Two' }
      });
      assert.strictEqual(add1.status, 200);
      assert.strictEqual(add1.json.ok, true);
      assert.strictEqual(add1.json.queue.length, 1);
      const id1 = add1.json.item.id;

      const add2 = await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'admin',
        body: { tmdbId: 1396, mediaType: 'tv', title: 'Breaking Bad', season: 1, episode: 2 }
      });
      assert.strictEqual(add2.status, 200);
      assert.strictEqual(add2.json.queue.length, 2);
      const id2 = add2.json.item.id;
      assert.strictEqual(add2.json.item.season, 1);
      assert.strictEqual(add2.json.item.episode, 2);

      // Reorder so Breaking Bad is #1
      const reorder = await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'admin',
        body: { order: [id2, id1] }
      });
      assert.strictEqual(reorder.status, 200);
      assert.deepStrictEqual(reorder.json.queue.map((q) => q.id), [id2, id1]);

      // Connect TV + Web SSE and broadcast playNextQueued
      const devSse = await openSse(port, '/api/tv/control/events?role=device&deviceId=queue-test-tv', 'user');
      await devSse.waitFor((e) => e.type === 'tv-hello');
      const webSse = await openSse(port, '/api/tv/control/events?role=web', 'admin');
      await webSse.waitFor((e) => e.type === 'control-snapshot');

      const playTop = await httpRequest(port, 'POST', '/api/tv/control/devices/all/command', {
        roleHeader: 'admin',
        body: { command: 'playNextQueued' }
      });
      assert.strictEqual(playTop.status, 200);
      assert.strictEqual(playTop.json.ok, true);
      assert.strictEqual(playTop.json.delivered, 1);
      assert.strictEqual(playTop.json.played.id, id2);
      assert.strictEqual(playTop.json.queue.length, 1);
      assert.strictEqual(playTop.json.queue[0].id, id1);

      const playEvt = await devSse.waitFor(
        (e) => e.type === 'tv-command' && e.command === 'play' && e.tmdbId === 1396
      );
      assert.strictEqual(playEvt.mediaType, 'tv');
      assert.strictEqual(playEvt.title, 'Breaking Bad');
      assert.strictEqual(playEvt.season, 1);
      assert.strictEqual(playEvt.episode, 2);

      const qUpdate = await webSse.waitFor((e) => e.type === 'queue-update' && e.queue.length === 1);
      assert.strictEqual(qUpdate.queue[0].id, id1);

      devSse.close();
      webSse.close();
      await new Promise((r) => setTimeout(r, 30));

      // Remove nonexistent item -> 404
      const missingDel = await httpRequest(port, 'DELETE', '/api/tv/control/queue/no-such-item', { roleHeader: 'admin' });
      assert.strictEqual(missingDel.status, 404);

      // Remove single item by id
      const delOne = await httpRequest(port, 'DELETE', `/api/tv/control/queue/${encodeURIComponent(id1)}`, { roleHeader: 'admin' });
      assert.strictEqual(delOne.status, 200);
      assert.strictEqual(delOne.json.queue.length, 0);

      // Add another and clear all via DELETE /api/tv/control/queue
      await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'admin',
        body: { tmdbId: 27205, mediaType: 'movie', title: 'Inception' }
      });
      const clearAll = await httpRequest(port, 'DELETE', '/api/tv/control/queue', { roleHeader: 'admin' });
      assert.strictEqual(clearAll.status, 200);
      assert.deepStrictEqual(clearAll.json.queue, []);

      // Clean up temporary test device so subsequent device-count assertions remain intact
      await httpRequest(port, 'DELETE', '/api/tv/control/devices/queue-test-tv', { roleHeader: 'admin' });
    });

    await check('POST /api/tv/control/queue/consume is idempotent and callable by non-admin TVs', async () => {
      const a1 = await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'admin',
        body: { tmdbId: 550, mediaType: 'movie', title: 'Fight Club' }
      });
      const a2 = await httpRequest(port, 'POST', '/api/tv/control/queue', {
        roleHeader: 'admin',
        body: { tmdbId: 155, mediaType: 'movie', title: 'The Dark Knight' }
      });
      const id1 = a1.json.item.id;
      const id2 = a2.json.item.id;

      // Anonymous rejected
      const anon = await httpRequest(port, 'POST', '/api/tv/control/queue/consume', { body: { id: id1 } });
      assert.strictEqual(anon.status, 401);

      // Missing id rejected
      const bad = await httpRequest(port, 'POST', '/api/tv/control/queue/consume', { roleHeader: 'user', body: {} });
      assert.strictEqual(bad.status, 400);

      // Non-top id does NOT pop anything
      const notTop = await httpRequest(port, 'POST', '/api/tv/control/queue/consume', {
        roleHeader: 'user',
        body: { id: id2 }
      });
      assert.strictEqual(notTop.status, 200);
      assert.strictEqual(notTop.json.consumed, false);
      assert.strictEqual(notTop.json.queue.length, 2);

      // Non-admin TV consumes top item cleanly
      const firstConsume = await httpRequest(port, 'POST', '/api/tv/control/queue/consume', {
        roleHeader: 'user',
        body: { id: id1 }
      });
      assert.strictEqual(firstConsume.status, 200);
      assert.strictEqual(firstConsume.json.ok, true);
      assert.strictEqual(firstConsume.json.consumed, true);
      assert.strictEqual(firstConsume.json.item.id, id1);
      assert.strictEqual(firstConsume.json.queue.length, 1);
      assert.strictEqual(firstConsume.json.queue[0].id, id2);

      // Second TV calling consume with same id is idempotent (no double-pop!)
      const secondConsume = await httpRequest(port, 'POST', '/api/tv/control/queue/consume', {
        roleHeader: 'user',
        body: { id: id1 }
      });
      assert.strictEqual(secondConsume.status, 200);
      assert.strictEqual(secondConsume.json.consumed, false);
      assert.strictEqual(secondConsume.json.queue.length, 1);
      assert.strictEqual(secondConsume.json.queue[0].id, id2);

      // Clear queue
      await httpRequest(port, 'DELETE', '/api/tv/control/queue', { roleHeader: 'admin' });
    });

    await check('Heartbeat registers device and persists live state', async () => {
      const r = await httpRequest(port, 'POST', '/api/tv/control/heartbeat', {
        roleHeader: 'user',
        body: {
          deviceId: 'living-room-tv',
          friendlyName: 'Living Room TV',
          modelName: 'Google TV Streamer 4K',
          appVersion: '2.4.0',
          buildCode: 42,
          activeProfileId: 1,
          activeProfileName: 'Main',
          currentTab: 'downloads',
          currentScreen: 'DownloadsScreen',
          isPlaying: false
        }
      });
      assert.strictEqual(r.status, 200);
      assert.strictEqual(r.json.ok, true);
      assert.strictEqual(r.json.friendlyName, 'Living Room TV');

      const devRes = await httpRequest(port, 'GET', '/api/tv/control/devices', { roleHeader: 'admin' });
      assert.strictEqual(devRes.status, 200);
      assert.strictEqual(devRes.json.devices.length, 1);
      assert.strictEqual(devRes.json.devices[0].lastState.currentTab, 'downloads');
      assert.strictEqual(devRes.json.devices[0].online, true);
    });

    await check('Device & Web SSE streams receive tv-hello, control-snapshot, config-update, and commands', async () => {
      const devSse = await openSse(port, '/api/tv/control/events?role=device&deviceId=living-room-tv&flavour=staging', 'user');
      assert.strictEqual(devSse.status, 200);
      const hello = await devSse.waitFor((e) => e.type === 'tv-hello');
      assert.strictEqual(hello.deviceId, 'living-room-tv');
      assert.strictEqual(hello.effectiveDesign.downloadsLayout, 'accordion-expand');

      const webSse = await openSse(port, '/api/tv/control/events?role=web', 'admin');
      assert.strictEqual(webSse.status, 200);
      const snap = await webSse.waitFor((e) => e.type === 'control-snapshot');
      assert.ok(Array.isArray(snap.devices) && snap.devices.length === 1);

      // Global design update -> pushes config-update to device + devices-update to web
      const putGlobal = await httpRequest(port, 'PUT', '/api/tv/control/global-design', {
        roleHeader: 'admin',
        body: { design: { downloadsLayout: 'split-inspector', navShellLayout: 'left-sidebar-rail' } }
      });
      assert.strictEqual(putGlobal.status, 200);
      assert.strictEqual(putGlobal.json.delivered, 1);

      const cfgUpdate = await devSse.waitFor(
        (e) => e.type === 'config-update' && e.effectiveDesign.downloadsLayout === 'split-inspector'
      );
      assert.strictEqual(cfgUpdate.effectiveDesign.navShellLayout, 'left-sidebar-rail');
      await webSse.waitFor((e) => e.type === 'devices-update' && e.globalDesign.downloadsLayout === 'split-inspector');

      // Per-device override + invalid ADB rejection
      const badAdb = await httpRequest(port, 'PUT', '/api/tv/control/devices/living-room-tv', {
        roleHeader: 'admin',
        body: { adbTarget: '8.8.8.8:5555' }
      });
      assert.strictEqual(badAdb.status, 400);

      const overrideRes = await httpRequest(port, 'PUT', '/api/tv/control/devices/living-room-tv', {
        roleHeader: 'admin',
        body: {
          friendlyName: 'Cinema Room TV',
          adbTarget: '192.168.1.99:5555',
          designOverride: { homeLayout: 'magazine-spotlight' }
        }
      });
      assert.strictEqual(overrideRes.status, 200);
      assert.strictEqual(overrideRes.json.device.hasOverride, true);
      assert.strictEqual(overrideRes.json.device.effectiveDesign.homeLayout, 'magazine-spotlight');

      await devSse.waitFor(
        (e) => e.type === 'config-update' && e.effectiveDesign.homeLayout === 'magazine-spotlight'
      );

      // Push-all clears overrides
      const pushAll = await httpRequest(port, 'POST', '/api/tv/control/push-all', {
        roleHeader: 'admin',
        body: { design: { downloadsLayout: 'technical-ledger', homeLayout: 'compact-shelves-first' }, clearOverrides: true }
      });
      assert.strictEqual(pushAll.status, 200);
      assert.strictEqual(pushAll.json.clearedOverrides, true);

      const afterPush = await devSse.waitFor(
        (e) => e.type === 'config-update' && e.effectiveDesign.downloadsLayout === 'technical-ledger'
      );
      assert.strictEqual(afterPush.effectiveDesign.homeLayout, 'compact-shelves-first');
      assert.strictEqual(afterPush.hasOverride, false);

      // Send command to device & 'all' (including navigate with screen + detailTab)
      const cmdRes = await httpRequest(port, 'POST', '/api/tv/control/devices/living-room-tv/command', {
        roleHeader: 'admin',
        body: { command: 'navigate', tab: 'downloads' }
      });
      assert.strictEqual(cmdRes.status, 200);
      assert.strictEqual(cmdRes.json.delivered, 1);

      const cmdEvt = await devSse.waitFor((e) => e.type === 'tv-command' && e.command === 'navigate');
      assert.strictEqual(cmdEvt.tab, 'downloads');

      const detailNavRes = await httpRequest(port, 'POST', '/api/tv/control/devices/living-room-tv/command', {
        roleHeader: 'admin',
        body: { command: 'navigate', screen: 'sampleDetail', detailTab: 'episodes' }
      });
      assert.strictEqual(detailNavRes.status, 200);
      const detailNavEvt = await devSse.waitFor(
        (e) => e.type === 'tv-command' && e.command === 'navigate' && e.screen === 'sampleDetail'
      );
      assert.strictEqual(detailNavEvt.detailTab, 'episodes');

      const allCmd = await httpRequest(port, 'POST', '/api/tv/control/devices/all/command', {
        roleHeader: 'admin',
        body: { command: 'toast', message: 'Hello TVs', kind: 'success' }
      });
      assert.strictEqual(allCmd.status, 200);
      assert.strictEqual(allCmd.json.delivered, 1);
      await devSse.waitFor((e) => e.type === 'tv-command' && e.command === 'toast' && e.message === 'Hello TVs');

      devSse.close();
      webSse.close();
      await new Promise((r) => setTimeout(r, 50));
    });

    await check('ADB fallback triggers safe execFile when device SSE is offline', async () => {
      adbCalls.length = 0;
      const res = await httpRequest(port, 'POST', '/api/tv/control/devices/living-room-tv/command', {
        roleHeader: 'admin',
        body: { command: 'restart', adbFallback: true }
      });
      assert.strictEqual(res.status, 200);
      assert.strictEqual(res.json.delivered, 0);
      assert.strictEqual(res.json.adbFallbackUsed, true);
      assert.strictEqual(adbCalls.length, 2);
      assert.strictEqual(adbCalls[0].cmd, 'adb');
      assert.deepStrictEqual(adbCalls[0].args.slice(0, 4), ['-s', '192.168.1.99:5555', 'shell', 'am']);
      assert.strictEqual(adbCalls[0].args[4], 'force-stop');
      assert.strictEqual(adbCalls[1].args[4], 'start');
    });

    await check('History, rollback, export/import, dpad & clearImageCache commands, and server-health endpoints work end-to-end', async () => {
      const dpadRes = await httpRequest(port, 'POST', '/api/tv/control/devices/living-room-tv/command', {
        roleHeader: 'admin',
        body: { command: 'dpad', key: 'down' }
      });
      assert.strictEqual(dpadRes.status, 200);
      assert.strictEqual(dpadRes.json.command, 'dpad');

      const clearCacheRes = await httpRequest(port, 'POST', '/api/tv/control/devices/living-room-tv/command', {
        roleHeader: 'admin',
        body: { command: 'clearImageCache' }
      });
      assert.strictEqual(clearCacheRes.status, 200);
      assert.strictEqual(clearCacheRes.json.command, 'clearImageCache');

      const hist = await httpRequest(port, 'GET', '/api/tv/control/history', { roleHeader: 'admin' });
      assert.strictEqual(hist.status, 200);
      assert.ok(Array.isArray(hist.json.history) && hist.json.history.length >= 1);

      const restore = await httpRequest(port, 'POST', '/api/tv/control/history/0/restore', { roleHeader: 'admin' });
      assert.strictEqual(restore.status, 200);
      assert.strictEqual(restore.json.ok, true);

      const exp = await httpRequest(port, 'GET', '/api/tv/control/export', { roleHeader: 'admin' });
      assert.strictEqual(exp.status, 200);
      assert.strictEqual(exp.json.version, 2);
      assert.ok(exp.json.globalDesign && Array.isArray(exp.json.presets));

      const imp = await httpRequest(port, 'POST', '/api/tv/control/import', {
        roleHeader: 'admin',
        body: {
          globalDesign: { ...exp.json.globalDesign, downloadsLayout: 'split-inspector' },
          presets: [{ id: 'imported-1', name: 'Imported Preset', design: exp.json.globalDesign }]
        }
      });
      assert.strictEqual(imp.status, 200);
      assert.strictEqual(imp.json.ok, true);
      assert.strictEqual(imp.json.globalDesign.downloadsLayout, 'split-inspector');
      assert.strictEqual(imp.json.importedPresets, 1);

      const health = await httpRequest(port, 'GET', '/api/tv/control/server-health', { roleHeader: 'admin' });
      assert.strictEqual(health.status, 200);
      assert.strictEqual(health.json.ok, true);
      assert.ok(health.json.memory.totalBytes > 0 && typeof health.json.uptimeSec === 'number');

      const shot = await httpRequest(port, 'GET', '/api/tv/control/devices/living-room-tv/screenshot', { roleHeader: 'admin' });
      assert.strictEqual(shot.status, 200);

      const logs = await httpRequest(port, 'GET', '/api/tv/control/devices/living-room-tv/logcat?lines=50', { roleHeader: 'admin' });
      assert.strictEqual(logs.status, 200);
      assert.strictEqual(logs.json.ok, true);
      assert.strictEqual(logs.json.count, 2);
    });

    await check('DELETE /api/tv/control/devices/:deviceId removes device', async () => {
      const del = await httpRequest(port, 'DELETE', '/api/tv/control/devices/living-room-tv', { roleHeader: 'admin' });
      assert.strictEqual(del.status, 200);
      const list = await httpRequest(port, 'GET', '/api/tv/control/devices', { roleHeader: 'admin' });
      assert.strictEqual(list.json.devices.length, 0);
    });
  } finally {
    server.close();
  }

  // --- 3. Download Probe & Drive Matching ---
  await check('extractTechSpecsFromProbe extracts Dolby Vision, Atmos, bitDepth, frameRate, sidecar subs', async () => {
    const sampleProbe = {
      timedOut: false,
      format: { format_name: 'matroska,webm', duration: '7200.5', bit_rate: '24500000' },
      streams: [
        {
          index: 0,
          codec_type: 'video',
          codec_name: 'hevc',
          profile: 'Main 10',
          width: 3840,
          height: 2160,
          display_aspect_ratio: '16:9',
          pix_fmt: 'yuv420p10le',
          avg_frame_rate: '24000/1001',
          bit_rate: '20000000',
          color_transfer: 'smpte2084',
          side_data_list: [{ side_data_type: 'DOVI configuration record', dv_profile: 8 }]
        },
        {
          index: 1,
          codec_type: 'audio',
          codec_name: 'truehd',
          profile: 'Dolby TrueHD + Dolby Atmos',
          channels: 8,
          channel_layout: '7.1',
          bit_rate: '4000000',
          tags: { language: 'eng', title: 'TrueHD Atmos 7.1' },
          disposition: { default: 1 }
        },
        {
          index: 2,
          codec_type: 'subtitle',
          codec_name: 'hdmv_pgs_subtitle',
          tags: { language: 'eng', title: 'English PGS' },
          disposition: { forced: 0 }
        }
      ]
    };
    const specs = extractTechSpecsFromProbe(sampleProbe, '/mnt/media/Movie.2024.2160p.mkv', [
      { name: 'Movie.2024.en.forced.srt' },
      { name: 'Movie.2024.spa.vtt' }
    ]);
    assert.strictEqual(specs.probed, true);
    assert.strictEqual(specs.resolutionLabel, '4K UHD');
    assert.strictEqual(specs.dynamicRange, 'Dolby Vision');
    assert.strictEqual(specs.videoCodec, 'HEVC');
    assert.strictEqual(specs.bitDepth, 10);
    assert.strictEqual(specs.frameRate, '23.976');
    assert.strictEqual(specs.container, 'MKV');
    assert.strictEqual(specs.aspectRatio, '16:9');
    assert.strictEqual(specs.audioTracks.length, 1);
    assert.strictEqual(specs.audioTracks[0].isAtmos, true);
    assert.strictEqual(specs.audioTracks[0].codec, 'TrueHD');
    assert.strictEqual(specs.subtitleTracks.length, 3);
    assert.strictEqual(specs.subtitleTracks[1].isExternal, true);
    assert.strictEqual(specs.subtitleTracks[1].isForced, true);
    assert.strictEqual(specs.subtitleTracks[1].fileName, 'Movie.2024.en.forced.srt');
  });

  await check('createDownloadProbe caches by path|size|mtimeMs and enforces concurrency=4', async () => {
    let probeCalls = 0;
    let active = 0;
    let maxActive = 0;
    const stats = new Map([
      ['/media/a.mkv', { size: 1000, mtimeMs: 111 }],
      ['/media/b.mkv', { size: 2000, mtimeMs: 222 }],
      ['/media/c.mkv', { size: 3000, mtimeMs: 333 }],
      ['/media/d.mkv', { size: 4000, mtimeMs: 444 }],
      ['/media/e.mkv', { size: 5000, mtimeMs: 555 }],
      ['/media/f.mkv', { size: 6000, mtimeMs: 666 }]
    ]);
    const dp = createDownloadProbe({
      concurrency: 4,
      existsSync: (p) => stats.has(p),
      statSync: (p) => stats.get(p),
      probeFileFast: async () => {
        probeCalls++;
        active++;
        if (active > maxActive) maxActive = active;
        await new Promise((r) => setTimeout(r, 25));
        active--;
        return {
          timedOut: false,
          format: { format_name: 'matroska,webm', duration: '120' },
          streams: [{ index: 0, codec_type: 'video', codec_name: 'h264', width: 1920, height: 1080, avg_frame_rate: '24/1' }]
        };
      }
    });

    await Promise.all([...stats.keys()].map((p) => dp.probeDownloadSpecs(p)));
    assert.strictEqual(probeCalls, 6);
    assert.ok(maxActive <= 4, `expected concurrency <= 4, got ${maxActive}`);

    // Cached hit -> no new probe
    await dp.probeDownloadSpecs('/media/a.mkv');
    assert.strictEqual(probeCalls, 6);

    // Mutate mtimeMs -> cache miss -> re-probes
    stats.set('/media/a.mkv', { size: 1000, mtimeMs: 999 });
    await dp.probeDownloadSpecs('/media/a.mkv');
    assert.strictEqual(probeCalls, 7);
  });

  await check('buildEpisodeList sorts TV pack episodes and detects remuxed MP4s', async () => {
    const existing = new Set([
      '/tv/Show.S01E02.mh-ready.mp4',
      '/tv/Show.S01E01.mkv',
      '/tv/Show.S01E02.mkv',
      '/tv/Show.S01E10.mkv'
    ]);
    const dp = createDownloadProbe({
      existsSync: (p) => existing.has(p),
      statSync: () => ({ size: 500_000_000, mtimeMs: 1000 })
    });
    const eps = dp.buildEpisodeList('/tv', [
      { name: 'Show.S01E10.mkv', size: 100 },
      { name: 'Show.S01E02.mkv', size: 200 },
      { name: 'Show.S01E01.mkv', size: 300 }
    ], 'Show.S01.1080p');
    assert.strictEqual(eps.length, 3);
    assert.deepStrictEqual(eps.map((e) => e.episode), [1, 2, 10]);
    assert.strictEqual(eps[1].isRemuxedMp4, true);
    assert.strictEqual(eps[0].isRemuxedMp4, false);
  });

  await check('matchDriveForPath picks longest matching hostPath prefix', async () => {
    const driveSettings = {
      customDrives: [
        { id: 'primary', label: 'Primary', hostPath: '/mnt/media' },
        { id: 'uhd', label: '4K SSD', hostPath: '/mnt/media/4k' },
        { id: 'root', label: 'Root', hostPath: '/' }
      ]
    };
    const m = matchDriveForPath('/mnt/media/4k/Dune', driveSettings);
    assert.strictEqual(m.driveId, 'uhd');
    assert.strictEqual(m.driveLabel, '4K SSD');
  });

  await check('pools.js routes tv_control_devices and tv_control_logs to write pool', async () => {
    assert.strictEqual(routeStatement('SELECT * FROM tv_control_devices JOIN local_media_catalog ON true'), 'write');
    assert.strictEqual(routeStatement('SELECT * FROM tv_control_logs'), 'write');
  });

  console.log('\n=== TV Control & Download Probe Tests ===');
  for (const r of results) {
    console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name}${r.ok ? '' : `  — ${r.error}`}`);
  }
  console.log(`\n${results.length - failures}/${results.length} checks passed.`);
  process.exit(failures ? 1 : 0);
})().catch((err) => {
  console.error('[tv-control-downloads.test] fatal:', err.stack || err.message);
  process.exit(1);
});
