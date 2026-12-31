'use strict';

const {
  app,
  BrowserWindow,
  ipcMain,
  shell,
  Tray,
  Menu,
  nativeImage,
  session,
  powerSaveBlocker,
  screen,
  globalShortcut
} = require('electron');
const fs = require('fs');
const path = require('path');

let autoUpdater = null;
try {
  ({ autoUpdater } = require('electron-updater'));
} catch (_) {
  // Running in dev/check environment without electron-updater installed
}

function loadBuildDefaults() {
  let fileDefaults = {};
  try {
    const raw = fs.readFileSync(path.join(__dirname, 'build-defaults.json'), 'utf8');
    fileDefaults = JSON.parse(raw) || {};
  } catch (_) {
    // Optional local build-defaults.json not present in public source
  }
  const cleanUrl = (v) => {
    const s = String(v || '').trim().replace(/\/+$/, '');
    return /^https?:\/\/.+/i.test(s) ? s : '';
  };
  return {
    primaryUrl: cleanUrl(
      process.env.MEDIAHUB_DEFAULT_PRIMARY_URL
      || process.env.MEDIAHUB_SERVER_URL
      || fileDefaults.primaryServerUrl
      || fileDefaults.primaryUrl
    ),
    fallbackUrl: cleanUrl(
      process.env.MEDIAHUB_DEFAULT_FALLBACK_URL
      || process.env.MEDIAHUB_FALLBACK_SERVER_URL
      || fileDefaults.fallbackServerUrl
      || fileDefaults.fallbackUrl
    )
  };
}

const BUILD_DEFAULTS = loadBuildDefaults();

const DEFAULT_CONFIG = {
  serverUrl: BUILD_DEFAULTS.primaryUrl,
  fallbackServerUrl: BUILD_DEFAULTS.fallbackUrl,
  sessionToken: '',
  windowBounds: { width: 1380, height: 860, x: null, y: null, isMaximized: false },
  maximized: false,
  zoomFactor: 1,
  minimizeToTray: false,
  defaultView: 'hub',
  playbackSpeed: 1,
  preferredQuality: 'orig'
};

const ALLOWED_STARTUP_VIEWS = ['hub', 'cinema', 'tvstudio', 'inbox'];

function sanitizeDefaultView(raw) {
  const v = String(raw || 'hub').trim();
  return ALLOWED_STARTUP_VIEWS.includes(v) ? v : 'hub';
}

function clampZoomFactor(raw) {
  const n = Number(raw);
  if (!Number.isFinite(n)) return 1;
  return Math.min(1.5, Math.max(0.7, Math.round(n * 10) / 10));
}

function clampPlaybackSpeed(raw) {
  const n = Number(raw);
  if (!Number.isFinite(n)) return 1;
  return Math.min(2.0, Math.max(0.75, Math.round(n * 100) / 100));
}

function sanitizeQuality(raw) {
  const q = String(raw || 'orig').toLowerCase();
  return ['orig', '1080', '720', '480'].includes(q) ? q : 'orig';
}

let mainWindow = null;
let tray = null;
let cachedConfig = null;
let powerBlockerId = null;
let isQuitting = false;
let activeServerUrl = '';
let mediaKeysActive = false;

function setMediaKeysActive(enable) {
  const shouldRegister = Boolean(enable);
  try {
    if (shouldRegister && !mediaKeysActive) {
      const ok = globalShortcut.register('MediaPlayPause', () => {
        if (mainWindow && !mainWindow.isDestroyed()) {
          mainWindow.webContents.send('player:mediaKey', { key: 'MediaPlayPause' });
        }
      });
      mediaKeysActive = Boolean(ok);
    } else if (!shouldRegister && mediaKeysActive) {
      globalShortcut.unregister('MediaPlayPause');
      mediaKeysActive = false;
    }
  } catch (_) {
    mediaKeysActive = false;
  }
  return { active: mediaKeysActive };
}

