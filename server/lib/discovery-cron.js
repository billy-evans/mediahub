'use strict';

/**
 * MediaHub — Filmophile Daily Discovery Curation Engine
 * ============================================================================
 * Curates every home-screen row once a day (03:30 by default) and stores the
 * finished, pre-ranked cards in PostgreSQL. Clients read `discovery_curated_items`
 * through `/api/discovery/rows`, so browsing never waits on TMDB.
 *
 * Design rules enforced here:
 *   • Released-only: `release_date <= today` (TV: `first_air_date <= today`),
 *     plus an explicit status denylist (Rumoured / Planned / In Production /
 *     Post Production / Unreleased / Canceled). Unreleased titles such as
 *     "Toy Story 5" can never enter a row.
 *   • Poster + backdrop required — no blank cards, ever.
 *   • Bayesian weighted rating for acclaim ranking:
 *         WR = (v / (v + m)) * R + (m / (v + m)) * C        (m >= 1500)
 *   • Cult classics: year <= currentYear - 3, 500 <= votes <= 15000, rating >= 7.0.
 *   • Per-feed isolation: one failing feed records its own error and the rest
 *     of the run still succeeds.
 *   • Availability flags merge the read-only 1.5M-row warehouse
 *     (`local_media_catalog`) and the small `permanent_torrents` pin table.
 *
 * Safety: the cron refuses to run unless PG_DB is `hubdb_test`, unless the
 * operator opts in deliberately with DISCOVERY_ALLOW_NON_STAGING=true.
 */

const axios = require('axios');

const TMDB_BASE = 'https://api.themoviedb.org/3';
const CRON_LOCK_ID = 728341902;
const DEFAULT_TIME_ZONE = 'UTC';
const DEFAULT_HOUR = 3;
const DEFAULT_MINUTE = 30;
const DEFAULT_STALE_HOURS = 20;
const DEFAULT_LIMIT = 40;

// TMDB genre ids
const G = {
  ACTION: 28,
  COMEDY: 35,
  CRIME: 80,
  HORROR: 27,
  SCIFI: 878,
  THRILLER: 53,
  DOCUMENTARY: 99
};

// People / companies
const PEOPLE = {
  NOLAN: 525,
  TARANTINO: 138,
  VILLENEUVE: 137427,
  FINCHER: 7467,
  SCORSESE: 1032
};
const COMPANIES = { MARVEL: 420, A24: 41077 };
const NETWORKS = { HBO: 49 };

function todayStr() {
  return new Date().toISOString().slice(0, 10);
}

function yearsAgoStr(years) {
  const d = new Date();
  d.setUTCFullYear(d.getUTCFullYear() - years);
  return d.toISOString().slice(0, 10);
}

/**
 * Feed registry. Order here is the order `/api/discovery/rows` returns.
 * `filter` runs after normalisation and is the last line of defence against
 * unreleased or posterless junk.
 */
