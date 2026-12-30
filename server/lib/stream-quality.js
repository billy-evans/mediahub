'use strict';

/**
 * Strictly allowlisted bandwidth / resolution cap presets for
 * /api/stream/transcode/:infoHash. Never interpolates raw user input into FFmpeg.
 */
const QUALITY_PRESETS = Object.freeze({
  orig: Object.freeze({ id: 'orig', label: 'Original', height: null, maxrate: null, bufsize: null }),
  '1080': Object.freeze({ id: '1080', label: '1080p', height: 1080, maxrate: '8M', bufsize: '16M' }),
  '720': Object.freeze({ id: '720', label: '720p', height: 720, maxrate: '4M', bufsize: '8M' }),
  '480': Object.freeze({ id: '480', label: '480p', height: 480, maxrate: '1.5M', bufsize: '3M' })
});

function normalizeQualityPreset(raw) {
  const cleaned = String(raw || '').trim().toLowerCase().replace(/p$/, '');
  if (cleaned === 'original' || cleaned === '') return QUALITY_PRESETS.orig;
  return QUALITY_PRESETS[cleaned] || QUALITY_PRESETS.orig;
}

function buildTranscodeFfmpegArgs({
  targetPath,
  startSec = 0,
  audioIdx = 0,
  videoIsNative = true,
  quality = 'orig'
} = {}) {
  const preset = normalizeQualityPreset(quality);
  const safeStart = Math.max(0, Number.isFinite(Number(startSec)) ? Number(startSec) : 0);
  const safeAudioIdx = Math.max(0, Math.trunc(Number(audioIdx) || 0));
  const useCap = preset.height !== null;

  const preInputArgs = [
    ...(safeStart > 0 ? ['-ss', String(safeStart)] : []),
    ...(!useCap && !videoIsNative
      ? ['-hwaccel', 'vaapi', '-hwaccel_device', '/dev/dri/renderD128', '-hwaccel_output_format', 'vaapi']
      : [])
  ];

  const videoArgs = useCap
    ? [
        '-vf', `scale=-2:${preset.height}`,
        '-c:v', 'libx264',
        '-preset', 'veryfast',
        '-crf', '23',
        '-pix_fmt', 'yuv420p',
        '-maxrate', preset.maxrate,
        '-bufsize', preset.bufsize
      ]
    : (videoIsNative
        ? ['-c:v', 'copy']
        : ['-c:v', 'h264_vaapi', '-qp', '24']);

  return [
    ...preInputArgs,
    '-i', String(targetPath || ''),
    '-map', '0:v:0',
    '-map', `0:a:${safeAudioIdx}?`,
    '-sn',
    ...videoArgs,
    '-c:a', 'aac',
    '-b:a', '192k',
    '-ac', '2',
    '-f', 'mp4',
    '-movflags', 'frag_keyframe+empty_moov+default_base_moof',
    'pipe:1'
  ];
}

module.exports = {
  QUALITY_PRESETS,
  normalizeQualityPreset,
  buildTranscodeFfmpegArgs
};
