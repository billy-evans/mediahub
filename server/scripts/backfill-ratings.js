'use strict';

/**
 * Backfill missing scores in the warehouse for titles that need them.
 *
 * The local catalogue carries artwork for nearly every title but a score for
 * only some, so a page of arbitrary titles (My List) shows no rating. This
 * fetches the score from TMDB for the titles that are missing one and writes it
 * back, so every surface that reads the catalogue — My List, Home, Browse — has
 * it from then on.
 *
 * Run:  node --env-file=.env scripts/backfill-ratings.js
 */

const axios = require('axios');
const { pool } = require('../lib/pools');

const API_KEY = process.env.TMDB_API_KEY;
const CONCURRENCY = 8;

async function fetchScore(type, id) {
  const { data } = await axios.get(`https://api.themoviedb.org/3/${type}/${id}`, {
    params: { api_key: API_KEY },
    timeout: 8000
  });
  const avg = Number(data && data.vote_average) || 0;
  const count = Number(data && data.vote_count) || 0;
  return { avg, count };
}

async function main() {
  if (!API_KEY) {
    console.error('TMDB_API_KEY is not set (use --env-file=.env)');
    process.exit(1);
  }

  const { rows } = await pool.query(
    `SELECT DISTINCT w.media_type, w.tmdb_id
       FROM user_watchlist w
       LEFT JOIN local_media_catalog c
         ON c.tmdb_id = w.tmdb_id AND c.media_type = w.media_type
      WHERE c.tmdb_id IS NULL OR c.vote_average = 0`
  );

  console.log(`titles needing a score: ${rows.length}`);
  const queue = rows.slice();
  let done = 0;
  let updated = 0;

  const workers = Array.from({ length: CONCURRENCY }, async () => {
    for (;;) {
      const row = queue.shift();
      if (!row) break;
      const type = row.media_type === 'tv' ? 'tv' : 'movie';
      try {
        const { avg, count } = await fetchScore(type, row.tmdb_id);
        if (avg > 0) {
          const res = await pool.query(
            `UPDATE local_media_catalog
                SET vote_average = $1, vote_count = $2
              WHERE media_type = $3 AND tmdb_id = $4`,
            [avg, count, type, row.tmdb_id]
          );
          updated += res.rowCount || 0;
        }
      } catch (err) {
        // A single miss (removed from TMDB, network blip) must not stop the run.
      }
      done += 1;
      if (done % 25 === 0) console.log(`  ${done}/${rows.length} checked, ${updated} updated`);
    }
  });

  await Promise.all(workers);
  console.log(`finished: ${done} checked, ${updated} rows updated`);
  await pool.end();
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
