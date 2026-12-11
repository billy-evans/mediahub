'use strict';

const fs = require('fs');
const path = require('path');
const { spawn } = require('child_process');
const { parseTvInfo, parseEpisodeFile } = require('./tv-parse');

const DEFAULT_CONCURRENCY = 4;
const DEFAULT_TIMEOUT_MS = 2000;
const MAX_CACHE_ENTRIES = 500;

function defaultProbeFileFast(filePath, timeoutMs = DEFAULT_TIMEOUT_MS) {
  return new Promise((resolve) => {
    if (!filePath || !fs.existsSync(filePath)) {
      return resolve(null);
    }
    let stdout = '';
    let finished = false;

    const proc = spawn('ffprobe', [
      '-v', 'quiet',
      '-analyzeduration', '2000000',
      '-probesize', '2000000',
      '-print_format', 'json',
      '-show_format',
      '-show_streams',
      '-show_chapters',
      filePath
    ], { stdio: ['ignore', 'pipe', 'ignore'] });

    const timer = setTimeout(() => {
      if (!finished) {
        finished = true;
        try { proc.kill('SIGKILL'); } catch (_) {}
        resolve({ timedOut: true, streams: [], chapters: [], format: {} });
      }
    }, timeoutMs);

    proc.stdout.on('data', (chunk) => {
      stdout += chunk.toString();
    });

    proc.on('close', () => {
      if (finished) return;
      finished = true;
      clearTimeout(timer);
      try {
        const parsed = JSON.parse(stdout || '{}');
        resolve({ timedOut: false, ...parsed });
      } catch (_) {
        resolve({ timedOut: false, streams: [], chapters: [], format: {} });
      }
    });

    proc.on('error', () => {
      if (finished) return;
      finished = true;
      clearTimeout(timer);
      resolve(null);
    });
  });
}

function gcd(a, b) {
  let x = Math.abs(Math.round(a));
  let y = Math.abs(Math.round(b));
  while (y !== 0) {
    const t = y;
    y = x % y;
    x = t;
  }
  return x || 1;
}

function getResolutionLabel(width, height) {
  const w = Number(width) || 0;
  const h = Number(height) || 0;
  if (w <= 0 && h <= 0) return null;
  if (w >= 3800 || h >= 2100) return '4K UHD';
  if (w >= 2500 || h >= 1400) return '1440p';
  if (w >= 1800 || h >= 1000) return '1080p';
  if (w >= 1200 || h >= 700) return '720p';
  return 'SD';
}

function formatAspectRatio(videoStream, width, height) {
  const dar = String(videoStream?.display_aspect_ratio || '').trim();
  if (dar && dar !== '0:1' && /^\d+:\d+$/.test(dar)) {
    return dar;
  }
  const w = Number(width) || 0;
  const h = Number(height) || 0;
  if (w <= 0 || h <= 0) return null;
  const g = gcd(w, h);
  const rw = w / g;
  const rh = h / g;
  if (rh <= 20 && rw <= 40) return `${rw}:${rh}`;
  return `${(w / h).toFixed(2)}:1`;
}

function detectDynamicRange(videoStream) {
  if (!videoStream) return 'SDR';
  const sideData = Array.isArray(videoStream.side_data_list) ? videoStream.side_data_list : [];
  for (const sd of sideData) {
    const type = String(sd?.side_data_type || '').toLowerCase();
    if (type.includes('dovi') || type.includes('dolby vision') || sd?.dv_profile != null) {
      return 'Dolby Vision';
    }
  }
  const tag = String(videoStream.codec_tag_string || '').toLowerCase();
  const profile = String(videoStream.profile || '').toLowerCase();
  if (tag.startsWith('dvhe') || tag.startsWith('dvh1') || profile.includes('dolby vision')) {
    return 'Dolby Vision';
  }
  for (const sd of sideData) {
    const type = String(sd?.side_data_type || '').toLowerCase();
    if (type.includes('hdr10+') || type.includes('2094') || type.includes('dynamic hdr')) {
      return 'HDR10+';
    }
  }
  const transfer = String(videoStream.color_transfer || '').toLowerCase();
  if (transfer === 'arib-std-b67') return 'HLG';
  if (transfer === 'smpte2084') return 'HDR10';
  const primaries = String(videoStream.color_primaries || '').toLowerCase();
  if (primaries === 'bt2020' && sideData.some((sd) => {
    const t = String(sd?.side_data_type || '').toLowerCase();
    return t.includes('mastering display') || t.includes('content light level');
  })) {
    return 'HDR10';
  }
  return 'SDR';
}

