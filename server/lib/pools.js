'use strict';

/**
 * MediaHub — PostgreSQL pool topology
 * ============================================================================
 * Production (NODE_ENV !== 'staging'): one pool against `hubdb`.
 *
 * Staging (`NODE_ENV=staging` or `PG_DB=hubdb_test`): two pools.
 *
 *   pgPool       → hubdb_test (read/write). Users, sessions, profiles,
 *                  progress, watchlists, TV devices, subtitles, shares,
 *                  audit logs, discovery cache — every mutable table.
 *   catalogPool  → hubdb (READ ONLY, session-level `default_transaction_read_only`).
 *                  Only the 1.5M-row `local_media_catalog` warehouse is read
 *                  through it, so staging never duplicates 1.5M rows.
 *
 * Callers keep using `pool.query(sql, params)`. A conservative router sends a
 * statement to the catalog pool only when ALL of these hold:
 *
 *   1. staging mode with a catalog pool configured,
 *   2. the statement is a single SELECT (no CTE writes, no DML keywords),
 *   3. it references `local_media_catalog`,
 *   4. it references no write-pool table (so joins with user_watchlist etc.
 *      still run coherently against the staging database).
 *
 * Everything else — including every transaction — uses the write pool. This is
 * deliberately fail-closed: an unrecognised statement goes to the write pool,
 * never the read-only catalog.
 */

const { Pool } = require('pg');

const WRITE_POOL_TABLES = [
  'users',
  'user_sessions',
  'user_profiles',
  'watch_progress',
  'user_watchlist',
  'user_account_links',
  'tv_link_requests',
  'tv_devices',
  'tv_control_devices',
  'tv_control_logs',
  'manual_subtitles',
  'share_links',
  'audit_logs',
  'invite_codes',
  'system_settings',
  'permanent_torrents',
  'torrent_streams',
  'remux_jobs',
  'tmdb_cache',
  'discovery_curated_items',
  'discovery_feed_status',
  'discovery_refresh_runs'
];

const WRITE_TABLE_RE = new RegExp(`\\b(${WRITE_POOL_TABLES.join('|')})\\b`, 'i');
const CATALOG_TABLE_RE = /\blocal_media_catalog\b/i;
// DML/DDL anywhere in the statement disqualifies catalog routing. `for update`
// is also a write lock and must never touch the read-only catalog session.
const WRITE_STATEMENT_RE = /\b(insert|update|delete|merge|truncate|create|alter|drop|grant|revoke|vacuum|analyze|refresh|comment|copy|call|do|lock|for\s+update|for\s+share)\b/i;

function connectionConfig(database) {
  return {
    user: process.env.PG_USER || 'postgres',
    host: process.env.PG_HOST || '127.0.0.1',
    database,
    password: process.env.PG_PASSWORD || '',
    port: parseInt(process.env.PG_PORT || '5432', 10)
  };
}

function isStaging() {
  return process.env.NODE_ENV === 'staging' || process.env.PG_DB === 'hubdb_test';
}

function stripLeadingComments(sql) {
  let text = String(sql || '').trimStart();
  // Remove /* block comments */ and -- line comments at the head of the query.
  for (;;) {
    if (text.startsWith('/*')) {
      const end = text.indexOf('*/');
      if (end === -1) return '';
      text = text.slice(end + 2).trimStart();
      continue;
    }
    if (text.startsWith('--')) {
      const end = text.indexOf('\n');
      if (end === -1) return '';
      text = text.slice(end + 1).trimStart();
      continue;
    }
    return text;
  }
}

/**
 * Pure decision function (exported for unit tests).
 * @returns {'catalog'|'write'}
 */
function routeStatement(sql) {
  const text = stripLeadingComments(sql);
  if (!text) return 'write';
  if (!/^select\b/i.test(text)) return 'write';
  if (!CATALOG_TABLE_RE.test(text)) return 'write';
  if (WRITE_TABLE_RE.test(text)) return 'write';
  if (WRITE_STATEMENT_RE.test(text)) return 'write';
  // Semicolon-separated multi-statements are never routed.
  if (/;\s*\S/.test(text)) return 'write';
  return 'catalog';
}

const staging = isStaging();
const writeDb = process.env.PG_DB || 'hubdb';
const catalogDb = process.env.PG_CATALOG_DB || 'hubdb';

const pgPool = new Pool({
  ...connectionConfig(writeDb),
  max: 30,
  idleTimeoutMillis: 30_000,
  connectionTimeoutMillis: 10_000
});
pgPool.on('error', (err) => console.error('[PG] idle write-pool client error:', err.message));

let catalogPool = null;
const catalogEnabled = staging && writeDb !== catalogDb;
if (catalogEnabled) {
  catalogPool = new Pool({
    ...connectionConfig(catalogDb),
    max: 12,
    // Belt and braces: the catalog session physically cannot write.
    options: '-c default_transaction_read_only=on -c statement_timeout=15000'
  });
  catalogPool.on('error', (err) => console.error('[PG CATALOG] idle catalog-pool client error:', err.message));
}

let catalogQueries = 0;
let writeQueries = 0;

/**
 * Router facade. Mirrors the subset of the `pg.Pool` API the app uses.
 */
const pool = {
  query(textOrConfig, values) {
    const sql = typeof textOrConfig === 'string' ? textOrConfig : textOrConfig?.text;
    const target = catalogPool && routeStatement(sql);
    if (target === 'catalog') {
      catalogQueries++;
      const params = typeof textOrConfig === 'string'
        ? values
        : (values !== undefined ? values : textOrConfig?.values);
      return catalogPool.query(textOrConfig, params);
    }
    writeQueries++;
    return pgPool.query(textOrConfig, values);
  },

  /** Transactions always belong to the write database. */
  connect(...args) {
    return pgPool.connect(...args);
  },

  /** Explicit catalog access for code that knows it only needs the warehouse. */
  catalogQuery(text, values) {
    if (!catalogPool) return pgPool.query(text, values);
    catalogQueries++;
    return catalogPool.query(text, values);
  },

  get catalogAvailable() {
    return Boolean(catalogPool);
  },

  get topology() {
    return {
      staging,
      writeDatabase: writeDb,
      catalogDatabase: catalogPool ? catalogDb : null
    };
  },

  stats() {
    return {
      staging,
      writeDatabase: writeDb,
      catalogDatabase: catalogPool ? catalogDb : null,
      catalogEnabled: Boolean(catalogPool),
      catalogQueries,
      writeQueries,
      writePool: {
        total: pgPool.totalCount,
        idle: pgPool.idleCount,
        waiting: pgPool.waitingCount
      },
      catalogPool: catalogPool
        ? {
            total: catalogPool.totalCount,
            idle: catalogPool.idleCount,
            waiting: catalogPool.waitingCount
          }
        : null
    };
  },

  end() {
    const jobs = [pgPool.end()];
    if (catalogPool) jobs.push(catalogPool.end());
    return Promise.all(jobs);
  },

  on(...args) {
    return pgPool.on(...args);
  }
};

module.exports = {
  pool,
  pgPool,
  catalogPool,
  routeStatement,
  isStaging,
  WRITE_POOL_TABLES
};
