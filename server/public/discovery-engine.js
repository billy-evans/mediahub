/* ==============================================================================
 * MEDIAHUB DISCOVERY ENGINE & CUSTOM PROCESSORS SANDBOX (public/discovery-engine.js)
 * ============================================================================== */

function calculateBayesianRating(item, minVotesThreshold = 1000, baselineMean = 6.8) {
  const v = Number(item.vote_count || 0);
  const R = Number(item.vote_average || 0);
  const m = Number(minVotesThreshold || 1000);
  const C = Number(baselineMean || 6.8);
  if (v <= 0) return 0;
  return (v / (v + m)) * R + (m / (v + m)) * C;
}

// Evaluates real-time release status for visual badges & tickbox filtering
function getMediaReleaseStatus(item = {}) {
  const mType = item.media_type || item.mediaType || (item.first_air_date ? 'tv' : 'movie');
  const rawDate = item.release_date || item.first_air_date || item.releaseDate || '';
  const statusStr = String(item.status || '').toLowerCase();

  if (statusStr === 'unreleased' || statusStr === 'in production' || statusStr === 'planned' || statusStr === 'post production') {
    return { code: 'upcoming', label: 'UPCOMING', cssClass: 'status-upcoming' };
  }

  if (rawDate && /^\d{4}-\d{2}-\d{2}$/.test(rawDate)) {
    const nowMs = Date.now();
    const relMs = new Date(`${rawDate}T00:00:00`).getTime();
    const diffDays = (nowMs - relMs) / (1000 * 60 * 60 * 24);

    if (diffDays < 0) {
      return { code: 'upcoming', label: 'UPCOMING', cssClass: 'status-upcoming' };
    }
    if (mType === 'movie' && diffDays >= 0 && diffDays <= 45) {
      return { code: 'in_cinemas', label: 'IN CINEMAS', cssClass: 'status-cinemas' };
    }
    if (diffDays >= 0 && diffDays <= 90) {
      return { code: 'new_release', label: 'NEW RELEASE', cssClass: 'status-new' };
    }
    if (mType === 'tv' && statusStr === 'returning series') {
      return { code: 'returning', label: 'RETURNING', cssClass: 'status-new' };
    }
    if (mType === 'tv' && statusStr === 'ended') {
      return { code: 'ended', label: 'ENDED', cssClass: 'status-released' };
    }
    return { code: 'released', label: 'RELEASED', cssClass: 'status-released' };
  }

  const yr = parseInt(String(rawDate || item.release_year || item.releaseYear || '').slice(0, 4), 10);
  const currentYear = new Date().getFullYear();
  if (yr && yr > currentYear) {
    return { code: 'upcoming', label: 'UPCOMING', cssClass: 'status-upcoming' };
  }

  return { code: 'released', label: 'RELEASED', cssClass: 'status-released' };
}

// Reads/writes global navbar Release Status tickbox state (Released, In Cinemas, Unreleased)
function getReleaseStatusFilterState() {
  if (window.globalReleaseStatusChecks && typeof window.globalReleaseStatusChecks === 'object') {
    return window.globalReleaseStatusChecks;
  }
  try {
    const parsed = JSON.parse(localStorage.getItem('mh_status_checks_v1') || 'null');
    if (parsed && typeof parsed === 'object') {
      window.globalReleaseStatusChecks = {
        released: parsed.released !== false,
        in_cinemas: parsed.in_cinemas !== false,
        upcoming: parsed.upcoming !== false
      };
      return window.globalReleaseStatusChecks;
    }
  } catch (_) {}
  window.globalReleaseStatusChecks = { released: true, in_cinemas: true, upcoming: true };
  return window.globalReleaseStatusChecks;
}

function setReleaseStatusFilterState(newState) {
  window.globalReleaseStatusChecks = {
    released: Boolean(newState.released),
    in_cinemas: Boolean(newState.in_cinemas),
    upcoming: Boolean(newState.upcoming)
  };
  try {
    localStorage.setItem('mh_status_checks_v1', JSON.stringify(window.globalReleaseStatusChecks));
  } catch (_) {}
}

function passesDiscoveryStatusFilter(statusObj) {
  const state = getReleaseStatusFilterState();
  const code = statusObj?.code || 'released';

  if (code === 'upcoming') return Boolean(state.upcoming);
  if (code === 'in_cinemas') return Boolean(state.in_cinemas);
  return Boolean(state.released);
}

