'use strict';

/**
 * Strict WebVTT normaliser fixtures.
 * Run: node tests/subtitles.test.js
 */

const assert = require('node:assert');
const { srtToVtt } = require('../lib/subtitles');

const results = [];
function check(name, fn) {
  try {
    fn();
    results.push({ name, ok: true });
  } catch (err) {
    results.push({ name, ok: false, error: err.message });
  }
}

function assertCompliant(vtt, label = 'output') {
  assert.ok(vtt.startsWith('WEBVTT\n\n'), `${label}: missing WEBVTT header → ${JSON.stringify(vtt.slice(0, 30))}`);
  assert.ok(!vtt.includes('\r'), `${label}: CRLF survived`);
  assert.ok(!vtt.includes(',000'), `${label}: comma millisecond separator survived`);
  assert.ok(!/\uFEFF/.test(vtt), `${label}: BOM survived`);
  assert.ok(vtt.endsWith('\n'), `${label}: missing trailing newline`);
  assert.ok(!/\n{3,}/.test(vtt), `${label}: excessive blank lines`);
  // Every timestamp line must be canonical.
  const timeLines = vtt.split('\n').filter((l) => l.includes('-->'));
  for (const line of timeLines) {
    assert.match(line, /^\d{2}:\d{2}:\d{2}\.\d{3} --> \d{2}:\d{2}:\d{2}\.\d{3}$/, `${label}: bad cue line "${line}"`);
  }
  return timeLines.length;
}

check('converts classic CRLF SRT with BOM and cue counters', () => {
  const srt = '\uFEFF1\r\n00:00:01,000 --> 00:00:04,500\r\nHello world\r\n\r\n2\r\n00:00:05,250 --> 00:00:07,000\r\nSecond line\r\n';
  const vtt = srtToVtt(srt);
  assertCompliant(vtt);
  assert.ok(!vtt.includes('\r1\n'), 'cue counter survived');
  assert.match(vtt, /00:00:01\.000 --> 00:00:04\.500/);
  assert.match(vtt, /00:00:05\.250 --> 00:00:07\.000/);
  assert.ok(vtt.includes('Hello world'));
});

check('pads single-digit hours and milliseconds', () => {
  const srt = '1\n0:00:01,5 --> 0:00:03,75\nTiny timestamps\n';
  const vtt = srtToVtt(srt);
  assertCompliant(vtt);
  assert.match(vtt, /00:00:01\.500 --> 00:00:03\.750/);
});

check('normalises short MM:SS,mmm timestamps', () => {
  const srt = '01:05,000 --> 01:09,250\nShort form cue\n';
  const vtt = srtToVtt(srt);
  assertCompliant(vtt);
  assert.match(vtt, /00:01:05\.000 --> 00:01:09\.250/);
});

check('is idempotent on existing WebVTT', () => {
  const vtt = 'WEBVTT\n\n00:00:01.000 --> 00:00:02.000\nAlready vtt\n';
  const once = srtToVtt(vtt);
  const twice = srtToVtt(once);
  assert.equal(once, twice);
  assert.equal((twice.match(/WEBVTT/g) || []).length, 1, 'duplicated WEBVTT header');
});

check('rebuilds header with metadata suffix', () => {
  const vtt = 'WEBVTT - my movie\n\n00:00:01.000 --> 00:00:02.000\nCue\n';
  const out = srtToVtt(vtt);
  assert.ok(out.startsWith('WEBVTT\n\n'));
  assert.equal((out.match(/WEBVTT/g) || []).length, 1);
});

check('strips SSA overrides and font tags', () => {
  const srt = '1\n00:00:01,000 --> 00:00:02,000\n{\\an8}<font color="#ffffff">Top line</font>\n';
  const vtt = srtToVtt(srt);
  assertCompliant(vtt);
  assert.ok(!vtt.includes('{\\an8}'));
  assert.ok(!/font/i.test(vtt));
  assert.ok(vtt.includes('Top line'));
});

check('preserves UTF-8 text', () => {
  const srt = '1\n00:00:01,000 --> 00:00:02,000\nGrüße, 世界 — café\n';
  const vtt = srtToVtt(srt);
  assert.ok(vtt.includes('Grüße, 世界 — café'));
});

check('handles multi-line cues', () => {
  const srt = '1\n00:00:01,000 --> 00:00:02,000\nLine one\nLine two\n\n';
  const vtt = srtToVtt(srt);
  const cues = assertCompliant(vtt);
  assert.equal(cues, 1);
  assert.ok(vtt.includes('Line one\nLine two'));
});

check('handles empty input', () => {
  assert.equal(srtToVtt(''), 'WEBVTT\n\n');
  assert.equal(srtToVtt(null), 'WEBVTT\n\n');
});

check('handles Buffer input', () => {
  const vtt = srtToVtt(Buffer.from('1\n00:00:01,000 --> 00:00:02,000\nBuffered\n', 'utf8'));
  assertCompliant(vtt);
});

check('normalises arrows with irregular spacing', () => {
  const srt = '1\n00:00:01,000-->00:00:02,000\nTight arrow\n';
  const vtt = srtToVtt(srt);
  assert.ok(vtt.includes('00:00:01.000 --> 00:00:02.000'));
});

const failed = results.filter((r) => !r.ok);
for (const r of results) console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name}${r.ok ? '' : ` — ${r.error}`}`);
if (failed.length) {
  console.error(`\n${failed.length}/${results.length} checks failed`);
  process.exit(1);
}
console.log(`\nAll ${results.length} subtitle checks passed.`);
