'use strict';

(function initMediaHubPlayer() {
  const $ = (id) => document.getElementById(id);

  const playerState = {
    open: false,
    ctx: null,
    currentItem: null,
    infoHash: '',
    quality: 'orig',
    speed: 1,
    introWindow: null,
    sleepTimerId: null,
    sleepRemainingSec: 0,
    upNextTimerId: null,
    upNextRemainingSec: 10,
    upNextTarget: null,
    upNextDismissed: false,
    progressTimerId: null
  };

  function getVideo() {
    return $('nativeVideo');
  }

  function buildStreamUrl(baseUrl, infoHash, quality, startSec = 0) {
    const cleanBase = String(baseUrl || '').replace(/\/+$/, '');
    const hash = encodeURIComponent(String(infoHash || ''));
    if (quality && quality !== 'orig') {
      const startParam = startSec > 2 ? `&start=${Math.floor(startSec)}` : '';
      return `${cleanBase}/api/stream/transcode/${hash}?quality=${encodeURIComponent(quality)}${startParam}`;
    }
    return `${cleanBase}/api/stream/${hash}`;
  }

  function clearSleepTimer() {
    if (playerState.sleepTimerId) {
      clearInterval(playerState.sleepTimerId);
      playerState.sleepTimerId = null;
    }
    playerState.sleepRemainingSec = 0;
    const badge = $('playerSleepBadge');
    if (badge) {
      badge.textContent = '';
      badge.classList.add('hidden');
    }
  }

  function setSleepTimer(minutes) {
    clearSleepTimer();
    const mins = parseInt(minutes, 10) || 0;
    if (mins <= 0) return;
    playerState.sleepRemainingSec = mins * 60;
    const badge = $('playerSleepBadge');
    const renderBadge = () => {
      if (!badge) return;
      const m = Math.floor(playerState.sleepRemainingSec / 60);
      const s = playerState.sleepRemainingSec % 60;
      badge.textContent = `Sleep ${m}:${String(s).padStart(2, '0')}`;
      badge.classList.remove('hidden');
    };
    renderBadge();
    playerState.sleepTimerId = setInterval(() => {
      playerState.sleepRemainingSec -= 1;
      if (playerState.sleepRemainingSec <= 0) {
        clearSleepTimer();
        const video = getVideo();
        if (video) video.pause();
        if (document.fullscreenElement && document.exitFullscreen) {
          document.exitFullscreen().catch(() => {});
        }
        const sel = $('playerSleepSelect');
        if (sel) sel.value = '0';
      } else {
        renderBadge();
      }
    }, 1000);
  }

  function hideUpNext() {
    if (playerState.upNextTimerId) {
      clearInterval(playerState.upNextTimerId);
      playerState.upNextTimerId = null;
    }
    playerState.upNextTarget = null;
    const card = $('playerUpNextCard');
    if (card) card.classList.add('hidden');
  }

  function showUpNext(target) {
    if (!target || playerState.upNextDismissed) return;
    hideUpNext();
    playerState.upNextTarget = target;
    playerState.upNextRemainingSec = 10;
    const card = $('playerUpNextCard');
    const titleEl = $('playerUpNextTitle');
    const countEl = $('playerUpNextCountdown');
    if (titleEl) titleEl.textContent = target.title || 'Next Title';
    if (countEl) countEl.textContent = `Playing in ${playerState.upNextRemainingSec}s…`;
    if (card) card.classList.remove('hidden');
    playerState.upNextTimerId = setInterval(() => {
      playerState.upNextRemainingSec -= 1;
      if (playerState.upNextRemainingSec <= 0) {
        triggerUpNextPlay();
      } else if (countEl) {
        countEl.textContent = `Playing in ${playerState.upNextRemainingSec}s…`;
      }
    }, 1000);
  }

  async function triggerUpNextPlay() {
    const target = playerState.upNextTarget;
    hideUpNext();
    if (!target || !playerState.ctx) return;
    if (target.queueId) {
      playerState.ctx.apiRequest({
        method: 'POST',
        path: '/api/tv/control/queue/consume',
        body: { id: target.queueId }
      }).catch(() => {});
    }
    if (playerState.ctx.playMediaItem) {
      await playerState.ctx.playMediaItem(target);
    }
  }

  async function checkUpNextOnEnded() {
    if (!playerState.ctx || !playerState.currentItem) return;
    if (playerState.currentItem.nextEpisode) {
      showUpNext(playerState.currentItem.nextEpisode);
      return;
    }
    const res = await playerState.ctx.apiRequest({ path: '/api/tv/control/queue' });
    if (res && res.ok) {
      const items = Array.isArray(res.data)
        ? res.data
        : (Array.isArray(res.data && res.data.queue) ? res.data.queue : []);
      const next = items.find((q) => q && Number(q.tmdbId) !== Number(playerState.currentItem.tmdbId));
      if (next) {
        showUpNext({
          tmdbId: next.tmdbId,
          mediaType: next.mediaType || 'movie',
          title: next.title || `TMDB #${next.tmdbId}`,
          season: next.season,
          episode: next.episode,
          queueId: next.id
        });
      }
    }
  }

  function updateSkipIntroVisibility() {
    const btn = $('playerSkipIntroBtn');
    const video = getVideo();
    if (!btn || !video || !playerState.introWindow) {
      if (btn) btn.classList.add('hidden');
      return;
    }
    const t = video.currentTime || 0;
    const active = t >= playerState.introWindow.start && t < playerState.introWindow.end;
    btn.classList.toggle('hidden', !active);
  }

  function skipIntro() {
    const video = getVideo();
    if (!video || !playerState.introWindow) return;
    video.currentTime = playerState.introWindow.end;
    updateSkipIntroVisibility();
  }

  async function saveProgress() {
    const video = getVideo();
    if (!playerState.ctx || !playerState.currentItem || !video || !Number.isFinite(video.duration) || video.duration <= 0) return;
    await playerState.ctx.apiRequest({
      method: 'POST',
      path: '/api/progress',
      body: {
        tmdbId: playerState.currentItem.tmdbId,
        mediaType: playerState.currentItem.mediaType || 'movie',
        title: playerState.currentItem.title || '',
        season: playerState.currentItem.season || null,
        episode: playerState.currentItem.episode || null,
        positionSec: Math.floor(video.currentTime || 0),
        durationSec: Math.floor(video.duration || 0)
      }
    }).catch(() => {});
  }

  async function loadIntroMeta(infoHash) {
    playerState.introWindow = null;
    updateSkipIntroVisibility();
    if (!playerState.ctx || !infoHash) return;
    const res = await playerState.ctx.apiRequest({ path: `/api/stream/meta/${encodeURIComponent(infoHash)}` });
    if (res && res.ok && res.data) {
      const intro = res.data.intro || (res.data.chapters && res.data.chapters.intro);
      if (intro && Number.isFinite(Number(intro.start)) && Number.isFinite(Number(intro.end)) && Number(intro.end) > Number(intro.start)) {
        playerState.introWindow = { start: Number(intro.start), end: Number(intro.end) };
        updateSkipIntroVisibility();
      }
    }
  }

  function close() {
    if (!playerState.open) return;
    saveProgress();
    clearSleepTimer();
    hideUpNext();
    if (playerState.progressTimerId) {
      clearInterval(playerState.progressTimerId);
      playerState.progressTimerId = null;
    }
    const video = getVideo();
    if (video) {
      video.pause();
      video.removeAttribute('src');
      video.load();
    }
    playerState.open = false;
    playerState.currentItem = null;
    playerState.infoHash = '';
    playerState.introWindow = null;
    const overlay = $('playerOverlay');
    if (overlay) overlay.classList.add('hidden');
    if (playerState.ctx && playerState.ctx.setKeepAwake) {
      playerState.ctx.setKeepAwake(false);
    }
    if (playerState.ctx && playerState.ctx.setMediaKeysActive) {
      playerState.ctx.setMediaKeysActive(false);
    }
  }

  async function open(item, infoHash) {
    if (!playerState.ctx || !infoHash) return;
    const video = getVideo();
    const overlay = $('playerOverlay');
    if (!video || !overlay) return;

    playerState.currentItem = item;
    playerState.infoHash = infoHash;
    playerState.open = true;
    playerState.upNextDismissed = false;
    hideUpNext();

    const titleEl = $('playerTitleText');
    if (titleEl) {
      const epSuffix = item.mediaType === 'tv' && item.season && item.episode
        ? ` · S${String(item.season).padStart(2, '0')}E${String(item.episode).padStart(2, '0')}`
        : '';
      titleEl.textContent = `${item.title || 'Now Playing'}${epSuffix}`;
    }

    const qSel = $('playerQualitySelect');
    const sSel = $('playerSpeedSelect');
    if (qSel) qSel.value = playerState.quality;
    if (sSel) sSel.value = String(playerState.speed);

    overlay.classList.remove('hidden');
    if (playerState.ctx.setKeepAwake) playerState.ctx.setKeepAwake(true);
    if (playerState.ctx.setMediaKeysActive) playerState.ctx.setMediaKeysActive(true);

    const startSec = Number(item.startSec) || 0;
    video.src = buildStreamUrl(playerState.ctx.getActiveServerUrl(), infoHash, playerState.quality, startSec);
    video.playbackRate = playerState.speed;
    video.play().catch(() => {});

    loadIntroMeta(infoHash);
    if (playerState.progressTimerId) clearInterval(playerState.progressTimerId);
    playerState.progressTimerId = setInterval(saveProgress, 15000);
  }

  function handleKeydown(e) {
    if (!playerState.open) return false;
    if (e.key === 'Escape') {
      e.preventDefault();
      close();
      return true;
    }
    if (e.ctrlKey || e.metaKey || e.altKey) return false;
    const video = getVideo();
    if (!video) return false;
    const key = e.key.toLowerCase();
    if (key === ' ' || key === 'k') {
      e.preventDefault();
      if (video.paused) video.play().catch(() => {});
      else video.pause();
      return true;
    }
    if (key === 'j') {
      e.preventDefault();
      video.currentTime = Math.max(0, (video.currentTime || 0) - 10);
      return true;
    }
    if (key === 'l') {
      e.preventDefault();
      video.currentTime = Math.min(video.duration || Infinity, (video.currentTime || 0) + 10);
      return true;
    }
    if (key === 'm') {
      e.preventDefault();
      video.muted = !video.muted;
      return true;
    }
    if (key === 'f') {
      e.preventDefault();
      if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
      else if ($('playerOverlay').requestFullscreen) $('playerOverlay').requestFullscreen().catch(() => {});
      return true;
    }
    if (key === 's') {
      const skipBtn = $('playerSkipIntroBtn');
      if (skipBtn && !skipBtn.classList.contains('hidden')) {
        e.preventDefault();
        skipIntro();
        return true;
      }
    }
    if (e.key === 'ArrowUp') {
      e.preventDefault();
      video.volume = Math.min(1, Math.round((video.volume + 0.05) * 100) / 100);
      return true;
    }
    if (e.key === 'ArrowDown') {
      e.preventDefault();
      video.volume = Math.max(0, Math.round((video.volume - 0.05) * 100) / 100);
      return true;
    }
    if (/^[0-9]$/.test(e.key) && Number.isFinite(video.duration) && video.duration > 0) {
      e.preventDefault();
      video.currentTime = (Number(e.key) / 10) * video.duration;
      return true;
    }
    return false;
  }

  function init(ctx) {
    playerState.ctx = ctx;
    if (ctx.initialSpeed) playerState.speed = Number(ctx.initialSpeed) || 1;
    if (ctx.initialQuality) playerState.quality = ctx.initialQuality || 'orig';

    const video = getVideo();
    if (video) {
      video.addEventListener('timeupdate', updateSkipIntroVisibility);
      video.addEventListener('ended', checkUpNextOnEnded);
    }
    $('playerCloseBtn').addEventListener('click', close);
    $('playerSkipIntroBtn').addEventListener('click', skipIntro);
    $('playerUpNextPlayBtn').addEventListener('click', triggerUpNextPlay);
    $('playerUpNextCancelBtn').addEventListener('click', () => {
      playerState.upNextDismissed = true;
      hideUpNext();
    });
    $('playerFullscreenBtn').addEventListener('click', () => {
      if (document.fullscreenElement) document.exitFullscreen().catch(() => {});
      else if ($('playerOverlay').requestFullscreen) $('playerOverlay').requestFullscreen().catch(() => {});
    });
    $('playerQualitySelect').addEventListener('change', (e) => {
      const nextQ = e.target.value;
      playerState.quality = nextQ;
      if (playerState.ctx && playerState.ctx.savePlayerPrefs) {
        playerState.ctx.savePlayerPrefs({ preferredQuality: nextQ });
      }
      if (playerState.open && video && playerState.infoHash) {
        const pos = video.currentTime || 0;
        const wasPaused = video.paused;
        video.src = buildStreamUrl(playerState.ctx.getActiveServerUrl(), playerState.infoHash, nextQ, pos);
        video.playbackRate = playerState.speed;
        if (nextQ === 'orig' && pos > 1) {
          video.addEventListener('loadedmetadata', () => { video.currentTime = pos; }, { once: true });
        }
        if (!wasPaused) video.play().catch(() => {});
      }
    });
    $('playerSpeedSelect').addEventListener('change', (e) => {
      const nextSpeed = Number(e.target.value) || 1;
      playerState.speed = nextSpeed;
      if (video) video.playbackRate = nextSpeed;
      if (playerState.ctx && playerState.ctx.savePlayerPrefs) {
        playerState.ctx.savePlayerPrefs({ playbackSpeed: nextSpeed });
      }
    });
    $('playerSleepSelect').addEventListener('change', (e) => {
      setSleepTimer(e.target.value);
    });
  }

  function handleMediaKey(payload) {
    if (!playerState.open || !payload) return;
    const video = getVideo();
    if (!video) return;
    if (payload.key === 'MediaPlayPause') {
      if (video.paused) video.play().catch(() => {});
      else video.pause();
    }
  }

  window.MediaHubPlayer = {
    init,
    open,
    close,
    handleKeydown,
    handleMediaKey,
    isOpen: () => playerState.open
  };
})();