const Processors = {
  applyBayesianSort: (items, rowConfig = {}) => {
    const m = rowConfig.minVotes || 800;
    return items
      .map(item => ({
        ...item,
        weightedRating: calculateBayesianRating(item, m, 6.8)
      }))
      .sort((a, b) => {
        const diff = (b.weightedRating || 0) - (a.weightedRating || 0);
        if (Math.abs(diff) > 0.15) return diff;
        return (b.vote_count || 0) - (a.vote_count || 0);
      });
  },

  prioritiseVoteCount: (items, rowConfig = {}) => {
    const m = rowConfig.minVotes || 1000;
    return items
      .map(item => ({
        ...item,
        weightedRating: calculateBayesianRating(item, m, 6.8)
      }))
      .sort((a, b) => (b.vote_count || 0) - (a.vote_count || 0));
  },

  acclaimedBalanced: (items, rowConfig = {}) => {
    const m = rowConfig.minVotes || 1000;
    return items
      .map(item => {
        const wr = calculateBayesianRating(item, m, 6.85);
        const voteConfidence = Math.log10(Math.max(10, item.vote_count || 10));
        return {
          ...item,
          weightedRating: wr,
          compositeScore: wr * voteConfidence
        };
      })
      .sort((a, b) => (b.compositeScore || 0) - (a.compositeScore || 0));
  },

  velocitySort: (items, rowConfig = {}) => {
    const nowYear = new Date().getFullYear();
    return items
      .map(item => {
        const yr = parseInt(String(item.release_date || item.first_air_date || '2000').slice(0, 4), 10) || 2000;
        const ageYears = Math.max(1, nowYear - yr + 1);
        const votesPerYear = (item.vote_count || 0) / ageYears;
        const wr = calculateBayesianRating(item, rowConfig.minVotes || 500, 6.8);
        return {
          ...item,
          weightedRating: wr,
          velocityScore: votesPerYear * (wr / 7.0)
        };
      })
      .sort((a, b) => (b.velocityScore || 0) - (a.velocityScore || 0));
  },

  shuffleRandom: (items, rowConfig = {}) => {
    const copy = items.map(item => ({
      ...item,
      weightedRating: calculateBayesianRating(item, rowConfig.minVotes || 500, 6.8)
    }));
    for (let i = copy.length - 1; i > 0; i--) {
      const j = Math.floor(Math.random() * (i + 1));
      [copy[i], copy[j]] = [copy[j], copy[i]];
    }
    return copy;
  }
};

function applyRowRestrictions(items, rowConfig = {}) {
  let filtered = Array.isArray(items) ? [...items] : [];
  const state = getReleaseStatusFilterState();
  const onlyCinemasOrUpcoming = !state.released && (state.in_cinemas || state.upcoming);

  const m = rowConfig.minVotes || 500;
  filtered = filtered.map(item => ({
    ...item,
    weightedRating: item.weightedRating || calculateBayesianRating(item, m, 6.8),
    releaseStatusObj: getMediaReleaseStatus(item)
  }));

  filtered = filtered.filter(i => passesDiscoveryStatusFilter(i.releaseStatusObj));

  if (typeof rowConfig.minVotes === 'number' && !onlyCinemasOrUpcoming) {
    filtered = filtered.filter(i => (i.vote_count || 0) >= rowConfig.minVotes);
  }
  if (typeof rowConfig.maxVotes === 'number') {
    filtered = filtered.filter(i => (i.vote_count || 0) <= rowConfig.maxVotes);
  }
  if (typeof rowConfig.minRating === 'number' && !onlyCinemasOrUpcoming) {
    filtered = filtered.filter(i => (i.weightedRating || 0) >= rowConfig.minRating);
  }
  if (rowConfig.releaseStatus) {
    filtered = filtered.filter(i => {
      const code = i.releaseStatusObj?.code;
      if (rowConfig.releaseStatus === 'released') return code !== 'upcoming';
      if (rowConfig.releaseStatus === 'new_release') return code === 'new_release' || code === 'in_cinemas';
      return code === rowConfig.releaseStatus;
    });
  }
  if (Array.isArray(rowConfig.excludeGenres) && rowConfig.excludeGenres.length > 0) {
    const exSet = new Set(rowConfig.excludeGenres);
    filtered = filtered.filter(i => !(i.genre_ids || []).some(g => exSet.has(g)));
  }

  if (typeof rowConfig.processor === 'function') {
    filtered = rowConfig.processor(filtered, rowConfig);
  } else if (typeof rowConfig.processor === 'string' && Processors[rowConfig.processor]) {
    filtered = Processors[rowConfig.processor](filtered, rowConfig);
  } else if (rowConfig.type !== 'curated') {
    filtered = Processors.applyBayesianSort(filtered, rowConfig);
  }

  const limit = rowConfig.limit || 28;
  return filtered.slice(0, limit);
}

