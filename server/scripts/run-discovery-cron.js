'use strict';

/**
 * Manual/CI trigger for the MediaHub TMDB discovery cache.
 *
 * Usage:
 *   node --env-file=.env.staging scripts/run-discovery-cron.js [trigger-label]
 *
 * Safety: refuses to run against anything except `hubdb_test` unless
 * DISCOVERY_ALLOW_NON_STAGING=true is set deliberately.
 */

const { Pool } = require('pg');
const discoveryCron = require('../lib/discovery-cron');

async function main() {
  const dbName = process.env.PG_DB || 'hubdb';
  if (dbName !== 'hubdb_test' && process.env.DISCOVERY_ALLOW_NON_STAGING !== 'true') {
    console.error(
      `Refusing to refresh discovery cache against PG_DB="${dbName}". ` +
      'Use .env.staging (hubdb_test) or set DISCOVERY_ALLOW_NON_STAGING=true.'
    );
    process.exit(2);
  }

  const pool = new Pool({
    user: process.env.PG_USER || 'mediahub',
    host: process.env.PG_HOST || '127.0.0.1',
    database: dbName,
    password: process.env.PG_PASSWORD || '',
    port: parseInt(process.env.PG_PORT || '5432', 10),
    max: 4,
    application_name: 'mediahub-discovery-cli'
  });

  const trigger = process.argv[2] || 'manual-cli';
  let exitCode = 0;

  try {
    await discoveryCron.ensureSchema(pool);
    const result = await discoveryCron.runRefresh({
      pool,
      apiKey: process.env.TMDB_API_KEY || '',
      trigger,
      logger: console
    });

    console.log(`[DISCOVERY CLI] result: ${JSON.stringify(result, null, 2)}`);
    if (result.status !== 'success') exitCode = 1;
  } catch (err) {
    console.error(`[DISCOVERY CLI] failed: ${err.stack || err.message}`);
    exitCode = 1;
  } finally {
    await pool.end().catch(() => {});
  }

  process.exit(exitCode);
}

main();