function normalizeVideoCodec(codecName) {
  const c = String(codecName || '').trim().toLowerCase();
  if (!c) return null;
  if (c === 'hevc' || c === 'h265' || c === 'hev1' || c === 'hvc1') return 'HEVC';
  if (c === 'av1' || c === 'av01') return 'AV1';
  if (c === 'h264' || c === 'avc' || c === 'avc1') return 'H.264';
  if (c === 'vp9') return 'VP9';
  if (c === 'vp8') return 'VP8';
  if (c === 'mpeg4' || c === 'mp4v' || c === 'xvid' || c === 'divx') return 'MPEG-4';
  if (c === 'mpeg2video') return 'MPEG-2';
  if (c === 'vc1') return 'VC-1';
  return c.toUpperCase();
}

function extractBitDepth(videoStream) {
  if (!videoStream) return null;
  const raw = parseInt(videoStream.bits_per_raw_sample, 10);
  if (raw === 8 || raw === 10 || raw === 12 || raw === 16) return raw;
  const pix = String(videoStream.pix_fmt || '').toLowerCase();
  if (!pix) return null;
  if (pix.includes('12le') || pix.includes('12be') || pix.includes('p12')) return 12;
  if (pix.includes('10le') || pix.includes('10be') || pix.includes('p010') || pix.includes('p10')) return 10;
  return 8;
}

function formatFrameRate(videoStream) {
  if (!videoStream) return null;
  const raw = String(videoStream.avg_frame_rate || videoStream.r_frame_rate || '').trim();
  if (!raw || raw === '0/0') return null;
  let fps = 0;
  if (raw.includes('/')) {
    const [numStr, denStr] = raw.split('/');
    const num = Number(numStr);
    const den = Number(denStr);
    if (Number.isFinite(num) && Number.isFinite(den) && den > 0) {
      fps = num / den;
    }
  } else {
    fps = Number(raw);
  }
  if (!Number.isFinite(fps) || fps <= 0) return null;
  const rounded = Math.round(fps);
  if (Math.abs(fps - rounded) < 0.01) return String(rounded);
  return fps.toFixed(3).replace(/0+$/, '').replace(/\.$/, '');
}

function normalizeContainer(filePath, formatName) {
  const ext = path.extname(String(filePath || '')).replace(/^\./, '').toUpperCase();
  if (ext) return ext;
  const f = String(formatName || '').toLowerCase();
  if (f.includes('matroska')) return 'MKV';
  if (f.includes('webm')) return 'WEBM';
  if (f.includes('mp4') || f.includes('mov')) return 'MP4';
  if (f.includes('avi')) return 'AVI';
  if (f.includes('mpegts')) return 'TS';
  return f ? f.split(',')[0].toUpperCase() : null;
}

function normalizeAudioCodec(codecName, profile) {
  const c = String(codecName || '').trim().toLowerCase();
  const p = String(profile || '').trim().toLowerCase();
  if (!c) return 'UNKNOWN';
  if (c === 'eac3') return 'E-AC-3';
  if (c === 'ac3') return 'AC-3';
  if (c === 'truehd') return 'TrueHD';
  if (c === 'dts' || c === 'dca') {
    if (p.includes('dts:x') || p.includes('dtsx')) return 'DTS:X';
    if (p.includes('ma')) return 'DTS-HD MA';
    if (p.includes('hra')) return 'DTS-HD HRA';
    return 'DTS';
  }
  if (c === 'aac') return 'AAC';
  if (c === 'opus') return 'Opus';
  if (c === 'flac') return 'FLAC';
  if (c === 'mp3') return 'MP3';
  if (c === 'vorbis') return 'Vorbis';
  return c.toUpperCase();
}

function formatChannelLayout(channels, rawLayout) {
  if (rawLayout) return String(rawLayout);
  const ch = Number(channels);
  if (ch === 8) return '7.1';
  if (ch === 6) return '5.1';
  if (ch === 2) return 'stereo';
  if (ch === 1) return 'mono';
  return ch > 0 ? `${ch}ch` : '';
}

function detectAtmos(stream) {
  if (!stream) return false;
  const hay = [
    stream.profile,
    stream.tags?.title,
    stream.codec_tag_string
  ].filter(Boolean).join(' ').toLowerCase();
  if (hay.includes('atmos') || hay.includes('joc')) return true;
  const sideData = Array.isArray(stream.side_data_list) ? stream.side_data_list : [];
  return sideData.some((sd) => {
    const t = String(sd?.side_data_type || '').toLowerCase();
    return t.includes('atmos') || t.includes('joc');
  });
}

