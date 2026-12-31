'use strict';

(function initMediaHubViews() {
  const $ = (id) => document.getElementById(id);

  let ctx = null;
  let currentDetail = null;
  let currentDetailEnriched = null;
  let watchlistSet = new Set();
  let cinemaSearchTimer = null;
  let tvQueueSearchTimer = null;
  let tvVolume = 50;
  let tvMuted = false;

  function esc(str) {
    return String(str == null ? '' : str)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');
  }

  function resolvePosterUrl(item) {
    const raw = item && (item.posterUrl || item.poster_path || item.poster || item.backdropUrl || '');
    if (!raw) return '';
    if (/^https?:\/\//i.test(raw)) return raw;
    if (raw.startsWith('/')) {
      const base = ctx ? ctx.getActiveServerUrl() : '';
      return base ? `${base}${raw}` : raw;
    }
    return raw;
  }

  function renderPosterCard(item) {
    const tmdbId = item.tmdbId || item.tmdb_id || item.id;
    const mediaType = item.mediaType || item.media_type || item.type || 'movie';
    const title = item.title || item.name || `TMDB #${tmdbId}`;
    const year = item.year || (item.releaseDate && String(item.releaseDate).slice(0, 4)) || '';
    const poster = resolvePosterUrl(item);
    const imgTag = poster
      ? `<img class="poster-img" src="${esc(poster)}" alt="${esc(title)}" loading="lazy" />`
      : `<div class="poster-img"></div>`;
    return `
      <button type="button" class="poster-card" data-open-detail="1" data-tmdb-id="${esc(tmdbId)}" data-media-type="${esc(mediaType)}" data-title="${esc(title)}">
        ${imgTag}
        <div class="poster-meta">
          <span class="poster-title">${esc(title)}</span>
          <span class="poster-sub">${esc(mediaType === 'tv' ? 'TV' : 'Movie')}${year ? ` · ${esc(year)}` : ''}</span>
        </div>
      </button>
    `;
  }

  function setCinemaTab(tabName) {
    document.querySelectorAll('[data-cinema-tab]').forEach((btn) => {
      btn.classList.toggle('active', btn.getAttribute('data-cinema-tab') === tabName);
    });
    const map = {
      home: 'cinemaTabHome',
      search: 'cinemaTabSearch',
      browse: 'cinemaTabBrowse',
      mylist: 'cinemaTabMylist'
    };
    Object.keys(map).forEach((key) => {
      const el = $(map[key]);
      if (el) el.classList.toggle('hidden', key !== tabName);
    });
    if (tabName === 'browse') loadBrowseCatalog();
    if (tabName === 'mylist') loadWatchlist();
  }

  async function loadCinemaHome() {
    const wrap = $('cinemaRowsContainer');
    if (!wrap || !ctx) return;
    wrap.innerHTML = '<p class="muted">Loading discovery rows…</p>';
    const res = await ctx.apiRequest({ path: '/api/discovery/rows' });
    if (res.status === 401 || res.status === 403) {
      wrap.innerHTML = '<p class="muted">Sign in to browse your MediaHub library.</p>';
      ctx.promptSignIn();
      return;
    }
    if (!res.ok) {
      wrap.innerHTML = `<p class="muted">Could not load discovery rows (${esc(res.error || 'offline')}).</p>`;
      return;
    }
    const rows = Array.isArray(res.data)
      ? res.data
      : (Array.isArray(res.data && res.data.rows) ? res.data.rows : []);
    if (!rows.length) {
      wrap.innerHTML = '<p class="muted">No discovery rows available yet.</p>';
      return;
    }
    wrap.innerHTML = rows.map((row) => {
      const items = Array.isArray(row.items) ? row.items : [];
      if (!items.length) return '';
      return `
        <div>
          <div class="cinema-row-head">
            <h3>${esc(row.title || row.label || 'Featured')}</h3>
            <span class="badge">${items.length}</span>
          </div>
          <div class="poster-strip">
            ${items.slice(0, 20).map(renderPosterCard).join('')}
          </div>
        </div>
      `;
    }).join('') || '<p class="muted">No titles found.</p>';
  }

  async function runCinemaSearch(query) {
    const status = $('cinemaSearchStatus');
    const grid = $('cinemaSearchGrid');
    if (!grid || !ctx) return;
    const q = String(query || '').trim();
    if (!q) {
      if (status) status.textContent = 'Type a title to search across your catalog.';
      grid.innerHTML = '';
      return;
    }
    if (status) status.textContent = `Searching "${q}"…`;
    const res = await ctx.apiRequest({ path: `/api/search/smart?query=${encodeURIComponent(q)}` });
    if (!res.ok) {
      if (status) status.textContent = res.status === 401 ? 'Sign in to search.' : `Search failed (${res.error || 'error'}).`;
      return;
    }
    const items = Array.isArray(res.data)
      ? res.data
      : (Array.isArray(res.data && res.data.results) ? res.data.results : (Array.isArray(res.data && res.data.items) ? res.data.items : []));
    if (status) status.textContent = `${items.length} result${items.length === 1 ? '' : 's'} for "${q}"`;
    grid.innerHTML = items.length ? items.map(renderPosterCard).join('') : '<p class="muted">No matching titles found.</p>';
  }

  async function loadBrowseCatalog() {
    const grid = $('cinemaBrowseGrid');
    if (!grid || !ctx) return;
    const type = $('browseTypeSelect') ? $('browseTypeSelect').value : 'all';
    const sort = $('browseSortSelect') ? $('browseSortSelect').value : 'popular';
    grid.innerHTML = '<p class="muted">Loading catalog…</p>';
    const params = new URLSearchParams({ sort, limit: '36' });
    if (type !== 'all') params.set('type', type);
    const res = await ctx.apiRequest({ path: `/api/catalog/query?${params.toString()}` });
    if (!res.ok) {
      grid.innerHTML = `<p class="muted">Catalog unavailable (${esc(res.error || 'error')}).</p>`;
      return;
    }
    const items = Array.isArray(res.data)
      ? res.data
      : (Array.isArray(res.data && res.data.items) ? res.data.items : (Array.isArray(res.data && res.data.results) ? res.data.results : []));
    grid.innerHTML = items.length ? items.map(renderPosterCard).join('') : '<p class="muted">No titles in this filter.</p>';
  }

  async function loadWatchlist() {
    const grid = $('cinemaWatchlistGrid');
    if (!grid || !ctx) return;
    const res = await ctx.apiRequest({ path: '/api/watchlist' });
    if (!res.ok) {
      grid.innerHTML = res.status === 401 ? '<p class="muted">Sign in to view My List.</p>' : '<p class="muted">Watchlist unavailable.</p>';
      return;
    }
    const items = Array.isArray(res.data)
      ? res.data
      : (Array.isArray(res.data && res.data.items) ? res.data.items : (Array.isArray(res.data && res.data.watchlist) ? res.data.watchlist : []));
    watchlistSet = new Set(items.map((i) => String(i.tmdbId || i.tmdb_id || i.id)));
    grid.innerHTML = items.length ? items.map(renderPosterCard).join('') : '<p class="muted">Your list is empty.</p>';
  }

  async function resolveAndPlayItem(item) {
    if (!ctx || !item) return;
    let infoHash = item.infoHash || item.info_hash || '';
    if (!infoHash) {
      const type = item.mediaType || 'movie';
      const qs = item.season && item.episode ? `?season=${item.season}&episode=${item.episode}` : '';
      const res = await ctx.apiRequest({ path: `/api/progress/resolve/${encodeURIComponent(type)}/${encodeURIComponent(item.tmdbId)}${qs}` });
      if (res.ok && res.data) {
        infoHash = res.data.infoHash || res.data.info_hash || (res.data.stream && res.data.stream.infoHash) || '';
        if (res.data.positionSec && !item.startSec) item.startSec = res.data.positionSec;
      }
    }
    if (!infoHash) {
      const fb = $('detailFeedback');
      if (fb) fb.textContent = 'No playable stream found for this title yet.';
      return;
    }
    closeDetailModal();
    window.MediaHubPlayer.open(item, infoHash);
  }

  function closeDetailModal() {
    const modal = $('detailModal');
    if (modal) modal.classList.add('hidden');
  }

  function renderDetailEpisodes(seasons) {
    const wrap = $('detailEpisodesWrap');
    const sel = $('detailSeasonSelect');
    const list = $('detailEpisodesList');
    if (!wrap || !sel || !list) return;
    if (!Array.isArray(seasons) || !seasons.length) {
      wrap.classList.add('hidden');
      return;
    }
    wrap.classList.remove('hidden');
    sel.innerHTML = seasons.map((s, idx) => `<option value="${idx}">Season ${esc(s.seasonNumber || s.season_number || (idx + 1))}</option>`).join('');
    const renderSeason = (idx) => {
      const season = seasons[idx] || seasons[0];
      const eps = Array.isArray(season && season.episodes) ? season.episodes : [];
      const sNum = season.seasonNumber || season.season_number || 1;
      list.innerHTML = eps.map((ep) => {
        const eNum = ep.episodeNumber || ep.episode_number || 1;
        return `
          <div class="channel-row">
            <div class="channel-meta">
              <span class="channel-title">E${esc(eNum)} · ${esc(ep.title || ep.name || `Episode ${eNum}`)}</span>
            </div>
            <button type="button" class="btn btn-primary btn-sm" data-play-episode="1" data-season="${esc(sNum)}" data-episode="${esc(eNum)}" data-info-hash="${esc(ep.infoHash || '')}">▶ Play</button>
          </div>
        `;
      }).join('') || '<p class="muted">No episodes available.</p>';
    };
    sel.onchange = () => renderSeason(Number(sel.value) || 0);
    renderSeason(0);
  }

  async function openDetailModal({ tmdbId, mediaType, title }) {
    if (!ctx || !tmdbId) return;
    currentDetail = { tmdbId: Number(tmdbId), mediaType: mediaType || 'movie', title: title || `TMDB #${tmdbId}` };
    currentDetailEnriched = null;

    $('detailTitle').textContent = currentDetail.title;
    $('detailMeta').textContent = 'Loading details…';
    $('detailOverview').textContent = '';
    $('detailFeedback').textContent = '';
    $('detailPoster').classList.add('hidden');
    $('detailEpisodesWrap').classList.add('hidden');
    const inList = watchlistSet.has(String(currentDetail.tmdbId));
    $('detailWatchlistBtn').textContent = inList ? '✓ In My List' : '+ My List';
    $('detailModal').classList.remove('hidden');

    const res = await ctx.apiRequest({ path: `/api/media/${encodeURIComponent(currentDetail.mediaType)}/${encodeURIComponent(currentDetail.tmdbId)}/enriched` });
    if (!res.ok || !res.data) {
      $('detailMeta').textContent = res.error || 'Details unavailable';
      return;
    }
    const d = res.data;
    currentDetailEnriched = d;
    currentDetail.title = d.title || d.name || currentDetail.title;
    currentDetail.infoHash = d.infoHash || d.info_hash || (d.localFile && d.localFile.infoHash) || '';
    $('detailTitle').textContent = currentDetail.title;
    const metaParts = [
      currentDetail.mediaType === 'tv' ? 'TV Series' : 'Movie',
      d.year || (d.releaseDate && String(d.releaseDate).slice(0, 4)),
      d.rating ? `★ ${Number(d.rating).toFixed(1)}` : null
    ].filter(Boolean);
    $('detailMeta').textContent = metaParts.join(' · ');
    $('detailOverview').textContent = d.overview || 'No synopsis available.';
    const poster = resolvePosterUrl(d);
    if (poster) {
      $('detailPoster').src = poster;
      $('detailPoster').classList.remove('hidden');
    }
    if (Array.isArray(d.seasons) && d.seasons.length) {
      renderDetailEpisodes(d.seasons);
    }
  }

  /* ================= NATIVE TV REMOTE & SHARED QUEUE ================= */
  async function loadTvDevicesAndQueue() {
    if (!ctx) return;
    const sel = $('tvDeviceSelect');
    const devRes = await ctx.apiRequest({ path: '/api/tv/control/devices' });
    if (sel && devRes.ok) {
      const devices = Array.isArray(devRes.data)
        ? devRes.data
        : (Array.isArray(devRes.data && devRes.data.devices) ? devRes.data.devices : []);
      const prev = sel.value || 'all';
      sel.innerHTML = '<option value="all">All Online TVs</option>' + devices.map((d) => {
        const id = d.deviceId || d.id;
        const name = d.name || d.deviceName || id;
        return `<option value="${esc(id)}">${esc(name)}${d.online ? ' (Online)' : ''}</option>`;
      }).join('');
      if ([...sel.options].some((o) => o.value === prev)) sel.value = prev;
    }
    await refreshTvStudioQueue();
  }

  async function sendTvCommand(payload, feedbackLabel) {
    if (!ctx) return;
    const target = ($('tvDeviceSelect') && $('tvDeviceSelect').value) || 'all';
    const fb = $('tvRemoteFeedback');
    const res = await ctx.apiRequest({
      method: 'POST',
      path: `/api/tv/control/devices/${encodeURIComponent(target)}/command`,
      body: payload
    });
    if (fb) {
      fb.textContent = res.ok ? `Sent ${feedbackLabel}` : (res.error || 'Command failed');
    }
    return res;
  }

  async function refreshTvStudioQueue() {
    const list = $('tvStudioQueueList');
    if (!list || !ctx) return;
    const res = await ctx.apiRequest({ path: '/api/tv/control/queue' });
    if (!res.ok) {
      list.innerHTML = res.status === 401 || res.status === 403
        ? '<p class="muted">Sign in as admin to manage Shared TV Queue.</p>'
        : '<p class="muted">Shared TV Queue unavailable.</p>';
      return;
    }
    const items = Array.isArray(res.data)
      ? res.data
      : (Array.isArray(res.data && res.data.queue) ? res.data.queue : []);
    if (!items.length) {
      list.innerHTML = '<p class="muted">No titles queued.</p>';
      return;
    }
    list.innerHTML = items.map((item, idx) => `
      <div class="queue-row">
        <div class="queue-row-main">
          <span class="queue-index">#${idx + 1}</span>
          <span class="queue-title">${esc(item.title || `TMDB #${item.tmdbId}`)}</span>
        </div>
        <div class="channel-actions">
          <span class="badge badge-blue">${esc(item.mediaType === 'tv' ? 'TV' : 'Movie')}</span>
          <button type="button" class="btn btn-ghost btn-sm" data-remove-queue="${esc(item.id)}">×</button>
        </div>
      </div>
    `).join('');
  }

  async function searchForTvQueue(query) {
    const wrap = $('tvQueueSearchResults');
    if (!wrap || !ctx) return;
    const q = String(query || '').trim();
    if (!q) {
      wrap.innerHTML = '';
      return;
    }
    const res = await ctx.apiRequest({ path: `/api/search/smart?query=${encodeURIComponent(q)}` });
    if (!res.ok) return;
    const items = (Array.isArray(res.data) ? res.data : (res.data && (res.data.results || res.data.items)) || []).slice(0, 5);
    wrap.innerHTML = items.map((item) => {
      const tmdbId = item.tmdbId || item.tmdb_id || item.id;
      const mediaType = item.mediaType || item.media_type || 'movie';
      const title = item.title || item.name || `TMDB #${tmdbId}`;
      return `
        <div class="channel-row">
          <div class="channel-meta">
            <span class="channel-title">${esc(title)}</span>
            <span class="channel-sub">${esc(mediaType === 'tv' ? 'TV' : 'Movie')}</span>
          </div>
          <div class="channel-actions">
            <button type="button" class="btn btn-sm" data-tv-add-queue="1" data-tmdb-id="${esc(tmdbId)}" data-media-type="${esc(mediaType)}" data-title="${esc(title)}">+ Queue</button>
            <button type="button" class="btn btn-primary btn-sm" data-tv-cast-now="1" data-tmdb-id="${esc(tmdbId)}" data-media-type="${esc(mediaType)}" data-title="${esc(title)}">▶ Play</button>
          </div>
        </div>
      `;
    }).join('');
  }

  /* ================= NATIVE OPS INBOX ================= */
  async function loadOpsInbox() {
    if (!ctx) return;
    const notesEl = $('inboxNotesList');
    const needsEl = $('inboxNeedsList');
    const questionsEl = $('inboxQuestionsList');
    const updatesEl = $('inboxUpdatesList');
    const openBadge = $('inboxOpenBadge');
    const res = await ctx.apiRequest({ path: '/api/inbox' });
    if (!res.ok || !res.data) {
      if (openBadge) openBadge.textContent = res.status === 401 || res.status === 403 ? 'Admin Only' : 'Offline';
      if (updatesEl) updatesEl.innerHTML = '<p class="muted">Sign in as admin to view Ops Inbox.</p>';
      return;
    }
    const data = res.data;
    const summary = data.summary || {};
    const openCount = (Number(summary.openNeeds) || 0) + (Number(summary.unansweredQuestions) || 0);
    if (openBadge) {
      openBadge.textContent = openCount > 0 ? `${openCount} open` : 'All caught up ✓';
      openBadge.className = openCount > 0 ? 'badge badge-red' : 'badge badge-ok';
    }

    const notes = Array.isArray(data.notes) ? data.notes : [];
    notesEl.innerHTML = notes.map((n) => `
      <div class="channel-row">
        <div class="channel-meta">
          <span class="channel-title">${esc(n.text)}</span>
          <span class="channel-sub">${n.seenBySwarm ? 'Seen by Swarm ✓' : 'Pending'}</span>
        </div>
        <button type="button" class="btn btn-ghost btn-sm" data-inbox-del-note="${esc(n.id)}">×</button>
      </div>
    `).join('');

    const needs = Array.isArray(data.needs) ? data.needs : [];
    needsEl.innerHTML = needs.map((n) => `
      <div class="channel-row">
        <div class="channel-meta">
          <span class="channel-title">${esc(n.title)}</span>
          <span class="channel-sub">${esc(n.detail || '')}</span>
        </div>
        ${n.done
          ? '<span class="badge badge-ok">Done ✓</span>'
          : `<button type="button" class="btn btn-blue btn-sm" data-inbox-need-done="${esc(n.id)}">Mark Done ✓</button>`}
      </div>
    `).join('') || '<p class="muted">No open needs.</p>';

    const questions = Array.isArray(data.questions) ? data.questions : [];
    questionsEl.innerHTML = questions.map((q) => {
      const chips = Array.isArray(q.options) ? q.options.map((opt) =>
        `<button type="button" class="btn btn-ghost btn-sm" data-inbox-quick-reply="${esc(q.id)}" data-reply-val="${esc(opt)}">${esc(opt)}</button>`
      ).join('') : '';
      return `
        <div class="channel-row" style="flex-direction:column;align-items:stretch;">
          <div class="channel-meta">
            <span class="channel-title">${esc(q.prompt)}</span>
            ${q.reply ? `<span class="badge badge-ok" style="align-self:flex-start;margin-top:0.25rem;">Replied: ${esc(q.reply)}</span>` : ''}
          </div>
          ${q.reply ? '' : `
            <div class="inbox-chip-row">${chips}</div>
            <div class="inbox-reply-row">
              <input type="text" class="input input-sm" style="flex:1;" data-inbox-reply-input="${esc(q.id)}" placeholder="Or type a custom reply…" />
              <button type="button" class="btn btn-primary btn-sm" data-inbox-reply-send="${esc(q.id)}">Send</button>
            </div>
          `}
        </div>
      `;
    }).join('');

    const updates = Array.isArray(data.updates) ? data.updates : [];
    updatesEl.innerHTML = updates.map((u) => `
      <div class="channel-row">
        <div class="channel-meta">
          <span class="channel-title">${esc(u.version || 'Update')} — ${esc(u.summary || '')}</span>
          <span class="channel-sub">${esc(u.rollbackCmd || '')}</span>
        </div>
        ${u.rollbackCmd ? `<button type="button" class="btn btn-ghost btn-sm" data-copy-rollback="${esc(u.rollbackCmd)}">Copy Rollback</button>` : ''}
      </div>
    `).join('') || '<p class="muted">No updates logged yet.</p>';
  }

  function init(appCtx) {
    ctx = appCtx;

    document.querySelectorAll('[data-cinema-tab]').forEach((btn) => {
      btn.addEventListener('click', () => setCinemaTab(btn.getAttribute('data-cinema-tab')));
    });
    $('cinemaSearchInput').addEventListener('input', (e) => {
      setCinemaTab('search');
      clearTimeout(cinemaSearchTimer);
      cinemaSearchTimer = setTimeout(() => runCinemaSearch(e.target.value), 260);
    });
    $('browseReloadBtn').addEventListener('click', loadBrowseCatalog);

    $('view-cinema').addEventListener('click', (e) => {
      const card = e.target && e.target.closest ? e.target.closest('[data-open-detail]') : null;
      if (!card) return;
      openDetailModal({
        tmdbId: card.getAttribute('data-tmdb-id'),
        mediaType: card.getAttribute('data-media-type'),
        title: card.getAttribute('data-title')
      });
    });

    $('closeDetailBtn').addEventListener('click', closeDetailModal);
    $('detailModal').addEventListener('click', (e) => {
      if (e.target === $('detailModal')) closeDetailModal();
    });
    $('detailPlayBtn').addEventListener('click', () => {
      if (currentDetail) resolveAndPlayItem(currentDetail);
    });
    $('detailEpisodesList').addEventListener('click', (e) => {
      const btn = e.target && e.target.closest ? e.target.closest('[data-play-episode]') : null;
      if (!btn || !currentDetail) return;
      resolveAndPlayItem({
        ...currentDetail,
        season: Number(btn.getAttribute('data-season')),
        episode: Number(btn.getAttribute('data-episode')),
        infoHash: btn.getAttribute('data-info-hash') || ''
      });
    });
    $('detailWatchlistBtn').addEventListener('click', async () => {
      if (!currentDetail) return;
      const inList = watchlistSet.has(String(currentDetail.tmdbId));
      const res = inList
        ? await ctx.apiRequest({ method: 'DELETE', path: `/api/watchlist/${encodeURIComponent(currentDetail.tmdbId)}` })
        : await ctx.apiRequest({
          method: 'POST',
          path: '/api/watchlist',
          body: { tmdbId: currentDetail.tmdbId, mediaType: currentDetail.mediaType, title: currentDetail.title }
        });
      if (res.ok) {
        if (inList) watchlistSet.delete(String(currentDetail.tmdbId));
        else watchlistSet.add(String(currentDetail.tmdbId));
        $('detailWatchlistBtn').textContent = !inList ? '✓ In My List' : '+ My List';
        $('detailFeedback').textContent = !inList ? 'Added to My List.' : 'Removed from My List.';
      } else {
        $('detailFeedback').textContent = res.error || 'Could not update My List.';
      }
    });
    $('detailQueueBtn').addEventListener('click', async () => {
      if (!currentDetail) return;
      const res = await ctx.apiRequest({
        method: 'POST',
        path: '/api/tv/control/queue',
        body: { tmdbId: currentDetail.tmdbId, mediaType: currentDetail.mediaType, title: currentDetail.title }
      });
      $('detailFeedback').textContent = res.ok ? 'Added to Shared TV Queue.' : (res.error || 'Queue failed.');
      if (res.ok && ctx.onQueueChanged) ctx.onQueueChanged();
    });
    $('detailCastBtn').addEventListener('click', async () => {
      if (!currentDetail) return;
      const res = await ctx.apiRequest({
        method: 'POST',
        path: '/api/tv/control/devices/all/command',
        body: { command: 'play', tmdbId: currentDetail.tmdbId, mediaType: currentDetail.mediaType, title: currentDetail.title }
      });
      $('detailFeedback').textContent = res.ok ? 'Playing on TV.' : (res.error || 'Cast failed.');
    });

    /* TV Remote listeners */
    document.querySelectorAll('[data-tv-dpad]').forEach((btn) => {
      btn.addEventListener('click', () => {
        const key = btn.getAttribute('data-tv-dpad');
        sendTvCommand({ command: 'dpad', key }, `D-Pad ${key}`);
      });
    });
    $('tvTogglePlayBtn').addEventListener('click', () => sendTvCommand({ command: 'toggle' }, 'Play/Pause'));
    $('tvVolDownBtn').addEventListener('click', () => {
      tvVolume = Math.max(0, tvVolume - 10);
      sendTvCommand({ command: 'setVolume', volume: tvVolume }, `Volume ${tvVolume}%`);
    });
    $('tvVolUpBtn').addEventListener('click', () => {
      tvVolume = Math.min(100, tvVolume + 10);
      sendTvCommand({ command: 'setVolume', volume: tvVolume }, `Volume ${tvVolume}%`);
    });
    $('tvMuteBtn').addEventListener('click', () => {
      tvMuted = !tvMuted;
      sendTvCommand({ command: 'mute', muted: tvMuted }, tvMuted ? 'Mute' : 'Unmute');
    });
    $('tvPerfHudBtn').addEventListener('click', () => sendTvCommand({ command: 'togglePerfHud' }, 'Perf HUD'));
    $('tvClearCacheBtn').addEventListener('click', () => sendTvCommand({ command: 'clearImageCache' }, 'Clear TV Cache'));
    $('tvPlayNextBtn').addEventListener('click', async () => {
      await sendTvCommand({ command: 'playNextQueued' }, 'Play Next');
      await refreshTvStudioQueue();
      if (ctx.onQueueChanged) ctx.onQueueChanged();
    });
    $('tvClearQueueBtn').addEventListener('click', async () => {
      await ctx.apiRequest({ method: 'DELETE', path: '/api/tv/control/queue' });
      await refreshTvStudioQueue();
      if (ctx.onQueueChanged) ctx.onQueueChanged();
    });
    $('tvQueueSearchInput').addEventListener('input', (e) => {
      clearTimeout(tvQueueSearchTimer);
      tvQueueSearchTimer = setTimeout(() => searchForTvQueue(e.target.value), 260);
    });
    $('tvQueueSearchResults').addEventListener('click', async (e) => {
      const addBtn = e.target && e.target.closest ? e.target.closest('[data-tv-add-queue]') : null;
      const castBtn = e.target && e.target.closest ? e.target.closest('[data-tv-cast-now]') : null;
      const target = addBtn || castBtn;
      if (!target) return;
      const body = {
        tmdbId: Number(target.getAttribute('data-tmdb-id')),
        mediaType: target.getAttribute('data-media-type') || 'movie',
        title: target.getAttribute('data-title') || ''
      };
      if (addBtn) {
        await ctx.apiRequest({ method: 'POST', path: '/api/tv/control/queue', body });
        await refreshTvStudioQueue();
        if (ctx.onQueueChanged) ctx.onQueueChanged();
      } else {
        await sendTvCommand({ command: 'play', ...body }, `Play ${body.title}`);
      }
    });
    $('tvStudioQueueList').addEventListener('click', async (e) => {
      const rem = e.target && e.target.closest ? e.target.closest('[data-remove-queue]') : null;
      if (!rem) return;
      await ctx.apiRequest({ method: 'DELETE', path: `/api/tv/control/queue/${encodeURIComponent(rem.getAttribute('data-remove-queue'))}` });
      await refreshTvStudioQueue();
      if (ctx.onQueueChanged) ctx.onQueueChanged();
    });

    /* Ops Inbox listeners */
    $('inboxRefreshBtn').addEventListener('click', loadOpsInbox);
    $('inboxNoteForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      const input = $('inboxNoteInput');
      const text = input.value.trim();
      if (!text) return;
      const res = await ctx.apiRequest({ method: 'POST', path: '/api/inbox/notes', body: { text } });
      if (res.ok) {
        input.value = '';
        await loadOpsInbox();
        if (ctx.onInboxChanged) ctx.onInboxChanged();
      }
    });
    $('view-inbox').addEventListener('click', async (e) => {
      const delNote = e.target.closest('[data-inbox-del-note]');
      if (delNote) {
        await ctx.apiRequest({ method: 'DELETE', path: `/api/inbox/notes/${encodeURIComponent(delNote.getAttribute('data-inbox-del-note'))}` });
        await loadOpsInbox();
        return;
      }
      const needDone = e.target.closest('[data-inbox-need-done]');
      if (needDone) {
        await ctx.apiRequest({ method: 'POST', path: `/api/inbox/needs/${encodeURIComponent(needDone.getAttribute('data-inbox-need-done'))}/done` });
        await loadOpsInbox();
        if (ctx.onInboxChanged) ctx.onInboxChanged();
        return;
      }
      const quickReply = e.target.closest('[data-inbox-quick-reply]');
      if (quickReply) {
        const id = quickReply.getAttribute('data-inbox-quick-reply');
        const reply = quickReply.getAttribute('data-reply-val');
        await ctx.apiRequest({ method: 'POST', path: `/api/inbox/questions/${encodeURIComponent(id)}/reply`, body: { reply } });
        await loadOpsInbox();
        if (ctx.onInboxChanged) ctx.onInboxChanged();
        return;
      }
      const sendReply = e.target.closest('[data-inbox-reply-send]');
      if (sendReply) {
        const id = sendReply.getAttribute('data-inbox-reply-send');
        const inp = document.querySelector(`[data-inbox-reply-input="${CSS.escape(id)}"]`);
        const reply = inp ? inp.value.trim() : '';
        if (!reply) return;
        await ctx.apiRequest({ method: 'POST', path: `/api/inbox/questions/${encodeURIComponent(id)}/reply`, body: { reply } });
        await loadOpsInbox();
        if (ctx.onInboxChanged) ctx.onInboxChanged();
        return;
      }
      const copyRb = e.target.closest('[data-copy-rollback]');
      if (copyRb && ctx.copyText) {
        const ok = await ctx.copyText(copyRb.getAttribute('data-copy-rollback'));
        copyRb.textContent = ok ? 'Copied ✓' : 'Failed';
        setTimeout(() => { copyRb.textContent = 'Copy Rollback'; }, 2000);
      }
    });
  }

  window.MediaHubViews = {
    init,
    loadCinemaHome,
    loadWatchlist,
    loadTvDevicesAndQueue,
    loadOpsInbox,
    resolveAndPlayItem,
    closeDetailModal,
    isDetailOpen: () => Boolean($('detailModal') && !$('detailModal').classList.contains('hidden'))
  };
})();