function setKeepAwake(enable) {
  const shouldBlock = Boolean(enable);
  if (shouldBlock) {
    if (powerBlockerId === null || !powerSaveBlocker.isStarted(powerBlockerId)) {
      powerBlockerId = powerSaveBlocker.start('prevent-display-sleep');
    }
  } else if (powerBlockerId !== null) {
    if (powerSaveBlocker.isStarted(powerBlockerId)) {
      powerSaveBlocker.stop(powerBlockerId);
    }
    powerBlockerId = null;
  }
  return { active: powerBlockerId !== null && powerSaveBlocker.isStarted(powerBlockerId) };
}

function clampWindowBounds(saved) {
  const width = Math.max(1024, Number(saved?.width) || DEFAULT_CONFIG.windowBounds.width);
  const height = Math.max(640, Number(saved?.height) || DEFAULT_CONFIG.windowBounds.height);
  const hasPos = saved?.x !== null && saved?.x !== undefined && saved?.y !== null && saved?.y !== undefined
    && Number.isFinite(Number(saved.x)) && Number.isFinite(Number(saved.y));
  const rawRect = {
    width,
    height,
    x: hasPos ? Math.round(Number(saved.x)) : 0,
    y: hasPos ? Math.round(Number(saved.y)) : 0
  };
  try {
    const display = hasPos
      ? screen.getDisplayMatching(rawRect)
      : screen.getPrimaryDisplay();
    const work = display && display.workArea;
    if (work && work.width > 0 && work.height > 0) {
      const clampedW = Math.min(width, Math.max(1024, work.width));
      const clampedH = Math.min(height, Math.max(640, work.height));
      if (!hasPos) {
        return { width: clampedW, height: clampedH };
      }
      const maxX = work.x + Math.max(0, work.width - clampedW);
      const maxY = work.y + Math.max(0, work.height - clampedH);
      return {
        width: clampedW,
        height: clampedH,
        x: Math.min(Math.max(rawRect.x, work.x), maxX),
        y: Math.min(Math.max(rawRect.y, work.y), maxY)
      };
    }
  } catch (_) {
    // Fallback to safe size without position if screen API unavailable
  }
  return hasPos ? rawRect : { width, height };
}

function configPath() {
  return path.join(app.getPath('userData'), 'launcher-config.json');
}

function loadConfig() {
  if (cachedConfig) return cachedConfig;
  try {
    const raw = fs.readFileSync(configPath(), 'utf8');
    cachedConfig = { ...DEFAULT_CONFIG, ...JSON.parse(raw) };
  } catch (_) {
    cachedConfig = { ...DEFAULT_CONFIG };
  }
  if (!activeServerUrl && cachedConfig.serverUrl) {
    activeServerUrl = cachedConfig.serverUrl;
  }
  return cachedConfig;
}

let saveTimer = null;
function saveConfig(patch, { debounceMs = 0 } = {}) {
  const next = { ...loadConfig(), ...patch };
  cachedConfig = next;
  const writeNow = () => {
    fs.promises.mkdir(path.dirname(configPath()), { recursive: true })
      .then(() => fs.promises.writeFile(configPath(), JSON.stringify(cachedConfig, null, 2)))
      .catch(() => {});
  };
  if (debounceMs > 0) {
    clearTimeout(saveTimer);
    saveTimer = setTimeout(writeNow, debounceMs);
  } else {
    clearTimeout(saveTimer);
    writeNow();
  }
  return next;
}

function publicConfigView() {
  const cfg = loadConfig();
  return {
    serverUrl: cfg.serverUrl || '',
    fallbackServerUrl: cfg.fallbackServerUrl || '',
    activeServerUrl: activeServerUrl || cfg.serverUrl || '',
    hasSession: Boolean(cfg.sessionToken),
    minimizeToTray: Boolean(cfg.minimizeToTray),
    defaultView: sanitizeDefaultView(cfg.defaultView),
    zoomFactor: clampZoomFactor(cfg.zoomFactor),
    playbackSpeed: clampPlaybackSpeed(cfg.playbackSpeed),
    preferredQuality: sanitizeQuality(cfg.preferredQuality),
    appVersion: app.getVersion(),
    platform: process.platform,
    arch: process.arch,
    isPackaged: app.isPackaged,
    alwaysOnTop: Boolean(mainWindow && !mainWindow.isDestroyed() && mainWindow.isAlwaysOnTop())
  };
}

