/* ==============================================================================
 * MEDIAHUB UNIFIED MODAL, MULTI-DRIVE ROUTER & CARD COMPONENT (public/modal.js)
 * ==============================================================================
 * Shared across index.html and search.html so every card badge, watch progress
 * bar, popout info modal, trailer embed, subtitle drawer, multi-drive download
 * router, post-download remux bar, and live swarm bandwidth monitor stays
 * 100% identical across the platform.
 * ============================================================================== */

(function initUnifiedMediaModal() {
  // Inline placeholder: no third-party request when a title has no poster.
  const NO_POSTER = "data:image/svg+xml;charset=UTF-8,%3Csvg xmlns='http://www.w3.org/2000/svg' width='342' height='513' viewBox='0 0 342 513'%3E%3Crect width='342' height='513' fill='%230f1219'/%3E%3Ctext x='171' y='260' fill='%2394a3b8' font-family='system-ui,sans-serif' font-size='22' text-anchor='middle'%3ENo Poster%3C/text%3E%3C/svg%3E";

  const styleEl = document.createElement('style');
  styleEl.id = 'mhUnifiedModalStyles';
  styleEl.textContent = `
    /* Status Badges on Cards */
    .card-status-badge {
      position: absolute;
      top: 34px;
      left: 8px;
      padding: 0.16rem 0.48rem;
      border-radius: 5px;
      font-size: 0.7rem;
      font-weight: 800;
      letter-spacing: 0.04em;
      text-transform: uppercase;
      z-index: 3;
      backdrop-filter: blur(6px);
      pointer-events: none;
      box-shadow: 0 4px 12px rgba(0, 0, 0, 0.45);
    }
    .status-cinemas {
      background: rgba(16, 185, 129, 0.92);
      color: #032212;
      border: 1px solid rgba(110, 231, 183, 0.65);
    }
    .status-upcoming {
      background: rgba(245, 158, 11, 0.94);
      color: #271202;
      border: 1px solid rgba(253, 224, 71, 0.65);
    }
    .status-new {
      background: rgba(59, 130, 246, 0.92);
      color: #fff;
      border: 1px solid rgba(147, 197, 253, 0.55);
    }
    .status-released {
      background: rgba(255, 255, 255, 0.12);
      color: #d1d5db;
      border: 1px solid rgba(255, 255, 255, 0.18);
    }

    /* Universal Watch Progress Overlay & Track */
    .cw-progress-overlay {
      position: absolute;
      bottom: 8px;
      right: 8px;
      background: rgba(7, 8, 12, 0.9);
      border: 1px solid rgba(255, 255, 255, 0.14);
      padding: 0.16rem 0.48rem;
      border-radius: 5px;
      font-size: 0.72rem;
      font-weight: 700;
      color: #f8fafc;
      white-space: nowrap;
      z-index: 3;
      font-variant-numeric: tabular-nums;
      backdrop-filter: blur(6px);
      pointer-events: none;
    }
    .cw-progress-track {
      position: absolute;
      bottom: 0;
      left: 0;
      right: 0;
      height: 4px;
      background: rgba(255, 255, 255, 0.22);
      z-index: 3;
      pointer-events: none;
    }
    .cw-progress-fill {
      height: 100%;
      background: var(--accent, #e50914);
      width: 0%;
    }

    /* Interactive Tickbox Pills for Navbar & Filter Bars */
    .tickbox-bar {
      display: inline-flex;
      flex-wrap: nowrap;
      align-items: center;
      gap: 0.35rem;
      background: rgba(7, 8, 12, 0.72);
      border: 1px solid var(--border-color, rgba(255,255,255,0.09));
      padding: 0.22rem 0.38rem;
      border-radius: 9px;
      max-width: 100%;
      overflow-x: auto;
      scrollbar-width: none;
    }
    .tickbox-bar::-webkit-scrollbar { display: none; }

    .tickbox-bar-label {
      font-size: 0.72rem;
      font-weight: 700;
      text-transform: uppercase;
      letter-spacing: 0.05em;
      color: var(--text-muted, #94a3b8);
      padding: 0 0.22rem;
      user-select: none;
      white-space: nowrap;
    }
    .tickbox-pill {
      display: inline-flex;
      align-items: center;
      gap: 0.32rem;
      padding: 0.25rem 0.56rem;
      border-radius: 6px;
      background: var(--bg-elevated, #171c28);
      border: 1px solid rgba(255, 255, 255, 0.1);
      color: var(--text-muted, #94a3b8);
      font-size: 0.74rem;
      font-weight: 600;
      cursor: pointer;
      user-select: none;
      transition: all 0.15s ease;
      white-space: nowrap;
      flex-shrink: 0;
    }
    .tickbox-pill:hover {
      border-color: rgba(255, 255, 255, 0.26);
      color: #fff;
    }
    .tickbox-pill input[type="checkbox"] {
      appearance: none;
      -webkit-appearance: none;
      width: 13px;
      height: 13px;
      border-radius: 3px;
      border: 1.5px solid rgba(255, 255, 255, 0.35);
      background: rgba(0, 0, 0, 0.45);
      display: inline-grid;
      place-content: center;
      cursor: pointer;
      margin: 0;
      transition: all 0.14s ease;
      flex-shrink: 0;
    }
    .tickbox-pill input[type="checkbox"]::before {
      content: "";
      width: 7.5px;
      height: 7.5px;
      transform: scale(0);
      transition: 0.12s transform ease-in-out;
      box-shadow: inset 1em 1em #fff;
      clip-path: polygon(14% 44%, 0 65%, 50% 100%, 100% 16%, 80% 0%, 43% 62%);
    }
    .tickbox-pill input[type="checkbox"]:checked {
      background: var(--accent, #e50914);
      border-color: var(--accent, #e50914);
    }
    .tickbox-pill input[type="checkbox"]:checked::before {
      transform: scale(1);
    }
    .tickbox-pill:has(input:checked) {
      background: rgba(229, 9, 20, 0.16);
      border-color: rgba(229, 9, 20, 0.48);
      color: #fff;
    }

    /* Live Swarm Telemetry Pill */
    .swarm-telemetry-pill {
      display: inline-flex;
      align-items: center;
      gap: 0.35rem;
      padding: 0.16rem 0.5rem;
      border-radius: 4px;
      background: rgba(16, 185, 129, 0.14);
      border: 1px solid rgba(16, 185, 129, 0.4);
      color: #6ee7b7;
      font-size: 0.72rem;
      font-weight: 700;
      font-variant-numeric: tabular-nums;
    }

    /* Remuxing Progress Fill Variant */
    .qbit-progress-fill.is-remuxing {
      background: linear-gradient(90deg, #8b5cf6 0%, #ec4899 100%) !important;
    }

    /* Keep modal content shrinkable inside very narrow panels */
    .info-primary-meta,
    .stream-meta,
    .stream-actions { min-width: 0; }

    .modal-panel select,
    .modal-panel .filter-select {
      max-width: 100%;
      min-width: 0;
    }

    .modal-panel .tickbox-pill {
      white-space: normal;
      max-width: 100%;
      flex-shrink: 1;
    }

    .modal-panel .btn {
      white-space: normal;
      min-height: 38px;
    }

    .modal-panel .stream-title,
    .modal-panel .cast-pill { overflow-wrap: anywhere; }

    @media (max-width: 768px) {
      .tickbox-bar-label { display: none; }
      .tickbox-bar { width: 100%; justify-content: space-between; }
      .tickbox-pill { flex: 1; justify-content: center; padding: 0.26rem 0.35rem; font-size: 0.72rem; }
      .row-arrow { width: 26px !important; height: 50px !important; opacity: 0.82; }
      .row-arrow.left { left: -4px !important; }
      .row-arrow.right { right: -4px !important; }
    }

    @media (max-width: 640px) {
      .modal-backdrop { padding: 0.35rem !important; }
      .modal-panel { max-height: 96vh !important; max-height: 96dvh !important; border-radius: 10px !important; }
      .info-hero { min-height: 190px !important; padding: 0.9rem !important; }
      .info-hero-content { gap: 0.8rem !important; }
      .info-poster-thumb { width: 84px !important; }
      .modal-body-content { padding: 0.9rem !important; }
      .stream-row { padding: 0.7rem !important; gap: 0.6rem !important; }
      .stream-actions { width: 100%; justify-content: flex-start; }
      .modal-panel .btn { min-height: 42px; }
    }

    @media (max-width: 420px) {
      .modal-backdrop { padding: 0.25rem !important; }
      .modal-panel { max-height: 98vh !important; max-height: 98dvh !important; }
      .info-hero { min-height: 0 !important; padding: 0.8rem !important; }
      .info-hero-content { gap: 0.65rem !important; align-items: flex-start !important; }
      .info-poster-thumb { width: 68px !important; }
      .info-primary-meta { flex-basis: 100% !important; }
      .modal-body-content { padding: 0.75rem !important; }
      .modal-panel .tickbox-pill { flex: 1 1 100%; width: 100%; justify-content: flex-start; }
      .modal-panel select, .modal-panel .filter-select { width: 100%; }
      .modal-panel .stream-row { flex-direction: column; align-items: stretch; }
      .modal-panel .stream-actions { justify-content: stretch; }
      .modal-panel .stream-actions .btn { flex: 1 1 auto; }
      .cast-pill, .prop-tag { font-size: 0.74rem; }
      .drawer-box { padding: 0.8rem 0.85rem; }
    }
  `;
  document.head.appendChild(styleEl);

  // --- Overlay stack: reuse shared stack from util.js when present so all
  // pages and overlays share one LIFO Escape stack. ---
  if (typeof window.mhRegisterOverlay !== 'function') {
    const overlayStack = [];
    window.mhRegisterOverlay = function(id, onDismiss) {
      const existing = overlayStack.findIndex((entry) => entry.id === id);
      if (existing !== -1) overlayStack.splice(existing, 1);
      overlayStack.push({ id, onDismiss });
    };
    window.mhUnregisterOverlay = function(id) {
      const index = overlayStack.findIndex((entry) => entry.id === id);
      if (index !== -1) overlayStack.splice(index, 1);
    };
    window.mhIsTopOverlay = function(id) {
      return overlayStack.length > 0 && overlayStack[overlayStack.length - 1].id === id;
    };
    window.mhDismissTopOverlay = function() {
      const top = overlayStack[overlayStack.length - 1];
      if (!top) return false;
      if (typeof top.onDismiss === 'function') top.onDismiss();
      return true;
    };
  }

  function showModalError(msg) {
    if (window.MHUtil && typeof window.MHUtil.toast === 'function') {
      window.MHUtil.toast(msg, 'error');
    } else {
      alert(msg);
    }
  }

  function ensureModalDOM() {
    let existing = document.getElementById('mediaModal');
    if (existing) existing.remove();

    const wrapper = document.createElement('div');
    wrapper.id = 'mediaModal';
    wrapper.className = 'modal-backdrop hidden';
    wrapper.setAttribute('role', 'dialog');
    wrapper.setAttribute('aria-modal', 'true');
    wrapper.setAttribute('aria-label', 'Media details');
    wrapper.addEventListener('click', (e) => {
      if (e.target === wrapper && window.mhIsTopOverlay('mediaModal')) window.closeMediaModal();
    });

    wrapper.innerHTML = `
      <div class="modal-panel">
        <div id="modalHeroBanner" class="info-hero mh-vignette">
          <div class="info-hero-content">
            <img id="modalPosterImg" class="info-poster-thumb" src="" alt="Poster" />
            <div class="info-primary-meta" style="flex: 1 1 240px;">
              <h2 id="modalMediaTitle" style="font-size: clamp(1.25rem, 2.4vw, 2rem); font-weight: 800; color: #fff; letter-spacing: -0.02em;"></h2>
              <p id="modalMediaSub" style="color: #cbd5e1; font-size: clamp(0.78rem, 1vw, 0.88rem); margin-top: 0.25rem; font-weight: 500;"></p>
              <div id="modalExternalRatings" class="external-ratings-bar"></div>
              <div id="modalGenreBadges" style="display: flex; flex-wrap: wrap; gap: 0.4rem; margin-top: 0.55rem;"></div>
            </div>
            <div style="display: flex; flex-wrap: wrap; gap: 0.45rem; width: 100%; justify-content: flex-end;">
              <button id="watchTrailerBtn" class="btn btn-primary btn-sm hidden" type="button" onclick="toggleYoutubeTrailer()">Watch Trailer</button>
              <button id="modalPlayOnTvBtn" class="btn btn-secondary btn-sm mh-play-on-tv-btn" type="button" title="Send this to the Google TV Streamer 4K">📺 Play on Google TV</button>
              <button id="modalQueueTvBtn" class="btn btn-secondary btn-sm hidden" type="button" style="white-space: nowrap;" onclick="queueCurrentMediaOnTv()" title="Add to Multi-TV Shared Up-Next Queue">+ TV Queue</button>
              <button id="modalDirectPlayTvBtn" class="btn btn-secondary btn-sm hidden" type="button" style="white-space: nowrap;" onclick="playCurrentMediaOnTv()" title="Play immediately on online TVs">▶ Play on TV</button>
              <button id="watchlistToggleBtn" class="btn btn-secondary btn-sm" type="button" onclick="toggleCurrentWatchlist()">Add to Watchlist</button>
              <button class="btn btn-secondary btn-sm" type="button" onclick="toggleSubtitleDrawer()">Subtitles</button>
              <button class="btn btn-secondary btn-sm" type="button" onclick="closeMediaModal()">Close</button>
            </div>
          </div>
        </div>

        <div class="modal-body-content">
          <div id="trailerEmbedContainer" class="trailer-embed-wrap hidden"></div>

          <p id="modalMediaOverview" style="color: #cbd5e1; font-size: clamp(0.84rem, 1vw, 0.93rem); line-height: 1.62; margin-bottom: 0.95rem;"></p>

          <div id="modalCastContainer" class="pill-row"></div>

          <div id="anilistRelationsBlock" class="drawer-box hidden">
            <div style="font-size: 0.82rem; font-weight: 700; color: #93c5fd; margin-bottom: 0.5rem;">ANILIST CHRONOLOGY & RELATED MEDIA</div>
            <div id="anilistRelationsList" style="display: flex; flex-wrap: wrap; gap: 0.5rem;"></div>
          </div>

          <div id="manualSubtitleDrawer" class="drawer-box hidden">
            <div style="display: flex; justify-content: space-between; align-items: center; margin-bottom: 0.65rem; flex-wrap: wrap; gap: 0.5rem;">
              <strong style="font-size: 0.9rem;">Universal Subtitles (Applied to All Streams for this Title)</strong>
              <button class="btn btn-secondary btn-sm" type="button" onclick="toggleSubtitleDrawer()">Hide</button>
            </div>
            <p style="font-size: 0.8rem; color: var(--text-muted); margin-bottom: 0.75rem;">
              Upload a <code>.srt</code> or <code>.vtt</code> file and select its language. The player lists it cleanly by language name across every torrent.
            </p>
            <div style="display: flex; flex-wrap: wrap; gap: 0.6rem; align-items: center; margin-bottom: 0.85rem;">
              <select id="manualSubLanguageSelect" class="filter-select" aria-label="Subtitle language" style="padding: 0.45rem 0.7rem;">
                <option value="en">English</option>
                <option value="es">Spanish</option>
                <option value="fr">French</option>
                <option value="de">German</option>
                <option value="it">Italian</option>
                <option value="pt">Portuguese</option>
                <option value="ja">Japanese</option>
                <option value="ko">Korean</option>
                <option value="zh">Chinese</option>
                <option value="ru">Russian</option>
              </select>
              <input type="file" id="manualSubFileInput" accept=".srt,.vtt" aria-label="Subtitle file" style="font-size: 0.82rem; max-width: 100%;" />
              <button class="btn btn-primary btn-sm" type="button" onclick="uploadManualSubtitleForCurrent()">Upload Subtitle</button>
            </div>
            <div id="manualSubList" style="display: flex; flex-direction: column; gap: 0.4rem; font-size: 0.82rem;"></div>
          </div>

          <div id="tvEpisodeSelectors" class="hidden" style="display: flex; flex-wrap: wrap; gap: 0.7rem; margin-bottom: 1rem;">
            <select id="tvSeasonSelect" class="filter-select" aria-label="Select season" onchange="handleSeasonChange()"></select>
            <select id="tvEpisodeSelect" class="filter-select" aria-label="Select episode" onchange="fetchStreamsForCurrentMedia(false)"></select>
          </div>

          <!-- STREAM CONTROLS & MULTI-DRIVE DOWNLOAD ROUTER -->
          <div style="display: flex; flex-wrap: wrap; align-items: center; justify-content: space-between; gap: 0.75rem; padding-top: 0.8rem; border-top: 1px solid var(--border-color);">
            <div style="display: flex; align-items: center; gap: 0.55rem; flex-wrap: wrap;">
              <button class="btn btn-primary btn-sm" type="button" onclick="fetchStreamsForCurrentMedia(true)">Deep Search Indexers</button>
              <label class="tickbox-pill">
                <input type="checkbox" id="includeDormantToggle" onchange="fetchStreamsForCurrentMedia(false)" />
                <span>Include 0-Seeder Swarms</span>
              </label>
              <label class="tickbox-pill">
                <input type="checkbox" id="makePermanentToggle" />
                <span>Pin Downloads Permanent</span>
              </label>
              <select id="modalTargetDriveSelect" class="filter-select" aria-label="Target server drive for downloads" style="padding: 0.34rem 0.65rem; font-size: 0.76rem;" title="Select Target Server Drive for Downloads">
                <option value="">Target Drive: Default</option>
              </select>
            </div>
            <span id="streamStatusText" style="font-size: 0.8rem; color: var(--text-muted); font-variant-numeric: tabular-nums;"></span>
          </div>

          <div id="streamListContainer" class="stream-list"></div>

          <div id="similarTitlesBlock" style="margin-top: 2rem; padding-top: 1.2rem; border-top: 1px solid var(--border-color);">
            <h3 style="font-size: 1rem; font-weight: 700; margin-bottom: 0.75rem;">More Like This</h3>
            <div id="similarTitlesRow" class="horizontal-scroller cards-small"></div>
          </div>
        </div>
      </div>
    `;
    document.body.appendChild(wrapper);
  }

  window.addEventListener('DOMContentLoaded', ensureModalDOM);

  let modalSwarmPollInterval = null;
  let modalOpenSeq = 0;
  let modalReleaseFocus = null;
  let modalUnlockScroll = null;

  async function refreshModalDriveSelector() {
    const sel = document.getElementById('modalTargetDriveSelect');
    if (!sel) return;
    try {
      const data = await window.apiFetch('/api/drives');
      const drives = (data.drives || []).filter(d => !String(d.id).startsWith('mount_') || d.isDefault);
      if (!drives.length) return;
      sel.innerHTML = drives.map(d => {
        const freeStr = formatBytes(d.freeBytes);
        return `<option value="${escapeHtml(d.id)}" ${d.isDefault ? 'selected' : ''}>Drive: ${escapeHtml(d.label)} (${freeStr} free)</option>`;
      }).join('');
    } catch (_) {}
  }

  window.formatMediaTime = function(sec) {
    const s = Math.max(0, Math.floor(sec || 0));
    const hrs = Math.floor(s / 3600);
    const mins = Math.floor((s % 3600) / 60);
    const rem = s % 60;
    if (hrs > 0) return `${hrs}:${String(mins).padStart(2, '0')}:${String(rem).padStart(2, '0')}`;
    return `${String(mins).padStart(2, '0')}:${String(rem).padStart(2, '0')}`;
  };

  /* --- Hover detail card ---------------------------------------------------
     Shows the full title plus year / rating / type / votes for whatever card
     the pointer is on (or a card with keyboard focus). It lives on <body> as a
     fixed layer: the rails clip on both axes and the navbar is sticky, so any
     popover drawn inside the row would lose exactly the details people hover
     to read. */
  let mhHoverCard = null;
  let mhHoverTimer = null;

  function mhEnsureHoverCard() {
    if (mhHoverCard && mhHoverCard.isConnected) return mhHoverCard;
    mhHoverCard = document.createElement('div');
    mhHoverCard.className = 'mh-hover-card';
    mhHoverCard.setAttribute('role', 'tooltip');
    mhHoverCard.innerHTML =
      '<div class="mh-hc-title"></div><div class="mh-hc-meta"></div>' +
      '<div class="mh-hc-hint">Open for details</div>';
    document.body.appendChild(mhHoverCard);
    return mhHoverCard;
  }

  function mhShowHoverCard(card) {
    const title = card && card.dataset ? card.dataset.mhTitle : '';
    if (!title) return;
    const panel = mhEnsureHoverCard();
    panel.querySelector('.mh-hc-title').textContent = title;

    const meta = panel.querySelector('.mh-hc-meta');
    meta.textContent = '';
    String(card.dataset.mhMeta || '')
      .split('|')
      .filter(Boolean)
      .forEach((part) => {
        const chip = document.createElement('span');
        chip.textContent = part;
        meta.appendChild(chip);
      });

    // Measure first, then place: above the card when it fits, otherwise below,
    // so a card at the very top of the page never hides its own details.
    panel.classList.add('is-visible');
    const rect = card.getBoundingClientRect();
    const pr = panel.getBoundingClientRect();
    const gap = 10;

    let left = rect.left + rect.width / 2 - pr.width / 2;
    left = Math.max(8, Math.min(left, window.innerWidth - pr.width - 8));

    let top = rect.top - pr.height - gap;
    if (top < 8) top = rect.bottom + gap;
    if (top + pr.height > window.innerHeight - 8) {
      top = Math.max(8, window.innerHeight - pr.height - 8);
    }

    panel.style.left = `${Math.round(left)}px`;
    panel.style.top = `${Math.round(top)}px`;
  }

  function mhHideHoverCard() {
    clearTimeout(mhHoverTimer);
    if (mhHoverCard) mhHoverCard.classList.remove('is-visible');
  }
  window.mhHideHoverCard = mhHideHoverCard;

  function mhAttachHoverCard(card) {
    card.addEventListener('mouseenter', () => {
      clearTimeout(mhHoverTimer);
      // Tiny delay so sweeping the pointer across a row does not strobe.
      mhHoverTimer = setTimeout(() => mhShowHoverCard(card), 120);
    });
    card.addEventListener('mouseleave', mhHideHoverCard);
    card.addEventListener('focusin', () => mhShowHoverCard(card));
    card.addEventListener('focusout', mhHideHoverCard);
  }

  window.addEventListener('scroll', mhHideHoverCard, { passive: true });
  window.addEventListener('resize', mhHideHoverCard);

  // Unified Poster Card Builder — Syncs Watch Progress identically across ALL rows & search!
  window.createModernPosterCard = function({
    tmdbId,
    mediaType,
    title,
    posterPath,
    releaseDate = '',
    releaseYear = '',
    ratingText = '',
    votesText = '',
    rankNumber = null,
    hideTitle = false,
    statusObj = null,
    isContinueWatchingRow = false,
    progOverride = null
  }) {
    const normType = String(mediaType || 'movie').toLowerCase();
    const numId = Number(tmdbId);

    const card = document.createElement('div');
    card.className = 'media-card';
    card.tabIndex = 0;
    card.setAttribute('role', 'button');
    card.setAttribute('aria-label', `${title}${releaseYear ? ` (${releaseYear})` : ''}`);
    const posterUrl = posterPath
      ? `https://image.tmdb.org/t/p/w342${posterPath}`
      : NO_POSTER;

    const wl = window.userWatchlist || [];
    const inWatchlist = wl.some(w => Number(w.tmdb_id) === numId && String(w.media_type).toLowerCase() === normType);
    const bookmarkSvg = inWatchlist
      ? `<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><polyline points="20 6 9 17 4 12"></polyline></svg>`
      : `<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><line x1="12" y1="5" x2="12" y2="19"></line><line x1="5" y1="12" x2="19" y2="12"></line></svg>`;

    const computedStatus = statusObj || (typeof window.getMediaReleaseStatus === 'function'
      ? window.getMediaReleaseStatus({ mediaType: normType, releaseDate: releaseDate || releaseYear })
      : null);

    const showStatusBadge = !isContinueWatchingRow && computedStatus && ['in_cinemas', 'upcoming', 'new_release'].includes(computedStatus.code);

    const progList = window.watchProgressList || [];
    const progItem = progOverride || progList.find(
      p => Number(p.tmdb_id) === numId && String(p.media_type).toLowerCase() === normType
    );

    let progressOverlayHtml = '';
    let progressTrackHtml = '';
    let cwSubLabel = '';

    if (progItem) {
      const curSec = Number(progItem.current_time_sec || 0);
      const totSec = Number(progItem.total_duration_sec || 0);
      const pct = totSec > 0
        ? Math.min(100, Math.max(3, Math.round((curSec / totSec) * 100)))
        : 5;
      const remainingSec = Math.max(0, totSec - curSec);
      const remLabel = remainingSec > 0 ? `${Math.ceil(remainingSec / 60)}m left` : '';

      const timeFormatted = totSec > 0
        ? `${window.formatMediaTime(curSec)} / ${window.formatMediaTime(totSec)}`
        : `${window.formatMediaTime(curSec)}`;

      const epPrefix = normType === 'tv' && progItem.season_number
        ? `S${String(progItem.season_number).padStart(2, '0')}E${String(progItem.episode_number || 1).padStart(2, '0')}`
        : '';

      cwSubLabel = epPrefix ? `${epPrefix} • ${timeFormatted}` : timeFormatted;

      if (remLabel) {
        progressOverlayHtml = `<div class="cw-progress-overlay">${escapeHtml(remLabel)}</div>`;
      }
      progressTrackHtml = `
        <div class="cw-progress-track">
          <div class="cw-progress-fill" style="width: ${pct}%;"></div>
        </div>
      `;
    }

    const topBadgeLabel = isContinueWatchingRow
      ? 'RESUME'
      : (normType === 'tv' ? 'SERIES' : 'FILM');

    const topRightButtonHtml = isContinueWatchingRow
      ? `<button class="card-remove-btn" type="button" title="Remove from Continue Watching" aria-label="Remove ${escapeHtml(title)} from Continue Watching">
           <svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><line x1="18" y1="6" x2="6" y2="18"></line><line x1="6" y1="6" x2="18" y2="18"></line></svg>
         </button>`
      : `<button class="card-watchlist-btn ${inWatchlist ? 'in-list' : ''}" type="button" title="Toggle Watchlist" aria-label="${inWatchlist ? 'Remove' : 'Add'} ${escapeHtml(title)} ${inWatchlist ? 'from' : 'to'} Watchlist">
           ${bookmarkSvg}
         </button>`;

    const subLineHtml = progItem
      ? `<span style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis;color:#cbd5e1;font-weight:600;">${escapeHtml(cwSubLabel)}</span>`
      : `<span>${escapeHtml([releaseYear, ratingText ? `★ ${ratingText}` : ''].filter(Boolean).join(' • '))}</span>
         <span>${escapeHtml(votesText)}</span>`;

    card.innerHTML = `
      <div class="poster-wrap" ${isContinueWatchingRow ? 'title="Resume playback"' : ''}>
        <img src="${posterUrl}" alt="${escapeHtml(title)}" loading="lazy" />
        <span class="card-badge">${topBadgeLabel}</span>
        ${showStatusBadge ? `<span class="card-status-badge ${computedStatus.cssClass}">${escapeHtml(computedStatus.label)}</span>` : ''}
        ${rankNumber && !progItem ? `<span class="rank-badge">#${rankNumber}</span>` : ''}
        ${topRightButtonHtml}
        ${progressOverlayHtml}
        ${progressTrackHtml}
      </div>
      ${
        hideTitle
          ? ''
          : `<div class="card-info">
              <div class="card-title" title="${escapeHtml(title)}">${escapeHtml(title)}</div>
              <div class="card-sub">${subLineHtml}</div>
              ${isContinueWatchingRow ? `<button class="cw-info-action-btn" type="button">Streams & Details</button>` : ''}
            </div>`
      }
    `;

    const openPrimaryAction = () => {
      if (isContinueWatchingRow && progItem) {
        if (progItem.last_info_hash) {
          const params = new URLSearchParams({ type: normType, tmdb: String(numId) });
          if (normType === 'tv') {
            params.set('season', String(progItem.season_number || 1));
            params.set('episode', String(progItem.episode_number || 1));
          }
          window.location.href = `/watch.html?${params.toString()}`;
        } else {
          window.openMediaModal(normType, numId, progItem.season_number || 1, progItem.episode_number || 1);
        }
      } else {
        window.openMediaModal(
          normType,
          numId,
          progItem?.season_number || 1,
          progItem?.episode_number || 1
        );
      }
    };

    if (isContinueWatchingRow && progItem) {
      const rmBtn = card.querySelector('.card-remove-btn');
      if (rmBtn) {
        rmBtn.addEventListener('click', async (ev) => {
          ev.stopPropagation();
          try {
            const qs = new URLSearchParams({
              mediaType: normType,
              seasonNumber: progItem.season_number || 0,
              episodeNumber: progItem.episode_number || 0
            });
            await window.apiFetch(`/api/progress/${numId}?${qs.toString()}`, { method: 'DELETE' });
            window.watchProgressList = await window.apiFetch('/api/progress').catch(() => []);
            if (window.DiscoveryEngine) {
              await window.DiscoveryEngine.renderAllRows({ useCachedLocal: true });
            }
          } catch (err) {
            showModalError(`Could not remove progress: ${err.message}`);
          }
        });
      }

      const detailsBtn = card.querySelector('.cw-info-action-btn');
      if (detailsBtn) {
        detailsBtn.addEventListener('click', (ev) => {
          ev.stopPropagation();
          window.openMediaModal(normType, numId, progItem.season_number || 1, progItem.episode_number || 1);
        });
      }

      card.querySelector('.poster-wrap').addEventListener('click', openPrimaryAction);
    } else {
      const wlBtn = card.querySelector('.card-watchlist-btn');
      if (wlBtn) {
        wlBtn.addEventListener('click', async (ev) => {
          ev.stopPropagation();
          await window.quickToggleCardWatchlist({ tmdbId: numId, mediaType: normType, title, posterPath, releaseYear, releaseDate }, wlBtn);
        });
      }

      card.addEventListener('click', openPrimaryAction);
    }

    card.addEventListener('keydown', (ev) => {
      if (ev.target !== card) return;
      if (ev.key === 'Enter' || ev.key === ' ') {
        ev.preventDefault();
        openPrimaryAction();
      }
    });

    // Hover/focus details. The visible card clamps the title to two lines and
    // the sub-line only holds year + rating, so the popover carries the full
    // title and the rest of the metadata without either being truncated.
    if (!hideTitle) {
      card.dataset.mhTitle = title;
      card.dataset.mhMeta = [
        releaseYear,
        ratingText ? `★ ${ratingText}` : '',
        normType === 'tv' ? 'Series' : 'Film',
        votesText
      ].filter(Boolean).join('|');
      mhAttachHoverCard(card);
    }

    return card;
  };

  window.quickToggleCardWatchlist = async function(item, btnEl) {
    try {
      const wl = window.userWatchlist || [];
      const exists = wl.some(w => Number(w.tmdb_id) === Number(item.tmdbId) && String(w.media_type).toLowerCase() === String(item.mediaType).toLowerCase());
      if (exists) {
        await window.apiFetch(`/api/watchlist/${item.tmdbId}?mediaType=${item.mediaType}`, { method: 'DELETE' });
        btnEl.classList.remove('in-list');
        btnEl.setAttribute('aria-label', `Add ${item.title || 'title'} to Watchlist`);
        btnEl.innerHTML = `<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><line x1="12" y1="5" x2="12" y2="19"></line><line x1="5" y1="12" x2="19" y2="12"></line></svg>`;
      } else {
        await window.apiFetch('/api/watchlist', {
          method: 'POST',
          body: JSON.stringify(item)
        });
        btnEl.classList.add('in-list');
        btnEl.setAttribute('aria-label', `Remove ${item.title || 'title'} from Watchlist`);
        btnEl.innerHTML = `<svg width="14" height="14" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.5"><polyline points="20 6 9 17 4 12"></polyline></svg>`;
      }
      window.userWatchlist = await window.apiFetch('/api/watchlist').catch(() => []);
      if (window.DiscoveryEngine && document.getElementById('section-watchlist')) {
        await window.DiscoveryEngine.refreshRowById('watchlist');
      }
    } catch (err) {
      showModalError(`Could not update watchlist: ${err.message}`);
    }
  };

  let cachedIsAdmin = null;
  async function resolveModalAdminStatus() {
    if (window.currentUser && typeof window.currentUser.isAdmin === 'boolean') {
      cachedIsAdmin = window.currentUser.isAdmin;
      return cachedIsAdmin;
    }
    const navTv = document.getElementById('navTvControlBtn');
    if (navTv && !navTv.classList.contains('hidden')) {
      cachedIsAdmin = true;
      return true;
    }
    if (cachedIsAdmin !== null) return cachedIsAdmin;
    try {
      const me = await window.apiFetch('/api/auth/me');
      cachedIsAdmin = Boolean(me && me.user && me.user.isAdmin);
    } catch (_) {
      cachedIsAdmin = false;
    }
    return cachedIsAdmin;
  }

  function syncModalTvHandoffButtons() {
    const qBtn = document.getElementById('modalQueueTvBtn');
    const pBtn = document.getElementById('modalDirectPlayTvBtn');
    if (!qBtn && !pBtn) return;
    if (qBtn) { qBtn.textContent = '+ TV Queue'; qBtn.disabled = false; }
    if (pBtn) { pBtn.textContent = '▶ Play on TV'; pBtn.disabled = false; }
    resolveModalAdminStatus().then((isAdmin) => {
      if (qBtn) qBtn.classList.toggle('hidden', !isAdmin);
      if (pBtn) pBtn.classList.toggle('hidden', !isAdmin);
    }).catch(() => {});
  }

  function getModalTvMediaPayload() {
    if (!window.activeMedia) return null;
    const isTv = String(window.activeMedia.mediaType || '').toLowerCase() === 'tv';
    const seasonSel = document.getElementById('modalSeasonSelect');
    const epSel = document.getElementById('modalEpisodeSelect');
    const season = isTv ? Math.max(1, parseInt(seasonSel && seasonSel.value, 10) || window.activeMedia.season || 1) : 0;
    const episode = isTv ? Math.max(1, parseInt(epSel && epSel.value, 10) || window.activeMedia.episode || 1) : 0;
    return {
      tmdbId: Number(window.activeMedia.tmdbId),
      mediaType: isTv ? 'tv' : 'movie',
      title: String(window.activeMedia.title || 'Untitled').slice(0, 200),
      ...(isTv ? { season, episode } : {})
    };
  }

  window.queueCurrentMediaOnTv = async function() {
    const payload = getModalTvMediaPayload();
    const btn = document.getElementById('modalQueueTvBtn');
    if (!payload || !btn) return;
    btn.disabled = true;
    btn.textContent = 'Queuing…';
    try {
      await window.apiFetch('/api/tv/control/queue', {
        method: 'POST',
        body: JSON.stringify(payload)
      });
      btn.textContent = 'Queued ✓';
      if (window.MHUtil && typeof window.MHUtil.toast === 'function') {
        window.MHUtil.toast(`Added "${payload.title}" to TV Queue.`, 'ok');
      }
      setTimeout(() => { btn.textContent = '+ TV Queue'; btn.disabled = false; }, 2200);
    } catch (err) {
      btn.textContent = 'Queue Failed';
      if (window.MHUtil && typeof window.MHUtil.toast === 'function') {
        window.MHUtil.toast(err.message || 'Could not add to TV Queue', 'bad');
      }
      setTimeout(() => { btn.textContent = '+ TV Queue'; btn.disabled = false; }, 2200);
    }
  };

  window.playCurrentMediaOnTv = async function() {
    const payload = getModalTvMediaPayload();
    const btn = document.getElementById('modalDirectPlayTvBtn');
    if (!payload || !btn) return;
    btn.disabled = true;
    btn.textContent = 'Sending…';
    try {
      await window.apiFetch('/api/tv/control/devices/all/command', {
        method: 'POST',
        body: JSON.stringify({ command: 'play', ...payload })
      });
      btn.textContent = 'Sent to TV ✓';
      if (window.MHUtil && typeof window.MHUtil.toast === 'function') {
        window.MHUtil.toast(`Sent "${payload.title}" to TV.`, 'ok');
      }
      setTimeout(() => { btn.textContent = '▶ Play on TV'; btn.disabled = false; }, 2200);
    } catch (err) {
      btn.textContent = 'Send Failed';
      if (window.MHUtil && typeof window.MHUtil.toast === 'function') {
        window.MHUtil.toast(err.message || 'Could not send to TV', 'bad');
      }
      setTimeout(() => { btn.textContent = '▶ Play on TV'; btn.disabled = false; }, 2200);
    }
  };

  window.openMediaModal = async function(mediaType, tmdbId, preferredSeason = 1, preferredEpisode = 1) {
    if (!document.getElementById('mediaModal')) ensureModalDOM();
    syncModalTvHandoffButtons();
    const seq = ++modalOpenSeq;
    if (modalSwarmPollInterval) {
      clearInterval(modalSwarmPollInterval);
      modalSwarmPollInterval = null;
    }

    const modal = document.getElementById('mediaModal');
    const wasHidden = modal.classList.contains('hidden');
    modal.classList.remove('hidden');
    window.mhRegisterOverlay('mediaModal', () => window.closeMediaModal());
    if (wasHidden) {
      if (window.MHUtil && typeof window.MHUtil.lockScroll === 'function') {
        modalUnlockScroll = window.MHUtil.lockScroll();
      } else {
        document.body.classList.add('scroll-locked');
      }
    }
    if (typeof modalReleaseFocus === 'function') {
      modalReleaseFocus({ restore: false });
      modalReleaseFocus = null;
    }
    if (window.MHUtil && typeof window.MHUtil.trapFocus === 'function') {
      const closeBtn = Array.from(modal.querySelectorAll('button')).find(b => b.textContent.trim() === 'Close') || modal.querySelector('button');
      modalReleaseFocus = window.MHUtil.trapFocus(modal, {
        initialFocus: closeBtn,
        onEscape: () => {
          if (window.mhIsTopOverlay('mediaModal')) window.closeMediaModal();
        }
      });
    }
    document.getElementById('appShell')?.classList.add('modal-blurred');

    document.getElementById('streamListContainer').innerHTML = '';
    document.getElementById('modalCastContainer').innerHTML = '';
    document.getElementById('similarTitlesRow').innerHTML = '';
    document.getElementById('modalExternalRatings').innerHTML = '';
    document.getElementById('trailerEmbedContainer').classList.add('hidden');
    document.getElementById('trailerEmbedContainer').innerHTML = '';
    document.getElementById('watchTrailerBtn').classList.add('hidden');
    document.getElementById('anilistRelationsBlock').classList.add('hidden');
    document.getElementById('manualSubtitleDrawer').classList.add('hidden');
    document.getElementById('streamStatusText').textContent = 'Loading local warehouse metadata...';

    refreshModalDriveSelector();

    try {
      const payload = await window.apiFetch(`/api/media/${mediaType}/${tmdbId}/enriched`);
      if (seq !== modalOpenSeq) return;
      const details = payload.details || {};
      const credits = payload.credits || { cast: [], crew: [] };
      const similar = payload.similar || [];

      const title = details.title || details.name || 'Untitled';
      const rawDate = details.release_date || details.first_air_date || '';
      const releaseYear = rawDate.slice(0, 4);
      const runtimeStr = details.runtime
        ? `${details.runtime}m`
        : (details.number_of_seasons ? `${details.number_of_seasons} Seasons` : '');
      const weightedScore = (details.weightedRating || details.vote_average || 0).toFixed(1);

      window.activeMedia = {
        tmdbId: parseInt(tmdbId, 10),
        mediaType,
        title,
        releaseDate: rawDate,
        releaseYear,
        posterPath: details.poster_path || null,
        backdropPath: details.backdrop_path || null,
        youtubeTrailerKey: payload.youtubeTrailerKey || null,
        seasons: details.seasons || []
      };

      document.getElementById('modalHeroBanner').style.backgroundImage = details.backdrop_path
        ? `url('https://image.tmdb.org/t/p/w1280${details.backdrop_path}')`
        : 'none';

      document.getElementById('modalPosterImg').src = details.poster_path
        ? `https://image.tmdb.org/t/p/w342${details.poster_path}`
        : NO_POSTER;

      document.getElementById('modalMediaTitle').textContent = title;
      document.getElementById('modalMediaSub').textContent =
        [releaseYear, mediaType.toUpperCase(), runtimeStr, `★ ${weightedScore} (${(details.vote_count || 0).toLocaleString()} votes)`]
          .filter(Boolean)
          .join(' • ');
      document.getElementById('modalMediaOverview').textContent = details.overview || '';

      const extBar = document.getElementById('modalExternalRatings');
      const chips = [];
      const relStatus = typeof window.getMediaReleaseStatus === 'function'
        ? window.getMediaReleaseStatus({ ...details, media_type: mediaType })
        : null;
      if (relStatus) {
        chips.push(`<span class="rating-chip ${relStatus.cssClass}" style="position:static;">${escapeHtml(relStatus.label)}</span>`);
      }

      const progEntry = (window.watchProgressList || []).find(
        p => Number(p.tmdb_id) === Number(tmdbId) && String(p.media_type).toLowerCase() === String(mediaType).toLowerCase()
      );
      if (progEntry) {
        const tStr = progEntry.total_duration_sec > 0
          ? `${window.formatMediaTime(progEntry.current_time_sec)} / ${window.formatMediaTime(progEntry.total_duration_sec)}`
          : window.formatMediaTime(progEntry.current_time_sec);
        chips.push(`<span class="rating-chip" style="background:rgba(229,9,20,0.2);border-color:rgba(229,9,20,0.5);color:#fca5a5;">Progress: ${escapeHtml(tStr)}</span>`);
      }

      if (details.status && mediaType === 'tv') {
        chips.push(`<span class="rating-chip">${escapeHtml(details.status)}</span>`);
      }
      if (payload.omdb?.rated) {
        chips.push(`<span class="rating-chip">${escapeHtml(payload.omdb.rated)}</span>`);
      }
      if (payload.omdb?.imdbRating) {
        chips.push(`<span class="rating-chip imdb">IMDb ${escapeHtml(payload.omdb.imdbRating)}</span>`);
      }
      if (payload.omdb?.metascore) {
        chips.push(`<span class="rating-chip meta">Metascore ${escapeHtml(payload.omdb.metascore)}</span>`);
      }
      if (payload.anilist?.averageScore) {
        chips.push(`<span class="rating-chip anilist">AniList ${escapeHtml(payload.anilist.averageScore)} • ${payload.anilist.totalEpisodes || '?'} Eps</span>`);
      }
      extBar.innerHTML = chips.join('');

      if (window.activeMedia.youtubeTrailerKey) {
        document.getElementById('watchTrailerBtn').classList.remove('hidden');
      }

      document.getElementById('modalGenreBadges').innerHTML = (details.genres || [])
        .map(g => `<span class="prop-tag">${escapeHtml(g.name)}</span>`)
        .join('');

      const castBox = document.getElementById('modalCastContainer');
      const directors = (credits.crew || []).filter(c => c.job === 'Director').slice(0, 2);
      const topCast = (credits.cast || []).slice(0, 8);
      castBox.innerHTML = '';

      const handlePersonClick = (personId, personName) => {
        if (window.MHWebV2 && typeof window.MHWebV2.openFilmography === 'function'
            && window.MHWebV2.openFilmography(personId, personName)) {
          return;
        }
        if (typeof window.executeSmartSearch === 'function' && document.getElementById('searchInput')) {
          window.closeMediaModal();
          document.getElementById('searchInput').value = personName;
          window.executeSmartSearch(personName, personId, true, false);
        } else {
          window.location.href = `/search.html?personId=${personId}&name=${encodeURIComponent(personName)}`;
        }
      };

      const personImg = (p) => {
        const src = (p && p.profile_path) ? `https://image.tmdb.org/t/p/w185${p.profile_path}` : '';
        if (!src) return `<span class="cast-avatar-init">${escapeHtml((p && p.name || '?')[0].toUpperCase())}</span>`;
        return `<img src="${src}" alt="" loading="lazy" onerror="this.style.display='none';this.nextElementSibling.style.display='flex';" /><span class="cast-avatar-init" style="display:none;">${escapeHtml((p && p.name || '?')[0].toUpperCase())}</span>`;
      };

      for (const d of directors) {
        const pill = document.createElement('button');
        pill.className = 'cast-pill cast-pill-dir';
        pill.innerHTML = `
          <span class="cast-avatar">${personImg(d)}</span>
          <span class="cast-pill-text"><span class="role-tag">DIR</span>${escapeHtml(d.name)}</span>
        `;
        pill.onclick = () => handlePersonClick(d.id, d.name);
        castBox.appendChild(pill);
      }
      for (const c of topCast) {
        const pill = document.createElement('button');
        pill.className = 'cast-pill';
        pill.innerHTML = `
          <span class="cast-avatar">${personImg(c)}</span>
          <span class="cast-pill-text"><span class="role-tag">CAST</span>${escapeHtml(c.name)}</span>
        `;
        pill.onclick = () => handlePersonClick(c.id, c.name);
        castBox.appendChild(pill);
      }

      if (payload.anilist?.relations?.length) {
        const aniBlock = document.getElementById('anilistRelationsBlock');
        const aniListEl = document.getElementById('anilistRelationsList');
        aniBlock.classList.remove('hidden');
        aniListEl.innerHTML = '';
        for (const rel of payload.anilist.relations) {
          const btn = document.createElement('button');
          btn.type = 'button';
          btn.className = 'cast-pill';
          btn.dataset.anilistQuery = rel.title || '';
          btn.innerHTML = `<span class="role-tag">${escapeHtml(rel.relationType)}</span>${escapeHtml(rel.title)}`;
          btn.addEventListener('click', () => {
            window.location.href = `/search.html?q=${encodeURIComponent(rel.title || '')}`;
          });
          aniListEl.appendChild(btn);
        }
      }

      const simRow = document.getElementById('similarTitlesRow');
      simRow.innerHTML = '';
      for (const sim of similar) {
        const sDate = sim.release_date || sim.first_air_date || '';
        const sCard = window.createModernPosterCard({
          tmdbId: sim.id,
          mediaType: sim.media_type || mediaType,
          title: sim.title || sim.name || 'Untitled',
          posterPath: sim.poster_path,
          releaseDate: sDate,
          releaseYear: sDate.slice(0, 4),
          ratingText: (sim.weightedRating || sim.vote_average || 0).toFixed(1),
          votesText: `${Math.round((sim.vote_count || 0) / 100) / 10}k`
        });
        simRow.appendChild(sCard);
      }

      window.updateWatchlistButtonState();
      await window.loadManualSubtitlesList(seq);
      if (seq !== modalOpenSeq) return;

      const tvBox = document.getElementById('tvEpisodeSelectors');
      if (mediaType === 'tv') {
        const seasonSel = document.getElementById('tvSeasonSelect');
        const epSel = document.getElementById('tvEpisodeSelect');
        seasonSel.innerHTML = '';
        const allSeasons = Array.isArray(details.seasons) ? details.seasons : [];
        let validSeasons = allSeasons.filter(s => s.season_number > 0);
        if (!validSeasons.length && allSeasons.length) {
          validSeasons = allSeasons.filter(s => s.season_number >= 0);
        }

        if (validSeasons.length > 0) {
          tvBox.classList.remove('hidden');
          for (const s of validSeasons) {
            const opt = document.createElement('option');
            opt.value = s.season_number;
            opt.textContent = `Season ${s.season_number} (${s.episode_count || 0} Episodes)`;
            seasonSel.appendChild(opt);
          }
          const wantedSeason = String(preferredSeason);
          seasonSel.value = validSeasons.some(s => String(s.season_number) === wantedSeason)
            ? wantedSeason
            : String(validSeasons[0].season_number);
          await window.handleSeasonChange(preferredEpisode, seq);
        } else {
          tvBox.classList.add('hidden');
          epSel.innerHTML = '';
          document.getElementById('streamStatusText').textContent = 'No season metadata listed — searching streams...';
          await window.fetchStreamsForCurrentMedia(false, seq);
        }
      } else {
        tvBox.classList.add('hidden');
        await window.fetchStreamsForCurrentMedia(false, seq);
      }

      if (seq !== modalOpenSeq || modal.classList.contains('hidden')) return;
      if (modalSwarmPollInterval) clearInterval(modalSwarmPollInterval);
      modalSwarmPollInterval = setInterval(pollActiveModalSwarms, 2500);
    } catch (err) {
      if (seq !== modalOpenSeq) return;
      document.getElementById('streamStatusText').textContent = `Error: ${err.message}`;
    }
  };

  window.closeMediaModal = function() {
    modalOpenSeq++;
    const modal = document.getElementById('mediaModal');
    if (modal) modal.classList.add('hidden');
    window.mhUnregisterOverlay('mediaModal');
    const trailer = document.getElementById('trailerEmbedContainer');
    if (trailer) trailer.innerHTML = '';
    if (typeof modalReleaseFocus === 'function') {
      modalReleaseFocus();
      modalReleaseFocus = null;
    }
    if (typeof modalUnlockScroll === 'function') {
      modalUnlockScroll();
      modalUnlockScroll = null;
    } else {
      document.body.classList.remove('scroll-locked');
    }
    document.getElementById('appShell')?.classList.remove('modal-blurred');
    if (modalSwarmPollInterval) {
      clearInterval(modalSwarmPollInterval);
      modalSwarmPollInterval = null;
    }
  };

  window.toggleYoutubeTrailer = function() {
    if (!window.activeMedia?.youtubeTrailerKey) return;
    const wrap = document.getElementById('trailerEmbedContainer');
    if (!wrap.classList.contains('hidden')) {
      wrap.classList.add('hidden');
      wrap.innerHTML = '';
    } else {
      wrap.classList.remove('hidden');
      wrap.innerHTML = `<iframe src="https://www.youtube.com/embed/${encodeURIComponent(window.activeMedia.youtubeTrailerKey)}?autoplay=1&rel=0" allow="autoplay; encrypted-media; fullscreen" allowfullscreen></iframe>`;
    }
  };

  window.toggleSubtitleDrawer = function() {
    document.getElementById('manualSubtitleDrawer')?.classList.toggle('hidden');
  };

  window.loadManualSubtitlesList = async function(seq = modalOpenSeq) {
    if (!window.activeMedia) return;
    const listEl = document.getElementById('manualSubList');
    try {
      const subs = await window.apiFetch(`/api/subtitles/manual/${window.activeMedia.mediaType}/${window.activeMedia.tmdbId}`);
      if (seq !== modalOpenSeq) return;
      listEl.innerHTML = '';
      if (!subs || !subs.length) {
        listEl.innerHTML = `<span style="color: var(--text-muted);">No manual subtitles uploaded for this title.</span>`;
        return;
      }
      for (const s of subs) {
        const row = document.createElement('div');
        row.style.cssText = 'display: flex; justify-content: space-between; align-items: center; background: var(--bg-secondary); padding: 0.45rem 0.75rem; border-radius: 6px; border: 1px solid var(--border-color);';
        const info = document.createElement('span');
        info.innerHTML = `<strong>${escapeHtml(s.label)}</strong> ${s.season_number ? `(S${s.season_number}E${s.episode_number})` : '(All Streams)'}`;
        const delBtn = document.createElement('button');
        delBtn.className = 'btn btn-danger btn-sm';
        delBtn.type = 'button';
        delBtn.textContent = 'Delete';
        delBtn.addEventListener('click', () => window.deleteManualSubtitle(s.id));
        row.appendChild(info);
        row.appendChild(delBtn);
        listEl.appendChild(row);
      }
    } catch (_) {}
  };

  window.uploadManualSubtitleForCurrent = async function() {
    if (!window.activeMedia) return;
    const fileInput = document.getElementById('manualSubFileInput');
    const langSelect = document.getElementById('manualSubLanguageSelect');
    if (!fileInput.files || !fileInput.files.length) {
      return showModalError('Select a .srt or .vtt subtitle file first.');
    }

    const file = fileInput.files[0];
    const content = await file.text();
    const language = langSelect.value;
    const label = langSelect.options[langSelect.selectedIndex].text;
    const seasonNumber = window.activeMedia.mediaType === 'tv' ? parseInt(document.getElementById('tvSeasonSelect').value || '0', 10) : 0;
    const episodeNumber = window.activeMedia.mediaType === 'tv' ? parseInt(document.getElementById('tvEpisodeSelect').value || '0', 10) : 0;

    try {
      await window.apiFetch('/api/subtitles/manual', {
        method: 'POST',
        body: JSON.stringify({
          tmdbId: window.activeMedia.tmdbId,
          mediaType: window.activeMedia.mediaType,
          seasonNumber,
          episodeNumber,
          language,
          label,
          content
        })
      });
      fileInput.value = '';
      await window.loadManualSubtitlesList();
    } catch (err) {
      showModalError('Upload failed: ' + err.message);
    }
  };

  window.deleteManualSubtitle = async function(id) {
    try {
      await window.apiFetch(`/api/subtitles/manual/${id}`, { method: 'DELETE' });
      await window.loadManualSubtitlesList();
    } catch (err) {
      showModalError('Delete failed: ' + err.message);
    }
  };

  window.handleSeasonChange = async function(preferredEpisode = 1, seq = modalOpenSeq) {
    if (!window.activeMedia || window.activeMedia.mediaType !== 'tv') return;
    const seasonNum = parseInt(document.getElementById('tvSeasonSelect').value, 10) || 1;
    const epSelect = document.getElementById('tvEpisodeSelect');
    epSelect.innerHTML = '';

    try {
      const seasonData = await window.apiFetch(`/api/tmdb/tv/${window.activeMedia.tmdbId}/season/${seasonNum}`);
      if (seq !== modalOpenSeq) return;
      const episodes = seasonData.episodes || [];
      if (episodes.length > 0) {
        for (const ep of episodes) {
          const opt = document.createElement('option');
          opt.value = ep.episode_number;
          opt.textContent = `Episode ${ep.episode_number} — ${ep.name || 'Untitled'}`;
          epSelect.appendChild(opt);
        }
        const wantedEp = String(preferredEpisode);
        epSelect.value = episodes.some(ep => String(ep.episode_number) === wantedEp)
          ? wantedEp
          : String(episodes[0].episode_number);
      } else {
        const opt = document.createElement('option');
        opt.value = String(preferredEpisode || 1);
        opt.textContent = `Episode ${preferredEpisode || 1}`;
        epSelect.appendChild(opt);
      }
      await window.fetchStreamsForCurrentMedia(false, seq);
    } catch (err) {
      if (seq !== modalOpenSeq) return;
      const opt = document.createElement('option');
      opt.value = String(preferredEpisode || 1);
      opt.textContent = `Episode ${preferredEpisode || 1} (metadata unavailable)`;
      epSelect.appendChild(opt);
      await window.fetchStreamsForCurrentMedia(false, seq);
    }
  };

  window.updateWatchlistButtonState = function() {
    if (!window.activeMedia) return;
    const wl = window.userWatchlist || [];
    const exists = wl.some(w => Number(w.tmdb_id) === Number(window.activeMedia.tmdbId) && String(w.media_type).toLowerCase() === String(window.activeMedia.mediaType).toLowerCase());
    const btn = document.getElementById('watchlistToggleBtn');
    if (btn) btn.textContent = exists ? 'In Watchlist' : 'Add to Watchlist';
  };

  window.toggleCurrentWatchlist = async function() {
    if (!window.activeMedia) return;
    try {
      const wl = window.userWatchlist || [];
      const exists = wl.some(w => Number(w.tmdb_id) === Number(window.activeMedia.tmdbId) && String(w.media_type).toLowerCase() === String(window.activeMedia.mediaType).toLowerCase());
      if (exists) {
        await window.apiFetch(`/api/watchlist/${window.activeMedia.tmdbId}?mediaType=${window.activeMedia.mediaType}`, { method: 'DELETE' });
      } else {
        await window.apiFetch('/api/watchlist', {
          method: 'POST',
          body: JSON.stringify({
            tmdbId: window.activeMedia.tmdbId,
            mediaType: window.activeMedia.mediaType,
            title: window.activeMedia.title,
            posterPath: window.activeMedia.posterPath,
            releaseYear: window.activeMedia.releaseYear,
            releaseDate: window.activeMedia.releaseDate || ''
          })
        });
      }
      window.userWatchlist = await window.apiFetch('/api/watchlist').catch(() => []);
      window.updateWatchlistButtonState();
      if (window.DiscoveryEngine && document.getElementById('section-watchlist')) {
        await window.DiscoveryEngine.refreshRowById('watchlist');
      }
    } catch (err) {
      showModalError(`Could not update watchlist: ${err.message}`);
    }
  };

  window.fetchStreamsForCurrentMedia = async function(forceLive = false, seq = modalOpenSeq) {
    if (!window.activeMedia) return;
    const statusEl = document.getElementById('streamStatusText');
    const includeDormant = document.getElementById('includeDormantToggle').checked;

    const params = new URLSearchParams({
      title: window.activeMedia.title,
      year: window.activeMedia.releaseYear,
      includeDormant: String(includeDormant)
    });

    if (window.activeMedia.mediaType === 'tv') {
      params.set('season', document.getElementById('tvSeasonSelect').value || '1');
      params.set('episode', document.getElementById('tvEpisodeSelect').value || '1');
    }

    statusEl.textContent = forceLive ? 'Querying indexers (usually under 10s)...' : 'Checking local cache...';

    try {
      const mode = forceLive ? 'live' : 'cached';
      const data = await window.apiFetch(`/api/source/${window.activeMedia.mediaType}/${window.activeMedia.tmdbId}/${mode}?${params.toString()}`);
      if (seq !== modalOpenSeq) return;
      window.activeStreams = data.streams || [];

      if (!window.activeStreams.length && !forceLive) {
        return window.fetchStreamsForCurrentMedia(true, seq);
      }

      const warning = data.warning ? ` — ${data.warning}` : '';
      statusEl.textContent = `${window.activeStreams.length} streams available (${data.timeMs ?? 0}ms)${warning}`;
      window.renderStreamRows();
      pollActiveModalSwarms();
    } catch (err) {
      if (seq !== modalOpenSeq) return;
      statusEl.textContent = `Search failed: ${err.message}`;
    }
  };

  window.renderStreamRows = function() {
    const container = document.getElementById('streamListContainer');
    container.innerHTML = '';
    const streams = window.activeStreams || [];

    if (!streams.length) {
      container.innerHTML = `<div style="color: var(--text-muted); padding: 1rem; font-size: 0.86rem;">No active streams found. Try Deep Search or ticking Include 0-Seeder Swarms.</div>`;
      return;
    }

    const season = window.activeMedia.mediaType === 'tv' ? parseInt(document.getElementById('tvSeasonSelect').value, 10) || 1 : 0;
    const episode = window.activeMedia.mediaType === 'tv' ? parseInt(document.getElementById('tvEpisodeSelect').value, 10) || 1 : 0;

    const progList = window.watchProgressList || [];
    const savedEntry = progList.find(
      p => Number(p.tmdb_id) === Number(window.activeMedia.tmdbId)
        && String(p.media_type).toLowerCase() === String(window.activeMedia.mediaType).toLowerCase()
        && p.last_info_hash
        && (window.activeMedia.mediaType !== 'tv' || (Number(p.season_number) === season && Number(p.episode_number) === episode))
    );
    const recentHash = savedEntry ? savedEntry.last_info_hash.toLowerCase() : null;
    const qMap = window.qbitMap || new Map();

    for (const s of streams) {
      const hash = (s.info_hash || '').toLowerCase();
      const qbitItem = qMap.get(hash);
      const isDownloaded = qbitItem && qbitItem.progress >= 1;
      const isRemuxing = isDownloaded && (qbitItem.remuxStatus === 'remuxing' || qbitItem.remuxStatus === 'inspecting');
      const isLocalReady = isDownloaded && !isRemuxing;
      const isDownloading = qbitItem && qbitItem.progress < 1;
      const showInlineBar = isDownloading || isRemuxing;
      const isPerm = qbitItem && qbitItem.isPermanent;

      const dlPct = qbitItem ? Math.round(qbitItem.progress * 100) : 0;
      const remuxPct = qbitItem?.remuxProgressPct ?? 0;
      const activeBarPct = isRemuxing ? remuxPct : dlPct;

      let statusLabelText = '';
      if (qbitItem) {
        if (isRemuxing) {
          statusLabelText = `Remuxing Video & Audio (${remuxPct}% Complete)...`;
        } else if (isLocalReady) {
          statusLabelText = qbitItem.remuxStatus === 'ready' ? 'Ready on Server Disk (Remuxed MP4)' : 'Ready on Server Disk';
        } else {
          statusLabelText = `Downloading ${dlPct}%`;
        }
      }

      const isRecent = recentHash === hash;
      const qual = s.quality || parseQualityFallback(s.release_title);
      const qualClass = qual === '2160p' ? 'quality-4k' : (qual === '1080p' || qual === '720p' ? 'quality-hd' : '');

      const row = document.createElement('div');
      row.className = 'stream-row';
      if (isRecent) row.style.borderColor = 'rgba(229, 9, 20, 0.65)';
      row.setAttribute('data-stream-hash', hash);

      row.innerHTML = `
        <div class="stream-meta">
          <div class="stream-title">${escapeHtml(s.release_title)}</div>
          <div class="stream-badges">
            ${isRecent ? '<span class="prop-tag" style="background: var(--accent); color: #fff; border-color: var(--accent);">LAST USED</span>' : ''}
            ${isPerm ? '<span class="prop-tag" style="background: rgba(37,99,235,0.2); color: #93c5fd;">PERMANENT</span>' : ''}
            <span class="prop-tag ${qualClass}">${escapeHtml(qual)}</span>
            <span class="prop-tag seeds">${s.seeders || 0} Seeds</span>
            <span class="prop-tag">${formatBytes(s.size_bytes)}</span>
            <span class="prop-tag">${escapeHtml(s.source_indexer || 'Indexer')}</span>
            <span class="swarm-telemetry-pill hidden" data-swarm-pill="${escapeHtml(hash)}"></span>
            <span class="qbit-pct-text" data-hash="${escapeHtml(hash)}" style="font-size: 0.75rem; color: ${isRemuxing ? '#c084fc' : '#93c5fd'}; font-weight: 700;">
              ${escapeHtml(statusLabelText)}
            </span>
          </div>
          <div class="qbit-inline-progress ${showInlineBar ? '' : 'hidden'}" data-bar-wrap="${escapeHtml(hash)}">
            <div class="qbit-progress-fill ${isRemuxing ? 'is-remuxing' : ''}" data-bar-fill="${escapeHtml(hash)}" style="width: ${activeBarPct}%;"></div>
          </div>
        </div>
        <div class="stream-actions" data-actions-hash="${escapeHtml(hash)}" style="display: flex; flex-wrap: wrap; gap: 0.45rem;"></div>
      `;

      const actionsEl = row.querySelector('.stream-actions');
      const playBtn = document.createElement('button');
      playBtn.type = 'button';
      playBtn.className = isLocalReady ? 'btn btn-local btn-sm' : 'btn btn-primary btn-sm';
      playBtn.textContent = isLocalReady ? 'Play Local File' : 'Play Stream';
      playBtn.addEventListener('click', () => window.selectStreamAndWatch(hash, Boolean(isLocalReady), season, episode));
      actionsEl.appendChild(playBtn);

      const saveOrPinBtn = document.createElement('button');
      saveOrPinBtn.type = 'button';
      saveOrPinBtn.className = 'btn btn-secondary btn-sm';
      if (!qbitItem) {
        saveOrPinBtn.textContent = 'Save to Server';
        saveOrPinBtn.addEventListener('click', () => window.dispatchToQbit(s.magnet_url || '', hash));
      } else {
        saveOrPinBtn.textContent = isPerm ? 'Unpin Permanent' : 'Pin Permanent';
        saveOrPinBtn.addEventListener('click', () => window.toggleTorrentPermanent(hash, !isPerm));
      }
      actionsEl.appendChild(saveOrPinBtn);

      const shareBtn = document.createElement('button');
      shareBtn.type = 'button';
      shareBtn.className = 'btn btn-secondary btn-sm';
      shareBtn.textContent = 'Share 24h Link';
      shareBtn.addEventListener('click', () => window.generateShareLink(hash, Boolean(isLocalReady), season, episode, shareBtn));
      actionsEl.appendChild(shareBtn);

      container.appendChild(row);
    }
  };

  async function pollActiveModalSwarms() {
    const modal = document.getElementById('mediaModal');
    if (!modal || modal.classList.contains('hidden')) return;

    try {
      const qList = await window.apiFetch('/api/qbit/status').catch(() => []);
      if (!window.qbitMap) window.qbitMap = new Map();
      for (const t of qList) {
        window.qbitMap.set(t.hash, t);
        const dlPct = Math.round((t.progress || 0) * 100);
        const isDownloaded = t.progress >= 1;
        const isRemuxing = isDownloaded && (t.remuxStatus === 'remuxing' || t.remuxStatus === 'inspecting');
        const remuxPct = t.remuxProgressPct ?? 0;

        let labelText = '';
        if (isRemuxing) {
          labelText = `Remuxing Video & Audio (${remuxPct}% Complete)...`;
        } else if (isDownloaded) {
          labelText = t.remuxStatus === 'ready' ? 'Ready on Server Disk (Remuxed MP4)' : 'Ready on Server Disk';
        } else {
          labelText = `Downloading ${dlPct}%`;
        }

        document.querySelectorAll(`.qbit-pct-text[data-hash="${t.hash}"]`).forEach(el => {
          el.textContent = labelText;
          el.style.color = isRemuxing ? '#c084fc' : (isDownloaded ? '#6ee7b7' : '#93c5fd');
        });
        document.querySelectorAll(`[data-bar-wrap="${t.hash}"]`).forEach(wrap => {
          wrap.classList.toggle('hidden', isDownloaded && !isRemuxing);
        });
        document.querySelectorAll(`[data-bar-fill="${t.hash}"]`).forEach(fill => {
          fill.classList.toggle('is-remuxing', isRemuxing);
          fill.style.width = `${isRemuxing ? remuxPct : dlPct}%`;
        });
        const pill = document.querySelector(`[data-swarm-pill="${t.hash}"]`);
        if (pill && t.dlspeed > 0 && !isDownloaded) {
          pill.classList.remove('hidden');
          pill.textContent = `${formatBytes(t.dlspeed)}/s DL`;
        } else if (pill && isDownloaded) {
          pill.classList.add('hidden');
        }
      }
    } catch (_) {}
  }

  window.toggleTorrentPermanent = async function(infoHash, makePerm) {
    if (!window.activeMedia) return;
    try {
      await window.apiFetch('/api/torrents/permanent', {
        method: 'POST',
        body: JSON.stringify({
          infoHash,
          tmdbId: window.activeMedia.tmdbId,
          mediaType: window.activeMedia.mediaType,
          title: window.activeMedia.title,
          isPermanent: makePerm
        })
      });
      await pollActiveModalSwarms();
      window.renderStreamRows();
    } catch (err) {
      alert(err.message);
    }
  };

  // navigator.clipboard only exists on secure origins (https/localhost); plain-http LAN addresses need the execCommand fallback
  window.mhCopyText = function(text) {
    const legacy = () => {
      const ta = document.createElement('textarea');
      ta.value = text;
      ta.setAttribute('readonly', '');
      ta.style.cssText = 'position:fixed;top:0;left:0;opacity:0;pointer-events:none;';
      document.body.appendChild(ta);
      ta.select();
      ta.setSelectionRange(0, text.length);
      let ok = false;
      try { ok = document.execCommand('copy'); } catch (_) {}
      ta.remove();
      return ok;
    };
    if (navigator.clipboard && window.isSecureContext) {
      return navigator.clipboard.writeText(text).then(() => true).catch(legacy);
    }
    return Promise.resolve(legacy());
  };

  window.flashCopyButton = function(btn, ok) {
    if (!btn) return;
    const original = btn.dataset.label || (btn.dataset.label = btn.textContent);
    btn.textContent = ok ? 'Copied' : 'Copy failed';
    clearTimeout(btn._copyTimer);
    btn._copyTimer = setTimeout(() => { btn.textContent = original; }, 1800);
  };

  window.generateShareLink = async function(infoHash, isLocal, seasonNumber, episodeNumber, btn) {
    if (!window.activeMedia) return;
    const rawPassword = prompt('Optional password for this 24-hour single-use link (leave blank for none):');
    if (rawPassword === null) return;
    const password = rawPassword;
    try {
      const res = await window.apiFetch('/api/share/create', {
        method: 'POST',
        body: JSON.stringify({
          tmdbId: window.activeMedia.tmdbId,
          mediaType: window.activeMedia.mediaType,
          seasonNumber,
          episodeNumber,
          title: window.activeMedia.title,
          infoHash,
          isLocal,
          password,
          maxViews: 1
        })
      });
      const fullUrl = `${window.location.origin}${res.shareUrl}`;
      const ok = await window.mhCopyText(fullUrl);
      window.flashCopyButton(btn, ok);
    } catch (err) {
      alert('Failed to create share link: ' + err.message);
    }
  };

  window.selectStreamAndWatch = async function(infoHash, isLocal, seasonNumber = 0, episodeNumber = 0) {
    if (!window.activeMedia) return;
    const sNum = window.activeMedia.mediaType === 'tv' ? parseInt(seasonNumber, 10) || 1 : 0;
    const eNum = window.activeMedia.mediaType === 'tv' ? parseInt(episodeNumber, 10) || 1 : 0;

    const progList = window.watchProgressList || [];
    const existing = progList.find(
      p => Number(p.tmdb_id) === Number(window.activeMedia.tmdbId) && p.media_type === window.activeMedia.mediaType && p.season_number === sNum && p.episode_number === eNum
    );

    try {
      localStorage.setItem(
        `mh_stream_${window.activeMedia.mediaType}_${window.activeMedia.tmdbId}`,
        JSON.stringify({ infoHash: infoHash.toLowerCase(), isLocal: Boolean(isLocal), updatedAt: Date.now() })
      );
    } catch (_) {}

    try {
      await window.apiFetch('/api/progress', {
        method: 'POST',
        body: JSON.stringify({
          tmdbId: window.activeMedia.tmdbId,
          mediaType: window.activeMedia.mediaType,
          seasonNumber: sNum,
          episodeNumber: eNum,
          title: window.activeMedia.title,
          posterPath: window.activeMedia.posterPath,
          backdropPath: window.activeMedia.backdropPath,
          currentTimeSec: existing ? existing.current_time_sec : 0,
          totalDurationSec: existing ? existing.total_duration_sec : 0,
          lastInfoHash: infoHash.toLowerCase()
        })
      });
    } catch (_) {}

    const params = new URLSearchParams({ type: window.activeMedia.mediaType, tmdb: String(window.activeMedia.tmdbId) });
    if (window.activeMedia.mediaType === 'tv') {
      params.set('season', String(sNum));
      params.set('episode', String(eNum));
    }
    window.location.href = `/watch.html?${params.toString()}`;
  };

  window.dispatchToQbit = async function(magnetUrl, infoHash) {
    const makePermanent = document.getElementById('makePermanentToggle')?.checked || false;
    const driveId = document.getElementById('modalTargetDriveSelect')?.value || '';
    try {
      await window.apiFetch('/api/dispatch/qbittorrent', {
        method: 'POST',
        body: JSON.stringify({
          magnetUrl,
          infoHash,
          makePermanent,
          driveId,
          tmdbId: window.activeMedia?.tmdbId,
          mediaType: window.activeMedia?.mediaType,
          title: window.activeMedia?.title
        })
      });
      await pollActiveModalSwarms();
      window.renderStreamRows();
    } catch (err) {
      alert(err.message);
    }
  };

  function parseQualityFallback(title = '') {
    if (/2160p|4k|uhd/i.test(title)) return '2160p';
    if (/1080p/i.test(title)) return '1080p';
    if (/720p/i.test(title)) return '720p';
    return 'SD';
  }

  function formatBytes(bytes) {
    const b = parseInt(bytes, 10) || 0;
    if (b === 0) return '0 B';
    const units = ['B', 'KB', 'MB', 'GB', 'TB'];
    const i = Math.floor(Math.log(b) / Math.log(1024));
    return `${(b / Math.pow(1024, i)).toFixed(i > 1 ? 2 : 0)} ${units[i]}`;
  }

  function escapeHtml(str) {
    return String(str || '')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&#039;');
  }
})();
