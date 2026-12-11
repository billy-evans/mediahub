'use strict';

/**
 * Launch-intro tracks.
 *
 * Drop audio files into `data/intro-tracks/` and the TV app can play one of them
 * instead of the sting that ships inside the app. Anything that is not already a
 * treated 48 kHz WAV is converted in the background and picked up on the next
 * launch, so a folder full of MP3s still leaves the app something to play.
 *
 *   data/intro-tracks/            the tracks you drop in
 *   data/intro-tracks/unplayed/   files here are ignored entirely
 *   data/intro-tracks/converted/  generated, do not edit
 *   data/intro-tracks/choice.txt  optionally names the one track to play
 *   data/intro-tracks/intros.json the playlist: which tracks, how often, and
 *                                 which visuals to play with each one
 *
 * The treatment exists because the worst thing this can do is sound broken: a
 * television speaker cannot reproduce anything under about 60 Hz, so the cone
 * only rattles and its harmonics read as a fuzzy distortion. Cutting the sub,
 * trimming the silence, fading the edges and landing the peak at -3 dBFS means
 * whatever you drop in comes out clean.
 */

const fsp = require('fs/promises');
const path = require('path');
const { execFile } = require('child_process');

const ROOT = path.join(__dirname, '..', 'data', 'intro-tracks');
const UNPLAYED = path.join(ROOT, 'unplayed');
const CONVERTED = path.join(ROOT, 'converted');
const CHOICE = path.join(ROOT, 'choice.txt');
const MANIFEST = path.join(ROOT, 'intros.json');

/** Anything else in the folder is ignored, so notes and artwork are harmless. */
const AUDIO_EXT = new Set([
  '.wav', '.mp3', '.m4a', '.m4b', '.aac', '.flac', '.ogg', '.oga', '.opus',
  '.aiff', '.aif', '.wma', '.mp4', '.mkv', '.webm', '.mov'
]);

/** A clip is decoded into memory by the player, so long tracks are cut down. */
const MAX_SECONDS = 10;
const TARGET_PEAK_DB = -3;
const TAIL_FADE_SECONDS = 0.15;

const CHOICE_TEMPLATE = `# MediaHub launch intro
#
# Put audio files in this folder. Anything that is not already a treated WAV is
# converted in the background and played on the next launch. Files in "unplayed"
# are ignored. "converted" is generated, so do not edit anything in it.
#
# The first line here that is not blank and does not start with # is the file to
# play. Leave it out entirely for a random track each launch. If it names a file
# that is not here, the app falls back to a random pick.
#
# For example, either of these on their own line:
#   my-chime.wav
#   converted/whatever.wav
#
`;

const TREATMENT = [
  'highpass=f=60',
  'silenceremove=start_periods=1:start_threshold=-50dB:detection=peak',
  'areverse',
  'silenceremove=start_periods=1:start_threshold=-50dB:detection=peak',
  'areverse',
  'afade=t=in:st=0:d=0.010',
  'areverse',
  `afade=t=in:st=0:d=${TAIL_FADE_SECONDS}`,
  'areverse'
].join(',');

/* ------------------------------------------------------------------ helpers */

function run(cmd, args) {
  return new Promise((resolve, reject) => {
    execFile(cmd, args, { maxBuffer: 32 * 1024 * 1024 }, (err, stdout, stderr) => {
      if (err) reject(new Error(`${cmd}: ${err.message}${stderr ? '\n' + stderr : ''}`));
      else resolve({ stdout: String(stdout || ''), stderr: String(stderr || '') });
    });
  });
}

// Probing spawns a process, so the answer is kept per file until it changes.
const probeCache = new Map();

async function durationMs(file, mtimeMs) {
  const key = `${file}:${mtimeMs}`;
  const hit = probeCache.get(key);
  if (hit !== undefined) return hit;
  let ms = 0;
  try {
    const { stdout } = await run('ffprobe', [
      '-v', 'error', '-show_entries', 'format=duration', '-of', 'json', file
    ]);
    const seconds = parseFloat(JSON.parse(stdout || '{}')?.format?.duration || '0');
    if (Number.isFinite(seconds) && seconds > 0) ms = Math.round(seconds * 1000);
  } catch (err) {
    console.error(`[intro] could not read ${path.basename(file)}:`, err.message);
  }
  probeCache.set(key, ms);
  return ms;
}


