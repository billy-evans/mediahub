'use strict';

/**
 * TV release-name → season/episode classifier.
 *
 * Torrent release names are wildly inconsistent. This module is the single
 * source of truth for turning one into `{ season, episode, isSeasonPack }`,
 * which then drives the `torrent_streams` columns and the episode query in
 * `server.js` (`queryLocalStreams`). Getting this wrong has two real effects:
 *
 *   - a file stored as a *season pack* is returned for every episode of that
 *     season, so the wrong episode can be served;
 *   - a file left unparsed (`season_number IS NULL`, not a pack) matches no
 *     episode at all and is invisible.
 *
 * Only TV releases are classified — a movie title containing "Episode 5" or a
 * "16x9" aspect ratio must stay unknown. Pass the media type; anything other
 * than 'tv' returns the unknown shape.
 *
 * Supported forms (case-insensitive, any of space . _ - between fields):
 *   S01E05, S01.E05, S01 E05, S01-E05, S01EP05, S01.EP05, S1E5
 *   1x05, 1x5, 5x05
 *   Season 1 Episode 5, Season 1 Ep 5
 *   E05, Ep.05                       (season unknown)
 *   S01, Season 1, Series 2          (season pack)
 * A release that bundles several episodes — a dash range ("S01 E01-08") or an
 * "and"/"&"/"+" list ("S01 E01 and E02") — is a season pack: the schema has no
 * way to say "episodes 1-8", and a pack is the established representation for a
 * multi-episode file (the old code did the same).
 */

