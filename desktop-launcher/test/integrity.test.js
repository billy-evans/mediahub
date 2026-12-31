'use strict';

const test = require('node:test');
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const { execFileSync } = require('node:child_process');

const ROOT = path.resolve(__dirname, '..');
const MAIN_JS = fs.readFileSync(path.join(ROOT, 'src/main.js'), 'utf8');
const PRELOAD_JS = fs.readFileSync(path.join(ROOT, 'src/preload.js'), 'utf8');
const INDEX_HTML = fs.readFileSync(path.join(ROOT, 'src/renderer/index.html'), 'utf8');
const STYLES_CSS = fs.readFileSync(path.join(ROOT, 'src/renderer/styles.css'), 'utf8');
const PLAYER_JS = fs.readFileSync(path.join(ROOT, 'src/renderer/player.js'), 'utf8');
const VIEWS_JS = fs.readFileSync(path.join(ROOT, 'src/renderer/views.js'), 'utf8');
const APP_JS = fs.readFileSync(path.join(ROOT, 'src/renderer/app.js'), 'utf8');
const PACKAGE_JSON = fs.readFileSync(path.join(ROOT, 'package.json'), 'utf8');

const ALL_RENDERER_JS = [PLAYER_JS, VIEWS_JS, APP_JS].join('\n');

test('JS syntax passes node --check for all source files', () => {
  for (const rel of ['src/main.js', 'src/preload.js', 'src/renderer/player.js', 'src/renderer/views.js', 'src/renderer/app.js']) {
    execFileSync(process.execPath, ['--check', path.join(ROOT, rel)], { stdio: 'pipe' });
  }
});

test('True-native architecture: ZERO <webview> tags and webviewTag: false', () => {
  assert.doesNotMatch(INDEX_HTML, /<webview\b/i, 'index.html must not contain any <webview> tags');
  assert.doesNotMatch(ALL_RENDERER_JS, /webview-/i, 'renderer JS must not reference webviews');
  assert.match(MAIN_JS, /webviewTag:\s*false/, 'main.js must explicitly disable webviewTag');
});

test('Zero localhost defaults anywhere in source', () => {
  for (const [name, content] of [
    ['src/main.js', MAIN_JS],
    ['src/preload.js', PRELOAD_JS],
    ['src/renderer/index.html', INDEX_HTML],
    ['src/renderer/player.js', PLAYER_JS],
    ['src/renderer/views.js', VIEWS_JS],
    ['src/renderer/app.js', APP_JS]
  ]) {
    assert.doesNotMatch(content, /localhost/i, `${name} must not contain localhost defaults`);
    assert.doesNotMatch(content, /127\.0\.0\.1/, `${name} must not contain 127.0.0.1 defaults`);
  }
});