function getAllowedServerOrigins() {
  const cfg = loadConfig();
  const origins = new Set();
  [cfg.serverUrl, cfg.fallbackServerUrl, activeServerUrl].forEach((u) => {
    if (!u) return;
    try {
      origins.add(new URL(u).origin);
    } catch (_) {
      // ignore invalid URL
    }
  });
  return origins;
}

function setupMediaAuthHeaders() {
  session.defaultSession.webRequest.onBeforeSendHeaders((details, callback) => {
    const cfg = loadConfig();
    const token = cfg.sessionToken;
    if (token && details.url) {
      try {
        const origin = new URL(details.url).origin;
        if (getAllowedServerOrigins().has(origin)) {
          const existing = details.requestHeaders.Cookie || details.requestHeaders.cookie || '';
          const cleaned = String(existing)
            .replace(/(?:^|;\s*)mh_session=[^;]*/g, '')
            .replace(/^;\s*/, '');
          details.requestHeaders.Cookie = cleaned
            ? `${cleaned}; mh_session=${token}`
            : `mh_session=${token}`;
        }
      } catch (_) {
        // ignore malformed URL
      }
    }
    callback({ requestHeaders: details.requestHeaders });
  });
}

function extractSessionCookie(headers) {
  let rawCookies = [];
  if (headers && typeof headers.getSetCookie === 'function') {
    rawCookies = headers.getSetCookie();
  } else if (headers && typeof headers.get === 'function') {
    const single = headers.get('set-cookie');
    if (single) rawCookies = [single];
  }
  for (const cookieStr of rawCookies) {
    const match = String(cookieStr).match(/(?:^|,\s*)mh_session=([^;]*)/i);
    if (match) {
      const value = match[1].trim();
      const cleared = !value || /max-age=0/i.test(cookieStr);
      return { found: true, token: cleared ? '' : value };
    }
  }
  return { found: false, token: '' };
}

async function probeCandidateHealth(baseUrl, timeoutMs = 1200) {
  const startedAt = Date.now();
  try {
    const res = await fetch(`${baseUrl}/health`, {
      cache: 'no-store',
      signal: AbortSignal.timeout ? AbortSignal.timeout(timeoutMs) : undefined
    });
    const rttMs = Math.max(1, Date.now() - startedAt);
    if (res.ok) {
      let data = null;
      try { data = await res.json(); } catch (_) {}
      return { online: true, rttMs, health: data, legacy: false };
    }
    if (res.status === 404 || res.status === 405) {
      const fbStart = Date.now();
      const fbRes = await fetch(`${baseUrl}/api/updates/manifest`, {
        cache: 'no-store',
        signal: AbortSignal.timeout ? AbortSignal.timeout(timeoutMs) : undefined
      });
      if (fbRes.ok) {
        return { online: true, rttMs: Math.max(1, Date.now() - fbStart), health: null, legacy: true };
      }
    }
    return { online: false, rttMs: null, health: null, status: res.status };
  } catch (err) {
    return { online: false, rttMs: null, health: null, error: err && err.message || 'unreachable' };
  }
}