/**
 * A loudness envelope for the intro: RMS per 20 ms, 0..100.
 *
 * Any visual that wants to move with the music needs this, and it is far cheaper
 * to compute once here than to decode audio on the TV. The treated file is
 * always 48 kHz 16-bit PCM stereo, but the parser reads the header rather than
 * assuming that.
 */
const ENVELOPE_WINDOW_MS = 20;

async function envelopeOf(file, mtimeMs) {
  const key = `env:${file}:${mtimeMs}`;
  const hit = probeCache.get(key);
  if (hit !== undefined) return hit;

  let levels = [];
  try {
    const buf = await fsp.readFile(file);
    if (buf.length > 44 && buf.toString('ascii', 0, 4) === 'RIFF') {
      let offset = 12;
      let channels = 1;
      let bits = 16;
      let sampleRate = 48000;
      let dataOffset = -1;
      let dataLength = 0;

      while (offset + 8 <= buf.length) {
        const id = buf.toString('ascii', offset, offset + 4);
        const size = buf.readUInt32LE(offset + 4);
        const body = offset + 8;
        if (id === 'fmt ') {
          channels = buf.readUInt16LE(body + 2) || 1;
          sampleRate = buf.readUInt32LE(body + 4) || 48000;
          bits = buf.readUInt16LE(body + 14) || 16;
        } else if (id === 'data') {
          dataOffset = body;
          dataLength = Math.min(size, buf.length - body);
          break;
        }
        offset = body + size + (size % 2);
      }

      if (dataOffset >= 0 && bits === 16) {
        const bytesPerFrame = 2 * channels;
        const framesPerWindow = Math.max(1, Math.round(sampleRate * ENVELOPE_WINDOW_MS / 1000));
        const totalFrames = Math.floor(dataLength / bytesPerFrame);
        for (let start = 0; start < totalFrames; start += framesPerWindow) {
          const end = Math.min(totalFrames, start + framesPerWindow);
          let sum = 0;
          let count = 0;
          for (let frame = start; frame < end; frame++) {
            for (let channel = 0; channel < channels; channel++) {
              const sample = buf.readInt16LE(dataOffset + frame * bytesPerFrame + channel * 2) / 32768;
              sum += sample * sample;
              count++;
            }
          }
          const rms = count ? Math.sqrt(sum / count) : 0;
          // Square-root curve: quiet detail stays visible on a TV speaker.
          levels.push(Math.round(Math.min(1, Math.sqrt(rms)) * 100));
        }
      }
    }
  } catch (err) {
    console.error(`[intro] could not read envelope for ${path.basename(file)}:`, err.message);
    levels = [];
  }

  // A long track would bloat the listing; 10 s at 20 ms is 500 entries.
  levels = levels.slice(0, 700);
  probeCache.set(key, levels);
  return levels;
}

async function peakDb(file) {
  const { stderr } = await run('ffmpeg', [
    '-hide_banner', '-nostats', '-i', file, '-af', 'volumedetect', '-f', 'null', '-'
  ]);
  const match = /max_volume:\s*(-?[\d.]+)\s*dB/.exec(stderr);
  return match ? parseFloat(match[1]) : 0;
}

async function statOf(file) {
  try {
    return await fsp.stat(file);
  } catch {
    return null;
  }
}

/* ---------------------------------------------------------------- conversion */

async function convert(src, dest) {
  const part = `${dest}.part.wav`;
  // 1. Read at most MAX_SECONDS, drop the sub, trim the silence, fade the edges.
  await run('ffmpeg', [
    '-y', '-hide_banner', '-loglevel', 'error',
    '-t', String(MAX_SECONDS), '-i', src,
    '-vn', '-ac', '2', '-ar', '48000',
    '-af', TREATMENT,
    '-c:a', 'pcm_s16le', part
  ]);
  // 2. Land the peak on -3 dBFS so nothing can clip on the way out.
  const peak = await peakDb(part);
  const gain = Math.max(-24, Math.min(24, TARGET_PEAK_DB - peak));
  await run('ffmpeg', [
    '-y', '-hide_banner', '-loglevel', 'error',
    '-i', part, '-af', `volume=${gain.toFixed(2)}dB`,
    '-c:a', 'pcm_s16le', dest
  ]);
  await fsp.unlink(part).catch(() => {});
}