function normalizeSubCodec(codecName) {
  const c = String(codecName || '').trim().toLowerCase();
  if (!c) return 'SUB';
  if (c === 'subrip' || c === 'srt') return 'SRT';
  if (c === 'webvtt' || c === 'vtt') return 'VTT';
  if (c === 'ass' || c === 'ssa') return 'ASS';
  if (c === 'hdmv_pgs_subtitle' || c === 'pgssub') return 'PGS';
  if (c === 'dvd_subtitle' || c === 'dvdsub') return 'VOBSUB';
  if (c === 'mov_text') return 'TX3G';
  return c.toUpperCase();
}

function inferSidecarSubLanguage(fileName) {
  const base = path.basename(String(fileName || ''), path.extname(String(fileName || '')));
  const parts = base.split(/[._\-\s]+/).filter(Boolean);
  for (let i = parts.length - 1; i >= 0; i--) {
    const tok = parts[i].toLowerCase();
    if (tok === 'forced' || tok === 'sdh' || tok === 'hi' || tok === 'cc') continue;
    if (/^[a-z]{2,3}$/.test(tok)) return tok;
    const named = {
      english: 'eng', spanish: 'spa', french: 'fre', german: 'ger',
      italian: 'ita', portuguese: 'por', japanese: 'jpn', korean: 'kor',
      chinese: 'chi', dutch: 'dut', polish: 'pol', russian: 'rus',
      arabic: 'ara', turkish: 'tur', swedish: 'swe', norwegian: 'nor',
      danish: 'dan', finnish: 'fin', hindi: 'hin'
    };
    if (named[tok]) return named[tok];
    break;
  }
  return 'und';
}

function buildSidecarSubtitleTracks(subFiles = [], startIndex = 0) {
  if (!Array.isArray(subFiles)) return [];
  return subFiles.map((s, idx) => {
    const rawName = typeof s === 'string' ? s : (s.name || s.fileName || path.basename(s.fullPath || ''));
    const fileName = path.basename(String(rawName || ''));
    const ext = path.extname(fileName).replace(/^\./, '').toUpperCase() || 'SRT';
    return {
      index: startIndex + idx,
      codec: ext,
      language: inferSidecarSubLanguage(fileName),
      title: fileName || 'External Subtitles',
      isForced: /forced/i.test(fileName),
      isExternal: true,
      fileName
    };
  });
}

function extractTechSpecsFromProbe(probe, filePath, subFiles = []) {
  const streams = Array.isArray(probe?.streams) ? probe.streams : [];
  const format = probe?.format || {};
  const videoStream = streams.find((s) => s.codec_type === 'video' && s.codec_name !== 'mjpeg' && s.codec_name !== 'png')
    || streams.find((s) => s.codec_type === 'video')
    || null;

  const width = videoStream?.width ? Number(videoStream.width) : null;
  const height = videoStream?.height ? Number(videoStream.height) : null;

  const audioTracks = streams
    .filter((s) => s.codec_type === 'audio')
    .map((s, idx) => ({
      index: Number.isInteger(s.index) ? s.index : idx,
      codec: normalizeAudioCodec(s.codec_name, s.profile),
      channels: Number(s.channels) || null,
      channelLayout: formatChannelLayout(s.channels, s.channel_layout),
      language: String(s.tags?.language || 'und'),
      title: s.tags?.title ? String(s.tags.title) : null,
      isAtmos: detectAtmos(s),
      bitrateBps: Number(s.bit_rate || s.tags?.BPS) || null,
      isDefault: Boolean(s.disposition?.default)
    }));

  const embeddedSubs = streams
    .filter((s) => s.codec_type === 'subtitle')
    .map((s, idx) => ({
      index: Number.isInteger(s.index) ? s.index : idx,
      codec: normalizeSubCodec(s.codec_name),
      language: String(s.tags?.language || 'und'),
      title: s.tags?.title ? String(s.tags.title) : null,
      isForced: Boolean(s.disposition?.forced),
      isExternal: false,
      fileName: null
    }));

  const nextExternalIdx = embeddedSubs.reduce((max, s) => Math.max(max, s.index + 1), streams.length);
  const externalSubs = buildSidecarSubtitleTracks(subFiles, nextExternalIdx);

  const durationRaw = Number(format.duration || videoStream?.duration || 0);
  const overallBitrateRaw = Number(format.bit_rate || 0);
  const videoBitrateRaw = Number(videoStream?.bit_rate || videoStream?.tags?.BPS || 0);

  return {
    width,
    height,
    resolutionLabel: getResolutionLabel(width, height),
    aspectRatio: formatAspectRatio(videoStream, width, height),
    dynamicRange: detectDynamicRange(videoStream),
    videoCodec: normalizeVideoCodec(videoStream?.codec_name),
    videoProfile: videoStream?.profile ? String(videoStream.profile) : null,
    bitDepth: extractBitDepth(videoStream),
    frameRate: formatFrameRate(videoStream),
    container: normalizeContainer(filePath, format.format_name),
    overallBitrateBps: Number.isFinite(overallBitrateRaw) && overallBitrateRaw > 0 ? Math.round(overallBitrateRaw) : null,
    videoBitrateBps: Number.isFinite(videoBitrateRaw) && videoBitrateRaw > 0 ? Math.round(videoBitrateRaw) : null,
    durationSec: Number.isFinite(durationRaw) && durationRaw > 0 ? Math.round(durationRaw * 100) / 100 : null,
    audioTracks,
    subtitleTracks: [...embeddedSubs, ...externalSubs],
    probed: Boolean(probe && !probe.timedOut && (streams.length > 0 || Object.keys(format).length > 0))
  };
}

