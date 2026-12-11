#!/usr/bin/env node
/**
 * Removes torrent_streams rows whose release name does not start with the
 * catalog title (or whose release year is more than a year off). These rows
 * were stored by older, looser title matching and show up as unrelated
 * results (e.g. anime releases under "It (2017)").
 *
 * Usage: node --env-file=.env scripts/cleanup-mismatched-streams.js [--dry-run]
 */
const { Client } = require('pg');

const DRY_RUN = process.argv.includes('--dry-run');

const tokenize = (value) => String(value || '')
  .toLowerCase()
  .replace(/&/g, ' and ')
  .replace(/[^a-z0-9]+/g, ' ')
  .trim()
  .split(' ')
  .filter(Boolean);

const stripLeadingGroups = (value) => {
  let text = String(value || '').trim();
  let previous;
  do {
    previous = text;
    text = text.replace(/^[\[({][^\])}]*[\])}]\s*/, '');
  } while (text !== previous);
  return text;
};

const RELEASE_STOP_TOKENS = new Set([
  '4k', '8k', 'uhd', 'hdr', 'hdr10', 'dv', 'sdr',
  'bluray', 'bdrip', 'brrip', 'webrip', 'webdl', 'web', 'hdtv',
  'dvdrip', 'dvd', 'remux', 'x264', 'x265', 'h264', 'h265',
  'hevc', 'av1', 'aac', 'ac3', 'eac3', 'dts', 'dd', 'ddp', 'atmos',
  'mkv', 'mp4', 'avi', 'iso',
  'proper', 'repack', 'rerip', 'extended', 'uncut', 'remastered',
  'imax', 'directors', 'theatrical', 'complete', 'season', 'series',
  'multi', 'dual', 'ita', 'eng', 'fre', 'ger', 'spa', 'rus', 'jpn'
]);

const isReleaseStopToken = (token) => {
  if (!token) return false;
  if (/^(19|20)\d{2}$/.test(token)) return true;
  if (/^\d{3,4}p$/.test(token)) return true;
  if (/^s\d{1,2}(e\d{1,3})?$/.test(token)) return true;
  if (/^e\d{1,3}$/.test(token)) return true;
  return RELEASE_STOP_TOKENS.has(token);
};

const startsWithRequestedTitle = (tokens, requested) => {
  if (!requested.length || requested.length > tokens.length) return false;
  for (let i = 0; i < requested.length; i++) {
    if (tokens[i] !== requested[i]) return false;
  }
  return tokens.length === requested.length || isReleaseStopToken(tokens[requested.length]);
};

const isMismatch = (row) => {
  const tokens = tokenize(stripLeadingGroups(row.release_title));
  const requested = tokenize(row.catalog_title);
  if (!startsWithRequestedTitle(tokens, requested)) return true;
  if (row.media_type === 'movie' && row.release_year) {
    const yearToken = tokens.find((t) => /^(19|20)\d{2}$/.test(t));
    if (yearToken && Math.abs(parseInt(yearToken, 10) - row.release_year) > 1) return true;
  }
  return false;
};

(async () => {
  const client = new Client({
    host: process.env.PG_HOST || '127.0.0.1',
    port: parseInt(process.env.PG_PORT || '5432', 10),
    user: process.env.PG_USER,
    password: process.env.PG_PASSWORD,
    database: process.env.PG_DB
  });
  await client.connect();

  const { rows } = await client.query(`
    SELECT ts.info_hash, ts.release_title, ts.media_type,
           l.title AS catalog_title, l.release_year
    FROM torrent_streams ts
    JOIN local_media_catalog l
      ON l.media_type = ts.media_type AND l.tmdb_id = ts.tmdb_id
  `);

  const bad = rows.filter(isMismatch).map((r) => r.info_hash);
  console.log(`scanned ${rows.length} stream(s); mismatched: ${bad.length}`);

  if (!DRY_RUN && bad.length) {
    const res = await client.query('DELETE FROM torrent_streams WHERE info_hash = ANY($1)', [bad]);
    console.log(`deleted ${res.rowCount} row(s)`);
  } else if (DRY_RUN) {
    console.log('dry run: nothing deleted');
  }

  await client.end();
})().catch((err) => {
  console.error('ERR', err.message);
  process.exit(1);
});
