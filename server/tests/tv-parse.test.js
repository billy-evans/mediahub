'use strict';

/**
 * TV release-name → season/episode classifier tests.
 * Run: node tests/tv-parse.test.js
 *
 * Every "episode" fixture below is a real-world release form that the previous
 * single-regex `parseTvInfo` misread. Two failure classes:
 *   - forms with an explicit season+episode but a separator (S01.E05, S01 E05,
 *     "Season 1 Episode 5", S01EP05) were stored as *season packs*, so the file
 *     leaked into every episode of that season and the wrong episode could play;
 *   - `1x05` and bare `E05` forms were left unparsed (season/episode null), so
 *     they were invisible for every episode.
 */

const assert = require('node:assert');
const { parseTvInfo, parseEpisodeFile, fileMatchesEpisode } = require('../lib/tv-parse');

const results = [];
function check(name, fn) {
  try {
    fn();
    results.push({ name, ok: true });
  } catch (err) {
    results.push({ name, ok: false, error: err.message });
  }
}

const isEpisode = (title, season, episode, type = 'tv') =>
  assert.deepStrictEqual(parseTvInfo(title, type), { season, episode, isSeasonPack: false });
const isPack = (title, season, type = 'tv') =>
  assert.deepStrictEqual(parseTvInfo(title, type), { season, episode: null, isSeasonPack: true });
const isUnknown = (title, type = 'tv') =>
  assert.deepStrictEqual(parseTvInfo(title, type), { season: null, episode: null, isSeasonPack: false });

// ------------------------------------------------------------------ SxxExx forms
check('parses a contiguous SxxExx', () => isEpisode('Show.S01E05.1080p.WEB-DL.x264', 1, 5));
check('parses Sxx.Exx (dot separator)', () => isEpisode('Show.S01.E05.1080p.WEB-DL.x264', 1, 5));
check('parses Sxx Exx (space separator)', () => isEpisode('Show.S01 E05.1080p.WEB-DL', 1, 5));
check('parses Sxx-Exx (dash separator)', () => isEpisode('Show.S01-E05.1080p', 1, 5));
check('parses Sxx_Exx (underscore separator)', () => isEpisode('Show.S01_E05.1080p', 1, 5));
check('parses lowercase s1e5', () => isEpisode('Show.s1e5.720p.HDTV', 1, 5));
check('parses SxxEPxx', () => isEpisode('Show.S01EP05.1080p.WEB', 1, 5));
check('parses Sxx.EPxx', () => isEpisode('Show.S01.EP05.1080p.WEB', 1, 5));
check('parses 3-digit episode numbers', () => isEpisode('Show.S01E105.1080p.WEB', 1, 105));
check('keeps the first episode of a contiguous multi-episode file', () => isEpisode('Show.S01E05E06.1080p.WEB', 1, 5));
check('treats a dash range as a season pack', () => isPack('Show.S01E05-E06.1080p.WEB', 1));

// ------------------------------------------------------------------ 1x05 form
check('parses 1x05', () => isEpisode('Show.1x05.1080p.WEB', 1, 5));
check('parses 1x5', () => isEpisode('Show.1x5.HDTV.x264', 1, 5));
check('parses 5x05', () => isEpisode('Show.5x05.1080p', 5, 5));
check('parses a bracketed 1x05', () => isEpisode('[Group] Show [1x05] [1080p]', 1, 5));

// ------------------------------------------------------------------ Season N Episode M
check('parses "Season 1 Episode 5"', () => isEpisode('Show.Season.1.Episode.5.1080p', 1, 5));
check('parses "Season 1 Episode 5" with spaces', () => isEpisode('Show Season 1 Episode 5 1080p', 1, 5));
check('parses "Season 1 Ep 5"', () => isEpisode('Show Season 1 Ep 5 720p', 1, 5));

// ------------------------------------------------------------------ bare episode
check('parses a bare E05 with unknown season', () => isEpisode('Show.E05.1080p.WEB', null, 5));
check('parses a bare Ep.05 with unknown season', () => isEpisode('Show.Ep.05.1080p.WEB', null, 5));

// ------------------------------------------------------------------ season packs
check('parses Sxx as a season pack', () => isPack('Show.S01.1080p.WEB-DL', 1));
check('parses S1 as a season pack', () => isPack('Show.S1.COMPLETE.1080p', 1));
check('parses "Season 1" as a season pack', () => isPack('Show.Season.1.1080p.WEB-DL', 1));
check('parses "Season 1 COMPLETE" as a season pack', () => isPack('Show.Season 1 COMPLETE 1080p', 1));
check('parses "Series 2" as a season pack', () => isPack('Show.Series.2.1080p', 2));

// ------------------------------------------------------------------ bundles (multi-episode files → season pack)
check('treats a spaced dash range as a pack', () => isPack('Sex Education S01 E01-08 Hindi English 1080p', 1));
check('treats an "and" list as a pack', () => isPack('The Rings of Power S01 E01 and E02 -1080', 1));
check('treats a "Dub E01-E18" range as a pack', () => isPack('Love.Death.&.Robots S01.Dub E01-E18', 1));
check('treats a bracketed range as a pack', () => isPack('Rings of Power S01 [1080p E01-3 COMBINED Hindi WEB-DL]', 1));
check('does not turn a bare adjacent episode into a pack', () => isEpisode('Rings of Power S03E01 E04 MULTi 2160p AMZN', 3, 1));

