'use strict';
// Shared PostgreSQL pool. Both the web app and the TV app share this single
// pool so there is one source of truth for users, profiles, progress,
// watchlist, parties, etc.

const { Pool } = require('pg');

const pool = new Pool({
  user: process.env.PG_USER || 'postgres',
  host: process.env.PG_HOST || '127.0.0.1',
  database: process.env.PG_DB || 'hubdb',
  password: process.env.PG_PASSWORD || '',
  port: parseInt(process.env.PG_PORT || '5432', 10),
  // 30 connections is plenty for this household workload (the TV, the web app
  // and the hydrator together peak around 20), and with work_mem at 16 MB the
  // worst case is 30 x 16 MB of sort memory rather than the 100 x 64 MB the old
  // defaults allowed. The timeouts keep an abandoned client from holding a slot.
  max: 30,
  idleTimeoutMillis: 30_000,
  connectionTimeoutMillis: 10_000
});

module.exports = { pool };