async function resolveActiveRoute({ preferredRoute = 'auto' } = {}) {
  const cfg = loadConfig();
  const primary = cfg.serverUrl || '';
  const fallback = cfg.fallbackServerUrl && cfg.fallbackServerUrl !== primary ? cfg.fallbackServerUrl : '';
  const candidates = [];
  if (preferredRoute === 'fallback' && fallback) {
    candidates.push({ url: fallback, usedFallback: true, timeoutMs: 2500 });
    if (primary) candidates.push({ url: primary, usedFallback: false, timeoutMs: 1200 });
  } else {
    if (primary) candidates.push({ url: primary, usedFallback: false, timeoutMs: fallback ? 1200 : 3000 });
    if (fallback) candidates.push({ url: fallback, usedFallback: true, timeoutMs: 2500 });
  }
  if (candidates.length === 0) {
    return { configured: false, online: false, activeServerUrl: '', usedFallback: false, rttMs: null, health: null };
  }
  let lastError = 'Server unreachable';
  for (const cand of candidates) {
    const probe = await probeCandidateHealth(cand.url, cand.timeoutMs);
    if (probe.online) {
      activeServerUrl = cand.url;
      return {
        configured: true,
        online: true,
        activeServerUrl: cand.url,
        usedFallback: cand.usedFallback,
        rttMs: probe.rttMs,
        health: probe.health,
        legacy: Boolean(probe.legacy)
      };
    }
    if (probe.error) lastError = probe.error;
  }
  return {
    configured: true,
    online: false,
    activeServerUrl: activeServerUrl || primary,
    usedFallback: false,
    rttMs: null,
    health: null,
    error: lastError
  };
}

function sendUpdaterEvent(payload) {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.webContents.send('updater:event', payload);
  }
}

function setupAutoUpdater() {
  if (!autoUpdater || !app.isPackaged) return;
  autoUpdater.autoDownload = false;
  autoUpdater.autoInstallOnAppQuit = true;

  autoUpdater.on('checking-for-update', () => {
    sendUpdaterEvent({ status: 'checking' });
  });
  autoUpdater.on('update-available', (info) => {
    sendUpdaterEvent({
      status: 'available',
      version: info.version,
      releaseNotes: typeof info.releaseNotes === 'string' ? info.releaseNotes : ''
    });
  });
  autoUpdater.on('update-not-available', (info) => {
    sendUpdaterEvent({ status: 'up-to-date', version: info?.version || app.getVersion() });
  });
  autoUpdater.on('download-progress', (p) => {
    sendUpdaterEvent({ status: 'downloading', percent: Math.round(p.percent || 0) });
  });
  autoUpdater.on('update-downloaded', (info) => {
    sendUpdaterEvent({ status: 'downloaded', version: info.version });
  });
  autoUpdater.on('error', (err) => {
    sendUpdaterEvent({ status: 'error', message: err?.message || 'Update check failed' });
  });

  setTimeout(() => autoUpdater.checkForUpdates().catch(() => {}), 3500);
  setInterval(() => autoUpdater.checkForUpdates().catch(() => {}), 4 * 60 * 60 * 1000);
}

