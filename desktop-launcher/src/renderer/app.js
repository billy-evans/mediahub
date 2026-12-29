'use strict';

(function initMediaHubLauncher() {
  const $ = (id) => document.getElementById(id);
  const api = window.mediahubLauncher;

  const state = {
    serverUrl: 'http://localhost:3000',
    appVersion: '1.5.0',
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
      $('webview-cinema').src = state.serverUrl;
      state.loadedEmbeds.cinema = true;
    } else if (viewId === 'tvstudio' && !state.loadedEmbeds.tvstudio) {
      $('webview-tvstudio').src = `${state.serverUrl}/tv-control`;
      state.loadedEmbeds.tvstudio = true;
    } else if (viewId === 'admin' && !state.loadedEmbeds.admin) {
      $('webview-admin').src = `${state.serverUrl}/admin.html`;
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

  async function refreshServerManifest() {
    const pill = $('serverConnPill');
    const txt = $('serverConnText');
    try {
      const res = await fetch(`${state.serverUrl}/api/updates/manifest`, {
        cache: 'no-store',
        signal: AbortSignal.timeout ? AbortSignal.timeout(8000) : undefined
      });
      if (!res.ok) throw new Error(`HTTP ${res.status}`);
      const data = await res.json();
      state.manifest = data;
      pill.className = 'conn-pill ok';
      txt.textContent = 'Server Online';
      $('stageServerBadge').textContent = state.serverUrl.replace(/^https?:\/\//, '');
      $('stageServerBadge').className = 'badge badge-ok';
      $('hubServerStatus').textContent = 'Online';
      $('manifestStatusBadge').textContent = 'Live';
      $('manifestStatusBadge').className = 'badge badge-ok';

      const tv = data.channels && data.channels.tv;
      const mob = data.channels && data.channels.mobile;
      $('hubTvBuild').textContent = tv && tv.buildCode ? `Build ${tv.buildCode}` : 'GitHub';
      $('hubMobileBuild').textContent = mob && mob.buildCode ? `v${mob.versionName}` : 'GitHub';
      renderChannels(data.channels);
    } catch (err) {
      pill.className = 'conn-pill err';
      txt.textContent = 'Server Unreachable';
      $('stageServerBadge').textContent = 'Offline';
      $('stageServerBadge').className = 'badge badge-red';
      $('hubServerStatus').textContent = 'Offline';
      $('manifestStatusBadge').textContent = 'Offline';
      $('channelsList').innerHTML = `<p class="muted">Could not reach ${esc(state.serverUrl)} (${esc(err.message)}). Check Tailscale or Launcher Settings.</p>`;
    }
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
      state.appVersion = cfg.appVersion || state.appVersion;
      $('versionLabel').textContent = `Launcher v${state.appVersion}`;
      $('hubDesktopVer').textContent = `v${state.appVersion}`;
      $('serverUrlInput').value = state.serverUrl;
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
      try {
        const updated = await api.setServerUrl(nextUrl);
        state.serverUrl = updated.serverUrl;
        state.loadedEmbeds = { cinema: false, tvstudio: false, admin: false };
        $('settingsSaveMsg').textContent = 'Saved! Reconnecting…';
        await refreshServerManifest();
      } catch (err) {
        $('settingsSaveMsg').textContent = err.message;
      }
    });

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
    setInterval(refreshServerManifest, 60000);
  }

  boot();
})();
