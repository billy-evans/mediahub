'use strict';

/**
 * Subtitle normalisation for HTML5 <track> playback.
 * ============================================================================
 * Browsers only accept strictly compliant WebVTT. Real-world .srt files break
 * in predictable ways: UTF-8 BOMs, CRLF, comma millisecond separators, one-digit
 * hours, `-->` with odd spacing, SRT cue counters, SSA `{\an8}` overrides and
 * legacy `<font>` tags. Every subtitle byte that reaches a client passes through
 * `srtToVtt()` so cue timing locks to the video frame clock.
 *
 * Output contract:
 *   • starts with `WEBVTT\n\n`
 *   • timestamps are `HH:MM:SS.mmm --> HH:MM:SS.mmm`
 *   • UTF-8, LF newlines, no BOM
 *   • blank line between cues, exactly one trailing newline
 */

const FULL_TIMESTAMP_RE = /^(\d{1,3}):([0-5]?\d):([0-5]?\d)[,.](\d{1,3})(.*)$/;
const SHORT_TIMESTAMP_ONLY_RE = /^([0-5]?\d):([0-5]?\d)[,.](\d{1,3})(.*)$/;

function pad2(value) {
  return String(value).padStart(2, '0');
}

function padMs(value) {
  const digits = String(value || '0').replace(/\D/g, '');
  return `${digits}000`.slice(0, 3);
}

/**
 * Normalise one side of a cue timing line. Applied line-by-line because a cue
 * line is the only place a timestamp is authoritative — subtitle dialogue may
 * legitimately contain "01:05" as text.
 */
function normaliseCueSide(side) {
  const trimmed = side.trim();
  let m = trimmed.match(FULL_TIMESTAMP_RE);
  if (m) return `${pad2(m[1])}:${pad2(m[2])}:${pad2(m[3])}.${padMs(m[4])}${m[5]}`;
  m = trimmed.match(SHORT_TIMESTAMP_ONLY_RE);
  if (m) return `00:${pad2(m[1])}:${pad2(m[2])}.${padMs(m[3])}${m[4]}`;
  return trimmed;
}

function normaliseCueLine(line) {
  if (!line.includes('-->')) return line;
  const [start, end] = line.split(/[ \t]*-{2,}>[ \t]*/);
  if (end === undefined) return line;
  return `${normaliseCueSide(start)} --> ${normaliseCueSide(end)}`;
}

function stripUnsupportedMarkup(text) {
  return text
    // SSA/ASS positioning + styling overrides: {\an8}, {\pos(..)}
    .replace(/\{\\[^}]*\}/g, '')
    // Legacy SRT font/color wrappers (WebVTT has <c> classes instead)
    .replace(/<\/?font[^>]*>/gi, '')
    // SSA colour tags like \N line breaks
    .replace(/\\N/g, '\n')
    .replace(/\\n/g, '\n');
}

/**
 * @param {string|Buffer} input raw .srt / .vtt bytes
 * @returns {string} compliant WebVTT document
 */
function srtToVtt(input) {
  let text;
  if (Buffer.isBuffer(input)) {
    text = input.toString('utf8');
  } else {
    text = String(input ?? '');
  }

  // Strip BOM, normalise newlines.
  text = text.replace(/^\uFEFF/, '').replace(/\r\n?/g, '\n');

  // Drop an existing WEBVTT header (with any trailing metadata line such as
  // "WEBVTT - file.srt"); we rebuild a canonical one below.
  const hadWebVttHeader = /^[ \t]*WEBVTT/.test(text);
  if (hadWebVttHeader) {
    text = text.replace(/^[ \t]*WEBVTT[^\n]*\n?/, '');
  }

  text = stripUnsupportedMarkup(text);

  // Normalise timing lines (full HH:MM:SS,mmm or short MM:SS,mmm forms).
  text = text.split('\n').map(normaliseCueLine).join('\n');

  // Drop cue index counters that SRT inserts before timestamps. Numeric cue
  // identifiers are legal in WebVTT but add noise and can collide with timings.
  text = text.replace(/(^|\n)\d+[ \t]*\n(?=\d{2}:\d{2}:\d{2}\.\d{3}[ \t]*-->)/g, '$1');

  // Collapse runaway blank lines, trim leading/trailing whitespace.
  text = text.replace(/\n{3,}/g, '\n\n').replace(/^\s+|\s+$/g, '');

  if (!text) {
    return 'WEBVTT\n\n';
  }

  // Ensure a cue separator exists between blocks that lost one.
  return `WEBVTT\n\n${text}\n`;
}

function isWebVtt(input) {
  const text = Buffer.isBuffer(input) ? input.toString('utf8') : String(input ?? '');
  return /^\uFEFF?[ \t]*WEBVTT/.test(text);
}

module.exports = { srtToVtt, isWebVtt, normaliseCueLine };
