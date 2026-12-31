'use strict';

const assert = require('node:assert');
const fs = require('node:fs');
const path = require('node:path');
const vm = require('node:vm');
const {
  QUALITY_PRESETS,
  normalizeQualityPreset,
  buildTranscodeFfmpegArgs
} = require('../lib/stream-quality');

let passed = 0;
let failed = 0;

function test(name, fn) {
  try {
    fn();
    passed++;
    console.log(`PASS  ${name}`);
  } catch (err) {
    failed++;
    console.error(`FAIL  ${name}\n  ${err && err.stack ? err.stack : err}`);
  }
}

test('normalizeQualityPreset allowlists orig/1080/720/480 and rejects arbitrary input', () => {
  assert.strictEqual(normalizeQualityPreset('orig').id, 'orig');
  assert.strictEqual(normalizeQualityPreset('original').id, 'orig');
  assert.strictEqual(normalizeQualityPreset('1080').maxrate, '8M');
  assert.strictEqual(normalizeQualityPreset('1080p').height, 1080);
  assert.strictEqual(normalizeQualityPreset('720').maxrate, '4M');
  assert.strictEqual(normalizeQualityPreset('480').maxrate, '1.5M');

  // Command injection / bogus values fall back safely to orig
  assert.strictEqual(normalizeQualityPreset('720; rm -rf /').id, 'orig');
  assert.strictEqual(normalizeQualityPreset('4k').id, 'orig');
  assert.strictEqual(normalizeQualityPreset(null).id, 'orig');
  assert.strictEqual(Object.keys(QUALITY_PRESETS).length, 4);
});

test('buildTranscodeFfmpegArgs preserves native copy and VAAPI paths for quality=orig', () => {
  const copyArgs = buildTranscodeFfmpegArgs({
    targetPath: '/media/movie.mkv',
    startSec: 120,
    audioIdx: 1,
    videoIsNative: true,
    quality: 'orig'
  });
  assert.ok(copyArgs.includes('-ss') && copyArgs.includes('120'));
  assert.ok(copyArgs.includes('-c:v') && copyArgs[copyArgs.indexOf('-c:v') + 1] === 'copy');
  assert.ok(!copyArgs.includes('-vf'));
  assert.ok(!copyArgs.includes('-maxrate'));
  assert.ok(copyArgs.includes('0:a:1?'));

  const vaapiArgs = buildTranscodeFfmpegArgs({
    targetPath: '/media/hevc10.mkv',
    startSec: 0,
    audioIdx: 0,
    videoIsNative: false,
    quality: 'orig'
  });
  assert.ok(!vaapiArgs.includes('-ss'));
  assert.ok(vaapiArgs.includes('h264_vaapi'));
  assert.ok(vaapiArgs.includes('/dev/dri/renderD128'));
});

test('buildTranscodeFfmpegArgs generates safe scale, maxrate, bufsize & veryfast preset for capped qualities', () => {
  const args720 = buildTranscodeFfmpegArgs({
    targetPath: '/media/4k-remux.mkv',
    startSec: 45,
    audioIdx: 0,
    videoIsNative: true,
    quality: '720'
  });
  assert.strictEqual(args720[args720.indexOf('-vf') + 1], 'scale=-2:720');
  assert.strictEqual(args720[args720.indexOf('-c:v') + 1], 'libx264');
  assert.strictEqual(args720[args720.indexOf('-preset') + 1], 'veryfast');
  assert.strictEqual(args720[args720.indexOf('-maxrate') + 1], '4M');
  assert.strictEqual(args720[args720.indexOf('-bufsize') + 1], '8M');
  assert.ok(!args720.includes('-hwaccel'));

  const args480 = buildTranscodeFfmpegArgs({
    targetPath: '/media/4k-remux.mkv',
    quality: '480'
  });
  assert.strictEqual(args480[args480.indexOf('-vf') + 1], 'scale=-2:480');
  assert.strictEqual(args480[args480.indexOf('-maxrate') + 1], '1.5M');
  assert.strictEqual(args480[args480.indexOf('-bufsize') + 1], '3M');
});

test('public/watch.html inline JS parses cleanly and wires Quality, PiP, and Shared Queue Up-Next', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', 'public', 'watch.html'), 'utf8');
  const scripts = [...html.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi)];
  assert.ok(scripts.length >= 1, 'Expected inline script block in watch.html');
  scripts.forEach((m, i) => {
    new vm.Script(m[1], { filename: `watch.html#script-${i + 1}` });
  });
  assert.ok(html.includes('id="qualitySelect"'), 'Missing qualitySelect');
  assert.ok(html.includes('id="pipToggleBtn"'), 'Missing pipToggleBtn');
  assert.ok(html.includes('document.pictureInPictureEnabled'), 'PiP must be gated on pictureInPictureEnabled');
  assert.ok(html.includes('id="sleepTimerSelect"') && html.includes('id="sleepTimerBadge"'), 'Missing sleep timer controls');
  assert.ok(html.includes('function setSleepTimerMinutes'), 'Missing setSleepTimerMinutes handler');
  assert.ok(html.includes('>Picture-in-Picture<') && html.includes('>P<'), 'Missing P shortcut in shortcutsModal');
  assert.ok(html.includes('mh_pref_quality') && html.includes('mh_pref_speed'), 'Missing persistent quality/speed preferences');
  assert.ok(html.includes('mh_pref_volume') && html.includes('mh_pref_muted'), 'Missing persistent volume/muted preferences');
  assert.ok(html.includes("e.code === 'ArrowUp'") && html.includes("e.code === 'ArrowDown'"), 'Missing ArrowUp/ArrowDown volume shortcuts');
  assert.ok(html.includes("e.key === 's'") && html.includes('skipActiveIntro()'), 'Missing S Skip Intro shortcut');
  assert.ok(html.includes("e.key === 'j'") && html.includes("e.key === 'k'") && html.includes("e.key === 'l'"), 'Missing J/K/L playback shortcuts');
  assert.ok(html.includes('/^[0-9]$/.test(e.key)') && html.includes('seekToEffectiveTime'), 'Missing 0-9 percentage seek shortcuts');
  assert.ok(html.includes('/api/tv/control/queue'), 'Missing Shared Queue fetch');
  assert.ok(html.includes('/api/tv/control/queue/consume'), 'Missing Shared Queue consume');
});

test('public/search.html inline JS parses cleanly and wires global / focus + Esc clear/blur', () => {
  const html = fs.readFileSync(path.join(__dirname, '..', 'public', 'search.html'), 'utf8');
  const scripts = [...html.matchAll(/<script(?![^>]*\bsrc=)[^>]*>([\s\S]*?)<\/script>/gi)];
  assert.ok(scripts.length >= 1, 'Expected inline script block in search.html');
  scripts.forEach((m, i) => {
    new vm.Script(m[1], { filename: `search.html#script-${i + 1}` });
  });
  assert.ok(html.includes("e.key === '/'") && html.includes("getElementById('searchInput')"), 'Missing global / search focus shortcut');
});

console.log(`\n${passed}/${passed + failed} stream-quality & watch.html checks passed.`);
if (failed > 0) process.exit(1);
