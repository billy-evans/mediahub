'use strict';

/**
 * Discovery engine verification.
 *   Part A — deterministic unit checks (no network, no DB).
 *   Part B — live cache audit against hubdb_test (feed coverage, released-only,
 *            posters, Bayesian sanity).
 *
 * Run: node tests/discovery.test.js
 */

const assert = require('node:assert');
const fs = require('fs');
const path = require('path');
const { Client } = require('pg');
const cron = require('../lib/discovery-cron');

const ROOT = path.join(__dirname, '..');
const results = [];
function check(name, fn) {
  try {
    fn();
    results.push({ name, ok: true });
  } catch (err) {
    results.push({ name, ok: false, error: err.message });
  }
}

function loadEnv() {
  for (const file of ['.env.staging', '.env']) {
    const full = path.join(ROOT, file);
    if (!fs.existsSync(full)) continue;
    for (const line of fs.readFileSync(full, 'utf8').split(/\r?\n/)) {
      const t = line.trim();
      if (!t || t.startsWith('#')) continue;
      const eq = t.indexOf('=');
      if (eq === -1) continue;
      const key = t.slice(0, eq).trim();
      let value = t.slice(eq + 1).trim();
      if ((value.startsWith('"') && value.endsWith('"')) || (value.startsWith("'") && value.endsWith("'"))) {
        value = value.slice(1, -1);
      }
      if (!process.env[key]) process.env[key] = value;
    }
  }
}
loadEnv();

const today = new Date().toISOString().slice(0, 10);
const future = new Date(Date.now() + 400 * 86400000).toISOString().slice(0, 10);

// --- Part A: pure functions -------------------------------------------------
check('Bayesian weighted rating matches WR formula', () => {
  const wr = cron.computeBayesianScore(8.0, 3000, 1500, 6.8);
  const expected = (3000 / 4500) * 8.0 + (1500 / 4500) * 6.8;
  assert.ok(Math.abs(wr - Number(expected.toFixed(3))) < 1e-9, `got ${wr}, expected ${expected}`);
});

check('Bayesian rating penalises tiny vote counts', () => {
  const low = cron.computeBayesianScore(10, 5, 1500, 6.8);
  const high = cron.computeBayesianScore(8, 20000, 1500, 6.8);
  assert.ok(high > low, `${high} should beat ${low}`);
});

check('isReleased rejects future dates', () => {
  assert.equal(cron.isReleased(future, 'Released'), false);
  assert.equal(cron.isReleased(today, 'Released'), true);
});

check('isReleased rejects rumoured / in-production statuses', () => {
  for (const status of ['Rumored', 'Planned', 'In Production', 'Post Production', 'Unreleased', 'Canceled']) {
    assert.equal(cron.isReleased('2020-01-01', status), false, status);
  }
});

check('passesCuration rejects unreleased "Toy Story 5" style entries', () => {
  const feed = cron.FEED_MAP.new_releases;
  const rejected = cron.passesCuration({
    id: 1084242,
    media_type: 'movie',
    title: 'Toy Story 5',
    release_date: future,
    status: 'Planned',
    poster_path: '/p.jpg',
    backdrop_path: '/b.jpg',
    vote_count: 5000,
    vote_average: 8.0
  }, feed);
  assert.equal(rejected, false);
});

check('passesCuration rejects missing artwork', () => {
  const feed = cron.FEED_MAP.trending;
  const base = {
    id: 1, media_type: 'movie', release_date: '2010-01-01', status: 'Released',
    poster_path: '/p.jpg', backdrop_path: '/b.jpg', vote_count: 5000, vote_average: 8
  };
  assert.equal(cron.passesCuration({ ...base, poster_path: null }, feed), false);
  assert.equal(cron.passesCuration({ ...base, backdrop_path: null }, feed), false);
  assert.equal(cron.passesCuration(base, feed), true);
});

check('cult classics enforce >=3 years old, 500-15000 votes, rating >= 7', () => {
  const feed = cron.FEED_MAP.cult_classics;
  const currentYear = new Date().getUTCFullYear();
  const common = { id: 2, media_type: 'movie', status: 'Released', poster_path: '/p.jpg', backdrop_path: '/b.jpg' };
  assert.equal(cron.passesCuration({ ...common, release_date: `${currentYear - 1}-05-01`, vote_count: 2000, vote_average: 8 }, feed), false);
  assert.equal(cron.passesCuration({ ...common, release_date: `${currentYear - 10}-05-01`, vote_count: 400, vote_average: 8 }, feed), false);
  assert.equal(cron.passesCuration({ ...common, release_date: `${currentYear - 10}-05-01`, vote_count: 20000, vote_average: 8 }, feed), false);
  assert.equal(cron.passesCuration({ ...common, release_date: `${currentYear - 10}-05-01`, vote_count: 2000, vote_average: 6.9 }, feed), false);
  assert.equal(cron.passesCuration({ ...common, release_date: `${currentYear - 10}-05-01`, vote_count: 2000, vote_average: 7.8 }, feed), true);
});