test('HTML contains every DOM element ID referenced via $(...) across all renderer scripts', () => {
  const htmlIds = new Set([...INDEX_HTML.matchAll(/\bid="([^"]+)"/g)].map((m) => m[1]));
  const jsIds = [...new Set([...ALL_RENDERER_JS.matchAll(/\$\(['"]([^'"]+)['"]\)/g)].map((m) => m[1]))];
  assert.ok(jsIds.length > 0, 'Expected renderer JS to reference DOM IDs');
  const missing = jsIds.filter((id) => !htmlIds.has(id));
  assert.deepEqual(missing, [], `Missing HTML IDs referenced in renderer JS: ${missing.join(', ')}`);
});

test('Preload IPC invokes match ipcMain.handle registrations in main.js', () => {
  const invoked = [...new Set([...PRELOAD_JS.matchAll(/ipcRenderer\.invoke\(['"]([^'"]+)['"]/g)].map((m) => m[1]))];
  const handled = new Set([...MAIN_JS.matchAll(/ipcMain\.handle\(['"]([^'"]+)['"]/g)].map((m) => m[1]));
  assert.ok(invoked.length > 0, 'Expected preload.js to invoke IPC channels');
  const missing = invoked.filter((ch) => !handled.has(ch));
  assert.deepEqual(missing, [], `IPC channels invoked in preload.js without main.js handler: ${missing.join(', ')}`);
});

test('Main-process API proxy, Smart Auto-Route, and host-scoped media cookie auth are wired', () => {
  assert.match(MAIN_JS, /build-defaults\.json/);
  assert.match(MAIN_JS, /fileDefaults\.primaryServerUrl/);
  assert.match(MAIN_JS, /fileDefaults\.fallbackServerUrl/);
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]api:request['"]/);
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]api:resolveRoute['"]/);
  assert.match(MAIN_JS, /webRequest\.onBeforeSendHeaders/);
  assert.match(MAIN_JS, /getAllowedServerOrigins/);
  assert.match(MAIN_JS, /mh_session=/);
  assert.match(MAIN_JS, /timeoutMs\s*=\s*1200/);
});

test('MediaHubColors design palette is strictly preserved in styles.css and main.js', () => {
  const palette = [
    '#07080C', '#0F1219', '#171C28', '#1F2534',
    '#E50914', '#3B82F6', '#F8FAFC', '#94A3B8',
    '#64748B', '#10B981', '#F59E0B', '#EF4444'
  ];
  for (const hex of palette) {
    assert.ok(
      STYLES_CSS.toUpperCase().includes(hex),
      `Missing MediaHubColors token ${hex} in src/renderer/styles.css`
    );
  }
  const allHexInCss = [...STYLES_CSS.matchAll(/#[0-9A-Fa-f]{6}\b/g)].map((m) => m[0].toUpperCase());
  const paletteSet = new Set(palette);
  const unauthorized = allHexInCss.filter((h) => !paletteSet.has(h));
  assert.deepEqual(unauthorized, [], `Unauthorized hex colors in styles.css: ${unauthorized.join(', ')}`);
  assert.ok(MAIN_JS.includes('#07080C'), 'main.js BrowserWindow backgroundColor must be #07080C');
});

test('Native Cinema views, Title Detail modal, and Server Setup/Auth/Profile Picker are wired', () => {
  assert.match(INDEX_HTML, /id="setupAuthOverlay"/);
  assert.match(INDEX_HTML, /id="detailModal"/);
  assert.match(VIEWS_JS, /\/api\/discovery\/rows/);
  assert.match(VIEWS_JS, /\/api\/search\/smart\?query=/);
  assert.match(VIEWS_JS, /\/api\/catalog\/query/);
  assert.match(VIEWS_JS, /\/api\/watchlist/);
  assert.match(VIEWS_JS, /\/enriched/);
  assert.match(APP_JS, /\/api\/auth\/login/);
  assert.match(APP_JS, /\/api\/auth\/me/);
  assert.match(APP_JS, /\/api\/profiles\/switch/);
});

test('Native <video> Cinema Player supports quality cap, speed, sleep timer, Skip Intro, Up-Next & shortcuts', () => {
  assert.match(INDEX_HTML, /<video id="nativeVideo"/);
  assert.match(PLAYER_JS, /\/api\/stream\/transcode\//);
  assert.match(PLAYER_JS, /\/api\/stream\/meta\//);
  assert.match(PLAYER_JS, /\/api\/tv\/control\/queue\/consume/);
  assert.match(PLAYER_JS, /setKeepAwake\(true\)/);
  assert.match(PLAYER_JS, /setSleepTimer/);
  assert.match(PLAYER_JS, /key === 'j'/);
  assert.match(PLAYER_JS, /key === 'k'/);
  assert.match(PLAYER_JS, /key === 'l'/);
  assert.match(PLAYER_JS, /key === 's'/);
  assert.match(PLAYER_JS, /e\.key === 'ArrowUp'/);
  assert.match(PLAYER_JS, /e\.key === 'ArrowDown'/);
  assert.match(PLAYER_JS, /\^\[0-9\]\$/);
});

test('Native Ops Inbox and TV Remote / Shared Queue views are wired', () => {
  assert.match(VIEWS_JS, /\/api\/inbox\/notes/);
  assert.match(VIEWS_JS, /\/api\/inbox\/needs\//);
  assert.match(VIEWS_JS, /\/api\/inbox\/questions\//);
  assert.match(VIEWS_JS, /\/api\/tv\/control\/devices/);
  assert.match(VIEWS_JS, /playNextQueued/);
  assert.match(VIEWS_JS, /togglePerfHud/);
  assert.match(VIEWS_JS, /clearImageCache/);
});

test('Desktop comfort features remain intact (auto-updater, sleep blocker, bounds, zoom, pin, tray, diagnostics)', () => {
  assert.match(MAIN_JS, /electron-updater/);
  assert.match(MAIN_JS, /powerSaveBlocker\.start\(['"]prevent-display-sleep['"]\)/);
  assert.match(MAIN_JS, /screen\.getDisplayMatching/);
  assert.match(MAIN_JS, /clampZoomFactor/);
  assert.match(MAIN_JS, /setAlwaysOnTop/);
  assert.match(MAIN_JS, /minimizeToTray:\s*false/);
  assert.match(MAIN_JS, /tray:navigate/);
  assert.match(MAIN_JS, /session\.defaultSession\.clearCache\(\)/);
  assert.match(APP_JS, /Copied ✓/);
  assert.match(APP_JS, /\/api\/updates\/download\//);
  assert.match(APP_JS, /\/apps/);
});

test('Single-instance lock runs before app.whenReady and focuses existing window on second-instance', () => {
  const lockIdx = MAIN_JS.indexOf('app.requestSingleInstanceLock()');
  const readyIdx = MAIN_JS.indexOf('app.whenReady()');
  assert.ok(lockIdx > -1 && readyIdx > -1 && lockIdx < readyIdx, 'requestSingleInstanceLock must run before app.whenReady');
  assert.match(MAIN_JS, /app\.on\(['"]second-instance['"]/);
});

test('Native Independent Gemini Chat in Ops Inbox and Server Ops / Live TV Inspector are wired', () => {
  assert.match(INDEX_HTML, /id="inboxChatMessages"/);
  assert.match(INDEX_HTML, /id="inboxChatKeyDrawer"/);
  assert.match(INDEX_HTML, /id="tvLiveScreenshot"/);
  assert.match(INDEX_HTML, /id="tvLogcatOutput"/);
  assert.match(INDEX_HTML, /id="serverDiskBars"/);
  assert.match(INDEX_HTML, /id="serverCleanupList"/);
  assert.match(VIEWS_JS, /\/api\/inbox\/chats/);
  assert.match(VIEWS_JS, /\/send-to-swarm/);
  assert.match(VIEWS_JS, /\/api\/inbox\/chat\/config/);
  assert.match(VIEWS_JS, /\/screenshot\?t=/);
  assert.match(VIEWS_JS, /\/logcat/);
  assert.match(VIEWS_JS, /\/api\/tv\/control\/server-health/);
  assert.match(VIEWS_JS, /item\.isPermanent !== true/);
  assert.match(VIEWS_JS, /\/api\/downloads\//);
});

test('Cinema Downloads sub-tab, configurable Default Startup View, and active-player-only Media Keys are wired', () => {
  assert.match(INDEX_HTML, /data-cinema-tab="downloads"/);
  assert.match(INDEX_HTML, /id="cinemaTabDownloads"/);
  assert.match(INDEX_HTML, /id="cinemaDownloadsDiskBars"/);
  assert.match(INDEX_HTML, /id="cinemaDownloadsList"/);
  assert.match(INDEX_HTML, /id="defaultViewSelect"/);
  assert.match(VIEWS_JS, /async function loadCinemaDownloads\(/);
  assert.match(VIEWS_JS, /item\.isPermanent === true/);
  assert.match(MAIN_JS, /ALLOWED_STARTUP_VIEWS/);
  assert.match(MAIN_JS, /function sanitizeDefaultView\(/);
  assert.match(MAIN_JS, /globalShortcut\.register\(['"]MediaPlayPause['"]/);
  assert.match(MAIN_JS, /globalShortcut\.unregister\(['"]MediaPlayPause['"]/);
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]player:setMediaKeysActive['"]/);
  assert.match(PRELOAD_JS, /setMediaKeysActive:/);
  assert.match(PRELOAD_JS, /onMediaKey:/);
  assert.match(PLAYER_JS, /setMediaKeysActive\(true\)/);
  assert.match(PLAYER_JS, /setMediaKeysActive\(false\)/);
  assert.match(PLAYER_JS, /function handleMediaKey\(/);
  assert.match(APP_JS, /defaultViewSelect/);
});

test('Zero-leak public scan: no personal IPs, domains, or home paths in source', () => {
  const files = [
    ['src/main.js', MAIN_JS],
    ['src/preload.js', PRELOAD_JS],
    ['src/renderer/index.html', INDEX_HTML],
    ['src/renderer/styles.css', STYLES_CSS],
    ['src/renderer/player.js', PLAYER_JS],
    ['src/renderer/views.js', VIEWS_JS],
    ['src/renderer/app.js', APP_JS],
    ['package.json', PACKAGE_JSON]
  ];
  const forbidden = [
    /\.ts\.net\b/i,
    /\/home\/[a-z0-9_-]+/i,
    /\b100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}\b/,
    /\b192\.168\.\d{1,3}\.\d{1,3}\b/
  ];
  for (const [name, content] of files) {
    for (const re of forbidden) {
      assert.doesNotMatch(content, re, `Potential personal leak (${re}) in ${name}`);
    }
  }
});
