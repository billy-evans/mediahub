'use strict';

(function initMediaHubLauncher() {
  const $ = (id) => document.getElementById(id);
  const api = window.mediahubLauncher;

  const state = {
    serverUrl: 'http://localhost:3000',
    fallbackServerUrl: '',
    activeServerUrl: 'http://localhost:3000',
    appVersion: '1.7.0',
    activeView: 'hub',
    updaterStatus: 'idle',
    updaterVersion: null,
    manifest: null,
    loadedEmbeds: { cinema: false, tvstudio: false, admin: false }
  };

  const VIEW_TITLES = {
    hub: 'MediaHub Command Hub',
    cinema: 'MediaHub Cinema',
    tvstudio: 'TV Control Studio',
    admin: 'Server Admin Panel',
    updates: 'Update Center',
    settings: 'Launcher Settings'
  };

  function esc(str) {
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function switchView(viewId) {
    if (!VIEW_TITLES[viewId]) return;
    state.activeView = viewId;
    document.querySelectorAll('.rail-item').forEach((btn) => {
      btn.classList.toggle('active', btn.getAttribute('data-view') === viewId);
    });
    document.querySelectorAll('.view').forEach((sec) => {
      sec.classList.toggle('active', sec.id === `view-${viewId}`);
    });
    $('stageTitle').textContent = VIEW_TITLES[viewId];

    if (viewId === 'cinema' && !state.loadedEmbeds.cinema) {
      $('webview-cinema').src = state.activeServerUrl;
      state.loadedEmbeds.cinema = true;
    } else if (viewId === 'tvstudio' && !state.loadedEmbeds.tvstudio) {
      $('webview-tvstudio').src = `${state.activeServerUrl}/tv-control`;
      state.loadedEmbeds.tvstudio = true;
    } else if (viewId === 'admin' && !state.loadedEmbeds.admin) {
      $('webview-admin').src = `${state.activeServerUrl}/admin.html`;
      state.loadedEmbeds.admin = true;
    }
  }

  function renderChannels(channels) {
    const entries = [
      { key: 'tv', label: 'Android TV / Google TV' },
      { key: 'mobile', label: 'MediaHub Mobile' },
      { key: 'desktop', label: 'Desktop Launcher' }
    ];
    const html = entries.map(({ key, label }) => {
      const ch = channels && channels[key];
      const badge = ch && ch.available
        ? `<span class="badge badge-ok">v${esc(ch.versionName)} · Build ${esc(ch.buildCode)}</span>`
        : `<span class="badge">GitHub Releases</span>`;
      const shaText = ch && ch.sha256 ? `SHA-256 ${esc(ch.sha256.slice(0, 12))}…` : 'Auto-synced via GitHub';
      return `
        <div class="channel-row">
          <div class="channel-meta">
            <span class="channel-title">${esc(label)}</span>
            <span class="channel-sub">${shaText}</span>
          </div>
          ${badge}
        </div>
      `;
    }).join('');
    $('channelsList').innerHTML = html;
    $('updatesChannelsDetail').innerHTML = html;
  }

  async function tryFetchManifest(baseUrl) {
    const res = await fetch(`${baseUrl}/api/updates/manifest`, {
      cache: 'no-store',
      signal: AbortSignal.timeout ? AbortSignal.timeout(6000) : undefined
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    return res.json();
  }

  async function refreshServerManifest() {
    const pill = $('serverConnPill');
    const txt = $('serverConnText');
    const candidates = [state.serverUrl, state.fallbackServerUrl].filter(Boolean);
    let lastErr = null;
    for (const candidate of candidates) {
      try {
        const data = await tryFetchManifest(candidate);
        if (state.activeServerUrl !== candidate) {
          state.activeServerUrl = candidate;
          state.loadedEmbeds = { cinema: false, tvstudio: false, admin: false };
        }
        state.manifest = data;
        const usedFallback = candidate !== state.serverUrl;
        pill.className = 'conn-pill ok';
        txt.textContent = usedFallback ? 'Online (Remote)' : 'Server Online';
        $('stageServerBadge').textContent = candidate.replace(/^https?:\/\//, '');
        $('stageServerBadge').className = 'badge badge-ok';
        $('hubServerStatus').textContent = usedFallback ? 'Remote OK' : 'Online';
        $('manifestStatusBadge').textContent = 'Live';
        $('manifestStatusBadge').className = 'badge badge-ok';

        const tv = data.channels && data.channels.tv;
        const mob = data.channels && data.channels.mobile;
        $('hubTvBuild').textContent = tv && tv.buildCode ? `Build ${tv.buildCode}` : 'GitHub';
        $('hubMobileBuild').textContent = mob && mob.buildCode ? `v${mob.versionName}` : 'GitHub';
        renderChannels(data.channels);
        return;
      } catch (err) {
        lastErr = err;
      }
    }
    pill.className = 'conn-pill err';
    txt.textContent = 'Server Unreachable';
    $('stageServerBadge').textContent = 'Offline';
    $('stageServerBadge').className = 'badge badge-red';
    $('hubServerStatus').textContent = 'Offline';
    $('manifestStatusBadge').textContent = 'Offline';
    $('channelsList').innerHTML = `<p class="muted">Could not reach ${esc(state.serverUrl)} (${esc(lastErr && lastErr.message || 'offline')}). Check Tailscale or Launcher Settings.</p>`;
  }

  function handleUpdaterEvent(ev) {
    if (!ev) return;
    state.updaterStatus = ev.status;
    const text = $('updaterStateText');
    const btn = $('updaterActionBtn');
    const topBtn = $('topUpdateBtn');
    const dot = $('railUpdateDot');
    const progWrap = $('updaterProgressWrap');
    const progBar = $('updaterProgressBar');

    if (ev.status === 'checking') {
      text.textContent = 'Checking GitHub Releases for updates…';
      btn.classList.add('hidden');
    } else if (ev.status === 'available') {
      state.updaterVersion = ev.version;
      text.textContent = `Update available: v${ev.version}`;
      btn.textContent = `Download & Install v${ev.version}`;
      btn.classList.remove('hidden');
      topBtn.textContent = `Update Ready (v${ev.version})`;
      topBtn.classList.remove('hidden');
      dot.classList.remove('hidden');
    } else if (ev.status === 'downloading') {
      text.textContent = `Downloading update… ${ev.percent || 0}%`;
      progWrap.classList.remove('hidden');
      progBar.style.width = `${ev.percent || 0}%`;
      btn.classList.add('hidden');
    } else if (ev.status === 'downloaded') {
      text.textContent = `v${ev.version} downloaded — ready to install & relaunch!`;
      progWrap.classList.add('hidden');
      btn.textContent = 'Restart & Install Now';
      btn.classList.remove('hidden');
      topBtn.textContent = 'Restart & Install Update';
      topBtn.classList.remove('hidden');
      dot.classList.remove('hidden');
    } else if (ev.status === 'up-to-date') {
      text.textContent = `Up to date (v${ev.version || state.appVersion})`;
      btn.classList.add('hidden');
      progWrap.classList.add('hidden');
    } else if (ev.status === 'error') {
      text.textContent = `Update check error: ${ev.message || 'Unknown error'}`;
    }
  }

  async function boot() {
    if (api) {
      const cfg = await api.getConfig();
      state.serverUrl = cfg.serverUrl || state.serverUrl;
      state.fallbackServerUrl = cfg.fallbackServerUrl || '';
      state.activeServerUrl = state.serverUrl;
      state.appVersion = cfg.appVersion || state.appVersion;
      $('versionLabel').textContent = `Launcher v${state.appVersion}`;
      $('hubDesktopVer').textContent = `v${state.appVersion}`;
      $('serverUrlInput').value = state.serverUrl;
      if ($('fallbackUrlInput')) $('fallbackUrlInput').value = state.fallbackServerUrl;
      api.onUpdateEvent(handleUpdaterEvent);
    }

    document.querySelectorAll('.rail-item').forEach((btn) => {
      btn.addEventListener('click', () => switchView(btn.getAttribute('data-view')));
    });
    document.querySelectorAll('[data-jump]').forEach((btn) => {
      btn.addEventListener('click', () => switchView(btn.getAttribute('data-jump')));
    });
    $('launchCinemaPrimaryBtn').addEventListener('click', () => switchView('cinema'));
    $('refreshHubBtn').addEventListener('click', () => {
      document.addEventListener('keydown', (e) => {
      if ((e.ctrlKey || e.metaKey) && !e.shiftKey && !e.altKey) {
        const map = { '1': 'hub', '2': 'cinema', '3': 'tvstudio', '4': 'admin', '5': 'updates', '6': 'settings' };
        if (map[e.key]) {
          e.preventDefault();
          switchView(map[e.key]);
        } else if (e.key.toLowerCase() === 'r') {
          e.preventDefault();
          $('refreshHubBtn').click();
        }
      }
    });

    refreshServerManifest();
      if (state.activeView === 'cinema' && $('webview-cinema').reload) $('webview-cinema').reload();
      if (state.activeView === 'tvstudio' && $('webview-tvstudio').reload) $('webview-tvstudio').reload();
      if (state.activeView === 'admin' && $('webview-admin').reload) $('webview-admin').reload();
    });
    $('openExternalBtn').addEventListener('click', () => {
      if (api) api.openExternal(state.serverUrl);
    });
    $('checkUpdatesBtn').addEventListener('click', async () => {
      if (!api) return;
      const res = await api.checkUpdates();
      if (res && res.status === 'dev-mode') {
        $('updaterStateText').textContent = res.message;
      }
    });
    const runUpdateAction = async () => {
      if (!api) return;
      if (state.updaterStatus === 'downloaded') {
        await api.installUpdate();
      } else {
        await api.downloadUpdate();
      }
    };
    $('updaterActionBtn').addEventListener('click', runUpdateAction);
    $('topUpdateBtn').addEventListener('click', () => {
      switchView('updates');
      runUpdateAction();
    });

    $('serverSettingsForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      if (!api) return;
      const nextUrl = $('serverUrlInput').value.trim();
      const nextFb = $('fallbackUrlInput') ? $('fallbackUrlInput').value.trim() : '';
      try {
        const updated = api.setServerUrls
          ? await api.setServerUrls({ serverUrl: nextUrl, fallbackServerUrl: nextFb })
          : await api.setServerUrl(nextUrl);
        state.serverUrl = updated.serverUrl;
        state.fallbackServerUrl = updated.fallbackServerUrl || '';
        state.activeServerUrl = state.serverUrl;
        state.loadedEmbeds = { cinema: false, tvstudio: false, admin: false };
        $('settingsSaveMsg').textContent = 'Saved! Reconnecting…';
        await refreshServerManifest();
      } catch (err) {
        $('settingsSaveMsg').textContent = err.message;
      }
    });

    document.addEventListener('keydown', (e) => {
      if (e.key === 'F11' && api && api.toggleFullscreen) {
        e.preventDefault();
        api.toggleFullscreen();
        return;
      }
      if ((e.ctrlKey || e.metaKey) && !e.shiftKey && !e.altKey) {
        const map = { '1': 'hub', '2': 'cinema', '3': 'tvstudio', '4': 'admin', '5': 'updates', '6': 'settings' };
        if (map[e.key]) {
          e.preventDefault();
          switchView(map[e.key]);
        } else if (e.key.toLowerCase() === 'r') {
          e.preventDefault();
          $('refreshHubBtn').click();
        }
      }
    });

    refreshServerManifest();
    setInterval(refreshServerManifest, 60000);
  }

  boot();
})();
