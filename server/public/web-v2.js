/* ==============================================================================
 * MEDIAHUB WEB V2 (public/web-v2.js)
 * ------------------------------------------------------------------------------
 * Additive enhancement layer shared by index.html, search.html and watch.html.
 *   - Instant Command Palette (Ctrl/Cmd+K or "/") over the 1.5M catalog
 *   - Live "TV Companion Remote" for the Google TV Streamer 4K
 *   - "Play on Google TV" handoff (opens the exact title/episode at the exact
 *     second you were watching) exposed as window.MHTV
 * Never throws if a dependency or DOM node is absent.
 * ============================================================================== */
(function () {
  'use strict';

  if (window.__mhWebV2Loaded) return;
  window.__mhWebV2Loaded = true;

  const TV_EVENTS_URL = '/api/tv/remote/events';
  const TV_STATE_URL = '/api/tv/remote/state';
  const TV_COMMAND_URL = '/api/tv/remote/command';

  function esc(s) {
    return String(s == null ? '' : s)
      .replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;').replace(/'/g, '&#39;');
  }

  function api(path, options) {
    if (typeof window.apiFetch === 'function') return window.apiFetch(path, options);
    const opts = options || {};
    const headers = Object.assign({ 'Content-Type': 'application/json' }, opts.headers || {});
    return fetch(path, Object.assign({ credentials: 'same-origin' }, opts, { headers }))
      .then((r) => {
        if (!r.ok) throw new Error(`HTTP ${r.status}`);
        return r.status === 204 ? null : r.json();
      });
  }

  function toast(msg, kind) {
    if (window.MHUtil && typeof window.MHUtil.toast === 'function') return window.MHUtil.toast(msg, kind);
    try { console.log('[MediaHub]', msg); } catch (_e) { /* noop */ }
  }

  function fmtTime(sec) {
    if (typeof window.formatMediaTime === 'function') return window.formatMediaTime(sec);
    const s = Math.max(0, Math.floor(Number(sec) || 0));
    const h = Math.floor(s / 3600), m = Math.floor((s % 3600) / 60), ss = s % 60;
    return (h > 0 ? `${h}:${String(m).padStart(2, '0')}` : `${m}`) + `:${String(ss).padStart(2, '0')}`;
  }

  // ---------------------------------------------------------------------------
  // TV COMPANION REMOTE + HANDOFF BRIDGE
  // ---------------------------------------------------------------------------
  const TV = {
    state: { online: false, title: '', mediaType: null, tmdbId: null, season: 0, episode: 0, positionSec: 0, isPlaying: false, playbackState: 'idle', subtitleOffsetMs: 0, deviceName: 'Google TV Streamer 4K' },
    online: false,
    available: false,
    routeExists: false,
    probeDone: false,
    _source: null,
    _barVisible: false,
    _probing: null,

    /**
     * Feature-detect the cross-device bridge. Production (:3000) does not expose
     * the /api/tv/remote/* routes, so the V2 layer must degrade to a no-op there
     * instead of spamming 404s and a failing EventSource reconnect loop.
     */
    probe() {
      if (this._probing) return this._probing;
      // The server advertises the bridge by injecting window.__MH_TV_BRIDGE__.
      // When absent (production), make no requests at all.
      if (!window.__MH_TV_BRIDGE__) {
        this.routeExists = false;
        this.available = false;
        this.probeDone = true;
        return Promise.resolve(false);
      }
      this.routeExists = true;
      this._probing = fetch(TV_STATE_URL, { credentials: 'same-origin', headers: { Accept: 'application/json' } })
        .then((r) => {
          this.available = r.status === 200;
          this.probeDone = true;
          return this.available;
        })
        .catch(() => { this.available = false; this.probeDone = true; return false; });
      return this._probing;
    },

    refresh() {
      if (!this.available) return Promise.resolve();
      return api(TV_STATE_URL).then((s) => { this._apply(s); }).catch(() => {});
    },

    _apply(state) {
      if (!state) return;
      this.state = Object.assign(this.state, state);
      this.online = Boolean(state.online);
      this._render();
      this._syncModalButton();
    },

    subscribe() {
      if (!this.available) return;
      if (this._source || typeof window.EventSource !== 'function') return;
      try {
        const es = new EventSource(TV_EVENTS_URL);
        this._source = es;
        es.onmessage = (ev) => {
          let data = null;
          try { data = JSON.parse(ev.data); } catch (_e) { return; }
          if (data.type === 'tv-state' || data.type === 'tv-presence') this._apply(data.type === 'tv-presence' ? { online: data.online } : data);
        };
        es.onerror = () => { /* EventSource auto-reconnects */ };
      } catch (_e) { /* noop */ }
    },

    command(command, extra) {
      return api(TV_COMMAND_URL, { method: 'POST', body: JSON.stringify(Object.assign({ command }, extra || {})) })
        .then((res) => { if (res && res.state) this._apply(res.state); return res; })
        .catch((err) => { toast(`TV command failed: ${err.message}`, 'error'); throw err; });
    },

    buildPayloadFromWatchSession() {
      const sess = window.activePlaySession
        || (typeof window.getActivePlaySession === 'function' ? window.getActivePlaySession() : null);
      if (!sess || !sess.tmdbId) return null;
      const video = document.getElementById('mhVideo');
      let positionSec = 0;
      if (typeof window.getEffectiveCurrentTime === 'function') {
        const eff = Number(window.getEffectiveCurrentTime());
        if (Number.isFinite(eff) && eff > 0) positionSec = eff;
      }
      if (!positionSec && video && Number.isFinite(video.currentTime) && video.currentTime > 0) {
        positionSec = video.currentTime;
      }
      if (!positionSec && Number.isFinite(Number(sess.resumeSec))) {
        positionSec = Number(sess.resumeSec) || 0;
      }
      return {
        tmdbId: Number(sess.tmdbId),
        mediaType: sess.mediaType || 'movie',
        title: sess.title || '',
        season: sess.mediaType === 'tv' ? (Number(sess.seasonNumber) || 1) : 0,
        episode: sess.mediaType === 'tv' ? (Number(sess.episodeNumber) || 1) : 0,
        positionSec: Math.floor(positionSec)
      };
    },

    buildPayloadFromModal() {
      const am = window.activeMedia || {};
      if (!am.tmdbId) {
        const watchPayload = this.buildPayloadFromWatchSession();
        if (watchPayload) return watchPayload;
      }
      let season = 0, episode = 0;
      try {
        const sEl = document.getElementById('tvSeasonSelect');
        const eEl = document.getElementById('tvEpisodeSelect');
        if (am.mediaType === 'tv' && sEl) season = parseInt(sEl.value, 10) || 1;
        if (am.mediaType === 'tv' && eEl) episode = parseInt(eEl.value, 10) || 1;
      } catch (_e) { /* noop */ }
      let positionSec = 0;
      const list = window.watchProgressList || [];
      const entry = list.find((p) => Number(p.tmdb_id) === Number(am.tmdbId)
        && String(p.media_type).toLowerCase() === String(am.mediaType).toLowerCase()
        && (am.mediaType !== 'tv' || (Number(p.season_number) === season && Number(p.episode_number) === episode)));
      if (entry) positionSec = Number(entry.current_time_sec) || 0;
      return {
        tmdbId: am.tmdbId,
        mediaType: am.mediaType,
        title: am.title,
        season, episode, positionSec
      };
    },

    handoff(payload) {
      const body = Object.assign({ command: 'play' }, payload || {});
      return this.command('play', body).then((res) => {
        const at = body.positionSec > 0 ? ` at ${fmtTime(body.positionSec)}` : '';
        if (!res || res.delivered === 0) {
          toast(`📺 TV offline — queued "${body.title || 'title'}"${at}`, 'warning');
        } else {
          toast(`📺 Playing "${body.title || 'title'}"${at} on Google TV`, 'success');
        }
        return res;
      });
    },

    playOnTvFromModal() {
      const payload = this.buildPayloadFromModal();
      if (!payload.tmdbId) { toast('Nothing selected to cast.', 'warning'); return Promise.resolve(); }
      return this.handoff(payload);
    },

    _syncModalButton() {
      const btn = document.getElementById('modalPlayOnTvBtn');
      if (!btn) return;
      if (!this.available) { btn.style.display = 'none'; return; }
      btn.style.display = '';
      const am = window.activeMedia;
      if (!am || !am.tmdbId) return;
      let label = '📺 Play on Google TV';
      try {
        const p = this.buildPayloadFromModal();
        if (p.positionSec > 120) label = `📺 Resume on Google TV at ${fmtTime(p.positionSec)}`;
      } catch (_e) { /* noop */ }
      btn.textContent = label;
      btn.disabled = false;
      btn.title = this.online ? 'Send this to the Google TV Streamer 4K' : 'TV offline — the command will be queued';
    },

    _render() {
      const bar = document.getElementById('mhTvBar');
      if (!bar) return;
      bar.classList.toggle('is-online', this._barVisible || this.online);
      const dot = bar.querySelector('.mh-tv-dot');
      if (dot) dot.classList.toggle('off', !this.online);
      const now = bar.querySelector('.mh-tv-now');
      if (now) {
        if (this.online) {
          const t = this.state.title || 'Idle';
          const pos = this.state.positionSec ? ` • ${fmtTime(this.state.positionSec)}` : '';
          const ep = this.state.mediaType === 'tv' && this.state.season ? ` • S${this.state.season}:E${this.state.episode}` : '';
          now.textContent = `${t}${ep}${pos}`;
        } else {
          now.textContent = 'TV offline';
        }
      }
      const sync = bar.querySelector('.mh-tv-sync');
      if (sync) sync.textContent = `Sync: ${Math.round(this.state.subtitleOffsetMs || 0)}ms`;
      const playBtn = bar.querySelector('[data-tv-action="toggle"]');
      if (playBtn) playBtn.textContent = this.state.isPlaying ? '⏸ Pause' : '▶ Play';
      for (const el of bar.querySelectorAll('button[data-tv-action]')) {
        const a = el.getAttribute('data-tv-action');
        if (a !== 'close') el.disabled = !this.online;
      }
    },

    open() {
      this._barVisible = true;
      const bar = document.getElementById('mhTvBar');
      if (bar) bar.classList.add('is-online');
    },

    ensureBar() {
      if (document.getElementById('mhTvBar')) return;
      const bar = document.createElement('div');
      bar.id = 'mhTvBar';
      bar.setAttribute('role', 'region');
      bar.setAttribute('aria-label', 'Google TV Streamer remote');
      bar.innerHTML = `
        <div class="mh-tv-head">
          <span class="mh-tv-dot off"></span>
          <span class="mh-tv-name">Google TV Streamer 4K</span>
          <span class="mh-tv-now">TV offline</span>
          <button class="mh-tv-close" data-tv-action="close" aria-label="Hide TV remote">✕</button>
        </div>
        <div class="mh-tv-controls">
          <button class="mh-tv-btn" data-tv-action="toggle">▶ Play</button>
          <button class="mh-tv-btn" data-tv-action="rewind">⏪ 10s</button>
          <button class="mh-tv-btn" data-tv-action="forward">10s ⏩</button>
          <button class="mh-tv-btn" data-tv-action="sub-minus" aria-label="Subtitle 100 milliseconds earlier">Sub −100ms</button>
          <button class="mh-tv-btn" data-tv-action="sub-plus" aria-label="Subtitle 100 milliseconds later">Sub +100ms</button>
          <span class="mh-tv-sync">Sync: 0ms</span>
        </div>
        <div class="mh-tv-search">
          <input type="text" data-tv-action="search" placeholder="Search on TV…" aria-label="Send a search query to the TV" />
          <button class="mh-tv-btn" data-tv-action="search-send">Send</button>
        </div>`;
      document.body.appendChild(bar);

      bar.addEventListener('click', (ev) => {
        const el = ev.target.closest('[data-tv-action]');
        if (!el) return;
        const a = el.getAttribute('data-tv-action');
        if (a === 'close') { this._barVisible = false; bar.classList.remove('is-online'); return; }
        const pos = Number(this.state.positionSec) || 0;
        if (a === 'toggle') this.command(this.state.isPlaying ? 'pause' : 'resume');
        else if (a === 'rewind') this.command('seek', { positionSec: Math.max(0, pos - 10) });
        else if (a === 'forward') this.command('seek', { positionSec: pos + 10 });
        else if (a === 'sub-minus') this.command('subtitleOffset', { deltaMs: -100 });
        else if (a === 'sub-plus') this.command('subtitleOffset', { deltaMs: 100 });
        else if (a === 'search-send') {
          const inp = bar.querySelector('input[data-tv-action="search"]');
          if (inp && inp.value.trim()) { this.command('search', { query: inp.value.trim() }); toast('📺 Sent search to TV', 'success'); }
        }
      });
      bar.addEventListener('keydown', (ev) => {
        if (ev.key === 'Enter' && ev.target.matches('input[data-tv-action="search"]')) {
          const v = ev.target.value.trim();
          if (v) { this.command('search', { query: v }); toast('📺 Sent search to TV', 'success'); }
        }
      });
      this._render();
    }
  };

  window.MHTV = TV;

  // ---------------------------------------------------------------------------
  // COMMAND PALETTE
  // ---------------------------------------------------------------------------
  const Palette = {
    el: null,
    input: null,
    results: null,
    items: [],
    index: 0,
    timer: null,
    _releaseFocus: null,
    _unlockScroll: null,

    build() {
      if (this.el) return;
      const wrap = document.createElement('div');
      wrap.id = 'mhPalette';
      wrap.setAttribute('role', 'dialog');
      wrap.setAttribute('aria-modal', 'true');
      wrap.setAttribute('aria-label', 'Command palette');
      wrap.innerHTML = `
        <div class="mh-palette-panel">
          <div class="mh-palette-input-row">
            <span aria-hidden="true">🔎</span>
            <input type="text" id="mhPaletteInput" placeholder="Search 1.5M titles, or run a command…" autocomplete="off" spellcheck="false" aria-label="Command palette search" />
            <span class="mh-palette-hint">Esc</span>
          </div>
          <div class="mh-palette-results" id="mhPaletteResults" role="listbox"></div>
        </div>`;
      document.body.appendChild(wrap);
      this.el = wrap;
      this.input = wrap.querySelector('#mhPaletteInput');
      this.results = wrap.querySelector('#mhPaletteResults');

      this.input.addEventListener('input', () => this.onInput());
      this.el.addEventListener('keydown', (ev) => this.onKey(ev));
      wrap.addEventListener('mousedown', (ev) => { if (ev.target === wrap) this.close(); });
      this.staticCommands();
    },

    staticCommands(query) {
      const cmds = [
        { ico: '🏠', title: 'Go to Home / Discovery', sub: 'Command', run: () => { window.location.href = '/'; } },
        { ico: '🔍', title: 'Open full search', sub: 'Command', run: () => { window.location.href = '/search.html' + (query ? `?q=${encodeURIComponent(query)}` : ''); } },
        { ico: '🍿', title: 'Watch Party', sub: 'Command', run: async () => {
            if (typeof window.startOrToggleWatchParty === 'function') {
              window.startOrToggleWatchParty();
              return;
            }
            const promptFn = window.MHUtil && typeof window.MHUtil.prompt === 'function'
              ? () => window.MHUtil.prompt('Enter a Watch Party room code (e.g. PARTY-ABC123) to join, or open any title to host one.', {
                  title: 'Join Watch Party',
                  confirmLabel: 'Join Party',
                  placeholder: 'PARTY-ABC123'
                })
              : () => Promise.resolve(window.prompt('Enter a Watch Party room code (e.g. PARTY-ABC123):'));
            const code = await promptFn();
            const trimmed = String(code || '').trim();
            if (!trimmed) return;
            window.location.href = `/watch.html?party=${encodeURIComponent(trimmed)}`;
          } },
        { ico: '👤', title: 'Switch profile', sub: 'Command', run: () => { const b = document.getElementById('profileNavBtn') || document.getElementById('profileChip') || document.getElementById('profileMenuBtn') || document.querySelector('[data-profile-menu]'); if (b) b.click(); else toast('Open the profile menu from the navbar.'); } },
        { ico: '🙈', title: 'Toggle “Hide Unreleased”', sub: 'Command', run: () => {
            const cb = document.getElementById('navTickUpcoming') || document.querySelector('input#hideUnreleased, [data-filter="unreleased"]');
            if (cb) {
              cb.click();
              toast(cb.checked ? 'Showing Unreleased titles' : 'Hid Unreleased titles', 'success');
            } else {
              toast('No release filter on this page.', 'warning');
            }
          } },
        { ico: '📺', title: 'Show TV Companion Remote', sub: 'Command', run: () => { if (!TV.available) { toast('TV remote needs the staging bridge (:3001).', 'warning'); return; } TV.open(); } }
      ];
      return cmds.filter((c) => !query || c.title.toLowerCase().includes(query.toLowerCase()));
    },

    open(seed) {
      this.build();
      if (this.isOpen()) return;
      this.el.classList.add('open');
      if (typeof window.mhRegisterOverlay === 'function') {
        window.mhRegisterOverlay('mhPalette', () => this.close());
      }
      if (window.MHUtil && typeof window.MHUtil.lockScroll === 'function') {
        this._unlockScroll = window.MHUtil.lockScroll();
      }
      if (window.MHUtil && typeof window.MHUtil.trapFocus === 'function') {
        this._releaseFocus = window.MHUtil.trapFocus(this.el, {
          initialFocus: this.input,
          onEscape: () => this.close()
        });
      }
      this.input.value = seed || '';
      this.onInput();
      try { this.input.focus(); this.input.select(); } catch (_e) { /* noop */ }
    },

    close() {
      if (!this.el || !this.el.classList.contains('open')) return;
      this.el.classList.remove('open');
      if (typeof window.mhUnregisterOverlay === 'function') {
        window.mhUnregisterOverlay('mhPalette');
      }
      if (typeof this._releaseFocus === 'function') {
        this._releaseFocus();
        this._releaseFocus = null;
      }
      if (typeof this._unlockScroll === 'function') {
        this._unlockScroll();
        this._unlockScroll = null;
      }
    },

    isOpen() { return Boolean(this.el && this.el.classList.contains('open')); },

    onKey(ev) {
      if (ev.key === 'Escape') {
        ev.preventDefault();
        ev.stopPropagation();
        if (typeof ev.stopImmediatePropagation === 'function') ev.stopImmediatePropagation();
        this.close();
        return;
      }
      if (ev.key === 'ArrowDown') { ev.preventDefault(); this.move(1); }
      else if (ev.key === 'ArrowUp') { ev.preventDefault(); this.move(-1); }
      else if (ev.key === 'Enter') { ev.preventDefault(); this.activate(); }
    },

    move(delta) {
      if (!this.items.length) return;
      this.index = (this.index + delta + this.items.length) % this.items.length;
      this.paint();
    },

    activate() {
      const item = this.items[this.index];
      if (!item) return;
      this.close();
      try { item.run(); } catch (err) { toast(err.message, 'error'); }
    },

    paint() {
      const rows = this.results.querySelectorAll('.mh-palette-item');
      rows.forEach((r, i) => r.setAttribute('aria-selected', i === this.index ? 'true' : 'false'));
      const active = rows[this.index];
      if (active && active.scrollIntoView) active.scrollIntoView({ block: 'nearest' });
    },

    render(commands, titles) {
      const parts = [];
      this.items = [];
      if (commands.length) {
        parts.push('<div class="mh-palette-section">Commands</div>');
        for (const c of commands) {
          const i = this.items.length;
          this.items.push(c);
          parts.push(`<div class="mh-palette-item" role="option" aria-selected="false" data-i="${i}">
            <span class="mh-palette-ico">${c.ico || '›'}</span>
            <span class="mh-palette-meta"><span class="mh-palette-title">${esc(c.title)}</span><span class="mh-palette-sub">${esc(c.sub || '')}</span></span>
          </div>`);
        }
      }
      if (titles.length) {
        parts.push('<div class="mh-palette-section">Titles</div>');
        for (const t of titles) {
          const i = this.items.length;
          const year = t.release_year || (t.release_date || '').slice(0, 4) || '';
          const type = (t.media_type || '').toUpperCase();
          this.items.push({
            run: () => {
              if (typeof window.openMediaModal === 'function') window.openMediaModal(t.media_type || 'movie', t.tmdb_id || t.id);
              else window.location.href = `/search.html?q=${encodeURIComponent(t.title || t.name || '')}`;
            }
          });
          const poster = t.poster_path ? `https://image.tmdb.org/t/p/w92${t.poster_path}` : '';
          parts.push(`<div class="mh-palette-item" role="option" aria-selected="false" data-i="${i}">
            ${poster ? `<img class="mh-palette-thumb" src="${esc(poster)}" alt="" loading="lazy" />` : '<span class="mh-palette-ico">🎬</span>'}
            <span class="mh-palette-meta"><span class="mh-palette-title">${esc(t.title || t.name || 'Untitled')}</span><span class="mh-palette-sub">${esc([type, year].filter(Boolean).join(' • '))}</span></span>
          </div>`);
        }
      }
      if (!parts.length) parts.push('<div class="mh-palette-section">No matches</div>');
      this.results.innerHTML = parts.join('');

      this.results.querySelectorAll('.mh-palette-item').forEach((row) => {
        row.addEventListener('click', () => { this.index = parseInt(row.getAttribute('data-i'), 10); this.activate(); });
        row.addEventListener('mouseenter', () => { this.index = parseInt(row.getAttribute('data-i'), 10); this.paint(); });
      });
      this.index = 0;
      this.paint();
    },

    onInput() {
      clearTimeout(this.timer);
      const q = (this.input.value || '').trim();
      const commands = this.staticCommands(q);
      if (q.length < 2) { this.render(commands, []); return; }
      this.timer = setTimeout(() => {
        api(`/api/search/smart?query=${encodeURIComponent(q)}&limit=8`)
          .then((data) => {
            const titles = (data && (data.results || [])) || [];
            if ((this.input.value || '').trim() !== q) return;
            this.render(this.staticCommands(q), titles.slice(0, 8));
          })
          .catch(() => this.render(this.staticCommands(q), []));
      }, 110);
    }
  };

  window.MHCommandPalette = Palette;

  function isBlockingGateActive() {
    const gate = document.getElementById('profileGate');
    if (gate && !gate.classList.contains('hidden')) return true;
    const auth = document.getElementById('authScreen');
    if (auth && !auth.classList.contains('hidden')) return true;
    return false;
  }

  function bindGlobalKeys() {
    document.addEventListener('keydown', (ev) => {
      if (isBlockingGateActive()) return;
      const tag = (ev.target && ev.target.tagName || '').toLowerCase();
      const typing = tag === 'input' || tag === 'textarea' || (ev.target && ev.target.isContentEditable);
      if ((ev.key === 'k' || ev.key === 'K') && (ev.metaKey || ev.ctrlKey)) {
        ev.preventDefault();
        Palette.isOpen() ? Palette.close() : Palette.open();
        return;
      }
      if (ev.key === '/' && !typing && !ev.metaKey && !ev.ctrlKey && !ev.altKey) {
        ev.preventDefault();
        Palette.open();
      }
    }, true);
  }

  // ---------------------------------------------------------------------------
  // PERSON FILMOGRAPHY DRAWER (in-modal, queries the 1.5M catalog)
  // ---------------------------------------------------------------------------
  const Filmography = {
    el: null,
    _seq: 0,
    _releaseFocus: null,
    _unlockScroll: null,

    build() {
      if (this.el) return;
      const wrap = document.createElement('div');
      wrap.id = 'mhFilmographyDrawer';
      wrap.className = 'hidden';
      wrap.setAttribute('role', 'dialog');
      wrap.setAttribute('aria-modal', 'true');
      wrap.setAttribute('aria-label', 'Person filmography');
      wrap.style.cssText = 'position:fixed;inset:0;z-index:10070;display:none;align-items:center;justify-content:center;padding:6vh 1.2rem 1.2rem;background:rgba(4,5,8,0.66);backdrop-filter:blur(7px);';
      wrap.innerHTML = `
        <div style="width:min(60rem,96vw);max-height:80vh;display:flex;flex-direction:column;overflow:hidden;border-radius:16px;background:linear-gradient(180deg,rgba(23,28,40,.99),rgba(15,18,25,.99));border:1px solid rgba(255,255,255,.12);box-shadow:0 40px 120px rgba(0,0,0,.8);color:#f8fafc;">
          <div style="display:flex;align-items:center;gap:.7rem;padding:.95rem 1.1rem;border-bottom:1px solid rgba(255,255,255,.08);">
            <span style="font-size:1.2rem;">🎬</span>
            <strong id="mhFilmTitle" style="font-size:1rem;">Filmography</strong>
            <span id="mhFilmCount" style="font-size:.72rem;color:#94a3b8;"></span>
            <button id="mhFilmClose" type="button" style="margin-left:auto;background:rgba(255,255,255,.08);border:1px solid rgba(255,255,255,.16);color:#fff;border-radius:8px;padding:.34rem .7rem;font-weight:700;cursor:pointer;">Close</button>
          </div>
          <div id="mhFilmGrid" style="overflow-y:auto;padding:1rem;display:grid;grid-template-columns:repeat(auto-fill,minmax(118px,1fr));gap:.85rem;"></div>
        </div>`;
      document.body.appendChild(wrap);
      this.el = wrap;
      wrap.addEventListener('click', (ev) => {
        if (ev.target === wrap) this.close();
        const card = ev.target.closest('[data-film-item]');
        if (card) {
          this.close();
          if (typeof window.openMediaModal === 'function') {
            window.openMediaModal(card.getAttribute('data-media'), card.getAttribute('data-id'));
          }
        }
      });
      wrap.querySelector('#mhFilmClose').addEventListener('click', () => this.close());
    },

    open(personId, personName) {
      if (!personId) return false;
      this.build();
      const seq = ++this._seq;
      const wasHidden = this.el.classList.contains('hidden');
      const grid = this.el.querySelector('#mhFilmGrid');
      this.el.querySelector('#mhFilmTitle').textContent = personName || 'Filmography';
      this.el.querySelector('#mhFilmCount').textContent = 'Loading…';
      grid.innerHTML = '<div class="mh-skeleton" style="height:180px;"></div>'.repeat(6);
      this.el.style.display = 'flex';
      this.el.classList.remove('hidden');
      if (typeof window.mhRegisterOverlay === 'function') window.mhRegisterOverlay('mhFilmography', () => this.close());
      if (wasHidden && window.MHUtil && typeof window.MHUtil.lockScroll === 'function') {
        this._unlockScroll = window.MHUtil.lockScroll();
      }
      if (typeof this._releaseFocus === 'function') {
        this._releaseFocus({ restore: false });
        this._releaseFocus = null;
      }
      if (window.MHUtil && typeof window.MHUtil.trapFocus === 'function') {
        this._releaseFocus = window.MHUtil.trapFocus(this.el, {
          initialFocus: this.el.querySelector('#mhFilmClose'),
          onEscape: () => this.close()
        });
      }

      const done = () => {
        this._seq++;
        this.el.style.display = 'none';
        this.el.classList.add('hidden');
        if (typeof window.mhUnregisterOverlay === 'function') window.mhUnregisterOverlay('mhFilmography');
        if (typeof this._releaseFocus === 'function') {
          this._releaseFocus();
          this._releaseFocus = null;
        }
        if (typeof this._unlockScroll === 'function') {
          this._unlockScroll();
          this._unlockScroll = null;
        }
      };
      this._close = done;

      api(`/api/search/smart?personId=${encodeURIComponent(personId)}${personName ? `&query=${encodeURIComponent(personName)}` : ''}`)
        .then((data) => {
          if (seq !== this._seq) return;
          const results = (data && data.results) || [];
          this.el.querySelector('#mhFilmCount').textContent = `${results.length} titles`;
          if (!results.length) { grid.innerHTML = '<p style="color:#94a3b8;">No titles found.</p>'; return; }
          grid.innerHTML = results.slice(0, 120).map((t) => {
            const poster = t.poster_path ? `https://image.tmdb.org/t/p/w185${t.poster_path}` : '';
            const year = t.release_year || (t.release_date || '').slice(0, 4) || '';
            const name = esc(t.title || t.name || 'Untitled');
            return `<button type="button" data-film-item data-id="${esc(t.tmdb_id || t.id)}" data-media="${esc(t.media_type || 'movie')}" style="text-align:left;background:transparent;border:none;padding:0;cursor:pointer;color:inherit;">
              ${poster ? `<img src="${esc(poster)}" alt="" loading="lazy" style="width:100%;aspect-ratio:2/3;object-fit:cover;border-radius:9px;border:1px solid rgba(255,255,255,.08);" />` : '<div class="mh-skeleton" style="width:100%;aspect-ratio:2/3;"></div>'}
              <span style="display:block;margin-top:.4rem;font-size:.8rem;font-weight:700;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">${name}</span>
              <span style="font-size:.7rem;color:#94a3b8;">${esc(year || (t.media_type || '').toUpperCase())}</span>
            </button>`;
          }).join('');
        })
        .catch((err) => {
          if (seq !== this._seq) return;
          grid.innerHTML = `<p style="color:#fca5a5;">Failed: ${esc(err.message)}</p>`;
        });
      return true;
    },

    close() {
      if (this._close) this._close();
    }
  };

  window.MHWebV2_Filmography = Filmography;

  // ---------------------------------------------------------------------------
  // Boot
  // ---------------------------------------------------------------------------
  function boot() {
    bindGlobalKeys();
    patchModal();
    patchWatchPlayer();

    // Only mount the live TV surfaces once the bridge is confirmed present.
    TV.probe().then((available) => {
      if (available) document.documentElement.classList.add('mh-tv-bridge');
      if (available && !/watch\.html/.test(window.location.pathname)) {
        TV.ensureBar();
      }
      if (available) {
        TV.refresh().then(() => TV.subscribe()).catch(() => {});
      }
      TV._syncModalButton();
    });

    // Re-sync the modal button whenever the release-status pill is injected.
    document.addEventListener('click', (ev) => {
      const btn = ev.target.closest && ev.target.closest('.mh-play-on-tv-btn');
      if (btn) {
        ev.preventDefault();
        if (!TV.available) { toast('📺 “Play on Google TV” needs the staging bridge (:3001).', 'warning'); return; }
        if (typeof window.MHTV.playOnTvFromModal === 'function') window.MHTV.playOnTvFromModal();
      }
    }, true);
  }

  // Enable the modal Play-on-TV button after the async modal render resolves.
  function patchModal() {
    if (typeof window.openMediaModal !== 'function' || window.openMediaModal.__mhPatched) return;
    const orig = window.openMediaModal;
    const wrapped = async function () {
      const r = await orig.apply(this, arguments);
      setTimeout(() => TV._syncModalButton(), 80);
      setTimeout(() => TV._syncModalButton(), 450);
      return r;
    };
    wrapped.__mhPatched = true;
    window.openMediaModal = wrapped;
  }

  // Watch page: expose a "Handoff to Google TV" button.
  function patchWatchPlayer() {
    if (!/watch\.html/.test(window.location.pathname)) return;
    const addHandoff = () => {
      if (document.getElementById('mhHandoffTvBtn')) return true;
      if (!TV.probeDone) return false;      // wait for bridge detection
      if (!TV.available) return true;       // production / no bridge → no button
      const bar = document.querySelector('#bottomControls, .player-bottom-controls, .control-bar, .player-controls, #controlsBar, .bottom-controls');
      if (!bar) return false;
      const btn = document.createElement('button');
      btn.id = 'mhHandoffTvBtn';
      btn.type = 'button';
      // No .mh-play-on-tv-btn: that capture-phase class belongs to the modal
      // button and would fire playOnTvFromModal() as well (double command).
      btn.className = 'mh-tv-btn';
      btn.textContent = '📺 Handoff to Google TV';
      btn.style.margin = '0.4rem 0 0 0';
      btn.addEventListener('click', () => {
        // The watch page's live session & <video> are the source of truth.
        const payload = TV.buildPayloadFromWatchSession() || TV.buildPayloadFromModal();
        if (!payload || !payload.tmdbId) {
          toast('Stream is still loading — try again in a moment.', 'warning');
          return;
        }
        const video = document.getElementById('mhVideo');
        const liveEff = typeof window.getEffectiveCurrentTime === 'function' ? Number(window.getEffectiveCurrentTime()) : 0;
        const liveVid = video && Number.isFinite(video.currentTime) ? video.currentTime : 0;
        const positionSec = Math.floor(liveEff || liveVid || payload.positionSec || 0);
        TV.handoff(Object.assign({}, payload, { positionSec }));
      });
      bar.appendChild(btn);
      return true;
    };
    let tries = 0;
    const iv = setInterval(() => { if (addHandoff() || ++tries > 40) clearInterval(iv); }, 500);
  }

  function ready() {
    try { boot(); } catch (err) { try { console.warn('[web-v2]', err); } catch (_e) { /* noop */ } }
  }

  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', ready);
  else ready();

  window.MHWebV2 = {
    version: '2.0.0',
    palette: Palette,
    tv: TV,
    filmography: Filmography,
    openFilmography: (personId, personName) => Filmography.open(personId, personName)
  };
})();