function createWindow() {
  const cfg = loadConfig();
  const clamped = clampWindowBounds(cfg.windowBounds || DEFAULT_CONFIG.windowBounds);
  const shouldMaximize = Boolean(cfg.windowBounds?.isMaximized ?? cfg.maximized);

  mainWindow = new BrowserWindow({
    width: clamped.width,
    height: clamped.height,
    ...(Number.isFinite(clamped.x) && Number.isFinite(clamped.y) ? { x: clamped.x, y: clamped.y } : {}),
    minWidth: 1024,
    minHeight: 640,
    backgroundColor: '#07080C',
    title: 'MediaHub Desktop',
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      webviewTag: false,
      sandbox: false
    }
  });

  if (shouldMaximize) mainWindow.maximize();

  mainWindow.loadFile(path.join(__dirname, 'renderer', 'index.html'));

  mainWindow.webContents.on('did-finish-load', () => {
    if (!mainWindow || mainWindow.isDestroyed()) return;
    mainWindow.webContents.setZoomFactor(clampZoomFactor(loadConfig().zoomFactor));
  });

  const persistWindowBounds = ({ debounceMs = 300 } = {}) => {
    if (!mainWindow || mainWindow.isDestroyed()) return;
    const isMaximized = mainWindow.isMaximized();
    const prev = loadConfig().windowBounds || DEFAULT_CONFIG.windowBounds;
    const b = isMaximized ? prev : mainWindow.getBounds();
    saveConfig({
      windowBounds: {
        width: b.width,
        height: b.height,
        x: Number.isFinite(b.x) ? b.x : null,
        y: Number.isFinite(b.y) ? b.y : null,
        isMaximized
      },
      maximized: isMaximized
    }, { debounceMs });
  };

  mainWindow.on('resize', () => {
    if (!mainWindow || mainWindow.isMaximized()) return;
    persistWindowBounds({ debounceMs: 300 });
  });
  mainWindow.on('move', () => {
    if (!mainWindow || mainWindow.isMaximized()) return;
    persistWindowBounds({ debounceMs: 300 });
  });
  mainWindow.on('maximize', () => persistWindowBounds({ debounceMs: 0 }));
  mainWindow.on('unmaximize', () => persistWindowBounds({ debounceMs: 0 }));
  mainWindow.on('minimize', () => {
    setKeepAwake(false);
    setMediaKeysActive(false);
  });
  mainWindow.on('hide', () => {
    setKeepAwake(false);
    setMediaKeysActive(false);
  });
  mainWindow.on('close', (ev) => {
    const currentCfg = loadConfig();
    if (!isQuitting && currentCfg.minimizeToTray && tray && !tray.isDestroyed()) {
      ev.preventDefault();
      setKeepAwake(false);
      setMediaKeysActive(false);
      mainWindow.hide();
    }
  });
  mainWindow.on('closed', () => {
    setKeepAwake(false);
    setMediaKeysActive(false);
    mainWindow = null;
  });

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//i.test(url)) shell.openExternal(url);
    return { action: 'deny' };
  });
}

// Minimal crisp 16x16 dark-red MediaHub play badge PNG (never invisible in tray)
const TRAY_ICON_DATA_URL = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAYAAAAf8/9hAAAAWElEQVR42mP4z8DwnwEHDAMGoAEYqYGRgYHhP6aYMQOG/0g8BgZ0w+A0shgjAyMDFoAkgKwB2QCQATgNGD4A3QBqGMDAwIArgGoGI0M2AGQANQxgoIYBAB5YFRH3y2x3AAAAAElFTkSuQmCC';

function focusOrCreateWindow() {
  if (!mainWindow || mainWindow.isDestroyed()) {
    createWindow();
  }
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.show();
  mainWindow.focus();
}

function sendTrayNavigate(action) {
  focusOrCreateWindow();
  if (!mainWindow || mainWindow.isDestroyed()) return;
  const dispatch = () => {
    if (mainWindow && !mainWindow.isDestroyed()) {
      mainWindow.webContents.send('tray:navigate', { action });
    }
  };
  if (mainWindow.webContents.isLoading()) {
    mainWindow.webContents.once('did-finish-load', dispatch);
  } else {
    dispatch();
  }
}

function updateTrayMenu() {
  if (!tray) return;
  const cfg = loadConfig();
  const hasFallback = Boolean(cfg.fallbackServerUrl && cfg.fallbackServerUrl !== cfg.serverUrl);
  const template = [
    { label: 'Open MediaHub Desktop', click: () => focusOrCreateWindow() },
    { type: 'separator' },
    { label: 'Launch Cinema', click: () => sendTrayNavigate('cinema') },
    { label: 'TV Control Studio', click: () => sendTrayNavigate('tvstudio') },
    { label: 'Open Ops Inbox', click: () => sendTrayNavigate('inbox') },
    { label: 'Update Center', click: () => sendTrayNavigate('updates') }
  ];
  if (hasFallback) {
    template.push({ label: 'Switch Server Route', click: () => sendTrayNavigate('switch-route') });
  }
  template.push(
    { type: 'separator' },
    { label: 'Check for Updates', click: () => { if (autoUpdater && app.isPackaged) autoUpdater.checkForUpdates().catch(() => {}); } },
    { label: 'Quit', click: () => { isQuitting = true; app.quit(); } }
  );
  tray.setContextMenu(Menu.buildFromTemplate(template));
}

