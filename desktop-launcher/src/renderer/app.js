'use strict';

(function initMediaHubLauncher() {
  const $ = (id) => document.getElementById(id);
  const api = window.mediahubLauncher;

  const state = {
    serverUrl: 'http://localhost:3000',
    fallbackServerUrl: '',
    activeServerUrl: 'http://localhost:3000',
    preferredRoute: 'auto',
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
    shortcutsOpen: false,
    loadedEmbeds: { cinema: false, tvstudio: false, admin: false, inbox: false },
    reconnect: {
      active: false,
      affectedViews: new Set(),
      countdownSec: 3,
      timerId: null,
      checking: false
    }
  };

  const EMBED_VIEWS = ['cinema', 'tvstudio', 'admin', 'inbox'];

  const VIEW_TITLES = {
    hub: 'MediaHub Command Hub',
    cinema: 'MediaHub Cinema',
    tvstudio: 'TV Control Studio',
    admin: 'Server Admin Panel',
    updates: 'Update Center',
    settings: 'Launcher Settings',
    inbox: 'Ops Inbox'
  };

  function esc(str) {
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function getActiveEmbedWebview() {
    if (!EMBED_VIEWS.includes(state.activeView)) return null;
    return $(`webview-${state.activeView}`);
  }

  function updateWebviewNavButtons() {
    const group = $('webviewNavGroup');
    const backBtn = $('navBackBtn');
    const fwdBtn = $('navForwardBtn');
    if (!group || !backBtn || !fwdBtn) return;
    const isEmbed = EMBED_VIEWS.includes(state.activeView);
    group.classList.toggle('hidden', !isEmbed);
    if (!isEmbed) {
      backBtn.disabled = true;
      fwdBtn.disabled = true;
      return;
    }
    const wv = getActiveEmbedWebview();
    let canBack = false;
    let canForward = false;
    if (wv) {
      try {
        canBack = typeof wv.canGoBack === 'function' && Boolean(wv.canGoBack());
        canForward = typeof wv.canGoForward === 'function' && Boolean(wv.canGoForward());
      } catch (_) {
        canBack = false;
        canForward = false;
      }
    }
    backBtn.disabled = !canBack;
    fwdBtn.disabled = !canForward;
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

    if (api && api.setKeepAwake) {
      api.setKeepAwake(viewId === 'cinema' && !document.hidden);
    }

    syncReconnectOverlayVisibility();
    updateWebviewNavButtons();

    if (viewId === 'cinema' && !state.loadedEmbeds.cinema) {
      $('webview-cinema').src = state.activeServerUrl;
      state.loadedEmbeds.cinema = true;
    } else if (viewId === 'tvstudio' && !state.loadedEmbeds.tvstudio) {
      $('webview-tvstudio').src = `${state.activeServerUrl}/tv-control`;
      state.loadedEmbeds.tvstudio = true;
    } else if (viewId === 'admin' && !state.loadedEmbeds.admin) {
      $('webview-admin').src = `${state.activeServerUrl}/admin.html`;
      state.loadedEmbeds.admin = true;
    } else if (viewId === 'inbox' && !state.loadedEmbeds.inbox) {
      $('webview-inbox').src = `${state.activeServerUrl}/inbox`;
      state.loadedEmbeds.inbox = true;
    }
  }

  function renderChannels(channels) {
    const entries = [
      { key: 'tv', label: 'Android TV / Google TV', hasApk: true },
      { key: 'mobile', label: 'MediaHub Mobile', hasApk: true },
      { key: 'desktop', label: 'Desktop Launcher', hasApk: false }
    ];
    const buildRows = (includeCopyBtn) => entries.map(({ key, label, hasApk }) => {
      const ch = channels && channels[key];
      const badge = ch && ch.available
        ? `<span class="badge badge-ok">v${esc(ch.versionName)} · Build ${esc(ch.buildCode)}</span>`
        : `<span class="badge">GitHub Releases</span>`;
      const shaText = ch && ch.sha256 ? `SHA-256 ${esc(ch.sha256.slice(0, 12))}…` : 'Auto-synced via GitHub';
      const copyBtn = includeCopyBtn && hasApk
        ? `<button type="button" class="btn btn-ghost btn-sm copy-apk-btn" data-apk-channel="${esc(key)}" data-label="Copy APK Link">Copy APK Link</button>`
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

    try {
      const res = await fetch(`${state.activeServerUrl}/api/tv/control/queue`, {
        cache: 'no-store',
        credentials: 'include',
        signal: AbortSignal.timeout ? AbortSignal.timeout(5000) : undefined
      });
      if (res.status === 401 || res.status === 403) {
        badge.textContent = 'Sign In';
        badge.className = 'badge';
        playBtn.disabled = true;
        list.innerHTML = '<p class="muted">Sign in via TV Studio to manage queue.</p>';
        return;
      }
      if (!res.ok) {
        badge.textContent = 'Unavailable';
        badge.className = 'badge';
        playBtn.disabled = true;
        list.innerHTML = `<p class="muted">Shared TV Queue unavailable (HTTP ${esc(res.status)}).</p>`;
        return;
      }
      const payload = await res.json();
      const items = Array.isArray(payload)
        ? payload
        : (Array.isArray(payload && payload.queue) ? payload.queue : []);

      if (items.length === 0) {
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
      const moreHtml = items.length > 3 ? `<p class="muted">+${items.length - 3} more in TV Studio</p>` : '';
      list.innerHTML = preview + moreHtml;
    } catch (_) {
      badge.textContent = 'Offline';
      badge.className = 'badge badge-red';
      playBtn.disabled = true;
      list.innerHTML = '<p class="muted">Server unreachable — queue will sync when online.</p>';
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
      summaryEl.textContent = 'Sign in via Ops Inbox to review updates';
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
    try {
      const res = await fetch(`${state.activeServerUrl}/api/inbox`, {
        cache: 'no-store',
        credentials: 'include',
        signal: AbortSignal.timeout ? AbortSignal.timeout(4000) : undefined
      });
      if (res.status === 401 || res.status === 403) {
        dot.classList.add('hidden');
        updateHubInboxTile({ status: 'auth' });
        return;
      }
      if (!res.ok) {
        dot.classList.add('hidden');
        updateHubInboxTile({ status: 'offline' });
        return;
      }
      const data = await res.json();
      const summary = data && data.summary;
      const openNeeds = Number(summary && summary.openNeeds) || 0;
      const unansweredQuestions = Number(summary && summary.unansweredQuestions) || 0;
      dot.classList.toggle('hidden', !(openNeeds > 0 || unansweredQuestions > 0));
      updateHubInboxTile({ status: 'ok', openNeeds, unansweredQuestions });
    } catch (_) {
      dot.classList.add('hidden');
      updateHubInboxTile({ status: 'offline' });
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
    const usedFallback = hasFallback && state.activeServerUrl === state.fallbackServerUrl;
    return {
      launcherVersion: state.appVersion,
      platform: state.platform || 'unknown',
      arch: state.arch || 'unknown',
      activeRoute: usedFallback ? 'fallback' : 'primary',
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
    if (platEl) {
      platEl.textContent = state.platform && state.arch ? `${state.platform} / ${state.arch}` : '—';
    }
    if (activeEl) {
      activeEl.textContent = state.activeServerUrl || state.serverUrl || '—';
    }
    if (fbEl) {
      if (!state.fallbackServerUrl) {
        fbEl.textContent = 'Not configured';
      } else if (state.activeServerUrl === state.fallbackServerUrl && state.fallbackServerUrl !== state.serverUrl) {
        fbEl.textContent = `Active (Failover) · ${state.fallbackServerUrl}`;
      } else {
        fbEl.textContent = `Configured (Standby) · ${state.fallbackServerUrl}`;
      }
    }
    if (healthEl) {
      healthEl.textContent = state.serverHealth && state.serverHealth.text ? state.serverHealth.text : '—';
    }
  }

  async function refreshServerHealth() {
    try {
      const res = await fetch(`${state.activeServerUrl}/health`, {
        cache: 'no-store',
        signal: AbortSignal.timeout ? AbortSignal.timeout(4000) : undefined
      });
      if (res.status === 404 || res.status === 405) {
        state.serverHealth = { ok: true, legacy: true, text: 'Online (Legacy Server)' };
      } else if (res.ok) {
        const data = await res.json();
        const dbLabel = data && data.dbOk ? 'DB OK' : 'DB Degraded';
        const upLabel = data && Number.isFinite(Number(data.uptimeSec))
          ? ` · up ${formatUptime(Number(data.uptimeSec))}`
          : '';
        state.serverHealth = {
          ok: Boolean(data && data.ok),
          dbOk: Boolean(data && data.dbOk),
          uptimeSec: Number(data && data.uptimeSec) || 0,
          text: `Online · ${dbLabel}${upLabel}`
        };
      } else {
        state.serverHealth = { ok: false, dbOk: false, text: `Degraded (HTTP ${res.status})` };
      }
    } catch (_) {
      state.serverHealth = { ok: false, dbOk: false, text: 'Offline' };
    }
    updateDiagnosticsDisplay();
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
    if (rttMs <= 80) {
      el.className = 'stat-sub latency-ok';
    } else if (rttMs <= 250) {
      el.className = 'stat-sub latency-warn';
    } else {
      el.className = 'stat-sub latency-bad';
    }
  }

  function getOrderedCandidates() {
    const primary = state.serverUrl;
    const fallback = state.fallbackServerUrl && state.fallbackServerUrl !== primary ? state.fallbackServerUrl : '';
    if (!fallback) return [primary].filter(Boolean);
    if (state.preferredRoute === 'fallback') return [fallback, primary].filter(Boolean);
    return [primary, fallback].filter(Boolean);
  }

  function reloadActiveEmbeds(onlyViews = null) {
    const routes = {
      cinema: state.activeServerUrl,
      tvstudio: `${state.activeServerUrl}/tv-control`,
      admin: `${state.activeServerUrl}/admin.html`,
      inbox: `${state.activeServerUrl}/inbox`
    };
    const targets = onlyViews ? Array.from(onlyViews) : Object.keys(routes);
    targets.forEach((key) => {
      if (!routes[key]) return;
      if (state.loadedEmbeds[key] || (onlyViews && onlyViews.has(key))) {
        const wv = $(`webview-${key}`);
        if (wv) {
          state.loadedEmbeds[key] = true;
          wv.src = routes[key];
        }
      }
    });
  }

  function syncReconnectOverlayVisibility() {
    const overlay = $('reconnectOverlay');
    if (!overlay) return;
    const shouldShow = state.reconnect.active && EMBED_VIEWS.includes(state.activeView);
    overlay.classList.toggle('hidden', !shouldShow);
  }

  function dismissReconnectOverlay({ reloadAffected = false } = {}) {
    if (state.reconnect.timerId) {
      clearInterval(state.reconnect.timerId);
      state.reconnect.timerId = null;
    }
    const toReload = reloadAffected ? new Set(state.reconnect.affectedViews) : null;
    state.reconnect.active = false;
    state.reconnect.checking = false;
    state.reconnect.affectedViews.clear();
    const retryBtn = $('reconnectRetryBtn');
    if (retryBtn) retryBtn.disabled = false;
    syncReconnectOverlayVisibility();
    if (toReload && toReload.size > 0) {
      reloadActiveEmbeds(toReload);
    }
  }

  async function probeServerHealth(baseUrl) {
    try {
      const res = await fetch(`${baseUrl}/health`, {
        cache: 'no-store',
        signal: AbortSignal.timeout ? AbortSignal.timeout(4000) : undefined
      });
      if (res.ok) return true;
      if (res.status === 404 || res.status === 405) {
        const fallbackRes = await fetch(`${baseUrl}/api/updates/manifest`, {
          cache: 'no-store',
          signal: AbortSignal.timeout ? AbortSignal.timeout(4000) : undefined
        });
        return fallbackRes.ok;
      }
      return false;
    } catch (_) {
      return false;
    }
  }

  async function attemptReconnect() {
    if (!state.reconnect.active || state.reconnect.checking) return;
    state.reconnect.checking = true;
    const countdownEl = $('reconnectCountdownText');
    const retryBtn = $('reconnectRetryBtn');
    if (countdownEl) countdownEl.textContent = 'Checking server…';
    if (retryBtn) retryBtn.disabled = true;

    const candidates = getOrderedCandidates();
    for (const candidate of candidates) {
      const healthy = await probeServerHealth(candidate);
      if (healthy) {
        state.activeServerUrl = candidate;
        dismissReconnectOverlay({ reloadAffected: true });
        refreshServerManifest();
        return;
      }
    }

    state.reconnect.checking = false;
    state.reconnect.countdownSec = 3;
    if (retryBtn) retryBtn.disabled = false;
    if (countdownEl) countdownEl.textContent = `Reconnecting in ${state.reconnect.countdownSec}s…`;
  }

  function showReconnectOverlay(viewKey, reasonText) {
    if (EMBED_VIEWS.includes(viewKey)) {
      state.reconnect.affectedViews.add(viewKey);
    }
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
        if (state.reconnect.countdownSec <= 0) {
          attemptReconnect();
        } else if (countdownEl) {
          countdownEl.textContent = `Reconnecting in ${state.reconnect.countdownSec}s…`;
        }
      }, 1000);
    }
    syncReconnectOverlayVisibility();
  }

  function updateRoutePill({ online, usedFallback = false, rttMs = null }) {
    const btn = $('serverRouteBtn');
    if (!btn) return;
    const hasFallback = Boolean(state.fallbackServerUrl && state.fallbackServerUrl !== state.serverUrl);
    btn.disabled = !hasFallback;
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

  async function tryFetchManifest(baseUrl) {
    const now = () => (typeof performance !== 'undefined' && performance.now ? performance.now() : Date.now());
    const startedAt = now();
    const res = await fetch(`${baseUrl}/api/updates/manifest`, {
      cache: 'no-store',
      signal: AbortSignal.timeout ? AbortSignal.timeout(6000) : undefined
    });
    if (!res.ok) throw new Error(`HTTP ${res.status}`);
    const data = await res.json();
    const rttMs = Math.max(1, Math.round(now() - startedAt));
    return { data, rttMs };
  }

  async function refreshServerManifest() {
    const pill = $('serverConnPill');
    const txt = $('serverConnText');
    const candidates = getOrderedCandidates();
    let lastErr = null;
    for (const candidate of candidates) {
      try {
        const { data, rttMs } = await tryFetchManifest(candidate);
        const routeChanged = state.activeServerUrl !== candidate;
        if (routeChanged) {
          state.activeServerUrl = candidate;
          reloadActiveEmbeds();
        }
        state.manifest = data;
        state.latencyMs = rttMs;
        const usedFallback = candidate !== state.serverUrl;
        pill.className = 'conn-pill ok';
        txt.textContent = usedFallback ? 'Online (Remote)' : 'Server Online';
        updateRoutePill({ online: true, usedFallback, rttMs });
        $('hubServerStatus').textContent = usedFallback ? 'Remote OK' : 'Online';
        updateLatencyDisplay(rttMs);
        updateDiagnosticsDisplay();
        $('manifestStatusBadge').textContent = 'Live';
        $('manifestStatusBadge').className = 'badge badge-ok';

        const tv = data.channels && data.channels.tv;
        const mob = data.channels && data.channels.mobile;
        const desk = data.channels && data.channels.desktop;
        $('hubTvBuild').textContent = tv && tv.buildCode ? `Build ${tv.buildCode}` : 'GitHub';
        $('hubMobileBuild').textContent = mob && mob.buildCode ? `v${mob.versionName}` : 'GitHub';
        renderChannels(data.channels);
        if (!state.updaterReleaseNotes) {
          const manifestNotes = (desk && (desk.releaseNotes || desk.notes))
            || (tv && (tv.releaseNotes || tv.notes))
            || (mob && (mob.releaseNotes || mob.notes))
            || data.releaseNotes
            || [
              desk && desk.available ? `Desktop: v${desk.versionName}` : null,
              tv && tv.available ? `Android TV: v${tv.versionName} (Build ${tv.buildCode})` : null,
              mob && mob.available ? `Mobile: v${mob.versionName} (Build ${mob.buildCode})` : null
            ].filter(Boolean).join('\n');
          if (manifestNotes) {
            renderReleaseNotes({
              version: (desk && desk.versionName) || state.appVersion,
              notes: manifestNotes,
              source: 'Live Manifest'
            });
          }
        }
        refreshHubQueue();
        refreshInboxBadge();
        refreshServerHealth();
        if (state.reconnect.active) {
          dismissReconnectOverlay({ reloadAffected: true });
        }
        return;
      } catch (err) {
        lastErr = err;
      }
    }
    state.latencyMs = null;
    state.serverHealth = { ok: false, dbOk: false, text: 'Offline' };
    pill.className = 'conn-pill err';
    txt.textContent = 'Server Unreachable';
    updateRoutePill({ online: false });
    $('hubServerStatus').textContent = 'Offline';
    updateLatencyDisplay(null);
    updateDiagnosticsDisplay();
    $('manifestStatusBadge').textContent = 'Offline';
    $('channelsList').innerHTML = `<p class="muted">Could not reach ${esc(state.serverUrl)} (${esc(lastErr && lastErr.message || 'offline')}). Check Tailscale or Launcher Settings.</p>`;
    refreshHubQueue();
    if ($('railInboxDot')) $('railInboxDot').classList.add('hidden');
    updateHubInboxTile({ status: 'offline' });
    if (EMBED_VIEWS.includes(state.activeView)) {
      showReconnectOverlay(state.activeView, 'Server unreachable — waiting to reconnect');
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
    if (api) {
      const cfg = await api.getConfig();
      state.serverUrl = cfg.serverUrl || state.serverUrl;
      state.fallbackServerUrl = cfg.fallbackServerUrl || '';
      state.activeServerUrl = state.serverUrl;
      state.appVersion = cfg.appVersion || state.appVersion;
      state.platform = cfg.platform || '';
      state.arch = cfg.arch || '';
      $('versionLabel').textContent = `Launcher v${state.appVersion}`;
      $('hubDesktopVer').textContent = `v${state.appVersion}`;
      $('serverUrlInput').value = state.serverUrl;
      if ($('fallbackUrlInput')) $('fallbackUrlInput').value = state.fallbackServerUrl;
      state.minimizeToTray = Boolean(cfg.minimizeToTray);
      if ($('minimizeToTrayToggle')) $('minimizeToTrayToggle').checked = state.minimizeToTray;
      updatePinButton(Boolean(cfg.alwaysOnTop));
      updateDiagnosticsDisplay();
      api.onUpdateEvent(handleUpdaterEvent);
      if (api.onTrayNavigate) {
        api.onTrayNavigate(async (payload) => {
          const action = payload && payload.action;
          if (!action) return;
          if (action === 'switch-route') {
            if (state.fallbackServerUrl && state.fallbackServerUrl !== state.serverUrl) {
              state.preferredRoute = state.activeServerUrl === state.fallbackServerUrl ? 'primary' : 'fallback';
              await refreshServerManifest();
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

    document.querySelectorAll('.rail-item').forEach((btn) => {
      btn.addEventListener('click', () => switchView(btn.getAttribute('data-view')));
    });
    document.querySelectorAll('[data-jump]').forEach((btn) => {
      btn.addEventListener('click', () => switchView(btn.getAttribute('data-jump')));
    });
    $('launchCinemaPrimaryBtn').addEventListener('click', () => switchView('cinema'));
    $('navBackBtn').addEventListener('click', () => {
      const wv = getActiveEmbedWebview();
      try {
        if (wv && typeof wv.canGoBack === 'function' && wv.canGoBack()) {
          wv.goBack();
        }
      } catch (_) {
        // Ignore if webview not ready
      }
    });
    $('navForwardBtn').addEventListener('click', () => {
      const wv = getActiveEmbedWebview();
      try {
        if (wv && typeof wv.canGoForward === 'function' && wv.canGoForward()) {
          wv.goForward();
        }
      } catch (_) {
        // Ignore if webview not ready
      }
    });
    $('serverRouteBtn').addEventListener('click', async () => {
      if (!state.fallbackServerUrl || state.fallbackServerUrl === state.serverUrl) return;
      state.preferredRoute = state.activeServerUrl === state.fallbackServerUrl ? 'primary' : 'fallback';
      await refreshServerManifest();
    });
    $('pinWindowBtn').addEventListener('click', () => toggleAlwaysOnTop());
    $('shortcutsBtn').addEventListener('click', () => setShortcutsModalOpen(!state.shortcutsOpen));
    $('closeShortcutsBtn').addEventListener('click', () => setShortcutsModalOpen(false));
    $('shortcutsModal').addEventListener('click', (e) => {
      if (e.target === $('shortcutsModal')) setShortcutsModalOpen(false);
    });
    $('reconnectRetryBtn').addEventListener('click', () => attemptReconnect());
    $('reconnectSettingsBtn').addEventListener('click', () => switchView('settings'));
    $('hubQueuePlayNextBtn').addEventListener('click', async () => {
      const btn = $('hubQueuePlayNextBtn');
      let refreshed = false;
      btn.disabled = true;
      setHubQueueFeedback('Sending Play Next to TVs…');
      try {
        const res = await fetch(`${state.activeServerUrl}/api/tv/control/devices/all/command`, {
          method: 'POST',
          credentials: 'include',
          headers: { 'Content-Type': 'application/json' },
          body: JSON.stringify({ command: 'playNextQueued' }),
          signal: AbortSignal.timeout ? AbortSignal.timeout(6000) : undefined
        });
        if (res.status === 401 || res.status === 403) {
          setHubQueueFeedback('Sign in via TV Studio to manage queue.');
          return;
        }
        if (!res.ok) {
          let detail = `HTTP ${res.status}`;
          try {
            const errJson = await res.json();
            if (errJson && errJson.error) detail = errJson.error;
          } catch (_) {
            // ignore non-JSON body
          }
          setHubQueueFeedback(`Could not play next (${detail}).`);
          return;
        }
        setHubQueueFeedback('Sent Play Next to TVs.');
        await refreshHubQueue();
        refreshed = true;
      } catch (_) {
        setHubQueueFeedback('Could not reach server to play next.');
      } finally {
        if (!refreshed) btn.disabled = false;
      }
    });
    EMBED_VIEWS.forEach((viewKey) => {
      const wv = $(`webview-${viewKey}`);
      if (!wv) return;
      wv.addEventListener('did-fail-load', (e) => {
        if (e && (e.errorCode === -3 || e.isMainFrame === false)) return;
        showReconnectOverlay(viewKey, 'Connection lost — waiting for server');
      });
      wv.addEventListener('render-process-gone', (e) => {
        if (e && e.details && e.details.reason === 'clean-exit') return;
        showReconnectOverlay(viewKey, `${VIEW_TITLES[viewKey] || 'View'} crashed — recovering…`);
      });
      wv.addEventListener('unresponsive', () => {
        showReconnectOverlay(viewKey, `${VIEW_TITLES[viewKey] || 'View'} unresponsive — recovering…`);
      });
      wv.addEventListener('responsive', () => {
        state.reconnect.affectedViews.delete(viewKey);
        if (state.reconnect.affectedViews.size === 0 && state.reconnect.active) {
          dismissReconnectOverlay();
        }
      });
      wv.addEventListener('did-finish-load', () => {
        state.reconnect.affectedViews.delete(viewKey);
        if (state.reconnect.affectedViews.size === 0 && state.reconnect.active) {
          dismissReconnectOverlay();
        }
        if (state.activeView === viewKey) updateWebviewNavButtons();
      });
      wv.addEventListener('dom-ready', () => {
        if (state.activeView === viewKey) updateWebviewNavButtons();
      });
      wv.addEventListener('did-navigate', () => {
        if (state.activeView === viewKey) updateWebviewNavButtons();
      });
      wv.addEventListener('did-navigate-in-page', () => {
        if (state.activeView === viewKey) updateWebviewNavButtons();
      });
    });
    $('refreshHubBtn').addEventListener('click', () => {
      refreshServerManifest();
      if (state.activeView === 'cinema' && $('webview-cinema').reload) $('webview-cinema').reload();
      if (state.activeView === 'tvstudio' && $('webview-tvstudio').reload) $('webview-tvstudio').reload();
      if (state.activeView === 'admin' && $('webview-admin').reload) $('webview-admin').reload();
      if (state.activeView === 'inbox' && $('webview-inbox').reload) $('webview-inbox').reload();
    });
    $('openExternalBtn').addEventListener('click', () => {
      if (api) api.openExternal(state.serverUrl);
    });
    $('openAppsHubBtn').addEventListener('click', () => {
      if (api && api.openExternal) {
        api.openExternal(`${state.activeServerUrl}/apps`);
      }
    });
    $('updatesChannelsDetail').addEventListener('click', async (e) => {
      const btn = e.target && e.target.closest ? e.target.closest('.copy-apk-btn') : null;
      if (!btn) return;
      const ch = btn.getAttribute('data-apk-channel');
      if (ch !== 'tv' && ch !== 'mobile') return;
      const url = `${state.activeServerUrl}/api/updates/download/${ch}`;
      const ok = await copyTextToClipboard(url);
      const orig = btn.getAttribute('data-label') || 'Copy APK Link';
      btn.textContent = ok ? 'Copied ✓' : 'Copy Failed';
      clearTimeout(btn._resetTimer);
      btn._resetTimer = setTimeout(() => { btn.textContent = orig; }, 2200);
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
      if (state.updaterStatus === 'downloaded') {
        if (api && api.installUpdate) api.installUpdate();
        return;
      }
      switchView('updates');
      if (state.updaterStatus === 'available') {
        runUpdateAction();
      }
    });

    $('clearCacheBtn').addEventListener('click', async () => {
      const btn = $('clearCacheBtn');
      const msg = $('clearCacheMsg');
      btn.disabled = true;
      msg.textContent = 'Clearing cache…';
      try {
        if (api && api.clearCache) {
          await api.clearCache();
        }
        ['webview-cinema', 'webview-tvstudio', 'webview-admin', 'webview-inbox'].forEach((id) => {
          const wv = $(id);
          if (wv && wv.src && typeof wv.reloadIgnoringCache === 'function') {
            wv.reloadIgnoringCache();
          } else if (wv && wv.src && typeof wv.reload === 'function') {
            wv.reload();
          }
        });
        await refreshServerManifest();
        msg.textContent = 'Cache cleared & reloaded.';
      } catch (err) {
        msg.textContent = err && err.message ? err.message : 'Failed to clear cache.';
      } finally {
        btn.disabled = false;
      }
    });

    $('copyDiagBtn').addEventListener('click', async () => {
      const msg = $('clearCacheMsg');
      const payload = JSON.stringify(buildDiagnosticsSnapshot(), null, 2);
      const ok = await copyTextToClipboard(payload);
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
        state.preferredRoute = 'auto';
        state.activeServerUrl = state.serverUrl;
        state.loadedEmbeds = { cinema: false, tvstudio: false, admin: false, inbox: false };
        $('settingsSaveMsg').textContent = 'Saved! Reconnecting…';
        await refreshServerManifest();
      } catch (err) {
        $('settingsSaveMsg').textContent = err.message;
      }
    });

    document.addEventListener('keydown', (e) => {
      if (e.key === 'Escape' && state.shortcutsOpen) {
        e.preventDefault();
        setShortcutsModalOpen(false);
        return;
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
      if (e.altKey && !e.ctrlKey && !e.metaKey && !e.shiftKey) {
        if (e.key === 'ArrowLeft') {
          e.preventDefault();
          $('navBackBtn').click();
          return;
        }
        if (e.key === 'ArrowRight') {
          e.preventDefault();
          $('navForwardBtn').click();
          return;
        }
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
        const map = { '1': 'hub', '2': 'cinema', '3': 'tvstudio', '4': 'admin', '5': 'updates', '6': 'settings', '7': 'inbox' };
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
      if (api && api.setKeepAwake) {
        api.setKeepAwake(!document.hidden && state.activeView === 'cinema');
      }
    });
    window.addEventListener('beforeunload', () => {
      if (api && api.setKeepAwake) api.setKeepAwake(false);
    });

    refreshServerManifest();
    setInterval(refreshServerManifest, 30000);
  }

  boot();
})();
