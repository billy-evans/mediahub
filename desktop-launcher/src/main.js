'use strict';

const { app, BrowserWindow, ipcMain, shell, Tray, Menu, nativeImage, session } = require('electron');
const fs = require('fs');
const path = require('path');

let autoUpdater = null;
try {
  ({ autoUpdater } = require('electron-updater'));
} catch (_) {
  // Running in dev/check environment without electron-updater installed
}

const DEFAULT_CONFIG = {
  serverUrl: process.env.MEDIAHUB_SERVER_URL || 'http://localhost:3000',
  fallbackServerUrl: process.env.MEDIAHUB_FALLBACK_SERVER_URL || '',
  windowBounds: { width: 1380, height: 860 },
  maximized: false
};

let mainWindow = null;
let tray = null;
let cachedConfig = null;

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
  const bounds = cfg.windowBounds || DEFAULT_CONFIG.windowBounds;

  mainWindow = new BrowserWindow({
    width: Math.max(1024, Number(bounds.width) || 1380),
    height: Math.max(640, Number(bounds.height) || 860),
    minWidth: 1024,
    minHeight: 640,
    backgroundColor: '#07080C',
    title: 'MediaHub Launcher',
    autoHideMenuBar: true,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      webviewTag: true,
      sandbox: false
    }
  });

  if (cfg.maximized) mainWindow.maximize();

  mainWindow.loadFile(path.join(__dirname, 'renderer', 'index.html'));

  mainWindow.on('resize', () => {
    if (!mainWindow || mainWindow.isMaximized()) return;
    const [width, height] = mainWindow.getSize();
    saveConfig({ windowBounds: { width, height }, maximized: false }, { debounceMs: 300 });
  });
  mainWindow.on('maximize', () => saveConfig({ maximized: true }));
  mainWindow.on('unmaximize', () => saveConfig({ maximized: false }));

  mainWindow.webContents.setWindowOpenHandler(({ url }) => {
    if (/^https?:\/\//i.test(url)) shell.openExternal(url);
    return { action: 'deny' };
  });
}

// Minimal crisp 16x16 dark-red MediaHub play badge PNG (never invisible in tray)
const TRAY_ICON_DATA_URL = 'data:image/png;base64,iVBORw0KGgoAAAANSUhEUgAAABAAAAAQCAYAAAAf8/9hAAAAWElEQVR42mP4z8DwnwEHDAMGoAEYqYGRgYHhP6aYMQOG/0g8BgZ0w+A0shgjAyMDFoAkgKwB2QCQATgNGD4A3QBqGMDAwIArgGoGI0M2AGQANQxgoIYBAB5YFRH3y2x3AAAAAElFTkSuQmCC';

function setupTray() {
  try {
    const icon = nativeImage.createFromDataURL(TRAY_ICON_DATA_URL);
    tray = new Tray(icon);
    tray.setToolTip('MediaHub Launcher');
    tray.setContextMenu(Menu.buildFromTemplate([
      { label: 'Open MediaHub Launcher', click: () => { if (mainWindow) { mainWindow.show(); mainWindow.focus(); } } },
      { label: 'Check for Updates', click: () => { if (autoUpdater && app.isPackaged) autoUpdater.checkForUpdates().catch(() => {}); } },
      { type: 'separator' },
      { label: 'Quit', click: () => app.quit() }
    ]));
  } catch (_) {
    // Headless Linux without tray support is fine
  }
}

ipcMain.handle('config:get', () => ({
  ...loadConfig(),
  appVersion: app.getVersion(),
  platform: process.platform,
  arch: process.arch,
  isPackaged: app.isPackaged
}));

ipcMain.handle('config:setServerUrls', (_ev, { serverUrl, fallbackServerUrl } = {}) => {
  const clean = String(serverUrl || '').trim().replace(/\/+$/, '');
  if (!/^https?:\/\/.+/i.test(clean)) {
    throw new Error('Primary Server URL must start with http:// or https://');
  }
  const cleanFb = String(fallbackServerUrl || '').trim().replace(/\/+$/, '');
  if (cleanFb && !/^https?:\/\/.+/i.test(cleanFb)) {
    throw new Error('Fallback Server URL must start with http:// or https://');
  }
  return saveConfig({ serverUrl: clean, fallbackServerUrl: cleanFb });
});

ipcMain.handle('window:toggleFullscreen', () => {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.setFullScreen(!mainWindow.isFullScreen());
  }
});

ipcMain.handle('config:setServerUrl', (_ev, rawUrl) => {
  const clean = String(rawUrl || '').trim().replace(/\/+$/, '');
  if (!/^https?:\/\/.+/i.test(clean)) {
    throw new Error('Server URL must start with http:// or https://');
  }
  return saveConfig({ serverUrl: clean });
});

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

app.whenReady().then(() => {
  createWindow();
  setupTray();
  setupAutoUpdater();

  app.on('activate', () => {
    if (BrowserWindow.getAllWindows().length === 0) createWindow();
  });
});

app.on('window-all-closed', () => {
  if (process.platform !== 'darwin') app.quit();
});