// A season+episode joined by a letter marker (E / EP / EPISODE).
const SXXEXX = /\bS(\d{1,2})[\s._-]*(?:E|EP|EPISODE)[\s._-]*(\d{1,3})(?!\d)/i;
// "Season 1 Episode 5" / "Season 1 Ep 5" — an explicit episode word after the number.
const SEASON_WORD_EP = /\b(?:Season|Series)[\s._-]*(\d{1,2})[\s._-]*(?:Episode|Ep|E)[\s._-]*(\d{1,3})(?!\d)/i;
// "1x05" — the first number is 1–2 digits, so resolutions like 1920x1080 and
// 1280x720 can never match (their leading run is 4 digits).
const NXNN = /(?:^|[\s._\-[(])(\d{1,2})x(\d{1,3})(?!\d)/i;
// A bare episode marker with no season (season stays unknown).
const BARE_EP = /(?:^|[\s._\-[(])(?:E|EP|EPISODE)[\s._-]*(\d{1,3})(?!\d)/i;
// A season with no episode → season pack.
const SEASON_WORD = /\b(?:Season|Series)[\s._-]*(\d{1,2})(?!\d)/i;
const SEASON_SHORT = /\bS(\d{1,2})(?!\d)/i;

// What follows a single episode that means the file bundles more: a dash range
// ("-E06", "-08") or an "and"/"&"/"+" list ("and E02"). The trailing
// (?![\dpPiI]) keeps a resolution ("-720p", "-1080") from looking like a range.
const BUNDLE_AFTER = /^(?:[\s._-]*[-\u2013~][\s._-]*(?:E|EP)?\d{1,3}(?![\dpPiI])|[\s._-]*(?:and|&|\+)[\s._-]*(?:E|EP)?\d{1,3}(?![\dpPiI]))/i;

// "16x9" and friends are aspect ratios, not season 16 episode 9.
const ASPECT_RATIOS = new Set(['4x3', '16x9', '16x10', '21x9', '5x4', '1x1', '2x1', '3x2', '2x3']);

const unknown = () => ({ season: null, episode: null, isSeasonPack: false });
const episodeOf = (s, e) => ({ season: parseInt(s, 10), episode: parseInt(e, 10), isSeasonPack: false });
const packOf = (s) => ({ season: parseInt(s, 10), episode: null, isSeasonPack: true });

function parseTvInfo(title = '', mediaType = 'tv') {
  if (mediaType !== 'tv') return unknown();
  const text = String(title || '');

  const afterMatch = (m) => text.slice(m.index + m[0].length);

  let m = text.match(SXXEXX);
  if (m) return BUNDLE_AFTER.test(afterMatch(m)) ? packOf(m[1]) : episodeOf(m[1], m[2]);

  m = text.match(SEASON_WORD_EP);
  if (m) return BUNDLE_AFTER.test(afterMatch(m)) ? packOf(m[1]) : episodeOf(m[1], m[2]);

  m = text.match(NXNN);
  if (m && !ASPECT_RATIOS.has(`${m[1]}x${m[2]}`.toLowerCase())) return episodeOf(m[1], m[2]);

  // A bare "E05" only counts when the season is not stated elsewhere — if it is
  // ("S01.Dub E01-E18"), this is a pack or a bundle, not episode 5 of nothing.
  if (!SEASON_SHORT.test(text) && !SEASON_WORD.test(text)) {
    m = text.match(BARE_EP);
    if (m) return { season: null, episode: parseInt(m[1], 10), isSeasonPack: false };
  }

  m = text.match(SEASON_WORD);
  if (m) return packOf(m[1]);

  m = text.match(SEASON_SHORT);
  if (m) return packOf(m[1]);

  return unknown();
}

// --- Per-FILE episode matching (the file selection inside a torrent) ---------
// A torrent is a bag of files. When a viewer asks for S05E03 we must serve the
// file that IS S05E03 and nothing else. This is stricter than parseTvInfo: a
// name with no episode at all ("Show.S01.1080p.mkv" — a whole season in one
// file) can NOT be served for one episode, because playback would start at the
// file's beginning (episode 1), so it is reported as `isPack` and never matched.

// A trailing range/list on a file name: "E05-E06", "-08", "E05E06", "E05 and E06".
const RANGE_AFTER = /^\s*(?:[-\u2013~]\s*(?:E|EP)?(\d{1,3})(?![\dpPiI])|(?:and|&|\+)\s*(?:E|EP)?(\d{1,3})(?![\dpPiI])|E(\d{1,3})(?!\d))/i;

function rangeEndAfter(text, endIndex, fallback) {
  const r = text.slice(endIndex).match(RANGE_AFTER);
  if (!r) return fallback;
  const end = r[1] || r[2] || r[3];
  return end ? parseInt(end, 10) : fallback;
}

/**
 * Parse one file name → { season, from, to, isPack }.
 *  - from === to : a single episode file.
 *  - from <  to  : a multi-episode file (only `from` is safely playable).
 *  - isPack      : the name has no episode (whole-season single file) → never
 *                  matches a specific episode.
 *  - season null : the season is not stated (a bare "E05").
 */
function parseEpisodeFile(name = '') {
  const text = String(name || '');
  let m = text.match(SXXEXX);
  if (m) {
    const from = parseInt(m[2], 10);
    return { season: parseInt(m[1], 10), from, to: rangeEndAfter(text, m.index + m[0].length, from), isPack: false };
  }
  m = text.match(SEASON_WORD_EP);
  if (m) {
    const from = parseInt(m[2], 10);
    return { season: parseInt(m[1], 10), from, to: rangeEndAfter(text, m.index + m[0].length, from), isPack: false };
  }
  m = text.match(NXNN);
  if (m && !ASPECT_RATIOS.has(`${m[1]}x${m[2]}`.toLowerCase())) {
    const from = parseInt(m[2], 10);
    return { season: parseInt(m[1], 10), from, to: from, isPack: false };
  }
  m = text.match(BARE_EP);
  if (m) {
    const from = parseInt(m[1], 10);
    return { season: null, from, to: rangeEndAfter(text, m.index + m[0].length, from), isPack: false };
  }
  m = text.match(SEASON_WORD) || text.match(SEASON_SHORT);
  if (m) return { season: parseInt(m[1], 10), from: null, to: null, isPack: true };
  return { season: null, from: null, to: null, isPack: false };
}

/**
 * Does `fileName` provably hold episode `season`/`episode`?
 * `fallbackSeason` is the season of the torrent the file lives in (from its
 * release title), used when the file name itself omits the season.
 * Only the FIRST episode of a multi-episode file matches — playing the file for
 * a later episode would start at the wrong point.
 */
function fileMatchesEpisode(fileName, season, episode, fallbackSeason = null) {
  const f = parseEpisodeFile(fileName);
  if (f.from == null) return false;
  const fileSeason = f.season != null ? f.season : (fallbackSeason != null ? Number(fallbackSeason) : null);
  if (fileSeason == null) return false;
  if (Number(fileSeason) !== Number(season)) return false;
  return Number(f.from) === Number(episode);
}

module.exports = { parseTvInfo, parseEpisodeFile, fileMatchesEpisode };
