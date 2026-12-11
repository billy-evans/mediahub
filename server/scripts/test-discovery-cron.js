'use strict';

/**
 * Deterministic unit checks for the discovery cron module. These do not touch
 * PostgreSQL or TMDB, so they are safe to run anywhere (including CI).
 *
 *   node scripts/test-discovery-cron.js
 */

const assert = require('assert');
const cron = require('../lib/discovery-cron');

let checks = 0;

function check(name, fn) {
  fn();
  checks++;
  console.log(`ok ${checks} - ${name}`);
}

check('ships the four curated feed definitions', () => {
  assert.deepStrictEqual(
    cron.FEEDS.map((feed) => feed.key).sort(),
    ['acclaimed', 'cult_classics', 'new_releases', 'trending']
  );
  for (const feed of cron.FEEDS) {
    assert.ok(feed.label, `${feed.key} has a label`);
    assert.ok(Array.isArray(feed.sources) && feed.sources.length > 0, `${feed.key} has sources`);
    assert.ok(feed.limit > 0, `${feed.key} has a limit`);
  }
});

check('detects the legacy cult-classics query fingerprint', () => {
  assert.strictEqual(
    cron.detectFeedFromTmdbQuery('discover/movie', {
      sort_by: 'vote_average.desc',
      'vote_count.gte': '1200',
      'vote_count.lte': '4500',
      'vote_average.gte': '7.4',
      without_genres: '99'
    }),
    'cult_classics'
  );
});

check('detects the legacy acclaimed query fingerprint', () => {
  assert.strictEqual(
    cron.detectFeedFromTmdbQuery('discover/movie', {
      sort_by: 'vote_average.desc',
      'vote_count.gte': '4000'
    }),
    'acclaimed'
  );
});

check('honours an explicit valid feed override', () => {
  assert.strictEqual(
    cron.detectFeedFromTmdbQuery('discover/movie', { feed: 'cult_classics' }),
    'cult_classics'
  );
});

check('does not map unrelated TMDB endpoints', () => {
  assert.strictEqual(cron.detectFeedFromTmdbQuery('trending/all/week', {}), null);
  assert.strictEqual(
    cron.detectFeedFromTmdbQuery('discover/movie', { sort_by: 'popularity.desc' }),
    null
  );
});

check('schedules the next 04:00 UTC run', () => {
  assert.strictEqual(
    cron.nextRunAt({ hour: 4, minute: 0, timeZone: 'UTC' }, new Date('2026-11-14T22:00:00Z')).toISOString(),
    '2026-11-15T04:00:00.000Z'
  );
  assert.strictEqual(
    cron.nextRunAt({ hour: 4, minute: 0, timeZone: 'UTC' }, new Date('2026-11-15T03:59:00Z')).toISOString(),
    '2026-11-15T04:00:00.000Z'
  );
  assert.strictEqual(
    cron.nextRunAt({ hour: 4, minute: 0, timeZone: 'UTC' }, new Date('2026-11-15T03:59:59.900Z')).toISOString(),
    '2026-11-15T04:00:00.000Z'
  );
  assert.strictEqual(
    cron.nextRunAt({ hour: 4, minute: 0, timeZone: 'UTC' }, new Date('2026-11-15T04:00:00Z')).toISOString(),
    '2026-11-16T04:00:00.000Z'
  );
});

check('handles a US DST transition for 04:00 America/New_York', () => {
  assert.strictEqual(
    cron.nextRunAt(
      { hour: 4, minute: 0, timeZone: 'America/New_York' },
      new Date('2026-03-07T12:00:00Z')
    ).toISOString(),
    '2026-03-08T08:00:00.000Z'
  );
});

check('computes a stable Bayesian score', () => {
  assert.strictEqual(cron.computeBayesianScore(8.0, 1000, 800, 6.8), 7.467);
  assert.strictEqual(cron.computeBayesianScore(0, 0), 0);
});

console.log(`\n${checks} discovery-cron checks passed.`);