const queue = [];
const queued = new Set();
let working = false;

function enqueue(src, dest) {
  if (queued.has(src)) return;
  queued.add(src);
  queue.push({ src, dest });
  pump();
}

async function pump() {
  if (working) return;
  const job = queue.shift();
  if (!job) return;
  working = true;
  try {
    await fsp.mkdir(path.dirname(job.dest), { recursive: true });
    await convert(job.src, job.dest);
    console.log(`[intro] converted ${path.basename(job.src)}`);
  } catch (err) {
    console.error(`[intro] could not convert ${path.basename(job.src)}:`, err.message);
  } finally {
    queued.delete(job.src);
    working = false;
    if (queue.length) pump();
  }
}

/* -------------------------------------------------------------------- public */

/**
 * The playlist. Shape:
 *
 * {
 *   "version": 1,
 *   "entries": [
 *     { "file": "rise.wav", "weight": 2, "visuals": "classic-spark", "enabled": true },
 *     { "file": "converted/chime-a.wav", "weight": 1, "accent": "#4FC3F7" }
 *   ]
 * }
 *
 * An empty (or missing) entries list means "rotate everything in the folder",
 * which is the behaviour without a playlist. Only files that are actually
 * present are ever offered, so a stale entry cannot silence the launch: if
 * nothing usable is listed, the folder rotation takes over, and if the folder
 * is empty the app plays the bundled sting.
 */
const MANIFEST_TEMPLATE = JSON.stringify({ version: 1, entries: [] }, null, 2) + '\n';

const VISUAL_KEYS = [
  'visuals', 'accent', 'highlight', 'backdrop', 'wordmark',
  'logoScale', 'logoSizeDp', 'wordmarkSizeSp', 'letterGapDp',
  'streakCount', 'burstRays', 'ringCount', 'ruleWidthDp',
  'showLogo', 'showWordmark', 'showRule', 'showStreaks', 'showBurst',
  'showRings', 'showGlow', 'volume'
];

function cleanEntry(raw) {
  if (!raw || typeof raw !== 'object') return null;
  const file = String(raw.file || '').trim();
  if (!file) return null;
  const entry = {
    id: String(raw.id || '').trim() || file.replace(/[^A-Za-z0-9._-]/g, '_'),
    file,
    weight: Math.min(1000, Math.max(0, Number(raw.weight ?? 1) || 0)),
    enabled: raw.enabled !== false,
    note: String(raw.note || '').slice(0, 200)
  };
  for (const key of VISUAL_KEYS) {
    if (raw[key] === undefined || raw[key] === null || raw[key] === '') continue;
    if (key === 'visuals' || key === 'accent' || key === 'highlight' || key === 'backdrop' || key === 'wordmark') {
      entry[key] = String(raw[key]).slice(0, 80);
    } else if (typeof raw[key] === 'boolean') {
      entry[key] = raw[key];
    } else {
      const n = Number(raw[key]);
      if (Number.isFinite(n)) entry[key] = n;
    }
  }
  return entry;
}

async function readManifest() {
  await ensureFolders();
  try {
    const raw = await fsp.readFile(MANIFEST, 'utf8');
    const parsed = JSON.parse(raw);
    const entries = Array.isArray(parsed?.entries)
      ? parsed.entries.map(cleanEntry).filter(Boolean)
      : [];
    return { version: 1, entries };
  } catch (err) {
    if (err.code !== 'ENOENT') console.error('[intro] could not read intros.json:', err.message);
    return { version: 1, entries: [] };
  }
}

async function writeManifest(raw) {
  await ensureFolders();
  const entries = Array.isArray(raw?.entries)
    ? raw.entries.map(cleanEntry).filter(Boolean)
    : [];
  const manifest = { version: 1, entries };
  await fsp.writeFile(MANIFEST, JSON.stringify(manifest, null, 2) + '\n');
  return manifest;
}