function setupTray() {
  try {
    const icon = nativeImage.createFromDataURL(TRAY_ICON_DATA_URL);
    tray = new Tray(icon);
    tray.setToolTip('MediaHub Desktop');
    updateTrayMenu();
  } catch (_) {
    // Headless Linux without tray support is fine
  }
}

ipcMain.handle('config:get', () => publicConfigView());

ipcMain.handle('config:setServerUrls', (_ev, { serverUrl, fallbackServerUrl } = {}) => {
  const clean = String(serverUrl || '').trim().replace(/\/+$/, '');
  if (!/^https?:\/\/.+/i.test(clean)) {
    throw new Error('Primary Server URL must start with http:// or https://');
  }
  const cleanFb = String(fallbackServerUrl || '').trim().replace(/\/+$/, '');
  if (cleanFb && !/^https?:\/\/.+/i.test(cleanFb)) {
    throw new Error('Fallback Server URL must start with http:// or https://');
  }
  activeServerUrl = clean;
  saveConfig({ serverUrl: clean, fallbackServerUrl: cleanFb });
  updateTrayMenu();
  return publicConfigView();
});

ipcMain.handle('config:setServerUrl', (_ev, rawUrl) => {
  const clean = String(rawUrl || '').trim().replace(/\/+$/, '');
  if (!/^https?:\/\/.+/i.test(clean)) {
    throw new Error('Server URL must start with http:// or https://');
  }
  activeServerUrl = clean;
  saveConfig({ serverUrl: clean });
  updateTrayMenu();
  return publicConfigView();
});

ipcMain.handle('config:setBehavior', (_ev, patch = {}) => {
  const nextPatch = {};
  if (patch.minimizeToTray !== undefined) nextPatch.minimizeToTray = Boolean(patch.minimizeToTray);
  if (patch.defaultView !== undefined) nextPatch.defaultView = sanitizeDefaultView(patch.defaultView);
  saveConfig(nextPatch);
  return publicConfigView();
});

ipcMain.handle('config:setPlayerPrefs', (_ev, { playbackSpeed, preferredQuality } = {}) => {
  const patch = {};
  if (playbackSpeed !== undefined) patch.playbackSpeed = clampPlaybackSpeed(playbackSpeed);
  if (preferredQuality !== undefined) patch.preferredQuality = sanitizeQuality(preferredQuality);
  saveConfig(patch);
  return publicConfigView();
});

ipcMain.handle('auth:clearSession', () => {
  saveConfig({ sessionToken: '' });
  return { ok: true };
});

ipcMain.handle('api:resolveRoute', (_ev, opts) => resolveActiveRoute(opts || {}));

ipcMain.handle('api:request', async (_ev, opts = {}) => {
  const cfg = loadConfig();
  const reqPath = String(opts.path || '');
  if (!reqPath.startsWith('/')) {
    return { ok: false, status: 400, data: null, error: 'API path must start with /' };
  }
  const targetBase = String(opts.baseUrl || activeServerUrl || cfg.serverUrl || '').replace(/\/+$/, '');
  if (!/^https?:\/\/.+/i.test(targetBase)) {
    return { ok: false, status: 0, data: null, error: 'Server URL is not configured' };
  }
  const method = String(opts.method || 'GET').toUpperCase();
  const headers = { Accept: 'application/json' };
  if (cfg.sessionToken) {
    headers.Cookie = `mh_session=${cfg.sessionToken}`;
  }
  let body;
  if (opts.body !== undefined && opts.body !== null && method !== 'GET' && method !== 'HEAD') {
    headers['Content-Type'] = 'application/json';
    body = JSON.stringify(opts.body);
  }
  const timeoutMs = Math.min(30000, Math.max(1000, Number(opts.timeoutMs) || 10000));
  try {
    const res = await fetch(`${targetBase}${reqPath}`, {
      method,
      headers,
      body,
      cache: 'no-store',
      signal: AbortSignal.timeout ? AbortSignal.timeout(timeoutMs) : undefined
    });
    const cookieInfo = extractSessionCookie(res.headers);
    if (cookieInfo.found) {
      saveConfig({ sessionToken: cookieInfo.token });
    } else if (reqPath === '/api/auth/logout') {
      saveConfig({ sessionToken: '' });
    }
    const contentType = String(res.headers.get('content-type') || '');
    let data = null;
    if (contentType.includes('application/json')) {
      try { data = await res.json(); } catch (_) { data = null; }
    } else {
      try { data = await res.text(); } catch (_) { data = null; }
    }
    return {
      ok: res.ok,
      status: res.status,
      data,
      error: res.ok ? null : ((data && data.error) || `HTTP ${res.status}`)
    };
  } catch (err) {
    return {
      ok: false,
      status: 0,
      data: null,
      error: err && err.message ? err.message : 'Network error'
    };
  }
});

