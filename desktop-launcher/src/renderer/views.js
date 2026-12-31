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
  let rawLogcatLines = [];
  let chatState = { configured: false, threads: [], activeThreadId: '' };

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
      mylist: 'cinemaTabMylist',
      downloads: 'cinemaTabDownloads'
    };
    Object.keys(map).forEach((key) => {
      const el = $(map[key]);
      if (el) el.classList.toggle('hidden', key !== tabName);
    });
    if (tabName === 'browse') loadBrowseCatalog();
    if (tabName === 'mylist') loadWatchlist();
    if (tabName === 'downloads') loadCinemaDownloads();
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

  function renderDiskBarsInto(diskEl, disks) {
    if (!diskEl) return;
    if (!disks.length) {
      diskEl.innerHTML = '<p class="muted">No disk metrics reported.</p>';
      return;
    }
    diskEl.innerHTML = disks.map((d) => {
      const usedPct = Math.max(0, Math.min(100, Math.round(Number(d.usedPct ?? d.usePercent ?? d.percentUsed) || 0)));
      const freePct = 100 - usedPct;
      const barCls = freePct < 8 ? 'disk-bar-fill-danger' : (freePct < 15 ? 'disk-bar-fill-warn' : 'disk-bar-fill-ok');
      const badgeCls = freePct < 8 ? 'badge badge-red' : (freePct < 15 ? 'badge badge-warn' : 'badge badge-ok');
      const mount = d.mount || d.path || d.label || 'Disk';
      const avail = d.available || d.freeHuman || (d.freeBytes ? formatBytes(d.freeBytes) : `${freePct}% free`);
      return `
        <div class="disk-row">
          <div class="disk-head">
            <strong>${esc(mount)}</strong>
            <span class="${badgeCls}">${usedPct}% used · ${esc(avail)}</span>
          </div>
          <div class="progress-track"><div class="${barCls}" style="width:${usedPct}%"></div></div>
        </div>
      `;
    }).join('');
  }

  async function loadCinemaDownloads() {
    const diskEl = $('cinemaDownloadsDiskBars');
    const listEl = $('cinemaDownloadsList');
    if (!ctx || !listEl) return;

    const healthRes = await ctx.apiRequest({ path: '/api/tv/control/server-health' });
    if (healthRes.ok && healthRes.data) {
      const h = healthRes.data;
      const disks = Array.isArray(h.disks) ? h.disks : (Array.isArray(h.storage) ? h.storage : []);
      renderDiskBarsInto(diskEl, disks);
    } else if (diskEl) {
      diskEl.innerHTML = '<p class="muted">Storage metrics unavailable.</p>';
    }

    let dlRes = await ctx.apiRequest({ path: '/api/downloads' });
    if (dlRes.status === 404) {
      dlRes = await ctx.apiRequest({ path: '/api/tv/control/downloads' });
    }
    if (!dlRes.ok) {
      listEl.innerHTML = dlRes.status === 401 || dlRes.status === 403
        ? '<p class="muted">Sign in to view downloaded titles.</p>'
        : '<p class="muted">Downloads unavailable.</p>';
      return;
    }
    const items = Array.isArray(dlRes.data)
      ? dlRes.data
      : (Array.isArray(dlRes.data && dlRes.data.downloads) ? dlRes.data.downloads : (Array.isArray(dlRes.data && dlRes.data.items) ? dlRes.data.items : []));
    if (!items.length) {
      listEl.innerHTML = '<p class="muted">No downloaded titles on server yet.</p>';
      return;
    }
    listEl.innerHTML = items.map((item) => {
      const hash = item.infoHash || item.info_hash || item.hash || '';
      const title = item.title || item.name || hash.slice(0, 12);
      const sizeText = item.sizeHuman || formatBytes(item.sizeBytes || item.size || 0);
      const resBadge = item.resolution ? `<span class="badge badge-blue">${esc(item.resolution)}</span>` : '';
      const codecBadge = item.codec ? `<span class="badge">${esc(item.codec)}</span>` : '';
      const sizeBadge = `<span class="badge">${esc(sizeText)}</span>`;
      const actionRight = item.isPermanent === true
        ? '<span class="badge badge-ok">Pinned</span>'
        : `<button type="button" class="btn btn-ghost btn-sm" data-cinema-del-download="${esc(hash)}" data-delete-title="${esc(title)}">Delete</button>`;
      return `
        <div class="channel-row">
          <div class="channel-meta">
            <span class="channel-title">${esc(title)}</span>
            <span class="channel-sub">${esc(item.mediaType === 'tv' ? 'TV' : 'Movie')}</span>
          </div>
          <div class="channel-actions">
            ${resBadge}${codecBadge}${sizeBadge}
            <button type="button" class="btn btn-primary btn-sm" data-play-download-hash="${esc(hash)}" data-play-download-title="${esc(title)}" data-play-download-type="${esc(item.mediaType || 'movie')}" data-play-download-tmdb="${esc(item.tmdbId || 0)}">▶ Play</button>
            ${actionRight}
          </div>
        </div>
      `;
    }).join('');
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
    await loadServerOpsAndCleanup();
  }

  function formatBytes(bytes) {
    const b = Number(bytes) || 0;
    if (b <= 0) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    const i = Math.min(units.length - 1, Math.floor(Math.log(b) / Math.log(1024)));
    return `${(b / Math.pow(1024, i)).toFixed(i >= 2 ? 1 : 0)} ${units[i]}`;
  }

  function captureTvScreenshot() {
    const sel = $('tvDeviceSelect');
    const img = $('tvLiveScreenshot');
    const status = $('tvScreenshotStatus');
    if (!sel || !img || !status || !ctx) return;
    const deviceId = sel.value;
    if (!deviceId || deviceId === 'all') {
      img.classList.add('hidden');
      status.classList.remove('hidden');
      status.textContent = 'Select a specific TV device to capture a live 16:9 screenshot.';
      return;
    }
    const base = ctx.getActiveServerUrl();
    if (!base) return;
    status.textContent = 'Capturing TV screen…';
    status.classList.remove('hidden');
    img.onload = () => {
      status.classList.add('hidden');
      img.classList.remove('hidden');
    };
    img.onerror = () => {
      img.classList.add('hidden');
      status.classList.remove('hidden');
      status.textContent = 'Screenshot unavailable (TV may be asleep or offline).';
    };
    img.src = `${base}/api/tv/control/devices/${encodeURIComponent(deviceId)}/screenshot?t=${Date.now()}`;
  }

  function renderFilteredLogcat() {
    const out = $('tvLogcatOutput');
    const filter = ($('tvLogcatFilterInput') && $('tvLogcatFilterInput').value || '').trim().toLowerCase();
    if (!out) return;
    if (!rawLogcatLines.length) {
      out.textContent = 'No logcat lines loaded.';
      return;
    }
    const matched = filter
      ? rawLogcatLines.filter((line) => String(line).toLowerCase().includes(filter))
      : rawLogcatLines;
    out.textContent = matched.length ? matched.slice(-200).join('\n') : `No logcat lines matching "${filter}".`;
  }

  async function fetchTvLogcat() {
    const sel = $('tvDeviceSelect');
    const out = $('tvLogcatOutput');
    if (!sel || !out || !ctx) return;
    const deviceId = sel.value;
    if (!deviceId || deviceId === 'all') {
      out.textContent = 'Select a specific TV device to inspect logcat.';
      return;
    }
    out.textContent = 'Fetching TV logcat…';
    const res = await ctx.apiRequest({ path: `/api/tv/control/devices/${encodeURIComponent(deviceId)}/logcat` });
    if (!res.ok) {
      out.textContent = res.error || 'Could not fetch TV logcat.';
      return;
    }
    if (typeof res.data === 'string') {
      rawLogcatLines = res.data.split(/\r?\n/);
    } else if (res.data && Array.isArray(res.data.lines)) {
      rawLogcatLines = res.data.lines;
    } else if (res.data && typeof res.data.logcat === 'string') {
      rawLogcatLines = res.data.logcat.split(/\r?\n/);
    } else {
      rawLogcatLines = [JSON.stringify(res.data || {}, null, 2)];
    }
    renderFilteredLogcat();
  }

  async function loadServerOpsAndCleanup() {
    const diskEl = $('serverDiskBars');
    const backupBadge = $('serverBackupAgeBadge');
    const cleanupEl = $('serverCleanupList');
    if (!ctx || !diskEl || !cleanupEl) return;

    const healthRes = await ctx.apiRequest({ path: '/api/tv/control/server-health' });
    if (healthRes.ok && healthRes.data) {
      const h = healthRes.data;
      const disks = Array.isArray(h.disks) ? h.disks : (Array.isArray(h.storage) ? h.storage : []);
      if (disks.length) {
        diskEl.innerHTML = disks.map((d) => {
          const usedPct = Math.max(0, Math.min(100, Math.round(Number(d.usedPct ?? d.usePercent ?? d.percentUsed) || 0)));
          const freePct = 100 - usedPct;
          const barCls = freePct < 8 ? 'disk-bar-fill-danger' : (freePct < 15 ? 'disk-bar-fill-warn' : 'disk-bar-fill-ok');
          const badgeCls = freePct < 8 ? 'badge badge-red' : (freePct < 15 ? 'badge badge-warn' : 'badge badge-ok');
          const mount = d.mount || d.path || d.label || 'Disk';
          const avail = d.available || d.freeHuman || (d.freeBytes ? formatBytes(d.freeBytes) : `${freePct}% free`);
          return `
            <div class="disk-row">
              <div class="disk-head">
                <strong>${esc(mount)}</strong>
                <span class="${badgeCls}">${usedPct}% used · ${esc(avail)}</span>
              </div>
              <div class="progress-track"><div class="${barCls}" style="width:${usedPct}%"></div></div>
            </div>
          `;
        }).join('');
      } else {
        diskEl.innerHTML = '<p class="muted">No disk metrics reported.</p>';
      }
      if (backupBadge) {
        const ageHours = h.backupAgeHours ?? (h.backup && h.backup.ageHours);
        if (Number.isFinite(Number(ageHours))) {
          const hrs = Math.round(Number(ageHours));
          backupBadge.textContent = `Backup: ${hrs}h ago`;
          backupBadge.className = hrs > 36 ? 'badge badge-red' : 'badge badge-ok';
        } else {
          backupBadge.textContent = h.backup && h.backup.latest ? `Backup: OK` : 'Backup: —';
          backupBadge.className = 'badge';
        }
      }
    } else {
      diskEl.innerHTML = healthRes.status === 401 || healthRes.status === 403
        ? '<p class="muted">Sign in as admin to view Server Ops.</p>'
        : '<p class="muted">Server health metrics unavailable.</p>';
    }

    let dlRes = await ctx.apiRequest({ path: '/api/downloads' });
    if (dlRes.status === 404) {
      dlRes = await ctx.apiRequest({ path: '/api/tv/control/downloads' });
    }
    if (!dlRes.ok) {
      cleanupEl.innerHTML = dlRes.status === 401 || dlRes.status === 403
        ? '<p class="muted">Sign in as admin to manage downloads.</p>'
        : '<p class="muted">Downloads list unavailable.</p>';
      return;
    }
    const rawItems = Array.isArray(dlRes.data)
      ? dlRes.data
      : (Array.isArray(dlRes.data && dlRes.data.downloads) ? dlRes.data.downloads : (Array.isArray(dlRes.data && dlRes.data.items) ? dlRes.data.items : []));
    const unpinned = rawItems.filter((item) => item && item.isPermanent !== true);
    if (!unpinned.length) {
      cleanupEl.innerHTML = '<p class="muted">No unpinned downloads to clean up.</p>';
      return;
    }
    cleanupEl.innerHTML = unpinned.map((item) => {
      const hash = item.infoHash || item.info_hash || item.hash || '';
      const title = item.title || item.name || hash.slice(0, 12);
      const sizeText = item.sizeHuman || formatBytes(item.sizeBytes || item.size || 0);
      return `
        <div class="channel-row">
          <div class="channel-meta">
            <span class="channel-title">${esc(title)}</span>
            <span class="channel-sub">${esc(sizeText)} · Unpinned</span>
          </div>
          <button type="button" class="btn btn-ghost btn-sm" data-delete-download="${esc(hash)}" data-delete-title="${esc(title)}">Delete</button>
        </div>
      `;
    }).join('');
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

  /* ================= NATIVE GEMINI CHAT & OPS INBOX ================= */
  function renderInboxChat() {
    const badge = $('inboxChatStatusBadge');
    const threadsEl = $('inboxChatThreadList');
    const msgsEl = $('inboxChatMessages');
    if (!badge || !threadsEl || !msgsEl) return;

    badge.textContent = chatState.configured ? 'Gemini 2.5 Flash' : 'API Key Needed';
    badge.className = chatState.configured ? 'badge badge-ok' : 'badge badge-warn';

    if (!chatState.threads.length) {
      threadsEl.innerHTML = '<span class="muted">No chat threads yet — click + New Chat.</span>';
      msgsEl.innerHTML = '<p class="muted">Start a conversation with Gemini or paste your API key above.</p>';
      return;
    }

    if (!chatState.activeThreadId || !chatState.threads.some((t) => t.id === chatState.activeThreadId)) {
      chatState.activeThreadId = chatState.threads[0].id;
    }

    threadsEl.innerHTML = chatState.threads.map((t) => `
      <div class="chat-thread-pill ${t.id === chatState.activeThreadId ? 'active' : ''}" data-select-chat="${esc(t.id)}">
        <span>${esc(t.title || 'Chat')}</span>
        <button type="button" class="chat-thread-del" data-delete-chat="${esc(t.id)}" aria-label="Delete chat">×</button>
      </div>
    `).join('');

    const active = chatState.threads.find((t) => t.id === chatState.activeThreadId);
    const messages = active && Array.isArray(active.messages) ? active.messages : [];
    if (!messages.length) {
      msgsEl.innerHTML = '<p class="muted">Ask Gemini anything about MediaHub…</p>';
      return;
    }
    msgsEl.innerHTML = messages.map((m) => `
      <div class="chat-msg ${m.role === 'user' ? 'chat-msg-user' : ''}">
        <div class="chat-msg-head">
          <span class="badge ${m.role === 'user' ? 'badge-blue' : 'badge-ok'}">${m.role === 'user' ? 'You' : 'Gemini'}</span>
          <button type="button" class="btn btn-ghost btn-sm" data-send-to-swarm="${esc(m.id)}">Send to Backend Swarm</button>
        </div>
        <div class="chat-msg-body">${esc(m.text)}</div>
      </div>
    `).join('');
    msgsEl.scrollTop = msgsEl.scrollHeight;
  }

  async function loadInboxChats() {
    if (!ctx) return;
    const res = await ctx.apiRequest({ path: '/api/inbox/chats' });
    if (!res.ok || !res.data) {
      const badge = $('inboxChatStatusBadge');
      if (badge) badge.textContent = res.status === 401 || res.status === 403 ? 'Admin Only' : 'Unavailable';
      return;
    }
    chatState.configured = Boolean(res.data.configured);
    chatState.threads = Array.isArray(res.data.threads) ? res.data.threads : [];
    renderInboxChat();
  }

  async function loadOpsInbox() {
    if (!ctx) return;
    loadInboxChats();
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
    $('cinemaDownloadsRefreshBtn').addEventListener('click', loadCinemaDownloads);
    $('cinemaDownloadsList').addEventListener('click', async (e) => {
      const playBtn = e.target && e.target.closest ? e.target.closest('[data-play-download-hash]') : null;
      if (playBtn) {
        const hash = playBtn.getAttribute('data-play-download-hash');
        if (!hash) return;
        window.MediaHubPlayer.open({
          tmdbId: Number(playBtn.getAttribute('data-play-download-tmdb')) || 0,
          mediaType: playBtn.getAttribute('data-play-download-type') || 'movie',
          title: playBtn.getAttribute('data-play-download-title') || 'Downloaded Title'
        }, hash);
        return;
      }
      const delBtn = e.target && e.target.closest ? e.target.closest('[data-cinema-del-download]') : null;
      if (delBtn) {
        const hash = delBtn.getAttribute('data-cinema-del-download');
        const title = delBtn.getAttribute('data-delete-title') || hash;
        if (!hash || !window.confirm(`Delete unpinned download "${title}" from disk?`)) return;
        delBtn.disabled = true;
        let res = await ctx.apiRequest({ method: 'DELETE', path: `/api/downloads/${encodeURIComponent(hash)}` });
        if (res.status === 404) {
          res = await ctx.apiRequest({ method: 'DELETE', path: `/api/tv/control/downloads/${encodeURIComponent(hash)}` });
        }
        if (res.ok) await loadCinemaDownloads();
        else delBtn.disabled = false;
      }
    });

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
    $('tvScreenshotRefreshBtn').addEventListener('click', captureTvScreenshot);
    $('tvLogcatRefreshBtn').addEventListener('click', fetchTvLogcat);
    $('tvLogcatFilterInput').addEventListener('input', renderFilteredLogcat);
    $('serverOpsRefreshBtn').addEventListener('click', loadServerOpsAndCleanup);
    $('serverCleanupList').addEventListener('click', async (e) => {
      const del = e.target && e.target.closest ? e.target.closest('[data-delete-download]') : null;
      if (!del) return;
      const hash = del.getAttribute('data-delete-download');
      const title = del.getAttribute('data-delete-title') || hash;
      if (!hash || !window.confirm(`Delete unpinned download "${title}" from disk?`)) return;
      del.disabled = true;
      let res = await ctx.apiRequest({ method: 'DELETE', path: `/api/downloads/${encodeURIComponent(hash)}` });
      if (res.status === 404) {
        res = await ctx.apiRequest({ method: 'DELETE', path: `/api/tv/control/downloads/${encodeURIComponent(hash)}` });
      }
      if (res.ok) await loadServerOpsAndCleanup();
      else del.disabled = false;
    });

    /* Native Gemini Chat listeners */
    $('inboxChatKeyToggleBtn').addEventListener('click', () => {
      $('inboxChatKeyDrawer').classList.toggle('hidden');
    });
    $('inboxChatKeyForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      const input = $('inboxChatKeyInput');
      const msg = $('inboxChatKeyMsg');
      const apiKey = input.value.trim();
      const res = await ctx.apiRequest({ method: 'PUT', path: '/api/inbox/chat/config', body: { apiKey } });
      input.value = '';
      if (res.ok) {
        chatState.configured = Boolean(res.data && res.data.configured);
        msg.textContent = chatState.configured ? 'Key saved (hidden).' : 'Key cleared.';
        renderInboxChat();
      } else {
        msg.textContent = res.error || 'Failed to save key.';
      }
    });
    $('inboxChatKeyClearBtn').addEventListener('click', async () => {
      const res = await ctx.apiRequest({ method: 'PUT', path: '/api/inbox/chat/config', body: { apiKey: '' } });
      $('inboxChatKeyInput').value = '';
      $('inboxChatKeyMsg').textContent = res.ok ? 'Override cleared.' : (res.error || 'Clear failed.');
      if (res.ok) {
        chatState.configured = Boolean(res.data && res.data.configured);
        renderInboxChat();
      }
    });
    $('inboxNewChatBtn').addEventListener('click', async () => {
      const res = await ctx.apiRequest({ method: 'POST', path: '/api/inbox/chats', body: {} });
      if (res.ok && res.data && res.data.thread) {
        chatState.threads.unshift(res.data.thread);
        chatState.activeThreadId = res.data.thread.id;
        renderInboxChat();
      }
    });
    $('inboxChatThreadList').addEventListener('click', async (e) => {
      const del = e.target.closest('[data-delete-chat]');
      if (del) {
        const id = del.getAttribute('data-delete-chat');
        const res = await ctx.apiRequest({ method: 'DELETE', path: `/api/inbox/chats/${encodeURIComponent(id)}` });
        if (res.ok) {
          chatState.threads = (res.data && res.data.threads) || chatState.threads.filter((t) => t.id !== id);
          if (chatState.activeThreadId === id) chatState.activeThreadId = '';
          renderInboxChat();
        }
        return;
      }
      const pill = e.target.closest('[data-select-chat]');
      if (pill) {
        chatState.activeThreadId = pill.getAttribute('data-select-chat');
        renderInboxChat();
      }
    });
    $('inboxChatMessages').addEventListener('click', async (e) => {
      const btn = e.target.closest('[data-send-to-swarm]');
      if (!btn || !chatState.activeThreadId) return;
      const messageId = btn.getAttribute('data-send-to-swarm');
      btn.disabled = true;
      const res = await ctx.apiRequest({
        method: 'POST',
        path: `/api/inbox/chats/${encodeURIComponent(chatState.activeThreadId)}/send-to-swarm`,
        body: { messageId }
      });
      btn.textContent = res.ok ? 'Sent to Swarm ✓' : 'Failed';
      if (res.ok) await loadOpsInbox();
      else btn.disabled = false;
    });
    $('inboxChatInput').addEventListener('keydown', (e) => {
      if ((e.ctrlKey || e.metaKey) && e.key === 'Enter') {
        e.preventDefault();
        $('inboxChatForm').requestSubmit();
      }
    });
    $('inboxChatForm').addEventListener('submit', async (e) => {
      e.preventDefault();
      const input = $('inboxChatInput');
      const sendBtn = $('inboxChatSendBtn');
      const fb = $('inboxChatFeedback');
      const text = input.value.trim();
      if (!text) return;
      sendBtn.disabled = true;
      fb.textContent = 'Thinking…';
      try {
        if (!chatState.activeThreadId) {
          const created = await ctx.apiRequest({ method: 'POST', path: '/api/inbox/chats', body: {} });
          if (created.ok && created.data && created.data.thread) {
            chatState.threads.unshift(created.data.thread);
            chatState.activeThreadId = created.data.thread.id;
          }
        }
        if (!chatState.activeThreadId) {
          fb.textContent = 'Could not create chat thread.';
          return;
        }
        const res = await ctx.apiRequest({
          method: 'POST',
          path: `/api/inbox/chats/${encodeURIComponent(chatState.activeThreadId)}/message`,
          body: { text },
          timeoutMs: 25000
        });
        if (res.ok && res.data && res.data.thread) {
          input.value = '';
          fb.textContent = '';
          chatState.threads = chatState.threads.map((t) => (t.id === res.data.thread.id ? res.data.thread : t));
          renderInboxChat();
        } else {
          fb.textContent = res.error || 'Gemini request failed.';
        }
      } finally {
        sendBtn.disabled = false;
      }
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
