'use strict';

(function initMediaHubDesktop() {
  const $ = (id) => document.getElementById(id);
  const api = window.mediahubLauncher;

  const state = {
    serverUrl: '',
    fallbackServerUrl: '',
    activeServerUrl: '',
    preferredRoute: 'auto',
    usedFallback: false,
    appVersion: '—',
    platform: '',
    arch: '',
    activeView: 'hub',
    updaterStatus: 'idle',
    updaterVersion: null,
    updaterReleaseNotes: '',
    manifest: null,
    latencyMs: null,
    serverHealth: null,
    alwaysOnTop: false,
    minimizeToTray: false,
    defaultView: 'hub',
    shortcutsOpen: false,
    user: null,
    profiles: [],
    reconnect: {
      active: false,
      countdownSec: 3,
      timerId: null,
      checking: false
    }
  };

  const VIEW_TITLES = {
    hub: 'MediaHub Command Hub',
    cinema: 'MediaHub Cinema',
    tvstudio: 'TV Remote & Queue',
    inbox: 'Ops Inbox',
    updates: 'Update Center',
    settings: 'Desktop Settings'
  };

  function esc(str) {
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  async function apiRequest(opts) {
    if (!api || !api.apiRequest) {
      return { ok: false, status: 0, data: null, error: 'IPC unavailable' };
    }
    return api.apiRequest(opts);
  }

  async function copyTextToClipboard(text) {
    try {
      if (navigator.clipboard && navigator.clipboard.writeText) {
        await navigator.clipboard.writeText(text);
        return true;
      }
      const ta = document.createElement('textarea');
      ta.value = text;
      ta.setAttribute('readonly', '');
      ta.style.position = 'fixed';
      ta.style.opacity = '0';
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
      return true;
    } catch (_) {
      return false;
    }
  }

  function isTypingTarget(target) {
    if (!target) return false;
    const tag = (target.tagName || '').toLowerCase();
    return tag === 'input' || tag === 'textarea' || tag === 'select' || Boolean(target.isContentEditable);
  }

  function updatePinButton(pinned) {
    state.alwaysOnTop = Boolean(pinned);
    const btn = $('pinWindowBtn');
    if (!btn) return;
    btn.setAttribute('aria-pressed', String(state.alwaysOnTop));
    btn.classList.toggle('btn-pin-active', state.alwaysOnTop);
    btn.textContent = state.alwaysOnTop ? 'Pinned' : 'Pin';
  }

  async function toggleAlwaysOnTop() {
    if (!api || !api.toggleAlwaysOnTop) return;
    const res = await api.toggleAlwaysOnTop();
    if (res && typeof res.alwaysOnTop === 'boolean') {
      updatePinButton(res.alwaysOnTop);
    }
  }

  function setShortcutsModalOpen(open) {
    const modal = $('shortcutsModal');
    if (!modal) return;
    state.shortcutsOpen = Boolean(open);
    modal.classList.toggle('hidden', !state.shortcutsOpen);
  }

  function formatUptime(uptimeSec) {
    const s = Math.max(0, Math.floor(Number(uptimeSec) || 0));
    if (s < 60) return `${s}s`;
    if (s < 3600) return `${Math.floor(s / 60)}m`;
    if (s < 86400) return `${Math.floor(s / 3600)}h ${Math.floor((s % 3600) / 60)}m`;
    return `${Math.floor(s / 86400)}d ${Math.floor((s % 86400) / 3600)}h`;
  }

  function buildDiagnosticsSnapshot() {
    const hasFallback = Boolean(state.fallbackServerUrl && state.fallbackServerUrl !== state.serverUrl);
    return {
      desktopVersion: state.appVersion,
      platform: state.platform || 'unknown',
      arch: state.arch || 'unknown',
      activeRoute: state.usedFallback ? 'fallback' : 'primary',
      preferredRoute: state.preferredRoute,
      rttMs: state.latencyMs,
      fallbackConfigured: hasFallback,
      serverHealth: state.serverHealth ? state.serverHealth.text : 'Unknown',
      capturedAt: new Date().toISOString()
    };
  }

  function updateDiagnosticsDisplay() {
    const platEl = $('diagPlatformArch');
    const activeEl = $('diagActiveServer');
    const fbEl = $('diagFallbackStatus');
    const healthEl = $('diagServerHealth');
    if (platEl) platEl.textContent = state.platform && state.arch ? `${state.platform} / ${state.arch}` : '—';
    if (activeEl) activeEl.textContent = state.activeServerUrl || state.serverUrl || 'Not configured';
    if (fbEl) {
      if (!state.fallbackServerUrl) fbEl.textContent = 'Not configured';
      else if (state.usedFallback) fbEl.textContent = `Active (Failover) · ${state.fallbackServerUrl}`;
      else fbEl.textContent = `Configured (Standby) · ${state.fallbackServerUrl}`;
    }
    if (healthEl) healthEl.textContent = state.serverHealth && state.serverHealth.text ? state.serverHealth.text : '—';
  }

  function updateLatencyDisplay(rttMs) {
    const el = $('hubServerLatency');
    if (!el) return;
    if (typeof rttMs !== 'number' || !Number.isFinite(rttMs)) {
      el.textContent = 'RTT: —';
      el.className = 'stat-sub latency-bad';
      return;
    }
    el.textContent = `RTT: ${rttMs} ms`;
    if (rttMs <= 80) el.className = 'stat-sub latency-ok';
    else if (rttMs <= 250) el.className = 'stat-sub latency-warn';
    else el.className = 'stat-sub latency-bad';
  }

  function updateRoutePill({ online, usedFallback = false, rttMs = null }) {
    const btn = $('serverRouteBtn');
    if (!btn) return;
    const hasFallback = Boolean(state.fallbackServerUrl && state.fallbackServerUrl !== state.serverUrl);
    btn.disabled = !hasFallback;
    if (!state.serverUrl) {
      btn.textContent = 'Setup Required';
      btn.className = 'badge badge-warn route-pill';
      btn.title = 'Configure a MediaHub server URL';
      return;
    }
    if (online) {
      const routeLabel = usedFallback ? 'Fallback' : 'Primary';
      const rttSuffix = typeof rttMs === 'number' && Number.isFinite(rttMs) ? ` · ${rttMs}ms` : '';
      btn.textContent = `${routeLabel}${rttSuffix}`;
      btn.className = 'badge badge-ok route-pill';
      btn.title = hasFallback
        ? `${state.activeServerUrl} — Click to switch to ${usedFallback ? 'Primary' : 'Fallback'}`
        : state.activeServerUrl;
    } else {
      btn.textContent = 'Offline';
      btn.className = 'badge badge-red route-pill';
      btn.title = hasFallback ? 'Server unreachable — Click to retry alternate route' : 'Server unreachable';
    }
  }

  function sanitizeReleaseNotesText(raw) {
    if (!raw) return '';
    return String(raw)
      .replace(/<br\s*\/?>/gi, '\n')
      .replace(/<\/(?:p|li|div|h[1-6])>/gi, '\n')
      .replace(/<li[^>]*>/gi, '• ')
      .replace(/<[^>]+>/g, '')
      .replace(/\n{3,}/g, '\n\n')
      .trim();
  }

  function renderReleaseNotes({ version = '', notes = '', source = 'Latest', ready = false } = {}) {
    const box = $('updaterReleaseNotes');
    const badge = $('releaseNotesVersionBadge');
    if (!box || !badge) return;
    const clean = sanitizeReleaseNotesText(notes);
    if (!clean) {
      box.innerHTML = '<p class="muted">Release notes will appear here when an update or manifest summary is available.</p>';
      badge.textContent = version ? `v${version}` : source;
      badge.className = 'badge';
      return;
    }
    badge.textContent = version ? `v${version}` : source;
    badge.className = ready ? 'badge badge-ok' : 'badge badge-blue';
    box.innerHTML = `<div>${esc(clean)}</div>`;
  }

  function renderChannels(channels) {
    const entries = [
      { key: 'tv', label: 'Android TV / Google TV', hasApk: true, dl: 'tv' },
      { key: 'mobile', label: 'Watchtower Mobile', hasApk: true, dl: 'mobile' },
      { key: 'mobileCinema', label: 'MediaHub Mobile Cinema', hasApk: true, dl: 'mobile-cinema' },
      { key: 'desktop', label: 'Desktop App', hasApk: false, dl: '' }
    ];
    const buildRows = (includeCopyBtn) => entries.map(({ key, label, hasApk, dl }) => {
      const ch = channels && channels[key];
      const badge = ch && ch.available
        ? `<span class="badge badge-ok">v${esc(ch.versionName)} · Build ${esc(ch.buildCode)}</span>`
        : `<span class="badge">GitHub Releases</span>`;
      const shaText = ch && ch.sha256 ? `SHA-256 ${esc(ch.sha256.slice(0, 12))}…` : 'Auto-synced via GitHub';
      const copyBtn = includeCopyBtn && hasApk
        ? `<button type="button" class="btn btn-ghost btn-sm copy-apk-btn" data-apk-channel="${esc(dl)}" data-label="Copy APK Link">Copy APK Link</button>`
        : '';
      return `
        <div class="channel-row">
          <div class="channel-meta">
            <span class="channel-title">${esc(label)}</span>
            <span class="channel-sub">${shaText}</span>
          </div>
          <div class="channel-actions">
            ${copyBtn}
            ${badge}
          </div>
        </div>
      `;
    }).join('');
    $('channelsList').innerHTML = buildRows(false);
    $('updatesChannelsDetail').innerHTML = buildRows(true);
  }

  function formatQueueBadge(item) {
    if (item && item.mediaType === 'tv') {
      if (item.season != null && item.episode != null) {
        return `S${String(item.season).padStart(2, '0')}E${String(item.episode).padStart(2, '0')}`;
      }
      return 'Series';
    }
    return 'Movie';
  }

  function setHubQueueFeedback(message) {
    const el = $('hubQueueFeedback');
    if (!el) return;
    if (!message) {
      el.textContent = '';
      el.classList.add('hidden');
      return;
    }
    el.textContent = message;
    el.classList.remove('hidden');
  }

  async function refreshHubQueue() {
    const badge = $('hubQueueCountBadge');
    const list = $('hubQueueList');
    const playBtn = $('hubQueuePlayNextBtn');
    if (!badge || !list || !playBtn) return;

    const res = await apiRequest({ path: '/api/tv/control/queue', timeoutMs: 5000 });
    if (res.status === 401 || res.status === 403) {
      badge.textContent = 'Sign In';
      badge.className = 'badge';
      playBtn.disabled = true;
      list.innerHTML = '<p class="muted">Sign in to manage Shared TV Queue.</p>';
      return;
    }
    if (!res.ok) {
      badge.textContent = res.status === 0 ? 'Offline' : 'Unavailable';
      badge.className = res.status === 0 ? 'badge badge-red' : 'badge';
      playBtn.disabled = true;
      list.innerHTML = '<p class="muted">Server unreachable — queue will sync when online.</p>';
      return;
    }
    const items = Array.isArray(res.data)
      ? res.data
      : (Array.isArray(res.data && res.data.queue) ? res.data.queue : []);
    if (!items.length) {
      badge.textContent = 'Empty';
      badge.className = 'badge';
      playBtn.disabled = true;
      list.innerHTML = '<p class="muted">No titles queued.</p>';
      return;
    }
    badge.textContent = `${items.length} queued`;
    badge.className = 'badge badge-ok';
    playBtn.disabled = false;
    const preview = items.slice(0, 3).map((item, idx) => `
      <div class="queue-row">
        <div class="queue-row-main">
          <span class="queue-index">#${idx + 1}</span>
          <span class="queue-title">${esc(item && (item.title || (item.tmdbId ? `TMDB #${item.tmdbId}` : 'Untitled')))}</span>
        </div>
        <span class="badge badge-blue">${esc(formatQueueBadge(item))}</span>
      </div>
    `).join('');
    const moreHtml = items.length > 3 ? `<p class="muted">+${items.length - 3} more in TV Remote</p>` : '';
    list.innerHTML = preview + moreHtml;
  }

  function updateHubInboxTile({ status, openNeeds = 0, unansweredQuestions = 0 } = {}) {
    const summaryEl = $('hubInboxSummary');
    const badgeEl = $('hubInboxBadge');
    if (!summaryEl || !badgeEl) return;
    if (status === 'ok') {
      if (openNeeds > 0 || unansweredQuestions > 0) {
        const parts = [];
        if (openNeeds > 0) parts.push(`${openNeeds} ${openNeeds === 1 ? 'need' : 'needs'}`);
        if (unansweredQuestions > 0) parts.push(`${unansweredQuestions} ${unansweredQuestions === 1 ? 'question' : 'questions'}`);
        summaryEl.textContent = parts.join(' · ');
        badgeEl.textContent = `${openNeeds + unansweredQuestions} open`;
        badgeEl.className = 'badge badge-red';
      } else {
        summaryEl.textContent = 'All caught up ✓';
        badgeEl.textContent = 'Up to date';
        badgeEl.className = 'badge badge-ok';
      }
    } else if (status === 'auth') {
      summaryEl.textContent = 'Sign in to review Ops Inbox';
      badgeEl.textContent = 'Sign In';
      badgeEl.className = 'badge';
    } else {
      summaryEl.textContent = 'Server offline — syncs when online';
      badgeEl.textContent = 'Offline';
      badgeEl.className = 'badge badge-red';
    }
  }

  async function refreshInboxBadge() {
    const dot = $('railInboxDot');
    if (!dot) return;
    const res = await apiRequest({ path: '/api/inbox', timeoutMs: 4000 });
    if (res.status === 401 || res.status === 403) {
      dot.classList.add('hidden');
      updateHubInboxTile({ status: 'auth' });
      return;
    }
    if (!res.ok || !res.data) {
      dot.classList.add('hidden');
      updateHubInboxTile({ status: 'offline' });
      return;
    }
    const summary = res.data.summary || {};
    const openNeeds = Number(summary.openNeeds) || 0;
    const unansweredQuestions = Number(summary.unansweredQuestions) || 0;
    dot.classList.toggle('hidden', !(openNeeds > 0 || unansweredQuestions > 0));
    updateHubInboxTile({ status: 'ok', openNeeds, unansweredQuestions });
  }

  /* ================= SETUP / SIGN-IN / PROFILES ================= */
  function openSetupAuthModal(mode) {
    const overlay = $('setupAuthOverlay');
    if (!overlay) return;
    $('setupServerForm').classList.toggle('hidden', mode !== 'server');
    $('signInForm').classList.toggle('hidden', mode !== 'login');
    $('profilePickerPane').classList.toggle('hidden', mode !== 'profiles');
    if (mode === 'server') {
      $('setupAuthTitle').textContent = 'Connect to MediaHub Server';
      $('setupAuthSubtitle').textContent = 'Enter your Primary (LAN / Tailscale) and optional Fallback HTTPS URL.';
      $('setupPrimaryUrl').value = state.serverUrl || '';
      $('setupFallbackUrl').value = state.fallbackServerUrl || '';
      $('setupServerMsg').textContent = '';
    } else if (mode === 'login') {
      $('setupAuthTitle').textContent = 'Sign In to MediaHub';
      $('setupAuthSubtitle').textContent = `Connected to ${state.activeServerUrl || state.serverUrl}`;
      $('loginErrorMsg').textContent = '';
    } else if (mode === 'profiles') {
      $('setupAuthTitle').textContent = 'Choose Profile';
      $('setupAuthSubtitle').textContent = 'Select who is watching.';
      $('profilePickerGrid').innerHTML = state.profiles.map((p) => `
        <button type="button" class="profile-tile" data-pick-profile="${esc(p.id)}">${esc(p.profile_name || p.name || 'Profile')}</button>
      `).join('');
    }
    overlay.classList.remove('hidden');
  }

  function closeSetupAuthModal() {
    const overlay = $('setupAuthOverlay');
    if (overlay) overlay.classList.add('hidden');
  }

  function updateAccountUi() {
    const badge = $('accountStatusBadge');
    const label = $('accountUserLabel');
    const signOutBtn = $('signOutBtn');
    const chip = $('profileChipBtn');
    if (state.user) {
      if (badge) { badge.textContent = state.user.isAdmin ? 'Admin' : 'Signed In'; badge.className = 'badge badge-ok'; }
      if (label) label.textContent = state.user.username || '';
      if (signOutBtn) signOutBtn.classList.remove('hidden');
      if (chip) {
        const activeProf = state.profiles.find((p) => Number(p.id) === Number(state.user.activeProfileId));
        const name = (activeProf && (activeProf.profile_name || activeProf.name)) || state.user.username || 'Profile';
        $('profileNameLabel').textContent = name;
        $('profileAvatarDot').textContent = String(name).charAt(0).toUpperCase();
        chip.classList.remove('hidden');
      }
    } else {
      if (badge) { badge.textContent = 'Signed Out'; badge.className = 'badge'; }
      if (label) label.textContent = '';
      if (signOutBtn) signOutBtn.classList.add('hidden');
      if (chip) chip.classList.add('hidden');
    }
  }

  async function refreshAuthSession() {
    if (!state.activeServerUrl) return;
    const me = await apiRequest({ path: '/api/auth/me' });
    if (me.ok && me.data && me.data.user) {
      state.user = me.data.user;
      const profRes = await apiRequest({ path: '/api/profiles' });
      if (profRes.ok) {
        state.profiles = Array.isArray(profRes.data)
          ? profRes.data
          : (Array.isArray(profRes.data && profRes.data.profiles) ? profRes.data.profiles : []);
      }
      updateAccountUi();
    } else {
      state.user = null;
      state.profiles = [];
      updateAccountUi();
    }
  }

  /* ================= RECONNECT OVERLAY ================= */
  function dismissReconnectOverlay() {
    if (state.reconnect.timerId) {
      clearInterval(state.reconnect.timerId);
      state.reconnect.timerId = null;
    }
    state.reconnect.active = false;
    state.reconnect.checking = false;
    const retryBtn = $('reconnectRetryBtn');
    if (retryBtn) retryBtn.disabled = false;
    const overlay = $('reconnectOverlay');
    if (overlay) overlay.classList.add('hidden');
  }

  async function attemptReconnect() {
    if (!state.reconnect.active || state.reconnect.checking) return;
    state.reconnect.checking = true;
    const countdownEl = $('reconnectCountdownText');
    const retryBtn = $('reconnectRetryBtn');
    if (countdownEl) countdownEl.textContent = 'Checking server…';
    if (retryBtn) retryBtn.disabled = true;

    const ok = await refreshServerState();
    if (ok) {
      dismissReconnectOverlay();
      return;
    }
    state.reconnect.checking = false;
    state.reconnect.countdownSec = 3;
    if (retryBtn) retryBtn.disabled = false;
    if (countdownEl) countdownEl.textContent = `Reconnecting in ${state.reconnect.countdownSec}s…`;
  }

  function showReconnectOverlay(reasonText) {
    if (!state.serverUrl || state.activeView === 'settings') return;
    state.reconnect.active = true;
    const statusEl = $('reconnectStatusText');
    const countdownEl = $('reconnectCountdownText');
    if (statusEl && reasonText) statusEl.textContent = reasonText;
    if (!state.reconnect.timerId) {
      state.reconnect.countdownSec = 3;
      if (countdownEl) countdownEl.textContent = `Reconnecting in ${state.reconnect.countdownSec}s…`;
      state.reconnect.timerId = setInterval(() => {
        if (!state.reconnect.active || state.reconnect.checking) return;
        state.reconnect.countdownSec -= 1;
        if (state.reconnect.countdownSec <= 0) attemptReconnect();
        else if (countdownEl) countdownEl.textContent = `Reconnecting in ${state.reconnect.countdownSec}s…`;
      }, 1000);
    }
    $('reconnectOverlay').classList.remove('hidden');
  }

  /* ================= VIEW ROUTING & SERVER SYNC ================= */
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
    if (viewId === 'settings') $('reconnectOverlay').classList.add('hidden');
    else if (state.reconnect.active) $('reconnectOverlay').classList.remove('hidden');

    if (viewId === 'cinema' && window.MediaHubViews) {
      window.MediaHubViews.loadCinemaHome();
      window.MediaHubViews.loadWatchlist();
    } else if (viewId === 'tvstudio' && window.MediaHubViews) {
      window.MediaHubViews.loadTvDevicesAndQueue();
    } else if (viewId === 'inbox' && window.MediaHubViews) {
      window.MediaHubViews.loadOpsInbox();
    }
  }

  async function refreshServerState() {
    const pill = $('serverConnPill');
    const txt = $('serverConnText');
    if (!state.serverUrl) {
      pill.className = 'conn-pill';
      txt.textContent = 'Not Configured';
      updateRoutePill({ online: false });
      $('hubServerStatus').textContent = 'Setup';
      updateLatencyDisplay(null);
      updateDiagnosticsDisplay();
      return false;
    }

    const route = api && api.resolveRoute
      ? await api.resolveRoute({ preferredRoute: state.preferredRoute })
      : { online: false };

    if (!route || !route.online) {
      state.latencyMs = null;
      state.serverHealth = { ok: false, dbOk: false, text: 'Offline' };
      pill.className = 'conn-pill err';
      txt.textContent = 'Server Unreachable';
      updateRoutePill({ online: false });
      $('hubServerStatus').textContent = 'Offline';
      updateLatencyDisplay(null);
      updateDiagnosticsDisplay();
      $('manifestStatusBadge').textContent = 'Offline';
      refreshHubQueue();
      if ($('railInboxDot')) $('railInboxDot').classList.add('hidden');
      updateHubInboxTile({ status: 'offline' });
      showReconnectOverlay('Server unreachable — waiting to reconnect');
      return false;
    }

    state.activeServerUrl = route.activeServerUrl;
    state.usedFallback = Boolean(route.usedFallback);
    state.latencyMs = route.rttMs;
    if (route.legacy) {
      state.serverHealth = { ok: true, legacy: true, text: 'Online (Legacy Server)' };
    } else if (route.health) {
      const dbLabel = route.health.dbOk ? 'DB OK' : 'DB Degraded';
      const upLabel = Number.isFinite(Number(route.health.uptimeSec)) ? ` · up ${formatUptime(Number(route.health.uptimeSec))}` : '';
      state.serverHealth = { ok: true, dbOk: Boolean(route.health.dbOk), text: `Online · ${dbLabel}${upLabel}` };
    } else {
      state.serverHealth = { ok: true, dbOk: true, text: 'Online' };
    }

    dismissReconnectOverlay();
    pill.className = 'conn-pill ok';
    txt.textContent = state.usedFallback ? 'Online (Fallback)' : 'Server Online';
    updateRoutePill({ online: true, usedFallback: state.usedFallback, rttMs: route.rttMs });
    $('hubServerStatus').textContent = state.usedFallback ? 'Remote OK' : 'Online';
    updateLatencyDisplay(route.rttMs);
    updateDiagnosticsDisplay();

    const manifestRes = await apiRequest({ path: '/api/updates/manifest', timeoutMs: 6000 });
    if (manifestRes.ok && manifestRes.data) {
      const data = manifestRes.data;
      state.manifest = data;
      $('manifestStatusBadge').textContent = 'Live';
      $('manifestStatusBadge').className = 'badge badge-ok';
      const tv = data.channels && data.channels.tv;
      const mob = data.channels && (data.channels.mobileCinema || data.channels.mobile);
      const desk = data.channels && data.channels.desktop;
      $('hubTvBuild').textContent = tv && tv.buildCode ? `Build ${tv.buildCode}` : 'GitHub';
      $('hubMobileBuild').textContent = mob && mob.versionName ? `v${mob.versionName}` : 'GitHub';
      renderChannels(data.channels);
      if (!state.updaterReleaseNotes) {
        const manifestNotes = (desk && (desk.releaseNotes || desk.notes))
          || (tv && (tv.releaseNotes || tv.notes))
          || data.releaseNotes
          || [
            desk && desk.available ? `Desktop: v${desk.versionName}` : null,
            tv && tv.available ? `Android TV: v${tv.versionName} (Build ${tv.buildCode})` : null,
            mob && mob.available ? `Mobile: v${mob.versionName} (Build ${mob.buildCode})` : null
          ].filter(Boolean).join('\n');
        if (manifestNotes) {
          renderReleaseNotes({ version: (desk && desk.versionName) || state.appVersion, notes: manifestNotes, source: 'Live Manifest' });
        }
      }
    }

    await refreshAuthSession();
    refreshHubQueue();
    refreshInboxBadge();
    return true;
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
      progWrap.classList.add('hidden');
      topBtn.classList.add('hidden');
      dot.classList.add('hidden');
    } else if (ev.status === 'available') {
      state.updaterVersion = ev.version;
      if (ev.releaseNotes) {
        state.updaterReleaseNotes = ev.releaseNotes;
        renderReleaseNotes({ version: ev.version, notes: ev.releaseNotes, source: 'GitHub Release' });
      }
      text.textContent = `Update available: v${ev.version}`;
      btn.textContent = `Download & Install v${ev.version}`;
      btn.classList.remove('hidden');
      progWrap.classList.add('hidden');
      topBtn.textContent = `Update Ready (v${ev.version})`;
      topBtn.classList.remove('hidden');
      dot.classList.remove('hidden');
    } else if (ev.status === 'downloading' || ev.status === 'progress') {
      const pct = Math.max(0, Math.min(100, Math.round(Number(ev.percent) || 0)));
      text.textContent = `Downloading update… ${pct}%`;
      progWrap.classList.remove('hidden');
      progBar.style.width = `${pct}%`;
      btn.classList.add('hidden');
      topBtn.textContent = `Downloading ${pct}%`;
      topBtn.classList.remove('hidden');
      dot.classList.remove('hidden');
    } else if (ev.status === 'downloaded') {
      const ver = ev.version || state.updaterVersion || '';
      if (ev.releaseNotes || state.updaterReleaseNotes) {
        renderReleaseNotes({ version: ver, notes: ev.releaseNotes || state.updaterReleaseNotes, source: 'Ready to Install', ready: true });
      }
      text.textContent = `${ver ? `v${ver} ` : ''}downloaded — ready to install & relaunch!`;
      progWrap.classList.add('hidden');
      progBar.style.width = '100%';
      btn.textContent = 'Restart & Install Now';
      btn.classList.remove('hidden');
      topBtn.textContent = 'Restart & Install Update';
      topBtn.classList.remove('hidden');
      dot.classList.remove('hidden');
    } else if (ev.status === 'up-to-date') {
      text.textContent = `Up to date (v${ev.version || state.appVersion})`;
      btn.classList.add('hidden');
      progWrap.classList.add('hidden');
      topBtn.classList.add('hidden');
      dot.classList.add('hidden');
    } else if (ev.status === 'error') {
      text.textContent = `Update check error: ${ev.message || 'Unknown error'}`;
      btn.classList.add('hidden');
      progWrap.classList.add('hidden');
      topBtn.classList.add('hidden');
      dot.classList.add('hidden');
    }
  }

  async function boot() {
    let cfg = {};
    if (api) {
      cfg = await api.getConfig();
      state.serverUrl = cfg.serverUrl || '';
      state.fallbackServerUrl = cfg.fallbackServerUrl || '';
      state.activeServerUrl = cfg.activeServerUrl || state.serverUrl;
      state.appVersion = cfg.appVersion || state.appVersion;
      state.platform = cfg.platform || '';
      state.arch = cfg.arch || '';
      state.minimizeToTray = Boolean(cfg.minimizeToTray);
      state.defaultView = cfg.defaultView || 'hub';
      $('versionLabel').textContent = `Desktop v${state.appVersion}`;
      $('hubDesktopVer').textContent = `v${state.appVersion}`;
      $('serverUrlInput').value = state.serverUrl;
      $('fallbackUrlInput').value = state.fallbackServerUrl;
      $('minimizeToTrayToggle').checked = state.minimizeToTray;
      if ($('defaultViewSelect')) $('defaultViewSelect').value = state.defaultView;
      updatePinButton(Boolean(cfg.alwaysOnTop));
      updateDiagnosticsDisplay();
      api.onUpdateEvent(handleUpdaterEvent);
      if (api.onMediaKey) {
        api.onMediaKey((payload) => {
          if (window.MediaHubPlayer) window.MediaHubPlayer.handleMediaKey(payload);
        });
      }
      if (api.onTrayNavigate) {
        api.onTrayNavigate(async (payload) => {
          const action = payload && payload.action;
          if (!action) return;
          if (action === 'switch-route') {
            if (state.fallbackServerUrl && state.fallbackServerUrl !== state.serverUrl) {
              state.preferredRoute = state.usedFallback ? 'primary' : 'fallback';
              await refreshServerState();
            }
            return;
          }
          if (VIEW_TITLES[action]) {
            setShortcutsModalOpen(false);
            switchView(action);
          }
        });
      }
    }

    if (window.MediaHubPlayer) {
      window.MediaHubPlayer.init({
        apiRequest,
        getActiveServerUrl: () => state.activeServerUrl || state.serverUrl,
        setKeepAwake: (on) => { if (api && api.setKeepAwake) api.setKeepAwake(on); },
        setMediaKeysActive: (on) => { if (api && api.setMediaKeysActive) api.setMediaKeysActive(on); },
        savePlayerPrefs: (prefs) => { if (api && api.setPlayerPrefs) api.setPlayerPrefs(prefs); },
        playMediaItem: (item) => window.MediaHubViews && window.MediaHubViews.resolveAndPlayItem(item),
        initialSpeed: cfg.playbackSpeed || 1,
        initialQuality: cfg.preferredQuality || 'orig'
      });
    }

    if (window.MediaHubViews) {
      window.MediaHubViews.init({
        apiRequest,
        getActiveServerUrl: () => state.activeServerUrl || state.serverUrl,
        promptSignIn: () => openSetupAuthModal(state.serverUrl ? 'login' : 'server'),
        onQueueChanged: refreshHubQueue,
        onInboxChanged: refreshInboxBadge,
        copyText: copyTextToClipboard
      });
    }

    document.querySelectorAll('.rail-item').forEach((btn) => {
      btn.addEventListener('click', () => switchView(btn.getAttribute('data-view')));
    });
    document.querySelectorAll('[data-jump]').forEach((btn) => {
      btn.addEventListener('click', () => switchView(btn.getAttribute('data-jump')));
    });
    $('launchCinemaPrimaryBtn').addEventListener('click', () => switchView('cinema'));
    $('serverRouteBtn').addEventListener('click', async () => {
      if (!state.fallbackServerUrl || state.fallbackServerUrl === state.serverUrl) return;
      state.preferredRoute = state.usedFallback ? 'primary' : 'fallback';
      await refreshServerState();
    });
    $('pinWindowBtn').addEventListener('click', () => toggleAlwaysOnTop());
    $('shortcutsBtn').addEventListener('click', () => setShortcutsModalOpen(!state.shortcutsOpen));
    $('closeShortcutsBtn').addEventListener('click', () => setShortcutsModalOpen(false));
    $('shortcutsModal').addEventListener('click', (e) => {
      if (e.target === $('shortcutsModal')) setShortcutsModalOpen(false);
    });
    $('reconnectRetryBtn').addEventListener('click', () => attemptReconnect());
    $('reconnectSettingsBtn').addEventListener('click', () => switchView('settings'));
    $('refreshHubBtn').addEventListener('click', async () => {
      await refreshServerState();
      if (state.activeView === 'cinema' && window.MediaHubViews) window.MediaHubViews.loadCinemaHome();
      else if (state.activeView === 'tvstudio' && window.MediaHubViews) window.MediaHubViews.loadTvDevicesAndQueue();
      else if (state.activeView === 'inbox' && window.MediaHubViews) window.MediaHubViews.loadOpsInbox();
    });

    $('hubQueuePlayNextBtn').addEventListener('click', async () => {
      const btn = $('hubQueuePlayNextBtn');
      let refreshed = false;
      btn.disabled = true;
      setHubQueueFeedback('Sending Play Next to TVs…');
      try {
        const res = await apiRequest({
          method: 'POST',
          path: '/api/tv/control/devices/all/command',
          body: { command: 'playNextQueued' }
        });
        if (res.status === 401 || res.status === 403) {
          setHubQueueFeedback('Sign in to manage queue.');
          return;
        }
        if (!res.ok) {
          setHubQueueFeedback(`Could not play next (${res.error || `HTTP ${res.status}`}).`);
          return;
        }
        setHubQueueFeedback('Sent Play Next to TVs.');
        await refreshHubQueue();
        refreshed = true;
      } finally {
        if (!refreshed) btn.disabled = false;
      }
    });

    $('openExternalBtn').addEventListener('click', () => {
      if (api && (state.activeServerUrl || state.serverUrl)) {
        api.openExternal(state.activeServerUrl || state.serverUrl);
      }
    });
    $('openAppsHubBtn').addEventListener('click', () => {
      if (api && api.openExternal && (state.activeServerUrl || state.serverUrl)) {
        api.openExternal(`${state.activeServerUrl || state.serverUrl}/apps`);
      }
    });
    $('updatesChannelsDetail').addEventListener('click', async (e) => {
      const btn = e.target && e.target.closest ? e.target.closest('.copy-apk-btn') : null;
      if (!btn) return;
      const ch = btn.getAttribute('data-apk-channel');
      if (!['tv', 'mobile', 'mobile-cinema'].includes(ch)) return;
      const base = state.activeServerUrl || state.serverUrl;
      if (!base) return;
      const ok = await copyTextToClipboard(`${base}/api/updates/download/${ch}`);
      const orig = btn.getAttribute('data-label') || 'Copy APK Link';
      btn.textContent = ok ? 'Copied ✓' : 'Copy Failed';
      clearTimeout(btn._resetTimer);
      btn._resetTimer = setTimeout(() => { btn.textContent = orig; }, 2200);
    });

    $('checkUpdatesBtn').addEventListener('click', async () => {
      if (!api) return;
      const res = await api.checkUpdates();
      if (res && res.status === 'dev-mode') $('updaterStateText').textContent = res.message;
    });
    const runUpdateAction = async () => {
      if (!api) return;
      if (state.updaterStatus === 'downloaded') await api.installUpdate();
      else await api.downloadUpdate();
    };
    $('updaterActionBtn').addEventListener('click', runUpdateAction);
    $('topUpdateBtn').addEventListener('click', () => {
      if (state.updaterStatus === 'downloaded') {
        if (api && api.installUpdate) api.installUpdate();
        return;
      }
      switchView('updates');
      if (state.updaterStatus === 'available') runUpdateAction();
    });

    /* Setup / Sign-In / Profile listeners */
    $('closeSetupAuthBtn').addEventListener('click', closeSetupAuthModal);
    $('openSignInBtn').addEventListener('click', () => {
      if (!state.serverUrl) openSetupAuthModal('server');
      else if (state.user && state.profiles.length > 1) openSetupAuthModal('profiles');
      else openSetupAuthModal('login');
    });
    $('profileChipBtn').addEventListener('click', () => {
      if (state.profiles.length) openSetupAuthModal('profiles');
      else openSetupAuthModal('login');
    });
    $('changeServerLinkBtn').addEventListener('click', () => openSetupAuthModal('server'));
    $('setupServerForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      const primary = $('setupPrimaryUrl').value.trim();
      const fallback = $('setupFallbackUrl').value.trim();
      try {
        const updated = await api.setServerUrls({ serverUrl: primary, fallbackServerUrl: fallback });
        state.serverUrl = updated.serverUrl;
        state.fallbackServerUrl = updated.fallbackServerUrl;
        state.preferredRoute = 'auto';
        $('serverUrlInput').value = state.serverUrl;
        $('fallbackUrlInput').value = state.fallbackServerUrl;
        $('setupServerMsg').textContent = 'Connecting…';
        const online = await refreshServerState();
        if (online) {
          if (state.user) closeSetupAuthModal();
          else openSetupAuthModal('login');
        } else {
          $('setupServerMsg').textContent = 'Could not reach server. Check URL.';
        }
      } catch (err) {
        $('setupServerMsg').textContent = err.message;
      }
    });
    $('signInForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      const username = $('loginUsername').value.trim();
      const password = $('loginPassword').value;
      $('loginErrorMsg').textContent = 'Signing in…';
      const res = await apiRequest({ method: 'POST', path: '/api/auth/login', body: { username, password } });
      if (!res.ok) {
        $('loginErrorMsg').textContent = res.error || 'Sign in failed';
        return;
      }
      $('loginPassword').value = '';
      await refreshAuthSession();
      refreshHubQueue();
      refreshInboxBadge();
      if (state.profiles.length > 1) openSetupAuthModal('profiles');
      else {
        closeSetupAuthModal();
        if (state.activeView === 'hub' && state.defaultView && state.defaultView !== 'hub') {
          switchView(state.defaultView);
        } else if (state.activeView === 'cinema' && window.MediaHubViews) {
          window.MediaHubViews.loadCinemaHome();
        }
      }
    });
    $('profilePickerGrid').addEventListener('click', async (e) => {
      const btn = e.target.closest('[data-pick-profile]');
      if (!btn) return;
      const profileId = Number(btn.getAttribute('data-pick-profile'));
      const res = await apiRequest({ method: 'POST', path: '/api/profiles/switch', body: { profileId } });
      if (res.ok) {
        await refreshAuthSession();
        closeSetupAuthModal();
        if (state.activeView === 'cinema' && window.MediaHubViews) {
          window.MediaHubViews.loadCinemaHome();
          window.MediaHubViews.loadWatchlist();
        }
      }
    });
    $('signOutBtn').addEventListener('click', async () => {
      await apiRequest({ method: 'POST', path: '/api/auth/logout' });
      if (api && api.clearSession) await api.clearSession();
      state.user = null;
      state.profiles = [];
      updateAccountUi();
      refreshHubQueue();
      refreshInboxBadge();
    });

    /* Settings listeners */
    $('clearCacheBtn').addEventListener('click', async () => {
      const btn = $('clearCacheBtn');
      const msg = $('clearCacheMsg');
      btn.disabled = true;
      msg.textContent = 'Clearing cache…';
      try {
        if (api && api.clearCache) await api.clearCache();
        await refreshServerState();
        msg.textContent = 'Cache cleared & reloaded.';
      } catch (err) {
        msg.textContent = err && err.message ? err.message : 'Failed to clear cache.';
      } finally {
        btn.disabled = false;
      }
    });
    $('copyDiagBtn').addEventListener('click', async () => {
      const msg = $('clearCacheMsg');
      const ok = await copyTextToClipboard(JSON.stringify(buildDiagnosticsSnapshot(), null, 2));
      msg.textContent = ok ? 'Copied ✓' : 'Copy failed.';
    });
    $('minimizeToTrayToggle').addEventListener('change', async (e) => {
      const enabled = Boolean(e.target.checked);
      const msg = $('behaviorSaveMsg');
      if (!api || !api.setBehavior) return;
      try {
        const updated = await api.setBehavior({ minimizeToTray: enabled });
        state.minimizeToTray = Boolean(updated && updated.minimizeToTray);
        msg.textContent = state.minimizeToTray
          ? 'Saved — closing the window will hide MediaHub to the system tray.'
          : 'Saved — closing the window will quit MediaHub.';
      } catch (err) {
        e.target.checked = state.minimizeToTray;
        msg.textContent = err && err.message ? err.message : 'Failed to save behavior setting.';
      }
    });
    $('defaultViewSelect').addEventListener('change', async (e) => {
      const nextView = e.target.value;
      const msg = $('behaviorSaveMsg');
      if (!api || !api.setBehavior) return;
      try {
        const updated = await api.setBehavior({ defaultView: nextView });
        state.defaultView = (updated && updated.defaultView) || 'hub';
        msg.textContent = `Saved — startup view set to ${VIEW_TITLES[state.defaultView] || state.defaultView}.`;
      } catch (err) {
        e.target.value = state.defaultView;
        msg.textContent = err && err.message ? err.message : 'Failed to save default view.';
      }
    });
    $('serverSettingsForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      if (!api) return;
      const nextUrl = $('serverUrlInput').value.trim();
      const nextFb = $('fallbackUrlInput').value.trim();
      try {
        const updated = await api.setServerUrls({ serverUrl: nextUrl, fallbackServerUrl: nextFb });
        state.serverUrl = updated.serverUrl;
        state.fallbackServerUrl = updated.fallbackServerUrl || '';
        state.preferredRoute = 'auto';
        state.activeServerUrl = state.serverUrl;
        $('settingsSaveMsg').textContent = 'Saved! Reconnecting…';
        await refreshServerState();
      } catch (err) {
        $('settingsSaveMsg').textContent = err.message;
      }
    });

    /* Global Keyboard Shortcuts */
    document.addEventListener('keydown', (e) => {
      if (window.MediaHubPlayer && window.MediaHubPlayer.isOpen()) {
        if (window.MediaHubPlayer.handleKeydown(e)) return;
      }
      if (e.key === 'Escape') {
        if (state.shortcutsOpen) {
          e.preventDefault();
          setShortcutsModalOpen(false);
          return;
        }
        if (window.MediaHubViews && window.MediaHubViews.isDetailOpen()) {
          e.preventDefault();
          window.MediaHubViews.closeDetailModal();
          return;
        }
        if (!$('setupAuthOverlay').classList.contains('hidden') && state.serverUrl) {
          e.preventDefault();
          closeSetupAuthModal();
          return;
        }
      }
      if (e.key === '?' && !e.ctrlKey && !e.metaKey && !e.altKey && !isTypingTarget(e.target)) {
        e.preventDefault();
        setShortcutsModalOpen(!state.shortcutsOpen);
        return;
      }
      if (e.key === 'F11' && api && api.toggleFullscreen) {
        e.preventDefault();
        api.toggleFullscreen();
        return;
      }
      if (e.key === 'F5' && !e.ctrlKey && !e.metaKey && !e.altKey) {
        e.preventDefault();
        $('refreshHubBtn').click();
        return;
      }
      if ((e.ctrlKey || e.metaKey) && e.shiftKey && !e.altKey && e.key.toLowerCase() === 'p') {
        e.preventDefault();
        toggleAlwaysOnTop();
        return;
      }
      if ((e.ctrlKey || e.metaKey) && !e.altKey) {
        if (e.key === '=' || e.key === '+') {
          e.preventDefault();
          if (api && api.zoom) api.zoom('in');
          return;
        }
        if (e.key === '-' || e.key === '_') {
          e.preventDefault();
          if (api && api.zoom) api.zoom('out');
          return;
        }
        if (e.key === '0') {
          e.preventDefault();
          if (api && api.zoom) api.zoom('reset');
          return;
        }
      }
      if ((e.ctrlKey || e.metaKey) && !e.shiftKey && !e.altKey) {
        const map = { '1': 'hub', '2': 'cinema', '3': 'tvstudio', '4': 'inbox', '5': 'updates', '6': 'settings' };
        if (map[e.key]) {
          e.preventDefault();
          setShortcutsModalOpen(false);
          switchView(map[e.key]);
        } else if (e.key.toLowerCase() === 'r') {
          e.preventDefault();
          $('refreshHubBtn').click();
        }
      }
    });

    document.addEventListener('visibilitychange', () => {
      const playing = Boolean(window.MediaHubPlayer && window.MediaHubPlayer.isOpen());
      if (api && api.setKeepAwake) api.setKeepAwake(!document.hidden && playing);
      if (api && api.setMediaKeysActive) api.setMediaKeysActive(!document.hidden && playing);
    });
    window.addEventListener('beforeunload', () => {
      if (api && api.setKeepAwake) api.setKeepAwake(false);
      if (api && api.setMediaKeysActive) api.setMediaKeysActive(false);
    });

    if (!state.serverUrl) {
      openSetupAuthModal('server');
    } else {
      const online = await refreshServerState();
      if (online && !state.user) {
        openSetupAuthModal('login');
      } else if (online && state.user && state.defaultView && state.defaultView !== 'hub') {
        switchView(state.defaultView);
      }
    }
    setInterval(refreshServerState, 30000);
  }

  boot();
})();
