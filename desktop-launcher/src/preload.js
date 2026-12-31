'use strict';

const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('mediahubLauncher', {
  getConfig: () => ipcRenderer.invoke('config:get'),
  setServerUrl: (url) => ipcRenderer.invoke('config:setServerUrl', url),
  setServerUrls: (urls) => ipcRenderer.invoke('config:setServerUrls', urls),
  setBehavior: (behavior) => ipcRenderer.invoke('config:setBehavior', behavior),
  setPlayerPrefs: (prefs) => ipcRenderer.invoke('config:setPlayerPrefs', prefs),
  clearSession: () => ipcRenderer.invoke('auth:clearSession'),
  resolveRoute: (opts) => ipcRenderer.invoke('api:resolveRoute', opts),
  apiRequest: (opts) => ipcRenderer.invoke('api:request', opts),
  toggleFullscreen: () => ipcRenderer.invoke('window:toggleFullscreen'),
  toggleAlwaysOnTop: () => ipcRenderer.invoke('window:toggleAlwaysOnTop'),
  zoom: (action) => ipcRenderer.invoke('window:zoom', action),
  setKeepAwake: (enable) => ipcRenderer.invoke('power:setKeepAwake', Boolean(enable)),
  setMediaKeysActive: (enable) => ipcRenderer.invoke('player:setMediaKeysActive', Boolean(enable)),
  checkUpdates: () => ipcRenderer.invoke('updater:check'),
  downloadUpdate: () => ipcRenderer.invoke('updater:download'),
  installUpdate: () => ipcRenderer.invoke('updater:install'),
  openExternal: (url) => ipcRenderer.invoke('shell:openExternal', url),
  clearCache: () => ipcRenderer.invoke('session:clearCache'),
  onUpdateEvent: (handler) => {
    const listener = (_event, payload) => handler(payload);
    ipcRenderer.on('updater:event', listener);
    return () => ipcRenderer.removeListener('updater:event', listener);
  },
  onTrayNavigate: (handler) => {
    const listener = (_event, payload) => handler(payload);
    ipcRenderer.on('tray:navigate', listener);
    return () => ipcRenderer.removeListener('tray:navigate', listener);
  },
  onMediaKey: (handler) => {
    const listener = (_event, payload) => handler(payload);
    ipcRenderer.on('player:mediaKey', listener);
    return () => ipcRenderer.removeListener('player:mediaKey', listener);
  }
});
