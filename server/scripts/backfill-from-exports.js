#!/usr/bin/env node
'use strict';
//
// Find the titles TMDB has and the catalogue does not, and (with --apply) record
// them as stubs.
//
// TMDB publishes a daily list of every id it holds. Diffing that against
// `local_media_catalog` is the only honest way to answer "is the catalogue
// complete?" — the gap is otherwise discovered one filmography at a time.
//
//   node --env-file=.env scripts/backfill-from-exports.js            # report only
//   node --env-file=.env scripts/backfill-from-exports.js --apply    # write stubs
//   node --env-file=.env scripts/backfill-from-exports.js --dir /tmp/opencode/tmdb
//
// A stub carries only what the export knows: id, original title, popularity and
// the adult flag, with `is_hydrated = FALSE`. The background hydrator then fills
// it in — core metadata through the warehouse worker (which starts itself when
// the catalogue has unhydrated rows) and credits/votes through its own queues.
//
// Idempotent: an id the catalogue already holds is left alone, so re-running it
// after a fresh export is the whole maintenance story.

const fs = require('fs');
const path = require('path');
const zlib = require('zlib');
const readline = require('readline');
const axios = require('axios');
const { pool } = require('../lib/db');

const EXPORT_BASE = 'http://files.tmdb.org/p/exports';
const BATCH = 2500;

const args = process.argv.slice(2);
const apply = args.includes('--apply');
const dirIndex = args.indexOf('--dir');
const DIR = dirIndex >= 0 ? args[dirIndex + 1] : '/tmp/opencode/tmdb';

const KINDS = [
  { media: 'movie', prefix: 'movie_ids', titleKey: 'original_title' },
  { media: 'tv', prefix: 'tv_series_ids', titleKey: 'original_name' }
];

function dateStamps() {
  const out = [];
  for (let daysAgo = 0; daysAgo < 4; daysAgo += 1) {
    const d = new Date(Date.now() - daysAgo * 86400 * 1000);
    const mm = String(d.getUTCMonth() + 1).padStart(2, '0');
    const dd = String(d.getUTCDate()).padStart(2, '0');
    out.push(`${mm}_${dd}_${d.getUTCFullYear()}`);
  }
  return out;
}

async function ensureExport({ prefix }) {
  fs.mkdirSync(DIR, { recursive: true });
  const target = path.join(DIR, `${prefix}.json.gz`);
  if (fs.existsSync(target) && fs.statSync(target).size > 1024) return target;
  for (const stamp of dateStamps()) {
    const url = `${EXPORT_BASE}/${prefix}_${stamp}.json.gz`;
    try {
      const res = await axios.get(url, { responseType: 'stream', timeout: 60000 });
      await new Promise((resolve, reject) => {
        const out = fs.createWriteStream(target);
        res.data.pipe(out);
        out.on('finish', resolve);
        out.on('error', reject);
        res.data.on('error', reject);
      });
      if (fs.statSync(target).size > 1024) {
        console.log(`[audit] downloaded ${prefix} (${stamp})`);
        return target;
      }
    } catch (_) {
      // Try the previous day.
    }
  }
  throw new Error(`could not download ${prefix}`);
}

async function localIds(media) {
  const { rows } = await pool.query(
    'SELECT tmdb_id FROM local_media_catalog WHERE media_type = $1',
    [media]
  );
  return new Set(rows.map((r) => Number(r.tmdb_id)));
}

async function missingFrom(gzPath, media, titleKey, known) {
  const missing = [];
  let total = 0;
  const rl = readline.createInterface({
    input: fs.createReadStream(gzPath).pipe(zlib.createGunzip()),
    crlfDelay: Infinity
  });
  for await (const line of rl) {
    if (!line.trim()) continue;
    let obj;
    try {
      obj = JSON.parse(line);
    } catch (_) {
      continue;
    }
    if (!obj.id) continue;
    total += 1;
    const id = Number(obj.id);
    if (known.has(id)) continue;
    missing.push({
      id,
      title: String(obj[titleKey] || '').trim().slice(0, 300) || 'Untitled',
      popularity: Number(obj.popularity) || 0,
      adult: Boolean(obj.adult)
    });
  }
  missing.sort((a, b) => b.popularity - a.popularity);
  return { total, missing };
}

async function insertStubs(media, stubs) {
  let inserted = 0;
  for (let i = 0; i < stubs.length; i += BATCH) {
    const slice = stubs.slice(i, i + BATCH);
    const res = await pool.query(
      `INSERT INTO local_media_catalog
         (tmdb_id, media_type, title, original_title, popularity, is_adult, is_hydrated)
       SELECT unnest($1::int[]), $2::text, unnest($3::text[]), unnest($3::text[]),
              unnest($4::real[]), unnest($5::bool[]), FALSE
       ON CONFLICT (media_type, tmdb_id) DO NOTHING`,
      [
        slice.map((s) => s.id),
        media,
        slice.map((s) => s.title),
        slice.map((s) => s.popularity),
        slice.map((s) => s.adult)
      ]
    );
    inserted += res.rowCount || 0;
  }
  return inserted;
}

async function main() {
  let totalMissing = 0;
  let totalInserted = 0;
  for (const kind of KINDS) {
    const gz = await ensureExport(kind);
    const known = await localIds(kind.media);
    const { total, missing } = await missingFrom(gz, kind.media, kind.titleKey, known);
    totalMissing += missing.length;
    console.log(
      `[audit] ${kind.media}: catalogue ${known.size.toLocaleString()}, ` +
      `TMDB ${total.toLocaleString()}, missing ${missing.length.toLocaleString()}`
    );
    for (const stub of missing.slice(0, 5)) {
      console.log(`          id=${stub.id} popularity=${stub.popularity.toFixed(1)} ${stub.title}`);
    }
    if (apply && missing.length) {
      const inserted = await insertStubs(kind.media, missing);
      totalInserted += inserted;
      console.log(`[audit] ${kind.media}: recorded ${inserted.toLocaleString()} stub(s)`);
    }
  }
  if (!apply) {
    console.log(`[audit] ${totalMissing.toLocaleString()} title(s) missing — re-run with --apply to record them`);
  } else {
    console.log(`[audit] recorded ${totalInserted.toLocaleString()} stub(s); the hydrator fills them in`);
  }
  await pool.end();
}

main().catch((err) => {
  console.error('[audit] failed:', err.message);
  process.exit(1);
});