async function ensureFolders() {
  await fsp.mkdir(ROOT, { recursive: true });
  await fsp.mkdir(UNPLAYED, { recursive: true });
  await fsp.mkdir(CONVERTED, { recursive: true });
  if (!(await statOf(CHOICE))) await fsp.writeFile(CHOICE, CHOICE_TEMPLATE);
  if (!(await statOf(MANIFEST))) await fsp.writeFile(MANIFEST, MANIFEST_TEMPLATE);
}

/** The file named in choice.txt, or '' for "pick at random". */
async function choice() {
  await ensureFolders();
  try {
    const raw = await fsp.readFile(CHOICE, 'utf8');
    for (const line of raw.split(/\r?\n/)) {
      const trimmed = line.trim();
      if (!trimmed || trimmed.startsWith('#')) continue;
      return trimmed;
    }
  } catch (err) {
    console.error('[intro] could not read choice.txt:', err.message);
  }
  return '';
}

async function describe(file, name) {
  const stat = await statOf(file);
  if (!stat) return null;
  const mtimeMs = Math.round(stat.mtimeMs);
  return {
    name,
    size: stat.size,
    mtimeMs,
    durationMs: await durationMs(file, mtimeMs),
    envelope: await envelopeOf(file, mtimeMs)
  };
}

/**
 * The tracks the app can play right now, plus the ones that were just sent off
 * to be converted. Only already-treated WAVs come back in `tracks`, so the app
 * never downloads something it cannot decode.
 */
async function list() {
  await ensureFolders();
  const tracks = [];
  const pending = [];
  const seen = new Set();

  const entries = await fsp.readdir(ROOT, { withFileTypes: true });
  for (const entry of entries) {
    if (!entry.isFile()) continue;
    const ext = path.extname(entry.name).toLowerCase();
    if (!AUDIO_EXT.has(ext)) continue;
    const src = path.join(ROOT, entry.name);

    // Every audio file goes through the treatment, WAV included: the point of
    // the pass is that nothing you drop in can sound broken, and a WAV straight
    // out of a recorder can still be too hot or too deep for a TV speaker.
    const base = path.parse(entry.name).name;
    const destName = `converted/${base}.wav`;
    const dest = path.join(CONVERTED, `${base}.wav`);
    const srcStat = await statOf(src);
    const destStat = await statOf(dest);
    if (srcStat && destStat && destStat.mtimeMs >= srcStat.mtimeMs) {
      const described = await describe(dest, destName);
      if (described) {
        described.source = entry.name;
        tracks.push(described);
        seen.add(destName);
      }
    } else {
      pending.push(entry.name);
      enqueue(src, dest);
    }
  }

  // A converted file outlives the file it came from, so a track stays playable
  // after the original is deleted. It is also what a treated WAV plays from.
  for (const entry of await fsp.readdir(CONVERTED, { withFileTypes: true })) {
    if (!entry.isFile() || path.extname(entry.name).toLowerCase() !== '.wav') continue;
    const name = `converted/${entry.name}`;
    if (seen.has(name)) continue;
    const described = await describe(path.join(CONVERTED, entry.name), name);
    if (described) tracks.push(described);
  }

  tracks.sort((a, b) => a.name.localeCompare(b.name));
  return { tracks, pending };
}

/** Streams one treated WAV. Only files inside the tracks folder are reachable. */
function send(name, res) {
  const full = path.resolve(ROOT, name);
  const inside = full === ROOT || full.startsWith(ROOT + path.sep);
  if (!inside || path.extname(full).toLowerCase() !== '.wav') {
    return res.status(400).json({ error: 'Not a track' });
  }
  res.sendFile(full, { headers: { 'Cache-Control': 'no-cache' } }, (err) => {
    if (err && !res.headersSent) res.status(404).json({ error: 'Track not found' });
  });
}

module.exports = { list, choice, send, ensureFolders, readManifest, writeManifest, ROOT, CHOICE, MANIFEST };