function getRemuxCandidatePath(rawVideoPath) {
  if (!rawVideoPath) return '';
  return path.join(
    path.dirname(rawVideoPath),
    `${path.basename(rawVideoPath, path.extname(rawVideoPath))}.mh-ready.mp4`
  );
}

function matchDriveForPath(hostPath = '', driveSettings = {}) {
  const cleanTarget = path.resolve(String(hostPath || '/')).replace(/\/+$/, '') || '/';
  const drives = Array.isArray(driveSettings?.customDrives) ? driveSettings.customDrives : [];
  const sorted = [...drives]
    .filter((d) => d && d.hostPath)
    .sort((a, b) => {
      const al = String(a.hostPath).replace(/\/+$/, '').length;
      const bl = String(b.hostPath).replace(/\/+$/, '').length;
      return bl - al;
    });

  for (const d of sorted) {
    const prefix = String(d.hostPath).replace(/\/+$/, '') || '/';
    if (prefix === '/') {
      return { driveId: d.id || 'primary', driveLabel: d.label || d.hostPath };
    }
    if (cleanTarget === prefix || cleanTarget.startsWith(`${prefix}/`)) {
      return { driveId: d.id || 'primary', driveLabel: d.label || d.hostPath };
    }
  }
  return { driveId: null, driveLabel: null };
}