const FEEDS = [
  {
    key: 'trending',
    label: 'Trending Now',
    mediaTypes: ['movie', 'tv'],
    limit: 40,
    bayesianMinVotes: 500,
    sources: [
      { path: 'trending/all/week', pages: [1, 2, 3, 4] }
    ],
    minVotes: 150,
    minRating: 6.0,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },
  {
    key: 'new_releases',
    label: 'In Cinemas & Recent Releases',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 200,
    requireAnyVotes: 50,
    sources: [
      { path: 'movie/now_playing', pages: [1, 2] },
      {
        path: 'discover/movie',
        pages: [1],
        params: {
          sort_by: 'popularity.desc',
          'primary_release_date.gte': yearsAgoStr(0).slice(0, 4) + '-01-01',
          'primary_release_date.lte': todayStr(),
          'vote_count.gte': 50,
          include_adult: 'false'
        }
      }
    ],
    sort: (a, b) => (b.popularity - a.popularity) || (b.voteCount - a.voteCount)
  },
  {
    key: 'box_office_giants',
    label: 'All-Time Box Office Giants',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 2000,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2, 3],
        params: {
          sort_by: 'vote_count.desc',
          'vote_count.gte': 12000,
          include_adult: 'false',
          with_runtime_gte: undefined
        }
      }
    ],
    minVotes: 12000,
    sort: (a, b) => (b.voteCount - a.voteCount) || (b.popularity - a.popularity)
  },
  {
    key: 'acclaimed',
    label: 'Critically Acclaimed Masterpieces',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 1500,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2, 3],
        params: {
          sort_by: 'vote_average.desc',
          'vote_count.gte': 2500,
          'vote_average.gte': 7.4,
          without_genres: String(G.DOCUMENTARY),
          include_adult: 'false'
        }
      }
    ],
    minVotes: 2500,
    minRating: 7.4,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },
  {
    key: 'cult_classics',
    label: 'Cult Classics & Overlooked Hits',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 800,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2, 3],
        params: {
          sort_by: 'vote_average.desc',
          'vote_count.gte': 500,
          'vote_count.lte': 15000,
          'vote_average.gte': 7.0,
          'primary_release_date.lte': yearsAgoStr(3),
          without_genres: String(G.DOCUMENTARY),
          include_adult: 'false'
        }
      }
    ],
    minVotes: 500,
    maxVotes: 15000,
    minRating: 7.0,
    minYearsOld: 3,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },
  {
    key: 'essential_tv',
    label: 'Essential Prestige TV',
    mediaTypes: ['tv'],
    limit: 40,
    bayesianMinVotes: 1000,
    sources: [
      {
        path: 'discover/tv',
        pages: [1, 2, 3],
        params: {
          sort_by: 'vote_count.desc',
          'vote_count.gte': 1200,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 1200,
    minRating: 6.5,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },

  // --- Director spotlights -------------------------------------------------
  {
    key: 'nolan',
    label: 'Christopher Nolan',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 400,
    sources: [
      { path: 'discover/movie', pages: [1, 2], params: { with_crew: String(PEOPLE.NOLAN), sort_by: 'vote_count.desc', include_adult: 'false' } }
    ],
    minVotes: 200,
    sort: (a, b) => b.voteCount - a.voteCount
  },
  {
    key: 'tarantino',
    label: 'Quentin Tarantino',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 400,
    sources: [
      { path: 'discover/movie', pages: [1, 2], params: { with_crew: String(PEOPLE.TARANTINO), sort_by: 'vote_count.desc', include_adult: 'false' } }
    ],
    minVotes: 200,
    sort: (a, b) => b.voteCount - a.voteCount
  },
  {
    key: 'villeneuve',
    label: 'Denis Villeneuve',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 400,
    sources: [
      { path: 'discover/movie', pages: [1, 2, 3], params: { with_crew: String(PEOPLE.VILLENEUVE), sort_by: 'vote_count.desc', include_adult: 'false' } }
    ],
    minVotes: 20,
    sort: (a, b) => b.voteCount - a.voteCount
  },
  {
    key: 'fincher',
    label: 'David Fincher',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 400,
    sources: [
      { path: 'discover/movie', pages: [1, 2], params: { with_crew: String(PEOPLE.FINCHER), sort_by: 'vote_count.desc', include_adult: 'false' } }
    ],
    minVotes: 200,
    sort: (a, b) => b.voteCount - a.voteCount
  },
  {
    key: 'scorsese',
    label: 'Martin Scorsese',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 400,
    sources: [
      { path: 'discover/movie', pages: [1, 2], params: { with_crew: String(PEOPLE.SCORSESE), sort_by: 'vote_count.desc', include_adult: 'false' } }
    ],
    minVotes: 200,
    sort: (a, b) => b.voteCount - a.voteCount
  },

  // --- Studio / network spotlights ----------------------------------------
  {
    key: 'mcu',
    label: 'Marvel Cinematic Universe',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 1000,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2],
        params: {
          with_companies: String(COMPANIES.MARVEL),
          sort_by: 'primary_release_date.desc',
          'vote_count.gte': 500,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 500,
    sort: (a, b) => (b.releaseDate || '').localeCompare(a.releaseDate || '')
  },
  {
    key: 'a24',
    label: 'A24 Collection',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 500,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2],
        params: {
          with_companies: String(COMPANIES.A24),
          sort_by: 'vote_count.desc',
          'vote_count.gte': 200,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 200,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },
  {
    key: 'hbo',
    label: 'HBO Prestige Collection',
    mediaTypes: ['tv'],
    limit: 40,
    bayesianMinVotes: 500,
    sources: [
      {
        path: 'discover/tv',
        pages: [1, 2],
        params: {
          with_networks: String(NETWORKS.HBO),
          sort_by: 'vote_count.desc',
          'vote_count.gte': 150,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 150,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },

  // --- Genre deep-dives ---------------------------------------------------
  {
    key: 'scifi',
    label: 'Sci-Fi & Cyberpunk',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 1000,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2, 3],
        params: {
          with_genres: String(G.SCIFI),
          sort_by: 'vote_count.desc',
          'vote_count.gte': 1500,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 1500,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },
  {
    key: 'crime',
    label: 'Crime & Neo-Noir',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 800,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2, 3],
        params: {
          with_genres: `${G.CRIME}|${G.THRILLER}`,
          sort_by: 'vote_count.desc',
          'vote_count.gte': 1500,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 1500,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },
  {
    key: 'action',
    label: 'High-Octane Action',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 1000,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2, 3],
        params: {
          with_genres: String(G.ACTION),
          sort_by: 'vote_count.desc',
          'vote_count.gte': 2000,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 2000,
    sort: (a, b) => (b.voteCount - a.voteCount) || (b.weightedRating - a.weightedRating)
  },
  {
    key: 'comedy',
    label: 'Sharp Comedy',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 800,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2, 3],
        params: {
          with_genres: String(G.COMEDY),
          sort_by: 'vote_count.desc',
          'vote_count.gte': 1500,
          'vote_average.gte': 6.5,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 1500,
    minRating: 6.5,
    sort: (a, b) => b.weightedRating - a.weightedRating
  },
  {
    key: 'horror',
    label: 'Elevated Horror & Thriller',
    mediaTypes: ['movie'],
    limit: 40,
    bayesianMinVotes: 800,
    sources: [
      {
        path: 'discover/movie',
        pages: [1, 2, 3],
        params: {
          with_genres: String(G.HORROR),
          sort_by: 'vote_count.desc',
          'vote_count.gte': 1000,
          include_adult: 'false'
        }
      }
    ],
    minVotes: 1000,
    sort: (a, b) => b.weightedRating - a.weightedRating
  }
];

const FEED_MAP = Object.freeze(Object.fromEntries(FEEDS.map((feed) => [feed.key, feed])));

// Rows the UI renders that map 1:1 onto a curated feed.
const UI_ROW_FEEDS = Object.freeze({
  'trending-weighted': 'trending',
  'in-cinemas-now': 'new_releases',
  'most-voted-all-time': 'box_office_giants',
  'top-blockbusters': 'acclaimed',
  'underrated-high-vote': 'cult_classics',
  'acclaimed-tv': 'essential_tv',
  nolan: 'nolan',
  tarantino: 'tarantino',
  villeneuve: 'villeneuve',
  fincher: 'fincher',
  scorsese: 'scorsese',
  mcu: 'mcu',
  a24: 'a24',
  hbo: 'hbo',
  'genre-scifi': 'scifi',
  'genre-crime-thriller': 'crime',
  'genre-action': 'action',
  'genre-comedy': 'comedy',
  'genre-horror': 'horror'
});

const UNRELEASED_STATUSES = new Set([
  'rumored',
  'rumoured',
  'planned',
  'in production',
  'post production',
  'unreleased',
  'canceled',
  'cancelled'
]);

const SCHEMA_SQL = `
  CREATE TABLE IF NOT EXISTS discovery_curated_items (
    feed_key        TEXT NOT NULL,
    media_type      TEXT NOT NULL,
    tmdb_id         INTEGER NOT NULL,
    rank            INTEGER NOT NULL,
    title           TEXT NOT NULL,
    original_title  TEXT,
    overview        TEXT DEFAULT '',
    release_date    TEXT DEFAULT '',
    vote_average    REAL DEFAULT 0,
    vote_count      INTEGER DEFAULT 0,
    popularity      REAL DEFAULT 0,
    weighted_rating REAL DEFAULT 0,
    genre_ids       INTEGER[] DEFAULT '{}',
    poster_path     TEXT,
    backdrop_path   TEXT,
    payload         JSONB NOT NULL,
    refreshed_at    TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (feed_key, media_type, tmdb_id)
  );

  CREATE INDEX IF NOT EXISTS idx_discovery_curated_rank
    ON discovery_curated_items (feed_key, rank);

  CREATE INDEX IF NOT EXISTS idx_discovery_curated_refreshed
    ON discovery_curated_items (feed_key, refreshed_at DESC);

  CREATE INDEX IF NOT EXISTS idx_discovery_curated_tmdb
    ON discovery_curated_items (media_type, tmdb_id);

  CREATE TABLE IF NOT EXISTS discovery_feed_status (
    feed_key        TEXT PRIMARY KEY,
    label           TEXT NOT NULL,
    last_attempt_at TIMESTAMPTZ,
    last_success_at TIMESTAMPTZ,
    next_refresh_at TIMESTAMPTZ,
    item_count      INTEGER DEFAULT 0,
    status          TEXT DEFAULT 'pending',
    last_error      TEXT
  );

  CREATE TABLE IF NOT EXISTS discovery_refresh_runs (
    id           BIGSERIAL PRIMARY KEY,
    trigger      TEXT NOT NULL DEFAULT 'scheduled',
    started_at   TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at  TIMESTAMPTZ,
    status       TEXT NOT NULL DEFAULT 'running',
    feed_counts  JSONB DEFAULT '{}'::jsonb,
    error        TEXT
  );

  CREATE INDEX IF NOT EXISTS idx_discovery_runs_started
    ON discovery_refresh_runs (started_at DESC);
`;

function sleep(ms) {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function asNumber(value, fallback = 0) {
  const n = Number(value);
  return Number.isFinite(n) ? n : fallback;
}

/**
 * IMDB-style Bayesian weighted rating.
 *   WR = (v / (v + m)) * R + (m / (v + m)) * C
 * m is the confidence floor (>= 1500 for the acclaimed row), C the prior mean.
 */
function computeBayesianScore(voteAverage, voteCount, minVotes = 1500, meanVote = 6.8) {
  const v = Number(voteCount || 0);
  const r = Number(voteAverage || 0);
  if (v <= 0 || r <= 0) return 0;
  const m = Math.max(1, Number(minVotes) || 1500);
  const C = Number.isFinite(Number(meanVote)) ? Number(meanVote) : 6.8;
  return Number((((v / (v + m)) * r) + ((m / (v + m)) * C)).toFixed(3));
}

function isReleased(releaseDate, status) {
  const statusLower = String(status || '').toLowerCase();
  if (UNRELEASED_STATUSES.has(statusLower)) return false;
  const value = String(releaseDate || '').trim();
  if (!/^\d{4}-\d{2}-\d{2}$/.test(value)) return false;
  return value <= todayStr();
}

function releaseYear(releaseDate) {
  const year = parseInt(String(releaseDate || '').slice(0, 4), 10);
  return Number.isFinite(year) ? year : null;
}

async function ensureSchema(db) {
  await db.query(SCHEMA_SQL);
}

async function fetchTmdbPage(path, params, apiKey, logger) {
  if (!apiKey) throw new Error('TMDB_API_KEY is not configured');

  const cleanParams = Object.fromEntries(
    Object.entries(params || {}).filter(([, v]) => v !== undefined && v !== null && v !== '')
  );

  let lastError = null;
  for (let attempt = 1; attempt <= 3; attempt++) {
    try {
      const { data } = await axios.get(`${TMDB_BASE}/${path}`, {
        params: { ...cleanParams, api_key: apiKey },
        timeout: 15000
      });
      return data;
    } catch (err) {
      lastError = err;
      const status = err.response?.status;
      const retryAfterMs = asNumber(err.response?.headers?.['retry-after'], 0) * 1000;
      const retryable = !status || status === 429 || status >= 500;
      if (!retryable || attempt === 3) break;
      const waitMs = Math.max(600 * attempt, Math.min(retryAfterMs, 10000));
      logger.warn(`[DISCOVERY] TMDB ${path} attempt ${attempt} failed (${status || err.code || 'network'}); retrying in ${waitMs}ms`);
      await sleep(waitMs);
    }
  }

  const status = lastError?.response?.status;
  const message = lastError?.response?.data?.status_message || lastError?.message || 'Unknown TMDB error';
  throw new Error(`TMDB ${path} failed${status ? ` (HTTP ${status})` : ''}: ${message}`);
}

function normalizeTmdbItem(item, mediaType, feed) {
  const voteAverage = asNumber(item.vote_average);
  const voteCount = asNumber(item.vote_count);
  const popularity = asNumber(item.popularity);
  const releaseDate = String(item.release_date || item.first_air_date || '');
  const title = String(item.title || item.name || 'Untitled');
  const originalTitle = String(item.original_title || item.original_name || title);
  const weightedRating = computeBayesianScore(
    voteAverage,
    voteCount,
    feed.bayesianMinVotes || 1500,
    6.8
  );

  const payload = {
    ...item,
    id: asNumber(item.id),
    media_type: mediaType,
    title,
    name: title,
    original_title: originalTitle,
    release_date: releaseDate,
    first_air_date: releaseDate,
    release_year: releaseYear(releaseDate),
    vote_average: voteAverage,
    vote_count: voteCount,
    popularity,
    weightedRating,
    is_local: false,
    in_warehouse: false
  };

  return {
    tmdbId: payload.id,
    mediaType,
    title,
    originalTitle,
    overview: String(item.overview || ''),
    releaseDate,
    voteAverage,
    voteCount,
    popularity,
    weightedRating,
    genreIds: Array.isArray(item.genre_ids)
      ? item.genre_ids.map((id) => parseInt(id, 10)).filter((id) => Number.isFinite(id))
      : [],
    posterPath: item.poster_path || null,
    backdropPath: item.backdrop_path || null,
    payload
  };
}

/**
 * Final curation gate. Every rule that protects row quality lives here so the
 * cron, the API and the tests all agree on what "released and presentable" is.
 */
function passesCuration(item, feed) {
  if (!item || !item.id || item.adult) return false;
  if (!item.poster_path || !item.backdrop_path) return false;

  const mediaType = item.media_type || (item.first_air_date ? 'tv' : 'movie');
  const releaseDate = String(item.release_date || item.first_air_date || '');
  if (!isReleased(releaseDate, item.status)) return false;

  const votes = asNumber(item.vote_count);
  const rating = asNumber(item.vote_average);

  if (feed.minVotes && votes < feed.minVotes) return false;
  if (feed.maxVotes && votes > feed.maxVotes) return false;
  if (feed.minRating && rating < feed.minRating) return false;
  if (feed.requireAnyVotes && votes < feed.requireAnyVotes) return false;

  const year = releaseYear(releaseDate);
  if (feed.minYearsOld) {
    const cutoff = new Date().getUTCFullYear() - feed.minYearsOld;
    if (!year || year > cutoff) return false;
  }
  if (feed.maxYear) {
    const currentYear = new Date().getUTCFullYear();
    if (!year || year > currentYear) return false;
  }

  // Genre sanity: never surface documentaries in narrative rows unless asked.
  if (feed.excludeGenres && Array.isArray(item.genre_ids)) {
    if (item.genre_ids.some((g) => feed.excludeGenres.includes(g))) return false;
  }
  return true;
}

async function fetchFeed(feed, apiKey, logger) {
  const deduped = new Map();
  const allowedTypes = new Set(feed.mediaTypes);

  for (const source of feed.sources) {
    for (const page of source.pages) {
      const data = await fetchTmdbPage(
        source.path,
        { ...(source.params || {}), page },
        apiKey,
        logger
      );

      for (const item of data.results || []) {
        if (!item || !item.id) continue;
        const mediaType = item.media_type || (item.first_air_date ? 'tv' : 'movie');
        if (!allowedTypes.has(mediaType)) continue;
        if (!passesCuration(item, feed)) continue;

        const key = `${mediaType}:${item.id}`;
        if (!deduped.has(key)) {
          deduped.set(key, normalizeTmdbItem(item, mediaType, feed));
        }
      }

      // Politeness: ~5 req/s max, well under TMDB's ceiling.
      await sleep(160);
    }
  }

  return [...deduped.values()]
    .sort(feed.sort)
    .slice(0, feed.limit || DEFAULT_LIMIT)
    .map((item, index) => ({ ...item, rank: index + 1 }));
}

/**
 * Annotate curated items with local availability.
 *   in_warehouse → the title exists in the read-only 1.5M catalog.
 *   is_local     → a permanent torrent is pinned for this title.
 */
async function enrichAvailability(items, { pool, catalogPool, logger = console } = {}) {
  if (!items.length) return items;

  const byType = { movie: [], tv: [] };
  for (const item of items) {
    if (byType[item.mediaType]) byType[item.mediaType].push(item.tmdbId);
  }

  const warehouse = new Set();
  if (catalogPool) {
    for (const mediaType of Object.keys(byType)) {
      const ids = byType[mediaType];
      if (!ids.length) continue;
      try {
        const { rows } = await catalogPool.query(
          `SELECT tmdb_id FROM local_media_catalog
           WHERE media_type = $1 AND tmdb_id = ANY($2::int[])`,
          [mediaType, ids]
        );
        for (const row of rows) warehouse.add(`${mediaType}:${row.tmdb_id}`);
      } catch (err) {
        logger.warn(`[DISCOVERY] warehouse availability lookup failed: ${err.message}`);
      }
    }
  }

  const pinned = new Set();
  if (pool) {
    try {
      const { rows } = await pool.query(
        'SELECT tmdb_id, media_type FROM permanent_torrents WHERE tmdb_id IS NOT NULL'
      );
      for (const row of rows) pinned.add(`${row.media_type}:${row.tmdb_id}`);
    } catch (err) {
      logger.warn(`[DISCOVERY] permanent pin lookup failed: ${err.message}`);
    }
  }

  for (const item of items) {
    const key = `${item.mediaType}:${item.tmdbId}`;
    item.payload.in_warehouse = warehouse.has(key);
    item.payload.is_local = pinned.has(key);
  }
  return items;
}

async function storeFeed(client, feed, items) {
  await client.query('BEGIN');
  try {
    await client.query('DELETE FROM discovery_curated_items WHERE feed_key = $1', [feed.key]);

    if (items.length) {
      const columns = [
        'feed_key', 'media_type', 'tmdb_id', 'rank', 'title', 'original_title', 'overview',
        'release_date', 'vote_average', 'vote_count', 'popularity', 'weighted_rating',
        'genre_ids', 'poster_path', 'backdrop_path', 'payload'
      ];
      const rows = [];
      const values = [];
      let p = 1;
      for (const item of items) {
        const placeholders = columns.map(() => `$${p++}`);
        // refreshed_at is stamped once for the whole feed.
        placeholders.push('NOW()');
        rows.push(`(${placeholders.join(',')})`);
        values.push(
          feed.key,
          item.mediaType,
          item.tmdbId,
          item.rank,
          item.title,
          item.originalTitle,
          item.overview,
          item.releaseDate,
          item.voteAverage,
          item.voteCount,
          item.popularity,
          item.weightedRating,
          item.genreIds,
          item.posterPath,
          item.backdropPath,
          JSON.stringify(item.payload)
        );
      }
      await client.query(
        `INSERT INTO discovery_curated_items (${columns.join(',')}, refreshed_at)
         VALUES ${rows.join(',')}`,
        values
      );
    }

    await client.query(
      `INSERT INTO discovery_feed_status (
         feed_key, label, last_attempt_at, last_success_at, item_count, status, last_error
       ) VALUES ($1, $2, NOW(), NOW(), $3, 'success', NULL)
       ON CONFLICT (feed_key) DO UPDATE SET
         label = EXCLUDED.label,
         last_attempt_at = NOW(),
         last_success_at = NOW(),
         item_count = EXCLUDED.item_count,
         status = 'success',
         last_error = NULL`,
      [feed.key, feed.label, items.length]
    );

    await client.query('COMMIT');
  } catch (err) {
    await client.query('ROLLBACK').catch(() => {});
    throw err;
  }
}

async function markFeedFailure(client, feed, err) {
  const message = String(err?.message || err || 'Unknown error').slice(0, 4000);
  await client.query(
    `INSERT INTO discovery_feed_status (
       feed_key, label, last_attempt_at, item_count, status, last_error
     ) VALUES ($1, $2, NOW(), 0, 'error', $3)
     ON CONFLICT (feed_key) DO UPDATE SET
       label = EXCLUDED.label,
       last_attempt_at = NOW(),
       status = 'error',
       last_error = EXCLUDED.last_error`,
    [feed.key, feed.label, message]
  );
}

async function runRefresh({ pool, catalogPool = null, apiKey, trigger = 'manual', logger = console } = {}) {
  if (!pool) throw new Error('runRefresh requires a PostgreSQL pool');

  const client = await pool.connect();
  let runId = null;
  let locked = false;

  try {
    const lockRes = await client.query('SELECT pg_try_advisory_lock($1) AS locked', [CRON_LOCK_ID]);
    locked = Boolean(lockRes.rows[0]?.locked);

    const runRes = await client.query(
      `INSERT INTO discovery_refresh_runs (trigger, status)
       VALUES ($1, $2) RETURNING id`,
      [trigger, locked ? 'running' : 'skipped']
    );
    runId = runRes.rows[0].id;

    if (!locked) {
      await client.query(
        `UPDATE discovery_refresh_runs
         SET finished_at = NOW(), status = 'skipped',
             error = 'Another discovery refresh is already running'
         WHERE id = $1`,
        [runId]
      );
      logger.warn('[DISCOVERY] refresh skipped: another refresh holds the advisory lock');
      return { runId, status: 'skipped', feedCounts: {}, totalItems: 0, errors: [] };
    }

    const feedCounts = {};
    const errors = [];

    for (const feed of FEEDS) {
      try {
        const items = await fetchFeed(feed, apiKey, logger);
        if (!items.length) {
          throw new Error('TMDB returned no items after applying release/poster/vote filters');
        }
        await enrichAvailability(items, { pool, catalogPool, logger });
        await storeFeed(client, feed, items);
        feedCounts[feed.key] = items.length;
        logger.log(`[DISCOVERY] ${feed.key}: cached ${items.length} released item(s)`);
      } catch (err) {
        feedCounts[feed.key] = 0;
        errors.push(`${feed.key}: ${err.message}`);
        logger.error(`[DISCOVERY] ${feed.key} failed: ${err.message}`);
        await markFeedFailure(client, feed, err).catch((statusErr) => {
          logger.error(`[DISCOVERY] could not record ${feed.key} failure: ${statusErr.message}`);
        });
      }
    }

    const successes = Object.values(feedCounts).filter((count) => count > 0).length;
    const status = successes === FEEDS.length ? 'success' : (successes > 0 ? 'partial' : 'failed');
    const totalItems = Object.values(feedCounts).reduce((sum, count) => sum + count, 0);
    const errorText = errors.length ? errors.join('; ').slice(0, 4000) : null;

    await client.query(
      `UPDATE discovery_refresh_runs
       SET finished_at = NOW(), status = $2, feed_counts = $3, error = $4
       WHERE id = $1`,
      [runId, status, JSON.stringify(feedCounts), errorText]
    );

    logger.log(`[DISCOVERY] refresh ${status}: ${totalItems} curated item(s) across ${successes}/${FEEDS.length} feeds`);
    return { runId, status, feedCounts, totalItems, errors };
  } catch (err) {
    if (runId) {
      await client.query(
        `UPDATE discovery_refresh_runs
         SET finished_at = NOW(), status = 'failed', error = $2
         WHERE id = $1`,
        [runId, String(err.message || err).slice(0, 4000)]
      ).catch(() => {});
    }
    throw err;
  } finally {
    if (locked) {
      await client.query('SELECT pg_advisory_unlock($1)', [CRON_LOCK_ID]).catch(() => {});
    }
    client.release();
  }
}

async function getCachedFeed(pool, feedKey, { limit = 48, offset = 0 } = {}) {
  const feed = FEED_MAP[feedKey];
  if (!feed) return null;

  const safeLimit = Math.min(200, Math.max(1, parseInt(limit, 10) || 48));
  const safeOffset = Math.max(0, parseInt(offset, 10) || 0);

  const [rowsRes, metaRes] = await Promise.all([
    pool.query(
      `SELECT payload, refreshed_at
       FROM discovery_curated_items
       WHERE feed_key = $1
       ORDER BY rank ASC
       LIMIT $2 OFFSET $3`,
      [feedKey, safeLimit, safeOffset]
    ),
    pool.query(
      `SELECT COUNT(*)::int AS total, MAX(refreshed_at) AS updated_at
       FROM discovery_curated_items
       WHERE feed_key = $1`,
      [feedKey]
    )
  ]);

  const meta = metaRes.rows[0] || {};
  return {
    feedKey,
    label: feed.label,
    results: rowsRes.rows.map((row) => ({ ...row.payload, feed_key: feedKey })),
    total: meta.total || 0,
    updatedAt: meta.updated_at || null,
    limit: safeLimit,
    offset: safeOffset
  };
}

/**
 * One query for every curated row — the hot path behind `/api/discovery/rows`.
 */
async function getCachedRows(pool, { limitPerFeed = DEFAULT_LIMIT } = {}) {
  const cap = Math.min(80, Math.max(10, parseInt(limitPerFeed, 10) || DEFAULT_LIMIT));
  const { rows } = await pool.query(
    `SELECT feed_key, payload, rank, refreshed_at
     FROM discovery_curated_items
     WHERE rank <= $1
     ORDER BY feed_key, rank ASC`,
    [cap]
  );

  const grouped = new Map();
  let newest = null;
  for (const row of rows) {
    if (!grouped.has(row.feed_key)) grouped.set(row.feed_key, []);
    grouped.get(row.feed_key).push({ ...row.payload, feed_key: row.feed_key });
    if (!newest || row.refreshed_at > newest) newest = row.refreshed_at;
  }

  // Return in registry order so Web and TV always agree.
  const feeds = FEEDS.map((feed) => ({
    key: feed.key,
    label: feed.label,
    items: grouped.get(feed.key) || [],
    count: (grouped.get(feed.key) || []).length
  }));

  return { feeds, updatedAt: newest };
}

async function listFeedStatus(pool) {
  const { rows } = await pool.query(
    `SELECT
       s.feed_key,
       s.label,
       s.last_attempt_at,
       s.last_success_at,
       s.next_refresh_at,
       s.status,
       s.last_error,
       COALESCE(c.item_count, 0)::int AS item_count
     FROM discovery_feed_status s
     LEFT JOIN (
       SELECT feed_key, COUNT(*)::int AS item_count
       FROM discovery_curated_items
       GROUP BY feed_key
     ) c ON c.feed_key = s.feed_key
     ORDER BY s.feed_key`
  );
  return rows;
}

/**
 * Maps legacy `/api/tmdb/discover/*` query fingerprints used by the web UI onto
 * curated feed keys, so old clients stay fast without a UI change.
 */
function detectFeedFromTmdbQuery(tmdbPath, query = {}) {
  if (query.feed && FEED_MAP[query.feed]) return query.feed;
  if (tmdbPath !== 'discover/movie' && tmdbPath !== 'discover/tv') return null;

  const sortBy = String(query.sort_by || '');
  const minVotes = parseInt(query['vote_count.gte'], 10) || 0;
  const maxVotes = parseInt(query['vote_count.lte'], 10) || 0;

  if (sortBy === 'vote_average.desc' && minVotes >= 4000 && !maxVotes) return 'acclaimed';
  if (sortBy === 'vote_average.desc' && minVotes >= 1000 && minVotes <= 1500 && maxVotes >= 4000) return 'cult_classics';
  if (sortBy === 'vote_count.desc' && minVotes >= 8000) return 'box_office_giants';

  if (query.with_crew) {
    const crew = String(query.with_crew);
    if (crew.includes(String(PEOPLE.NOLAN))) return 'nolan';
    if (crew.includes(String(PEOPLE.TARANTINO))) return 'tarantino';
    if (crew.includes(String(PEOPLE.VILLENEUVE))) return 'villeneuve';
    if (crew.includes(String(PEOPLE.FINCHER))) return 'fincher';
    if (crew.includes(String(PEOPLE.SCORSESE))) return 'scorsese';
  }
  if (query.with_companies) {
    const companies = String(query.with_companies);
    if (companies.includes(String(COMPANIES.MARVEL))) return 'mcu';
    if (companies.includes(String(COMPANIES.A24))) return 'a24';
  }
  if (query.with_networks && String(query.with_networks).includes(String(NETWORKS.HBO))) return 'hbo';

  if (query.with_genres) {
    const genres = String(query.with_genres);
    if (genres === String(G.SCIFI)) return 'scifi';
    if (genres === `${G.CRIME},${G.THRILLER}` || genres === `${G.CRIME}|${G.THRILLER}`) return 'crime';
    if (genres === String(G.ACTION)) return 'action';
    if (genres === String(G.COMEDY)) return 'comedy';
    if (genres === String(G.HORROR)) return 'horror';
  }
  return null;
}

function getZonedParts(date, timeZone) {
  const formatter = new Intl.DateTimeFormat('en-US', {
    timeZone,
    hourCycle: 'h23',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit'
  });
  const parts = {};
  for (const part of formatter.formatToParts(date)) {
    if (part.type !== 'literal') parts[part.type] = part.value;
  }
  return {
    year: parseInt(parts.year, 10),
    month: parseInt(parts.month, 10),
    day: parseInt(parts.day, 10),
    hour: parseInt(parts.hour, 10) % 24,
    minute: parseInt(parts.minute, 10),
    second: parseInt(parts.second, 10)
  };
}

function timeZoneOffsetMs(date, timeZone) {
  const p = getZonedParts(date, timeZone);
  const asUtc = Date.UTC(p.year, p.month - 1, p.day, p.hour, p.minute, p.second);
  const roundedMs = date.getTime() - (date.getTime() % 1000);
  return asUtc - roundedMs;
}

function zonedTimeToUtc(year, month, day, hour, minute, timeZone) {
  const guess = Date.UTC(year, month - 1, day, hour, minute, 0, 0);
  const firstOffset = timeZoneOffsetMs(new Date(guess), timeZone);
  let result = guess - firstOffset;
  const secondOffset = timeZoneOffsetMs(new Date(result), timeZone);
  if (secondOffset !== firstOffset) result = guess - secondOffset;
  return new Date(result);
}

function nextRunAt({ hour = DEFAULT_HOUR, minute = DEFAULT_MINUTE, timeZone = DEFAULT_TIME_ZONE }, from = new Date()) {
  const safeHour = Math.min(23, Math.max(0, parseInt(hour, 10)));
  const safeMinute = Math.min(59, Math.max(0, parseInt(minute, 10)));
  const parts = getZonedParts(from, timeZone);

  let target = zonedTimeToUtc(parts.year, parts.month, parts.day, safeHour, safeMinute, timeZone);
  if (target.getTime() <= from.getTime()) {
    const tomorrow = new Date(Date.UTC(parts.year, parts.month - 1, parts.day + 1));
    target = zonedTimeToUtc(
      tomorrow.getUTCFullYear(),
      tomorrow.getUTCMonth() + 1,
      tomorrow.getUTCDate(),
      safeHour,
      safeMinute,
      timeZone
    );
  }

  // DST transitions can move a wall-clock instant across the calculation.
  let guard = 0;
  while (target.getTime() <= from.getTime() && guard < 3) {
    target = new Date(target.getTime() + 86400000);
    guard++;
  }
  return target;
}

let cronTimer = null;
let warmupTimer = null;
let cronStarted = false;

async function getCacheLatestAt(pool) {
  const { rows } = await pool.query(
    'SELECT MAX(refreshed_at) AS latest FROM discovery_curated_items'
  );
  return rows[0]?.latest || null;
}

async function countCachedItems(pool) {
  const { rows } = await pool.query('SELECT COUNT(*)::int AS total FROM discovery_curated_items');
  return rows[0]?.total || 0;
}

async function setNextRefreshAt(pool, nextAt) {
  await pool.query(
    'UPDATE discovery_feed_status SET next_refresh_at = $1 WHERE next_refresh_at IS DISTINCT FROM $1',
    [nextAt]
  ).catch(() => {});
}

async function start({
  pool,
  catalogPool = null,
  apiKey,
  enabled = true,
  timeZone = DEFAULT_TIME_ZONE,
  hour = DEFAULT_HOUR,
  minute = DEFAULT_MINUTE,
  refreshOnStart = true,
  staleHours = DEFAULT_STALE_HOURS,
  logger = console
} = {}) {
  if (!enabled) {
    logger.log('[DISCOVERY] disabled (DISCOVERY_CRON_ENABLED is not true)');
    return { enabled: false };
  }
  if (!pool) throw new Error('start requires a PostgreSQL pool');
  if (cronStarted) return { enabled: true, alreadyStarted: true };

  const dbName = process.env.PG_DB || 'hubdb';
  if (dbName !== 'hubdb_test' && process.env.DISCOVERY_ALLOW_NON_STAGING !== 'true') {
    throw new Error(
      `Refusing to start the discovery cron against PG_DB="${dbName}". ` +
      'It is staging-only; set DISCOVERY_ALLOW_NON_STAGING=true to override deliberately.'
    );
  }

  await ensureSchema(pool);
  cronStarted = true;

  const scheduleNext = () => {
    const next = nextRunAt({ hour, minute, timeZone }, new Date());
    const delay = Math.max(1000, next.getTime() - Date.now());
    logger.log(`[DISCOVERY] next refresh scheduled for ${next.toISOString()} (${timeZone} ${String(hour).padStart(2, '0')}:${String(minute).padStart(2, '0')})`);
    setNextRefreshAt(pool, next).catch(() => {});

    if (cronTimer) clearTimeout(cronTimer);
    cronTimer = setTimeout(async () => {
      try {
        await runRefresh({ pool, catalogPool, apiKey, trigger: 'scheduled', logger });
      } catch (err) {
        logger.error(`[DISCOVERY] scheduled refresh failed: ${err.message}`);
      } finally {
        scheduleNext();
      }
    }, delay);
    if (cronTimer.unref) cronTimer.unref();
  };

  if (refreshOnStart) {
    const [latest, total] = await Promise.all([
      getCacheLatestAt(pool).catch(() => null),
      countCachedItems(pool).catch(() => 0)
    ]);
    const ageMs = latest ? (Date.now() - new Date(latest).getTime()) : Infinity;
    const maxAgeMs = Math.max(0, asNumber(staleHours, DEFAULT_STALE_HOURS)) * 3600000;

    // Always arm the daily timer first. A slow warm-up must never prevent the
    // 03:30 schedule from existing.
    scheduleNext();

    if (ageMs > maxAgeMs || total === 0) {
      logger.log(
        `[DISCOVERY] cache ${total === 0 ? 'is empty' : `is ${Math.round(ageMs / 3600000)}h old`}; warming now`
      );
      warmupTimer = setTimeout(() => {
        runRefresh({ pool, catalogPool, apiKey, trigger: 'startup', logger })
          .catch((err) => logger.error(`[DISCOVERY] startup refresh failed: ${err.message}`))
          .finally(() => {
            if (cronStarted) scheduleNext();
          });
      }, 1500);
      if (warmupTimer.unref) warmupTimer.unref();
    }
  } else {
    scheduleNext();
  }

  return { enabled: true, timeZone, hour, minute };
}

function stop() {
  if (cronTimer) clearTimeout(cronTimer);
  if (warmupTimer) clearTimeout(warmupTimer);
  cronTimer = null;
  warmupTimer = null;
  cronStarted = false;
}

module.exports = {
  FEEDS,
  FEED_MAP,
  UI_ROW_FEEDS,
  ensureSchema,
  runRefresh,
  start,
  stop,
  getCachedFeed,
  getCachedRows,
  listFeedStatus,
  detectFeedFromTmdbQuery,
  // Exported for deterministic unit checks / troubleshooting.
  nextRunAt,
  computeBayesianScore,
  passesCuration,
  isReleased,
  normalizeTmdbItem,
  todayStr
};
