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
const APP_JS = fs.readFileSync(path.join(ROOT, 'src/renderer/app.js'), 'utf8');
const PACKAGE_JSON = fs.readFileSync(path.join(ROOT, 'package.json'), 'utf8');

test('JS syntax passes node --check for all source files', () => {
  for (const rel of ['src/main.js', 'src/preload.js', 'src/renderer/app.js']) {
    execFileSync(process.execPath, ['--check', path.join(ROOT, rel)], { stdio: 'pipe' });
  }
});

test('HTML contains every DOM element ID referenced via $(...) in app.js', () => {
  const htmlIds = new Set([...INDEX_HTML.matchAll(/\bid="([^"]+)"/g)].map((m) => m[1]));
  const jsIds = [...new Set([...APP_JS.matchAll(/\$\(['"]([^'"]+)['"]\)/g)].map((m) => m[1]))];
  assert.ok(jsIds.length > 0, 'Expected app.js to reference DOM IDs');
  const missing = jsIds.filter((id) => !htmlIds.has(id));
  assert.deepEqual(missing, [], `Missing HTML IDs referenced in app.js: ${missing.join(', ')}`);
});

test('Preload IPC invokes match ipcMain.handle registrations in main.js', () => {
  const invoked = [...new Set([...PRELOAD_JS.matchAll(/ipcRenderer\.invoke\(['"]([^'"]+)['"]/g)].map((m) => m[1]))];
  const handled = new Set([...MAIN_JS.matchAll(/ipcMain\.handle\(['"]([^'"]+)['"]/g)].map((m) => m[1]));
  assert.ok(invoked.length > 0, 'Expected preload.js to invoke IPC channels');
  const missing = invoked.filter((ch) => !handled.has(ch));
  assert.deepEqual(missing, [], `IPC channels invoked in preload.js without main.js handler: ${missing.join(', ')}`);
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
  assert.ok(MAIN_JS.includes('#07080C'), 'main.js BrowserWindow backgroundColor must be #07080C');
});

test('Keyboard Shortcuts Cheat Sheet modal is wired cleanly', () => {
  assert.match(INDEX_HTML, /id="shortcutsModal"/);
  assert.match(INDEX_HTML, /id="shortcutsBtn"/);
  assert.match(INDEX_HTML, /id="closeShortcutsBtn"/);
  assert.match(INDEX_HTML, /F11/);
  assert.match(INDEX_HTML, /Esc/);
  assert.match(APP_JS, /e\.key === '\?'/);
  assert.match(APP_JS, /e\.key === 'Escape'/);
  const keydownListeners = [...APP_JS.matchAll(/addEventListener\(['"]keydown['"]/g)];
  assert.equal(keydownListeners.length, 1, 'Expected exactly one keydown listener in app.js');
});

test('Live Server Health RTT latency mini-stat is wired to manifest fetch', () => {
  assert.match(INDEX_HTML, /id="hubServerLatency"/);
  assert.match(APP_JS, /\/api\/updates\/manifest/);
  assert.match(APP_JS, /performance\.now/);
  assert.match(APP_JS, /updateLatencyDisplay/);
  assert.match(APP_JS, /RTT:/);
});

test('session:clearCache IPC and Launcher Diagnostics & Cache controls are wired cleanly', () => {
  assert.match(MAIN_JS, /\bsession\b/);
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]session:clearCache['"]/);
  assert.match(MAIN_JS, /session\.defaultSession\.clearCache\(\)/);
  assert.match(PRELOAD_JS, /clearCache:\s*\(\)\s*=>\s*ipcRenderer\.invoke\(['"]session:clearCache['"]\)/);
  assert.match(INDEX_HTML, /id="diagPlatformArch"/);
  assert.match(INDEX_HTML, /id="diagActiveServer"/);
  assert.match(INDEX_HTML, /id="diagFallbackStatus"/);
  assert.match(INDEX_HTML, /id="clearCacheBtn"/);
  assert.match(INDEX_HTML, /id="clearCacheMsg"/);
  assert.match(APP_JS, /updateDiagnosticsDisplay/);
  assert.match(APP_JS, /api\.clearCache/);
});

test('1-Click LAN/Remote server route switcher pill and preferredRoute failover are wired', () => {
  assert.match(INDEX_HTML, /id="serverRouteBtn"/);
  assert.match(STYLES_CSS, /\.route-pill\b/);
  assert.match(APP_JS, /preferredRoute:\s*'auto'/);
  assert.match(APP_JS, /function getOrderedCandidates\(\)/);
  assert.match(APP_JS, /state\.preferredRoute === 'fallback'/);
  assert.match(APP_JS, /reloadActiveEmbeds/);
  assert.match(APP_JS, /updateRoutePill/);
  assert.match(APP_JS, /Primary/);
  assert.match(APP_JS, /Fallback/);
});

test('Auto-updater banner supports 1-click restart-to-install and full status sync', () => {
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]updater:install['"]/);
  assert.match(PRELOAD_JS, /installUpdate:\s*\(\)\s*=>\s*ipcRenderer\.invoke\(['"]updater:install['"]\)/);
  assert.match(APP_JS, /ev\.status === 'checking'/);
  assert.match(APP_JS, /ev\.status === 'available'/);
  assert.match(APP_JS, /ev\.status === 'downloading' \|\| ev\.status === 'progress'/);
  assert.match(APP_JS, /ev\.status === 'downloaded'/);
  assert.match(APP_JS, /ev\.status === 'error'/);
  assert.match(APP_JS, /\$\('topUpdateBtn'\)\.addEventListener\('click',\s*\(\)\s*=>\s*\{\s*if\s*\(state\.updaterStatus === 'downloaded'\)\s*\{\s*if\s*\(api && api\.installUpdate\)\s*api\.installUpdate\(\);/s);
});

test('Cinema display sleep blocker (powerSaveBlocker) is wired cleanly', () => {
  assert.match(MAIN_JS, /powerSaveBlocker\.start\(['"]prevent-display-sleep['"]\)/);
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]power:setKeepAwake['"]/);
  assert.match(MAIN_JS, /mainWindow\.on\(['"]minimize['"]/);
  assert.match(MAIN_JS, /app\.on\(['"]before-quit['"]/);
  assert.match(PRELOAD_JS, /setKeepAwake:\s*\(enable\)\s*=>\s*ipcRenderer\.invoke\(['"]power:setKeepAwake['"]/);
  assert.match(APP_JS, /api\.setKeepAwake\(viewId === 'cinema'/);
  assert.match(APP_JS, /visibilitychange/);
});

test('Window bounds clamping, zoom controls, and placeholder version fallback are wired', () => {
  assert.match(MAIN_JS, /screen\.getDisplayMatching/);
  assert.match(MAIN_JS, /workArea/);
  assert.match(MAIN_JS, /isMaximized/);
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]window:zoom['"]/);
  assert.match(PRELOAD_JS, /zoom:\s*\(action\)\s*=>\s*ipcRenderer\.invoke\(['"]window:zoom['"]/);
  assert.match(APP_JS, /api\.zoom\('in'\)/);
  assert.match(APP_JS, /api\.zoom\('out'\)/);
  assert.match(APP_JS, /api\.zoom\('reset'\)/);
  assert.doesNotMatch(INDEX_HTML, /v1\.5\.0/);
  assert.match(INDEX_HTML, /Launcher v—/);
  assert.match(INDEX_HTML, /id="hubDesktopVer"[^>]*>v—</);
});

test('Auto-Reconnecting Resilience Overlay polls /health with manifest fallback and ignores -3 ERR_ABORTED', () => {
  assert.match(INDEX_HTML, /id="reconnectOverlay"/);
  assert.match(INDEX_HTML, /id="reconnectStatusText"/);
  assert.match(INDEX_HTML, /id="reconnectCountdownText"/);
  assert.match(INDEX_HTML, /id="reconnectRetryBtn"/);
  assert.match(STYLES_CSS, /\.reconnect-overlay\b/);
  assert.match(STYLES_CSS, /\.badge-warn\b/);
  assert.match(APP_JS, /did-fail-load/);
  assert.match(APP_JS, /e\.errorCode === -3/);
  assert.match(APP_JS, /\/health/);
  assert.match(APP_JS, /\/api\/updates\/manifest/);
  assert.match(APP_JS, /Reconnecting in /);
  assert.match(APP_JS, /attemptReconnect/);
  assert.match(APP_JS, /dismissReconnectOverlay/);
});

test('Hub Home Shared TV Queue card fetches queue, handles 401/403/empty, and dispatches playNextQueued', () => {
  assert.match(INDEX_HTML, /id="hubQueueCountBadge"/);
  assert.match(INDEX_HTML, /id="hubQueuePlayNextBtn"/);
  assert.match(INDEX_HTML, /id="hubQueueList"/);
  assert.match(INDEX_HTML, /id="hubQueueFeedback"/);
  assert.match(STYLES_CSS, /\.queue-row\b/);
  assert.match(STYLES_CSS, /\.queue-title\b[^}]*white-space:\s*nowrap/s);
  assert.match(APP_JS, /\/api\/tv\/control\/queue/);
  assert.match(APP_JS, /\/api\/tv\/control\/devices\/all\/command/);
  assert.match(APP_JS, /playNextQueued/);
  assert.match(APP_JS, /items\.slice\(0, 3\)/);
  assert.match(APP_JS, /Sign in via TV Studio to manage queue/);
  assert.match(APP_JS, /No titles queued/);
});

test('Webview crash & unresponsive auto-recovery and rich system tray quick-actions are wired', () => {
  assert.match(APP_JS, /render-process-gone/);
  assert.match(APP_JS, /unresponsive/);
  assert.match(APP_JS, /responsive/);
  assert.match(APP_JS, /crashed — recovering/);
  assert.match(MAIN_JS, /tray:navigate/);
  assert.match(MAIN_JS, /Launch Cinema/);
  assert.match(MAIN_JS, /TV Control Studio/);
  assert.match(MAIN_JS, /Update Center/);
  assert.match(MAIN_JS, /Switch Server Route/);
  assert.match(MAIN_JS, /updateTrayMenu/);
  assert.match(PRELOAD_JS, /onTrayNavigate:/);
  assert.match(PRELOAD_JS, /ipcRenderer\.on\(['"]tray:navigate['"]/);
  assert.match(APP_JS, /api\.onTrayNavigate/);
  assert.match(APP_JS, /action === 'switch-route'/);
});

test('Ops Inbox view, live rail badge polling, Ctrl+7 shortcut, and tray action are wired', () => {
  assert.match(INDEX_HTML, /data-view="inbox"/);
  assert.match(INDEX_HTML, /id="railInboxDot"/);
  assert.match(INDEX_HTML, /id="webview-inbox"/);
  assert.match(MAIN_JS, /Open Ops Inbox/);
  assert.match(MAIN_JS, /sendTrayNavigate\('inbox'\)/);
  assert.match(APP_JS, /'7':\s*'inbox'/);
  assert.match(APP_JS, /\/api\/inbox/);
  assert.match(APP_JS, /openNeeds/);
  assert.match(APP_JS, /unansweredQuestions/);
  assert.match(APP_JS, /refreshInboxBadge/);
});

test('Live /health diagnostics row and secret-free Copy Diagnostics action are wired', () => {
  assert.match(INDEX_HTML, /id="diagServerHealth"/);
  assert.match(INDEX_HTML, /id="copyDiagBtn"/);
  assert.match(APP_JS, /function formatUptime\(/);
  assert.match(APP_JS, /function buildDiagnosticsSnapshot\(/);
  assert.match(APP_JS, /async function refreshServerHealth\(/);
  assert.match(APP_JS, /Online · \$\{dbLabel\}/);
  assert.match(APP_JS, /navigator\.clipboard\.writeText/);
  assert.match(APP_JS, /Copied ✓/);
});

test('Hub Home Ops Inbox quick-tile and Update Center release notes card are wired', () => {
  assert.match(INDEX_HTML, /data-jump="inbox"/);
  assert.match(INDEX_HTML, /id="hubInboxSummary"/);
  assert.match(INDEX_HTML, /id="hubInboxBadge"/);
  assert.match(INDEX_HTML, /id="updaterReleaseNotes"/);
  assert.match(INDEX_HTML, /id="releaseNotesVersionBadge"/);
  assert.match(STYLES_CSS, /\.quick-tile-wide\b/);
  assert.match(STYLES_CSS, /\.release-notes-box\b/);
  assert.match(APP_JS, /function updateHubInboxTile\(/);
  assert.match(APP_JS, /All caught up ✓/);
  assert.match(APP_JS, /function sanitizeReleaseNotesText\(/);
  assert.match(APP_JS, /function renderReleaseNotes\(/);
  assert.match(APP_JS, /ev\.releaseNotes/);
});

test('Native webview history navigation (Back/Forward, Alt+Left/Right, F5) is wired cleanly', () => {
  assert.match(INDEX_HTML, /id="webviewNavGroup"/);
  assert.match(INDEX_HTML, /id="navBackBtn"/);
  assert.match(INDEX_HTML, /id="navForwardBtn"/);
  assert.match(INDEX_HTML, /F5/);
  assert.match(STYLES_CSS, /\.nav-history-group\b/);
  assert.match(APP_JS, /function updateWebviewNavButtons\(/);
  assert.match(APP_JS, /did-navigate/);
  assert.match(APP_JS, /did-navigate-in-page/);
  assert.match(APP_JS, /canGoBack/);
  assert.match(APP_JS, /canGoForward/);
  assert.match(APP_JS, /goBack/);
  assert.match(APP_JS, /goForward/);
  assert.match(APP_JS, /e\.key === 'ArrowLeft'/);
  assert.match(APP_JS, /e\.key === 'ArrowRight'/);
  assert.match(APP_JS, /e\.key === 'F5'/);
});

test('Persistent zoomFactor and Always-On-Top mini-cinema pin (Ctrl+Shift+P) are wired', () => {
  assert.match(MAIN_JS, /function clampZoomFactor\(/);
  assert.match(MAIN_JS, /did-finish-load/);
  assert.match(MAIN_JS, /saveConfig\(\{\s*zoomFactor:\s*next\s*\}/);
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]window:toggleAlwaysOnTop['"]/);
  assert.match(MAIN_JS, /setAlwaysOnTop/);
  assert.match(PRELOAD_JS, /toggleAlwaysOnTop:\s*\(\)\s*=>\s*ipcRenderer\.invoke\(['"]window:toggleAlwaysOnTop['"]\)/);
  assert.match(INDEX_HTML, /id="pinWindowBtn"/);
  assert.match(INDEX_HTML, /aria-pressed="false"/);
  assert.match(INDEX_HTML, /Shift/);
  assert.match(STYLES_CSS, /\.btn-pin-active\b/);
  assert.match(APP_JS, /function updatePinButton\(/);
  assert.match(APP_JS, /async function toggleAlwaysOnTop\(/);
  assert.match(APP_JS, /e\.shiftKey && !e\.altKey && e\.key\.toLowerCase\(\) === 'p'/);
});

test('Opt-in Minimize-to-Tray on close releases powerSaveBlocker and persists via config:setBehavior', () => {
  assert.match(MAIN_JS, /minimizeToTray:\s*false/);
  assert.match(MAIN_JS, /let isQuitting = false;/);
  assert.match(MAIN_JS, /ipcMain\.handle\(['"]config:setBehavior['"]/);
  assert.match(MAIN_JS, /mainWindow\.on\(['"]close['"]/);
  assert.match(MAIN_JS, /ev\.preventDefault\(\)/);
  assert.match(MAIN_JS, /mainWindow\.hide\(\)/);
  assert.match(MAIN_JS, /isQuitting = true;\s*app\.quit\(\)/);
  assert.match(PRELOAD_JS, /setBehavior:\s*\(behavior\)\s*=>\s*ipcRenderer\.invoke\(['"]config:setBehavior['"]/);
  assert.match(INDEX_HTML, /id="minimizeToTrayToggle"/);
  assert.match(INDEX_HTML, /id="behaviorSaveMsg"/);
  assert.match(STYLES_CSS, /\.toggle-row\b/);
  assert.match(STYLES_CSS, /\.toggle-title\b[^}]*white-space:\s*nowrap/s);
  assert.match(APP_JS, /api\.setBehavior/);
});

test('Update Center /apps install hub button and 1-click Copy APK Link buttons are wired', () => {
  assert.match(INDEX_HTML, /id="openAppsHubBtn"/);
  assert.match(STYLES_CSS, /\.panel-head-actions\b/);
  assert.match(STYLES_CSS, /\.channel-actions\b/);
  assert.match(APP_JS, /api\.openExternal\(`\$\{state\.activeServerUrl\}\/apps`\)/);
  assert.match(APP_JS, /copy-apk-btn/);
  assert.match(APP_JS, /\/api\/updates\/download\/\$\{ch\}/);
  assert.match(APP_JS, /async function copyTextToClipboard\(/);
});

test('Zero-leak public scan: no personal IPs, domains, or home paths in source', () => {
  const files = [
    ['src/main.js', MAIN_JS],
    ['src/preload.js', PRELOAD_JS],
    ['src/renderer/index.html', INDEX_HTML],
    ['src/renderer/styles.css', STYLES_CSS],
    ['src/renderer/app.js', APP_JS],
    ['package.json', PACKAGE_JSON]
  ];
  const forbidden = [
    /\.ts\.net\b/i,
    /\/home\/[a-z0-9_-]+/i,
    /\b100\.(?:6[4-9]|[7-9]\d|1[01]\d|12[0-7])\.\d{1,3}\.\d{1,3}\b/
  ];
  for (const [name, content] of files) {
    for (const re of forbidden) {
      assert.doesNotMatch(content, re, `Potential personal leak (${re}) in ${name}`);
    }
  }
});