const DiscoveryEngine = {
  mountSelector: '#discoveryMount',
  resizeObserver: null,

  initResizeObserver() {
    if (this.resizeObserver) this.resizeObserver.disconnect();
    if (this._resizeHandler) window.removeEventListener('resize', this._resizeHandler);
    this.resizeObserver = new ResizeObserver(() => {
      this.updateAllArrowsVisibility();
    });
    this._resizeHandler = () => this.updateAllArrowsVisibility();
    window.addEventListener('resize', this._resizeHandler);
  },

  updateAllArrowsVisibility() {
    document.querySelectorAll('.row-container').forEach(container => {
      const scroller = container.querySelector('.horizontal-scroller');
      const leftBtn = container.querySelector('.row-arrow.left');
      const rightBtn = container.querySelector('.row-arrow.right');
      if (!scroller || !leftBtn || !rightBtn) return;

      const overflows = scroller.scrollWidth > scroller.clientWidth + 10;
      leftBtn.classList.toggle('hidden', !overflows);
      rightBtn.classList.toggle('hidden', !overflows);
    });
  },

  scrollRowLoop(scrollerId, direction) {
    const scroller = document.getElementById(scrollerId);
    if (!scroller) return;
    const maxScroll = scroller.scrollWidth - scroller.clientWidth;
    const step = Math.max(280, Math.floor(scroller.clientWidth * 0.8));

    if (direction > 0) {
      if (scroller.scrollLeft >= maxScroll - 16) {
        scroller.scrollTo({ left: 0, behavior: 'smooth' });
      } else {
        scroller.scrollBy({ left: step, behavior: 'smooth' });
      }
    } else {
      if (scroller.scrollLeft <= 16) {
        scroller.scrollTo({ left: maxScroll, behavior: 'smooth' });
      } else {
        scroller.scrollBy({ left: -step, behavior: 'smooth' });
      }
    }
  },

  buildStatusAwareEndpoint(rawEndpoint) {
    const state = getReleaseStatusFilterState();
    if (!rawEndpoint.includes('/discover/')) return rawEndpoint;
    if (state.released && state.in_cinemas && state.upcoming) return rawEndpoint;

    const isTv = rawEndpoint.includes('/discover/tv');
    const dateKey = isTv ? 'first_air_date' : 'primary_release_date';
    const todayStr = new Date().toISOString().slice(0, 10);
    const fortyFiveDaysAgo = new Date(Date.now() - 45 * 86400 * 1000).toISOString().slice(0, 10);
    const tomorrowStr = new Date(Date.now() + 86400 * 1000).toISOString().slice(0, 10);

    let url = rawEndpoint;
    if (!state.released && (state.in_cinemas || state.upcoming)) {
      url = url.replace(/([?&])vote_count\.gte=\d+/g, '$1vote_count.gte=0');
    }

    const sep = url.includes('?') ? '&' : '?';
    if (state.released && !state.in_cinemas && !state.upcoming) {
      return `${url}${sep}${dateKey}.lte=${fortyFiveDaysAgo}`;
    }
    if (state.released && state.in_cinemas && !state.upcoming) {
      return `${url}${sep}${dateKey}.lte=${todayStr}`;
    }
    if (!state.released && state.in_cinemas && !state.upcoming) {
      return `${url}${sep}${dateKey}.gte=${fortyFiveDaysAgo}&${dateKey}.lte=${todayStr}`;
    }
    if (!state.released && !state.in_cinemas && state.upcoming) {
      return `${url}${sep}${dateKey}.gte=${tomorrowStr}`;
    }
    if (!state.released && state.in_cinemas && state.upcoming) {
      return `${url}${sep}${dateKey}.gte=${fortyFiveDaysAgo}`;
    }
    return url;
  },

  /**
   * One request for every row. The 03:30 cron already ranked and filtered the
   * data, so the client only has to paint it — no TMDB round-trips per row.
   */
  async fetchRowsPayload() {
    if (this.rowsPayload) return this.rowsPayload;
    if (this.rowsPayloadPromise) return this.rowsPayloadPromise;

    this.rowsPayloadError = null;
    this.rowsPayloadPromise = window.apiFetch('/api/discovery/rows?limit=40')
      .then((payload) => {
        this.rowsPayload = payload || { rows: [] };
        return this.rowsPayload;
      })
      .catch((err) => {
        console.warn('[DiscoveryEngine] unified rows unavailable, falling back per row:', err.message);
        this.rowsPayloadError = err;
        this.rowsPayload = { rows: [] };
        return this.rowsPayload;
      });

    return this.rowsPayloadPromise;
  },

  itemsForRow(def, payload) {
    if (!payload || !Array.isArray(payload.rows)) return null;
    const match = payload.rows.find((row) => row.id === def.id)
      || (def.feedKey ? payload.rows.find((row) => row.feed_key === def.feedKey) : null);
    return match && Array.isArray(match.items) ? match.items : null;
  },

  renderRowSkeletons(scroller, count = 8) {
    if (!scroller) return;
    scroller.innerHTML = '';
    for (let i = 0; i < count; i++) {
      const skel = document.createElement('div');
      skel.className = 'mh-skeleton';
      skel.setAttribute('aria-hidden', 'true');
      skel.style.aspectRatio = '2 / 3';
      skel.style.minHeight = '195px';
      scroller.appendChild(skel);
    }
  },

  async renderAllRows(options = {}) {
    this.initResizeObserver();
    const mount = document.querySelector(this.mountSelector);
    if (!mount) return;
    mount.innerHTML = '';
    this.rowsPayload = null;
    this.rowsPayloadPromise = null;
    this.rowsPayloadError = null;

    const definitions = window.ROW_DEFINITIONS || [];
    const payloadPromise = this.fetchRowsPayload();

    for (const def of definitions) {
      const section = this.createRowSectionDOM(def);
      mount.appendChild(section);
      const scroller = section.querySelector('.horizontal-scroller');
      if (scroller && def.type !== 'local-progress' && def.type !== 'local-watchlist') {
        this.renderRowSkeletons(scroller, 8);
      }
      if (scroller && this.resizeObserver) {
        this.resizeObserver.observe(scroller);
      }
    }

    await Promise.all(definitions.map(def => this.populateRow(def, payloadPromise, options)));
    this.renderMountEmptyOrErrorState(mount);
    setTimeout(() => this.updateAllArrowsVisibility(), 120);
  },

  renderMountEmptyOrErrorState(mount) {
    if (!mount) return;
    const existing = mount.querySelector('.mh-discovery-state');
    if (existing) existing.remove();

    const visibleCards = mount.querySelectorAll('.section-block:not(.hidden) .media-card').length;
    if (visibleCards > 0) return;

    const panel = document.createElement('div');
    panel.className = `mh-state-panel mh-discovery-state${this.rowsPayloadError ? ' is-error' : ''}`;
    if (this.rowsPayloadError) {
      panel.innerHTML = `
        <h3>Could not load discovery rows</h3>
        <p>The catalog feed did not respond cleanly (${window.escapeHtml ? window.escapeHtml(this.rowsPayloadError.message || 'Network error') : 'Network error'}).</p>
        <div class="mh-state-actions">
          <button type="button" class="btn btn-primary btn-sm" data-discovery-retry>Retry</button>
        </div>
      `;
      panel.querySelector('[data-discovery-retry]').addEventListener('click', () => {
        this.renderAllRows();
      });
    } else {
      panel.innerHTML = `
        <h3>No titles match the active release filters</h3>
        <p>Turn on Released, In Cinemas, or Unreleased in the top bar to browse the catalog.</p>
        <div class="mh-state-actions">
          <button type="button" class="btn btn-primary btn-sm" data-discovery-reset>Show All Titles</button>
        </div>
      `;
      panel.querySelector('[data-discovery-reset]').addEventListener('click', () => {
        setReleaseStatusFilterState({ released: true, in_cinemas: true, upcoming: true });
        ['navTickReleased', 'navTickCinemas', 'navTickUpcoming'].forEach((id) => {
          const el = document.getElementById(id);
          if (el) el.checked = true;
        });
        this.renderAllRows();
      });
    }
    mount.appendChild(panel);
  },

  createRowSectionDOM(def) {
    const section = document.createElement('section');
    section.id = `section-${def.id}`;
    section.className = `section-block ${def.type === 'local-progress' || def.type === 'local-watchlist' ? 'hidden' : ''}`;

    const scrollerId = `scroller-${def.id}`;
    const sizeClass = def.cardSize ? `cards-${def.cardSize}` : 'cards-medium';

    let headerRightHtml = '';
    if (def.type === 'collection-curated' && Array.isArray(def.collections)) {
      const opts = def.collections.map(c =>
        `<option value="${c.key}" ${c.key === def.defaultCollection ? 'selected' : ''}>${c.label}</option>`
      ).join('');
      headerRightHtml = `<select class="filter-select collection-select" data-row-id="${def.id}">${opts}</select>`;
    } else if (def.viewAllLink) {
      headerRightHtml = `<a href="${def.viewAllLink}" class="row-view-all">Explore All →</a>`;
    }

    section.innerHTML = `
      <div class="section-header">
        <h2 class="section-title">${def.title}</h2>
        ${headerRightHtml}
      </div>
      <div class="row-container">
        <button class="row-arrow left hidden" type="button" aria-label="Scroll Left">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><polyline points="15 18 9 12 15 6"></polyline></svg>
        </button>
        <div id="${scrollerId}" class="horizontal-scroller ${sizeClass}" data-row-scroller></div>
        <button class="row-arrow right hidden" type="button" aria-label="Scroll Right">
          <svg width="20" height="20" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round"><polyline points="9 18 15 12 9 6"></polyline></svg>
        </button>
      </div>
    `;

    section.querySelector('.row-arrow.left').addEventListener('click', () => this.scrollRowLoop(scrollerId, -1));
    section.querySelector('.row-arrow.right').addEventListener('click', () => this.scrollRowLoop(scrollerId, 1));

    const colSelect = section.querySelector('.collection-select');
    if (colSelect) {
      colSelect.addEventListener('change', (e) => {
        this.loadCollectionIntoRow(def, e.target.value);
      });
    }

    return section;
  },

  async refreshRowById(rowId) {
    const def = (window.ROW_DEFINITIONS || []).find(r => r.id === rowId);
    if (def) await this.populateRow(def);
  },

  async populateRow(def, payloadPromise, options = {}) {
    const section = document.getElementById(`section-${def.id}`);
    const scroller = document.getElementById(`scroller-${def.id}`);
    if (!section || !scroller) return;

    try {
      const payload = payloadPromise ? await payloadPromise : await this.fetchRowsPayload();

      if (def.type === 'curated' || def.type === 'algo-recommendations') {
        let items = this.itemsForRow(def, payload);

        // Cache miss: read the per-feed endpoint directly (also cached) so a
        // single cold feed never blanks an entire row.
        if ((!items || !items.length) && def.feedKey) {
          const feedPayload = await window.apiFetch(`/api/discovery/curated/${def.feedKey}?limit=40`)
            .catch(() => ({ results: [] }));
          items = feedPayload.results || [];
        }

        if (def.type === 'algo-recommendations' && (!items || !items.length) && payload) {
          items = this.itemsForRow({ id: 'for-you' }, payload) || [];
        }

        const processed = applyRowRestrictions(items || [], { ...def, minVotes: undefined, minRating: undefined });
        section.classList.toggle('hidden', processed.length === 0);
        this.renderCards(scroller, processed, def);
        return;
      }

      if (def.type === 'local-progress') {
        if (typeof window.renderContinueWatchingIntoScroller === 'function') {
          await window.renderContinueWatchingIntoScroller(section, scroller, options);
        }
        this.updateAllArrowsVisibility();
        return;
      }

      if (def.type === 'local-watchlist') {
        if (typeof window.renderWatchlistIntoScroller === 'function') {
          await window.renderWatchlistIntoScroller(section, scroller, options);
        }
        this.updateAllArrowsVisibility();
        return;
      }

      if (def.type === 'collection-curated') {
        const initialKey = def.defaultCollection || (def.collections?.[0]?.key);
        await this.loadCollectionIntoRow(def, initialKey);
        return;
      }

      if (def.type === 'tmdb-feed' && def.endpoint) {
        const activeEndpoint = this.buildStatusAwareEndpoint(def.endpoint);
        const sep = activeEndpoint.includes('?') ? '&' : '?';
        // Request a 48-item chunk directly from the local warehouse SQL interceptor
        const p1 = await window.apiFetch(`${activeEndpoint}${sep}page=1&limit=48`);
        let combined = [...(p1.results || [])];

        if (combined.length < 24 && p1.source !== 'local_warehouse' && !activeEndpoint.includes('/trending/')) {
          const p2 = await window.apiFetch(`${activeEndpoint}${sep}page=2`).catch(() => ({ results: [] }));
          combined.push(...(p2.results || []));
        }

        const deduped = [];
        const seen = new Set();
        for (const item of combined) {
          if (!item || !item.id || seen.has(item.id)) continue;
          seen.add(item.id);
          deduped.push({
            ...item,
            media_type: item.media_type || def.mediaType || (item.first_air_date ? 'tv' : 'movie')
          });
        }

        const processed = applyRowRestrictions(deduped, def);
        section.classList.toggle('hidden', processed.length === 0);
        this.renderCards(scroller, processed, def);
      }
    } catch (err) {
      console.warn(`[DiscoveryEngine] Row "${def.id}" failed:`, err.message);
    }
  },

  async loadCollectionIntoRow(def, collectionKey) {
    const section = document.getElementById(`section-${def.id}`);
    const scroller = document.getElementById(`scroller-${def.id}`);
    if (!scroller) return;
    const col = (def.collections || []).find(c => c.key === collectionKey);
    if (!col) return;

    const mType = col.mediaType || def.mediaType || 'movie';
    const url = this.buildStatusAwareEndpoint(`/api/tmdb/discover/${mType}?${col.query}&limit=48`);
    try {
      const data = await window.apiFetch(url);
      const raw = (data.results || []).map(i => ({ ...i, media_type: mType }));
      const processed = applyRowRestrictions(raw, { ...def, minVotes: col.minVotes || def.minVotes || 300 });
      if (section) section.classList.toggle('hidden', processed.length === 0);
      this.renderCards(scroller, processed, def);
    } catch (_) {}
  },

  renderCards(scroller, items, def = {}) {
    scroller.innerHTML = '';
    items.forEach((item, idx) => {
      const mediaType = item.media_type || def.mediaType || (item.first_air_date ? 'tv' : 'movie');
      const title = item.title || item.name || 'Untitled';
      const rawDate = item.release_date || item.first_air_date || '';
      const year = rawDate.slice(0, 4);
      const score = item.weightedRating
        ? item.weightedRating.toFixed(1)
        : (item.vote_average ? Number(item.vote_average).toFixed(1) : '');
      const votesLabel = item.vote_count >= 1000
        ? `${(item.vote_count / 1000).toFixed(1)}k votes`
        : `${item.vote_count || 0} votes`;

      const card = window.createModernPosterCard({
        tmdbId: item.id,
        mediaType,
        title,
        posterPath: item.poster_path,
        releaseDate: rawDate,
        releaseYear: year,
        ratingText: score ? `${score}` : '',
        votesText: votesLabel,
        rankNumber: def.showRankings ? idx + 1 : null,
        hideTitle: Boolean(def.hideTitles),
        statusObj: item.releaseStatusObj || getMediaReleaseStatus(item),
        isContinueWatchingRow: false
      });
      scroller.appendChild(card);
    });
    this.updateAllArrowsVisibility();
  }
};

window.Processors = Processors;
window.calculateBayesianRating = calculateBayesianRating;
window.getMediaReleaseStatus = getMediaReleaseStatus;
window.getReleaseStatusFilterState = getReleaseStatusFilterState;
window.setReleaseStatusFilterState = setReleaseStatusFilterState;
window.passesDiscoveryStatusFilter = passesDiscoveryStatusFilter;
window.DiscoveryEngine = DiscoveryEngine;