check('acclaimed feed uses m >= 1500 confidence floor', () => {
  assert.ok(cron.FEED_MAP.acclaimed.bayesianMinVotes >= 1500);
});

check('all 19 curated feeds are registered with distinct keys', () => {
  assert.equal(cron.FEEDS.length, 19);
  assert.equal(new Set(cron.FEEDS.map((f) => f.key)).size, 19);
  for (const key of ['trending', 'new_releases', 'box_office_giants', 'acclaimed', 'cult_classics',
    'essential_tv', 'nolan', 'tarantino', 'villeneuve', 'fincher', 'scorsese', 'mcu', 'a24', 'hbo',
    'scifi', 'crime', 'action', 'comedy', 'horror']) {
    assert.ok(cron.FEED_MAP[key], `missing feed ${key}`);
  }
});

check('UI rows map onto curated feed keys', () => {
  assert.equal(cron.UI_ROW_FEEDS['trending-weighted'], 'trending');
  assert.equal(cron.UI_ROW_FEEDS['in-cinemas-now'], 'new_releases');
  assert.equal(Object.keys(cron.UI_ROW_FEEDS).length, 19);
});

check('legacy TMDB fingerprints route to curated feeds', () => {
  assert.equal(cron.detectFeedFromTmdbQuery('discover/movie', { sort_by: 'vote_average.desc', 'vote_count.gte': '4000' }), 'acclaimed');
  assert.equal(cron.detectFeedFromTmdbQuery('discover/movie', { with_crew: '525' }), 'nolan');
  assert.equal(cron.detectFeedFromTmdbQuery('discover/movie', { with_companies: '420' }), 'mcu');
  assert.equal(cron.detectFeedFromTmdbQuery('discover/tv', { with_networks: '49' }), 'hbo');
  assert.equal(cron.detectFeedFromTmdbQuery('discover/movie', { with_genres: '878' }), 'scifi');
});

check('nextRunAt schedules the next 03:30 UTC', () => {
  const from = new Date('2026-11-15T04:00:00Z');
  const next = cron.nextRunAt({ hour: 3, minute: 30, timeZone: 'UTC' }, from);
  assert.equal(next.toISOString(), '2026-11-16T03:30:00.000Z');
});

// --- Part B: live cache audit ----------------------------------------------
(async () => {
  const client = new Client({
    host: process.env.PG_HOST || '127.0.0.1',
    port: parseInt(process.env.PG_PORT || '5432', 10),
    user: process.env.PG_USER || 'mediahub',
    password: process.env.PG_PASSWORD || '',
    database: process.env.PG_DB || 'hubdb_test'
  });
  await client.connect();

  try {
    const { rows: counts } = await client.query(
      'SELECT feed_key, COUNT(*)::int AS n FROM discovery_curated_items GROUP BY feed_key'
    );
    const countMap = Object.fromEntries(counts.map((r) => [r.feed_key, r.n]));
    for (const feed of cron.FEEDS) {
      check(`feed ${feed.key} has 20+ cached items`, () => {
        assert.ok((countMap[feed.key] || 0) >= 20, `${feed.key} has ${countMap[feed.key] || 0}`);
      });
    }

    const { rows: violations } = await client.query(
      `SELECT COUNT(*)::int AS n FROM discovery_curated_items
       WHERE release_date > CURRENT_DATE::text
          OR poster_path IS NULL OR poster_path = ''
          OR backdrop_path IS NULL OR backdrop_path = ''
          OR payload->>'status' IN ('Rumored','Rumoured','Planned','In Production','Post Production','Unreleased','Canceled')`
    );
    check('zero unreleased or artwork-less cached titles', () => {
      assert.equal(violations[0].n, 0);
    });

    const { rows: future } = await client.query(
      "SELECT title, release_date FROM discovery_curated_items WHERE release_date > $1 LIMIT 5",
      [today]
    );
    check('no cached title releases after today', () => {
      assert.equal(future.length, 0, JSON.stringify(future));
    });

    const { rows: flags } = await client.query(
      `SELECT COUNT(*)::int AS n FROM discovery_curated_items
       WHERE NOT (payload ? 'is_local') OR NOT (payload ? 'in_warehouse')`
    );
    check('every cached card carries availability flags', () => {
      assert.equal(flags[0].n, 0);
    });

    const { rows: repertoire } = await client.query(
      `SELECT COUNT(DISTINCT (media_type, tmdb_id))::int AS unique_titles FROM discovery_curated_items`
    );
    check('cache holds a substantial unique repertoire', () => {
      assert.ok(repertoire[0].unique_titles >= 300, `only ${repertoire[0].unique_titles}`);
    });
  } finally {
    await client.end();
  }

  const failed = results.filter((r) => !r.ok);
  for (const r of results) console.log(`${r.ok ? 'PASS' : 'FAIL'}  ${r.name}${r.ok ? '' : ` — ${r.error}`}`);
  if (failed.length) {
    console.error(`\n${failed.length}/${results.length} checks failed`);
    process.exit(1);
  }
  console.log(`\nAll ${results.length} discovery checks passed.`);
})().catch((err) => {
  console.error(err);
  process.exit(1);
});
