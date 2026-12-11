'use strict';

/**
 * Repair a Letterboxd watchlist that was damaged by the old matching bug.
 *
 * Background
 * ----------
 * The original sync searched TMDB movies only and blindly took `results[0]`.
 * For any Letterboxd entry that TMDB has as a TV series (Normal People,
 * Chernobyl, The Penguin, …) that meant filing a completely unrelated film,
 * and because the sync never deleted anything those wrong rows then piled up
 * (two different wrong films for the same entry, years apart).
 *
 * What this script does
 * ---------------------
 * It rebuilds the list from Letterboxd and then looks for rows that are, with
 * certainty, debris from that bug: a watchlist row whose TMDB id a search for
 * one of your Letterboxd titles returned, but which the corrected matcher
 * rejected. Anything else — titles you added by hand, titles simply removed
 * from Letterboxd — is left completely alone.
 *
 * Usage
 * -----
 *   node --env-file=.env scripts/repair-letterboxd-watchlist.js <letterboxd-url> [--apply]
 *
 * Without `--apply` it is a dry run and prints what it would delete. It never
 * deletes rows that are not explainable as bug debris.
 */

const axios = require('axios');
const { Pool } = require('pg');
const { pickBestMatch, parseLetterboxdHtml } = require('../lib/letterboxd-match');

const args = process.argv.slice(2);
const apply = args.includes('--apply');
const listUrl = args.find((a) => !a.startsWith('--'));

if (!listUrl) {
  console.error('Usage: node --env-file=.env scripts/repair-letterboxd-watchlist.js <letterboxd-url> [--apply]');
  process.exit(2);
}

const pool = new Pool({
  user: process.env.PG_USER || 'mediahub',
  host: process.env.PG_HOST || '127.0.0.1',
  port: Number(process.env.PG_PORT || 5432),
  database: process.env.PG_DB || 'hubdb',
  password: process.env.PG_PASSWORD || ''
});

const TMDB_KEY = process.env.TMDB_API_KEY;
if (!TMDB_KEY) {
  console.error('TMDB_API_KEY is not set (run with --env-file=.env).');
  process.exit(2);
}

const sleep = (ms) => new Promise((r) => setTimeout(r, ms));

async function tmdbSearch(path, params) {
  for (let attempt = 0; attempt < 3; attempt += 1) {
    try {
      const { data } = await axios.get(`https://api.themoviedb.org/3/${path}`, {
        params: { ...params, api_key: TMDB_KEY },
        timeout: 10000
      });
      return data.results || [];
    } catch (_) {
      await sleep(700);
    }
  }
  return [];
}

function toCandidates(results, mediaType) {
  return (results || []).map((r) => {
    const isTv = mediaType === 'tv';
    const title = isTv ? (r.name || r.original_name) : (r.title || r.original_title);
    const original = isTv ? r.original_name : r.original_title;
    const date = (isTv ? r.first_air_date : r.release_date) || '';
    return {
      id: r.id,
      mediaType,
      title,
      titles: [...new Set([title, original].filter(Boolean))],
      year: date.slice(0, 4),
      popularity: r.popularity,
      vote_count: r.vote_count
    };
  });
}

async function scrapeList(url) {
  const base = url.replace(/\/+$/, '') + '/';
  const films = [];
  for (let page = 1; page <= 50; page += 1) {
    if (page > 1) await sleep(1200);
    const pageUrl = page === 1 ? base : `${base}page/${page}/`;
    let html;
    try {
      const { data } = await axios.get(pageUrl, {
        headers: { 'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36' },
        timeout: 10000
      });
      html = data;
    } catch (err) {
      throw new Error(`Could not read ${pageUrl}: ${err.message}`);
    }
    const pageFilms = parseLetterboxdHtml(html);
    if (!pageFilms.length) break;
    films.push(...pageFilms);
  }
  return films;
}