ipcMain.handle('window:toggleFullscreen', () => {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.setFullScreen(!mainWindow.isFullScreen());
  }
});

ipcMain.handle('window:toggleAlwaysOnTop', () => {
  if (!mainWindow || mainWindow.isDestroyed()) return { alwaysOnTop: false };
  const next = !mainWindow.isAlwaysOnTop();
  mainWindow.setAlwaysOnTop(next, 'floating');
  return { alwaysOnTop: next };
});

ipcMain.handle('window:zoom', (_ev, action) => {
  if (!mainWindow || mainWindow.isDestroyed()) return { zoomFactor: 1 };
  const current = mainWindow.webContents.getZoomFactor() || 1;
  let next = current;
  if (action === 'in') next = clampZoomFactor(current + 0.1);
  else if (action === 'out') next = clampZoomFactor(current - 0.1);
  else if (action === 'reset') next = 1;
  mainWindow.webContents.setZoomFactor(next);
  saveConfig({ zoomFactor: next }, { debounceMs: 150 });
  return { zoomFactor: next };
});

ipcMain.handle('power:setKeepAwake', (_ev, enable) => setKeepAwake(enable));

ipcMain.handle('player:setMediaKeysActive', (_ev, enable) => setMediaKeysActive(enable));

ipcMain.handle('updater:check', async () => {
  if (!autoUpdater || !app.isPackaged) {
    return { status: 'dev-mode', version: app.getVersion(), message: 'Auto-updates run automatically in packaged releases.' };
  }
  await autoUpdater.checkForUpdates();
  return { status: 'checking' };
});

ipcMain.handle('updater:download', async () => {
  if (!autoUpdater || !app.isPackaged) return { ok: false };
  await autoUpdater.downloadUpdate();
  return { ok: true };
});

ipcMain.handle('updater:install', () => {
  if (autoUpdater && app.isPackaged) {
    isQuitting = true;
    autoUpdater.quitAndInstall(false, true);
  }
});

ipcMain.handle('shell:openExternal', (_ev, url) => {
  if (/^https?:\/\//i.test(String(url || ''))) {
    return shell.openExternal(String(url));
  }
});

ipcMain.handle('session:clearCache', async () => {
  await session.defaultSession.clearCache();
  return { ok: true };
});

const gotTheLock = app.requestSingleInstanceLock();
if (!gotTheLock) {
  app.quit();
} else {
  app.on('second-instance', () => {
    focusOrCreateWindow();
  });

  app.whenReady().then(() => {
    setupMediaAuthHeaders();
    createWindow();
    setupTray();
    setupAutoUpdater();

    app.on('activate', () => {
      if (BrowserWindow.getAllWindows().length === 0) createWindow();
    });
  });
}

app.on('before-quit', () => {
  isQuitting = true;
  setKeepAwake(false);
  setMediaKeysActive(false);
});

app.on('will-quit', () => {
  setMediaKeysActive(false);
});

app.on('window-all-closed', () => {
  setKeepAwake(false);
  setMediaKeysActive(false);
  if (process.platform !== 'darwin') app.quit();
});