function createDownloadProbe(deps = {}) {
  const probeFn = deps.probeFileFast || defaultProbeFileFast;
  const statSyncFn = deps.statSync || ((p) => fs.statSync(p));
  const existsSyncFn = deps.existsSync || ((p) => fs.existsSync(p));
  const concurrency = Math.max(1, Number(deps.concurrency) || DEFAULT_CONCURRENCY);
  const timeoutMs = Math.max(200, Number(deps.timeoutMs) || DEFAULT_TIMEOUT_MS);

  const cache = new Map(); // cacheKey -> specs
  const pathIndex = new Map(); // fullPath -> cacheKey (for quick read without re-probing)
  const inFlight = new Map(); // cacheKey -> Promise<specs>

  let active = 0;
  const queue = [];

  function runLimited(task) {
    return new Promise((resolve, reject) => {
      const exec = () => {
        active++;
        Promise.resolve()
          .then(task)
          .then(resolve, reject)
          .finally(() => {
            active--;
            if (queue.length > 0) {
              const next = queue.shift();
              next();
            }
          });
      };
      if (active < concurrency) exec();
      else queue.push(exec);
    });
  }

  function makeCacheKey(fullPath) {
    if (!fullPath) return null;
    try {
      if (!existsSyncFn(fullPath)) return null;
      const st = statSyncFn(fullPath);
      return `${fullPath}|${st.size}|${st.mtimeMs}`;
    } catch (_) {
      return null;
    }
  }

  function setCache(key, fullPath, value) {
    if (!key) return;
    if (cache.size >= MAX_CACHE_ENTRIES && !cache.has(key)) {
      const oldestKey = cache.keys().next().value;
      if (oldestKey !== undefined) cache.delete(oldestKey);
    }
    cache.set(key, value);
    pathIndex.set(fullPath, key);
  }

  function getCachedSpecs(fullPath, subFiles = []) {
    const key = makeCacheKey(fullPath);
    if (!key || !cache.has(key)) return null;
    const cached = cache.get(key);
    if (!subFiles || !subFiles.length) return cached;
    // Merge current sidecar subtitle tracks without re-probing the video.
    const embedded = (cached.subtitleTracks || []).filter((t) => !t.isExternal);
    const nextIdx = embedded.reduce((m, t) => Math.max(m, (t.index || 0) + 1), 0);
    return {
      ...cached,
      subtitleTracks: [...embedded, ...buildSidecarSubtitleTracks(subFiles, nextIdx)]
    };
  }

  async function probeDownloadSpecs(fullPath, opts = {}) {
    const subFiles = Array.isArray(opts.subFiles) ? opts.subFiles : [];
    const key = makeCacheKey(fullPath);
    if (!key) {
      return extractTechSpecsFromProbe(null, fullPath, subFiles);
    }

    if (cache.has(key)) {
      return getCachedSpecs(fullPath, subFiles);
    }

    if (inFlight.has(key)) {
      const baseSpecs = await inFlight.get(key);
      return getCachedSpecs(fullPath, subFiles) || baseSpecs;
    }

    const promise = runLimited(async () => {
      const raw = await probeFn(fullPath, opts.timeoutMs || timeoutMs);
      const baseSpecs = extractTechSpecsFromProbe(raw, fullPath, []);
      if (baseSpecs.probed) {
        setCache(key, fullPath, baseSpecs);
      }
      return baseSpecs;
    }).finally(() => {
      inFlight.delete(key);
    });

    inFlight.set(key, promise);
    const baseSpecs = await promise;
    if (!subFiles.length) return baseSpecs;
    const embedded = (baseSpecs.subtitleTracks || []).filter((t) => !t.isExternal);
    const nextIdx = embedded.reduce((m, t) => Math.max(m, (t.index || 0) + 1), 0);
    return {
      ...baseSpecs,
      subtitleTracks: [...embedded, ...buildSidecarSubtitleTracks(subFiles, nextIdx)]
    };
  }

  function buildEpisodeList(hostSavePath, videoFiles = [], torrentName = '') {
    if (!Array.isArray(videoFiles) || videoFiles.length <= 1) return [];
    const fallbackSeason = torrentName ? parseTvInfo(torrentName, 'tv').season : null;
    const items = videoFiles.map((f) => {
      const relName = String(f.name || f.path || '');
      const fileName = path.basename(relName);
      const parsed = parseEpisodeFile(relName);
      const season = parsed.season != null ? parsed.season : (fallbackSeason != null ? fallbackSeason : 0);
      const episode = parsed.from != null ? parsed.from : 0;
      const rawPath = path.join(hostSavePath, relName);
      const remuxCandidate = getRemuxCandidatePath(rawPath);
      const isRemuxedMp4 = Boolean(remuxCandidate && existsSyncFn(remuxCandidate));
      const fullPath = isRemuxedMp4 ? remuxCandidate : rawPath;
      let fileSizeBytes = Number(f.size != null ? f.size : f.length) || 0;
      try {
        if (existsSyncFn(fullPath)) {
          fileSizeBytes = statSyncFn(fullPath).size;
        }
      } catch (_) {}

      return {
        season: Number(season) || 0,
        episode: Number(episode) || 0,
        fileName,
        fullPath,
        fileSizeBytes,
        isRemuxedMp4,
        specs: getCachedSpecs(fullPath) || null
      };
    });

    items.sort((a, b) => {
      if (a.season !== b.season) return a.season - b.season;
      if (a.episode !== b.episode) return a.episode - b.episode;
      return a.fileName.localeCompare(b.fileName);
    });
    return items;
  }

  function clearCache() {
    cache.clear();
    pathIndex.clear();
  }

  return {
    probeDownloadSpecs,
    getCachedSpecs,
    buildEpisodeList,
    clearCache,
    get cacheSize() { return cache.size; }
  };
}

module.exports = {
  createDownloadProbe,
  extractTechSpecsFromProbe,
  getResolutionLabel,
  formatAspectRatio,
  detectDynamicRange,
  normalizeVideoCodec,
  extractBitDepth,
  formatFrameRate,
  normalizeContainer,
  normalizeAudioCodec,
  detectAtmos,
  normalizeSubCodec,
  buildSidecarSubtitleTracks,
  getRemuxCandidatePath,
  matchDriveForPath
};