// ------------------------------------------------------------------ real-world rows (prod torrent_streams)
check('parses the real separated Sxx.Exx row', () => isEpisode('IT Welcome to Derry [2025] s01.e04 Dual YG', 1, 4));

// ------------------------------------------------------------------ false positives
check('does not treat "Extended" after Sxx as an episode', () => isPack('Show.S01.Extended.1080p', 1));
check('does not treat "DVDRip" after Sxx as an episode', () => isPack('Show.S01.DVDRip.x264-DEEP', 1));
check('ignores a plain movie release', () => isUnknown('Movie.2019.1080p.WEB-DL'));
check('ignores a resolution like 1920x1080', () => isUnknown('Movie.1920x1080.WEB-DL'));
check('ignores a resolution like 1280x720', () => isUnknown('Movie.1280x720.BluRay'));
check('ignores a title starting with "Se" (Se7en)', () => isUnknown('Se7en.1995.1080p.BluRay'));
check('ignores a word starting with S (Sicario)', () => isUnknown('Sicario.2015.1080p.WEB-DL'));
check('prefers the episode form over a resolution token', () => isEpisode('Show.1280x720.S01E05', 1, 5));
check('ignores an empty string', () => isUnknown(''));

// ------------------------------------------------------------------ movies are never episodes
check('a movie "Episode 5" title is not an episode', () => isUnknown('Star Wars Episode 5 The Empire Strikes Back 1980 x264', 'movie'));
check('a movie "4X3" marker is not season 4 episode 3', () => isUnknown('The Shining [1980] [FULLSCREEN / 4X3 / COMPLETE EDITION] 18X', 'movie'));
check('a movie "16x9" marker is not season 16 episode 9', () => isUnknown('Conclave (2024) Film - Mp4 x264 AC3 1080p (16x9)', 'movie'));
check('a movie 1x05 title is not an episode', () => isUnknown('Show.1x05.1080p.WEB', 'movie'));
check('an unknown media type is not classified', () => isUnknown('Show.S01E05.1080p.WEB', ''));

// ------------------------------------------------------------------ aspect ratios on TV releases
check('ignores a 16x9 aspect ratio on a TV release', () => isUnknown('Show 16x9 1080p WEB-DL'));
check('ignores a 4x3 aspect ratio on a TV release', () => isUnknown('Show 4x3 DVDRip'));

// ------------------------------------------------------------------ per-file matching (episode → the right video)
const matches = (file, s, e, fb = null) => assert.strictEqual(fileMatchesEpisode(file, s, e, fb), true, `expected ${file} to match S${s}E${e}`);
const notMatches = (file, s, e, fb = null) => assert.strictEqual(fileMatchesEpisode(file, s, e, fb), false, `expected ${file} NOT to match S${s}E${e}`);

check('file: a plain single-episode file matches exactly', () => matches('Show.S01E05.1080p.WEB-DL.mkv', 1, 5));
check('file: a dot-separated episode matches', () => matches('Show.S01.E05.1080p.mkv', 1, 5));
check('file: a 1x05 episode matches', () => matches('Show.1x05.720p.mkv', 1, 5));
check('file: a "Season 1 Episode 5" file matches', () => matches('Show Season 1 Episode 5.mkv', 1, 5));
check('file: a bare E05 matches when the torrent gives the season', () => matches('Show.E05.mkv', 1, 5, 1));
check('file: a bare E05 does NOT match without a season', () => notMatches('Show.E05.mkv', 1, 5));
check('file: the wrong episode does not match', () => notMatches('Show.S01E05.mkv', 1, 7));
check('file: the wrong season does not match', () => notMatches('Show.S02E05.mkv', 1, 5));
check('file: a season-pack file (no episode) never matches a specific episode', () => notMatches('Show.S01.1080p.WEB-DL.mkv', 1, 5));
check('file: a multi-episode file matches only its first episode', () => {
  matches('Show.S01E05E06.mkv', 1, 5);
  notMatches('Show.S01E05E06.mkv', 1, 6);
});
check('file: a dash range matches only its first episode', () => {
  matches('Show.S01E05-E06.mkv', 1, 5);
  notMatches('Show.S01E05-E06.mkv', 1, 6);
});
check('file: a movie-ish name never matches an episode', () => notMatches('Movie.2019.1080p.WEB-DL.mkv', 1, 5));
check('file: a resolution is not an episode', () => notMatches('Show.1920x1080.mkv', 1, 5));

check('parseEpisodeFile: single episode', () => assert.deepStrictEqual(parseEpisodeFile('Show.S01E05.1080p.mkv'), { season: 1, from: 5, to: 5, isPack: false }));
check('parseEpisodeFile: a range carries from and to', () => assert.deepStrictEqual(parseEpisodeFile('Show.S01E01-08.mkv'), { season: 1, from: 1, to: 8, isPack: false }));
check('parseEpisodeFile: a pack file has no episode', () => assert.deepStrictEqual(parseEpisodeFile('Show.S01.1080p.mkv'), { season: 1, from: null, to: null, isPack: true }));
check('parseEpisodeFile: an unrecognised name', () => assert.deepStrictEqual(parseEpisodeFile('random-file.mkv'), { season: null, from: null, to: null, isPack: false }));

// ------------------------------------------------------------------ report
let failed = 0;
for (const r of results) {
  if (r.ok) console.log(`PASS  ${r.name}`);
  else { failed += 1; console.log(`FAIL  ${r.name}\n      ${r.error}`); }
}
console.log(`\n${results.length - failed}/${results.length} passed`);
process.exit(failed ? 1 : 0);