async function main() {
  console.log(`Scraping ${listUrl} …`);
  const films = await scrapeList(listUrl);
  if (!films.length) {
    console.error('No films found — refusing to continue.');
    process.exit(1);
  }
  console.log(`Found ${films.length} Letterboxd entries.`);

  const validated = new Set();   // `${type}:${id}` the corrected matcher chose
  const rejected = new Map();    // `${type}:${id}` -> the Letterboxd title it came from

  for (let i = 0; i < films.length; i += 1) {
    const { title, year } = films[i];
    const withYear = year ? { query: title, year } : { query: title };
    const tvWithYear = year ? { query: title, first_air_date_year: year } : { query: title };

    const candidates = [
      ...toCandidates(await tmdbSearch('search/movie', withYear), 'movie'),
      ...toCandidates(await tmdbSearch('search/tv', tvWithYear), 'tv')
    ];
    let best = pickBestMatch({ queryTitle: title, queryYear: year, candidates });
    if (!best && year) {
      const seen = new Set();
      const more = [
        ...toCandidates(await tmdbSearch('search/movie', { query: title }), 'movie'),
        ...toCandidates(await tmdbSearch('search/tv', { query: title }), 'tv')
      ];
      for (const c of [...candidates, ...more]) {
        const key = `${c.mediaType}:${c.id}`;
        if (seen.has(key)) continue;
        seen.add(key);
        candidates.push(c);
      }
      best = pickBestMatch({ queryTitle: title, queryYear: year, candidates });
    }

    if (best) {
      validated.add(`${best.mediaType}:${best.id}`);
      for (const c of candidates) {
        const key = `${c.mediaType}:${c.id}`;
        if (key === `${best.mediaType}:${best.id}`) continue;
        if (!rejected.has(key)) rejected.set(key, `${title}${year ? ` (${year})` : ''}`);
      }
    }
    if (i % 25 === 0) process.stdout.write('.');
  }
  console.log(`\nMatched ${validated.size} of ${films.length} entries.`);

  const { rows } = await pool.query(
    'SELECT user_id, profile_id, tmdb_id, media_type, title, release_year FROM user_watchlist'
  );

  const debris = [];
  const untouched = [];
  for (const row of rows) {
    const key = `${row.media_type}:${row.tmdb_id}`;
    if (validated.has(key)) continue;
    if (rejected.has(key)) debris.push({ ...row, via: rejected.get(key) });
    else untouched.push(row);
  }

  console.log(`\nBug debris found: ${debris.length}`);
  for (const d of debris) {
    console.log(`   user ${d.user_id}/${d.profile_id}  ${d.title} (${d.release_year})  tmdb=${d.tmdb_id} ${d.media_type}  ← mis-match for "${d.via}"`);
  }
  console.log(`\nLeft alone (not explainable as bug debris): ${untouched.length}`);
  for (const u of untouched) {
    console.log(`   user ${u.user_id}/${u.profile_id}  ${u.title} (${u.release_year})  tmdb=${u.tmdb_id} ${u.media_type}`);
  }

  if (!debris.length) {
    console.log('\nNothing to repair.');
    return;
  }
  if (!apply) {
    console.log('\nDry run — nothing deleted. Re-run with --apply to remove the debris above.');
    return;
  }

  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    let removed = 0;
    for (const d of debris) {
      const res = await client.query(
        'DELETE FROM user_watchlist WHERE user_id = $1 AND profile_id = $2 AND tmdb_id = $3 AND media_type = $4',
        [d.user_id, d.profile_id, d.tmdb_id, d.media_type]
      );
      removed += res.rowCount;
    }
    await client.query('COMMIT');
    console.log(`\nRemoved ${removed} debris row(s).`);
  } catch (err) {
    await client.query('ROLLBACK');
    throw err;
  } finally {
    client.release();
  }
}

main()
  .then(() => pool.end())
  .catch(async (err) => {
    console.error('Repair failed:', err.message);
    await pool.end().catch(() => {});
    process.exit(1);
  });
