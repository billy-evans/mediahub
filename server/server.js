const express = require('express');
const cors = require('cors');
const axios = require('axios');
const path = require('path');
const fs = require('fs');
const os = require('os');
const zlib = require('zlib');
const readline = require('readline');
const crypto = require('crypto');
const { execFile, spawn } = require('child_process');
const execFileP = require('util').promisify(execFile);
const bcrypt = require('bcrypt');
const cookieParser = require('cookie-parser');
const rateLimit = require('express-rate-limit');
const discoveryCron = require('./lib/discovery-cron');
const introTracks = require('./lib/intro-tracks');
const creditsLib = require('./lib/credits');
const { Hydrator } = require('./lib/hydrator');
const entities = require('./lib/entities');
const { envValue: discordEnvValue } = require('./lib/discord-notifier');
const { pickBestMatch, parseLetterboxdHtml } = require('./lib/letterboxd-match');
const { parseTvInfo, parseEpisodeFile, fileMatchesEpisode } = require('./lib/tv-parse');
const { createTvControlPlane } = require('./lib/tv-control');
const { createUpdatesRouter } = require('./lib/updates');
const { createNotifier } = require('./lib/notifier');
const { normalizeQualityPreset, buildTranscodeFfmpegArgs } = require('./lib/stream-quality');
const { isPrivateLanRequest } = require('./lib/lan-guard');
const { createOpsInboxRouter } = require('./lib/ops-inbox');
const { createInboxChatRouter } = require('./lib/inbox-chat');
const { createDownloadProbe, getRemuxCandidatePath, matchDriveForPath } = require('./lib/download-probe');

const app = express();

// The server is a single point of failure for the household: if it dies, every
// television, the web app and the hydrator go dark until systemd brings it back.
// The 2026-11-27 playback outage was exactly this — a Readable emitted an
// unhandled 'error' when a player left a stream and the whole process exited.
// Those routes are fixed, but a stray rejection or emitter error anywhere else
// would still take everything down, so log loudly and keep serving.
// Before the port is bound there is no server to protect: a rejection during
// startup means boot failed, and swallowing it leaves a live process with
// nothing listening (the 2026-12-09 zombie). Exit so systemd restarts us.
let serverListening = false;
process.on('unhandledRejection', (reason) => {
  console.error('[UNHANDLED REJECTION]', reason && reason.stack ? reason.stack : reason);
  if (!serverListening) {
    console.error('[UNHANDLED REJECTION] before the port was bound — exiting for a clean restart');
    process.exit(1);
  }
});

// An isolated uncaught error should not become an outage for everyone else, but
// a storm of them means the process is no longer trustworthy: keep serving a
// lone failure, and hand back to systemd (a clean restart) if there are more
// than five in a minute.
let uncaughtWindow = [];
process.on('uncaughtException', (err) => {
  console.error('[UNCAUGHT EXCEPTION]', err && err.stack ? err.stack : err);
  const now = Date.now();
  uncaughtWindow = uncaughtWindow.filter((t) => now - t < 60_000);
  uncaughtWindow.push(now);
  if (uncaughtWindow.length > 5) {
    console.error('[UNCAUGHT EXCEPTION] more than five in a minute — exiting for a clean restart');
    process.exit(1);
  }
});
const ALLOWED_EXTRA_ORIGINS = new Set(
  String(process.env.CORS_ALLOWED_ORIGINS || '')
    .split(',')
    .map((s) => s.trim().toLowerCase())
    .filter(Boolean)
);
function isAllowedCorsOrigin(origin) {
  if (!origin) return true; // Native apps, curl, same-origin requests
  try {
    const u = new URL(origin);
    const host = (u.hostname || '').toLowerCase();
    if (ALLOWED_EXTRA_ORIGINS.has(origin.toLowerCase()) || ALLOWED_EXTRA_ORIGINS.has(host)) return true;
    if (host === 'localhost' || host === '127.0.0.1' || host === '::1') return true;
    if (/^(10\.|192\.168\.|172\.(1[6-9]|2\d|3[01])\.)/.test(host)) return true;
    if (host.endsWith('.ts.net') || host.endsWith('.discordsays.com')) return true;
    const pubOrigin = process.env.PUBLIC_ORIGIN ? new URL(process.env.PUBLIC_ORIGIN).hostname.toLowerCase() : '';
    if (pubOrigin && (host === pubOrigin || host.endsWith(`.${pubOrigin}`))) return true;
    return false;
  } catch (_) {
    return false;
  }
}
app.use(cors({
  origin: (origin, cb) => cb(null, isAllowedCorsOrigin(origin)),
  credentials: true
}));
app.use((_req, res, next) => {
  res.setHeader('X-Content-Type-Options', 'nosniff');
  res.setHeader('X-Frame-Options', 'SAMEORIGIN');
  res.setHeader('Referrer-Policy', 'strict-origin-when-cross-origin');
  res.setHeader('Permissions-Policy', 'camera=(), geolocation=()');
  next();
});
app.use((req, res, next) => {
  const accept = String(req.headers['accept-encoding'] || '');
  if (!accept.includes('gzip') || req.method !== 'GET') return next();
  const p = req.path || '';
  if (p.startsWith('/api/stream/') || p.startsWith('/api/updates/download/') || p.includes('/events')) return next();
  const origJson = res.json.bind(res);
  res.json = (body) => {
    const raw = Buffer.from(JSON.stringify(body));
    if (raw.length < 1024) return origJson(body);
    res.setHeader('Content-Type', 'application/json; charset=utf-8');
    res.setHeader('Content-Encoding', 'gzip');
    res.setHeader('Vary', 'Accept-Encoding');
    zlib.gzip(raw, (err, gz) => {
      if (err) return origJson(body);
      res.setHeader('Content-Length', String(gz.length));
      res.end(gz);
    });
    return res;
  };
  next();
});
app.use(express.json({ limit: '25mb' }));
app.use(cookieParser());

// All secrets/endpoints come from .env (mode 600). No credentials in source.
const CONFIG = {
  host: process.env.HOST || '0.0.0.0',
  lanIp: process.env.LAN_IP || '127.0.0.1',
  port: parseInt(process.env.PORT || '3000', 10),
  tmdbApiKey: process.env.TMDB_API_KEY || '',
  prowlarrUrl: process.env.PROWLARR_URL || '',
  prowlarrApiKey: process.env.PROWLARR_API_KEY || '',
  qbitUrl: process.env.QBIT_URL || '',
  qbitUser: process.env.QBIT_USER || '',
  qbitPass: process.env.QBIT_PASS || '',
  openSubtitlesApiKey: process.env.OPENSUBTITLES_API_KEY || '',
  omdbApiKey: process.env.OMDB_API_KEY || '',
  discordWebhookUrl: process.env.DISCORD_WEBHOOK_URL || '',
  discordBotToken: process.env.DISCORD_BOT_TOKEN || '',
  manualSubsDir: path.join(__dirname, 'manual-subtitles'),
  exportCacheDir: path.join(__dirname, 'tmdb-exports'),
  // WebTorrent / live-transcode scratch space. Defaults to the project disk
  // (233 GB) instead of /tmp, which is a small tmpfs on this host.
  streamCacheDir: process.env.STREAM_CACHE_DIR || path.join(__dirname, 'data', 'tmp'),
  masterAdminUsername: process.env.MASTER_ADMIN_USERNAME || 'admin',
  enableTvApi: process.env.ENABLE_TV_API !== 'false',
  enableMobileApi: process.env.ENABLE_MOBILE_API !== 'false'
};

const isQbitConfigured = () => Boolean(CONFIG.qbitUrl && CONFIG.qbitUser && CONFIG.qbitPass);
const isProwlarrConfigured = () => Boolean(CONFIG.prowlarrUrl && CONFIG.prowlarrApiKey);

// The daily discovery cache is a staging feature. Gate every cache read/write
// so a production restart against `hubdb` never creates or queries staging
// tables. Setting DISCOVERY_CRON_ENABLED=true (or using hubdb_test) opts in.
const isDiscoveryCacheEnabled = () =>
  process.env.DISCOVERY_CRON_ENABLED === 'true' || process.env.PG_DB === 'hubdb_test';

// Report missing optional integrations once at boot, but never crash.
const missingIntegrations = [];
if (!CONFIG.tmdbApiKey) missingIntegrations.push('TMDB_API_KEY');
if (!isProwlarrConfigured()) missingIntegrations.push('PROWLARR_URL/PROWLARR_API_KEY');
if (!isQbitConfigured()) missingIntegrations.push('QBIT_URL/QBIT_USER/QBIT_PASS');
if (!CONFIG.omdbApiKey) missingIntegrations.push('OMDB_API_KEY');
if (!CONFIG.openSubtitlesApiKey) missingIntegrations.push('OPENSUBTITLES_API_KEY');
if (missingIntegrations.length) {
  console.warn(`[CONFIG] Not configured (features disabled): ${missingIntegrations.join(', ')}`);
}

for (const dir of [CONFIG.manualSubsDir, CONFIG.exportCacheDir, CONFIG.streamCacheDir]) {
  if (!fs.existsSync(dir)) {
    fs.mkdirSync(dir, { recursive: true });
  }
}

// Dual-pool topology (staging): mutable state on hubdb_test, the 1.5M-row
// catalog read through a read-only pool against hubdb. Production keeps a
// single pool against hubdb. See lib/pools.js for the routing contract.
const { pool, catalogPool } = require('./lib/pools');
if (pool.catalogAvailable) {
  console.log(`[PG] staging topology: write=${pool.topology.writeDatabase} catalog-ro=${pool.topology.catalogDatabase}`);
}

// --- ISO LANGUAGE NAME NORMALISER ---
const LANGUAGE_NAMES = {
  en: 'English', eng: 'English',
  es: 'Spanish', spa: 'Spanish',
  fr: 'French', fre: 'French', fra: 'French',
  de: 'German', ger: 'German', deu: 'German',
  it: 'Italian', ita: 'Italian',
  pt: 'Portuguese', por: 'Portuguese',
  ru: 'Russian', rus: 'Russian',
  ja: 'Japanese', jpn: 'Japanese',
  ko: 'Korean', kor: 'Korean',
  zh: 'Chinese', chi: 'Chinese', zho: 'Chinese',
  ar: 'Arabic', ara: 'Arabic',
  nl: 'Dutch', dut: 'Dutch', nld: 'Dutch',
  pl: 'Polish', pol: 'Polish',
  sv: 'Swedish', swe: 'Swedish',
  da: 'Danish', dan: 'Danish',
  fi: 'Finnish', fin: 'Finnish',
  no: 'Norwegian', nor: 'Norwegian',
  tr: 'Turkish', tur: 'Turkish',
  hi: 'Hindi', hin: 'Hindi',
  cs: 'Czech', cze: 'Czech',
  el: 'Greek', gre: 'Greek',
  he: 'Hebrew', heb: 'Hebrew',
  hu: 'Hungarian', hun: 'Hungarian',
  ro: 'Romanian', rum: 'Romanian',
  th: 'Thai', tha: 'Thai',
  vi: 'Vietnamese', vie: 'Vietnamese',
  id: 'Indonesian', ind: 'Indonesian'
};

function cleanLanguageLabel(rawInput = '', fallbackCode = 'en') {
  const str = String(rawInput || '').trim().toLowerCase();
  if (LANGUAGE_NAMES[str]) return LANGUAGE_NAMES[str];

  for (const [code, langName] of Object.entries(LANGUAGE_NAMES)) {
    const wordRegex = new RegExp(`(^|[\\s._\\-\\[\\(])${langName.toLowerCase()}([\\s._\\-\\]\\)]|$)`, 'i');
    if (wordRegex.test(str)) return langName;
    if (code.length === 3) {
      const codeRegex = new RegExp(`(^|[._\\-\\[\\(])${code}([._\\-\\]\\)]|$)`, 'i');
      if (codeRegex.test(str)) return langName;
    }
  }
  return LANGUAGE_NAMES[String(fallbackCode).toLowerCase()] || 'English';
}

function computeBayesianScore(voteAverage, voteCount, minVotes = 800, meanVote = 6.8) {
  const v = Number(voteCount || 0);
  const R = Number(voteAverage || 0);
  if (v <= 0) return 0;
  return Number(((v / (v + minVotes)) * R + (minVotes / (v + minVotes)) * meanVote).toFixed(3));
}

// --- AUTOMATIC DATABASE SCHEMA MIGRATION (V5 WAREHOUSE & REMUX ENGINE) ---
async function initDatabaseSchema() {
  const client = await pool.connect();
  try {
    await client.query('BEGIN');
    // Two schema runs at once — a restart overlapping a still-running process,
    // or a second pool's init — used to deadlock on CREATE TABLE: each held
    // some locks and waited on the others. One advisory lock makes the second
    // wait for the first to commit instead.
    await client.query('SELECT pg_advisory_xact_lock(918273645)');

    await client.query(`
      ALTER TABLE users ADD COLUMN IF NOT EXISTS discord_username TEXT DEFAULT '';
      ALTER TABLE users ADD COLUMN IF NOT EXISTS discord_user_id TEXT DEFAULT '';
      ALTER TABLE users ADD COLUMN IF NOT EXISTS letterboxd_url TEXT DEFAULT '';
      ALTER TABLE users ADD COLUMN IF NOT EXISTS max_streams INTEGER DEFAULT 3;
      ALTER TABLE users ADD COLUMN IF NOT EXISTS can_delete_permanent BOOLEAN DEFAULT FALSE;
      ALTER TABLE users ADD COLUMN IF NOT EXISTS sub_prefs JSONB DEFAULT '{"fontSize":"22px","color":"#ffffff","bgOpacity":"0.75","bgColor":"#000000","weight":"semibold","edge":"shadow","position":"normal","font":"sans","defaultOn":"auto","maxLines":"2"}'::jsonb;
    `);

    await client.query(`
      UPDATE users
      SET is_admin = TRUE, can_delete_permanent = TRUE, max_streams = 99
      WHERE LOWER(username) = LOWER($1);
    `, [CONFIG.masterAdminUsername]);

    await client.query(`
      ALTER TABLE user_sessions ADD COLUMN IF NOT EXISTS user_agent TEXT DEFAULT '';
      ALTER TABLE user_sessions ADD COLUMN IF NOT EXISTS ip_address TEXT DEFAULT '';
      ALTER TABLE user_sessions ADD COLUMN IF NOT EXISTS active_profile_id INTEGER;
    `);

    await client.query(`
      ALTER TABLE invite_codes ADD COLUMN IF NOT EXISTS claimed_by INTEGER;
      ALTER TABLE invite_codes ADD COLUMN IF NOT EXISTS claimed_at TIMESTAMP;
    `);

    await client.query(`
      CREATE TABLE IF NOT EXISTS user_profiles (
        id SERIAL PRIMARY KEY,
        user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        profile_name TEXT NOT NULL,
        avatar_color TEXT DEFAULT '#e50914',
        avatar_icon TEXT DEFAULT 'popcorn',
        prefs JSONB DEFAULT '{}'::jsonb,
        is_default BOOLEAN DEFAULT FALSE,
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
      ALTER TABLE user_profiles ADD COLUMN IF NOT EXISTS avatar_icon TEXT DEFAULT 'popcorn';
      ALTER TABLE user_profiles ADD COLUMN IF NOT EXISTS prefs JSONB DEFAULT '{}'::jsonb;
    `);

    // Linked accounts: one login can own/see profiles on several MediaHub accounts.
    // Links are stored symmetrically (A->B and B->A) so either side can switch back.
    await client.query(`
      CREATE TABLE IF NOT EXISTS user_account_links (
        id SERIAL PRIMARY KEY,
        owner_user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        linked_user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
        UNIQUE (owner_user_id, linked_user_id),
        CHECK (owner_user_id <> linked_user_id)
      );
      CREATE INDEX IF NOT EXISTS idx_account_links_owner ON user_account_links (owner_user_id);
      CREATE INDEX IF NOT EXISTS idx_account_links_linked ON user_account_links (linked_user_id);
    `);

    const usersRes = await client.query('SELECT id, username FROM users');
    for (const u of usersRes.rows) {
      const profCheck = await client.query('SELECT id FROM user_profiles WHERE user_id = $1 LIMIT 1', [u.id]);
      if (!profCheck.rows.length) {
        await client.query(
          'INSERT INTO user_profiles (user_id, profile_name, avatar_color, avatar_icon, is_default) VALUES ($1, $2, $3, $4, TRUE)',
          [u.id, u.username, '#e50914', 'popcorn']
        );
      }
    }

    await client.query(`
      ALTER TABLE watch_progress ADD COLUMN IF NOT EXISTS profile_id INTEGER DEFAULT 0;
      ALTER TABLE user_watchlist ADD COLUMN IF NOT EXISTS profile_id INTEGER DEFAULT 0;
      ALTER TABLE user_watchlist ADD COLUMN IF NOT EXISTS release_date TEXT DEFAULT '';
      -- Which integration put a row here ('letterboxd'), or NULL for titles that
      -- were added by hand. The Letterboxd sync only ever removes rows it owns,
      -- so a manual addition is never deleted by a re-sync.
      ALTER TABLE user_watchlist ADD COLUMN IF NOT EXISTS source TEXT DEFAULT NULL;
    `);

    // ------------------------------------------------------------------
    // One-time (idempotent) upgrade from account-wide history to profile-wide
    // history. Existing rows belonged to the account's default profile; moving
    // them there means nobody loses their Continue Watching list.
    // ------------------------------------------------------------------
    await client.query(`
      UPDATE watch_progress wp
         SET profile_id = COALESCE((
               SELECT p.id FROM user_profiles p
                WHERE p.user_id = wp.user_id
                ORDER BY p.is_default DESC, p.id ASC
                LIMIT 1
             ), 0)
       WHERE wp.profile_id IS NULL OR wp.profile_id = 0;

      UPDATE user_watchlist uw
         SET profile_id = COALESCE((
               SELECT p.id FROM user_profiles p
                WHERE p.user_id = uw.user_id
                ORDER BY p.is_default DESC, p.id ASC
                LIMIT 1
             ), 0)
       WHERE uw.profile_id IS NULL OR uw.profile_id = 0;

      ALTER TABLE watch_progress ALTER COLUMN profile_id SET DEFAULT 0;
      ALTER TABLE watch_progress ALTER COLUMN profile_id SET NOT NULL;
      ALTER TABLE user_watchlist ALTER COLUMN profile_id SET DEFAULT 0;
      ALTER TABLE user_watchlist ALTER COLUMN profile_id SET NOT NULL;
    `);

    // De-duplicate any rows that collided while profile ids were being backfilled
    await client.query(`
      DELETE FROM watch_progress a USING watch_progress b
       WHERE a.ctid < b.ctid
         AND a.user_id = b.user_id AND a.profile_id = b.profile_id
         AND a.tmdb_id = b.tmdb_id AND a.media_type = b.media_type
         AND a.season_number = b.season_number AND a.episode_number = b.episode_number;

      DELETE FROM user_watchlist a USING user_watchlist b
       WHERE a.ctid < b.ctid
         AND a.user_id = b.user_id AND a.profile_id = b.profile_id
         AND a.tmdb_id = b.tmdb_id AND a.media_type = b.media_type;
    `);

    await client.query(`
      DO $$
      BEGIN
        IF EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'unique_user_media_progress') THEN
          ALTER TABLE watch_progress DROP CONSTRAINT unique_user_media_progress;
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'unique_profile_media_progress') THEN
          ALTER TABLE watch_progress
            ADD CONSTRAINT unique_profile_media_progress
            UNIQUE (user_id, profile_id, tmdb_id, media_type, season_number, episode_number);
        END IF;

        IF EXISTS (
          SELECT 1 FROM pg_constraint
           WHERE conname = 'user_watchlist_pkey'
             AND pg_get_constraintdef(oid) NOT LIKE '%profile_id%'
        ) THEN
          ALTER TABLE user_watchlist DROP CONSTRAINT user_watchlist_pkey;
        END IF;
        IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'user_watchlist_pkey') THEN
          ALTER TABLE user_watchlist
            ADD CONSTRAINT user_watchlist_pkey
            PRIMARY KEY (user_id, profile_id, tmdb_id, media_type);
        END IF;
      END $$;
    `);

    await client.query(`
      CREATE TABLE IF NOT EXISTS manual_subtitles (
        id SERIAL PRIMARY KEY,
        tmdb_id INTEGER NOT NULL,
        media_type TEXT NOT NULL,
        season_number INTEGER DEFAULT 0,
        episode_number INTEGER DEFAULT 0,
        label TEXT NOT NULL,
        language TEXT DEFAULT 'en',
        file_path TEXT NOT NULL,
        uploaded_by INTEGER REFERENCES users(id) ON DELETE SET NULL,
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
    `);

    await client.query(`
      CREATE TABLE IF NOT EXISTS permanent_torrents (
        info_hash TEXT PRIMARY KEY,
        tmdb_id INTEGER,
        media_type TEXT,
        title TEXT,
        marked_by INTEGER REFERENCES users(id) ON DELETE SET NULL,
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
    `);

    await client.query(`
      CREATE TABLE IF NOT EXISTS audit_logs (
        id SERIAL PRIMARY KEY,
        user_id INTEGER,
        username TEXT,
        event_type TEXT NOT NULL,
        details TEXT,
        ip_address TEXT,
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
    `);

    await client.query(`
      CREATE TABLE IF NOT EXISTS share_links (
        token TEXT PRIMARY KEY,
        created_by INTEGER REFERENCES users(id) ON DELETE CASCADE,
        tmdb_id INTEGER NOT NULL,
        media_type TEXT NOT NULL,
        season_number INTEGER DEFAULT 0,
        episode_number INTEGER DEFAULT 0,
        title TEXT NOT NULL,
        info_hash TEXT NOT NULL,
        is_local BOOLEAN DEFAULT FALSE,
        password_hash TEXT,
        max_views INTEGER DEFAULT 1,
        views INTEGER DEFAULT 0,
        expires_at TIMESTAMP NOT NULL,
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
    `);

    await client.query(`
      CREATE TABLE IF NOT EXISTS system_settings (
        key TEXT PRIMARY KEY,
        value JSONB NOT NULL,
        updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
    `);

    await client.query(`
      INSERT INTO system_settings (key, value)
      VALUES ('cleanup_rules', '{"enabled":false,"maxInactiveDays":14,"minRatio":1.0}'::jsonb)
      ON CONFLICT (key) DO NOTHING;
    `);

    // One row per person per questionnaire. Old questionnaires keep their own
    // id forever, so a new round never edits or deletes an earlier answer set.
    await client.query(`
      CREATE TABLE IF NOT EXISTS questionnaire_answers (
        id SERIAL PRIMARY KEY,
        questionnaire_id TEXT NOT NULL,
        user_id INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
        answers JSONB NOT NULL DEFAULT '{}'::jsonb,
        notes JSONB NOT NULL DEFAULT '{}'::jsonb,
        complete BOOLEAN NOT NULL DEFAULT FALSE,
        created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
        updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
        UNIQUE (questionnaire_id, user_id)
      );
    `);

    await client.query(`
      INSERT INTO system_settings (key, value)
      VALUES ('integrations_config', '{"omdbApiKey":"","discordBotToken":"","webhookUrl":""}'::jsonb)
      ON CONFLICT (key) DO NOTHING;
    `);

    await client.query(`
      INSERT INTO system_settings (key, value)
      VALUES ('storage_drives', '{"defaultPath":"/root/downloads","qbitDefaultPath":"/downloads","customDrives":[{"id":"primary","label":"Primary Server Drive","hostPath":"/root/downloads","qbitPath":"/downloads","isDefault":true}]}'::jsonb)
      ON CONFLICT (key) DO NOTHING;
    `);

    // --- SINGLE-TABLE LOCAL MEDIA WAREHOUSE (1M+ TITLES) ---
    await client.query(`
      CREATE TABLE IF NOT EXISTS local_media_catalog (
        tmdb_id INTEGER NOT NULL,
        media_type TEXT NOT NULL,
        imdb_id TEXT,
        title TEXT NOT NULL,
        original_title TEXT,
        overview TEXT DEFAULT '',
        release_date TEXT DEFAULT '',
        release_year INTEGER,
        status TEXT DEFAULT 'Released',
        runtime INTEGER DEFAULT 0,
        number_of_seasons INTEGER DEFAULT 0,
        vote_average REAL DEFAULT 0,
        vote_count INTEGER DEFAULT 0,
        popularity REAL DEFAULT 0,
        bayesian_score REAL DEFAULT 0,
        original_language TEXT DEFAULT 'en',
        poster_path TEXT,
        backdrop_path TEXT,
        genre_ids INTEGER[] DEFAULT '{}',
        genres JSONB DEFAULT '[]'::jsonb,
        company_ids INTEGER[] DEFAULT '{}',
        network_ids INTEGER[] DEFAULT '{}',
        cast_ids INTEGER[] DEFAULT '{}',
        crew_ids INTEGER[] DEFAULT '{}',
        cast_names TEXT[] DEFAULT '{}',
        director_names TEXT[] DEFAULT '{}',
        credits JSONB DEFAULT '{"cast":[],"crew":[]}'::jsonb,
        seasons JSONB DEFAULT '[]'::jsonb,
        youtube_trailer_key TEXT,
        -- The best English logo TMDB has for the title, and the most recent
        -- episode facts. Both are written during hydration so the TV can draw
        -- a title's logo and its NEW label from the same payload that carries
        -- the poster, with no second request and no text-then-logo pop-in.
        logo_path TEXT,
        last_air_date TEXT,
        last_episode_air_date TEXT,
        last_episode_name TEXT,
        last_episode_season INTEGER,
        last_episode_number INTEGER,
        trending_rank INTEGER DEFAULT 999999,
        is_adult BOOLEAN DEFAULT FALSE,
        is_hydrated BOOLEAN DEFAULT FALSE,
        updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
        PRIMARY KEY (media_type, tmdb_id)
      );
    `);

    await client.query(`
      CREATE INDEX IF NOT EXISTS idx_lmc_type_votes ON local_media_catalog (media_type, vote_count DESC);
      CREATE INDEX IF NOT EXISTS idx_lmc_type_bayesian ON local_media_catalog (media_type, bayesian_score DESC);
      CREATE INDEX IF NOT EXISTS idx_lmc_type_pop ON local_media_catalog (media_type, popularity DESC);
      CREATE INDEX IF NOT EXISTS idx_lmc_type_date ON local_media_catalog (media_type, release_date DESC);
      CREATE INDEX IF NOT EXISTS idx_lmc_type_year ON local_media_catalog (media_type, release_year DESC);
      CREATE INDEX IF NOT EXISTS idx_lmc_trending ON local_media_catalog (trending_rank ASC) WHERE trending_rank < 999999;
      CREATE INDEX IF NOT EXISTS idx_lmc_unhydrated ON local_media_catalog (popularity DESC) WHERE is_hydrated = FALSE;
      CREATE INDEX IF NOT EXISTS idx_lmc_genres_gin ON local_media_catalog USING GIN (genre_ids);
      CREATE INDEX IF NOT EXISTS idx_lmc_companies_gin ON local_media_catalog USING GIN (company_ids);
      CREATE INDEX IF NOT EXISTS idx_lmc_networks_gin ON local_media_catalog USING GIN (network_ids);
      CREATE INDEX IF NOT EXISTS idx_lmc_cast_gin ON local_media_catalog USING GIN (cast_ids);
      CREATE INDEX IF NOT EXISTS idx_lmc_crew_gin ON local_media_catalog USING GIN (crew_ids);
      CREATE INDEX IF NOT EXISTS idx_lmc_title_lower ON local_media_catalog (LOWER(title));
    `);

    // --- FULL CAST AND CREW ---
    // The catalogue's own credits column is a preview (14 cast, directors).
    // The complete list lives here, one row per person per title, because the
    // people index is built from those arrays: anyone outside the preview
    // cannot be found by search at all. Hydrated on demand and by the nightly
    // backfill; see lib/credits.js.
    await client.query(`
      CREATE TABLE IF NOT EXISTS title_credits (
        media_type VARCHAR(10) NOT NULL,
        tmdb_id INTEGER NOT NULL,
        person_id INTEGER NOT NULL,
        kind VARCHAR(10) NOT NULL,
        name TEXT DEFAULT '',
        profile_path TEXT,
        character TEXT DEFAULT '',
        job TEXT DEFAULT '',
        department TEXT DEFAULT '',
        episode_count INTEGER DEFAULT 0,
        billing_order INTEGER DEFAULT 9999
      );
      -- A person can hold several roles on a series, and their joined names can
      -- run past the old 500-character cap. Guard via information_schema so
      -- already-TEXT columns never trigger a 3.5M-row GIN index rebuild on boot.
      DO $$
      DECLARE
        col text;
      BEGIN
        FOREACH col IN ARRAY ARRAY['character', 'job', 'department', 'name'] LOOP
          IF EXISTS (
            SELECT 1
              FROM information_schema.columns
             WHERE table_schema = 'public'
               AND table_name = 'title_credits'
               AND column_name = col
               AND data_type <> 'text'
          ) THEN
            EXECUTE format('ALTER TABLE title_credits ALTER COLUMN %I TYPE TEXT', col);
          END IF;
        END LOOP;
      END $$;
      CREATE UNIQUE INDEX IF NOT EXISTS idx_title_credits_pk
        ON title_credits (media_type, tmdb_id, person_id, kind);
      CREATE INDEX IF NOT EXISTS idx_title_credits_person
        ON title_credits (person_id, kind);
      CREATE INDEX IF NOT EXISTS idx_title_credits_title
        ON title_credits (media_type, tmdb_id, kind);
      -- Trigram + accent-insensitive search. Both extensions and the fold
      -- functions MUST exist before the indexes that use them, or a fresh DB
      -- fails to initialise ("function lmc_fold(text) does not exist").
      CREATE EXTENSION IF NOT EXISTS pg_trgm;
      CREATE EXTENSION IF NOT EXISTS unaccent;
      -- Accent-insensitive matching. "bill skarsgard" has to find
      -- "Skarsgård", and "amelie" has to find "Amélie": without this the
      -- people index is unreachable for anyone whose name carries an accent,
      -- which is most of them.
      CREATE OR REPLACE FUNCTION public.lmc_fold(t text)
        RETURNS text LANGUAGE sql IMMUTABLE PARALLEL SAFE AS $fn$
          SELECT public.unaccent('public.unaccent'::regdictionary, lower(COALESCE(t, '')))
        $fn$;
      -- The people index is built from these two arrays, so the fold has to be
      -- part of the function the index is made on, not applied at query time.
      CREATE OR REPLACE FUNCTION public.lmc_people_text(p_cast text[], p_directors text[])
        RETURNS text LANGUAGE sql IMMUTABLE PARALLEL SAFE AS $fn$
          SELECT public.unaccent('public.unaccent'::regdictionary, lower(array_to_string(
            COALESCE(p_cast, '{}'::text[]) || COALESCE(p_directors, '{}'::text[]), ' ')))
        $fn$;
      -- Cast & Crew search matches a folded name with a leading wildcard
      -- ("%nolan%"). Without this it was a parallel sequential scan of the whole
      -- credit table — twelve seconds for one search, measured on 3.5 M rows.
      CREATE INDEX IF NOT EXISTS idx_title_credits_name_trgm
        ON title_credits USING GIN (lmc_fold(name) gin_trgm_ops);
      CREATE INDEX IF NOT EXISTS idx_lmc_people_trgm
        ON local_media_catalog USING GIN (lmc_people_text(cast_names, director_names) gin_trgm_ops);
      CREATE INDEX IF NOT EXISTS idx_lmc_title_unaccent_trgm
        ON local_media_catalog USING GIN (lmc_fold(title) gin_trgm_ops);
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS credits_full_at TIMESTAMP;
      -- Set once the vote data has been asked for, whatever the answer. Without
      -- it a title TMDB genuinely has no votes for would be retried for ever.
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS votes_checked_at TIMESTAMP;
      -- Set once a title's production companies and networks have been fetched
      -- into the studios tables. Without it a title TMDB lists no companies for
      -- would be asked again for ever.
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS studios_checked_at TIMESTAMP;
      -- Existing warehouses predate the logo and last-episode columns. Adding
      -- them here means a normal server start upgrades the table in place; the
      -- backfill then fills the top titles and on-demand hydration fills the
      -- rest.
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS logo_path TEXT;
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS logo_checked_at TIMESTAMP;
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS last_air_date TEXT;
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS last_episode_air_date TEXT;
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS last_episode_name TEXT;
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS last_episode_season INTEGER;
      ALTER TABLE local_media_catalog ADD COLUMN IF NOT EXISTS last_episode_number INTEGER;
      -- Companies and networks, with names and logos, so they can be searched
      -- and given their own pages. The catalogue only stored their ids.
      CREATE TABLE IF NOT EXISTS studios (
        id INTEGER PRIMARY KEY,
        name TEXT NOT NULL DEFAULT '',
        logo_path TEXT,
        kind VARCHAR(10) NOT NULL DEFAULT 'company'
      );
      CREATE INDEX IF NOT EXISTS idx_studios_name_trgm
        ON studios USING GIN (lmc_fold(name) gin_trgm_ops);
      CREATE TABLE IF NOT EXISTS title_studios (
        media_type VARCHAR(10) NOT NULL,
        tmdb_id INTEGER NOT NULL,
        studio_id INTEGER NOT NULL,
        kind VARCHAR(10) NOT NULL DEFAULT 'company'
      );
      CREATE INDEX IF NOT EXISTS idx_title_studios_studio
        ON title_studios (studio_id);
      CREATE INDEX IF NOT EXISTS idx_title_studios_title
        ON title_studios (media_type, tmdb_id);
      CREATE UNIQUE INDEX IF NOT EXISTS idx_title_studios_pk
        ON title_studios (media_type, tmdb_id, studio_id);

      -- One index per hydrator queue, shaped exactly like that queue's filter
      -- and order. Without them the worker's "what is next" query sorted the
      -- whole table every second.
      CREATE INDEX IF NOT EXISTS idx_lmc_votes_queue
        ON local_media_catalog (popularity DESC, tmdb_id ASC)
        WHERE vote_count = 0 AND votes_checked_at IS NULL;
      CREATE INDEX IF NOT EXISTS idx_lmc_credits_queue
        ON local_media_catalog (vote_count DESC, tmdb_id ASC)
        WHERE credits_full_at IS NULL;
      CREATE INDEX IF NOT EXISTS idx_lmc_studios_queue
        ON local_media_catalog (vote_count DESC, tmdb_id ASC)
        WHERE studios_checked_at IS NULL;
      CREATE INDEX IF NOT EXISTS idx_lmc_popularity_gap
        ON local_media_catalog (vote_count DESC, tmdb_id ASC)
        WHERE popularity = 0 AND is_hydrated;
      DROP INDEX IF EXISTS idx_lmc_votes_unchecked;
      DROP INDEX IF EXISTS idx_lmc_credits_unhydrated;
    `);

    // --- TORRENT SOURCE MIGRATIONS ---
    // A season pack's real episode set, learned from its file list when the
    // torrent is inspected. NULL = unknown (never inspected) -> the pack is
    // still offered; non-NULL -> the pack is offered for an episode only when
    // it provably contains it. Additive + idempotent, so it is safe on the
    // existing database.
    await client.query(`
      ALTER TABLE torrent_streams ADD COLUMN IF NOT EXISTS episode_numbers INT[];
    `);

    // --- AUTOMATED POST-DOWNLOAD REMUX TRACKING TABLE ---
    await client.query(`
      CREATE TABLE IF NOT EXISTS remux_jobs (
        info_hash TEXT PRIMARY KEY,
        torrent_name TEXT,
        status TEXT NOT NULL DEFAULT 'pending',
        progress_pct INTEGER DEFAULT 0,
        input_path TEXT,
        output_path TEXT,
        video_codec TEXT,
        audio_codec TEXT,
        details TEXT,
        updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
      );
    `);

    // --- DAILY TMDB DISCOVERY CURATION CACHE ---
    // Populated by the 04:00 staging cron; API routes read these rows instead
    // of calling TMDB live. Gated so production's hubdb is never modified.
    if (isDiscoveryCacheEnabled()) {
      await discoveryCron.ensureSchema(client);
    }

    // --- MULTI-DEVICE TV CONTROL PLANE TABLES ---
    await tvControl.ensureSchema(client);

    await client.query('COMMIT');
    console.log('[DB MIGRATION] Schema verified and upgraded to v5 (Warehouse + Auto-Remux + Multi-Drive).');
  } catch (err) {
    await client.query('ROLLBACK');
    console.error('[DB MIGRATION ERROR]', err.message);
  } finally {
    client.release();
  }
}

// --- SYSTEM SETTINGS HELPER ---
async function getIntegrationSettings() {
  try {
    const { rows } = await pool.query("SELECT key, value FROM system_settings WHERE key IN ('integrations_config', 'discord_config')");
    const map = {};
    for (const r of rows) map[r.key] = r.value || {};
    const ic = map.integrations_config || {};
    const dc = map.discord_config || {};
    return {
      omdbApiKey: ic.omdbApiKey || CONFIG.omdbApiKey || '',
      discordBotToken: ic.discordBotToken || CONFIG.discordBotToken || '',
      webhookUrl: ic.webhookUrl || dc.webhookUrl || CONFIG.discordWebhookUrl || ''
    };
  } catch (_) {
    return {
      omdbApiKey: CONFIG.omdbApiKey,
      discordBotToken: CONFIG.discordBotToken,
      webhookUrl: CONFIG.discordWebhookUrl
    };
  }
}

async function getStorageDriveSettings() {
  try {
    const { rows } = await pool.query("SELECT value FROM system_settings WHERE key = 'storage_drives'");
    if (rows.length && rows[0].value) return rows[0].value;
  } catch (_) {}
  return {
    defaultPath: '/root/downloads',
    qbitDefaultPath: '/downloads',
    customDrives: [
      { id: 'primary', label: 'Primary Server Drive', hostPath: '/root/downloads', qbitPath: '/downloads', isDefault: true }
    ]
  };
}

// --- AUDIT LOGGING & DISCORD BOT DM / WEBHOOK ENGINE ---
const activeDiscordRpcMap = new Map();

async function logAuditEvent(req, eventType, details, overrideUser = null) {
  try {
    const u = overrideUser || req?.user || {};
    const ip = req?.headers?.['x-forwarded-for'] || req?.socket?.remoteAddress || '127.0.0.1';
    await pool.query(
      'INSERT INTO audit_logs (user_id, username, event_type, details, ip_address) VALUES ($1, $2, $3, $4, $5)',
      [u.id || null, u.username || 'System', eventType, details, String(ip)]
    );
  } catch (_) {}
}

async function sendDiscordDirectMessageOrWebhook({ discordUsername, discordUserId, messageText }) {
  try {
    const cfg = await getIntegrationSettings();
    if (cfg.discordBotToken && discordUserId && /^\d{16,21}$/.test(String(discordUserId).trim())) {
      try {
        const dmChannelRes = await axios.post(
          'https://discord.com/api/v10/users/@me/channels',
          { recipient_id: String(discordUserId).trim() },
          { headers: { Authorization: `Bot ${cfg.discordBotToken}`, 'Content-Type': 'application/json' }, timeout: 5000 }
        );
        if (dmChannelRes.data?.id) {
          await axios.post(
            `https://discord.com/api/v10/channels/${dmChannelRes.data.id}/messages`,
            { content: messageText },
            { headers: { Authorization: `Bot ${cfg.discordBotToken}`, 'Content-Type': 'application/json' }, timeout: 5000 }
          );
          return true;
        }
      } catch (_) {}
    }

    if (cfg.webhookUrl) {
      const tag = discordUserId && /^\d{16,21}$/.test(String(discordUserId).trim())
        ? `<@${discordUserId}>`
        : (discordUsername ? `**@${discordUsername}**` : '');
      await axios.post(
        cfg.webhookUrl,
        { content: `${tag ? `[Alert -> ${tag}] ` : ''}${messageText}` },
        { timeout: 4000 }
      ).catch(() => {});
      return true;
    }
  } catch (_) {}
  return false;
}

async function notifyAccountsByDiscordHandle(userId, messageText) {
  try {
    const { rows } = await pool.query('SELECT discord_username, discord_user_id FROM users WHERE id = $1', [userId]);
    if (!rows.length) return;
    const { discord_username, discord_user_id } = rows[0];
    if ((discord_username && discord_username.trim()) || (discord_user_id && discord_user_id.trim())) {
      await sendDiscordDirectMessageOrWebhook({
        discordUsername: discord_username?.trim(),
        discordUserId: discord_user_id?.trim(),
        messageText
      });
    }
  } catch (_) {}
}

// --- ACTIVE STREAM QUOTA TRACKER ---
const activeUserStreams = new Map();

function registerActiveStream(userId, maxStreams = 3) {
  if (!userId) return { allowed: true, streamId: 'guest' };
  const now = Date.now();
  if (!activeUserStreams.has(userId)) {
    activeUserStreams.set(userId, new Map());
  }
  const userMap = activeUserStreams.get(userId);
  for (const [sId, ts] of userMap.entries()) {
    if (now - ts > 30000) userMap.delete(sId);
  }
  if (userMap.size >= maxStreams && maxStreams > 0) {
    return { allowed: false, current: userMap.size, max: maxStreams };
  }
  const streamId = crypto.randomBytes(6).toString('hex');
  userMap.set(streamId, now);
  return { allowed: true, streamId };
}

function releaseActiveStream(userId, streamId) {
  if (!userId || !activeUserStreams.has(userId)) return;
  const userMap = activeUserStreams.get(userId);
  userMap.delete(streamId);
  // Drop the outer entry once the user has no live streams, otherwise
  // activeUserStreams.size stays > 0 forever and "GPU active" sticks.
  if (userMap.size === 0) activeUserStreams.delete(userId);
}

/* ---------------------------------------------------------------------------
   REMUX CLEANUP: reclaim the original once the .mh-ready.mp4 is proven good.

   A film can be watched from the original .mkv (the stream route falls back to
   it) as well as from the remuxed .mp4 (browsers need that one). Removing the
   original therefore has to wait for two separate facts:
     1. the remux is complete — checked by isRemuxOutputComplete, which compares
        the encoded length against the source rather than trusting the file's
        existence; and
     2. no client is reading either file right now.
   Anything less risks pulling a multi-gigabyte file out from under a TV that is
   halfway through it, so the checks stay conservative.
--------------------------------------------------------------------------- */
const streamingFiles = new Map(); // absolute path -> number of live readers

function acquireFileStream(filePath) {
  if (!filePath) return () => {};
  const key = path.resolve(filePath);
  streamingFiles.set(key, (streamingFiles.get(key) || 0) + 1);
  let released = false;
  return () => {
    if (released) return;
    released = true;
    const next = (streamingFiles.get(key) || 1) - 1;
    if (next <= 0) streamingFiles.delete(key);
    else streamingFiles.set(key, next);
  };
}

function isFileStreaming(filePath) {
  if (!filePath) return false;
  return (streamingFiles.get(path.resolve(filePath)) || 0) > 0;
}

const REAP_REMUX_ORIGINALS = String(process.env.REMUX_CLEANUP_ORIGINALS || '1') !== '0';

/** Re-check a raw .mkv once nobody is reading it any more. */
async function maybeRetireServedOriginal(fullPath) {
  try {
    if (!fullPath || path.extname(fullPath).toLowerCase() !== '.mkv') return;
    const sibling = path.join(
      path.dirname(fullPath),
      `${path.basename(fullPath, path.extname(fullPath))}.mh-ready.mp4`
    );
    if (!fs.existsSync(sibling)) return;
    await retireOriginalAfterRemux(fullPath, sibling);
  } catch (_) {}
}

async function retireOriginalAfterRemux(inputPath, outputPath) {
  if (!REAP_REMUX_ORIGINALS) return;
  try {
    if (!inputPath || !outputPath) return;
    if (path.resolve(inputPath) === path.resolve(outputPath)) return;
    // Only a transcoded/re-wrapped container replaces its source. When the
    // source was already a compatible .mp4 there is nothing to reclaim.
    if (path.extname(inputPath).toLowerCase() !== '.mkv') return;
    if (!fs.existsSync(outputPath)) return;
    if (!(await isRemuxOutputComplete(inputPath, outputPath))) return;
    if (isFileStreaming(inputPath) || isFileStreaming(outputPath)) {
      console.log(`[REMUX-CLEANUP] Keeping ${path.basename(inputPath)} — still streaming.`);
      return;
    }
    fs.unlinkSync(inputPath);
    console.log(`[REMUX-CLEANUP] Removed ${path.basename(inputPath)} (remux verified, nothing reading it).`);
  } catch (err) {
    console.warn('[REMUX-CLEANUP] Skipped:', err.message);
  }
}

const authLimiter = rateLimit({
  windowMs: 15 * 60 * 1000,
  max: 15,
  standardHeaders: true,
  legacyHeaders: false,
  message: { error: 'Too many authentication attempts from this IP. Please wait 15 minutes.' }
});

// --- WEBTORRENT SINGLETON ---
let wtClient = null;
async function getWebTorrentClient() {
  if (wtClient) return wtClient;
  const WebTorrent = (await import('webtorrent')).default;
  wtClient = new WebTorrent({ maxConns: 55 });
  return wtClient;
}

const TRACKERS = [
  'udp://tracker.opentrackr.org:1337/announce',
  'udp://open.stealth.si:80/announce',
  'udp://tracker.torrent.eu.org:451/announce',
  'udp://exodus.desync.com:6969/announce'
];

function buildMagnet(hash, title) {
  const cleanHash = String(hash).trim().toLowerCase();
  const tr = TRACKERS.map(t => `&tr=${encodeURIComponent(t)}`).join('');
  return `magnet:?xt=urn:btih:${cleanHash}&dn=${encodeURIComponent(title || cleanHash)}${tr}`;
}

function parseQuality(title = '') {
  if (/2160p|4k|uhd/i.test(title)) return '2160p';
  if (/1080p/i.test(title)) return '1080p';
  if (/720p/i.test(title)) return '720p';
  if (/480p|dvdrip|hdrip/i.test(title)) return '480p';
  return 'Unknown';
}

// Release-name season/episode parsing lives in lib/tv-parse.js so it can be
// unit-tested (tests/tv-parse.test.js). The previous single-regex version only
// understood a contiguous "S01E05", so "S01.E05", "S01 E05", "Season 1
// Episode 5", "1x05" and bare "E05" were misread as season packs (leaking into
// every episode of the season = wrong episode served) or left unparsed.

function extractHashFromRecord(item) {
  if (item.infoHash && /^[a-f0-9]{40}$/i.test(item.infoHash)) {
    return item.infoHash.toLowerCase();
  }
  const target = item.magnetUrl || item.guid || item.downloadUrl || '';
  const match = target.match(/btih:([a-fA-F0-9]{40})/);
  return match ? match[1].toLowerCase() : null;
}

// IMDb ids are stored without leading zeros by TMDB/Prowlarr (e.g. Prowlarr
// returns the integer 468569 for tt0468569). Normalize both sides before
// comparing, or every title whose id starts with 0 gets rejected.
function normalizeImdbId(value) {
  if (value === null || value === undefined) return '';
  const digits = String(value).replace(/^tt/i, '').replace(/\D/g, '');
  // Prowlarr reports 0 when an indexer has no IMDb id; treat that as unknown so
  // the caller falls back to title matching instead of comparing tt0000000.
  if (!digits || Number(digits) === 0) return '';
  return `tt${digits.padStart(7, '0')}`;
}

// Enabled Prowlarr indexers, cached for 10 minutes. Live search fans out one
// request per indexer so a single slow site cannot hold up the whole search.
let prowlarrIndexerCache = { at: 0, list: [] };
async function getProwlarrIndexers() {
  if (prowlarrIndexerCache.list.length && Date.now() - prowlarrIndexerCache.at < 600000) {
    return prowlarrIndexerCache.list;
  }
  const res = await axios.get(`${CONFIG.prowlarrUrl}/api/v1/indexer`, {
    headers: { 'X-Api-Key': CONFIG.prowlarrApiKey },
    timeout: 10000
  });
  const list = (res.data || [])
    .filter((ix) => ix.enable !== false)
    .map((ix) => ({ id: ix.id, name: ix.name }));
  if (list.length) prowlarrIndexerCache = { at: Date.now(), list };
  return list;
}

// Some indexers (1337x, LimeTorrents, TorrentProject2) return only a details
// page, but Prowlarr's download endpoint answers with a 301 to a magnet URI.
// Read the redirect header only, so we recover the info hash without pulling
// a .torrent body.
async function resolveHashFromDownloadUrl(downloadUrl) {
  if (!downloadUrl) return null;
  try {
    const res = await axios.get(downloadUrl, {
      maxRedirects: 0,
      timeout: 10000,
      validateStatus: () => true,
      responseType: 'text'
    });
    const match = String(res.headers?.location || '').match(/btih:([a-fA-F0-9]{40})/i);
    return match ? match[1].toLowerCase() : null;
  } catch (_) {
    return null;
  }
}

async function mapWithConcurrency(items, limit, fn) {
  const out = new Array(items.length);
  let cursor = 0;
  const workers = Array.from({ length: Math.min(limit, items.length) }, async () => {
    while (cursor < items.length) {
      const index = cursor++;
      out[index] = await fn(items[index]);
    }
  });
  await Promise.all(workers);
  return out;
}

// Some indexers (1337x, LimeTorrents, TorrentProject2, ...) only expose a
// details page. Prowlarr's download endpoint answers with a 301 to the magnet,
// but each hop costs ~3s, so resolving hundreds inline would stall a live
// search. These streams are queued and inserted in the background; the next
// search (cached or live) picks them up.
const hashRecoveryQueue = [];
const hashRecoverySeen = new Set();
let hashRecoveryActive = 0;
const HASH_RECOVERY_CONCURRENCY = 2;

async function upsertTorrentStream(stream) {
  await pool.query(
    `INSERT INTO torrent_streams (
      info_hash, imdb_id, tmdb_id, media_type, release_title,
      quality, size_bytes, seeders, leechers, season_number,
      episode_number, is_season_pack, source_indexer, magnet_url
    ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14)
    ON CONFLICT (info_hash) DO UPDATE SET
      seeders = EXCLUDED.seeders,
      leechers = EXCLUDED.leechers,
      magnet_url = EXCLUDED.magnet_url,
      -- season/episode/pack are derived purely from release_title, so a
      -- re-search refreshes them. Without this, rows indexed by an older
      -- parser keep a stale (wrong) classification forever.
      season_number = EXCLUDED.season_number,
      episode_number = EXCLUDED.episode_number,
      is_season_pack = EXCLUDED.is_season_pack,
      last_checked = CURRENT_TIMESTAMP;`,
    [
      stream.infoHash, stream.imdbId, stream.tmdbId, stream.mediaType, stream.releaseTitle,
      stream.quality, stream.sizeBytes, stream.seeders, stream.leechers, stream.seasonNumber,
      stream.episodeNumber, stream.isSeasonPack, stream.sourceIndexer, stream.magnetUrl
    ]
  );
}

function pumpHashRecovery() {
  while (hashRecoveryActive < HASH_RECOVERY_CONCURRENCY && hashRecoveryQueue.length) {
    const stream = hashRecoveryQueue.shift();
    hashRecoveryActive++;
    resolveHashFromDownloadUrl(stream.downloadUrl)
      .then((hash) => {
        if (!hash) return null;
        stream.infoHash = hash;
        stream.magnetUrl = buildMagnet(hash, stream.releaseTitle);
        delete stream.downloadUrl;
        return upsertTorrentStream(stream);
      })
      .catch(() => {})
      .finally(() => {
        hashRecoveryActive--;
        pumpHashRecovery();
      });
  }
}

function scheduleHashRecovery(streams) {
  if (hashRecoverySeen.size > 5000) hashRecoverySeen.clear();
  let queued = 0;
  for (const stream of streams) {
    if (!stream.downloadUrl || hashRecoverySeen.has(stream.downloadUrl)) continue;
    hashRecoverySeen.add(stream.downloadUrl);
    hashRecoveryQueue.push(stream);
    queued++;
  }
  if (queued) {
    console.log(`[HASH RECOVERY] queued ${queued} stream(s), ${hashRecoveryQueue.length} pending`);
    pumpHashRecovery();
  }
}

// ============================================================================
// LOCAL DATABASE WAREHOUSE ENGINE (1M+ TMDB BULK EXPORTS, HYDRATION & SYNC)
// ============================================================================
const warehouseState = {
  isRunning: false,
  isPaused: false,
  cancelRequested: false,
  mode: 'idle', // 'idle' | 'export_download' | 'hydrating' | 'incremental'
  currentPhase: 'Idle',
  totalCatalogCount: 0,
  hydratedCount: 0,
  unhydratedCount: 0,
  moviesCount: 0,
  tvCount: 0,
  sessionTarget: 0,
  sessionProcessed: 0,
  itemsPerSec: 0,
  etaSeconds: null,
  etaFormatted: 'Ready',
  percentage: 0,
  lastSyncAt: null,
  nextHourlySyncAt: null,
  // Hydration is throttled only by TMDB's rate limit. 12 in-flight requests
  // with a 50 ms gap keeps us just under it and finishes the warehouse in a
  // few hours instead of overnight.
  concurrency: 12,
  batchDelayMs: 50,
  startedAtMs: 0
};

function formatEtaDuration(seconds) {
  if (seconds === null || seconds === undefined || !isFinite(seconds) || seconds < 0) return 'Calculating...';
  if (seconds === 0) return 'Complete';
  const s = Math.round(seconds);
  const d = Math.floor(s / 86400);
  const h = Math.floor((s % 86400) / 3600);
  const m = Math.floor((s % 3600) / 60);
  const rem = s % 60;
  if (d > 0) return `${d}d ${h}h ${m}m`;
  if (h > 0) return `${h}h ${m}m ${rem}s`;
  if (m > 0) return `${m}m ${rem}s`;
  return `${rem}s`;
}

async function refreshWarehouseCounts() {
  try {
    const { rows } = await pool.query(`
      SELECT
        COUNT(*)::int AS total,
        COUNT(*) FILTER (WHERE is_hydrated = TRUE)::int AS hydrated,
        COUNT(*) FILTER (WHERE is_hydrated = FALSE)::int AS unhydrated,
        COUNT(*) FILTER (WHERE media_type = 'movie')::int AS movies,
        COUNT(*) FILTER (WHERE media_type = 'tv')::int AS tv
      FROM local_media_catalog;
    `);
    if (rows.length) {
      warehouseState.totalCatalogCount = rows[0].total || 0;
      warehouseState.hydratedCount = rows[0].hydrated || 0;
      warehouseState.unhydratedCount = rows[0].unhydrated || 0;
      warehouseState.moviesCount = rows[0].movies || 0;
      warehouseState.tvCount = rows[0].tv || 0;
      warehouseState.percentage = warehouseState.totalCatalogCount > 0
        ? Number(((warehouseState.hydratedCount / warehouseState.totalCatalogCount) * 100).toFixed(2))
        : 0;
    }
  } catch (_) {}
}

// Upserts a full TMDB Movie or TV record into `local_media_catalog`
async function upsertHydratedMediaRecord(mediaType, rawData, trendingRank = null) {
  if (!rawData || !rawData.id) return;
  const tmdbId = parseInt(rawData.id, 10);
  const title = rawData.title || rawData.name || rawData.original_title || rawData.original_name || 'Untitled';
  const originalTitle = rawData.original_title || rawData.original_name || title;
  const overview = rawData.overview || '';
  const releaseDate = rawData.release_date || rawData.first_air_date || '';
  const releaseYear = releaseDate ? parseInt(releaseDate.slice(0, 4), 10) || null : null;
  const status = rawData.status || 'Released';
  const runtime = rawData.runtime || (Array.isArray(rawData.episode_run_time) && rawData.episode_run_time[0]) || 0;
  const numSeasons = rawData.number_of_seasons || 0;
  const voteAverage = parseFloat(rawData.vote_average) || 0;
  const voteCount = parseInt(rawData.vote_count, 10) || 0;
  const popularity = parseFloat(rawData.popularity) || 0;
  const bayesian = computeBayesianScore(voteAverage, voteCount, 800, 6.8);
  const origLang = rawData.original_language || 'en';
  const posterPath = rawData.poster_path || null;
  const backdropPath = rawData.backdrop_path || null;
  const imdbId = rawData.external_ids?.imdb_id || rawData.imdb_id || null;

  let genres = [];
  let genreIds = [];
  if (Array.isArray(rawData.genres) && rawData.genres.length) {
    genres = rawData.genres.map(g => ({ id: g.id, name: g.name }));
    genreIds = rawData.genres.map(g => parseInt(g.id, 10)).filter(Boolean);
  } else if (Array.isArray(rawData.genre_ids)) {
    genreIds = rawData.genre_ids.map(id => parseInt(id, 10)).filter(Boolean);
  }

  const companyIds = Array.isArray(rawData.production_companies)
    ? rawData.production_companies.map(c => parseInt(c.id, 10)).filter(Boolean)
    : [];
  const networkIds = Array.isArray(rawData.networks)
    ? rawData.networks.map(n => parseInt(n.id, 10)).filter(Boolean)
    : [];

  // Remember who made it, with names and logos, so studios can be searched and
  // given their own pages. Ids alone could not do either.
  const companyRows = Array.isArray(rawData.production_companies)
    ? rawData.production_companies.filter((c) => c && c.id && c.name)
    : [];
  const networkRows = Array.isArray(rawData.networks)
    ? rawData.networks.filter((n) => n && n.id && n.name)
    : [];
  for (const [rows, kind] of [[companyRows, 'company'], [networkRows, 'network']]) {
    for (const studio of rows) {
      await pool.query(
        `INSERT INTO studios (id, name, logo_path, kind) VALUES ($1, $2, $3, $4)
         ON CONFLICT (id) DO UPDATE SET name = EXCLUDED.name,
           logo_path = COALESCE(EXCLUDED.logo_path, studios.logo_path)`,
        [studio.id, studio.name, studio.logo_path || null, kind]
      ).catch(() => {});
      await pool.query(
        `INSERT INTO title_studios (media_type, tmdb_id, studio_id, kind)
         VALUES ($1, $2, $3, $4) ON CONFLICT DO NOTHING`,
        [mediaType, tmdbId, studio.id, kind]
      ).catch(() => {});
    }
  }

  const rawCast = (rawData.credits?.cast || []).slice(0, 14).map(c => ({
    id: c.id,
    name: c.name,
    character: c.character || '',
    profile_path: c.profile_path || null
  }));
  const rawCrew = (rawData.credits?.crew || [])
    .filter(c => c.job === 'Director' || c.department === 'Directing')
    .slice(0, 5)
    .map(c => ({ id: c.id, name: c.name, job: c.job || 'Director', profile_path: c.profile_path || null }));

  const castIds = rawCast.map(c => parseInt(c.id, 10)).filter(Boolean);
  const crewIds = rawCrew.map(c => parseInt(c.id, 10)).filter(Boolean);
  const castNames = rawCast.map(c => c.name).filter(Boolean);
  const directorNames = rawCrew.map(c => c.name).filter(Boolean);

  const videoList = (rawData.videos?.results || []).filter(v => v.site === 'YouTube');
  const trailer =
    videoList.find(v => v.type === 'Trailer' && v.official) ||
    videoList.find(v => v.type === 'Trailer') ||
    videoList.find(v => v.type === 'Teaser') ||
    videoList[0] ||
    null;
  const youtubeKey = trailer ? trailer.key : null;

  const seasons = Array.isArray(rawData.seasons)
    ? rawData.seasons.map(s => ({
        season_number: s.season_number,
        episode_count: s.episode_count,
        name: s.name
      }))
    : [];

  await pool.query(
    `INSERT INTO local_media_catalog (
      tmdb_id, media_type, imdb_id, title, original_title, overview,
      release_date, release_year, status, runtime, number_of_seasons,
      vote_average, vote_count, popularity, bayesian_score, original_language,
      poster_path, backdrop_path, genre_ids, genres, company_ids, network_ids,
      cast_ids, crew_ids, cast_names, director_names, credits, seasons,
      youtube_trailer_key, trending_rank, is_adult, is_hydrated,
      logo_path, last_air_date, last_episode_air_date, last_episode_name,
      last_episode_season, last_episode_number, updated_at
    ) VALUES (
      $1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,$12,$13,$14,$15,$16,$17,$18,$19,$20,$21,$22,$23,$24,$25,$26,$27,$28,$29,
      COALESCE($30, 999999), $31, $32, $33, $34, $35, $36, $37, $38, CURRENT_TIMESTAMP
    )
    ON CONFLICT (media_type, tmdb_id) DO UPDATE SET
      imdb_id = COALESCE(EXCLUDED.imdb_id, local_media_catalog.imdb_id),
      -- A partial record — a Letterboxd match, say — carries no vote data at
      -- all. Writing its zeros over a title that already had a rating wiped the
      -- scores of every film on a user's imported watchlist. Only a record that
      -- actually carries votes may replace the stored ones.
      title = CASE
        WHEN EXCLUDED.title NOT IN ('', 'Untitled') THEN EXCLUDED.title
        ELSE local_media_catalog.title
      END,
      original_title = CASE
        WHEN EXCLUDED.original_title NOT IN ('', 'Untitled') THEN EXCLUDED.original_title
        ELSE local_media_catalog.original_title
      END,
      overview = CASE WHEN EXCLUDED.overview != '' THEN EXCLUDED.overview ELSE local_media_catalog.overview END,
      release_date = CASE WHEN EXCLUDED.release_date != '' THEN EXCLUDED.release_date ELSE local_media_catalog.release_date END,
      release_year = COALESCE(EXCLUDED.release_year, local_media_catalog.release_year),
      status = CASE WHEN EXCLUDED.status IS NOT NULL THEN EXCLUDED.status ELSE local_media_catalog.status END,
      runtime = CASE WHEN EXCLUDED.runtime > 0 THEN EXCLUDED.runtime ELSE local_media_catalog.runtime END,
      number_of_seasons = CASE WHEN EXCLUDED.number_of_seasons > 0 THEN EXCLUDED.number_of_seasons ELSE local_media_catalog.number_of_seasons END,
      vote_average = CASE
        WHEN EXCLUDED.vote_count > 0 OR local_media_catalog.vote_count = 0
        THEN EXCLUDED.vote_average ELSE local_media_catalog.vote_average
      END,
      vote_count = CASE
        WHEN EXCLUDED.vote_count > 0 OR local_media_catalog.vote_count = 0
        THEN EXCLUDED.vote_count ELSE local_media_catalog.vote_count
      END,
      popularity = GREATEST(EXCLUDED.popularity, local_media_catalog.popularity),
      bayesian_score = CASE
        WHEN EXCLUDED.vote_count > 0 OR local_media_catalog.vote_count = 0
        THEN EXCLUDED.bayesian_score ELSE local_media_catalog.bayesian_score
      END,
      original_language = CASE
        WHEN EXCLUDED.original_language != '' THEN EXCLUDED.original_language
        ELSE local_media_catalog.original_language
      END,
      poster_path = COALESCE(EXCLUDED.poster_path, local_media_catalog.poster_path),
      backdrop_path = COALESCE(EXCLUDED.backdrop_path, local_media_catalog.backdrop_path),
      genre_ids = CASE WHEN array_length(EXCLUDED.genre_ids, 1) > 0 THEN EXCLUDED.genre_ids ELSE local_media_catalog.genre_ids END,
      genres = CASE WHEN jsonb_array_length(EXCLUDED.genres) > 0 THEN EXCLUDED.genres ELSE local_media_catalog.genres END,
      company_ids = CASE WHEN array_length(EXCLUDED.company_ids, 1) > 0 THEN EXCLUDED.company_ids ELSE local_media_catalog.company_ids END,
      network_ids = CASE WHEN array_length(EXCLUDED.network_ids, 1) > 0 THEN EXCLUDED.network_ids ELSE local_media_catalog.network_ids END,
      cast_ids = CASE WHEN array_length(EXCLUDED.cast_ids, 1) > 0 THEN EXCLUDED.cast_ids ELSE local_media_catalog.cast_ids END,
      crew_ids = CASE WHEN array_length(EXCLUDED.crew_ids, 1) > 0 THEN EXCLUDED.crew_ids ELSE local_media_catalog.crew_ids END,
      cast_names = CASE WHEN array_length(EXCLUDED.cast_names, 1) > 0 THEN EXCLUDED.cast_names ELSE local_media_catalog.cast_names END,
      director_names = CASE WHEN array_length(EXCLUDED.director_names, 1) > 0 THEN EXCLUDED.director_names ELSE local_media_catalog.director_names END,
      credits = CASE WHEN EXCLUDED.is_hydrated THEN EXCLUDED.credits ELSE local_media_catalog.credits END,
      seasons = CASE WHEN jsonb_array_length(EXCLUDED.seasons) > 0 THEN EXCLUDED.seasons ELSE local_media_catalog.seasons END,
      youtube_trailer_key = COALESCE(EXCLUDED.youtube_trailer_key, local_media_catalog.youtube_trailer_key),
      logo_path = COALESCE(EXCLUDED.logo_path, local_media_catalog.logo_path),
      last_air_date = COALESCE(EXCLUDED.last_air_date, local_media_catalog.last_air_date),
      last_episode_air_date = COALESCE(EXCLUDED.last_episode_air_date, local_media_catalog.last_episode_air_date),
      last_episode_name = COALESCE(EXCLUDED.last_episode_name, local_media_catalog.last_episode_name),
      last_episode_season = COALESCE(EXCLUDED.last_episode_season, local_media_catalog.last_episode_season),
      last_episode_number = COALESCE(EXCLUDED.last_episode_number, local_media_catalog.last_episode_number),
      trending_rank = COALESCE($30, local_media_catalog.trending_rank),
      is_hydrated = EXCLUDED.is_hydrated OR local_media_catalog.is_hydrated,
      updated_at = CURRENT_TIMESTAMP;`,
    [
      tmdbId, mediaType, imdbId, title, originalTitle, overview,
      releaseDate, releaseYear, status, runtime, numSeasons,
      voteAverage, voteCount, popularity, bayesian, origLang,
      posterPath, backdropPath, genreIds, JSON.stringify(genres), companyIds, networkIds,
      castIds, crewIds, castNames, directorNames,
      JSON.stringify({ cast: rawCast, crew: rawCrew }),
      JSON.stringify(seasons),
      youtubeKey,
      trendingRank,
      Boolean(rawData.adult),
      Boolean(rawData.credits || rawData.genres),
      pickLogoPath(rawData.images?.logos || rawData.logos),
      rawData.last_air_date || null,
      rawData.last_episode_to_air?.air_date || null,
      rawData.last_episode_to_air?.name || null,
      rawData.last_episode_to_air?.season_number ?? null,
      rawData.last_episode_to_air?.episode_number ?? null
    ]
  );
}

/**
 * One-time logo backfill for the titles the viewer is most likely to see.
 *
 * Every card, hero and title page draws its logo from `logo_path`, which the
 * hydrated payload carries. The catalogue was built before that column
 * existed, so the top titles are filled in here — 1,000 of them, by the same
 * popularity ordering the shelves use. On-demand hydration fills anything
 * opened later, and a title TMDB has no logo for is marked checked so the
 * 1,000 slots are not spent retrying it.
 *
 * Runs quietly in the background, a handful of requests at a time, and never
 * blocks a request. Safe to run again after a restart: checked rows are skipped.
 */
let logoBackfillState = { running: false, done: 0, total: 0 };
async function backfillTitleLogos({ limit = 1000, concurrency = 4 } = {}) {
  if (logoBackfillState.running) return logoBackfillState;
  logoBackfillState = { running: true, done: 0, total: 0 };

  try {
    const { rows: todo } = await pool.query(
      `SELECT media_type, tmdb_id
         FROM local_media_catalog
        WHERE logo_checked_at IS NULL AND is_adult = FALSE
          AND poster_path IS NOT NULL
        ORDER BY popularity DESC, vote_count DESC
        LIMIT $1`,
      [limit]
    );
    logoBackfillState.total = todo.length;

    for (let i = 0; i < todo.length; i += concurrency) {
      const chunk = todo.slice(i, i + concurrency);
      await Promise.all(chunk.map(async ({ media_type: mediaType, tmdb_id: tmdbId }) => {
        try {
          const { data } = await axios.get(`https://api.themoviedb.org/3/${mediaType}/${tmdbId}/images`, {
            params: { api_key: CONFIG.tmdbApiKey, include_image_language: 'en,null' },
            timeout: 7000
          });
          const logo = pickLogoPath(data.logos);
          await pool.query(
            `UPDATE local_media_catalog
                SET logo_path = COALESCE($3, logo_path), logo_checked_at = CURRENT_TIMESTAMP
              WHERE media_type = $1 AND tmdb_id = $2`,
            [mediaType, tmdbId, logo]
          );
        } catch (_) {
          // A timeout or 404 is not worth retrying this session; the row keeps
          // its old (null) logo and the card keeps its text name.
        }
      }));
      logoBackfillState.done += chunk.length;
      // Deliberately gentle: TMDB allows far more, but the TV must stay
      // responsive while this runs.
      await new Promise((resolve) => setTimeout(resolve, 120));
    }
    console.log(`[LOGOS] backfill finished (${logoBackfillState.done} titles checked)`);
  } catch (err) {
    console.warn('[LOGOS] backfill failed:', err.message);
  } finally {
    logoBackfillState.running = false;
  }
  return logoBackfillState;
}

/**
 * Fills in the last-aired episode for the series the shelves actually show.
 *
 * The column is new, so every row hydrated before it existed has no date; the
 * NEW label and the New Episodes row both need one. A single `/tv/{id}` call
 * also yields the logo, but the logo pass already runs — this one is limited
 * to television rows whose last-air dates are still unknown, most popular
 * first, so the followed shows and the shelves' series are covered quickly.
 */
let lastEpisodeBackfillState = { running: false, done: 0 };
async function backfillLastEpisodeFacts({ limit = 2000, concurrency = 4 } = {}) {
  if (lastEpisodeBackfillState.running) return lastEpisodeBackfillState;
  lastEpisodeBackfillState = { running: true, done: 0 };
  try {
    const { rows: todo } = await pool.query(
      `SELECT tmdb_id
         FROM local_media_catalog
        WHERE media_type = 'tv' AND is_adult = FALSE
          AND poster_path IS NOT NULL
          AND last_air_date IS NULL AND last_episode_air_date IS NULL
        ORDER BY popularity DESC, vote_count DESC
        LIMIT $1`,
      [limit]
    );
    for (let i = 0; i < todo.length; i += concurrency) {
      const chunk = todo.slice(i, i + concurrency);
      await Promise.all(chunk.map(async ({ tmdb_id: tmdbId }) => {
        try {
          const data = await fetchTmdbCached(`tv/${tmdbId}`);
          const last = data.last_episode_to_air || null;
          await pool.query(
            `UPDATE local_media_catalog
                SET last_air_date = COALESCE($2, last_air_date),
                    last_episode_air_date = COALESCE($3, last_episode_air_date),
                    last_episode_name = COALESCE($4, last_episode_name),
                    last_episode_season = COALESCE($5, last_episode_season),
                    last_episode_number = COALESCE($6, last_episode_number)
              WHERE media_type = 'tv' AND tmdb_id = $1`,
            [tmdbId, data.last_air_date || null, last?.air_date || null,
              last?.name || null, last?.season_number ?? null, last?.episode_number ?? null]
          );
        } catch (_) {}
      }));
      lastEpisodeBackfillState.done += chunk.length;
      await new Promise((resolve) => setTimeout(resolve, 100));
    }
    console.log(`[EPISODES] last-air backfill finished (${lastEpisodeBackfillState.done} series)`);
  } catch (err) {
    console.warn('[EPISODES] backfill failed:', err.message);
  } finally {
    lastEpisodeBackfillState.running = false;
  }
  return lastEpisodeBackfillState;
}

/**
 * Fills in the last-aired episode for a small set of followed series.
 *
 * The New Episodes row only needs this for series the profile actually
 * follows, so rather than asking TMDB about the whole catalogue this patches
 * the handful that matter and writes the answer back. A series with no recent
 * episode still gets its date stored, so the next load does not ask again.
 */
async function ensureLastEpisodeFacts(rows) {
  const missing = (rows || []).filter(
    (row) => !row.last_episode_air_date && row.media_type === 'tv'
  );
  if (!missing.length) return;
  await Promise.all(missing.slice(0, 24).map(async (row) => {
    try {
      const data = await fetchTmdbCached(`${row.media_type}/${row.tmdb_id}`);
      const last = data.last_episode_to_air || null;
      row.last_air_date = data.last_air_date || row.last_air_date || null;
      row.last_episode_air_date = last?.air_date || null;
      row.last_episode_name = last?.name || null;
      row.last_episode_season = last?.season_number ?? null;
      row.last_episode_number = last?.episode_number ?? null;
      await pool.query(
        `UPDATE local_media_catalog
            SET last_air_date = COALESCE($3, last_air_date),
                last_episode_air_date = COALESCE($4, last_episode_air_date),
                last_episode_name = COALESCE($5, last_episode_name),
                last_episode_season = COALESCE($6, last_episode_season),
                last_episode_number = COALESCE($7, last_episode_number)
          WHERE media_type = $1 AND tmdb_id = $2`,
        [row.media_type, row.tmdb_id, row.last_air_date, row.last_episode_air_date,
          row.last_episode_name, row.last_episode_season, row.last_episode_number]
      ).catch(() => {});
    } catch (_) {}
  }));
}

// Fast initial bootstrap seed of top blockbusters & trending so Discovery & Search work in <5 seconds on a brand-new DB
async function seedInitialPriorityCatalogIfEmpty() {
  await refreshWarehouseCounts();

  // The last hourly sync is persisted, so the panel does not report "never"
  // after a restart. If this feature has never recorded one (it was added after
  // the last sync), the audit log knows when that sync ran. A failure to read
  // either only costs the label.
  try {
    const { rows } = await pool.query(
      "SELECT value FROM system_settings WHERE key = 'warehouse_last_sync'"
    );
    if (rows[0]?.value?.at) {
      warehouseState.lastSyncAt = rows[0].value.at;
    } else {
      const audit = await pool.query(
        `SELECT created_at FROM audit_logs
          WHERE event_type = 'WAREHOUSE_HOURLY_SYNC'
          ORDER BY created_at DESC LIMIT 1`
      );
      if (audit.rows[0]?.created_at) {
        warehouseState.lastSyncAt = new Date(audit.rows[0].created_at).toISOString();
      }
    }
  } catch (_) {}

  // Started only once the schema is up: it writes rows the migration creates.
  // The saved speed (if an admin changed it last session) is applied first.
  await hydrator.loadPersistedGap();
  hydrator.start();
  if (warehouseState.hydratedCount >= 100) return;

  console.log('[WAREHOUSE] Seeding priority high-vote & trending titles for immediate local availability...');
  try {
    const seedEndpoints = [
      { path: 'trending/all/week', type: 'mixed', isTrending: true },
      { path: 'movie/now_playing', type: 'movie' },
      { path: 'discover/movie', params: { sort_by: 'vote_count.desc', 'vote_count.gte': 3000 }, type: 'movie' },
      { path: 'discover/tv', params: { sort_by: 'vote_count.desc', 'vote_count.gte': 1500 }, type: 'tv' }
    ];

    let trendIdx = 1;
    for (const ep of seedEndpoints) {
      for (let page = 1; page <= 2; page++) {
        try {
          const { data } = await axios.get(`https://api.themoviedb.org/3/${ep.path}`, {
            params: { ...(ep.params || {}), page, api_key: CONFIG.tmdbApiKey },
            timeout: 8000
          });
          for (const item of data.results || []) {
            const mType = ep.type === 'mixed' ? (item.media_type || (item.first_air_date ? 'tv' : 'movie')) : ep.type;
            if (mType !== 'movie' && mType !== 'tv') continue;
            const rank = ep.isTrending ? trendIdx++ : null;
            await upsertHydratedMediaRecord(mType, item, rank);
          }
        } catch (_) {}
      }
    }
    await refreshWarehouseCounts();
    console.log(`[WAREHOUSE] Priority seed complete (${warehouseState.totalCatalogCount} local titles ready).`);
  } catch (err) {
    console.warn('[WAREHOUSE SEED WARN]', err.message);
  }
}

// Downloads & streams TMDB's official Daily ID Export (.json.gz) into local_media_catalog
async function downloadAndIngestTmdbDailyExport(exportPrefix, mediaType) {
  const datesToTry = [0, 1, 2].map(daysAgo => {
    const d = new Date(Date.now() - daysAgo * 86400 * 1000);
    const mm = String(d.getUTCMonth() + 1).padStart(2, '0');
    const dd = String(d.getUTCDate()).padStart(2, '0');
    const yyyy = d.getUTCFullYear();
    return `${mm}_${dd}_${yyyy}`;
  });

  let streamResponse = null;
  let chosenDateStr = '';

  for (const dateStr of datesToTry) {
    const url = `http://files.tmdb.org/p/exports/${exportPrefix}_ids_${dateStr}.json.gz`;
    try {
      streamResponse = await axios({
        method: 'GET',
        url,
        responseType: 'stream',
        timeout: 20000
      });
      if (streamResponse.status === 200) {
        chosenDateStr = dateStr;
        break;
      }
    } catch (_) {
      streamResponse = null;
    }
  }

  if (!streamResponse) {
    throw new Error(`Could not download TMDB daily export for ${exportPrefix}`);
  }

  console.log(`[WAREHOUSE] Streaming TMDB Daily Export: ${exportPrefix}_ids_${chosenDateStr}.json.gz...`);
  warehouseState.currentPhase = `Ingesting ${mediaType.toUpperCase()} ID Export (${chosenDateStr})`;

  const gunzip = zlib.createGunzip();
  const rl = readline.createInterface({
    input: streamResponse.data.pipe(gunzip),
    crlfDelay: Infinity
  });

  // If the TMDB socket drops mid-download the pipeline emits 'error'. Without
  // explicit listeners that crashes the whole process (unhandled 'error' on a
  // Readable). Capture it, keep whatever was already ingested, and warn.
  let streamFailed = null;
  const failExportStream = (err) => {
    if (streamFailed) return;
    streamFailed = err;
    try { streamResponse.data.destroy(); } catch (_) {}
  };
  streamResponse.data.on('error', failExportStream);
  gunzip.on('error', failExportStream);
  rl.on('error', failExportStream);

  let batchIds = [];
  let batchTitles = [];
  let batchPops = [];
  let batchAdults = [];
  let ingestedCount = 0;

  const flushStubBatch = async () => {
    if (!batchIds.length) return;
    await pool.query(
      `INSERT INTO local_media_catalog (tmdb_id, media_type, title, original_title, popularity, is_adult, is_hydrated)
       SELECT
         unnest($1::int[]),
         $2::text,
         unnest($3::text[]),
         unnest($3::text[]),
         unnest($4::real[]),
         unnest($5::bool[]),
         FALSE
       ON CONFLICT (media_type, tmdb_id) DO UPDATE SET
         popularity = GREATEST(local_media_catalog.popularity, EXCLUDED.popularity);`,
      [batchIds, mediaType, batchTitles, batchPops, batchAdults]
    );
    ingestedCount += batchIds.length;
    batchIds = [];
    batchTitles = [];
    batchPops = [];
    batchAdults = [];
  };

  try {
    for await (const line of rl) {
      if (warehouseState.cancelRequested) break;
      if (!line || !line.trim()) continue;
      try {
        const obj = JSON.parse(line);
        if (!obj.id || obj.adult) continue;
        batchIds.push(parseInt(obj.id, 10));
        batchTitles.push(String(obj.original_title || obj.original_name || 'Untitled').slice(0, 300));
        batchPops.push(parseFloat(obj.popularity) || 0);
        batchAdults.push(Boolean(obj.adult));

        if (batchIds.length >= 2500) {
          await flushStubBatch();
          warehouseState.currentPhase = `Ingesting ${mediaType.toUpperCase()} IDs (${ingestedCount.toLocaleString()} loaded)`;
        }
      } catch (_) {}
    }
  } catch (err) {
    // Socket died mid-stream (see guard above): keep the partial ingest.
    failExportStream(err);
  }

  await flushStubBatch();
  try { rl.close(); } catch (_) {}
  await refreshWarehouseCounts();
  if (streamFailed) {
    console.warn(`[WAREHOUSE] Export stream for ${exportPrefix} cut off early: ${streamFailed.message} — ${ingestedCount.toLocaleString()} IDs ingested before failure.`);
  } else {
    console.log(`[WAREHOUSE] Finished ingesting ${ingestedCount.toLocaleString()} ${mediaType} IDs from daily export.`);
  }
  return ingestedCount;
}

// Background Throttled Hydration Worker with Live Terminal & UI ETA Progress
async function runWarehouseHydrationWorker({ downloadExportsFirst = false } = {}) {
  if (warehouseState.isRunning) return;
  warehouseState.isRunning = true;
  warehouseState.isPaused = false;
  warehouseState.cancelRequested = false;
  warehouseState.startedAtMs = Date.now();
  warehouseState.sessionProcessed = 0;

  try {
    if (downloadExportsFirst) {
      warehouseState.mode = 'export_download';
      await downloadAndIngestTmdbDailyExport('movie', 'movie').catch(e => console.warn('[EXPORT WARN]', e.message));
      if (!warehouseState.cancelRequested) {
        await downloadAndIngestTmdbDailyExport('tv_series', 'tv').catch(e => console.warn('[EXPORT WARN]', e.message));
      }
    }

    await refreshWarehouseCounts();
    warehouseState.mode = 'hydrating';
    warehouseState.sessionTarget = warehouseState.unhydratedCount;
    warehouseState.startedAtMs = Date.now();

    let lastLogTime = 0;
    let lastHydrationWarn = 0;
    // Rolling (ms, processedCount) samples for the live speed/ETA estimate.
    const rateWindow = [];

    while (!warehouseState.cancelRequested) {
      if (warehouseState.isPaused) {
        warehouseState.currentPhase = 'Paused by Administrator';
        await new Promise(r => setTimeout(r, 1500));
        continue;
      }

      const { rows: todo } = await pool.query(
        `SELECT tmdb_id, media_type
         FROM local_media_catalog
         WHERE is_hydrated = FALSE
         ORDER BY popularity DESC, vote_count DESC
         LIMIT $1`,
        [warehouseState.concurrency * 5]
      );

      if (!todo.length) {
        warehouseState.currentPhase = 'All 100% of Local Warehouse Records Hydrated';
        warehouseState.etaSeconds = 0;
        warehouseState.etaFormatted = 'Complete';
        break;
      }

      for (let i = 0; i < todo.length; i += warehouseState.concurrency) {
        if (warehouseState.cancelRequested || warehouseState.isPaused) break;
        const chunk = todo.slice(i, i + warehouseState.concurrency);

        let chunkDone = 0;
        await Promise.all(chunk.map(async (item) => {
          try {
            const { data } = await axios.get(`https://api.themoviedb.org/3/${item.media_type}/${item.tmdb_id}`, {
              params: {
                api_key: CONFIG.tmdbApiKey,
                append_to_response: 'credits,videos,external_ids,images'
              },
              timeout: 7000
            });
            await upsertHydratedMediaRecord(item.media_type, data);
            chunkDone++;
          } catch (err) {
            if (err.response?.status === 404) {
              // Title no longer exists on TMDB; drop the stub.
              await pool.query(
                'DELETE FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2',
                [item.media_type, item.tmdb_id]
              ).catch(() => {});
              chunkDone++;
            } else {
              // Transient error (timeout, 429, 5xx, network, shutdown abort).
              // Leave the row unhydrated so a later pass retries it instead of
              // silently marking it complete with empty metadata.
              const now = Date.now();
              if (now - lastHydrationWarn > 60000) {
                lastHydrationWarn = now;
                console.warn(`[WAREHOUSE] hydration retry pending: ${err.message}`);
              }
            }
          }
        }));

        warehouseState.sessionProcessed += chunkDone;
        warehouseState.hydratedCount += chunkDone;
        warehouseState.unhydratedCount = Math.max(0, warehouseState.unhydratedCount - chunkDone);
        warehouseState.percentage = warehouseState.totalCatalogCount > 0
          ? Number(((warehouseState.hydratedCount / warehouseState.totalCatalogCount) * 100).toFixed(2))
          : 0;

        // Speed/ETA are measured over a rolling window (30s max, 4s min span)
        // instead of a cumulative session average, so mid-run concurrency or
        // batch-delay changes move the number immediately instead of being
        // diluted by everything processed earlier in the session.
        const nowMs = Date.now();
        rateWindow.push({ ms: nowMs, processed: warehouseState.sessionProcessed });
        while (rateWindow.length > 1 && nowMs - rateWindow[0].ms > 30000) rateWindow.shift();

        let liveItemsPerSec = null;
        if (rateWindow.length > 1) {
          const firstSample = rateWindow[0];
          const windowSec = (nowMs - firstSample.ms) / 1000;
          const windowDone = warehouseState.sessionProcessed - firstSample.processed;
          if (windowSec >= 4) liveItemsPerSec = windowDone / windowSec;
        }
        if (liveItemsPerSec == null) {
          const elapsedSec = Math.max(1, (nowMs - warehouseState.startedAtMs) / 1000);
          liveItemsPerSec = warehouseState.sessionProcessed / elapsedSec;
        }

        warehouseState.itemsPerSec = Number(liveItemsPerSec.toFixed(1));
        warehouseState.etaSeconds = liveItemsPerSec > 0
          ? Math.round(warehouseState.unhydratedCount / liveItemsPerSec)
          : null;
        warehouseState.etaFormatted = formatEtaDuration(warehouseState.etaSeconds);
        warehouseState.currentPhase = `Hydrating Metadata (${warehouseState.hydratedCount.toLocaleString()} / ${warehouseState.totalCatalogCount.toLocaleString()})`;

        if (Date.now() - lastLogTime > 15000) {
          lastLogTime = Date.now();
          const filledBars = Math.round((warehouseState.percentage / 100) * 20);
          const barStr = '█'.repeat(Math.max(0, filledBars)) + '░'.repeat(Math.max(0, 20 - filledBars));
          console.log(`[WAREHOUSE SYNC] [${barStr}] ${warehouseState.percentage}% | ${warehouseState.itemsPerSec} items/s | ETA: ${warehouseState.etaFormatted}`);
        }

        // Back off harder when a whole chunk failed, so a TMDB outage does not
        // turn into a hot retry loop.
        await new Promise(r => setTimeout(r, chunkDone === 0 ? 5000 : warehouseState.batchDelayMs));
      }
    }
  } catch (err) {
    console.error('[WAREHOUSE WORKER ERROR]', err.message);
    warehouseState.currentPhase = `Error: ${err.message}`;
  } finally {
    warehouseState.isRunning = false;
    warehouseState.mode = 'idle';
    warehouseState.lastSyncAt = new Date().toISOString();
    await refreshWarehouseCounts();
  }
}

// Hourly Incremental Sync (Updates Trending Ranks, Votes, Ratings & Recent Changes)
async function runHourlyIncrementalSync() {
  if (warehouseState.isRunning) return { skipped: true, reason: 'Bulk worker already active' };
  warehouseState.isRunning = true;
  warehouseState.mode = 'incremental';
  warehouseState.currentPhase = 'Running Hourly Incremental Sync (Trending & Changelogs)';

  let updatedCount = 0;
  let refreshQueued = 0;
  try {
    await pool.query('UPDATE local_media_catalog SET trending_rank = 999999 WHERE trending_rank < 999999');

    let rank = 1;
    for (let page = 1; page <= 3; page++) {
      const { data } = await axios.get('https://api.themoviedb.org/3/trending/all/week', {
        params: { api_key: CONFIG.tmdbApiKey, page },
        timeout: 8000
      });
      for (const item of data.results || []) {
        const mType = item.media_type || (item.first_air_date ? 'tv' : 'movie');
        if (mType !== 'movie' && mType !== 'tv') continue;
        await upsertHydratedMediaRecord(mType, item, rank++);
        updatedCount++;
      }
    }

    // Pull Now Playing & Popular pages to refresh active theatrical vote counts
    const refreshFeeds = [
      { path: 'movie/now_playing', type: 'movie' },
      { path: 'movie/popular', type: 'movie' },
      { path: 'tv/popular', type: 'tv' }
    ];
    for (const feed of refreshFeeds) {
      const { data } = await axios.get(`https://api.themoviedb.org/3/${feed.path}`, {
        params: { api_key: CONFIG.tmdbApiKey, page: 1 },
        timeout: 8000
      }).catch(() => ({ data: { results: [] } }));
      for (const item of data.results || []) {
        await upsertHydratedMediaRecord(feed.type, item, null);
        updatedCount++;
      }
    }

    // Check TMDB recent change IDs and mark up to 120 already-hydrated records for refresh
    const { data: changeData } = await axios.get('https://api.themoviedb.org/3/movie/changes', {
      params: { api_key: CONFIG.tmdbApiKey, page: 1 },
      timeout: 8000
    }).catch(() => ({ data: { results: [] } }));

    const changedIds = (changeData.results || []).filter(c => !c.adult && c.id).slice(0, 60).map(c => parseInt(c.id, 10));
    if (changedIds.length) {
      const updated = await pool.query(
        `UPDATE local_media_catalog
         SET is_hydrated = FALSE
         WHERE media_type = 'movie' AND tmdb_id = ANY($1::int[]) AND vote_count > 50`,
        [changedIds]
      );
      refreshQueued = updated.rowCount || 0;
    }

    warehouseState.lastSyncAt = new Date().toISOString();
    warehouseState.nextHourlySyncAt = new Date(Date.now() + 3600 * 1000).toISOString();
    // The panel says "last sync: never" after every restart otherwise, because
    // this lived only in memory.
    await pool.query(
      `INSERT INTO system_settings (key, value) VALUES ('warehouse_last_sync', $1)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value`,
      [JSON.stringify({ at: warehouseState.lastSyncAt })]
    ).catch(() => {});
    warehouseState.currentPhase = `Hourly Incremental Sync Complete (${updatedCount} refreshed)`;
    await refreshWarehouseCounts();
    return { success: true, updatedCount };
  } catch (err) {
    warehouseState.currentPhase = `Incremental Sync Warning: ${err.message}`;
    return { success: false, error: err.message };
  } finally {
    warehouseState.isRunning = false;
    warehouseState.mode = 'idle';
    // A changed title is marked unhydrated above; without this it would sit
    // that way until someone pressed Resume, so "core metadata hydrated" would
    // drift below 100 % after every hourly run.
    if (refreshQueued > 0) {
      setImmediate(() => {
        runWarehouseHydrationWorker({ downloadExportsFirst: false })
          .catch((err) => console.error('[WAREHOUSE] refresh of changed titles failed:', err.message));
      });
    }
  }
}

// ============================================================================
// AUTOMATED POST-DOWNLOAD REMUX ENGINE (2s NON-BLOCKING FFPROBE + FFMPEG MP4)
// ============================================================================
const activeRemuxJobs = new Map(); // infoHash -> { status, progressPct, inputPath, outputPath, details, videoCodec, audioCodec }
const BROWSER_NATIVE_VIDEO_CODECS = new Set(['h264', 'avc1', 'vp8', 'vp9', 'av1']);
const BROWSER_NATIVE_AUDIO_CODECS = new Set(['aac', 'mp3', 'opus', 'vorbis']);
const BROWSER_UNSUPPORTED_AUDIO_CODECS = new Set(['ac3', 'eac3', 'dts', 'dca', 'truehd', 'mlp', 'pcm_s16le', 'pcm_s24le', 'flac']);

// Strict 2-second non-blocking ffprobe wrapper (Never hangs on PGS subtitles or broken MKV cues!)
function probeFileFast(filePath, timeoutMs = 2000) {
  return new Promise((resolve) => {
    if (!filePath || !fs.existsSync(filePath)) {
      return resolve(null);
    }
    let stdout = '';
    let finished = false;

    const proc = spawn('ffprobe', [
      '-v', 'quiet',
      '-analyzeduration', '2000000',
      '-probesize', '2000000',
      '-print_format', 'json',
      '-show_format',
      '-show_streams',
      '-show_chapters',
      filePath
    ], { stdio: ['ignore', 'pipe', 'ignore'] });

    const timer = setTimeout(() => {
      if (!finished) {
        finished = true;
        try { proc.kill('SIGKILL'); } catch (_) {}
        resolve({ timedOut: true, streams: [], chapters: [], format: {} });
      }
    }, timeoutMs);

    proc.stdout.on('data', (chunk) => {
      stdout += chunk.toString();
    });

    proc.on('close', () => {
      if (finished) return;
      finished = true;
      clearTimeout(timer);
      try {
        const parsed = JSON.parse(stdout || '{}');
        resolve({ timedOut: false, ...parsed });
      } catch (_) {
        resolve({ timedOut: false, streams: [], chapters: [], format: {} });
      }
    });

    proc.on('error', () => {
      if (finished) return;
      finished = true;
      clearTimeout(timer);
      resolve(null);
    });
  });
}

const downloadProbe = createDownloadProbe({ probeFileFast });

// A .mh-ready.mp4 file on disk is not proof that the remux finished: if the
// process is killed mid-encode the file is left truncated but still megabytes
// large. Compare durations so a half-written output is never advertised as
// ready (and never served to a player).
async function isRemuxOutputComplete(inputPath, outputPath) {
  try {
    if (!inputPath || !outputPath) return false;
    if (!fs.existsSync(outputPath)) return false;
    if (fs.statSync(outputPath).size < 1024 * 1024) return false;

    const [inProbe, outProbe] = await Promise.all([
      probeFileFast(inputPath, 10000),
      probeFileFast(outputPath, 10000)
    ]);
    const inDuration = parseFloat(inProbe?.format?.duration || 0);
    const outDuration = parseFloat(outProbe?.format?.duration || 0);
    if (!inDuration || !outDuration) return false;
    // Allow a few seconds of container/rounding drift, nothing more.
    return outDuration >= inDuration - 5;
  } catch (_) {
    return false;
  }
}

async function evaluateAndTriggerPostDownloadRemux(infoHash, torrentName = '') {
  const cleanHash = String(infoHash || '').toLowerCase();
  if (!cleanHash || activeRemuxJobs.has(cleanHash)) return;

  try {
    const dbCheck = await pool.query('SELECT * FROM remux_jobs WHERE info_hash = $1', [cleanHash]);
    if (dbCheck.rows.length) {
      const dbJob = dbCheck.rows[0];

      if (dbJob.status === 'compatible') {
        activeRemuxJobs.set(cleanHash, {
          status: dbJob.status,
          progressPct: 100,
          inputPath: dbJob.input_path,
          outputPath: dbJob.output_path,
          videoCodec: dbJob.video_codec,
          audioCodec: dbJob.audio_codec,
          details: dbJob.details
        });
        return;
      }

      if (dbJob.status === 'ready' && await isRemuxOutputComplete(dbJob.input_path, dbJob.output_path)) {
        activeRemuxJobs.set(cleanHash, {
          status: dbJob.status,
          progressPct: 100,
          inputPath: dbJob.input_path,
          outputPath: dbJob.output_path,
          videoCodec: dbJob.video_codec,
          audioCodec: dbJob.audio_codec,
          details: dbJob.details
        });
        return;
      }

      if (dbJob.status === 'ready') {
        // The row says ready but the file is missing or shorter than the source
        // (the old code trusted any file larger than 1 MB). Re-remux it.
        await pool.query(
          `UPDATE remux_jobs
              SET status = 'failed', details = 'Output incomplete; re-remuxing from source', updated_at = CURRENT_TIMESTAMP
            WHERE info_hash = $1`,
          [cleanHash]
        );
        console.warn(`[AUTO-REMUX] "${dbJob.torrent_name || cleanHash}" output is incomplete; re-remuxing from source.`);
      }
    }

    const localTarget = await resolveLocalQbitTargets(cleanHash, null, null, true);
    if (!localTarget || !localTarget.rawVideoPath || !fs.existsSync(localTarget.rawVideoPath)) return;

    const inputPath = localTarget.rawVideoPath;
    if (inputPath.endsWith('.mh-ready.mp4')) {
      activeRemuxJobs.set(cleanHash, { status: 'compatible', progressPct: 100, inputPath, outputPath: inputPath, details: 'Browser-Native MP4' });
      return;
    }

    activeRemuxJobs.set(cleanHash, {
      status: 'inspecting',
      progressPct: 0,
      inputPath,
      outputPath: null,
      details: 'Inspecting streams & codecs...'
    });

    const probe = await probeFileFast(inputPath, 2200);
    const streams = probe?.streams || [];
    const videoStream = streams.find(s => s.codec_type === 'video') || {};
    const audioStream = streams.find(s => s.codec_type === 'audio') || {};
    const hasPgsSubtitles = streams.some(s => s.codec_name === 'hdmv_pgs_subtitle' || s.codec_name === 'dvd_subtitle');

    const vCodec = String(videoStream.codec_name || 'unknown').toLowerCase();
    const aCodec = String(audioStream.codec_name || 'unknown').toLowerCase();
    const pixFmt = String(videoStream.pix_fmt || '').toLowerCase();
    const ext = path.extname(inputPath).toLowerCase();
    const totalDurationSec = parseFloat(probe?.format?.duration || videoStream?.tags?.DURATION || 0) || 5400;

    const isVideoCompatible = BROWSER_NATIVE_VIDEO_CODECS.has(vCodec) && !pixFmt.includes('10le');
    const isAudioCompatible = !audioStream.codec_name || BROWSER_NATIVE_AUDIO_CODECS.has(aCodec);
    const isContainerCompatible = ext === '.mp4' && !hasPgsSubtitles && !probe?.timedOut;

    if (isVideoCompatible && isAudioCompatible && isContainerCompatible) {
      const jobState = {
        status: 'compatible',
        progressPct: 100,
        inputPath,
        outputPath: inputPath,
        videoCodec: vCodec,
        audioCodec: aCodec,
        details: 'Direct Play Compatible'
      };
      activeRemuxJobs.set(cleanHash, jobState);
      await pool.query(
        `INSERT INTO remux_jobs (info_hash, torrent_name, status, progress_pct, input_path, output_path, video_codec, audio_codec, details)
         VALUES ($1,$2,'compatible',100,$3,$3,$4,$5,$6)
         ON CONFLICT (info_hash) DO UPDATE SET status = 'compatible', progress_pct = 100, updated_at = CURRENT_TIMESTAMP`,
        [cleanHash, torrentName, inputPath, vCodec, aCodec, jobState.details]
      );
      return;
    }

    // Needs Automated Remux / Transcode to Browser-Safe .mh-ready.mp4
    const outputDir = path.dirname(inputPath);
    const baseName = path.basename(inputPath, path.extname(inputPath));
    const outputPath = path.join(outputDir, `${baseName}.mh-ready.mp4`);

    if (await isRemuxOutputComplete(inputPath, outputPath)) {
      const readyState = {
        status: 'ready',
        progressPct: 100,
        inputPath,
        outputPath,
        videoCodec: 'h264',
        audioCodec: 'aac',
        details: 'Remuxed & Optimised (MP4)'
      };
      activeRemuxJobs.set(cleanHash, readyState);
      await pool.query(
        `UPDATE remux_jobs
            SET status = 'ready', progress_pct = 100, details = 'Remuxed & Optimised (MP4)', updated_at = CURRENT_TIMESTAMP
          WHERE info_hash = $1`,
        [cleanHash]
      );
      return;
    }

    // A previous attempt left a truncated file behind. Remove it so the encoder
    // can start clean instead of the UI claiming a finished download.
    if (fs.existsSync(outputPath)) {
      console.warn(`[AUTO-REMUX] Discarding incomplete ${path.basename(outputPath)}; re-encoding from source.`);
      try { fs.unlinkSync(outputPath); } catch (_) {}
    }

    const modeDesc = isVideoCompatible
      ? `Remuxing Container & ${aCodec.toUpperCase()} Audio -> AAC`
      : `Converting ${vCodec.toUpperCase()} Video & ${aCodec.toUpperCase()} Audio -> H.264/AAC MP4`;

    console.log(`[AUTO-REMUX] Starting for "${torrentName || path.basename(inputPath)}" (${modeDesc})...`);

    activeRemuxJobs.set(cleanHash, {
      status: 'remuxing',
      progressPct: 1,
      inputPath,
      outputPath,
      videoCodec: vCodec,
      audioCodec: aCodec,
      details: modeDesc
    });

    await pool.query(
      `INSERT INTO remux_jobs (info_hash, torrent_name, status, progress_pct, input_path, output_path, video_codec, audio_codec, details)
       VALUES ($1,$2,'remuxing',1,$3,$4,$5,$6,$7)
       ON CONFLICT (info_hash) DO UPDATE SET status = 'remuxing', progress_pct = 1, updated_at = CURRENT_TIMESTAMP`,
      [cleanHash, torrentName, inputPath, outputPath, vCodec, aCodec, modeDesc]
    );

    // Decode on the GPU as well as encode on it. Without -hwaccel the HEVC/H.264
    // decode runs on the CPU, which is what pinned every core during remuxes.
    // If VAAPI cannot decode the source (e.g. AV1 on this iGPU), fall back once
    // to software decode + VAAPI encode.
    const buildArgs = (useHwDecode) => [
      '-y',
      ...(useHwDecode
        ? ['-hwaccel', 'vaapi', '-hwaccel_device', '/dev/dri/renderD128', '-hwaccel_output_format', 'vaapi']
        : ['-vaapi_device', '/dev/dri/renderD128']),
      '-i', inputPath,
      '-map', '0:v:0',
      '-map', '0:a:0?',
      '-sn',
      ...(isVideoCompatible
        ? ['-c:v', 'copy']
        : (useHwDecode
          ? ['-c:v', 'h264_vaapi', '-qp', '24']
          : ['-vf', 'format=nv12,hwupload', '-c:v', 'h264_vaapi', '-qp', '24'])),
      ...(isAudioCompatible
        ? ['-c:a', 'copy']
        : ['-c:a', 'aac', '-b:a', '192k', '-ac', '2']),
      '-movflags', '+faststart',
      '-progress', 'pipe:1',
      '-nostats',
      outputPath
    ];

    const runRemux = (useHwDecode) => {
      const ffProc = spawn('ffmpeg', buildArgs(useHwDecode), { stdio: ['ignore', 'pipe', 'ignore'] });

      ffProc.stdout.on('data', (chunk) => {
        const text = chunk.toString();
        const timeMatch = text.match(/out_time_ms=(\d+)/);
        if (timeMatch && totalDurationSec > 0) {
          const outSec = parseInt(timeMatch[1], 10) / 1000000;
          const pct = Math.min(99, Math.max(1, Math.round((outSec / totalDurationSec) * 100)));
          const curJob = activeRemuxJobs.get(cleanHash);
          if (curJob) {
            curJob.progressPct = pct;
            activeRemuxJobs.set(cleanHash, curJob);
          }
        }
      });

      ffProc.on('close', async (code) => {
        if (code === 0 && fs.existsSync(outputPath)) {
          console.log(`[AUTO-REMUX] Complete: ${outputPath}`);
          const doneState = {
            status: 'ready',
            progressPct: 100,
            inputPath,
            outputPath,
            videoCodec: 'h264',
            audioCodec: 'aac',
            details: 'Remuxed & Ready on Disk'
          };
          activeRemuxJobs.set(cleanHash, doneState);
          await pool.query(
            `UPDATE remux_jobs SET status = 'ready', progress_pct = 100, details = $1, updated_at = CURRENT_TIMESTAMP WHERE info_hash = $2`,
            [doneState.details, cleanHash]
          ).catch(() => {});
          // The remux has just been proven complete, so the original can be
          // reclaimed — unless a TV happens to be streaming it right now.
          retireOriginalAfterRemux(inputPath, outputPath);
        } else if (useHwDecode && !isVideoCompatible) {
          console.warn(`[AUTO-REMUX] VAAPI decode failed (code ${code}); retrying with software decode.`);
          runRemux(false);
        } else {
          console.warn(`[AUTO-REMUX] Failed (code ${code}) for ${inputPath}, falling back to live transcode bridge.`);
          activeRemuxJobs.set(cleanHash, {
            status: 'failed',
            progressPct: 0,
            inputPath,
            outputPath: null,
            videoCodec: vCodec,
            audioCodec: aCodec,
            details: 'Using Live Transcode Bridge'
          });
        }
      });
    };

    runRemux(!isVideoCompatible);
  } catch (err) {
    console.warn('[AUTO-REMUX ERROR]', err.message);
  }
}

async function resolveCanonicalIds(type, tmdbId) {
  try {
    const localCheck = await pool.query(
      'SELECT imdb_id FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2 AND imdb_id IS NOT NULL LIMIT 1',
      [type, parseInt(tmdbId, 10)]
    );
    if (localCheck.rows.length && localCheck.rows[0].imdb_id) {
      return { tmdbId: parseInt(tmdbId, 10), imdbId: localCheck.rows[0].imdb_id };
    }
  } catch (_) {}

  const endpoint = type === 'tv'
    ? `https://api.themoviedb.org/3/tv/${tmdbId}/external_ids`
    : `https://api.themoviedb.org/3/movie/${tmdbId}/external_ids`;
  const { data } = await axios.get(endpoint, {
    params: { api_key: CONFIG.tmdbApiKey },
    timeout: 5000
  });
  return {
    tmdbId: parseInt(tmdbId, 10),
    imdbId: data?.imdb_id || null
  };
}

async function queryLocalStreams({ imdbId, tmdbId, type, season, episode, includeDormant }) {
  const activeClause = includeDormant ? '' : 'AND seeders > 0';

  if (type === 'tv' && season) {
    const sql = `
      SELECT *
      FROM torrent_streams
      WHERE (imdb_id = $1 OR (tmdb_id = $2 AND media_type = 'tv' AND imdb_id IS NULL))
        AND (
          (season_number = $3 AND episode_number = $4)
          OR (season_number = $3 AND is_season_pack = TRUE)
          OR (season_number IS NULL AND episode_number = $4)
          OR (season_number IS NULL AND is_season_pack = TRUE)
        )
        -- A pack whose real file list has been seen is offered for an episode
        -- only when it provably contains it. NULL episode_numbers = not yet
        -- inspected -> offer (unchanged); no episode requested -> no filter.
        AND ($4 IS NULL OR episode_numbers IS NULL OR $4 = ANY(episode_numbers))
        ${activeClause}
      ORDER BY seeders DESC
      LIMIT 5000;
    `;
    const { rows } = await pool.query(sql, [
      imdbId,
      tmdbId,
      parseInt(season, 10),
      episode ? parseInt(episode, 10) : null
    ]);
    return rows;
  }

  const sql = `
    SELECT *
    FROM torrent_streams
    WHERE (imdb_id = $1 OR (tmdb_id = $2 AND media_type = $3 AND imdb_id IS NULL))
      ${activeClause}
    ORDER BY seeders DESC
    LIMIT 5000;
  `;
  const { rows } = await pool.query(sql, [imdbId, tmdbId, type]);
  return rows;
}

// --- SESSION & RBAC MIDDLEWARE ---
const SESSION_COOKIE = 'mh_session';
const SESSION_DURATION_MS = 30 * 24 * 60 * 60 * 1000;

async function getUserFromRequest(req) {
  const token = req.cookies[SESSION_COOKIE];
  if (!token) return null;

  const { rows } = await pool.query(
    `SELECT u.id, u.username, u.is_admin, u.created_at, u.discord_username, u.discord_user_id,
            u.letterboxd_url, u.max_streams, u.can_delete_permanent, u.sub_prefs, s.active_profile_id
     FROM user_sessions s
     JOIN users u ON u.id = s.user_id
     WHERE s.token = $1 AND s.expires_at > CURRENT_TIMESTAMP`,
    [token]
  );

  if (!rows.length) return null;
  const r = rows[0];
  const isMaster = r.username.toLowerCase() === CONFIG.masterAdminUsername.toLowerCase();

  let profileId = r.active_profile_id;
  if (!profileId) {
    const profRes = await pool.query(
      'SELECT id FROM user_profiles WHERE user_id = $1 ORDER BY is_default DESC, id ASC LIMIT 1',
      [r.id]
    );
    profileId = profRes.rows[0]?.id || 0;
  }

  return {
    id: r.id,
    username: r.username,
    isAdmin: isMaster ? true : r.is_admin,
    isMasterAdmin: isMaster,
    discordUsername: r.discord_username || '',
    discordUserId: r.discord_user_id || '',
    letterboxdUrl: r.letterboxd_url || '',
    maxStreams: isMaster ? 99 : (r.max_streams || 3),
    canDeletePermanent: isMaster ? true : Boolean(r.can_delete_permanent),
    subPrefs: {
      fontSize: '22px',
      color: '#ffffff',
      bgOpacity: '0.75',
      bgColor: '#000000',
      weight: 'semibold',
      edge: 'shadow',
      position: 'normal',
      font: 'sans',
      defaultOn: 'auto',
      maxLines: '2',
      ...(r.sub_prefs || {})
    },
    activeProfileId: profileId,
    createdAt: r.created_at
  };
}

async function requireAuth(req, res, next) {
  try {
    const user = await getUserFromRequest(req);
    if (!user) {
      res.clearCookie(SESSION_COOKIE);
      return res.status(401).json({ error: 'Authentication required' });
    }
    req.user = user;
    next();
  } catch (err) {
    res.status(500).json({ error: 'Internal authentication error' });
  }
}

async function requireAdmin(req, res, next) {
  try {
    const user = await getUserFromRequest(req);
    if (!user) {
      res.clearCookie(SESSION_COOKIE);
      return res.status(401).json({ error: 'Authentication required' });
    }
    if (!user.isAdmin) {
      return res.status(403).json({ error: 'Administrator privileges required' });
    }
    req.user = user;
    next();
  } catch (err) {
    res.status(500).json({ error: 'Internal authentication error' });
  }
}

async function requireAuthOrShare(req, res, next) {
  try {
    const user = await getUserFromRequest(req);
    if (user) {
      req.user = user;
      return next();
    }
    const shareToken = req.query.share || req.headers['x-share-token'];
    if (shareToken) {
      const { rows } = await pool.query(
        'SELECT * FROM share_links WHERE token = $1 AND expires_at > CURRENT_TIMESTAMP',
        [String(shareToken)]
      );
      if (rows.length) {
        req.shareLink = rows[0];
        req.user = { id: 0, username: 'Guest', isAdmin: false, maxStreams: 2, activeProfileId: 0 };
        return next();
      }
    }
    return res.status(401).json({ error: 'Authentication or valid share token required' });
  } catch (err) {
    res.status(500).json({ error: 'Internal authentication error' });
  }
}

// --- SERVER-SIDE HTML PAGE GUARDS ---
app.get('/admin.html', async (req, res, next) => {
  try {
    const user = await getUserFromRequest(req);
    if (!user || !user.isAdmin) return res.redirect('/');
    next();
  } catch (_) {
    return res.redirect('/');
  }
});

app.get(['/account.html', '/search.html'], async (req, res, next) => {
  try {
    const user = await getUserFromRequest(req);
    if (!user) return res.redirect('/');
    next();
  } catch (_) {
    return res.redirect('/');
  }
});

// The visual questionnaire is a private planning surface. Keep the archive and
// every generated questionnaire behind the same hub login as the rest of the
// account pages; the answers API is scoped to the signed-in user.
app.get(['/questions.html', '/questions', '/questions/'], async (req, res, next) => {
  try {
    const user = await getUserFromRequest(req);
    if (!user) return res.redirect(`/?next=${encodeURIComponent(req.originalUrl)}`);
    next();
  } catch (_) {
    return res.redirect('/');
  }
});

app.get('/watch.html', async (req, res, next) => {
  try {
    const user = await getUserFromRequest(req);
    if (user || req.query.share) return next();
    // Keep the link so the login screen can send them straight back (e.g. into a watch party)
    return res.redirect(`/?next=${encodeURIComponent(req.originalUrl)}`);
  } catch (_) {
    return res.redirect('/');
  }
});

// Discord Embedded Activity bootstrap (authorises inside the iframe, then joins
// the same watch-party engine the web app uses).
app.get('/discord/activity', (_req, res) => {
  res.sendFile(path.join(__dirname, 'public', 'discord', 'activity.html'));
});

// Inject a cross-device bridge capability flag into the HTML shells. This server
// (staging) owns the /api/tv/remote/* routes; production runs the previous build
// and therefore never advertises the flag, so the V2 web layer stays inert there
// with zero extra requests and zero console noise.
const BRIDGE_HTML_ROUTES = new Set(['/', '/index.html', '/search.html', '/watch.html', '/account.html', '/admin.html']);
app.use((req, res, next) => {
  if (req.method !== 'GET') return next();
  const routePath = req.path;
  if (!BRIDGE_HTML_ROUTES.has(routePath)) return next();
  const fileName = routePath === '/' ? 'index.html' : routePath.slice(1);
  const filePath = path.join(__dirname, 'public', fileName);
  fs.readFile(filePath, 'utf8', (err, html) => {
    if (err) return next();
    const injected = html.includes('</head>')
      ? html.replace('</head>', '<script>window.__MH_TV_BRIDGE__=true;</script>\n</head>')
      : html;
    res.type('html').send(injected);
  });
});

const tvControl = createTvControlPlane({
  pool,
  requireAuth,
  requireAdmin,
  tvResolveAuth: (req) => tvResolveAuth(req),
  isPrivateLanRequest: (req) => isPrivateLanRequest(req),
  logAuditEvent,
  execFileFn: execFileP,
  publicDir: path.join(__dirname, 'public')
});
app.use(tvControl.router);
const inboxChatLimiter = rateLimit({
  windowMs: 60 * 1000,
  max: 20,
  standardHeaders: true,
  legacyHeaders: false,
  message: { error: 'Too many requests' }
});
const inboxWriteLimiter = rateLimit({
  windowMs: 60 * 1000,
  max: 60,
  standardHeaders: true,
  legacyHeaders: false,
  skip: (req) => req.method === 'GET' || req.method === 'HEAD' || req.method === 'OPTIONS',
  message: { error: 'Too many requests' }
});
app.use('/api/inbox/chat', inboxChatLimiter);
app.use('/api/inbox/chats', inboxChatLimiter);
app.use('/api/inbox', inboxWriteLimiter);
app.use(createOpsInboxRouter({ pool, requireAdmin, logAuditEvent }).router);
app.use(createInboxChatRouter({
  pool,
  requireAdmin,
  logAuditEvent,
  getHealthSnapshot: async () => {
    let dbOk = false;
    try {
      await pool.query('SELECT 1');
      dbOk = true;
    } catch (_) {
      dbOk = false;
    }
    return { ok: dbOk, uptimeSec: Math.round(process.uptime()), dbOk };
  }
}).router);
app.use(createUpdatesRouter().router);
app.get('/manifest.webmanifest', (_req, res) => {
  res.type('application/manifest+json').sendFile(path.join(__dirname, 'public', 'manifest.json'));
});
app.get('/health', async (_req, res) => {
  const uptimeSec = Math.round(process.uptime());
  res.setHeader('Cache-Control', 'no-store');
  let dbOk = false;
  let timer = null;
  try {
    await Promise.race([
      pool.query('SELECT 1'),
      new Promise((_, reject) => {
        timer = setTimeout(() => reject(new Error('DB health timeout')), 2000);
      })
    ]);
    dbOk = true;
  } catch (_) {
    dbOk = false;
  } finally {
    if (timer) clearTimeout(timer);
  }
  return res.status(dbOk ? 200 : 503).json({ ok: dbOk, uptimeSec, dbOk });
});
app.get('/privacy', (_req, res) => res.sendFile(path.join(__dirname, 'public', 'privacy.html')));
app.get('/apps', (_req, res) => res.sendFile(path.join(__dirname, 'public', 'apps.html')));

app.use(express.static(path.join(__dirname, 'public'), {
  setHeaders(res, filePath) {
    if (/\.(png|jpe?g|webp|ico|svg|woff2?)$/i.test(filePath)) {
      res.setHeader('Cache-Control', 'public, max-age=604800');
    } else if (/\.(html|js|css)$/i.test(filePath)) {
      res.setHeader('Cache-Control', 'no-cache');
    }
  }
}));

// ============================================================================
// GOOGLE TV / ANDROID TV APP (served on the same origin as the web app)
// The TV UI lives in ../media-hub-tv/public. Its backend modules are loaded here
// so both apps share one database, one session cookie and one set of rows.
// ============================================================================
const tvCfg = require('../media-hub-tv/lib/config');
const tvDb = require('../media-hub-tv/lib/db');
const tvLinkRouter = require('../media-hub-tv/lib/link');
const tvSearchRouter = require('../media-hub-tv/lib/search');
const tvFeed = require('../media-hub-tv/lib/feed');
const tvSessions = require('../media-hub-tv/lib/sessions');
const TV_PUBLIC_DIR = path.join(__dirname, '..', 'media-hub-tv', 'public');

// Phone page used by the QR code (also kept at /tv/link.html by the static handler)
app.get(['/tv/link', '/link'], (_req, res) => res.sendFile(path.join(TV_PUBLIC_DIR, 'link.html')));

app.use(
  '/tv',
  express.static(TV_PUBLIC_DIR, {
    index: 'index.html',
    etag: true,
    setHeaders(res) {
      res.setHeader('Cache-Control', 'no-cache');
    }
  })
);

if (CONFIG.enableTvApi) {
app.use('/tv-api/link', tvLinkRouter);
app.use('/tv-api/search', tvSearchRouter);

app.get('/tv-api/health', (_req, res) => res.json({ ok: true, time: Date.now() }));

app.get('/tv-api/config', (_req, res) => {
  res.json({
    webUrl: tvCfg.webPublicUrl,
    tvUrl: tvCfg.tvPublicUrl,
    serverTime: Date.now()
  });
});

app.get('/tv-api/feed', async (req, res) => {
  try {
    const user = await tvSessions.getUserFromRequest(req);
    if (!user) return res.status(401).json({ error: 'Authentication required' });
    res.json(await tvFeed.buildFeed(user.token));
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/tv-api/session', async (req, res) => {
  try {
    const user = await tvSessions.getUserFromRequest(req);
    if (!user) return res.status(401).json({ error: 'Authentication required' });
    res.json({ token: user.token, username: user.username });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/tv-api/heartbeat', async (req, res) => {
  try {
    const user = await tvSessions.getUserFromRequest(req);
    if (!user) return res.status(401).json({ error: 'Authentication required' });
    await tvDb.pool.query(
      'UPDATE tv_devices SET last_seen_at = CURRENT_TIMESTAMP WHERE session_token = $1',
      [user.token]
    );
    res.json({ ok: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});
} else {
  app.use('/tv-api', (_req, res) => res.status(404).json({ error: 'TV API disabled (ENABLE_TV_API=false)' }));
}

// --- AUTHENTICATION & SESSION MANAGEMENT ROUTES ---
app.post('/api/auth/register', authLimiter, async (req, res) => {
  const { username, password, inviteCode } = req.body;
  if (!username || !password || !inviteCode) {
    return res.status(400).json({ error: 'Username, password, and invite code are required.' });
  }

  const cleanUser = String(username).trim();
  if (cleanUser.length < 3 || cleanUser.length > 32) {
    return res.status(400).json({ error: 'Username must be between 3 and 32 characters.' });
  }
  if (String(password).length < 6) {
    return res.status(400).json({ error: 'Password must be at least 6 characters.' });
  }

  const client = await pool.connect();
  try {
    await client.query('BEGIN');

    const inviteRes = await client.query(
      `SELECT code, max_uses, uses, grants_admin, is_active, expires_at
       FROM invite_codes
       WHERE code = $1 FOR UPDATE`,
      [String(inviteCode).trim()]
    );

    if (!inviteRes.rows.length) {
      await client.query('ROLLBACK');
      return res.status(403).json({ error: 'Invalid invite code.' });
    }

    const invite = inviteRes.rows[0];
    const isTimeExpired = invite.expires_at && new Date(invite.expires_at) <= new Date();

    if (!invite.is_active || invite.uses >= invite.max_uses || isTimeExpired) {
      if (isTimeExpired && invite.is_active) {
        await client.query('UPDATE invite_codes SET is_active = FALSE WHERE code = $1', [invite.code]);
        await client.query('COMMIT');
      } else {
        await client.query('ROLLBACK');
      }
      return res.status(403).json({ error: 'This invite code has expired or reached its usage limit.' });
    }

    const existingUser = await client.query(
      'SELECT id FROM users WHERE LOWER(username) = LOWER($1)',
      [cleanUser]
    );
    if (existingUser.rows.length) {
      await client.query('ROLLBACK');
      return res.status(409).json({ error: 'Username is already taken.' });
    }

    const isMaster = cleanUser.toLowerCase() === CONFIG.masterAdminUsername.toLowerCase();
    const passwordHash = await bcrypt.hash(String(password), 12);
    const userInsert = await client.query(
      `INSERT INTO users (username, password_hash, is_admin, can_delete_permanent)
       VALUES ($1, $2, $3, $4)
       RETURNING id, username, is_admin, created_at`,
      [cleanUser, passwordHash, isMaster || invite.grants_admin, isMaster]
    );

    const newUser = userInsert.rows[0];

    const profInsert = await client.query(
      `INSERT INTO user_profiles (user_id, profile_name, avatar_color, is_default)
       VALUES ($1, $2, '#e50914', TRUE) RETURNING id`,
      [newUser.id, newUser.username]
    );
    const defaultProfileId = profInsert.rows[0].id;

    await client.query(
      `UPDATE invite_codes
       SET uses = uses + 1,
           claimed_by = $2,
           claimed_at = CURRENT_TIMESTAMP,
           is_active = CASE WHEN uses + 1 >= max_uses THEN FALSE ELSE is_active END
       WHERE code = $1`,
      [invite.code, newUser.id]
    );

    const token = crypto.randomBytes(48).toString('hex');
    const expiresAt = new Date(Date.now() + SESSION_DURATION_MS);
    const ua = req.headers['user-agent'] || '';
    const ip = req.headers['x-forwarded-for'] || req.socket.remoteAddress || '';

    await client.query(
      `INSERT INTO user_sessions (token, user_id, expires_at, user_agent, ip_address, active_profile_id)
       VALUES ($1, $2, $3, $4, $5, $6)`,
      [token, newUser.id, expiresAt, ua, String(ip), defaultProfileId]
    );

    await client.query('COMMIT');

    await logAuditEvent(req, 'INVITE_REDEEMED', `Account "${newUser.username}" registered with invite code ${invite.code}`, newUser);
    await sendDiscordDirectMessageOrWebhook({
      discordUsername: 'Admin',
      messageText: `New Account Registered: \`${newUser.username}\` redeemed invite code \`${invite.code}\`.`
    });

    res.cookie(SESSION_COOKIE, token, {
      httpOnly: true,
      sameSite: 'lax',
      maxAge: SESSION_DURATION_MS
    });

    res.json({
      user: {
        id: newUser.id,
        username: newUser.username,
        isAdmin: newUser.is_admin,
        activeProfileId: defaultProfileId,
        createdAt: newUser.created_at
      }
    });
  } catch (err) {
    await client.query('ROLLBACK');
    res.status(500).json({ error: err.message });
  } finally {
    client.release();
  }
});

app.post('/api/auth/login', authLimiter, async (req, res) => {
  const { username, password } = req.body;
  if (!username || !password) {
    return res.status(400).json({ error: 'Username and password are required.' });
  }

  try {
    const { rows } = await pool.query(
      'SELECT id, username, password_hash, is_admin, created_at FROM users WHERE LOWER(username) = LOWER($1)',
      [String(username).trim()]
    );

    if (!rows.length) {
      return res.status(401).json({ error: 'Invalid username or password.' });
    }

    const user = rows[0];
    const valid = await bcrypt.compare(String(password), user.password_hash);
    if (!valid) {
      return res.status(401).json({ error: 'Invalid username or password.' });
    }

    const profRes = await pool.query(
      'SELECT id FROM user_profiles WHERE user_id = $1 ORDER BY is_default DESC, id ASC LIMIT 1',
      [user.id]
    );
    const defaultProfileId = profRes.rows[0]?.id || 0;

    const token = crypto.randomBytes(48).toString('hex');
    const expiresAt = new Date(Date.now() + SESSION_DURATION_MS);
    const ua = req.headers['user-agent'] || '';
    const ip = req.headers['x-forwarded-for'] || req.socket.remoteAddress || '';

    await pool.query(
      `INSERT INTO user_sessions (token, user_id, expires_at, user_agent, ip_address, active_profile_id)
       VALUES ($1, $2, $3, $4, $5, $6)`,
      [token, user.id, expiresAt, ua, String(ip), defaultProfileId]
    );

    await logAuditEvent(req, 'USER_LOGIN', `User "${user.username}" signed in.`, user);

    res.cookie(SESSION_COOKIE, token, {
      httpOnly: true,
      sameSite: 'lax',
      maxAge: SESSION_DURATION_MS
    });

    res.json({
      user: {
        id: user.id,
        username: user.username,
        isAdmin: user.username.toLowerCase() === CONFIG.masterAdminUsername.toLowerCase() ? true : user.is_admin,
        activeProfileId: defaultProfileId,
        createdAt: user.created_at
      }
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/auth/logout', async (req, res) => {
  const token = req.cookies[SESSION_COOKIE];
  if (token) {
    await pool.query('DELETE FROM user_sessions WHERE token = $1', [token]).catch(() => {});
  }
  res.clearCookie(SESSION_COOKIE);
  res.json({ success: true });
});

app.post('/api/auth/logout-all', requireAuth, async (req, res) => {
  try {
    const currentToken = req.cookies[SESSION_COOKIE];
    await pool.query(
      'DELETE FROM user_sessions WHERE user_id = $1 AND token != $2',
      [req.user.id, currentToken || '']
    );
    res.json({ success: true, message: 'All other devices have been signed out.' });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

function parseDeviceFromUA(ua = '') {
  if (/ipad|tablet|playbook|silk|(android(?!.*mobile))/i.test(ua)) {
    return { type: 'tablet', label: 'Tablet Device' };
  }
  if (/mobile|iphone|ipod|android.*mobile|windows phone/i.test(ua)) {
    return { type: 'mobile', label: 'Mobile Phone' };
  }
  return { type: 'desktop', label: 'Desktop / Workstation' };
}

app.get('/api/auth/sessions', requireAuth, async (req, res) => {
  try {
    const currentToken = req.cookies[SESSION_COOKIE];
    const { rows } = await pool.query(
      `SELECT token, created_at, expires_at, user_agent, ip_address
       FROM user_sessions
       WHERE user_id = $1 AND expires_at > CURRENT_TIMESTAMP
       ORDER BY created_at DESC`,
      [req.user.id]
    );
    res.json(
      rows.map(r => {
        const dev = parseDeviceFromUA(r.user_agent);
        return {
          idPrefix: r.token.slice(0, 10),
          isCurrent: r.token === currentToken,
          createdAt: r.created_at,
          expiresAt: r.expires_at,
          deviceType: dev.type,
          deviceLabel: dev.label,
          ipAddress: r.ip_address || 'Local Network'
        };
      })
    );
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/auth/me', requireAuth, async (req, res) => {
  try {
    res.json(await currentMePayload(req));
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/auth/password', requireAuth, async (req, res) => {
  const { currentPassword, newPassword } = req.body;
  if (!currentPassword || !newPassword || String(newPassword).length < 6) {
    return res.status(400).json({ error: 'Provide your current password and a new password (min 6 chars).' });
  }

  try {
    const { rows } = await pool.query('SELECT password_hash FROM users WHERE id = $1', [req.user.id]);
    if (!rows.length) return res.status(404).json({ error: 'User not found.' });

    const match = await bcrypt.compare(String(currentPassword), rows[0].password_hash);
    if (!match) return res.status(401).json({ error: 'Current password is incorrect.' });

    const newHash = await bcrypt.hash(String(newPassword), 12);
    await pool.query('UPDATE users SET password_hash = $1 WHERE id = $2', [newHash, req.user.id]);

    res.json({ success: true, message: 'Password updated successfully.' });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/auth/preferences', requireAuth, async (req, res) => {
  const { discordUsername, discordUserId, letterboxdUrl, subPrefs } = req.body;
  try {
    if (discordUsername !== undefined || discordUserId !== undefined) {
      const cleanName = discordUsername !== undefined ? String(discordUsername).trim() : req.user.discordUsername;
      const cleanId = discordUserId !== undefined ? String(discordUserId).trim() : req.user.discordUserId;
      await pool.query('UPDATE users SET discord_username = $1, discord_user_id = $2 WHERE id = $3', [
        cleanName,
        cleanId,
        req.user.id
      ]);
      if (cleanName || cleanId) {
        await sendDiscordDirectMessageOrWebhook({
          discordUsername: cleanName,
          discordUserId: cleanId,
          messageText: `Your Discord account has been linked to MediaHub profile **${req.user.username}**.`
        });
      }
    }
    if (letterboxdUrl !== undefined) {
      await pool.query('UPDATE users SET letterboxd_url = $1 WHERE id = $2', [
        String(letterboxdUrl).trim(),
        req.user.id
      ]);
    }
    if (subPrefs && typeof subPrefs === 'object') {
      // Merge rather than replace: the TV now offers more subtitle fields than
      // the web app knows about, and an older client saving only the original
      // three must not wipe the rest.
      await pool.query(
        `UPDATE users
            SET sub_prefs = COALESCE(sub_prefs, '{}'::jsonb) || $1::jsonb
          WHERE id = $2`,
        [JSON.stringify(subPrefs), req.user.id]
      );
    }
    res.json({ success: true, message: 'Account preferences and integrations saved.' });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- LETTERBOXD SCRAPER, CSV IMPORTER, OMDB, ANILIST, DISCORD RPC ---
// ----------------------------------------------------------------------------
// LETTERBOXD WATCHLIST SYNC
//
// Two rules keep this honest:
//   1. A title is only added when TMDB clearly agrees it is the same work
//      (lib/letterboxd-match.js). Anything ambiguous is skipped and reported,
//      because a missing film is a far smaller problem than a wrong one.
//      This is what stops a movie-only search from turning "Normal People"
//      into "Normal Porn for Normal People".
//   2. The sync only ever removes the rows it created (`source = 'letterboxd'`).
//      Titles added by hand are never touched unless the caller explicitly
//      asks for a full mirror.
// ----------------------------------------------------------------------------

/**
 * Scrape a Letterboxd list into `{ title, year, slug }` entries.
 * Returns `{ films, complete }`; `complete` is false when pagination stopped
 * early (a failed request or the 50-page cap), which the caller must respect
 * before deleting anything.
 */
async function scrapeLetterboxdList(letterboxdUrl, { maxPages = 50 } = {}) {
  const cleanUrl = letterboxdUrl.replace(/\/+$/, '') + '/';
  const films = [];
  const seenSlugs = new Set();
  const seenTitles = new Set();
  const delay = (ms) => new Promise(resolve => setTimeout(resolve, ms));

  let complete = false;
  for (let page = 1; page <= maxPages; page += 1) {
    if (page > 1) await delay(1200);
    const pageUrl = page === 1 ? cleanUrl : `${cleanUrl}page/${page}/`;

    let html;
    try {
      const res = await axios.get(pageUrl, {
        headers: {
          'User-Agent': 'Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36',
          'Accept': 'text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8'
        },
        timeout: 10000
      });
      html = res.data;
    } catch (_) {
      // A failed page means the list is incomplete; do not let the caller prune.
      return { films, complete: false };
    }

    let added = 0;
    for (const film of parseLetterboxdHtml(html)) {
      const key = `${film.title.toLowerCase()}|${film.year}`;
      if (film.slug) {
        if (seenSlugs.has(film.slug)) continue;
        seenSlugs.add(film.slug);
      }
      if (seenTitles.has(key)) continue;
      seenTitles.add(key);
      films.push(film);
      added += 1;
    }

    if (!added) { complete = true; break; }
    if (page === maxPages) complete = false;
  }

  return { films, complete };
}

/**
 * Resolve one Letterboxd entry to a TMDB entry, or null when nothing is
 * convincing. Movies are tried first (Letterboxd is a film site), then TV,
 * because a watchlist can contain miniseries and TV specials that a movie-only
 * search would happily mis-file.
 */
async function findTmdbMatchForLetterboxd(title, year) {
  const candidates = [];
  const seen = new Set();
  const addResults = (results, mediaType) => {
    for (const r of (results || []).slice(0, 12)) {
      const key = `${mediaType}:${r.id}`;
      if (seen.has(key)) continue;
      seen.add(key);
      const isTv = mediaType === 'tv';
      const primary = isTv ? (r.name || r.original_name) : (r.title || r.original_title);
      const original = isTv ? r.original_name : r.original_title;
      const date = (isTv ? r.first_air_date : r.release_date) || '';
      candidates.push({
        id: r.id,
        mediaType,
        title: primary,
        titles: [...new Set([primary, original].filter(Boolean))],
        year: date.slice(0, 4),
        release_date: date,
        poster_path: r.poster_path || null,
        popularity: r.popularity,
        vote_count: r.vote_count
      });
    }
  };

  const searches = [
    ['search/movie', year ? { query: title, year } : { query: title }, 'movie'],
    ['search/tv', year ? { query: title, first_air_date_year: year } : { query: title }, 'tv']
  ];

  for (const [path, params, type] of searches) {
    try {
      addResults((await fetchTmdbCached(path, params)).results, type);
    } catch (_) {}
  }

  let best = pickBestMatch({ queryTitle: title, queryYear: year, candidates });

  // A wrong year is common (Letterboxd release vs TMDB premiere) and TMDB's
  // year filter is a hard filter, so retry unfiltered before giving up.
  if (!best && year) {
    for (const [path, , type] of searches) {
      try {
        addResults((await fetchTmdbCached(path, { query: title })).results, type);
      } catch (_) {}
    }
    best = pickBestMatch({ queryTitle: title, queryYear: year, candidates });
  }

  return best;
}

/** Insert/update one resolved title and report whether it was newly added. */
async function upsertWatchlistEntry(userId, profileId, match) {
  const raw = {
    id: match.id,
    title: match.title,
    name: match.title,
    release_date: match.mediaType === 'movie' ? match.release_date : '',
    first_air_date: match.mediaType === 'tv' ? match.release_date : '',
    poster_path: match.poster_path
  };
  await upsertHydratedMediaRecord(match.mediaType, raw, null).catch(() => {});
  const res = await pool.query(
    `INSERT INTO user_watchlist (user_id, profile_id, tmdb_id, media_type, title, poster_path, release_year, release_date, source)
     VALUES ($1, $2, $3, $4, $5, $6, $7, $8, 'letterboxd')
     ON CONFLICT (user_id, profile_id, tmdb_id, media_type) DO UPDATE SET
       source = 'letterboxd',
       release_date = COALESCE(NULLIF(EXCLUDED.release_date, ''), user_watchlist.release_date),
       release_year = COALESCE(NULLIF(EXCLUDED.release_year, ''), user_watchlist.release_year)
     RETURNING (xmax = 0) AS inserted`,
    [userId, profileId, match.id, match.mediaType, match.title || 'Untitled',
     match.poster_path || null, match.year || '', match.release_date || '']
  );
  // `xmax = 0` is true only for a real INSERT; an upsert of an existing row is
  // not a new addition and must not be reported as one.
  return Boolean(res.rows[0] && res.rows[0].inserted);
}

async function syncLetterboxdForUser(userId, profileId, letterboxdUrl, { removeUnmatched = false } = {}) {
  if (!letterboxdUrl || !/^https?:\/\/(www\.)?letterboxd\.com\//i.test(letterboxdUrl)) {
    throw new Error('Provide a valid public Letterboxd URL (e.g. https://letterboxd.com/username/watchlist/)');
  }
  // Scheduled syncs pass 0: put the films on the account's default profile.
  if (!profileId) profileId = await defaultProfileIdForAccount(userId);

  const { films, complete } = await scrapeLetterboxdList(letterboxdUrl);

  let addedCount = 0;
  const matched = [];
  const skipped = [];

  const chunkSize = 8;
  for (let i = 0; i < films.length; i += chunkSize) {
    const chunk = films.slice(i, i + chunkSize);
    await Promise.all(chunk.map(async (film) => {
      let match = null;
      try {
        match = await findTmdbMatchForLetterboxd(film.title, film.year);
      } catch (_) {
        match = null;
      }
      if (!match) {
        skipped.push(film.year ? `${film.title} (${film.year})` : film.title);
        return;
      }
      matched.push(match);
      try {
        if (await upsertWatchlistEntry(userId, profileId, match)) addedCount += 1;
      } catch (_) {}
    }));
    if (i + chunkSize < films.length) await new Promise(r => setTimeout(r, 400));
  }

  const keys = matched.map(m => `${m.mediaType}:${m.id}`);
  let removedCount = 0;
  let unmatchedCount = 0;

  // Deleting is only safe when the scrape finished AND most of the list
  // actually resolved. If TMDB hiccups and only a handful of titles match, a
  // prune here would wipe a perfectly good watchlist, so refuse instead.
  const coverage = films.length ? keys.length / films.length : 0;
  const safeToPrune = complete && keys.length > 0 && coverage >= 0.5;

  if (safeToPrune) {
    // Rows this sync (or an earlier one) owns that are no longer on the list.
    const pruned = await pool.query(
      `DELETE FROM user_watchlist
        WHERE user_id = $1 AND profile_id = $2 AND source = 'letterboxd'
          AND (media_type || ':' || tmdb_id) <> ALL($3::text[])`,
      [userId, profileId, keys]
    );
    removedCount += pruned.rowCount;

    // Adopt rows that predate source tracking and do match the list, so future
    // syncs treat them as owned.
    await pool.query(
      `UPDATE user_watchlist
          SET source = 'letterboxd'
        WHERE user_id = $1 AND profile_id = $2 AND source IS NULL
          AND (media_type || ':' || tmdb_id) = ANY($3::text[])`,
      [userId, profileId, keys]
    );

    if (removeUnmatched) {
      // Explicit full mirror: drop everything (manual rows included) that the
      // list does not contain.
      const wiped = await pool.query(
        `DELETE FROM user_watchlist
          WHERE user_id = $1 AND profile_id = $2
            AND (media_type || ':' || tmdb_id) <> ALL($3::text[])`,
        [userId, profileId, keys]
      );
      removedCount += wiped.rowCount;
      unmatchedCount = 0;
    } else {
      const left = await pool.query(
        `SELECT COUNT(*)::int AS n FROM user_watchlist
          WHERE user_id = $1 AND profile_id = $2
            AND (media_type || ':' || tmdb_id) <> ALL($3::text[])`,
        [userId, profileId, keys]
      );
      unmatchedCount = left.rows[0] ? left.rows[0].n : 0;
    }
  }

  return {
    scrapedFound: films.length,
    syncedToWatchlist: addedCount,
    matchedCount: keys.length,
    skippedTitles: skipped,
    skippedCount: skipped.length,
    removed: removedCount,
    unmatched: unmatchedCount,
    complete
  };
}

app.post('/api/integrations/letterboxd/sync', requireAuth, async (req, res) => {
  const targetUrl = req.body.letterboxdUrl || req.user.letterboxdUrl;
  const removeUnmatched = req.body.removeUnmatched === true;
  try {
    if (req.body.letterboxdUrl) {
      await pool.query('UPDATE users SET letterboxd_url = $1 WHERE id = $2', [String(targetUrl).trim(), req.user.id]);
    }
    const result = await syncLetterboxdForUser(req.user.id, req.user.activeProfileId, targetUrl, { removeUnmatched });
    await logAuditEvent(
      req,
      'LETTERBOXD_SYNC',
      `Letterboxd sync: ${result.matchedCount}/${result.scrapedFound} matched, ${result.syncedToWatchlist} added, ${result.removed} removed, ${result.skippedCount} skipped${result.complete ? '' : ' (INCOMPLETE scrape — removed nothing)'}`
    );
    res.json({ success: true, ...result });
  } catch (err) {
    res.status(400).json({ error: err.message });
  }
});

/** Split one CSV line, honouring quoted fields and escaped quotes. */
function parseCsvLine(line) {
  const out = [];
  let value = '';
  let quoted = false;
  for (let i = 0; i < line.length; i += 1) {
    const ch = line[i];
    if (quoted) {
      if (ch === '"') {
        if (line[i + 1] === '"') { value += '"'; i += 1; }
        else quoted = false;
      } else value += ch;
    } else if (ch === '"') {
      quoted = true;
    } else if (ch === ',') {
      out.push(value); value = '';
    } else {
      value += ch;
    }
  }
  out.push(value);
  return out.map(v => v.trim());
}

// Letterboxd's own export files are the most reliable source (no scraping at
// all), and they go through exactly the same matching and reconciliation as a
// URL sync so the two paths can never disagree.
app.post('/api/integrations/letterboxd/csv', requireAuth, async (req, res) => {
  const { csvData, removeUnmatched = false } = req.body;
  if (!csvData) return res.status(400).json({ error: 'No CSV data provided' });

  const lines = String(csvData).split(/\r?\n/).filter(line => line.trim().length > 0);
  if (lines.length < 2) return res.status(400).json({ error: 'CSV file is empty or invalid' });

  const header = parseCsvLine(lines[0]).map(h => h.toLowerCase());
  let nameIdx = header.indexOf('name');
  let yearIdx = header.indexOf('year');
  // Older exports put the title after the date column; fall back to that.
  if (nameIdx < 0) nameIdx = header.indexOf('title');
  if (nameIdx < 0) nameIdx = header.length >= 2 ? 1 : 0;
  if (yearIdx < 0) yearIdx = header.length >= 3 ? 2 : -1;

  const films = [];
  const seen = new Set();
  for (let i = 1; i < lines.length; i += 1) {
    const cols = parseCsvLine(lines[i]);
    const title = (cols[nameIdx] || '').trim();
    const year = yearIdx >= 0 ? (cols[yearIdx] || '').trim() : '';
    if (!title || !/^\d{4}$/.test(year) && year) continue;
    const key = `${title.toLowerCase()}|${year}`;
    if (seen.has(key)) continue;
    seen.add(key);
    films.push({ title, year });
  }

  const userId = req.user.id;
  const profileId = req.user.activeProfileId;
  let addedCount = 0;
  const matched = [];
  const skipped = [];

  const chunkSize = 8;
  for (let i = 0; i < films.length; i += chunkSize) {
    const chunk = films.slice(i, i + chunkSize);
    await Promise.all(chunk.map(async (film) => {
      let match = null;
      try { match = await findTmdbMatchForLetterboxd(film.title, film.year); } catch (_) { match = null; }
      if (!match) { skipped.push(film.year ? `${film.title} (${film.year})` : film.title); return; }
      matched.push(match);
      try { if (await upsertWatchlistEntry(userId, profileId, match)) addedCount += 1; } catch (_) {}
    }));
    if (i + chunkSize < films.length) await new Promise(r => setTimeout(r, 300));
  }

  const keys = matched.map(m => `${m.mediaType}:${m.id}`);
  let removedCount = 0;
  let unmatchedCount = 0;

  // A CSV can be any Letterboxd export (watched, a single list, a partial
  // download), so an import only ever adds and claims rows. Deleting happens
  // solely when the caller explicitly asks for a mirror.
  const coverage = films.length ? keys.length / films.length : 0;
  if (keys.length && coverage >= 0.5) {
    await pool.query(
      `UPDATE user_watchlist SET source = 'letterboxd'
        WHERE user_id = $1 AND profile_id = $2 AND source IS NULL
          AND (media_type || ':' || tmdb_id) = ANY($3::text[])`,
      [userId, profileId, keys]
    );

    if (removeUnmatched) {
      const wiped = await pool.query(
        `DELETE FROM user_watchlist
          WHERE user_id = $1 AND profile_id = $2
            AND (media_type || ':' || tmdb_id) <> ALL($3::text[])`,
        [userId, profileId, keys]
      );
      removedCount = wiped.rowCount;
    } else {
      const left = await pool.query(
        `SELECT COUNT(*)::int AS n FROM user_watchlist
          WHERE user_id = $1 AND profile_id = $2
            AND (media_type || ':' || tmdb_id) <> ALL($3::text[])`,
        [userId, profileId, keys]
      );
      unmatchedCount = left.rows[0] ? left.rows[0].n : 0;
    }
  }

  await logAuditEvent(
    req,
    'LETTERBOXD_CSV',
    `Letterboxd CSV import: ${matched.length}/${films.length} matched, ${addedCount} added, ${removedCount} removed, ${skipped.length} skipped`
  );
  res.json({
    success: true,
    processed: films.length,
    matchedCount: matched.length,
    added: addedCount,
    skippedTitles: skipped,
    skippedCount: skipped.length,
    removed: removedCount,
    unmatched: unmatchedCount,
    complete: true
  });
});

async function fetchAniListMetadata(title) {
  try {
    const query = `
      query ($search: String) {
        Media (search: $search, type: ANIME) {
          id
          title { romaji english native }
          episodes
          averageScore
          seasonYear
          format
          status
          studios(isMain: true) { nodes { name } }
          relations {
            edges {
              relationType
              node {
                id
                title { english romaji }
                format
                type
                coverImage { large }
              }
            }
          }
        }
      }
    `;
    const { data } = await axios.post(
      'https://graphql.anilist.co',
      { query, variables: { search: title } },
      { headers: { 'Content-Type': 'application/json', Accept: 'application/json' }, timeout: 5000 }
    );
    const media = data?.data?.Media;
    if (!media) return null;
    return {
      anilistId: media.id,
      titleEnglish: media.title?.english || media.title?.romaji,
      totalEpisodes: media.episodes || null,
      averageScore: media.averageScore ? (media.averageScore / 10).toFixed(1) : null,
      studio: media.studios?.nodes?.[0]?.name || null,
      relations: (media.relations?.edges || [])
        .filter(e => ['PREQUEL', 'SEQUEL', 'SIDE_STORY'].includes(e.relationType) && e.node?.type === 'ANIME')
        .slice(0, 6)
        .map(e => ({
          relationType: e.relationType,
          title: e.node.title?.english || e.node.title?.romaji,
          coverImage: e.node.coverImage?.large || null
        }))
    };
  } catch (_) {
    return null;
  }
}

// Enriched Media Details (Reads Local Warehouse First, Hydrates On-Demand if Unhydrated)
app.get('/api/media/:type/:tmdbId/enriched', requireAuth, async (req, res) => {
  const { type, tmdbId } = req.params;
  const numId = parseInt(tmdbId, 10);

  try {
    let details = null;
    let credits = { cast: [], crew: [] };
    let youtubeTrailerKey = null;
    let imdbId = null;

    // 1. Check Local Warehouse for an already-hydrated record
    const localRes = await pool.query(
      'SELECT * FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2 AND is_hydrated = TRUE LIMIT 1',
      [type, numId]
    );

    if (localRes.rows.length && localRes.rows[0].overview) {
      const r = localRes.rows[0];
      details = {
        id: r.tmdb_id,
        title: r.title,
        name: r.title,
        original_title: r.original_title,
        overview: r.overview,
        release_date: r.release_date,
        first_air_date: r.release_date,
        status: r.status,
        runtime: r.runtime,
        number_of_seasons: r.number_of_seasons,
        vote_average: r.vote_average,
        vote_count: r.vote_count,
        weightedRating: r.bayesian_score,
        original_language: r.original_language,
        poster_path: r.poster_path,
        backdrop_path: r.backdrop_path,
        genres: r.genres || [],
        seasons: r.seasons || [],
        logo_path: r.logo_path || null,
        last_air_date: r.last_air_date || null,
        last_episode_air_date: r.last_episode_air_date || null,
        last_episode_name: r.last_episode_name || null,
        last_episode_season: r.last_episode_season ?? null,
        last_episode_number: r.last_episode_number ?? null
      };
      credits = r.credits || { cast: [], crew: [] };
      // Older warehouse rows stored credits without headshots. Backfill profile_path
      // from TMDB so cast/crew avatars render for already-hydrated titles too.
      if (Array.isArray(credits.cast) && credits.cast.some((c) => !c.profile_path)) {
        try {
          const live = await fetchTmdbCached(`${type}/${numId}/credits`);
          const byId = new Map((live.cast || []).map((c) => [Number(c.id), c]));
          credits = {
            ...credits,
            cast: credits.cast.map((c) => ({ ...c, profile_path: c.profile_path || (byId.get(Number(c.id)) || {}).profile_path || null })),
            crew: (credits.crew || []).map((c) => ({ ...c, profile_path: c.profile_path || (byId.get(Number(c.id)) || {}).profile_path || null }))
          };
        } catch (_) {}
      }
      youtubeTrailerKey = r.youtube_trailer_key || null;
      imdbId = r.imdb_id || null;
    } else {
      // On-demand hydration + save straight into local_media_catalog
      const [tmdbDetails, tmdbCredits, tmdbVideos, extIds] = await Promise.all([
        fetchTmdbCached(`${type}/${numId}`),
        fetchTmdbCached(`${type}/${numId}/credits`).catch(() => ({ cast: [], crew: [] })),
        fetchTmdbCached(`${type}/${numId}/videos`).catch(() => ({ results: [] })),
        resolveCanonicalIds(type, numId).catch(() => ({ imdbId: null }))
      ]);

      await upsertHydratedMediaRecord(type, {
        ...tmdbDetails,
        credits: tmdbCredits,
        videos: tmdbVideos,
        external_ids: { imdb_id: extIds.imdbId }
      }, null).catch(() => {});

      const videoList = (tmdbVideos.results || []).filter(v => v.site === 'YouTube');
      const trailer =
        videoList.find(v => v.type === 'Trailer' && v.official) ||
        videoList.find(v => v.type === 'Trailer') ||
        videoList.find(v => v.type === 'Teaser') ||
        videoList[0] ||
        null;

      details = {
        ...tmdbDetails,
        weightedRating: computeBayesianScore(tmdbDetails.vote_average, tmdbDetails.vote_count, 500, 6.8)
      };
      credits = tmdbCredits;
      youtubeTrailerKey = trailer ? trailer.key : null;
      imdbId = extIds.imdbId;
    }

    // 2. Query Similar Titles from Local Warehouse by overlapping genre_ids
    let similar = [];
    const genreIdList = (details.genres || []).map(g => parseInt(g.id, 10)).filter(Boolean);
    if (genreIdList.length) {
      const simLocal = await pool.query(
        // backdrop_path matters here: the shelf draws its selected card as a
        // 16:9 still. Without it the card falls back to the poster and a 2:3
        // portrait gets cropped into a landscape box, which looks like a
        // stretched image rather than a still.
        `SELECT tmdb_id AS id, media_type, title, title AS name, release_date, release_date AS first_air_date,
                poster_path, backdrop_path, vote_average, vote_count, bayesian_score AS "weightedRating"
         FROM local_media_catalog
         WHERE media_type = $1 AND tmdb_id != $2 AND genre_ids && $3::int[] AND vote_count >= 250
         ORDER BY bayesian_score DESC, vote_count DESC
         LIMIT 12`,
        [type, numId, genreIdList]
      );
      similar = simLocal.rows;
    }

    if (similar.length < 6) {
      const tmdbSim = await fetchTmdbCached(`${type}/${numId}/similar`).catch(() => ({ results: [] }));
      similar = (tmdbSim.results || [])
        .map(s => ({
          ...s,
          media_type: type,
          weightedRating: computeBayesianScore(s.vote_average, s.vote_count, 500, 6.8)
        }))
        .sort((a, b) => (b.vote_count || 0) - (a.vote_count || 0))
        .slice(0, 12);
    }

    // 3. OMDb & AniList Enrichment
    let omdbData = null;
    const cfg = await getIntegrationSettings();
    if (cfg.omdbApiKey && imdbId) {
      try {
        const omdbRes = await axios.get('https://www.omdbapi.com/', {
          params: { i: imdbId, apikey: cfg.omdbApiKey },
          timeout: 4000
        });
        if (omdbRes.data && omdbRes.data.Response === 'True') {
          omdbData = {
            imdbRating: omdbRes.data.imdbRating !== 'N/A' ? omdbRes.data.imdbRating : null,
            imdbVotes: omdbRes.data.imdbVotes !== 'N/A' ? omdbRes.data.imdbVotes : null,
            metascore: omdbRes.data.Metascore !== 'N/A' ? omdbRes.data.Metascore : null,
            rated: omdbRes.data.Rated !== 'N/A' ? omdbRes.data.Rated : null
          };
        }
      } catch (_) {}
    }

    let anilistData = null;
    const isAnimation = (details.genres || []).some(g => g.id === 16);
    if (isAnimation && details.original_language === 'ja') {
      anilistData = await fetchAniListMetadata(details.name || details.title);
    }

    // A title opened before the logo backfill reached it: ask once, store the
    // answer, and let the title page draw its artwork instead of text. The
    // images call is cheap and cached, and the write stops the next visit from
    // asking again.
    if (!details.logo_path) {
      try {
        const images = await fetchTmdbCached(`${type}/${numId}/images`, {
          include_image_language: 'en,null'
        });
        const logo = pickLogoPath(images.logos);
        if (logo) {
          details.logo_path = logo;
          await pool.query(
            `UPDATE local_media_catalog
                SET logo_path = $3, logo_checked_at = CURRENT_TIMESTAMP
              WHERE media_type = $1 AND tmdb_id = $2`,
            [type, numId, logo]
          ).catch(() => {});
        }
      } catch (_) {}
    }

    // The maturity rating (US), from TMDB's own certification endpoints —
    // shipped with the details so the hero badge and the Details row share
    // one source.
    if (!details.content_rating) {
      try {
        if (type === 'tv') {
          const ratings = await fetchTmdbCached(`tv/${numId}/content_ratings`);
          const us = (ratings.results || []).find((r) => r.iso_3166_1 === 'US');
          if (us && us.rating) details.content_rating = us.rating;
        } else {
          const dates = await fetchTmdbCached(`movie/${numId}/release_dates`);
          const us = (dates.results || []).find((r) => r.iso_3166_1 === 'US');
          const cert = (us && us.release_dates || [])
            .map((d) => d.certification)
            .find((c) => c && String(c).trim());
          if (cert) details.content_rating = cert;
        }
      } catch (_) {}
    }

    // The collection: only when the title really belongs to a
    // universe. Films carry a TMDB collection; television has no such thing,
    // so the tab simply never appears there. The warehouse row does not store
    // it, so the live record is checked when the stored one is missing.
    let collection = null;
    try {
      let collectionRef = details?.belongs_to_collection || null;
      if (!collectionRef) {
        const live = await fetchTmdbCached(`${type}/${numId}`).catch(() => null);
        collectionRef = live?.belongs_to_collection || null;
      }
      if (collectionRef?.id) {
        const coll = await fetchTmdbCached(`collection/${collectionRef.id}`);
        const parts = (coll.parts || [])
          .map((p) => ({
            id: p.id,
            media_type: 'movie',
            title: p.title,
            name: p.title,
            release_date: p.release_date,
            first_air_date: p.release_date,
            poster_path: p.poster_path,
            backdrop_path: p.backdrop_path,
            vote_average: p.vote_average,
            vote_count: p.vote_count,
            weightedRating: computeBayesianScore(p.vote_average, p.vote_count, 500, 6.8)
          }))
          .sort((a, b) => String(a.release_date || '').localeCompare(String(b.release_date || '')));
        collection = {
          id: collectionRef.id,
          name: coll.name || collectionRef.name || 'Collection',
          posterPath: collectionRef.poster_path || null,
          backdropPath: collectionRef.backdrop_path || null,
          parts
        };
      }
    } catch (_) {}

    res.json({
      details,
      credits,
      similar,
      collection,
      studios: await entities.titleStudios(type, numId).catch(() => []),
      youtubeTrailerKey,
      imdbId,
      omdb: omdbData,
      anilist: anilistData
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/discord/rpc', requireAuth, (req, res) => {
  const { title, state, currentTimeSec, totalDurationSec } = req.body;
  activeDiscordRpcMap.set(req.user.id, {
    username: req.user.username,
    title: title || 'Browsing MediaHub',
    state: state || 'Idle',
    currentTimeSec: currentTimeSec || 0,
    totalDurationSec: totalDurationSec || 0,
    updatedAt: Date.now()
  });
  res.json({ success: true });
});

app.get('/api/discord/rpc', requireAuth, (req, res) => {
  const list = [];
  const now = Date.now();
  for (const [, rpc] of activeDiscordRpcMap.entries()) {
    if (now - rpc.updatedAt < 60000) list.push(rpc);
  }
  res.json(list);
});

// ============================================================================
// DISCORD EMBEDDED ACTIVITY (watch-party front door)
// The Activity iframe authorises the Discord identity with the Embedded App SDK,
// posts the OAuth code here, and this endpoint exchanges it server-side and
// mints the same MediaHub session cookie the normal login uses.
// ============================================================================
const DISCORD_API_BASE = 'https://discord.com/api/v10';
const discordActivityClientId = discordEnvValue('DISCORD_CLIENT_ID') || discordEnvValue('DISCORD_APP_ID');
const discordActivityClientSecret = discordEnvValue('DISCORD_CLIENT_SECRET');

app.get('/api/discord/activity/config', (_req, res) => {
  res.json({ clientId: discordActivityClientId, configured: Boolean(discordActivityClientId && discordActivityClientSecret) });
});

app.post('/api/discord/activity/token', authLimiter, async (req, res) => {
  const code = String(req.body?.code || '').trim();
  if (!code) return res.status(400).json({ error: 'Missing Discord OAuth code.' });
  if (!discordActivityClientId || !discordActivityClientSecret) {
    return res.status(503).json({ error: 'Discord Activity OAuth is not configured on this server.' });
  }

  try {
    const tokenRes = await axios.post(
      `${DISCORD_API_BASE}/oauth2/token`,
      new URLSearchParams({
        client_id: discordActivityClientId,
        client_secret: discordActivityClientSecret,
        grant_type: 'authorization_code',
        code
      }).toString(),
      { headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, timeout: 15000 }
    );
    const accessToken = tokenRes.data?.access_token;
    if (!accessToken) return res.status(502).json({ error: 'Discord did not return an access token.' });

    const meRes = await axios.get(`${DISCORD_API_BASE}/users/@me`, {
      headers: { Authorization: `Bearer ${accessToken}` },
      timeout: 15000
    });
    const discordUser = meRes.data || {};

    const { rows } = await pool.query(
      `SELECT id, username, is_admin FROM users
        WHERE (COALESCE(discord_user_id, '') <> '' AND discord_user_id = $1)
           OR (COALESCE(discord_username, '') <> '' AND LOWER(discord_username) = LOWER($2))
        ORDER BY (discord_user_id = $1) DESC, id ASC
        LIMIT 1`,
      [String(discordUser.id || ''), String(discordUser.username || '')]
    );

    if (!rows.length) {
      return res.status(403).json({
        error: 'No MediaHub account is linked to this Discord identity.',
        hint: 'Open MediaHub → Account → Discord, save your Discord user ID, then relaunch the Activity.',
        discordUser: { id: discordUser.id, username: discordUser.username }
      });
    }

    const user = rows[0];
    const profRes = await pool.query(
      'SELECT id FROM user_profiles WHERE user_id = $1 ORDER BY is_default DESC, id ASC LIMIT 1',
      [user.id]
    );
    const defaultProfileId = profRes.rows[0]?.id || 0;

    const token = crypto.randomBytes(48).toString('hex');
    const expiresAt = new Date(Date.now() + SESSION_DURATION_MS);
    const ua = req.headers['user-agent'] || '';
    const ip = req.headers['x-forwarded-for'] || req.socket.remoteAddress || '';
    await pool.query(
      `INSERT INTO user_sessions (token, user_id, expires_at, user_agent, ip_address, active_profile_id)
       VALUES ($1, $2, $3, $4, $5, $6)`,
      [token, user.id, expiresAt, ua, String(ip), defaultProfileId]
    );

    const forwardedProto = String(req.headers['x-forwarded-proto'] || '').split(',')[0].trim();
    const secureCookie = req.secure || forwardedProto === 'https';
    res.cookie(SESSION_COOKIE, token, {
      httpOnly: true,
      sameSite: secureCookie ? 'none' : 'lax',
      secure: secureCookie,
      maxAge: SESSION_DURATION_MS
    });

    await logAuditEvent(req, 'USER_LOGIN', `User "${user.username}" signed in via Discord Activity.`, user);

    res.json({
      user: {
        id: user.id,
        username: user.username,
        isAdmin: user.username.toLowerCase() === CONFIG.masterAdminUsername.toLowerCase() ? true : user.is_admin,
        activeProfileId: defaultProfileId
      },
      discordUser: { id: discordUser.id, username: discordUser.username }
    });
  } catch (err) {
    const detail = err.response?.data?.error_description || err.response?.data?.error || err.message;
    res.status(err.response?.status && err.response.status < 500 ? 401 : 502).json({ error: `Discord authorisation failed: ${detail}` });
  }
});

// ============================================================================
// LOCAL WAREHOUSE SQL CATALOG & SMART SEARCH ENGINE (SUB-10MS, 100+ CHUNKS)
// ============================================================================
/**
 * The best logo TMDB offers for a title.
 *
 * English wins, then a logo with no language (usually a symbol), then the
 * highest-voted and widest. Only PNG and SVG are accepted: TMDB also lists
 * artwork with odd extensions that the image CDN will not serve at `w500`.
 */
function pickLogoPath(logos) {
  if (!Array.isArray(logos)) return null;
  const usable = logos.filter((logo) => {
    const path = logo && logo.file_path;
    return typeof path === 'string' && /\.(png|svg)$/i.test(path);
  });
  usable.sort((a, b) => {
    const langA = a.iso_639_1 === 'en' ? 2 : (a.iso_639_1 == null ? 1 : 0);
    const langB = b.iso_639_1 === 'en' ? 2 : (b.iso_639_1 == null ? 1 : 0);
    if (langA !== langB) return langB - langA;
    const vote = Number(b.vote_average || 0) - Number(a.vote_average || 0);
    if (vote !== 0) return vote;
    return Number(b.width || 0) - Number(a.width || 0);
  });
  const path = usable[0]?.file_path;
  if (!path) return null;
  // TMDB serves an SVG logo and its PNG at the same hash. The original SVG can
  // be over a megabyte, and decoding it on the TV costs a visible beat; the
  // PNG at the same hash is a fraction of that and draws immediately. Storing
  // the PNG path means every surface, and the one-time backfill, asks for the
  // cheap one without knowing SVG existed.
  return path.replace(/\.svg$/i, '.png');
}

const UPCOMING_STATUSES = new Set([
  'rumored', 'rumoured', 'planned', 'in production', 'post production',
  'unreleased', 'canceled', 'cancelled'
]);

function daysSinceDate(value) {
  const text = String(value || '').slice(0, 10);
  if (!/^\d{4}-\d{2}-\d{2}$/.test(text)) return null;
  const then = Date.parse(`${text}T00:00:00Z`);
  if (!Number.isFinite(then)) return null;
  const today = new Date();
  const midnight = Date.UTC(today.getUTCFullYear(), today.getUTCMonth(), today.getUTCDate());
  return Math.floor((midnight - then) / 86_400_000);
}

/**
 * The one status the legacy pill understands. The richer cover-label engine on
 * the TV reads the dates itself, but keeping this populated means the web card
 * and any older client still show the same status.
 */
function releaseStatusFor(row) {
  const status = String(row.status || '').toLowerCase();
  if (UPCOMING_STATUSES.has(status)) {
    return { code: 'upcoming', label: 'UPCOMING', cssClass: 'status-upcoming' };
  }
  const releaseDays = daysSinceDate(row.release_date || row.first_air_date);
  if (releaseDays == null) return { code: 'released', label: '', cssClass: '' };
  if (releaseDays < 0) {
    return { code: 'upcoming', label: 'UPCOMING', cssClass: 'status-upcoming' };
  }
  if ((row.media_type || row.mediaType) === 'movie' && releaseDays <= 45) {
    return { code: 'in_cinemas', label: 'IN CINEMAS', cssClass: 'status-in-cinemas' };
  }
  const episodeDays = daysSinceDate(row.last_episode_air_date);
  if ((row.media_type || row.mediaType) === 'tv' && episodeDays != null && episodeDays <= 14) {
    return { code: 'new_release', label: 'NEW', cssClass: 'status-new' };
  }
  if (releaseDays <= 30) {
    return { code: 'new_release', label: 'NEW', cssClass: 'status-new' };
  }
  return { code: 'released', label: '', cssClass: '' };
}

/**
 * Adds the catalogue facts that the TV needs on every card: the logo path, the
 * last episode date, and whether the title is already in this profile's list.
 *
 * Discovery rows, search results and downloads all come from different shapes.
 * Doing the join in one place means a card cannot know a title is in My List on
 * one screen and not on another. The lookup is a single query per response.
 */
async function attachCatalogMetadata(items, user = null) {
  if (!Array.isArray(items) || items.length === 0) return items;

  const keyOf = (item) => {
    const type = item.media_type || item.mediaType || (item.first_air_date ? 'tv' : 'movie');
    const id = Number(item.tmdb_id || item.id);
    return Number.isFinite(id) && id > 0 ? `${type}:${id}` : null;
  };
  const keys = [...new Set(items.map(keyOf).filter(Boolean))];
  const meta = new Map();

  for (let i = 0; i < keys.length; i += 400) {
    const chunk = keys.slice(i, i + 400);
    const params = [];
    const tuples = chunk.map((key, index) => {
      const [type, id] = key.split(':');
      params.push(type, Number(id));
      return `($${index * 2 + 1}, $${index * 2 + 2})`;
    });
    const { rows } = await pool.query(
      `SELECT media_type, tmdb_id, logo_path, last_air_date, last_episode_air_date,
              last_episode_name, last_episode_season, last_episode_number,
              release_date, status
         FROM local_media_catalog
        WHERE (media_type, tmdb_id) IN (${tuples.join(',')})`,
      params
    ).catch(() => ({ rows: [] }));
    for (const row of rows) meta.set(`${row.media_type}:${row.tmdb_id}`, row);
  }

  let watchlist = new Set();
  if (user && Number.isFinite(Number(user.id))) {
    const { rows } = await pool.query(
      `SELECT media_type, tmdb_id FROM user_watchlist
        WHERE user_id = $1 AND profile_id = $2`,
      [user.id, user.activeProfileId]
    ).catch(() => ({ rows: [] }));
    watchlist = new Set(rows.map((row) => `${row.media_type}:${row.tmdb_id}`));
  }

  return items.map((item) => {
    const key = keyOf(item);
    const row = key ? meta.get(key) : null;
    const merged = {
      ...item,
      logo_path: item.logo_path || row?.logo_path || null,
      last_air_date: item.last_air_date || row?.last_air_date || null,
      last_episode_air_date: item.last_episode_air_date || row?.last_episode_air_date || null,
      last_episode_name: item.last_episode_name || row?.last_episode_name || null,
      last_episode_season: item.last_episode_season ?? row?.last_episode_season ?? null,
      last_episode_number: item.last_episode_number ?? row?.last_episode_number ?? null,
      in_watchlist: key ? watchlist.has(key) : Boolean(item.in_watchlist)
    };
    merged.releaseStatusObj = releaseStatusFor({
      ...merged,
      media_type: merged.media_type || merged.mediaType,
      release_date: merged.release_date || merged.first_air_date || row?.release_date,
      status: merged.status || row?.status
    });
    return merged;
  });
}

function mapCatalogRowToTmdbShape(row) {
  return {
    id: row.tmdb_id,
    tmdb_id: row.tmdb_id,
    media_type: row.media_type,
    title: row.title,
    name: row.title,
    original_title: row.original_title,
    overview: row.overview,
    release_date: row.release_date || '',
    first_air_date: row.release_date || '',
    release_year: row.release_year,
    status: row.status,
    runtime: row.runtime,
    vote_average: Number(row.vote_average || 0),
    vote_count: Number(row.vote_count || 0),
    popularity: Number(row.popularity || 0),
    weightedRating: Number(row.bayesian_score || 0),
    original_language: row.original_language || 'en',
    poster_path: row.poster_path,
    backdrop_path: row.backdrop_path,
    genre_ids: row.genre_ids || [],
    logo_path: row.logo_path || null,
    last_air_date: row.last_air_date || null,
    last_episode_air_date: row.last_episode_air_date || null,
    last_episode_name: row.last_episode_name || null,
    last_episode_season: row.last_episode_season ?? null,
    last_episode_number: row.last_episode_number ?? null,
    in_watchlist: Boolean(row.in_watchlist),
    releaseStatusObj: releaseStatusFor(row)
  };
}

// High-speed Local Warehouse SQL Query Endpoint (Supports chunks of 100–500 items)
app.get('/api/catalog/query', requireAuth, async (req, res) => {
  const startTimer = performance.now();
  try {
    const {
      type = 'movie',
      sortBy = 'vote_count.desc',
      genre = '',
      withoutGenres = '',
      year = '',
      minVotes = '0',
      maxVotes = '',
      minRating = '',
      maxRuntime = '',
      minRuntime = '',
      language = '',
      companyId = '',
      networkId = '',
      crewId = '',
      castId = '',
      dateGte = '',
      dateLte = '',
      watchlistMode = 'both', // 'both' | 'in' | 'out'
      page = '1',
      limit = '100'
    } = req.query;

    const pageNum = Math.max(1, parseInt(page, 10) || 1);
    const limitNum = Math.min(500, Math.max(10, parseInt(limit, 10) || 100));
    const offset = (pageNum - 1) * limitNum;

    const conditions = ['is_adult = FALSE'];
    const values = [];
    let pIdx = 1;

    if (type === 'trending') {
      conditions.push(`trending_rank < 999999`);
    } else if (type === 'movie' || type === 'tv') {
      conditions.push(`media_type = $${pIdx++}`);
      values.push(type);
    }

    const minV = parseInt(minVotes, 10) || 0;
    if (minV > 0) {
      conditions.push(`vote_count >= $${pIdx++}`);
      values.push(minV);
    }

    if (maxVotes && parseInt(maxVotes, 10) > 0) {
      conditions.push(`vote_count <= $${pIdx++}`);
      values.push(parseInt(maxVotes, 10));
    }

    if (minRating && parseFloat(minRating) > 0) {
      conditions.push(`bayesian_score >= $${pIdx++}`);
      values.push(parseFloat(minRating));
    }

    if (year && /^\d{4}$/.test(String(year))) {
      conditions.push(`release_year = $${pIdx++}`);
      values.push(parseInt(year, 10));
    }

    if (dateGte && /^\d{4}-\d{2}-\d{2}$/.test(String(dateGte))) {
      conditions.push(`release_date >= $${pIdx++}`);
      values.push(String(dateGte));
    }

    if (dateLte && /^\d{4}-\d{2}-\d{2}$/.test(String(dateLte))) {
      conditions.push(`release_date != '' AND release_date <= $${pIdx++}`);
      values.push(String(dateLte));
    }

    if (maxRuntime && parseInt(maxRuntime, 10) > 0) {
      conditions.push(`runtime > 0 AND runtime <= $${pIdx++}`);
      values.push(parseInt(maxRuntime, 10));
    }

    if (minRuntime && parseInt(minRuntime, 10) > 0) {
      conditions.push(`runtime >= $${pIdx++}`);
      values.push(parseInt(minRuntime, 10));
    }

    if (language && String(language).trim()) {
      conditions.push(`original_language = $${pIdx++}`);
      values.push(String(language).trim().toLowerCase());
    }

    if (genre) {
      const gStr = String(genre);
      if (gStr.includes('|')) {
        const gIds = gStr.split('|').map(n => parseInt(n, 10)).filter(Boolean);
        if (gIds.length) {
          conditions.push(`genre_ids && $${pIdx++}::int[]`);
          values.push(gIds);
        }
      } else {
        const gIds = gStr.split(',').map(n => parseInt(n, 10)).filter(Boolean);
        if (gIds.length) {
          conditions.push(`genre_ids @> $${pIdx++}::int[]`);
          values.push(gIds);
        }
      }
    }

    if (withoutGenres) {
      const exIds = String(withoutGenres).split(',').map(n => parseInt(n, 10)).filter(Boolean);
      if (exIds.length) {
        conditions.push(`NOT (genre_ids && $${pIdx++}::int[])`);
        values.push(exIds);
      }
    }

    if (companyId) {
      const cIds = String(companyId).split('|').map(n => parseInt(n, 10)).filter(Boolean);
      if (cIds.length) {
        conditions.push(`company_ids && $${pIdx++}::int[]`);
        values.push(cIds);
      }
    }

    if (networkId) {
      const nIds = String(networkId).split('|').map(n => parseInt(n, 10)).filter(Boolean);
      if (nIds.length) {
        conditions.push(`network_ids && $${pIdx++}::int[]`);
        values.push(nIds);
      }
    }

    if (crewId) {
      const crIds = String(crewId).split('|').map(n => parseInt(n, 10)).filter(Boolean);
      if (crIds.length) {
        conditions.push(`crew_ids && $${pIdx++}::int[]`);
        values.push(crIds);
      }
    }

    if (castId) {
      const caIds = String(castId).split('|').map(n => parseInt(n, 10)).filter(Boolean);
      if (caIds.length) {
        conditions.push(`cast_ids && $${pIdx++}::int[]`);
        values.push(caIds);
      }
    }

    // Native SQL Watchlist Join Filter.
    // Two-phase by design: watchlists live in the staging (write) database while
    // the warehouse lives behind the read-only catalog pool, so the join key set
    // is fetched first and matched with `unnest()` rather than a cross-pool JOIN.
    if (watchlistMode === 'in' || watchlistMode === 'out') {
      const { rows: wlRows } = await pool.query(
        'SELECT tmdb_id, media_type FROM user_watchlist WHERE user_id = $1',
        [req.user.id]
      );
      const wlTypes = wlRows.map(r => r.media_type);
      const wlIds = wlRows.map(r => r.tmdb_id);

      if (watchlistMode === 'in' && wlRows.length === 0) {
        return res.json({
          source: 'local_warehouse',
          page: pageNum,
          limit: limitNum,
          hasMore: false,
          total: 0,
          results: []
        });
      }

      if (wlRows.length > 0) {
        conditions.push(
          `${watchlistMode === 'out' ? 'NOT ' : ''}EXISTS (
             SELECT 1 FROM unnest($${pIdx}::text[], $${pIdx + 1}::int[]) AS w(mt, tid)
             WHERE w.mt = media_type AND w.tid = tmdb_id
           )`
        );
        values.push(wlTypes, wlIds);
        pIdx += 2;
      }
    }

    let orderClause = 'vote_count DESC, bayesian_score DESC';
    if (type === 'trending') {
      orderClause = 'trending_rank ASC, vote_count DESC';
    } else if (sortBy === 'popularity.desc') {
      orderClause = 'popularity DESC, vote_count DESC';
    } else if (sortBy === 'vote_average.desc') {
      orderClause = 'bayesian_score DESC, vote_count DESC';
    } else if (sortBy === 'primary_release_date.desc' || sortBy === 'first_air_date.desc') {
      orderClause = 'release_date DESC NULLS LAST, popularity DESC';
    }

    const whereSql = conditions.length ? `WHERE ${conditions.join(' AND ')}` : '';
    const sql = `
      SELECT *
      FROM local_media_catalog
      ${whereSql}
      ORDER BY ${orderClause}
      LIMIT $${pIdx++} OFFSET $${pIdx++};
    `;
    values.push(limitNum, offset);

    const { rows } = await pool.query(sql, values);

    res.json({
      source: 'local_warehouse',
      page: pageNum,
      limit: limitNum,
      hasMore: rows.length === limitNum,
      timeMs: Math.round(performance.now() - startTimer),
      results: await attachCatalogMetadata(rows.map(mapCatalogRowToTmdbShape), req.user)
    });
  } catch (err) {
    res.status(500).json({ error: err.message, results: [] });
  }
});

/**
 * The complete cast and crew for one title.
 *
 * Read from store when the title has been fetched before; otherwise fetched
 * from TMDB and kept, so the first view of a title pays for it and every later
 * one — and every search for anyone in it — is local.
 */
app.get('/api/media/:type/:tmdbId/credits', requireAuth, async (req, res) => {
  const mediaType = req.params.type === 'tv' ? 'tv' : 'movie';
  const tmdbId = parseInt(req.params.tmdbId, 10);
  if (!tmdbId) return res.status(400).json({ error: 'Bad title id' });

  try {
    const force = req.query.refresh === '1';
    const { directors, cast, crew, departments } = await creditsLib.getCredits(
      mediaType, tmdbId, { force }
    );
    const { rows } = await pool.query(
      'SELECT credits_full_at FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2',
      [mediaType, tmdbId]
    );
    res.setHeader('Cache-Control', 'no-store');
    res.json({
      media_type: mediaType,
      tmdb_id: tmdbId,
      directors,
      cast,
      crew,
      departments,
      counts: {
        directors: directors.length,
        cast: cast.length,
        crew: crew.length,
        total: directors.length + cast.length + crew.length
      },
      hydrated_at: rows.length ? rows[0].credits_full_at : null
    });
  } catch (err) {
    console.error('[CREDITS]', mediaType, tmdbId, err.message);
    res.status(502).json({ error: 'Could not load credits' });
  }
});

// --- TRAILERS ---------------------------------------------------------------
// The trailer is YouTube's, so it is fetched once with yt-dlp and then served
// like any local file. The TV plays it in the normal player — full-screen,
// with Back returning to the title page — and never leaves MediaHub for the
// YouTube app.
const TRAILER_DIR = path.join(__dirname, 'data', 'trailers');
const YTDLP = fs.existsSync(path.join(__dirname, 'bin', 'yt-dlp'))
  ? path.join(__dirname, 'bin', 'yt-dlp')
  : 'yt-dlp';
const trailerJobs = new Map();

function trailerFile(mediaType, tmdbId) {
  return path.join(TRAILER_DIR, `${mediaType}-${tmdbId}.mp4`);
}

async function trailerKeyFor(mediaType, tmdbId) {
  const { rows } = await pool.query(
    'SELECT youtube_trailer_key FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2 LIMIT 1',
    [mediaType, tmdbId]
  );
  return rows.length ? rows[0].youtube_trailer_key : null;
}

/** Trims the trailer cache so a long browsing session cannot fill the disk. */
async function pruneTrailers() {
  try {
    const keep = 60;
    const entries = (await fs.promises.readdir(TRAILER_DIR))
      .filter((f) => f.endsWith('.mp4'));
    if (entries.length <= keep) return;
    const withTimes = [];
    for (const name of entries) {
      const full = path.join(TRAILER_DIR, name);
      const stat = await fs.promises.stat(full).catch(() => null);
      if (stat) withTimes.push({ full, mtime: stat.mtimeMs });
    }
    withTimes.sort((a, b) => b.mtime - a.mtime);
    for (const old of withTimes.slice(keep)) {
      await fs.promises.unlink(old.full).catch(() => {});
    }
  } catch (_) {}
}

function downloadTrailer(mediaType, tmdbId) {
  const key = `${mediaType}-${tmdbId}`;
  if (trailerJobs.has(key)) return trailerJobs.get(key);
  const job = (async () => {
    const ytKey = await trailerKeyFor(mediaType, tmdbId);
    if (!ytKey) throw new Error('no trailer key');
    await fs.promises.mkdir(TRAILER_DIR, { recursive: true });
    const out = trailerFile(mediaType, tmdbId);
    const tmp = `${out}.part.mp4`;
    await execFileP(YTDLP, [
      '-f', 'bv*[height<=1080][ext=mp4]+ba[ext=m4a]/b[height<=1080][ext=mp4]/b[height<=1080]/b',
      '--merge-output-format', 'mp4',
      '--no-playlist',
      '-o', tmp,
      `https://www.youtube.com/watch?v=${ytKey}`
    ], { timeout: 180000, maxBuffer: 4 * 1024 * 1024 });
    await fs.promises.rename(tmp, out);
    pruneTrailers();
    return out;
  })().finally(() => {
    setTimeout(() => trailerJobs.delete(key), 5000);
  });
  trailerJobs.set(key, job);
  return job;
}

// Starts (or joins) the fetch. Answers straight away either way.
app.post('/api/trailer/:type/:tmdbId/prepare', requireAuth, async (req, res) => {
  const mediaType = req.params.type === 'tv' ? 'tv' : 'movie';
  const tmdbId = parseInt(req.params.tmdbId, 10);
  if (!tmdbId) return res.status(400).json({ error: 'Bad title id' });
  const file = trailerFile(mediaType, tmdbId);
  if (fs.existsSync(file)) {
    return res.json({ ready: true, url: `/api/trailer/${mediaType}/${tmdbId}` });
  }
  downloadTrailer(mediaType, tmdbId).catch((err) => {
    console.error('[TRAILER]', mediaType, tmdbId, err.message);
  });
  res.status(202).json({ ready: false });
});

// Serves the cached trailer with range support, exactly like the intro videos.
app.get('/api/trailer/:type/:tmdbId', requireAuthOrShare, (req, res) => {
  const mediaType = req.params.type === 'tv' ? 'tv' : 'movie';
  const tmdbId = parseInt(req.params.tmdbId, 10);
  if (!tmdbId) return res.status(400).end();
  const file = trailerFile(mediaType, tmdbId);
  if (!fs.existsSync(file)) return res.status(404).json({ error: 'Trailer not ready' });
  try {
    const stat = fs.statSync(file);
    const range = req.headers.range;
    if (range) {
      const m = /bytes=(\d*)-(\d*)/.exec(range) || [];
      let start = m[1] ? parseInt(m[1], 10) : 0;
      let end = m[2] ? parseInt(m[2], 10) : stat.size - 1;
      if (end >= stat.size) end = stat.size - 1;
      if (start > end) start = 0;
      res.writeHead(206, {
        'Content-Range': `bytes ${start}-${end}/${stat.size}`,
        'Accept-Ranges': 'bytes',
        'Content-Length': end - start + 1,
        'Content-Type': 'video/mp4'
      });
      fs.createReadStream(file, { start, end }).pipe(res);
    } else {
      res.writeHead(200, {
        'Content-Length': stat.size,
        'Accept-Ranges': 'bytes',
        'Content-Type': 'video/mp4'
      });
      fs.createReadStream(file).pipe(res);
    }
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Smart Search (Queries Local Warehouse First + Falls Back/Enriches with Person Filmography)
app.get('/api/search/smart', requireAuth, async (req, res) => {
  const startTimer = performance.now();
  const query = String(req.query.query || '').trim();
  const personIdParam = req.query.personId ? parseInt(req.query.personId, 10) : null;
  const page = Math.max(1, parseInt(req.query.page || '1', 10));
  const limit = Math.min(200, Math.max(20, parseInt(req.query.limit || '100', 10)));
  const offset = (page - 1) * limit;

  try {
    if (personIdParam) {
      // Check local warehouse for credits first, and enrich with TMDB person credits
      const [personDetails, movieCredits, tvCredits] = await Promise.all([
        fetchTmdbCached(`person/${personIdParam}`).catch(() => ({ name: 'Filmography' })),
        fetchTmdbCached(`person/${personIdParam}/movie_credits`).catch(() => ({ cast: [], crew: [] })),
        fetchTmdbCached(`person/${personIdParam}/tv_credits`).catch(() => ({ cast: [], crew: [] }))
      ]);

      const combined = [
        ...(movieCredits.cast || []).map(i => ({ ...i, media_type: 'movie' })),
        ...(movieCredits.crew || []).filter(c => c.job === 'Director' || c.department === 'Directing').map(i => ({ ...i, media_type: 'movie' })),
        ...(tvCredits.cast || []).map(i => ({ ...i, media_type: 'tv' })),
        ...(tvCredits.crew || []).filter(c => c.job === 'Director' || c.department === 'Production').map(i => ({ ...i, media_type: 'tv' }))
      ];

      const seen = new Set();
      const deduped = [];
      for (const item of combined) {
        const key = `${item.media_type}:${item.id}`;
        if (!item.id || seen.has(key)) continue;
        seen.add(key);
        deduped.push({
          ...item,
          weightedRating: computeBayesianScore(item.vote_average, item.vote_count, 400, 6.8)
        });
      }

      deduped.sort((a, b) => (b.vote_count || 0) - (a.vote_count || 0));
      return res.json({
        source: 'local_warehouse',
        matchedPerson: { id: personIdParam, name: personDetails.name },
        results: await attachCatalogMetadata(deduped.slice(0, 120), req.user)
      });
    }

    if (!query) return res.json({ results: [] });

    // 1. Instant Local PostgreSQL Warehouse Search (Title + Cast + Director matching)
    // Folded (lowercased and accent-stripped) so "amelie" finds "Amélie" and
    // "skarsgard" finds "Skarsgård". The indexes are built on the same fold,
    // which is what keeps the trigram lookups fast.
    const cleanQ = query.toLowerCase().normalize('NFD').replace(/[\u0300-\u036f]/g, '');
    // Tier 1: title search. The trigram index finds every matching title, but
    // for a short, common word that can be hundreds of thousands of rows — and
    // sorting all of them costs seconds. So the candidates are first capped to
    // the most-voted 2,000 matches (an index-order scan that stops early), and
    // only that bounded pool is ranked by the exact/prefix/contains tiers. The
    // ranking — and therefore the search results — stay the same for anything
    // a viewer is likely to page through; the cap only trims the long tail of
    // near-unvoted titles.
    const titleSearchRes = await pool.query(
      `SELECT *
       FROM (
         SELECT *
         FROM local_media_catalog
         WHERE is_adult = FALSE
           AND lmc_fold(title) LIKE $1
         ORDER BY vote_count DESC, popularity DESC, tmdb_id ASC
         LIMIT 2000
       ) AS candidates
       ORDER BY
         -- An exact title match leads. Everything else is ordered by how many
         -- people have voted for it, which is what a viewer means by "the
         -- obvious one": a 3,000-vote film called "A Minecraft Movie" belongs
         -- above a 51-vote documentary whose title merely starts with the
         -- word. The old prefix tier buried it seventh.
         CASE WHEN lmc_fold(title) = $2 THEN 0 ELSE 1 END ASC,
         vote_count DESC,
         popularity DESC,
         tmdb_id ASC
       LIMIT $3 OFFSET $4`,
      [`%${cleanQ}%`, cleanQ, limit, offset]
    );

    const localRows = titleSearchRes.rows;

    const localItems = localRows.map(mapCatalogRowToTmdbShape);

    // Tier 1b: people. An actor or director name often matches a handful of
    // titles *about* them, so the title count alone cannot decide whether this
    // is a name query. Ask the local cast/director trigram index (~25 ms)
    // whenever the title hits are thin; that beats TMDB's four network calls.
    // It pages too: a person's filmography is often longer than one screen, so
    // the same OFFSET that walks the title results walks the credits.
    //
    // The "thin" test must look at the whole query, not just this page: page two
    // of a title-rich query arrives with zero title rows on that page, and
    // treating that as thin would bolt unrelated credits onto the end of the
    // results. So on later pages we ask cheaply whether the query has at least
    // 20 title matches at all; only a genuinely thin title set is a name query.
    let titleHits = localItems.length;
    if (page > 1) {
      const richRes = await pool.query(
        `SELECT 1
         FROM local_media_catalog
         WHERE is_adult = FALSE
           AND lmc_fold(title) LIKE $1
         LIMIT 20`,
        [`%${cleanQ}%`]
      ).catch(() => ({ rows: [] }));
      titleHits = richRes.rows.length;
    }

    let peopleItems = [];
    if (titleHits < 20) {
      const peopleRes = await pool.query(
        `SELECT *
         FROM local_media_catalog
         WHERE is_adult = FALSE
           AND lmc_people_text(cast_names, director_names) LIKE ('%' || lmc_fold($1) || '%')
         ORDER BY vote_count DESC, bayesian_score DESC, tmdb_id ASC
         LIMIT $2 OFFSET $3`,
        [query, limit, offset]
      ).catch(() => ({ rows: [] }));
      peopleItems = peopleRes.rows.map(mapCatalogRowToTmdbShape);
    }

    // Merge title and people hits, keeping the first occurrence of each title.
    // If the query matches far more people than titles, it is a name search, so
    // the filmography leads and titles that merely mention them follow.
    let combined = localItems;
    if (peopleItems.length) {
      const seenLocal = new Set();
      combined = [];
      const ordered = peopleItems.length > localItems.length
        ? [...peopleItems, ...localItems]
        : [...localItems, ...peopleItems];
      for (const item of ordered) {
        const mType = item.media_type || (item.first_air_date ? 'tv' : 'movie');
        const key = `${mType}:${item.id}`;
        if (!item.id || seenLocal.has(key)) continue;
        seenLocal.add(key);
        combined.push(item);
      }
    }

    // Title and people matches are authoritative and cheap. Anything thinner
    // falls through to the TMDB hybrid path below for the remaining gap.
    if (combined.length >= 8 || page > 1) {
      return res.json({
        source: 'local_warehouse',
        timeMs: Math.round(performance.now() - startTimer),
        // A full page in either source means there is more to walk. Counting
        // the merged list would under-report: title and people hits overlap, so
        // 40 titles plus 40 credits can merge to 55 rows and still have a page
        // two waiting.
        hasMore: localItems.length === limit || peopleItems.length === limit,
        results: await attachCatalogMetadata(combined, req.user)
      });
    }

    // 2. Hybrid Fallback (If warehouse is still hydrating its 1M+ records)
    const [multiData, personData] = await Promise.all([
      fetchTmdbCached('search/multi', { query }).catch(() => ({ results: [] })),
      fetchTmdbCached('search/person', { query }).catch(() => ({ results: [] }))
    ]);

    const topPerson = (personData.results || [])[0];
    let personCreditsResults = [];
    let matchedPerson = null;

    if (topPerson && topPerson.id && topPerson.name.toLowerCase().includes(cleanQ)) {
      matchedPerson = {
        id: topPerson.id,
        name: topPerson.name,
        department: topPerson.known_for_department || 'Acting'
      };
      const [mCreds, tCreds] = await Promise.all([
        fetchTmdbCached(`person/${topPerson.id}/movie_credits`).catch(() => ({ cast: [], crew: [] })),
        fetchTmdbCached(`person/${topPerson.id}/tv_credits`).catch(() => ({ cast: [], crew: [] }))
      ]);

      personCreditsResults = [
        ...(mCreds.cast || []).map(i => ({ ...i, media_type: 'movie' })),
        ...(mCreds.crew || []).filter(c => c.job === 'Director').map(i => ({ ...i, media_type: 'movie' })),
        ...(tCreds.cast || []).map(i => ({ ...i, media_type: 'tv' }))
      ];
    }

    const directMedia = (multiData.results || []).filter(
      i => i.media_type === 'movie' || i.media_type === 'tv'
    );

    const allItems = [...localItems, ...peopleItems, ...personCreditsResults, ...directMedia];
    const seen = new Set();
    const finalResults = [];

    for (const item of allItems) {
      const mType = item.media_type || (item.first_air_date ? 'tv' : 'movie');
      const key = `${mType}:${item.id}`;
      if (!item.id || seen.has(key)) continue;
      seen.add(key);
      finalResults.push({
        ...item,
        media_type: mType,
        weightedRating: item.weightedRating || computeBayesianScore(item.vote_average, item.vote_count, 300, 6.8)
      });
    }

    finalResults.sort((a, b) => (b.vote_count || 0) - (a.vote_count || 0));

    res.json({
      source: 'hybrid',
      matchedPerson,
      timeMs: Math.round(performance.now() - startTimer),
      results: await attachCatalogMetadata(finalResults.slice(0, 100), req.user)
    });
  } catch (err) {
    res.status(500).json({ error: err.message, results: [] });
  }
});

// --- MULTI-ACCOUNT + MULTI-PROFILE MANAGEMENT ---
// A login can link other accounts (proven by that account's password) and then
// see/manage every profile on every linked account. Profiles are the unit that
// watch history, Continue Watching, My List and recommendations belong to.
const PROFILE_ICONS = [
  'popcorn', 'film', 'tv', 'star', 'rocket', 'heart', 'ghost', 'gamepad',
  'music', 'cat', 'smile', 'crown', 'bolt', 'moon', 'planet', 'sports'
];
const MAX_PROFILES_PER_ACCOUNT = 10;

function normaliseProfileIcon(icon) {
  const clean = String(icon || '').trim().toLowerCase();
  return PROFILE_ICONS.includes(clean) ? clean : 'popcorn';
}
function normaliseAvatarColor(color) {
  const clean = String(color || '').trim();
  return /^#[0-9a-f]{6}$/i.test(clean) ? clean.toLowerCase() : '#e50914';
}
function cleanProfileName(name) {
  return String(name == null ? '' : name).replace(/\s+/g, ' ').trim().slice(0, 24);
}

async function accessibleAccountIds(userId) {
  const { rows } = await pool.query(
    `SELECT $1::int AS id
     UNION
     SELECT linked_user_id FROM user_account_links WHERE owner_user_id = $1`,
    [userId]
  );
  return rows.map((r) => Number(r.id));
}

async function accountIsAccessible(userId, accountId) {
  const target = parseInt(accountId, 10);
  if (!target) return false;
  if (target === Number(userId)) return true;
  const { rows } = await pool.query(
    'SELECT 1 FROM user_account_links WHERE owner_user_id = $1 AND linked_user_id = $2',
    [userId, target]
  );
  return rows.length > 0;
}

async function listAccessibleProfiles(userId, onlyAccountId = null) {
  const ids = onlyAccountId ? [parseInt(onlyAccountId, 10)] : await accessibleAccountIds(userId);
  if (!ids.length) return [];
  const { rows } = await pool.query(
    `SELECT p.id, p.user_id AS account_id, p.profile_name, p.avatar_color, p.avatar_icon,
            p.is_default, p.created_at, COALESCE(p.prefs, '{}'::jsonb) AS prefs,
            u.username AS account_username
       FROM user_profiles p
       JOIN users u ON u.id = p.user_id
      WHERE p.user_id = ANY($1::int[])
      ORDER BY (p.user_id = $2) DESC, LOWER(u.username) ASC, p.id ASC`,
    [ids, Number(userId)]
  );
  return rows;
}

async function listAccessibleAccounts(userId) {
  const ids = await accessibleAccountIds(userId);
  const { rows: accounts } = await pool.query(
    `SELECT u.id, u.username, u.is_admin, (u.id = $2) AS is_current
       FROM users u
      WHERE u.id = ANY($1::int[])
      ORDER BY (u.id = $2) DESC, LOWER(u.username) ASC`,
    [ids, Number(userId)]
  );
  const profiles = await listAccessibleProfiles(userId);
  return accounts.map((a) => ({
    ...a,
    profiles: profiles.filter((p) => Number(p.account_id) === Number(a.id))
  }));
}

async function getProfileWithAccount(profileId) {
  const { rows } = await pool.query(
    `SELECT p.*, u.username AS account_username
       FROM user_profiles p JOIN users u ON u.id = p.user_id
      WHERE p.id = $1`,
    [parseInt(profileId, 10)]
  );
  return rows[0] || null;
}

async function defaultProfileIdForAccount(accountId) {
  const { rows } = await pool.query(
    'SELECT id FROM user_profiles WHERE user_id = $1 ORDER BY is_default DESC, id ASC LIMIT 1',
    [parseInt(accountId, 10)]
  );
  return rows[0] ? rows[0].id : 0;
}

async function currentMePayload(req) {
  const accounts = await listAccessibleAccounts(req.user.id);
  const profiles = accounts.flatMap((a) => a.profiles);
  return {
    user: req.user,
    profiles,
    accounts,
    activeProfileId: req.user.activeProfileId,
    icons: PROFILE_ICONS
  };
}

// --- ACCOUNTS (linked logins) ---
app.get('/api/accounts', requireAuth, async (req, res) => {
  try {
    res.json(await currentMePayload(req));
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/accounts/link', requireAuth, async (req, res) => {
  const username = String(req.body?.username || '').trim();
  const password = String(req.body?.password || '');
  if (!username || !password) return res.status(400).json({ error: 'Enter the other account’s username and password.' });
  try {
    const { rows } = await pool.query(
      'SELECT id, username, password_hash FROM users WHERE LOWER(username) = LOWER($1)',
      [username]
    );
    if (!rows.length) return res.status(404).json({ error: 'No MediaHub account with that username.' });
    const target = rows[0];
    if (Number(target.id) === Number(req.user.id)) {
      return res.status(400).json({ error: 'That is already the account you are signed in to.' });
    }
    const ok = await bcrypt.compare(password, target.password_hash);
    if (!ok) return res.status(401).json({ error: 'That password is not correct.' });

    await pool.query(
      `INSERT INTO user_account_links (owner_user_id, linked_user_id)
       VALUES ($1, $2), ($2, $1)
       ON CONFLICT (owner_user_id, linked_user_id) DO NOTHING`,
      [req.user.id, target.id]
    );
    await logAuditEvent(req, 'ACCOUNT_LINKED', `Linked account "${target.username}" (id ${target.id}) to this login.`);
    res.json({ success: true, ...(await currentMePayload(req)) });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/accounts/unlink', requireAuth, async (req, res) => {
  const targetId = parseInt(req.body?.userId, 10);
  if (!targetId) return res.status(400).json({ error: 'Which account should be unlinked?' });
  if (targetId === Number(req.user.id)) {
    return res.status(400).json({ error: 'You cannot unlink the account you are currently signed in to.' });
  }
  try {
    const { rows } = await pool.query('SELECT username FROM users WHERE id = $1', [targetId]);
    if (!rows.length) return res.status(404).json({ error: 'Account not found.' });
    await pool.query(
      `DELETE FROM user_account_links
        WHERE (owner_user_id = $1 AND linked_user_id = $2)
           OR (owner_user_id = $2 AND linked_user_id = $1)`,
      [req.user.id, targetId]
    );
    await logAuditEvent(req, 'ACCOUNT_UNLINKED', `Unlinked account "${rows[0].username}" (id ${targetId}).`);
    res.json({ success: true, ...(await currentMePayload(req)) });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/accounts/switch', requireAuth, async (req, res) => {
  const targetId = parseInt(req.body?.userId, 10);
  if (!targetId) return res.status(400).json({ error: 'Which account do you want to use?' });
  try {
    if (!(await accountIsAccessible(req.user.id, targetId))) {
      return res.status(403).json({ error: 'Link that account first.' });
    }
    let profileId = parseInt(req.body?.profileId, 10) || 0;
    if (profileId) {
      const prof = await getProfileWithAccount(profileId);
      if (!prof || Number(prof.user_id) !== targetId) return res.status(404).json({ error: 'Profile not found on that account.' });
    } else {
      profileId = await defaultProfileIdForAccount(targetId);
    }
    const token = req.cookies[SESSION_COOKIE];
    await pool.query(
      'UPDATE user_sessions SET user_id = $1, active_profile_id = $2 WHERE token = $3',
      [targetId, profileId, token]
    );
    const fresh = await getUserFromRequest(req);
    res.json({ success: true, ...(await currentMePayload({ ...req, user: fresh })) });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- USER PROFILES ROUTES ---
app.get('/api/profiles', requireAuth, async (req, res) => {
  try {
    let only = null;
    if (req.query.userId !== undefined) {
      only = parseInt(req.query.userId, 10);
      if (!(await accountIsAccessible(req.user.id, only))) {
        return res.status(403).json({ error: 'That account is not linked to this login.' });
      }
    }
    const profiles = await listAccessibleProfiles(req.user.id, only);
    res.json({ profiles, activeProfileId: req.user.activeProfileId, icons: PROFILE_ICONS });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/profiles', requireAuth, async (req, res) => {
  const profileName = cleanProfileName(req.body?.profileName);
  const avatarColor = normaliseAvatarColor(req.body?.avatarColor);
  const avatarIcon = normaliseProfileIcon(req.body?.avatarIcon);
  const accountId = parseInt(req.body?.userId, 10) || Number(req.user.id);
  if (!profileName) return res.status(400).json({ error: 'Profile name is required' });
  try {
    if (!(await accountIsAccessible(req.user.id, accountId))) {
      return res.status(403).json({ error: 'That account is not linked to this login.' });
    }
    const count = await pool.query('SELECT COUNT(*)::int AS n FROM user_profiles WHERE user_id = $1', [accountId]);
    if (count.rows[0].n >= MAX_PROFILES_PER_ACCOUNT) {
      return res.status(400).json({ error: `An account can have at most ${MAX_PROFILES_PER_ACCOUNT} profiles.` });
    }
    const hasDefault = await pool.query('SELECT 1 FROM user_profiles WHERE user_id = $1 AND is_default = TRUE LIMIT 1', [accountId]);
    const { rows } = await pool.query(
      `INSERT INTO user_profiles (user_id, profile_name, avatar_color, avatar_icon, is_default)
       VALUES ($1, $2, $3, $4, $5) RETURNING *`,
      [accountId, profileName, avatarColor, avatarIcon, hasDefault.rows.length === 0]
    );
    const account = await pool.query('SELECT username FROM users WHERE id = $1', [accountId]);
    res.json({
      profile: { ...rows[0], account_id: accountId, account_username: account.rows[0]?.username || '' },
      ...(await currentMePayload(req))
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.patch('/api/profiles/:id', requireAuth, async (req, res) => {
  const profileId = parseInt(req.params.id, 10);
  try {
    const prof = await getProfileWithAccount(profileId);
    if (!prof) return res.status(404).json({ error: 'Profile not found' });
    if (!(await accountIsAccessible(req.user.id, prof.user_id))) {
      return res.status(403).json({ error: 'That profile belongs to an account that is not linked.' });
    }
    const nextName = req.body?.profileName !== undefined ? cleanProfileName(req.body.profileName) : prof.profile_name;
    if (!nextName) return res.status(400).json({ error: 'Profile name cannot be empty' });
    const nextColor = req.body?.avatarColor !== undefined ? normaliseAvatarColor(req.body.avatarColor) : prof.avatar_color;
    const nextIcon = req.body?.avatarIcon !== undefined ? normaliseProfileIcon(req.body.avatarIcon) : prof.avatar_icon;
    const { rows } = await pool.query(
      `UPDATE user_profiles
          SET profile_name = $1, avatar_color = $2, avatar_icon = $3
        WHERE id = $4 RETURNING *`,
      [nextName, nextColor, nextIcon, profileId]
    );
    res.json({ profile: { ...rows[0], account_id: prof.user_id, account_username: prof.account_username } });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Per-profile preferences. The TV remembers things like the search mode here,
// not on the device, so two televisions signed into the same profile agree and
// a different profile can make a different choice.
app.get('/api/profiles/:id/preferences', requireAuth, async (req, res) => {
  const profileId = parseInt(req.params.id, 10);
  try {
    const prof = await getProfileWithAccount(profileId);
    if (!prof) return res.status(404).json({ error: 'Profile not found' });
    if (!(await accountIsAccessible(req.user.id, prof.user_id))) {
      return res.status(403).json({ error: 'That profile belongs to an account that is not linked.' });
    }
    res.json({ profileId, prefs: prof.prefs || {} });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/profiles/:id/preferences', requireAuth, async (req, res) => {
  const profileId = parseInt(req.params.id, 10);
  const incoming = req.body?.prefs && typeof req.body.prefs === 'object'
    ? req.body.prefs
    : req.body;
  if (!incoming || typeof incoming !== 'object' || Array.isArray(incoming)) {
    return res.status(400).json({ error: 'Send a preferences object.' });
  }
  try {
    const prof = await getProfileWithAccount(profileId);
    if (!prof) return res.status(404).json({ error: 'Profile not found' });
    if (!(await accountIsAccessible(req.user.id, prof.user_id))) {
      return res.status(403).json({ error: 'That profile belongs to an account that is not linked.' });
    }
    // Merge rather than replace, so an older client that knows only one
    // preference cannot wipe the others.
    const { rows } = await pool.query(
      `UPDATE user_profiles
          SET prefs = COALESCE(prefs, '{}'::jsonb) || $1::jsonb
        WHERE id = $2
        RETURNING COALESCE(prefs, '{}'::jsonb) AS prefs`,
      [JSON.stringify(incoming), profileId]
    );
    res.json({ success: true, profileId, prefs: rows[0]?.prefs || {} });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/profiles/switch', requireAuth, async (req, res) => {
  const profileId = parseInt(req.body?.profileId, 10);
  try {
    const prof = await getProfileWithAccount(profileId);
    if (!prof) return res.status(404).json({ error: 'Profile not found' });
    if (!(await accountIsAccessible(req.user.id, prof.user_id))) {
      return res.status(403).json({ error: 'That profile belongs to an account that is not linked.' });
    }
    const token = req.cookies[SESSION_COOKIE];
    await pool.query(
      'UPDATE user_sessions SET user_id = $1, active_profile_id = $2 WHERE token = $3',
      [prof.user_id, prof.id, token]
    );
    const fresh = await getUserFromRequest(req);
    res.json({
      success: true,
      activeProfileId: prof.id,
      profileName: prof.profile_name,
      accountId: prof.user_id,
      accountUsername: prof.account_username,
      ...(await currentMePayload({ ...req, user: fresh }))
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.delete('/api/profiles/:id', requireAuth, async (req, res) => {
  const profId = parseInt(req.params.id, 10);
  try {
    const prof = await getProfileWithAccount(profId);
    if (!prof) return res.status(404).json({ error: 'Profile not found' });
    if (!(await accountIsAccessible(req.user.id, prof.user_id))) {
      return res.status(403).json({ error: 'That profile belongs to an account that is not linked.' });
    }
    if (prof.is_default) return res.status(400).json({ error: 'Cannot delete the primary default profile' });

    await pool.query('DELETE FROM watch_progress WHERE profile_id = $1', [profId]);
    await pool.query('DELETE FROM user_watchlist WHERE profile_id = $1', [profId]);
    await pool.query('DELETE FROM user_profiles WHERE id = $1', [profId]);

    // If the session was using the deleted profile, fall back to the account default.
    if (Number(req.user.activeProfileId) === profId) {
      const fallback = await defaultProfileIdForAccount(req.user.id);
      await pool.query('UPDATE user_sessions SET active_profile_id = $1 WHERE token = $2', [
        fallback,
        req.cookies[SESSION_COOKIE]
      ]);
    }
    res.json({ success: true, ...(await currentMePayload(req)) });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- CUSTOM WATCH STATISTICS ("WRAPPED" DASHBOARD) ---
app.get('/api/stats/wrapped', requireAuth, async (req, res) => {
  try {
    const profId = req.user.activeProfileId;
    const { rows: history } = await pool.query(
      `SELECT tmdb_id, media_type, season_number, episode_number, title,
              current_time_sec, total_duration_sec, updated_at
       FROM watch_progress
       WHERE user_id = $1 AND profile_id = $2
       ORDER BY updated_at DESC`,
      [req.user.id, profId]
    );

    const { rows: watchlist } = await pool.query(
      'SELECT COUNT(*) as count FROM user_watchlist WHERE user_id = $1 AND profile_id = $2',
      [req.user.id, profId]
    );

    let totalSecondsWatched = 0;
    let moviesCount = 0;
    let episodesCount = 0;
    let completedCount = 0;
    const activeDays = new Set();

    for (const item of history) {
      const sec = parseFloat(item.current_time_sec) || 0;
      const dur = parseFloat(item.total_duration_sec) || 0;
      totalSecondsWatched += sec;
      if (item.media_type === 'movie') moviesCount++;
      else episodesCount++;
      if (dur > 0 && sec / dur >= 0.85) completedCount++;
      if (item.updated_at) activeDays.add(new Date(item.updated_at).toISOString().slice(0, 10));
    }

    res.json({
      totalHours: (totalSecondsWatched / 3600).toFixed(1),
      totalMinutes: Math.round(totalSecondsWatched / 60),
      moviesWatched: moviesCount,
      episodesWatched: episodesCount,
      completedTitles: completedCount,
      watchlistSize: parseInt(watchlist[0]?.count || '0', 10),
      activeDaysCount: activeDays.size,
      topTitles: history.slice(0, 5).map(h => ({
        title: h.title,
        mediaType: h.media_type,
        minutes: Math.round((h.current_time_sec || 0) / 60)
      }))
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// ============================================================================
// MULTI-DRIVE STORAGE SCANNER, SEGMENTED TELEMETRY & ADMIN WAREHOUSE CONTROLS
// ============================================================================
function computeDirectorySizeBytes(dirPath, maxDepth = 3, currentDepth = 0) {
  if (!dirPath || !fs.existsSync(dirPath) || currentDepth > maxDepth) return 0;
  let total = 0;
  try {
    const entries = fs.readdirSync(dirPath, { withFileTypes: true });
    for (const entry of entries) {
      const full = path.join(dirPath, entry.name);
      if (entry.isSymbolicLink()) continue;
      if (entry.isDirectory()) {
        total += computeDirectorySizeBytes(full, maxDepth, currentDepth + 1);
      } else if (entry.isFile()) {
        try { total += fs.statSync(full).size; } catch (_) {}
      }
    }
  } catch (_) {}
  return total;
}

function getSystemMountedDrivesLinux() {
  return new Promise((resolve) => {
    execFile('df', ['-kP'], { timeout: 3000 }, (err, stdout) => {
      if (err || !stdout) return resolve([]);
      const lines = stdout.trim().split('\n').slice(1);
      const mounts = [];
      for (const line of lines) {
        const parts = line.trim().split(/\s+/);
        if (parts.length < 6) continue;
        const fsName = parts[0];
        const totalKb = parseInt(parts[1], 10) || 0;
        const usedKb = parseInt(parts[2], 10) || 0;
        const availKb = parseInt(parts[3], 10) || 0;
        const mountPoint = parts.slice(5).join(' ');

        if (/^(tmpfs|devtmpfs|udev|overlay|squashfs|efivarfs)/i.test(fsName)) continue;
        if (/^\/(proc|sys|dev|run|boot\/efi|snap)/.test(mountPoint)) continue;
        if (totalKb < 500 * 1024) continue;

        mounts.push({
          filesystem: fsName,
          mountPoint,
          totalBytes: totalKb * 1024,
          usedBytes: usedKb * 1024,
          freeBytes: availKb * 1024
        });
      }
      resolve(mounts);
    });
  });
}

async function buildMultiDriveTelemetry() {
  const driveSettings = await getStorageDriveSettings();
  const customDrives = Array.isArray(driveSettings.customDrives) ? driveSettings.customDrives : [];

  let dbSizeBytes = 0;
  try {
    const dbSizeRes = await pool.query('SELECT pg_database_size(current_database())::bigint AS size');
    dbSizeBytes = Number(dbSizeRes.rows[0]?.size || 0);
  } catch (_) {}

  const osMounts = await getSystemMountedDrivesLinux();
  const reportedDrives = [];
  const seenMountPoints = new Set();

  // 1. Evaluate all configured/custom download drives first
  for (const cd of customDrives) {
    const checkPath = fs.existsSync(cd.hostPath) ? cd.hostPath : '/';
    let totalBytes = 0;
    let freeBytes = 0;
    let usedBytes = 0;

    if (fs.statfsSync) {
      try {
        const st = fs.statfsSync(checkPath);
        totalBytes = st.blocks * st.bsize;
        freeBytes = st.bavail * st.bsize;
        usedBytes = Math.max(0, totalBytes - freeBytes);
      } catch (_) {}
    }

    const downloadsBytes = fs.existsSync(cd.hostPath) ? computeDirectorySizeBytes(cd.hostPath) : 0;
    const isRootDrive = cd.id === 'primary' || cd.hostPath.startsWith('/root') || cd.hostPath === '/';
    const dbBytesForThisDrive = isRootDrive ? dbSizeBytes : 0;
    const otherUsedBytes = Math.max(0, usedBytes - downloadsBytes - dbBytesForThisDrive);

    seenMountPoints.add(cd.hostPath);
    reportedDrives.push({
      id: cd.id || crypto.randomBytes(3).toString('hex'),
      label: cd.label || cd.hostPath,
      hostPath: cd.hostPath,
      qbitPath: cd.qbitPath || cd.hostPath,
      isDefault: Boolean(cd.isDefault),
      isOnline: fs.existsSync(cd.hostPath),
      totalBytes,
      usedBytes,
      freeBytes,
      downloadsBytes,
      databaseBytes: dbBytesForThisDrive,
      otherUsedBytes,
      usedPercent: totalBytes > 0 ? Math.round((usedBytes / totalBytes) * 100) : 0
    });
  }

  // 2. Append any auto-detected external drives (/mnt/*, /media/*) not yet in customDrives
  for (const m of osMounts) {
    const alreadyCovered = reportedDrives.some(d =>
      d.hostPath === m.mountPoint || (m.mountPoint === '/' && d.hostPath.startsWith('/root'))
    );
    if (alreadyCovered) continue;

    const dlBytes = computeDirectorySizeBytes(m.mountPoint, 2);
    const otherBytes = Math.max(0, m.usedBytes - dlBytes);
    reportedDrives.push({
      id: `mount_${m.mountPoint.replace(/[^a-z0-9]/gi, '_')}`,
      label: m.mountPoint === '/' ? 'System Root Drive (/)' : `Mounted Drive (${m.mountPoint})`,
      hostPath: m.mountPoint,
      qbitPath: m.mountPoint,
      isDefault: false,
      isOnline: true,
      totalBytes: m.totalBytes,
      usedBytes: m.usedBytes,
      freeBytes: m.freeBytes,
      downloadsBytes: dlBytes,
      databaseBytes: m.mountPoint === '/' ? dbSizeBytes : 0,
      otherUsedBytes: otherBytes,
      usedPercent: m.totalBytes > 0 ? Math.round((m.usedBytes / m.totalBytes) * 100) : 0
    });
  }

  return {
    dbSizeBytes,
    defaultPath: driveSettings.defaultPath || '/root/downloads',
    qbitDefaultPath: driveSettings.qbitDefaultPath || '/downloads',
    drives: reportedDrives
  };
}

// Accessible to authenticated users so the Stream Modal can populate the Drive Selector
app.get('/api/drives', requireAuth, async (req, res) => {
  try {
    const telemetry = await buildMultiDriveTelemetry();
    res.json(telemetry);
  } catch (err) {
    res.status(500).json({ error: err.message, drives: [] });
  }
});

app.post('/api/admin/drives', requireAdmin, async (req, res) => {
  const { label, hostPath, qbitPath, isDefault } = req.body;
  if (!label || !hostPath) {
    return res.status(400).json({ error: 'Drive label and host mount path are required.' });
  }

  try {
    const cleanHost = String(hostPath).trim();
    const cleanQbit = String(qbitPath || hostPath).trim();
    if (!fs.existsSync(cleanHost)) {
      fs.mkdirSync(cleanHost, { recursive: true });
    }

    const current = await getStorageDriveSettings();
    const drives = Array.isArray(current.customDrives) ? [...current.customDrives] : [];
    const newId = `drv_${Date.now().toString(36)}`;

    if (isDefault) {
      drives.forEach(d => { d.isDefault = false; });
      current.defaultPath = cleanHost;
      current.qbitDefaultPath = cleanQbit;
    }

    drives.push({
      id: newId,
      label: String(label).trim(),
      hostPath: cleanHost,
      qbitPath: cleanQbit,
      isDefault: Boolean(isDefault)
    });

    current.customDrives = drives;
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('storage_drives', $1, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(current)]
    );

    await logAuditEvent(req, 'DRIVE_CONFIGURED', `Added storage drive "${label}" (${cleanHost})`);
    res.json({ success: true, storageDrives: current });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/admin/drives/default', requireAdmin, async (req, res) => {
  const { driveId } = req.body;
  try {
    const current = await getStorageDriveSettings();
    const drives = Array.isArray(current.customDrives) ? [...current.customDrives] : [];
    const target = drives.find(d => d.id === driveId);
    if (!target) return res.status(404).json({ error: 'Drive not found in configured list.' });

    drives.forEach(d => { d.isDefault = (d.id === driveId); });
    current.defaultPath = target.hostPath;
    current.qbitDefaultPath = target.qbitPath || target.hostPath;
    current.customDrives = drives;

    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('storage_drives', $1, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(current)]
    );

    await logAuditEvent(req, 'DEFAULT_DRIVE_CHANGED', `Set default download drive to "${target.label}" (${target.hostPath})`);
    res.json({ success: true, storageDrives: current });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.delete('/api/admin/drives/:id', requireAdmin, async (req, res) => {
  try {
    const current = await getStorageDriveSettings();
    let drives = Array.isArray(current.customDrives) ? [...current.customDrives] : [];
    drives = drives.filter(d => d.id !== req.params.id);
    if (!drives.length) {
      drives.push({ id: 'primary', label: 'Primary Server Drive', hostPath: '/root/downloads', qbitPath: '/downloads', isDefault: true });
    }
    if (!drives.some(d => d.isDefault)) {
      drives[0].isDefault = true;
      current.defaultPath = drives[0].hostPath;
      current.qbitDefaultPath = drives[0].qbitPath;
    }
    current.customDrives = drives;

    await pool.query(
      `UPDATE system_settings SET value = $1, updated_at = CURRENT_TIMESTAMP WHERE key = 'storage_drives'`,
      [JSON.stringify(current)]
    );
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- ADMIN WAREHOUSE CONTROL ENDPOINTS ---
app.get('/api/admin/warehouse/status', requireAdmin, async (req, res) => {
  await refreshWarehouseCounts();
  // Two different things are called "hydration" and the panel must not
  // confuse them: `warehouseState` is the one-off import of core metadata
  // (`is_hydrated`), while the background worker is still filling in full
  // credits, vote data and studio links across the same 1.5M rows. The panel
  // was showing "100% hydrated" from the first and nothing at all about the
  // second, which is where the real work is happening.
  const hydratorStats = await hydrator.stats().catch(() => null);
  res.json({ ...warehouseState, hydrator: hydratorStats });
});

// Pause, resume or restart the background metadata worker. Separate from the
// warehouse import controls: those govern the one-off `is_hydrated` pass, and
// with that complete they no longer do anything useful.
app.post('/api/admin/hydrator/control', requireAdmin, async (req, res) => {
  const action = String(req.body?.action || '');
  try {
    if (action === 'pause') {
      hydrator.pause();
    } else if (action === 'resume') {
      hydrator.resume();
      if (!hydrator.running) hydrator.start();
    } else if (action === 'toggle') {
      // One control for the card: pause what is running, start what is not.
      if (!hydrator.running) hydrator.start();
      else if (hydrator.paused) hydrator.resume();
      else hydrator.pause();
    } else if (action === 'speed') {
      // Requests per second is the real control; gapMs is kept for old clients.
      if (req.body?.rate !== undefined) {
        const rate = Number(req.body.rate);
        if (!Number.isFinite(rate) || rate < 0.5 || rate > 40) {
          return res.status(400).json({ error: 'rate must be between 0.5 and 40 requests per second' });
        }
        await hydrator.setRate(rate);
      } else if (req.body?.gapMs !== undefined) {
        const gapMs = Number(req.body.gapMs);
        if (!Number.isFinite(gapMs) || gapMs < 100 || gapMs > 10_000) {
          return res.status(400).json({ error: 'gapMs must be between 100 and 10000' });
        }
        await hydrator.setGapMs(gapMs);
      } else {
        return res.status(400).json({ error: 'Send a rate (requests per second) or a gapMs' });
      }
    } else if (action === 'restart') {
      hydrator.pause();
      // Wait for the old loop to leave rather than sleeping a guessed amount:
      // starting a second loop while the first is still asleep doubles the rate.
      await hydrator.stop();
      hydrator.start();
    } else {
      return res.status(400).json({ error: 'action must be toggle, pause, resume, restart or speed' });
    }
    const detail = action === 'speed'
      ? `${hydrator.ratePerSec} req/s (up to ${hydrator.concurrency} in flight)`
      : action;
    await logAuditEvent(req, 'HYDRATOR_CONTROL', `Background metadata worker: ${detail}`);
    res.json({ success: true, hydrator: await hydrator.stats() });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/admin/warehouse/sync-full', requireAdmin, async (req, res) => {
  const { downloadExports = true, concurrency = 12, batchDelayMs = 50 } = req.body || {};
  warehouseState.concurrency = Math.min(24, Math.max(1, parseInt(concurrency, 10) || 12));
  warehouseState.batchDelayMs = Math.max(25, parseInt(batchDelayMs, 10) || 50);

  if (warehouseState.isRunning) {
    warehouseState.isPaused = false;
    return res.json({ success: true, message: 'Warehouse worker is already running.', state: warehouseState });
  }

  runWarehouseHydrationWorker({ downloadExportsFirst: Boolean(downloadExports) });
  await logAuditEvent(req, 'WAREHOUSE_FULL_SYNC', `Triggered full TMDB warehouse sync (exports=${Boolean(downloadExports)})`);
  res.json({ success: true, message: 'Full warehouse ingestion & hydration worker started.', state: warehouseState });
});

app.post('/api/admin/warehouse/sync-hourly', requireAdmin, async (req, res) => {
  if (warehouseState.isRunning) {
    return res.status(409).json({ error: 'Pause or stop the active bulk sync worker before forcing an incremental update.' });
  }
  const result = await runHourlyIncrementalSync();
  await logAuditEvent(req, 'WAREHOUSE_HOURLY_SYNC', `Forced hourly incremental sync (${result.updatedCount || 0} updated)`);
  res.json(result);
});

app.post('/api/admin/warehouse/control', requireAdmin, async (req, res) => {
  const { action, concurrency, batchDelayMs } = req.body;
  if (concurrency !== undefined) warehouseState.concurrency = Math.min(24, Math.max(1, parseInt(concurrency, 10) || 12));
  if (batchDelayMs !== undefined) warehouseState.batchDelayMs = Math.max(25, parseInt(batchDelayMs, 10) || 50);

  if (action === 'pause') {
    if (!warehouseState.isRunning) {
      return res.json({ success: true, message: 'The import is idle; there is nothing to pause.', state: warehouseState });
    }
    warehouseState.isPaused = true;
    warehouseState.currentPhase = 'Paused by Administrator';
  } else if (action === 'resume') {
    warehouseState.isPaused = false;
    if (!warehouseState.isRunning) {
      runWarehouseHydrationWorker({ downloadExportsFirst: false });
    }
  } else if (action === 'cancel') {
    warehouseState.cancelRequested = true;
    warehouseState.isPaused = false;
  }
  res.json({ success: true, state: warehouseState });
});

app.post('/api/admin/warehouse/vacuum', requireAdmin, async (req, res) => {
  try {
    await pool.query('VACUUM ANALYZE local_media_catalog;');
    await logAuditEvent(req, 'WAREHOUSE_VACUUM', 'Executed VACUUM ANALYZE on local_media_catalog');
    res.json({ success: true, message: 'PostgreSQL Warehouse table vacuumed and B-Tree/GIN indexes optimised.' });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/admin/warehouse/purge', requireAdmin, async (req, res) => {
  if (!req.user.isMasterAdmin) {
    return res.status(403).json({ error: `Only master administrator "${CONFIG.masterAdminUsername}" can purge the local media catalog.` });
  }
  try {
    warehouseState.cancelRequested = true;
    await pool.query('TRUNCATE TABLE local_media_catalog;');
    await refreshWarehouseCounts();
    await logAuditEvent(req, 'WAREHOUSE_PURGED', 'Purged local_media_catalog table');
    res.json({ success: true, message: 'Local media warehouse purged.' });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- RBAC ADMIN, SERVER HEALTH, CLEANUP & INVITE ROUTES ---
app.get('/api/admin/metrics', requireAdmin, async (req, res) => {
  try {
    const [dbCount, userCount, sessionCount, permCount] = await Promise.all([
      pool.query('SELECT COUNT(*) as count FROM torrent_streams'),
      pool.query('SELECT COUNT(*) as count FROM users'),
      pool.query('SELECT COUNT(*) as count FROM user_sessions WHERE expires_at > CURRENT_TIMESTAMP'),
      pool.query('SELECT COUNT(*) as count FROM permanent_torrents')
    ]);
    await refreshWarehouseCounts();
    res.json({
      totalTorrents: parseInt(dbCount.rows[0].count, 10),
      totalUsers: parseInt(userCount.rows[0].count, 10),
      activeSessions: parseInt(sessionCount.rows[0].count, 10),
      permanentTorrents: parseInt(permCount.rows[0].count, 10),
      warehouseTotal: warehouseState.totalCatalogCount,
      warehouseHydrated: warehouseState.hydratedCount,
      activeIndexers: isProwlarrConfigured() ? 'Configured' : 'Not configured'
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/admin/server-health', requireAdmin, async (req, res) => {
  try {
    const totalMem = os.totalmem();
    const freeMem = os.freemem();
    const usedMem = totalMem - freeMem;
    const loadAvg = os.loadavg();
    const cpuCount = os.cpus().length || 1;
    const cpuPercent = Math.min(100, Math.round((loadAvg[0] / cpuCount) * 100));

    // Read AMD GPU load from the Linux kernel. The iGPU is not always card0,
    // so scan the DRM cards and use the first one that exposes the counter.
    let gpuPercent = 0;
    try {
      for (const entry of fs.readdirSync('/sys/class/drm')) {
        if (!/^card\d+$/.test(entry)) continue;
        try {
          const gpuBusy = fs.readFileSync(`/sys/class/drm/${entry}/device/gpu_busy_percent`, 'utf8');
          gpuPercent = parseInt(gpuBusy.trim(), 10) || 0;
          break;
        } catch (_) {}
      }
    } catch (_) {}

    const storageTelemetry = await buildMultiDriveTelemetry();
    const primaryDrive = storageTelemetry.drives[0] || {
      totalBytes: 0, usedBytes: 0, freeBytes: 0, downloadsBytes: 0,
      databaseBytes: storageTelemetry.dbSizeBytes, otherUsedBytes: 0, usedPercent: 0
    };

    // The Vega 8 exposes gpu_busy_percent for the 3D engine only; VAAPI video
    // work runs on the VCN block and reads 0%. Flag the actual video workload
    // (VAAPI remux encode, verify decode, or a recently-active user stream) so
    // the dashboard can show what is running instead of a misleading 0%.
    let gpuActivity = null;
    if ([...activeRemuxJobs.values()].some((job) => job.status === 'remuxing')) {
      gpuActivity = 'REMUX ENCODE';
    } else if (verifyActive) {
      gpuActivity = 'VERIFY DECODE';
    } else {
      const streamNowMs = Date.now();
      for (const userMap of activeUserStreams.values()) {
        for (const entryMs of userMap.values()) {
          if (streamNowMs - entryMs <= 30000) { gpuActivity = 'STREAMING'; break; }
        }
        if (gpuActivity) break;
      }
    }
    const gpuActive = gpuActivity !== null;

    res.json({
      cpuPercent,
      cpuCores: cpuCount,
      gpuPercent, // NEW: Export the GPU percentage
      gpuActive,
      gpuActivity,
      loadAvg1m: loadAvg[0].toFixed(2),
      ramUsedBytes: usedMem,
      ramTotalBytes: totalMem,
      ramPercent: Math.round((usedMem / totalMem) * 100),
      diskUsedBytes: primaryDrive.usedBytes,
      diskFreeBytes: primaryDrive.freeBytes,
      diskTotalBytes: primaryDrive.totalBytes,
      diskPercent: primaryDrive.usedPercent,
      dbSizeBytes: storageTelemetry.dbSizeBytes,
      drives: storageTelemetry.drives,
      uptimeHours: (os.uptime() / 3600).toFixed(1)
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/admin/users', requireAdmin, async (req, res) => {
  try {
    const { rows } = await pool.query(
      `SELECT id, username, is_admin, discord_username, max_streams, can_delete_permanent, created_at
       FROM users ORDER BY id ASC`
    );
    res.json(
      rows.map(u => ({
        ...u,
        is_admin: u.username.toLowerCase() === CONFIG.masterAdminUsername.toLowerCase() ? true : u.is_admin,
        is_immutable_master: u.username.toLowerCase() === CONFIG.masterAdminUsername.toLowerCase()
      }))
    );
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/admin/users/:id/role', requireAdmin, async (req, res) => {
  const targetId = parseInt(req.params.id, 10);
  const { isAdmin, maxStreams, canDeletePermanent } = req.body;

  try {
    const { rows } = await pool.query('SELECT id, username FROM users WHERE id = $1', [targetId]);
    if (!rows.length) return res.status(404).json({ error: 'User not found' });

    const targetUser = rows[0];
    if (targetUser.username.toLowerCase() === CONFIG.masterAdminUsername.toLowerCase()) {
      return res.status(403).json({
        error: `Master account "${CONFIG.masterAdminUsername}" has hardcoded immunity and cannot be demoted or restricted.`
      });
    }

    if (isAdmin !== undefined) {
      await pool.query('UPDATE users SET is_admin = $1 WHERE id = $2', [Boolean(isAdmin), targetId]);
      await logAuditEvent(req, 'ROLE_CHANGE', `Changed admin status of "${targetUser.username}" to ${Boolean(isAdmin)}`);
    }
    if (maxStreams !== undefined) {
      await pool.query('UPDATE users SET max_streams = $1 WHERE id = $2', [Math.max(1, parseInt(maxStreams, 10) || 3), targetId]);
    }
    if (canDeletePermanent !== undefined) {
      await pool.query('UPDATE users SET can_delete_permanent = $1 WHERE id = $2', [Boolean(canDeletePermanent), targetId]);
    }

    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/admin/audit', requireAdmin, async (req, res) => {
  try {
    const { rows } = await pool.query('SELECT * FROM audit_logs ORDER BY created_at DESC LIMIT 150');
    res.json(rows);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// ============================================================================
// COVER LABELS
// ----------------------------------------------------------------------------
// The TV draws its cover labels from one JSON document, edited at
// /labels.html. Storing it here (rather than baking it into a build) is what
// lets an admin tune a colour and see it on the TV the next time a page opens.
// Every field has a default, so an older document still works after an update.
// ============================================================================
const PLACE_KEYS = ['Home', 'Search', 'Browse', 'My List', 'Downloads', 'Title page', 'Player'];

const LABEL_TYPES = ['NEW', 'IN CINEMAS', 'UPCOMING', 'TOP 10', 'OFFLINE', 'IN MY LIST'];

function defaultLabelConfig() {
  const placesFor = (on) => Object.fromEntries(PLACE_KEYS.map((k) => [k, on.includes(k)]));
  return {
    version: 1,
    // The poster's own typography.
    size: 10,
    radius: 3,
    paddingX: 5,
    paddingY: 2,
    gap: 4,
    opacity: 0.92,
    uppercase: true,
    letterSpacing: 0.6,
    shadow: true,
    // Everything top-left unless the editor says otherwise.
    place: 'top-start',
    // Master switches: a place turned off shows no labels at all.
    placesOn: Object.fromEntries(PLACE_KEYS.map((k) => [k, true])),
    order: ['NEW', 'IN CINEMAS', 'UPCOMING', 'TOP 10', 'OFFLINE', 'IN MY LIST'],
    // A label that is true of every card on a page says nothing there.
    hideOnOwnPage: true,
    windows: { newDays: 30, episodeDays: 14, cinemasDays: 45, topTen: 10 },
    // Browse is left out of every list by default: the grid there is meant to
    // read as clean artwork, and the editor's per-place table is where any
    // label is switched back on for it. Browse remains a place, so a tick in
    // the editor is all it takes.
    labels: {
      'NEW': {
        text: 'NEW',
        color: '#059669',
        enabled: true,
        size: 0,
        place: '',
        places: placesFor(['Home', 'Search', 'My List', 'Downloads', 'Title page'])
      },
      'IN CINEMAS': {
        text: 'IN CINEMAS',
        color: '#d97706',
        enabled: true,
        size: 0,
        place: '',
        places: placesFor(['Home', 'Search', 'My List', 'Downloads', 'Title page'])
      },
      'UPCOMING': {
        text: 'UPCOMING',
        color: '#2563eb',
        enabled: true,
        size: 0,
        place: '',
        places: placesFor(['Home', 'Search', 'My List', 'Downloads', 'Title page'])
      },
      'TOP 10': {
        text: 'TOP 10',
        color: '#db2777',
        enabled: true,
        size: 0,
        place: '',
        places: placesFor(['Home'])
      },
      'OFFLINE': {
        text: 'OFFLINE',
        color: '#e50914',
        enabled: true,
        size: 0,
        place: '',
        places: placesFor(['Home', 'Search', 'My List'])
      },
      'IN MY LIST': {
        text: 'IN MY LIST',
        color: '#7c3aed',
        enabled: true,
        size: 0,
        place: '',
        places: placesFor(['Home', 'Search', 'Downloads'])
      }
    }
  };
}

function normaliseLabelConfig(raw) {
  const base = defaultLabelConfig();
  if (!raw || typeof raw !== 'object') return base;
  const num = (value, fallback, min, max) => {
    const n = Number(value);
    if (!Number.isFinite(n)) return fallback;
    return Math.min(max, Math.max(min, n));
  };
  const config = {
    ...base,
    version: 1,
    size: num(raw.size, base.size, 8, 26),
    radius: num(raw.radius, base.radius, 0, 18),
    paddingX: num(raw.paddingX, base.paddingX, 0, 24),
    paddingY: num(raw.paddingY, base.paddingY, 0, 14),
    gap: num(raw.gap, base.gap, 0, 20),
    opacity: num(raw.opacity, base.opacity, 0.2, 1),
    letterSpacing: num(raw.letterSpacing, base.letterSpacing, 0, 3),
    uppercase: raw.uppercase !== false,
    shadow: raw.shadow !== false,
    place: ['top-start', 'top-end', 'bottom-start', 'bottom-end'].includes(raw.place) ? raw.place : base.place,
    hideOnOwnPage: raw.hideOnOwnPage !== false,
    placesOn: { ...base.placesOn, ...(raw.placesOn || {}) },
    windows: { ...base.windows, ...(raw.windows || {}) },
    labels: {}
  };
  // Keep any label the document defines that this build does not know about:
  // a newer editor must not lose settings to an older server.
  const keys = new Set([...LABEL_TYPES, ...Object.keys(raw.labels || {})]);
  for (const key of keys) {
    const incoming = (raw.labels || {})[key] || {};
    const fallback = base.labels[key] || {
      text: key,
      color: '#475569',
      enabled: true,
      places: {}
    };
    config.labels[key] = {
      text: typeof incoming.text === 'string' && incoming.text.trim() ? incoming.text.trim().slice(0, 24) : fallback.text,
      color: /^#[0-9a-fA-F]{6}$/.test(String(incoming.color || '')) ? incoming.color : fallback.color,
      enabled: incoming.enabled !== false,
      // 0 means "use the global size"; the same value the TV reads.
      size: num(incoming.size, 0, 0, 26),
      // An empty place means "use the global corner".
      place: ['', 'top-start', 'top-end', 'bottom-start', 'bottom-end'].includes(incoming.place) ? incoming.place : '',
      places: { ...fallback.places, ...(incoming.places || {}) }
    };
  }
  const order = Array.isArray(raw.order) ? raw.order.filter((k) => config.labels[k]) : [];
  for (const key of Object.keys(config.labels)) if (!order.includes(key)) order.push(key);
  config.order = order;
  return config;
}

async function readLabelConfig() {
  const { rows } = await pool.query(
    "SELECT value, updated_at FROM system_settings WHERE key = 'label_config'"
  ).catch(() => ({ rows: [] }));
  if (!rows.length) return { config: defaultLabelConfig(), updatedAt: null };
  return { config: normaliseLabelConfig(rows[0].value), updatedAt: rows[0].updated_at };
}

// The TV reads this on every page open, so it must be a single indexed row.
app.get('/api/labels/config', requireAuth, async (_req, res) => {
  try {
    const { config, updatedAt } = await readLabelConfig();
    res.setHeader('Cache-Control', 'no-store');
    res.json({ config, updatedAt });
  } catch (err) {
    res.status(500).json({ error: err.message, config: defaultLabelConfig() });
  }
});

app.put('/api/admin/labels/config', requireAdmin, async (req, res) => {
  try {
    const config = normaliseLabelConfig(req.body?.config ?? req.body);
    // Keep the previous twenty saves, so nothing is ever lost.
    const { rows } = await pool.query(
      "SELECT value FROM system_settings WHERE key = 'label_config_history'"
    ).catch(() => ({ rows: [] }));
    const history = Array.isArray(rows[0]?.value) ? rows[0].value : [];
    history.unshift({ savedAt: new Date().toISOString(), by: req.user?.username || 'admin', config });
    const trimmed = history.slice(0, 20);
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('label_config_history', $1, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(trimmed)]
    );
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('label_config', $1, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(config)]
    );
    await logAuditEvent(req, 'LABELS_UPDATED', 'Cover label settings saved from the label editor');
    res.json({ success: true, config, history: trimmed.length });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- VISUAL QUESTIONNAIRE ANSWERS ------------------------------------------
// Each questionnaire is a stable id (for example title-page-2026-11-30). The
// page and its data file are immutable once published; answers live here and
// can be resumed from any device.
app.get('/api/questions/:id/answers', requireAuth, async (req, res) => {
  try {
    const { rows } = await pool.query(
      `SELECT answers, notes, complete, updated_at
         FROM questionnaire_answers
        WHERE questionnaire_id = $1 AND user_id = $2`,
      [String(req.params.id), req.user.id]
    );
    res.setHeader('Cache-Control', 'no-store');
    res.json(rows[0] || { answers: {}, notes: {}, complete: false, updated_at: null });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.put('/api/questions/:id/answers', requireAuth, async (req, res) => {
  try {
    const id = String(req.params.id || '').trim().slice(0, 80);
    if (!/^[a-z0-9][a-z0-9-]*$/.test(id)) {
      return res.status(400).json({ error: 'Invalid questionnaire id' });
    }
    const answers = req.body?.answers && typeof req.body.answers === 'object' ? req.body.answers : {};
    const notes = req.body?.notes && typeof req.body.notes === 'object' ? req.body.notes : {};
    const complete = Boolean(req.body?.complete);
    const size = JSON.stringify({ answers, notes }).length;
    if (size > 200000) return res.status(413).json({ error: 'Answers are too large' });
    const { rows } = await pool.query(
      `INSERT INTO questionnaire_answers
         (questionnaire_id, user_id, answers, notes, complete, updated_at)
       VALUES ($1, $2, $3, $4, $5, CURRENT_TIMESTAMP)
       ON CONFLICT (questionnaire_id, user_id)
       DO UPDATE SET answers = EXCLUDED.answers,
                     notes = EXCLUDED.notes,
                     complete = EXCLUDED.complete,
                     updated_at = CURRENT_TIMESTAMP
       RETURNING answers, notes, complete, updated_at`,
      [id, req.user.id, answers, notes, complete]
    );
    res.json({ success: true, ...rows[0] });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/admin/questions/:id/answers', requireAdmin, async (req, res) => {
  try {
    const { rows } = await pool.query(
      `SELECT qa.answers, qa.notes, qa.complete, qa.updated_at, u.username
         FROM questionnaire_answers qa
         JOIN users u ON u.id = qa.user_id
        WHERE qa.questionnaire_id = $1
        ORDER BY qa.updated_at DESC`,
      [String(req.params.id)]
    );
    res.json({ answers: rows });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/admin/labels/history', requireAdmin, async (_req, res) => {
  try {
    const { rows } = await pool.query(
      "SELECT value FROM system_settings WHERE key = 'label_config_history'"
    ).catch(() => ({ rows: [] }));
    res.json({ history: Array.isArray(rows[0]?.value) ? rows[0].value : [] });
  } catch (err) {
    res.status(500).json({ error: err.message, history: [] });
  }
});

app.post('/api/admin/labels/reset', requireAdmin, async (req, res) => {
  try {
    const config = defaultLabelConfig();
    const previous = await readLabelConfig();
    const { rows } = await pool.query(
      "SELECT value FROM system_settings WHERE key = 'label_config_history'"
    ).catch(() => ({ rows: [] }));
    const history = Array.isArray(rows[0]?.value) ? rows[0].value : [];
    history.unshift({ savedAt: new Date().toISOString(), by: req.user?.username || 'admin', config: previous.config });
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('label_config_history', $1, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(history.slice(0, 20))]
    );
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ('label_config', $1, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [JSON.stringify(config)]
    );
    res.json({ success: true, config });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/admin/settings', requireAdmin, async (req, res) => {
  try {
    const { rows } = await pool.query('SELECT key, value FROM system_settings');
    const map = {};
    for (const r of rows) map[r.key] = r.value;
    res.json(map);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/admin/settings', requireAdmin, async (req, res) => {
  const { key, value } = req.body;
  try {
    await pool.query(
      `INSERT INTO system_settings (key, value, updated_at)
       VALUES ($1, $2, CURRENT_TIMESTAMP)
       ON CONFLICT (key) DO UPDATE SET value = EXCLUDED.value, updated_at = CURRENT_TIMESTAMP`,
      [key, JSON.stringify(value)]
    );
    await logAuditEvent(req, 'SETTINGS_UPDATED', `Updated system setting: ${key}`);
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/admin/table/torrents', requireAdmin, async (req, res) => {
  try {
    const { rows } = await pool.query(
      `SELECT t.info_hash, t.release_title, t.size_bytes, t.seeders, t.quality, t.source_indexer, t.last_checked,
              CASE WHEN p.info_hash IS NOT NULL THEN TRUE ELSE FALSE END as is_permanent
       FROM torrent_streams t
       LEFT JOIN permanent_torrents p ON p.info_hash = t.info_hash
       ORDER BY t.last_checked DESC LIMIT 500`
    );
    res.json(rows);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.delete('/api/admin/table/torrents/:hash', requireAdmin, async (req, res) => {
  try {
    await pool.query('DELETE FROM torrent_streams WHERE info_hash = $1', [req.params.hash]);
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/admin/flush', requireAdmin, async (req, res) => {
  try {
    await pool.query('TRUNCATE TABLE torrent_streams');
    await logAuditEvent(req, 'DB_FLUSH', 'Flushed all cached streams from PostgreSQL');
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/admin/invites', requireAdmin, async (req, res) => {
  try {
    await pool.query(
      `UPDATE invite_codes
       SET is_active = FALSE
       WHERE is_active = TRUE AND expires_at IS NOT NULL AND expires_at <= CURRENT_TIMESTAMP`
    );
    const { rows } = await pool.query(
      `SELECT i.code, i.max_uses, i.uses, i.grants_admin, i.is_active, i.expires_at, i.created_at, i.claimed_at,
              u1.username as created_by_username,
              u2.username as claimed_by_username
       FROM invite_codes i
       LEFT JOIN users u1 ON u1.id = i.created_by
       LEFT JOIN users u2 ON u2.id = i.claimed_by
       ORDER BY i.created_at DESC`
    );
    res.json(rows);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/admin/invites', requireAdmin, async (req, res) => {
  try {
    const { customCode, maxUses = 1, grantsAdmin = false, expiresInMinutes = 0 } = req.body;
    const code = customCode && String(customCode).trim()
      ? String(customCode).trim().toUpperCase()
      : `INV-${crypto.randomBytes(4).toString('hex').toUpperCase()}`;

    const mins = parseInt(expiresInMinutes, 10) || 0;
    const expiresAt = mins > 0 ? new Date(Date.now() + mins * 60 * 1000) : null;

    await pool.query(
      `INSERT INTO invite_codes (code, created_by, max_uses, uses, grants_admin, is_active, expires_at)
       VALUES ($1, $2, $3, 0, $4, TRUE, $5)`,
      [code, req.user.id, Math.max(1, parseInt(maxUses, 10) || 1), Boolean(grantsAdmin), expiresAt]
    );

    await logAuditEvent(req, 'INVITE_CREATED', `Generated invite code ${code}`);
    res.json({ success: true, code, expiresAt });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.delete('/api/admin/invites/:code', requireAdmin, async (req, res) => {
  try {
    await pool.query('DELETE FROM invite_codes WHERE code = $1', [req.params.code]);
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- PERMANENT TORRENTS ROUTES ---
app.get('/api/torrents/permanent', requireAuth, async (req, res) => {
  try {
    const { rows } = await pool.query('SELECT * FROM permanent_torrents ORDER BY created_at DESC');
    res.json(rows);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/torrents/permanent', requireAuth, async (req, res) => {
  const { infoHash, tmdbId, mediaType, title, isPermanent } = req.body;
  if (!infoHash) return res.status(400).json({ error: 'Missing infoHash' });
  const cleanHash = String(infoHash).toLowerCase();

  try {
    if (isPermanent) {
      await pool.query(
        `INSERT INTO permanent_torrents (info_hash, tmdb_id, media_type, title, marked_by)
         VALUES ($1, $2, $3, $4, $5)
         ON CONFLICT (info_hash) DO NOTHING`,
        [cleanHash, tmdbId || null, mediaType || 'movie', title || 'Saved Media', req.user.id]
      );
      await logAuditEvent(req, 'TORRENT_PERMANENT', `Marked torrent ${cleanHash.slice(0, 8)} (${title || ''}) as Permanent`);
    } else {
      if (!req.user.isAdmin && !req.user.canDeletePermanent) {
        return res.status(403).json({ error: 'Your account is restricted from removing Permanent status.' });
      }
      await pool.query('DELETE FROM permanent_torrents WHERE info_hash = $1', [cleanHash]);
      await logAuditEvent(req, 'TORRENT_UNPERMANENT', `Removed Permanent protection from ${cleanHash.slice(0, 8)}`);
    }
    downloadsCache = { at: 0, items: [] };
    res.json({ success: true, isPermanent: Boolean(isPermanent) });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// ============================================================================
// DISCOVERY FEEDS & LOCAL-WAREHOUSE-FIRST `/api/tmdb/*` INTERCEPTOR
// ============================================================================
async function fetchTmdbCached(tmdbPath, queryParams = {}) {
  const sortedQuery = Object.keys(queryParams)
    .sort()
    .map(k => `${k}=${queryParams[k]}`)
    .join('&');
  const cacheKey = `${tmdbPath}?${sortedQuery}`;

  const cached = await pool.query(
    'SELECT response_data FROM tmdb_cache WHERE cache_key = $1 AND expires_at > CURRENT_TIMESTAMP',
    [cacheKey]
  );
  if (cached.rows.length) return cached.rows[0].response_data;

  const { data } = await axios.get(`https://api.themoviedb.org/3/${tmdbPath}`, {
    params: { ...queryParams, api_key: CONFIG.tmdbApiKey },
    timeout: 8000
  });

  const expiresAt = new Date(Date.now() + 6 * 60 * 60 * 1000);
  await pool.query(
    `INSERT INTO tmdb_cache (cache_key, response_data, expires_at)
     VALUES ($1, $2, $3)
     ON CONFLICT (cache_key) DO UPDATE SET
       response_data = EXCLUDED.response_data,
       expires_at = EXCLUDED.expires_at`,
    [cacheKey, data, expiresAt]
  );
  return data;
}

// Shared recommendation builder: used by /api/discovery/for-you and the
// unified /api/discovery/rows payload so both surfaces always agree.
async function buildForYouResults(user, { limit = 28 } = {}) {
  const profId = user.activeProfileId;
  const { rows: history } = await pool.query(
    `SELECT tmdb_id, media_type FROM watch_progress
     WHERE user_id = $1 AND profile_id = $2
     ORDER BY updated_at DESC LIMIT 5`,
    [user.id, profId]
  );
  const { rows: watchlist } = await pool.query(
    `SELECT tmdb_id, media_type FROM user_watchlist
     WHERE user_id = $1 AND profile_id = $2
     ORDER BY added_at DESC LIMIT 5`,
    [user.id, profId]
  );

  const seeds = [...history, ...watchlist].slice(0, 6);
  const seen = new Set(seeds.map(s => `${s.media_type}:${s.tmdb_id}`));
  const genreFrequency = new Map();

  for (const seed of seeds) {
    const localSeed = await pool.query(
      'SELECT genre_ids FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2 LIMIT 1',
      [seed.media_type, seed.tmdb_id]
    );
    for (const gId of localSeed.rows[0]?.genre_ids || []) {
      genreFrequency.set(gId, (genreFrequency.get(gId) || 0) + 1);
    }
  }

  const topGenres = [...genreFrequency.entries()]
    .sort((a, b) => b[1] - a[1])
    .slice(0, 3)
    .map(e => e[0]);

  const results = [];

  if (topGenres.length > 0) {
    const { rows: localRecs } = await pool.query(
      `SELECT * FROM local_media_catalog
       WHERE is_adult = FALSE AND genre_ids && $1::int[] AND vote_count >= 1200
       ORDER BY bayesian_score DESC, vote_count DESC
       LIMIT 40`,
      [topGenres]
    );
    for (const r of localRecs) {
      const key = `${r.media_type}:${r.tmdb_id}`;
      if (!seen.has(key)) {
        seen.add(key);
        results.push(mapCatalogRowToTmdbShape(r));
      }
    }
  }

  if (results.length < 20) {
    const { rows: localTop } = await pool.query(
      `SELECT * FROM local_media_catalog
       WHERE is_adult = FALSE AND vote_count >= 3500
       ORDER BY bayesian_score DESC, vote_count DESC
       LIMIT 35`
    );
    for (const r of localTop) {
      const key = `${r.media_type}:${r.tmdb_id}`;
      if (!seen.has(key)) {
        seen.add(key);
        results.push(mapCatalogRowToTmdbShape(r));
      }
    }
  }

  return results.slice(0, limit);
}

/**
 * Cache-first personalisation. Ranks the already-curated daily pool by genre
 * overlap with the profile's recent history/watchlist. No 1.5M-row scans, so
 * `/api/discovery/rows` stays in the low milliseconds.
 */
async function buildForYouFromFeeds(user, feeds, { limit = 40 } = {}) {
  const profId = user.activeProfileId;
  const [historyRes, watchlistRes] = await Promise.all([
    pool.query(
      `SELECT tmdb_id, media_type FROM watch_progress
       WHERE user_id = $1 AND profile_id = $2 ORDER BY updated_at DESC LIMIT 5`,
      [user.id, profId]
    ),
    pool.query(
      `SELECT tmdb_id, media_type FROM user_watchlist
       WHERE user_id = $1 AND profile_id = $2 ORDER BY added_at DESC LIMIT 5`,
      [user.id, profId]
    )
  ]);

  const seeds = [...historyRes.rows, ...watchlistRes.rows].slice(0, 6);
  const seen = new Set(seeds.map((s) => `${s.media_type}:${s.tmdb_id}`));
  const genreFrequency = new Map();

  if (seeds.length) {
    const { rows } = await pool.query(
      `SELECT genre_ids FROM local_media_catalog
       WHERE (media_type, tmdb_id) IN (
         SELECT unnest($1::text[]), unnest($2::int[])
       )`,
      [seeds.map((s) => s.media_type), seeds.map((s) => s.tmdb_id)]
    ).catch(() => ({ rows: [] }));
    for (const row of rows) {
      for (const g of row.genre_ids || []) genreFrequency.set(g, (genreFrequency.get(g) || 0) + 1);
    }
  }

  const topGenres = [...genreFrequency.entries()]
    .sort((a, b) => b[1] - a[1])
    .slice(0, 3)
    .map(([id, weight]) => ({ id, weight }));

  const pool_ = new Map();
  for (const feed of feeds || []) {
    for (const item of feed.items || []) {
      const key = `${item.media_type}:${item.id}`;
      if (!pool_.has(key)) pool_.set(key, item);
    }
  }

  const ranked = [];
  for (const [key, item] of pool_) {
    if (seen.has(key)) continue;
    const genres = Array.isArray(item.genre_ids) ? item.genre_ids : [];
    let overlap = 0;
    for (const g of topGenres) if (genres.includes(g.id)) overlap += g.weight;
    const base = Number(item.weightedRating || item.vote_average || 0);
    const score = base + overlap * 0.55 + Math.log10(Math.max(10, item.vote_count || 10)) * 0.15;
    ranked.push({ item, score });
  }

  ranked.sort((a, b) => b.score - a.score);
  return ranked.slice(0, limit).map((r) => r.item);
}

app.get('/api/discovery/for-you', requireAuth, async (req, res) => {
  try {
    const results = await buildForYouResults(req.user, { limit: 28 });
    res.json({ results });
  } catch (err) {
    res.status(500).json({ error: err.message, results: [] });
  }
});

app.get('/api/discovery/trending-unbiased', requireAuth, async (req, res) => {
  try {
    if (isDiscoveryCacheEnabled()) {
      const cached = await discoveryCron.getCachedFeed(pool, 'trending', { limit: 40 });
      if (cached && cached.results.length) {
        return res.json({
          source: 'discovery_cache',
          feed: 'trending',
          cached_at: cached.updatedAt,
          results: cached.results
        });
      }
    }

    const { rows } = await pool.query(
      `SELECT * FROM local_media_catalog
       WHERE trending_rank < 999999 AND vote_count >= 150
       ORDER BY trending_rank ASC, bayesian_score DESC
       LIMIT 40`
    );
    if (rows.length >= 10) {
      return res.json({ results: rows.map(mapCatalogRowToTmdbShape) });
    }

    const tmdbTrending = await fetchTmdbCached('trending/all/week');
    const rawList = (tmdbTrending.results || []).filter(
      i => (i.media_type === 'movie' || i.media_type === 'tv') && (i.vote_count || 0) >= 200
    );
    const unbiased = rawList
      .map(item => ({
        ...item,
        weightedRating: computeBayesianScore(item.vote_average, item.vote_count, 500, 6.8)
      }))
      .sort((a, b) => (b.weightedRating || 0) - (a.weightedRating || 0));

    res.json({ results: unbiased });
  } catch (err) {
    res.status(500).json({ error: err.message, results: [] });
  }
});

// --- CURATED DISCOVERY FEEDS (DAILY 04:00 TMDB CACHE) ---
// These endpoints intentionally read only from hubdb_test's cache tables.
// They are the stable contract for the TV/Android UI and any future client.
app.get('/api/discovery/curated', requireAuth, async (_req, res) => {
  if (!isDiscoveryCacheEnabled()) {
    return res.status(503).json({ error: 'Discovery cache is not enabled in this environment.', feeds: [] });
  }
  try {
    const feeds = await discoveryCron.listFeedStatus(pool);
    res.json({ feeds });
  } catch (err) {
    res.status(503).json({ error: err.message, feeds: [] });
  }
});

app.get('/api/discovery/curated/:feed', requireAuth, async (req, res) => {
  const feed = discoveryCron.FEED_MAP[req.params.feed];
  if (!feed) {
    return res.status(404).json({ error: `Unknown discovery feed: ${req.params.feed}` });
  }
  if (!isDiscoveryCacheEnabled()) {
    return res.status(503).json({
      error: 'Discovery cache is not enabled in this environment.',
      feed: feed.key,
      results: []
    });
  }

  try {
    const page = Math.max(1, parseInt(req.query.page || '1', 10));
    const limit = Math.min(60, Math.max(1, parseInt(req.query.limit || '48', 10)));
    const cached = await discoveryCron.getCachedFeed(pool, feed.key, {
      limit,
      offset: (page - 1) * limit
    });

    res.json({
      source: 'discovery_cache',
      feed: feed.key,
      label: feed.label,
      page,
      total_pages: Math.max(1, Math.ceil(cached.total / limit)),
      total_results: cached.total,
      cached_at: cached.updatedAt,
      cache_warmed: cached.total > 0,
      results: cached.results
    });
  } catch (err) {
    res.status(503).json({
      error: `Discovery cache unavailable: ${err.message}`,
      feed: feed.key,
      results: []
    });
  }
});

// --- UNIFIED DISCOVERY ROWS (WEB + NATIVE TV SHARE ONE CACHE) ---
// One request returns every home-screen row: local rails, personalised picks and
// all curated filmophile feeds, straight from the daily cache. Warm latency is
// a single grouped SELECT plus two small user queries.
app.get('/api/discovery/rows', requireAuth, async (req, res) => {
  const startedAt = performance.now();
  const limit = Math.min(60, Math.max(10, parseInt(req.query.limit || '40', 10)));

  try {
    const profId = req.user.activeProfileId;
    const [cached, progressRes, watchlistRes, newEpisodesRes] = await Promise.all([
      isDiscoveryCacheEnabled()
        ? discoveryCron.getCachedRows(pool, { limitPerFeed: limit }).catch((err) => {
            console.warn(`[DISCOVERY ROWS] cache read failed: ${err.message}`);
            return { feeds: [], updatedAt: null };
          })
        : Promise.resolve({ feeds: [], updatedAt: null }),
      // One card per title, not one per episode: three part-watched episodes of
      // the same series used to fill three slots. DISTINCT ON takes the most
      // recently watched *unfinished* episode of each title; a finished one is
      // not a reason to keep the title in Continue Watching.
      pool.query(
        `SELECT * FROM (
           SELECT DISTINCT ON (w.media_type, w.tmdb_id)
                  w.tmdb_id, w.media_type, w.season_number, w.episode_number, w.title,
                  w.poster_path, w.backdrop_path, w.current_time_sec, w.total_duration_sec,
                  w.updated_at, c.logo_path
           FROM watch_progress w
           LEFT JOIN LATERAL (
             SELECT logo_path FROM local_media_catalog c0
             WHERE c0.tmdb_id = w.tmdb_id AND c0.media_type = w.media_type
             LIMIT 1
           ) c ON TRUE
           WHERE w.user_id = $1 AND w.profile_id = $2 AND w.current_time_sec > 5
             AND (w.total_duration_sec <= 0 OR w.current_time_sec < w.total_duration_sec - 30)
           ORDER BY w.media_type, w.tmdb_id, w.updated_at DESC
         ) latest
         ORDER BY updated_at DESC LIMIT 200`,
        [req.user.id, profId]
      ).catch(() => ({ rows: [] })),
      pool.query(
        `SELECT w.tmdb_id, w.media_type, w.title, w.poster_path, w.release_year, w.release_date, w.added_at,
                c.backdrop_path, c.vote_average, c.bayesian_score, c.logo_path,
                COUNT(*) OVER() AS total
         FROM user_watchlist w
         LEFT JOIN LATERAL (
           SELECT backdrop_path, vote_average, bayesian_score, logo_path
           FROM local_media_catalog c0
           WHERE c0.tmdb_id = w.tmdb_id AND c0.media_type = w.media_type
           LIMIT 1
         ) c ON TRUE
         WHERE w.user_id = $1 AND w.profile_id = $2
         ORDER BY w.added_at DESC LIMIT 40`,
        [req.user.id, profId]
      ).catch(() => ({ rows: [] })),
      // New Episodes: series this profile follows — anything in Continue
      // Watching or My List — with an episode aired in the last seven days.
      // The local warehouse carries the last episode date, so this is one
      // indexed join rather than a TMDB request per series.
      pool.query(
        `WITH followed AS (
           SELECT media_type, tmdb_id FROM watch_progress
            WHERE user_id = $1 AND profile_id = $2 AND media_type = 'tv'
           UNION
           SELECT media_type, tmdb_id FROM user_watchlist
            WHERE user_id = $1 AND profile_id = $2 AND media_type = 'tv'
         )
         SELECT c.tmdb_id, c.media_type, c.title, c.poster_path, c.backdrop_path,
                c.release_date, c.release_year, c.vote_average, c.bayesian_score,
                c.logo_path, c.last_air_date, c.last_episode_air_date,
                c.last_episode_name, c.last_episode_season, c.last_episode_number
           FROM followed f
           JOIN local_media_catalog c
             ON c.media_type = f.media_type AND c.tmdb_id = f.tmdb_id
          ORDER BY c.last_episode_air_date DESC NULLS LAST, c.popularity DESC
          LIMIT 60`,
        [req.user.id, profId]
      ).catch(() => ({ rows: [] }))
    ]);

    let forYouItems = await buildForYouFromFeeds(req.user, cached.feeds, { limit }).catch(() => []);
    if (!forYouItems.length) {
      // Cache cold: fall back to the warehouse-seeded builder.
      forYouItems = await buildForYouResults(req.user, { limit }).catch(() => []);
    }
    const feedItems = new Map((cached.feeds || []).map((feed) => [feed.key, feed.items]));
    // Default row order: Continue Watching, My List, then the ranked Top 10. The
    // existing Trending shelf stays further down as the wider, unranked view.
    //
    // On production the curated staging cache is deliberately off, so the feed
    // is empty. The ranked list falls back to the warehouse's trending ranks,
    // which the hourly sync keeps current, rather than leaving the row blank.
    let topTenItems = (feedItems.get('trending') || []).slice(0, 10);
    if (!topTenItems.length) {
      const { rows: trendingRows } = await pool.query(
        `SELECT * FROM local_media_catalog
          WHERE trending_rank < 999999 AND vote_count >= 150
          ORDER BY trending_rank ASC, bayesian_score DESC
          LIMIT 10`
      ).catch(() => ({ rows: [] }));
      topTenItems = trendingRows.map(mapCatalogRowToTmdbShape);
    }

    // New Episodes only lists a series whose last episode aired this week. The
    // dates come from the warehouse when it has them; older rows are patched
    // from TMDB now, which is a handful of series rather than the catalogue.
    await ensureLastEpisodeFacts(newEpisodesRes.rows);
    const newEpisodes = newEpisodesRes.rows
      .filter((row) => {
        const days = daysSinceDate(row.last_episode_air_date);
        return days != null && days >= 0 && days <= 7;
      })
      .slice(0, 20);

    const rows = [
      {
        id: 'continue-watching',
        title: 'Continue Watching',
        type: 'local-progress',
        items: progressRes.rows.map((row) => ({
          id: row.tmdb_id,
          tmdb_id: row.tmdb_id,
          media_type: row.media_type,
          title: row.title,
          poster_path: row.poster_path,
          backdrop_path: row.backdrop_path,
          logo_path: row.logo_path || null,
          season_number: row.season_number,
          episode_number: row.episode_number,
          current_time_sec: Number(row.current_time_sec || 0),
          total_duration_sec: Number(row.total_duration_sec || 0),
          updated_at: row.updated_at
        }))
      },
      {
        id: 'watchlist',
        // The tab says My List; the shelf said My Watchlist. One name.
        title: 'My List',
        type: 'local-watchlist',
        count: watchlistRes.rows.length ? Number(watchlistRes.rows[0].total) || 0 : 0,
        items: watchlistRes.rows.map((row) => ({
          id: row.tmdb_id,
          tmdb_id: row.tmdb_id,
          media_type: row.media_type,
          title: row.title,
          poster_path: row.poster_path,
          backdrop_path: row.backdrop_path,
          logo_path: row.logo_path || null,
          vote_average: Number(row.vote_average || 0),
          weightedRating: Number(row.bayesian_score || 0),
          release_year: row.release_year,
          release_date: row.release_date,
          added_at: row.added_at
        }))
      },
      {
        id: 'top-10-today',
        title: 'Top 10 Today',
        type: 'curated',
        items: topTenItems
      },
      {
        id: 'new-episodes',
        title: 'New Episodes',
        type: 'new-episodes',
        items: newEpisodes.map((row) => ({
          id: row.tmdb_id,
          tmdb_id: row.tmdb_id,
          media_type: row.media_type,
          title: row.title,
          poster_path: row.poster_path,
          backdrop_path: row.backdrop_path,
          release_date: row.release_date,
          release_year: row.release_year,
          vote_average: Number(row.vote_average || 0),
          weightedRating: Number(row.bayesian_score || 0),
          logo_path: row.logo_path,
          last_air_date: row.last_air_date,
          last_episode_air_date: row.last_episode_air_date,
          last_episode_name: row.last_episode_name,
          last_episode_season: row.last_episode_season,
          last_episode_number: row.last_episode_number
        }))
      },
      {
        id: 'for-you',
        title: 'Recommended For You',
        type: 'algo-recommendations',
        items: forYouItems
      }
    ];

    for (const [uiRowId, feedKey] of Object.entries(discoveryCron.UI_ROW_FEEDS)) {
      const feed = discoveryCron.FEED_MAP[feedKey];
      rows.push({
        id: uiRowId,
        feed_key: feedKey,
        title: feed ? feed.label : feedKey,
        type: 'curated',
        items: feedItems.get(feedKey) || []
      });
    }

    // Default row order: Continue Watching, My List, For You, Top 10, then
    // whatever else the feeds bring. The curated feeds arrive in their own
    // order, so the four he named are lifted to the front and the rest keep
    // the order they came in.
    const HOME_ROW_ORDER = ['continue-watching', 'watchlist', 'for-you', 'top-10'];
    rows.sort((a, b) => {
      const ai = HOME_ROW_ORDER.indexOf(a.id);
      const bi = HOME_ROW_ORDER.indexOf(b.id);
      if (ai === -1 && bi === -1) return 0;
      return (ai === -1 ? 99 : ai) - (bi === -1 ? 99 : bi);
    });

    // One catalogue lookup and one watchlist lookup for every card on Home,
    // then put the slices back into their rows. Without this a title could be
    // marked IN MY LIST on Search but not on the shelf beside it.
    const allItems = rows.flatMap((row) => row.items);
    const enrichedItems = await attachCatalogMetadata(allItems, req.user);
    let itemOffset = 0;
    for (const row of rows) {
      const count = row.items.length;
      row.items = enrichedItems.slice(itemOffset, itemOffset + count);
      itemOffset += count;
    }

    res.setHeader('Cache-Control', 'no-store');
    res.json({
      source: 'discovery_rows',
      generated_at: new Date().toISOString(),
      cached_at: cached.updatedAt || null,
      cache_warmed: (cached.feeds || []).some((feed) => feed.count > 0),
      time_ms: Math.round((performance.now() - startedAt) * 100) / 100,
      rows,
      feeds: cached.feeds || []
    });
  } catch (err) {
    res.status(500).json({ error: err.message, rows: [], feeds: [] });
  }
});

app.post('/api/admin/discovery/refresh', requireAdmin, async (req, res) => {
  const dbName = process.env.PG_DB || 'hubdb';
  if (dbName !== 'hubdb_test' && process.env.DISCOVERY_ALLOW_NON_STAGING !== 'true') {
    return res.status(403).json({
      error: `Discovery refresh is staging-only (PG_DB="${dbName}").`
    });
  }

  try {
    const result = await discoveryCron.runRefresh({
      pool,
      catalogPool,
      apiKey: CONFIG.tmdbApiKey,
      trigger: `manual:${req.user.username}`,
      logger: console
    });
    res.json(result);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// Local-Warehouse-First Interceptor for `/api/tmdb/*` (Powers rows.js & search.html directly from SQL!)
app.get(/^\/api\/tmdb\/(.*)$/, requireAuth, async (req, res) => {
  const tmdbPath = req.params[0];
  const q = req.query || {};

  try {
    if (q.feed && !discoveryCron.FEED_MAP[q.feed]) {
      return res.status(404).json({ error: `Unknown discovery feed: ${q.feed}` });
    }
    if (q.feed && !isDiscoveryCacheEnabled()) {
      return res.status(503).json({
        error: 'Discovery cache is not enabled in this environment.',
        feed: q.feed,
        results: []
      });
    }

    // 0. Daily-curated cache first. These rows are written by the 04:00 staging
    // cron, so normal browsing never touches TMDB or its rate limit.
    let curatedFeedKey = null;
    if (tmdbPath === 'trending/all/week') curatedFeedKey = 'trending';
    else if (tmdbPath === 'movie/now_playing') curatedFeedKey = 'new_releases';
    else if (tmdbPath === 'discover/movie' || tmdbPath === 'discover/tv') {
      curatedFeedKey = discoveryCron.detectFeedFromTmdbQuery(tmdbPath, q);
    }

    if (isDiscoveryCacheEnabled() && curatedFeedKey) {
      try {
        const pageNum = Math.max(1, parseInt(q.page || '1', 10));
        const limitNum = Math.min(60, Math.max(1, parseInt(q.limit || '48', 10)));
        const cached = await discoveryCron.getCachedFeed(pool, curatedFeedKey, {
          limit: limitNum,
          offset: (pageNum - 1) * limitNum
        });
        if (cached && cached.results.length) {
          return res.json({
            source: 'discovery_cache',
            feed: curatedFeedKey,
            page: pageNum,
            total_pages: Math.max(1, Math.ceil(cached.total / limitNum)),
            total_results: cached.total,
            cached_at: cached.updatedAt,
            results: cached.results
          });
        }
        // An explicit feed request must never fall through to a live TMDB call.
        if (q.feed) {
          return res.json({
            source: 'discovery_cache',
            feed: curatedFeedKey,
            page: pageNum,
            total_pages: 1,
            total_results: 0,
            cache_warmed: false,
            results: []
          });
        }
      } catch (cacheErr) {
        console.warn(`[DISCOVERY CACHE] ${curatedFeedKey} read failed: ${cacheErr.message}`);
        if (q.feed) {
          return res.status(503).json({
            error: 'Discovery cache is not available yet.',
            feed: curatedFeedKey,
            results: []
          });
        }
      }
    }

    // 1. Intercept `/api/tmdb/trending/all/week`
    if (tmdbPath === 'trending/all/week') {
      const { rows } = await pool.query(
        `SELECT * FROM local_media_catalog
         WHERE trending_rank < 999999
         ORDER BY trending_rank ASC
         LIMIT 40`
      );
      if (rows.length >= 12) {
        return res.json({ page: 1, total_pages: 1, results: rows.map(mapCatalogRowToTmdbShape) });
      }
    }

    // 2. Intercept `/api/tmdb/movie/now_playing`
    if (tmdbPath === 'movie/now_playing') {
      const todayStr = new Date().toISOString().slice(0, 10);
      const fortyFiveDaysAgo = new Date(Date.now() - 45 * 86400 * 1000).toISOString().slice(0, 10);
      const pageNum = Math.max(1, parseInt(q.page || '1', 10));
      const limitNum = 24;
      const offset = (pageNum - 1) * limitNum;

      const { rows } = await pool.query(
        `SELECT * FROM local_media_catalog
         WHERE media_type = 'movie' AND release_date >= $1 AND release_date <= $2
         ORDER BY popularity DESC, vote_count DESC
         LIMIT $3 OFFSET $4`,
        [fortyFiveDaysAgo, todayStr, limitNum, offset]
      );
      if (rows.length >= 8) {
        return res.json({ page: pageNum, total_pages: 5, results: rows.map(mapCatalogRowToTmdbShape) });
      }
    }

    // 3. Intercept `/api/tmdb/discover/movie` & `/api/tmdb/discover/tv`
    if (tmdbPath === 'discover/movie' || tmdbPath === 'discover/tv') {
      const mType = tmdbPath.endsWith('tv') ? 'tv' : 'movie';
      const pageNum = Math.max(1, parseInt(q.page || '1', 10));
      const limitNum = Math.min(200, Math.max(24, parseInt(q.limit || '40', 10)));
      const offset = (pageNum - 1) * limitNum;

      const conds = [`media_type = $1`, `is_adult = FALSE`];
      const vals = [mType];
      let idx = 2;

      if (q['vote_count.gte']) {
        conds.push(`vote_count >= $${idx++}`);
        vals.push(parseInt(q['vote_count.gte'], 10) || 0);
      }
      if (q['vote_count.lte']) {
        conds.push(`vote_count <= $${idx++}`);
        vals.push(parseInt(q['vote_count.lte'], 10) || 0);
      }
      if (q['vote_average.gte']) {
        conds.push(`vote_average >= $${idx++}`);
        vals.push(parseFloat(q['vote_average.gte']) || 0);
      }
      if (q.primary_release_year || q.first_air_date_year) {
        conds.push(`release_year = $${idx++}`);
        vals.push(parseInt(q.primary_release_year || q.first_air_date_year, 10));
      }
      const dateGte = q['primary_release_date.gte'] || q['first_air_date.gte'];
      if (dateGte) {
        conds.push(`release_date >= $${idx++}`);
        vals.push(String(dateGte));
      }
      const dateLte = q['primary_release_date.lte'] || q['first_air_date.lte'];
      if (dateLte) {
        conds.push(`release_date != '' AND release_date <= $${idx++}`);
        vals.push(String(dateLte));
      }
      if (q['with_runtime.lte']) {
        conds.push(`runtime > 0 AND runtime <= $${idx++}`);
        vals.push(parseInt(q['with_runtime.lte'], 10));
      }
      if (q['with_runtime.gte']) {
        conds.push(`runtime >= $${idx++}`);
        vals.push(parseInt(q['with_runtime.gte'], 10));
      }
      if (q.with_original_language) {
        conds.push(`original_language = $${idx++}`);
        vals.push(String(q.with_original_language).toLowerCase());
      }
      if (q.with_genres) {
        const gStr = String(q.with_genres);
        if (gStr.includes('|')) {
          const gArr = gStr.split('|').map(n => parseInt(n, 10)).filter(Boolean);
          conds.push(`genre_ids && $${idx++}::int[]`);
          vals.push(gArr);
        } else {
          const gArr = gStr.split(',').map(n => parseInt(n, 10)).filter(Boolean);
          conds.push(`genre_ids @> $${idx++}::int[]`);
          vals.push(gArr);
        }
      }
      if (q.without_genres) {
        const exArr = String(q.without_genres).split(',').map(n => parseInt(n, 10)).filter(Boolean);
        conds.push(`NOT (genre_ids && $${idx++}::int[])`);
        vals.push(exArr);
      }
      if (q.with_companies) {
        const compArr = String(q.with_companies).split('|').map(n => parseInt(n, 10)).filter(Boolean);
        conds.push(`company_ids && $${idx++}::int[]`);
        vals.push(compArr);
      }
      if (q.with_networks) {
        const netArr = String(q.with_networks).split('|').map(n => parseInt(n, 10)).filter(Boolean);
        conds.push(`network_ids && $${idx++}::int[]`);
        vals.push(netArr);
      }
      if (q.with_crew) {
        const crewArr = String(q.with_crew).split('|').map(n => parseInt(n, 10)).filter(Boolean);
        conds.push(`crew_ids && $${idx++}::int[]`);
        vals.push(crewArr);
      }
      if (q.with_cast) {
        const castArr = String(q.with_cast).split('|').map(n => parseInt(n, 10)).filter(Boolean);
        conds.push(`cast_ids && $${idx++}::int[]`);
        vals.push(castArr);
      }

      let orderSql = 'vote_count DESC, bayesian_score DESC';
      if (q.sort_by === 'popularity.desc') orderSql = 'popularity DESC, vote_count DESC';
      else if (q.sort_by === 'vote_average.desc') orderSql = 'bayesian_score DESC, vote_count DESC';
      else if (q.sort_by === 'primary_release_date.desc' || q.sort_by === 'first_air_date.desc') {
        orderSql = 'release_date DESC NULLS LAST, popularity DESC';
      }

      const sql = `
        SELECT * FROM local_media_catalog
        WHERE ${conds.join(' AND ')}
        ORDER BY ${orderSql}
        LIMIT $${idx++} OFFSET $${idx++}
      `;
      vals.push(limitNum, offset);

      const { rows } = await pool.query(sql, vals);
      if (rows.length >= 8 || (pageNum > 1 && rows.length > 0)) {
        return res.json({
          source: 'local_warehouse',
          page: pageNum,
          total_pages: rows.length === limitNum ? pageNum + 5 : pageNum,
          results: rows.map(mapCatalogRowToTmdbShape)
        });
      }
    }

    // 4. Fallback to TMDB Cached API (and auto-save discovered items into local_media_catalog!)
    const { feed: _feedOverride, ...tmdbQuery } = q;
    const data = await fetchTmdbCached(tmdbPath, { ...tmdbQuery });
    if (Array.isArray(data?.results)) {
      const defaultType = tmdbPath.includes('tv') ? 'tv' : 'movie';
      for (const item of data.results) {
        const mType = item.media_type || (item.first_air_date ? 'tv' : defaultType);
        if (mType === 'movie' || mType === 'tv') {
          upsertHydratedMediaRecord(mType, item, null).catch(() => {});
        }
      }
    }
    res.json(data);
  } catch (err) {
    res.status(err.response?.status || 500).json({
      error: err.response?.data?.status_message || err.message
    });
  }
});

// --- CROSS-DEVICE WATCH PROGRESS (PROFILE-ISOLATED) ---
app.get('/api/progress', requireAuth, async (req, res) => {
  try {
    const profId = req.user.activeProfileId;
    const { rows } = await pool.query(
      `SELECT tmdb_id, media_type, season_number, episode_number, title,
              poster_path, backdrop_path, current_time_sec, total_duration_sec,
              last_info_hash, updated_at
       FROM watch_progress
       WHERE user_id = $1 AND profile_id = $2
       ORDER BY updated_at DESC
       LIMIT 60`,
      [req.user.id, profId]
    );
    res.json(rows);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/progress/resolve/:type/:tmdbId', requireAuthOrShare, async (req, res) => {
  const { type, tmdbId } = req.params;
  const sNum = type === 'tv' ? parseInt(req.query.season, 10) || 1 : 0;
  const eNum = type === 'tv' ? parseInt(req.query.episode, 10) || 1 : 0;

  try {
    if (req.shareLink) {
      return res.json({
        tmdbId: req.shareLink.tmdb_id,
        mediaType: req.shareLink.media_type,
        seasonNumber: req.shareLink.season_number,
        episodeNumber: req.shareLink.episode_number,
        currentTimeSec: 0,
        totalDurationSec: 0,
        preferredHash: req.shareLink.info_hash,
        isLocalReady: req.shareLink.is_local
      });
    }

    const profId = req.user.activeProfileId;
    const exactRes = await pool.query(
      `SELECT current_time_sec, total_duration_sec, last_info_hash, title, poster_path, backdrop_path
       FROM watch_progress
       WHERE user_id = $1 AND profile_id = $6 AND tmdb_id = $2 AND media_type = $3
         AND season_number = $4 AND episode_number = $5
       ORDER BY updated_at DESC LIMIT 1`,
      [req.user.id, parseInt(tmdbId, 10), type, sNum, eNum, profId]
    );

    let currentTimeSec = 0;
    let totalDurationSec = 0;
    let preferredHash = null;

    if (exactRes.rows.length) {
      currentTimeSec = parseFloat(exactRes.rows[0].current_time_sec) || 0;
      totalDurationSec = parseFloat(exactRes.rows[0].total_duration_sec) || 0;
      preferredHash = exactRes.rows[0].last_info_hash || null;
    }

    if (!preferredHash) {
      const fallbackRes = await pool.query(
        `SELECT last_info_hash
         FROM watch_progress
         WHERE user_id = $1 AND tmdb_id = $2 AND media_type = $3
           AND last_info_hash IS NOT NULL
         ORDER BY updated_at DESC
         LIMIT 1`,
        [req.user.id, parseInt(tmdbId, 10), type]
      );
      if (fallbackRes.rows.length) {
        preferredHash = fallbackRes.rows[0].last_info_hash;
      }
    }

    let isLocalReady = false;
    if (preferredHash) {
      try {
        const headers = await getQbitAuthHeaders();
        const infoRes = await axios.get(
          `${CONFIG.qbitUrl}/api/v2/torrents/info?hashes=${preferredHash.toLowerCase()}`,
          { headers, timeout: 2500 }
        );
        if (infoRes.data && infoRes.data.length && infoRes.data[0].progress >= 1) {
          isLocalReady = true;
        }
      } catch (_) {}
    }

    res.json({
      tmdbId: parseInt(tmdbId, 10),
      mediaType: type,
      seasonNumber: sNum,
      episodeNumber: eNum,
      currentTimeSec,
      totalDurationSec,
      preferredHash,
      isLocalReady
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/progress', requireAuth, async (req, res) => {
  const {
    tmdbId,
    mediaType,
    seasonNumber = 0,
    episodeNumber = 0,
    title,
    posterPath = null,
    backdropPath = null,
    currentTimeSec = 0,
    totalDurationSec = 0,
    lastInfoHash = null
  } = req.body;

  if (!tmdbId || !mediaType || !title) {
    return res.status(400).json({ error: 'Missing required progress fields' });
  }

  const sNum = mediaType === 'tv' ? parseInt(seasonNumber, 10) || 1 : 0;
  const eNum = mediaType === 'tv' ? parseInt(episodeNumber, 10) || 1 : 0;
  const curSec = parseFloat(currentTimeSec) || 0;
  const totSec = parseFloat(totalDurationSec) || 0;

  try {
    await pool.query(
      `INSERT INTO watch_progress (
         user_id, profile_id, tmdb_id, media_type, season_number, episode_number,
         title, poster_path, backdrop_path, current_time_sec, total_duration_sec,
         last_info_hash, updated_at
       ) VALUES ($1, $2, $3, $4, $5, $6, $7, $8, $9, $10, $11, $12, CURRENT_TIMESTAMP)
       ON CONFLICT (user_id, profile_id, tmdb_id, media_type, season_number, episode_number)
       DO UPDATE SET
         title = EXCLUDED.title,
         poster_path = COALESCE(EXCLUDED.poster_path, watch_progress.poster_path),
         backdrop_path = COALESCE(EXCLUDED.backdrop_path, watch_progress.backdrop_path),
         current_time_sec = EXCLUDED.current_time_sec,
         total_duration_sec = CASE
           WHEN EXCLUDED.total_duration_sec > 0 THEN EXCLUDED.total_duration_sec
           ELSE watch_progress.total_duration_sec
         END,
         last_info_hash = COALESCE(EXCLUDED.last_info_hash, watch_progress.last_info_hash),
         updated_at = CURRENT_TIMESTAMP`,
      [
        req.user.id,
        req.user.activeProfileId,
        parseInt(tmdbId, 10),
        mediaType,
        sNum,
        eNum,
        title,
        posterPath,
        backdropPath,
        curSec,
        totSec,
        lastInfoHash ? String(lastInfoHash).toLowerCase() : null
      ]
    );

    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.delete('/api/progress/:tmdbId', requireAuth, async (req, res) => {
  const { tmdbId } = req.params;
  const { mediaType = 'movie', seasonNumber, episodeNumber } = req.query;

  try {
    if (seasonNumber !== undefined && episodeNumber !== undefined) {
      await pool.query(
        `DELETE FROM watch_progress
         WHERE user_id = $1 AND profile_id = $6 AND tmdb_id = $2 AND media_type = $3
           AND season_number = $4 AND episode_number = $5`,
        [
          req.user.id,
          parseInt(tmdbId, 10),
          mediaType,
          parseInt(seasonNumber, 10) || 0,
          parseInt(episodeNumber, 10) || 0,
          req.user.activeProfileId
        ]
      );
    } else {
      await pool.query(
        'DELETE FROM watch_progress WHERE user_id = $1 AND profile_id = $4 AND tmdb_id = $2 AND media_type = $3',
        [req.user.id, parseInt(tmdbId, 10), mediaType, req.user.activeProfileId]
      );
    }
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- PER-PROFILE WATCHLIST ROUTES ---
async function backfillWatchlistReleaseDates() {
  try {
    const { rows } = await pool.query(
      "SELECT tmdb_id, media_type FROM user_watchlist WHERE release_date IS NULL OR release_date = '' LIMIT 400"
    );
    if (!rows.length) return;

    const chunkSize = 15;
    for (let i = 0; i < rows.length; i += chunkSize) {
      const chunk = rows.slice(i, i + chunkSize);
      await Promise.all(chunk.map(async (item) => {
        try {
          const details = await fetchTmdbCached(`${item.media_type}/${item.tmdb_id}`);
          const fullDate = details.release_date || details.first_air_date || '';
          const yr = fullDate.slice(0, 4);
          await upsertHydratedMediaRecord(item.media_type, details, null).catch(() => {});
          if (fullDate) {
            await pool.query(
              "UPDATE user_watchlist SET release_date = $1, release_year = COALESCE(NULLIF(release_year, ''), $2) WHERE tmdb_id = $3 AND media_type = $4",
              [fullDate, yr, item.tmdb_id, item.media_type]
            );
          }
        } catch (_) {}
      }));
      if (i + chunkSize < rows.length) await new Promise(r => setTimeout(r, 350));
    }
  } catch (_) {}
}

app.get('/api/watchlist', requireAuth, async (req, res) => {
  try {
    const profId = req.user.activeProfileId;
    const { rows } = await pool.query(
      `SELECT w.tmdb_id, w.media_type, w.title, w.poster_path, w.release_year, w.release_date, w.added_at,
              c.backdrop_path, c.vote_average, c.bayesian_score AS "weightedRating"
       FROM user_watchlist w
       LEFT JOIN LATERAL (
         SELECT backdrop_path, vote_average, bayesian_score
         FROM local_media_catalog c0
         WHERE c0.tmdb_id = w.tmdb_id AND c0.media_type = w.media_type
         LIMIT 1
       ) c ON TRUE
       WHERE w.user_id = $1 AND w.profile_id = $2
       ORDER BY w.added_at DESC`,
      [req.user.id, profId]
    );
    res.json(await attachCatalogMetadata(rows, req.user));
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/watchlist', requireAuth, async (req, res) => {
  const { tmdbId, mediaType, title, posterPath, releaseYear, releaseDate } = req.body;
  if (!tmdbId || !mediaType || !title) {
    return res.status(400).json({ error: 'Missing watchlist fields' });
  }

  try {
    let fullDate = releaseDate || '';
    if (!fullDate) {
      const localCheck = await pool.query(
        'SELECT release_date FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2 LIMIT 1',
        [mediaType, parseInt(tmdbId, 10)]
      );
      if (localCheck.rows.length && localCheck.rows[0].release_date) {
        fullDate = localCheck.rows[0].release_date;
      } else {
        try {
          const d = await fetchTmdbCached(`${mediaType}/${tmdbId}`);
          fullDate = d.release_date || d.first_air_date || '';
        } catch (_) {}
      }
    }
    const yr = releaseYear || fullDate.slice(0, 4) || '';

    await pool.query(
      `INSERT INTO user_watchlist (user_id, profile_id, tmdb_id, media_type, title, poster_path, release_year, release_date)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
       ON CONFLICT (user_id, profile_id, tmdb_id, media_type) DO UPDATE SET
         release_date = COALESCE(NULLIF(EXCLUDED.release_date, ''), user_watchlist.release_date)`,
      [req.user.id, req.user.activeProfileId, parseInt(tmdbId, 10), mediaType, title, posterPath || null, yr, fullDate]
    );
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.delete('/api/watchlist/:tmdbId', requireAuth, async (req, res) => {
  const { tmdbId } = req.params;
  const { mediaType = 'movie' } = req.query;
  try {
    await pool.query(
      'DELETE FROM user_watchlist WHERE user_id = $1 AND profile_id = $4 AND tmdb_id = $2 AND media_type = $3',
      [req.user.id, parseInt(tmdbId, 10), mediaType, req.user.activeProfileId]
    );
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// ============================================================================
// QBITTORRENT STATUS (WITH AUTO-REMUX PROGRESS), MULTI-DRIVE DISPATCH & CONTROL
// ============================================================================
async function getQbitAuthHeaders() {
  const loginParams = new URLSearchParams();
  loginParams.append('username', CONFIG.qbitUser);
  loginParams.append('password', CONFIG.qbitPass);

  const loginRes = await axios.post(`${CONFIG.qbitUrl}/api/v2/auth/login`, loginParams, {
    headers: {
      'Content-Type': 'application/x-www-form-urlencoded',
      'Referer': CONFIG.qbitUrl,
      'Origin': CONFIG.qbitUrl
    },
    timeout: 3000
  });

  if (loginRes.data === 'Fails.') {
    throw new Error('qBittorrent rejected username/password');
  }

  const cookie = loginRes.headers['set-cookie'];
  return {
    ...(cookie ? { Cookie: cookie.join('; ') } : {}),
    'Referer': CONFIG.qbitUrl,
    'Origin': CONFIG.qbitUrl
  };
}

let lastQbitStatusWarn = 0;
// --- DOWNLOADS: titles that are actually on the drive and play instantly ---
// A "cached indexer result" is a claim; this is the truth. A torrent counts only
// when qBittorrent says it is complete *and* the file it points at exists on the
// mounted drive. One row per title (a season pack is one series, not eight
// episodes), newest first.
let downloadsCache = { at: 0, items: [] };

function toIsoTimestamp(unixOrIso) {
  if (!unixOrIso) return null;
  if (typeof unixOrIso === 'string') return unixOrIso;
  const n = Number(unixOrIso);
  if (!Number.isFinite(n) || n <= 0) return null;
  return new Date(n > 1e12 ? n : n * 1000).toISOString();
}

async function hydrateDownloadsForUser(items, user) {
  let permSet = new Set();
  try {
    const { rows: permRows } = await pool.query('SELECT info_hash FROM permanent_torrents');
    permSet = new Set(permRows.map((r) => String(r.info_hash).toLowerCase()));
  } catch (_) {}

  const canDeletePerm = Boolean(user?.isAdmin || user?.canDeletePermanent);
  const enriched = items.map((item) => {
    const meta = item.download_meta;
    if (!meta) return item;
    const hash = String(meta.infoHash || item.last_info_hash || '').toLowerCase();
    const isPermanent = permSet.has(hash);
    const activeJob = activeRemuxJobs.get(hash);
    return {
      ...item,
      download_meta: {
        ...meta,
        isPermanent,
        remuxStatus: activeJob ? activeJob.status : (meta.remuxStatus || null),
        canDeletePermanent: canDeletePerm,
        canDelete: Boolean(canDeletePerm || !isPermanent)
      }
    };
  });
  return attachCatalogMetadata(enriched, user);
}

app.get('/api/downloads', requireAuth, async (req, res) => {
  try {
    if (Date.now() - downloadsCache.at < 30_000) {
      return res.json({ items: await hydrateDownloadsForUser(downloadsCache.items, req.user) });
    }
    const headers = await getQbitAuthHeaders();
    const info = await axios.get(`${CONFIG.qbitUrl}/api/v2/torrents/info`, {
      headers,
      timeout: 6000
    });
    const torrents = (info.data || []).filter(
      (t) => Number(t.progress) >= 0.999 && t.state !== 'missingFiles'
    );

    const [driveSettings, remuxRowsRes] = await Promise.all([
      getStorageDriveSettings(),
      pool.query('SELECT info_hash, status FROM remux_jobs').catch(() => ({ rows: [] }))
    ]);
    const remuxDbMap = new Map(
      (remuxRowsRes.rows || []).map((r) => [String(r.info_hash).toLowerCase(), r.status])
    );

    const seen = new Set();
    const items = [];
    for (const t of torrents) {
      const cleanHash = String(t.hash || t.infohash_v1 || '').toLowerCase();
      if (!cleanHash) continue;
      let target = null;
      try {
        target = await resolveLocalQbitTargets(cleanHash, null, null, false, false, { torrentInfo: t });
      } catch (_) {}
      if (!target || !target.fullVideoPath) continue;
      if (!fs.existsSync(target.fullVideoPath)) continue;

      let rows = [];
      try {
        rows = (await pool.query(
          `SELECT DISTINCT tmdb_id, media_type FROM torrent_streams
            WHERE info_hash = $1 AND tmdb_id IS NOT NULL`,
          [cleanHash]
        )).rows;
      } catch (_) {
        rows = [];
      }
      for (const r of rows) {
        const key = `${r.media_type}:${r.tmdb_id}`;
        if (seen.has(key)) continue;
        seen.add(key);
        const c = await pool.query(
          `SELECT title, poster_path, backdrop_path, release_year, vote_average, logo_path
             FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2 LIMIT 1`,
          [r.media_type, r.tmdb_id]
        );
        const m = c.rows[0];
        if (!m) continue;

        const videoFiles = Array.isArray(target.videoFiles) ? target.videoFiles : [];
        const isTvPack = r.media_type === 'tv' && videoFiles.length > 1;
        const episodes = isTvPack
          ? downloadProbe.buildEpisodeList(target.hostSavePath, videoFiles, t.name || '')
          : [];

        const primaryPath = (isTvPack && episodes[0]?.fullPath && fs.existsSync(episodes[0].fullPath))
          ? episodes[0].fullPath
          : target.fullVideoPath;
        let fileSizeBytes = 0;
        try {
          if (fs.existsSync(primaryPath)) fileSizeBytes = fs.statSync(primaryPath).size;
        } catch (_) {}

        const specs = await downloadProbe.probeDownloadSpecs(primaryPath, {
          subFiles: target.subFiles || []
        });
        if (isTvPack && episodes[0]) {
          episodes[0].specs = specs;
        }

        const driveMatch = matchDriveForPath(target.hostSavePath, driveSettings);
        const activeJob = activeRemuxJobs.get(cleanHash);
        const remuxStatus = activeJob ? activeJob.status : (remuxDbMap.get(cleanHash) || null);

        // snake_case so the app can read it straight into MediaItemDto.
        items.push({
          tmdb_id: r.tmdb_id,
          media_type: r.media_type,
          title: m.title,
          poster_path: m.poster_path,
          backdrop_path: m.backdrop_path,
          release_year: m.release_year,
          vote_average: Number(m.vote_average) || 0,
          vote_count: 0,
          logo_path: m.logo_path || null,
          last_info_hash: cleanHash,
          is_local: true,
          download_meta: {
            infoHash: cleanHash,
            torrentName: t.name || m.title || '',
            savePath: target.hostSavePath || t.save_path || '',
            driveId: driveMatch.driveId,
            driveLabel: driveMatch.driveLabel,
            totalSizeBytes: Number(t.total_size || t.size || fileSizeBytes) || 0,
            fileSizeBytes,
            fileName: path.basename(primaryPath),
            fullPath: primaryPath,
            addedAt: toIsoTimestamp(t.added_on),
            completedAt: toIsoTimestamp(t.completion_on),
            ratio: Number(t.ratio) || 0,
            qbitState: t.state || '',
            isPermanent: false,
            isRemuxedMp4: isTvPack ? Boolean(episodes[0]?.isRemuxedMp4) : Boolean(target.isRemuxedMp4),
            remuxStatus,
            episodeCount: isTvPack ? episodes.length : 1,
            canDelete: true,
            canDeletePermanent: false,
            specs,
            episodes
          }
        });
      }
    }
    items.sort((a, b) => String(a.title).localeCompare(String(b.title)));
    downloadsCache = { at: Date.now(), items };
    res.json({ items: await hydrateDownloadsForUser(items, req.user) });
  } catch (err) {
    console.error('[DOWNLOADS]', err.message);
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/downloads/:infoHash/specs', requireAuth, async (req, res) => {
  const cleanHash = String(req.params.infoHash || '').trim().toLowerCase();
  if (!cleanHash) return res.status(400).json({ error: 'Missing infoHash' });
  if (!isQbitConfigured()) {
    return res.status(503).json({ error: 'qBittorrent is not configured.' });
  }
  try {
    const hasSeason = req.query.season !== undefined && req.query.season !== '';
    const hasEpisode = req.query.episode !== undefined && req.query.episode !== '';
    const season = hasSeason ? parseInt(req.query.season, 10) : null;
    const episode = hasEpisode ? parseInt(req.query.episode, 10) : null;

    const target = await resolveLocalQbitTargets(
      cleanHash,
      season,
      episode,
      false,
      Boolean(hasSeason && hasEpisode),
      { withReason: true }
    );

    if (!target || target.reason === 'episode-absent' || !target.fullVideoPath) {
      return res.status(404).json({ error: 'Download or requested episode not found.' });
    }
    if (!fs.existsSync(target.fullVideoPath)) {
      return res.status(404).json({ error: 'Media file not found on disk.' });
    }

    const fileSizeBytes = fs.statSync(target.fullVideoPath).size;
    const specs = await downloadProbe.probeDownloadSpecs(target.fullVideoPath, {
      subFiles: target.subFiles || []
    });

    res.json({
      infoHash: cleanHash,
      fileName: path.basename(target.fullVideoPath),
      fullPath: target.fullVideoPath,
      fileSizeBytes,
      specs
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.delete('/api/downloads/:infoHash', requireAuth, async (req, res) => {
  const cleanHash = String(req.params.infoHash || '').trim().toLowerCase();
  if (!cleanHash) return res.status(400).json({ error: 'Missing infoHash' });

  try {
    const permCheck = await pool.query(
      'SELECT info_hash, title FROM permanent_torrents WHERE LOWER(info_hash) = $1',
      [cleanHash]
    );
    if (permCheck.rows.length) {
      if (!(req.user.isAdmin || req.user.canDeletePermanent)) {
        return res.status(403).json({
          error: 'This download is pinned as Permanent and can only be deleted by an Admin.'
        });
      }
      if (!(req.query.unpin === 'true' || req.body?.unpinPermanent === true)) {
        return res.status(409).json({
          error: 'This download is pinned as Permanent. Confirm Unpin & Delete to remove it.',
          requiresUnpin: true
        });
      }
    }

    if (!isQbitConfigured()) {
      return res.status(503).json({ error: 'qBittorrent is not configured.' });
    }

    const headers = await getQbitAuthHeaders();
    const infoRes = await axios.get(
      `${CONFIG.qbitUrl}/api/v2/torrents/info?hashes=${encodeURIComponent(cleanHash)}`,
      { headers, timeout: 4000 }
    );
    const torrentInfo = Array.isArray(infoRes.data) && infoRes.data.length ? infoRes.data[0] : null;
    if (!torrentInfo) {
      return res.status(404).json({ error: 'Download not found in qBittorrent.' });
    }

    const hostSavePath = await mapQbitPathToHostPath(torrentInfo.save_path || '');
    const filesRes = await axios.get(
      `${CONFIG.qbitUrl}/api/v2/torrents/files?hash=${encodeURIComponent(cleanHash)}`,
      { headers, timeout: 4000 }
    ).catch(() => ({ data: [] }));
    const files = Array.isArray(filesRes.data) ? filesRes.data : [];

    let diskBytes = 0;
    const remuxFilesToDelete = new Set();
    for (const f of files) {
      if (!f?.name) continue;
      const rawPath = path.join(hostSavePath, f.name);
      try {
        if (fs.existsSync(rawPath)) {
          diskBytes += fs.statSync(rawPath).size;
        }
      } catch (_) {}
      const remuxPath = getRemuxCandidatePath(rawPath);
      if (remuxPath && fs.existsSync(remuxPath)) {
        remuxFilesToDelete.add(remuxPath);
        try {
          diskBytes += fs.statSync(remuxPath).size;
        } catch (_) {}
      }
    }

    const activeJob = activeRemuxJobs.get(cleanHash);
    if (
      activeJob?.outputPath &&
      activeJob.outputPath !== activeJob.inputPath &&
      activeJob.outputPath.endsWith('.mh-ready.mp4') &&
      fs.existsSync(activeJob.outputPath) &&
      !remuxFilesToDelete.has(activeJob.outputPath)
    ) {
      remuxFilesToDelete.add(activeJob.outputPath);
      try { diskBytes += fs.statSync(activeJob.outputPath).size; } catch (_) {}
    }

    const dbRemux = await pool.query(
      'SELECT input_path, output_path FROM remux_jobs WHERE LOWER(info_hash) = $1',
      [cleanHash]
    ).catch(() => ({ rows: [] }));
    for (const r of dbRemux.rows) {
      if (
        r.output_path &&
        r.output_path !== r.input_path &&
        r.output_path.endsWith('.mh-ready.mp4') &&
        fs.existsSync(r.output_path) &&
        !remuxFilesToDelete.has(r.output_path)
      ) {
        remuxFilesToDelete.add(r.output_path);
        try { diskBytes += fs.statSync(r.output_path).size; } catch (_) {}
      }
    }

    const freedBytes = diskBytes > 0
      ? diskBytes
      : (Number(torrentInfo.total_size || torrentInfo.size) || 0);

    const delParams = new URLSearchParams();
    delParams.append('hashes', cleanHash);
    delParams.append('deleteFiles', 'true');
    await axios.post(`${CONFIG.qbitUrl}/api/v2/torrents/delete`, delParams, {
      headers: { ...headers, 'Content-Type': 'application/x-www-form-urlencoded' },
      timeout: 5000
    });

    for (const remuxPath of remuxFilesToDelete) {
      try {
        if (fs.existsSync(remuxPath)) fs.unlinkSync(remuxPath);
      } catch (_) {}
    }

    await pool.query('DELETE FROM permanent_torrents WHERE LOWER(info_hash) = $1', [cleanHash]).catch(() => {});
    await pool.query('DELETE FROM remux_jobs WHERE LOWER(info_hash) = $1', [cleanHash]).catch(() => {});
    activeRemuxJobs.delete(cleanHash);
    downloadsCache = { at: 0, items: [] };

    await logAuditEvent(
      req,
      'DOWNLOAD_DELETED',
      `Deleted download "${torrentInfo.name || cleanHash.slice(0, 8)}" (${freedBytes} bytes freed)`
    );

    res.json({
      success: true,
      infoHash: cleanHash,
      freedBytes
    });
  } catch (err) {
    if (err.response && err.response.status === 404) {
      return res.status(404).json({ error: 'Download not found in qBittorrent.' });
    }
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/qbit/status', requireAuth, async (req, res) => {
  if (!isQbitConfigured()) return res.json([]);
  try {
    const headers = await getQbitAuthHeaders();
    const torRes = await axios.get(`${CONFIG.qbitUrl}/api/v2/torrents/info`, {
      headers,
      timeout: 3000
    });

    const { rows: permRows } = await pool.query('SELECT info_hash FROM permanent_torrents');
    const permSet = new Set(permRows.map(r => r.info_hash.toLowerCase()));

    const torrents = (torRes.data || []).map(t => {
      const hash = (t.hash || t.infohash_v1 || '').toLowerCase();
      if (t.progress >= 1 && !activeRemuxJobs.has(hash)) {
        evaluateAndTriggerPostDownloadRemux(hash, t.name).catch(() => {});
      }
      const remuxJob = activeRemuxJobs.get(hash) || null;
      const verify = getVerifyState(hash);

      return {
        hash,
        name: t.name,
        progress: t.progress,
        dlspeed: t.dlspeed,
        upspeed: t.upspeed,
        size: t.size,
        eta: t.eta,
        state: t.state,
        savePath: t.save_path || '',
        ratio: t.ratio || 0,
        lastActivity: t.last_activity || 0,
        isPermanent: permSet.has(hash),
        remuxStatus: remuxJob ? remuxJob.status : null,
        remuxProgressPct: remuxJob ? remuxJob.progressPct : null,
        remuxDetails: remuxJob ? remuxJob.details : null,
        verifyStatus: verify ? verify.status : null,
        verifyDetails: verify ? verify.details : null,
        verifyProgress: verify ? verify.progress : null,
        verifySpeed: verify ? Math.round(verify.progress) : null,
        dlEta: t.eta,
        verifyEta: verify ? Math.round((100 - (verify.progress || 0)) * 0.5) : null
      };
    });
    res.json(torrents);
  } catch (err) {
    // qBittorrent is optional; report an empty queue instead of a hard error.
    // Throttle the log so a 3.5s poll doesn't flood the journal.
    const now = Date.now();
    if (now - lastQbitStatusWarn > 60000) {
      lastQbitStatusWarn = now;
      console.warn('[QBIT] status unavailable:', err.message);
    }
    res.json([]);
  }
});

// ============================================================================
// ON-DEMAND DOWNLOAD VERIFICATION (decode the whole file, repair if needed)
// ============================================================================
// The point of this is trust: "Remuxed & Ready" should mean the bytes actually
// decode. Verification is deliberately slow (it decodes the entire file) and
// runs one job at a time so it cannot starve the box.
const verifyJobs = new Map();
const verifyQueue = [];
let verifyActive = false;

function getVerifyState(hash) {
  const job = verifyJobs.get(String(hash || '').toLowerCase());
  if (!job) return null;
  return {
    status: job.status,
    details: job.details,
    progress: job.progress,
    startedAt: job.startedAt,
    updatedAt: job.updatedAt
  };
}

function setVerifyState(hash, status, details, progress) {
  const job = verifyJobs.get(hash);
  if (!job) return;
  job.status = status;
  job.details = details;
  if (progress !== undefined) job.progress = Math.max(0, Math.min(100, Math.round(progress)));
  job.updatedAt = Date.now();
}

function pumpVerifyQueue() {
  if (verifyActive) return;
  const next = verifyQueue.shift();
  if (!next) return;
  verifyActive = true;
  runVerifyJob(next)
    .catch((err) => setVerifyState(next, 'failed', `Verification crashed: ${err.message}`, 100))
    .finally(() => {
      verifyActive = false;
      setImmediate(pumpVerifyQueue);
    });
}

async function qbitTorrentAction(action, hash) {
  const headers = await getQbitAuthHeaders();
  await axios.post(
    `${CONFIG.qbitUrl}/api/v2/torrents/${action}`,
    new URLSearchParams({ hashes: hash }).toString(),
    {
      headers: { ...headers, 'Content-Type': 'application/x-www-form-urlencoded' },
      timeout: 15000
    }
  );
}

async function qbitTorrentInfo(hash) {
  const headers = await getQbitAuthHeaders();
  const res = await axios.get(`${CONFIG.qbitUrl}/api/v2/torrents/info`, {
    params: { hashes: hash },
    headers,
    timeout: 10000
  });
  return (res.data || [])[0] || null;
}

// Ask qBittorrent to re-hash the files against the torrent metadata. Any piece
// that no longer matches is re-downloaded from the swarm, which is the only
// real repair for a corrupt source file.
async function qbitRecheckAndWait(hash, onUpdate) {
  try {
    await qbitTorrentAction('recheck', hash);
    await qbitTorrentAction('resume', hash);
  } catch (_) {
    return false;
  }

  const deadline = Date.now() + 45 * 60 * 1000;
  while (Date.now() < deadline) {
    await new Promise((r) => setTimeout(r, 5000));
    let info;
    try {
      info = await qbitTorrentInfo(hash);
    } catch (_) {
      continue;
    }
    if (!info) return false;
    const pct = Math.round((info.progress || 0) * 100);
    const busy = /checking|queuedforchecking|moving|allocating/i.test(info.state || '');
    onUpdate?.(busy
      ? `qBittorrent is rechecking pieces (${pct}%)...`
      : `Waiting for qBittorrent to repair missing pieces (${pct}%)...`);
    if (!busy && info.progress >= 1) return true;
  }
  return false;
}

function scanFileDecode(filePath, durationSec, onProgress, useHw) {
  return new Promise((resolve) => {
    const args = [];
    if (useHw) {
      args.push('-hwaccel', 'vaapi', '-hwaccel_device', '/dev/dri/renderD128', '-hwaccel_output_format', 'vaapi');
    }
    args.push(
      '-v', 'error', '-nostdin',
      '-i', filePath,
      '-map', '0:v:0', '-map', '0:a:0?',
      '-f', 'null', '-progress', 'pipe:1', '-'
    );

    const proc = spawn('ffmpeg', args, { stdio: ['ignore', 'pipe', 'pipe'] });
    let stderr = '';
    let finished = false;
    let decodeSpeed = null;

    const finish = (result) => {
      if (finished) return;
      finished = true;
      clearTimeout(timer);
      resolve({ ...result, speed: decodeSpeed });
    };

    // A full decode of a 2h film is minutes, not seconds.
    const timer = setTimeout(() => {
      try { proc.kill('SIGKILL'); } catch (_) {}
      finish({ ok: false, code: -1, errors: ['verification timed out'], hwFailure: false });
    }, Math.min(45 * 60 * 1000, Math.max(5 * 60 * 1000, (durationSec || 0) * 2000)));

    proc.stdout.on('data', (buf) => {
      const matches = buf.toString().match(/out_time_us=(\d+)/g);
      if (!matches || !durationSec) return;
      const micros = parseInt(matches[matches.length - 1].split('=')[1], 10);
      const speedLine = buf.toString().match(/speed=([0-9.]+)x/);
      decodeSpeed = speedLine ? parseFloat(speedLine[1]) : null;
      onProgress?.({ pct: Math.min(99, Math.round((micros / 1e6 / durationSec) * 100)), speed: decodeSpeed });
    });

    proc.stderr.on('data', (buf) => { stderr += buf.toString(); });

    proc.on('error', () => finish({ ok: false, code: -1, errors: ['ffmpeg could not be started'], hwFailure: false }));

    proc.on('close', (code) => {
      const errors = stderr.split('\n').map((s) => s.trim()).filter(Boolean);
      const hwFailure = code !== 0 && /vaapi|hwaccel|hardware|no such device|function not implemented|device setup/i.test(stderr);
      finish({ ok: code === 0 && errors.length === 0, code, errors: errors.slice(0, 6), hwFailure });
    });
  });
}

async function scanFileForCorruption(filePath, durationSec, onProgress) {
  // Try GPU decode first (much faster), retry on the CPU if the iGPU cannot
  // handle this particular stream.
  let result = await scanFileDecode(filePath, durationSec, onProgress, true);
  if (!result.ok && result.hwFailure) {
    result = await scanFileDecode(filePath, durationSec, onProgress, false);
  }
  return result;
}

async function waitForRemuxToFinish(hash, timeoutMs, onProgress) {
  const deadline = Date.now() + timeoutMs;
  while (Date.now() < deadline) {
    const job = activeRemuxJobs.get(hash);
    if (job) {
      onProgress?.(job.progressPct || 0);
      if (job.status === 'ready' || job.status === 'compatible') return true;
      if (job.status === 'failed') return false;
    } else {
      const row = await pool.query('SELECT status FROM remux_jobs WHERE info_hash = $1', [hash]);
      const status = row.rows[0]?.status;
      if (status === 'ready' || status === 'compatible') return true;
    }
    await new Promise((r) => setTimeout(r, 3000));
  }
  return false;
}

async function runVerifyJob(hash) {
  const job = verifyJobs.get(hash);
  if (!job) return;

  job.decodeSpeed = null;  // will be filled in by scanFileDecode
  const torrentName = job.torrentName || '';
  let target = null;

  try {
    setVerifyState(hash, 'checking', 'Locating downloaded files...', 3);
    target = await resolveLocalQbitTargets(hash, null, null, true);

    if (!target?.rawVideoPath || !fs.existsSync(target.rawVideoPath)) {
      setVerifyState(hash, 'repairing', 'Source file is missing — rechecking with qBittorrent...', 8);
      const repaired = await qbitRecheckAndWait(hash, (msg) => setVerifyState(hash, 'repairing', msg, 12));
      if (!repaired) {
        setVerifyState(hash, 'failed', 'Source file is missing and qBittorrent could not repair it.', 100);
        return;
      }
      target = await resolveLocalQbitTargets(hash, null, null, true);
      if (!target?.rawVideoPath || !fs.existsSync(target.rawVideoPath)) {
        setVerifyState(hash, 'failed', 'Source file is still missing after recheck.', 100);
        return;
      }
    }

    let sourcePath = target.rawVideoPath;
    let sourceProbe = await probeFileFast(sourcePath, 15000);
    let sourceDuration = parseFloat(sourceProbe?.format?.duration || 0);

    if (!sourceDuration) {
      setVerifyState(hash, 'repairing', 'Source file is unreadable — rechecking with qBittorrent...', 12);
      const repaired = await qbitRecheckAndWait(hash, (msg) => setVerifyState(hash, 'repairing', msg, 16));
      if (!repaired) {
        setVerifyState(hash, 'failed', 'Source file is unreadable and could not be repaired.', 100);
        return;
      }
      target = await resolveLocalQbitTargets(hash, null, null, true);
      sourcePath = target?.rawVideoPath || sourcePath;
      sourceProbe = await probeFileFast(sourcePath, 15000);
      sourceDuration = parseFloat(sourceProbe?.format?.duration || 0);
      if (!sourceDuration) {
        setVerifyState(hash, 'failed', 'Source file is still unreadable after recheck.', 100);
        return;
      }
    }

    // --- 1. Decode the entire source file ---
    setVerifyState(hash, 'scanning-source', 'Decoding the source file to look for corrupt frames...', 15);
    let sourceScan = await scanFileForCorruption(sourcePath, sourceDuration, (data) => {
      const { pct, speed } = data;
      const speedStr = speed !== null ? ` (${speed.toFixed(1)}x)` : '';
      setVerifyState(hash, 'scanning-source', `Decoding source file... ${pct}%${speedStr}`, 15 + Math.round(pct * 0.3));
    });

    if (!sourceScan.ok) {
      setVerifyState(hash, 'repairing', 'Corruption found in the source — asking qBittorrent to recheck...', 48);
      const repaired = await qbitRecheckAndWait(hash, (msg) => setVerifyState(hash, 'repairing', msg, 50));
      if (!repaired) {
        setVerifyState(hash, 'failed', `Source is corrupt (${sourceScan.errors[0] || 'decode error'}) and could not be repaired.`, 100);
        return;
      }

      target = await resolveLocalQbitTargets(hash, null, null, true);
      sourcePath = target?.rawVideoPath || sourcePath;
      const reprobe = await probeFileFast(sourcePath, 15000);
      sourceDuration = parseFloat(reprobe?.format?.duration || 0) || sourceDuration;

      setVerifyState(hash, 'scanning-source', 'Re-checking the repaired source file...', 55);
      sourceScan = await scanFileForCorruption(sourcePath, sourceDuration, (data) => {
        const { pct, speed } = data;
        const speedStr = speed !== null ? ` (${speed.toFixed(1)}x)` : '';
        setVerifyState(hash, 'scanning-source', `Re-checking repaired source... ${pct}%${speedStr}`, 55 + Math.round(pct * 0.2));
      });
      if (!sourceScan.ok) {
        setVerifyState(hash, 'failed', `Source is still corrupt after recheck (${sourceScan.errors[0] || 'decode error'}).`, 100);
        return;
      }
    }

    // --- 2. Check the remuxed copy, if there is one ---
    const dbRow = await pool.query('SELECT * FROM remux_jobs WHERE info_hash = $1', [hash]);
    const dbJob = dbRow.rows[0] || null;

    if (dbJob && dbJob.status === 'compatible') {
      setVerifyState(hash, 'ok', 'Verified — source decodes cleanly and needs no remux.', 100);
      return;
    }

    if (activeRemuxJobs.get(hash)?.status === 'remuxing') {
      setVerifyState(hash, 'waiting', 'A remux is already running — waiting for it to finish...', 78);
      const finished = await waitForRemuxToFinish(hash, 90 * 60 * 1000, (pct) => {
        setVerifyState(hash, 'waiting', `Waiting for the running remux... ${pct}%`, 78 + Math.round(pct * 0.1));
      });
      if (!finished) {
        setVerifyState(hash, 'failed', 'The running remux did not finish in time.', 100);
        return;
      }
    }

    const outputPath = dbJob?.output_path?.endsWith('.mh-ready.mp4')
      ? dbJob.output_path
      : path.join(path.dirname(sourcePath), `${path.basename(sourcePath, path.extname(sourcePath))}.mh-ready.mp4`);

    setVerifyState(hash, 'checking-output', 'Checking the remuxed file...', 82);
    const outputComplete = await isRemuxOutputComplete(sourcePath, outputPath);
    let outputScan = { ok: false, errors: ['remuxed file is missing or incomplete'] };

    if (outputComplete) {
      outputScan = await scanFileForCorruption(outputPath, sourceDuration, (data) => {
        const { pct, speed } = data;
        const speedStr = speed !== null ? ` (${speed.toFixed(1)}x)` : '';
        setVerifyState(hash, 'checking-output', `Decoding remuxed file... ${pct}%${speedStr}`, 82 + Math.round(pct * 0.15));
      });
    }

    if (!outputScan.ok) {
      setVerifyState(hash, 'repairing', 'Remuxed file is incomplete or corrupt — rebuilding it from the verified source...', 90);
      try { if (fs.existsSync(outputPath)) fs.unlinkSync(outputPath); } catch (_) {}
      activeRemuxJobs.delete(hash);
      await pool.query(
        `UPDATE remux_jobs
            SET status = 'failed', details = 'Verification found a bad output; rebuilding', updated_at = CURRENT_TIMESTAMP
          WHERE info_hash = $1`,
        [hash]
      );
      await evaluateAndTriggerPostDownloadRemux(hash, torrentName || dbJob?.torrent_name || '');

      // Give it a moment, then make sure a job actually started. Otherwise the
      // wait below would sit idle for two hours before failing.
      await new Promise((r) => setTimeout(r, 1500));
      const startedRow = await pool.query('SELECT status, details FROM remux_jobs WHERE info_hash = $1', [hash]);
      if (!activeRemuxJobs.has(hash) && startedRow.rows[0]?.status !== 'remuxing') {
        setVerifyState(hash, 'failed', `Could not start a rebuild: ${startedRow.rows[0]?.details || 'source file not found'}`, 100);
        return;
      }

      const rebuilt = await waitForRemuxToFinish(hash, 120 * 60 * 1000, (pct) => {
        const speedStr = decodeSpeed !== null ? ` (${decodeSpeed.toFixed(1)}x)` : '';
        setVerifyState(hash, 'repairing', `Rebuilding remux... ${pct}%${speedStr}`, 90 + Math.round(pct * 0.09));
      });
      if (!rebuilt) {
        setVerifyState(hash, 'failed', 'Rebuild did not finish in time.', 100);
        return;
      }
      if (!(await isRemuxOutputComplete(sourcePath, outputPath))) {
        setVerifyState(hash, 'failed', 'Rebuilt file still does not match the source length.', 100);
        return;
      }
      setVerifyState(hash, 'fixed', 'Problems found and repaired — the file is now complete and healthy.', 100);
      return;
    }

    setVerifyState(hash, 'ok', 'Verified — full decode of both the source and the remuxed file is clean.', 100);
  } catch (err) {
    setVerifyState(hash, 'failed', `Verification error: ${err.message}`, 100);
  }
}

app.post('/api/admin/downloads/:infoHash/verify', requireAdmin, async (req, res) => {
  const hash = String(req.params.infoHash || '').toLowerCase();
  if (!/^[a-f0-9]{40}$/.test(hash)) {
    return res.status(400).json({ error: 'Invalid info hash' });
  }
  if (!isQbitConfigured()) {
    return res.status(400).json({ error: 'qBittorrent is not configured' });
  }

  const existing = verifyJobs.get(hash);
  if (existing && !['ok', 'fixed', 'failed'].includes(existing.status)) {
    return res.json({ ok: true, state: getVerifyState(hash) });
  }

  let torrentName = '';
  try {
    const info = await qbitTorrentInfo(hash);
    torrentName = info?.name || '';
  } catch (_) {}

  verifyJobs.set(hash, {
    status: 'queued',
    details: 'Queued for verification...',
    progress: 0,
    torrentName,
    startedAt: Date.now(),
    updatedAt: Date.now()
  });
  verifyQueue.push(hash);
  pumpVerifyQueue();

  res.json({ ok: true, state: getVerifyState(hash) });
});

app.get('/api/admin/downloads/:infoHash/verify', requireAdmin, (req, res) => {
  res.json({ state: getVerifyState(req.params.infoHash) });
});

app.post('/api/dispatch/qbittorrent', requireAuth, async (req, res) => {
  const { magnetUrl, infoHash, makePermanent, tmdbId, mediaType, title, driveId, customSavePath } = req.body;
  if (!magnetUrl) return res.status(400).json({ error: 'Missing magnetUrl' });
  if (!isQbitConfigured()) {
    return res.status(503).json({ error: 'qBittorrent is not configured. Set QBIT_URL, QBIT_USER and QBIT_PASS in .env.' });
  }

  try {
    const driveSettings = await getStorageDriveSettings();
    let targetQbitPath = driveSettings.qbitDefaultPath || '/downloads';
    let targetLabel = 'Default Drive';

    if (driveId && Array.isArray(driveSettings.customDrives)) {
      const matchedDrive = driveSettings.customDrives.find(d => d.id === driveId);
      if (matchedDrive) {
        targetQbitPath = matchedDrive.qbitPath || matchedDrive.hostPath;
        targetLabel = matchedDrive.label;
      }
    } else if (customSavePath) {
      targetQbitPath = String(customSavePath).trim();
      targetLabel = targetQbitPath;
    }

    const headers = await getQbitAuthHeaders();
    const addParams = new URLSearchParams();
    addParams.append('urls', magnetUrl);
    if (targetQbitPath) {
      addParams.append('savepath', targetQbitPath);
    }

    await axios.post(`${CONFIG.qbitUrl}/api/v2/torrents/add`, addParams, {
      headers: {
        ...headers,
        'Content-Type': 'application/x-www-form-urlencoded'
      },
      timeout: 4000
    });

    const cleanHash = infoHash ? String(infoHash).toLowerCase() : (extractHashFromRecord({ magnetUrl }) || '');
    enableSequentialDownload(cleanHash);
    if (makePermanent && cleanHash) {
      await pool.query(
        `INSERT INTO permanent_torrents (info_hash, tmdb_id, media_type, title, marked_by)
         VALUES ($1, $2, $3, $4, $5)
         ON CONFLICT (info_hash) DO NOTHING`,
        [cleanHash, tmdbId || null, mediaType || 'movie', title || 'Saved Media', req.user.id]
      );
    }

    await logAuditEvent(req, 'QBIT_DISPATCH', `Dispatched torrent to ${targetLabel} (${targetQbitPath})${makePermanent ? ' [PERMANENT]' : ''}: ${title || cleanHash}`);
    await notifyAccountsByDiscordHandle(
      req.user.id,
      `Download started on **${targetLabel}** (\`${targetQbitPath}\`): \`${title || cleanHash}\`${makePermanent ? ' (Marked Permanent)' : ''}`
    );

    res.json({
      success: true,
      message: `Dispatched to ${targetLabel}`,
      savePath: targetQbitPath,
      isPermanent: Boolean(makePermanent)
    });
  } catch (err) {
    res.status(502).json({
      success: false,
      error: `qBittorrent WebUI unreachable at ${CONFIG.qbitUrl} (${err.message})`
    });
  }
});

app.post('/api/qbit/control', requireAdmin, async (req, res) => {
  const { hash, action, deleteFiles = true } = req.body;
  if (!hash || !action) return res.status(400).json({ error: 'Missing hash or action' });
  if (!isQbitConfigured()) {
    return res.status(503).json({ error: 'qBittorrent is not configured. Set QBIT_URL, QBIT_USER and QBIT_PASS in .env.' });
  }
  const cleanHash = String(hash).toLowerCase();

  try {
    if (action === 'delete') {
      const permCheck = await pool.query('SELECT info_hash FROM permanent_torrents WHERE info_hash = $1', [cleanHash]);
      if (permCheck.rows.length && !req.user.canDeletePermanent) {
        return res.status(403).json({ error: 'This torrent is marked Permanent and cannot be deleted without Permanent Delete permissions.' });
      }
    }

    const headers = await getQbitAuthHeaders();
    const params = new URLSearchParams();
    params.append('hashes', cleanHash);

    // qBittorrent 5 renamed these: pause/resume became stop/start, and the old
    // names answer 404 — which the page then reported as "no longer has that
    // torrent". Try the modern name and fall back for older builds.
    let endpoint = '';
    let fallbackEndpoint = '';
    if (action === 'pause') {
      endpoint = '/api/v2/torrents/stop';
      fallbackEndpoint = '/api/v2/torrents/pause';
    } else if (action === 'resume') {
      endpoint = '/api/v2/torrents/start';
      fallbackEndpoint = '/api/v2/torrents/resume';
    }
    else if (action === 'delete') {
      endpoint = '/api/v2/torrents/delete';
      params.append('deleteFiles', String(Boolean(deleteFiles)));
      await pool.query('DELETE FROM permanent_torrents WHERE info_hash = $1', [cleanHash]);
      await pool.query('DELETE FROM remux_jobs WHERE info_hash = $1', [cleanHash]).catch(() => {});
      activeRemuxJobs.delete(cleanHash);
      downloadsCache = { at: 0, items: [] };
    } else {
      return res.status(400).json({ error: 'Unknown action' });
    }

    const post = (path) =>
      axios.post(`${CONFIG.qbitUrl}${path}`, params, {
        headers: { ...headers, 'Content-Type': 'application/x-www-form-urlencoded' },
        timeout: 4000
      });

    try {
      await post(endpoint);
    } catch (err) {
      // An older qBittorrent only knows the old names. A 404 on the modern
      // name is that, not a missing torrent — so try the fallback before
      // reporting anything.
      if (fallbackEndpoint && err.response && err.response.status === 404) {
        await post(fallbackEndpoint);
      } else {
        throw err;
      }
    }

    await logAuditEvent(req, `QBIT_${action.toUpperCase()}`, `Executed ${action} on torrent ${cleanHash.slice(0, 8)}`);
    res.json({ success: true });
  } catch (err) {
    if (err.response && err.response.status === 404) {
      return res.status(404).json({
        error:
          'qBittorrent no longer has that torrent — or its pause/resume endpoint moved (it renamed them to stop/start in version 5).'
      });
    }
    res.status(500).json({ error: err.message });
  }
});

/**
 * The release to press Play on — chosen once, here, where the content is known.
 *
 * "Best" is not "biggest". Size is judged per hour of what is actually being
 * watched (a film's runtime, or an episode's forty-odd minutes), so a 60 GB
 * film and a 60 GB series pack are both wrong for streaming while a 2 GB
 * episode is right. Season packs are how you download a series, never the way
 * to watch one episode, so they are penalised and, when a provably-exact single
 * episode exists, excluded from the pick entirely.
 */
function streamScore(s, isEpisode, hours) {
  const gb = Number(s.size_bytes || 0) / 1073741824;
  const title = String(s.release_title || '').toLowerCase();
  let value = 0;
  value += /2160|4k/.test(title) ? 500 : /1080/.test(title) ? 400 : /720/.test(title) ? 300 : 200;
  if (/remux/.test(title)) value += 50;
  else if (/bluray|blu-ray/.test(title)) value += 30;
  else if (/web-dl|webdl/.test(title)) value += 20;
  else if (/webrip|web-rip/.test(title)) value += 10;
  else if (/hdts| cam|camrip/.test(title)) value -= 200;
  if (/dolby vision| dovi|\.dv\.|dvh1|dvhe/.test(title)) value += 5;
  else if (/hdr|hlg/.test(title)) value += 3;

  if (gb > 0) {
    const perHour = gb / hours;
    // Comfortably streamable: about 8 GB/h for a film, 2 GB/h for an episode.
    const ideal = isEpisode ? 2.0 : 8.0;
    const hard = isEpisode ? 4.0 : 16.0;
    if (perHour > hard * 2) value -= 420;
    else if (perHour > hard) value -= 160;
    else if (perHour > ideal) value -= 50;
    // Reward using the budget: a 3 GB 4K episode is a better picture than a
    // 0.7 GB one, and the penalty above still has the final say on giants.
    value += Math.min(30, Math.round(perHour * 3));
  }
  // AV1 is not decodable everywhere — the viewer's box, the emulator and
  // many TV chips fall back to a transcode, which is exactly the stutter
  // this rule exists to avoid. It only wins when it is the only option.
  if (/av1/.test(title)) value -= 60;
  if (s.is_season_pack) value -= 260;
  return value;
}

/**
 * The sources for one request, best first. The top of the list is what the
 * "best" badge points at; the rest is what the fallback walks when the chosen
 * source turns out not to contain the episode.
 */
function rankStreams(streams, { mediaType, season, episode, runtimeMinutes }) {
  if (!Array.isArray(streams) || !streams.length) return [];
  const isEpisode = mediaType === 'tv' && Number(episode) > 0 && Number(season) >= 0;
  const hours = isEpisode
    ? Math.max(0.4, (Number(runtimeMinutes) || 45) / 60)
    : Math.max(1, (Number(runtimeMinutes) || 120) / 60);

  // Prefer a source that is provably the requested episode. A season pack is
  // returned for the whole season, but a PARTIAL pack (say S01E01-08) does not
  // contain episode 9 — so the "best" badge must point at an exact single
  // episode when one exists, and only fall back to a pack when it is the only
  // option. (The server refuses a wrong file at play time regardless.)
  let candidates = streams;
  if (isEpisode) {
    const wantS = Number(season);
    const wantE = Number(episode);
    const exact = streams.filter((s) =>
      !s.is_season_pack && Number(s.season_number) === wantS && Number(s.episode_number) === wantE);
    if (exact.length) candidates = exact;
  }

  return [...candidates].sort((a, b) =>
    streamScore(b, isEpisode, hours) - streamScore(a, isEpisode, hours) ||
    Number(b.seeders || 0) - Number(a.seeders || 0) ||
    Number(a.size_bytes || 0) - Number(b.size_bytes || 0)
  );
}

function pickBestStream(streams, info) {
  const ranked = rankStreams(streams, info);
  return ranked[0] ? ranked[0].info_hash : null;
}

// ---------------------------------------------------------------------------
// Episode fallback — when the chosen source cannot serve the requested episode
// ---------------------------------------------------------------------------

// Can this source serve (season, episode)? 'local' = in qBittorrent and on disk,
// 'webtorrent' = already in the app's own client, null = no. Never adds a
// torrent: only a source that can play right now counts.
async function sourceServesEpisode(infoHash, season, episode) {
  try {
    const local = await resolveLocalQbitTargets(infoHash, season, episode, false, true);
    if (local && local.fullVideoPath) return 'local';
  } catch (_) {}
  try {
    const client = await getWebTorrentClient();
    let torrent = client.get(String(infoHash).toLowerCase());
    if (torrent && typeof torrent.then === 'function') torrent = await torrent;
    if (torrent && torrent.ready && torrent.files && torrent.files.length) {
      const videoFiles = torrent.files.filter((f) => /\.(mp4|mkv|webm|avi|m4v|ts)$/i.test(f.name));
      if (selectVideoFileForEpisode(videoFiles, season, episode, torrent.name || '', false)) return 'webtorrent';
    }
  } catch (_) {}
  return null;
}

const fallbackSourceCache = new Map(); // key -> { at, hash, where }
// The next-best source (after `infoHash`) for the same title+season+episode that
// provably contains the episode, as { hash, where } — or null. Walks the ranking
// the source list already uses and checks each candidate's real file list.
//
// Only the hash (never a URL) is cached: the redirect URL is rebuilt per request
// from the caller's own query, so one viewer's `share` token can never be served
// to another viewer out of this cache.
async function findFallbackEpisodeSource({ infoHash, season, episode }) {
  const wantE = parseInt(episode, 10);
  if (!(wantE > 0)) return null;
  const key = String(infoHash || '').toLowerCase();
  const cacheKey = `${key}|${parseInt(season, 10)}|${wantE}`;
  const hit = fallbackSourceCache.get(cacheKey);
  if (hit && Date.now() - hit.at < 15000) {
    return hit.hash ? { hash: hit.hash, where: hit.where } : null;
  }

  let row = null;
  try {
    const { rows } = await pool.query('SELECT imdb_id, tmdb_id FROM torrent_streams WHERE info_hash = $1', [key]);
    row = rows[0] || null;
  } catch (_) { return null; }
  if (!row) return null;
  let candidates = [];
  try {
    candidates = await queryLocalStreams({ imdbId: row.imdb_id, tmdbId: row.tmdb_id, type: 'tv', season, episode, includeDormant: false });
  } catch (_) { return null; }

  const ranked = rankStreams(candidates, { mediaType: 'tv', season, episode });
  const tried = new Set([key]);
  let found = null;
  for (const s of ranked.slice(0, 8)) {
    const hash = String(s.info_hash || '').toLowerCase();
    if (!hash || tried.has(hash)) continue;
    tried.add(hash);
    const where = await sourceServesEpisode(hash, season, episode);
    if (where) { found = { hash, where }; break; }
  }
  fallbackSourceCache.set(cacheKey, {
    at: Date.now(),
    hash: found ? found.hash : '',
    where: found ? found.where : ''
  });
  return found;
}

// The chosen source cannot serve the episode: try another (a 302 the player
// follows), else answer with a structured error the client can show instead of
// spinning forever. Returns true once it has responded.
//
// The redirect stays in the family the client asked for (`routeBase`), so a
// transcode request is not silently handed a direct stream, and it carries the
// request's own query params over — most importantly a guest's `share` token,
// without which the followed request would 401.
async function handleEpisodeNotInSource(res, req, infoHash, season, episode, routeBase = '/api/stream') {
  const wantE = parseInt(episode, 10);
  if (!(wantE > 0)) return false;
  const found = await findFallbackEpisodeSource({ infoHash, season, episode }).catch(() => null);
  if (found) {
    const base = routeBase === '/api/stream/transcode'
      ? '/api/stream/transcode'
      : (found.where === 'local' ? '/api/stream/local' : '/api/stream');
    const qs = new URLSearchParams();
    for (const [k, v] of Object.entries(req.query || {})) {
      if (k === 'season' || k === 'episode') continue;
      if (typeof v === 'string') qs.set(k, v);
    }
    qs.set('season', String(season));
    qs.set('episode', String(wantE));
    res.redirect(302, `${base}/${found.hash}?${qs.toString()}`);
    return true;
  }
  console.warn(`[STREAM] no source contains S${parseInt(season, 10)}E${wantE} (from ${String(infoHash).slice(0, 8)})`);
  res.status(404).json({ error: 'episode_not_in_source', season: parseInt(season, 10), episode: wantE });
  return true;
}

/** The runtime of what is being watched, when the warehouse knows it. */
async function lookupRuntimeMinutes(mediaType, tmdbId) {
  try {
    const { rows } = await pool.query(
      'SELECT runtime, episode_run_time FROM local_media_catalog WHERE media_type = $1 AND tmdb_id = $2 LIMIT 1',
      [mediaType === 'tv' ? 'tv' : 'movie', Number(tmdbId)]
    );
    if (!rows.length) return null;
    if (mediaType === 'tv') {
      const ert = rows[0].episode_run_time;
      if (Array.isArray(ert) && ert.length && Number(ert[0]) > 0) return Number(ert[0]);
      return null;
    }
    return rows[0].runtime > 0 ? rows[0].runtime : null;
  } catch (_) {
    return null;
  }
}

function markBestStream(streams, info) {
  const hash = pickBestStream(streams, info);
  return {
    bestHash: hash,
    streams: (streams || []).map((s) => ({ ...s, best: s.info_hash === hash }))
  };
}

// --- TORRENT INDEXER SEARCH & STREAMS ROUTES ---
app.get('/api/source/:type/:tmdbId/cached', requireAuth, async (req, res) => {
  const startTimer = performance.now();
  try {
    const { type, tmdbId } = req.params;
    const { season, episode, imdbId: passedImdbId, includeDormant } = req.query;

    let imdbId = passedImdbId || null;
    if (!imdbId) {
      const resolved = await resolveCanonicalIds(type, tmdbId);
      imdbId = resolved.imdbId;
    }

    const streams = await queryLocalStreams({
      imdbId,
      tmdbId: parseInt(tmdbId, 10),
      type,
      season,
      episode,
      includeDormant: includeDormant === 'true'
    });

    const runtimeMinutes = await lookupRuntimeMinutes(type, tmdbId);
    const marked = markBestStream(streams, { mediaType: type, season, episode, runtimeMinutes });
    res.json({
      source: 'cache',
      imdbId,
      tmdbId: parseInt(tmdbId, 10),
      count: marked.streams.length,
      streams: marked.streams,
      bestHash: marked.bestHash,
      timeMs: Math.round(performance.now() - startTimer)
    });
  } catch (err) {
    res.status(500).json({ error: err.message, streams: [] });
  }
});

app.get('/api/source/:type/:tmdbId/live', requireAuth, async (req, res) => {
  const startTimer = performance.now();
  try {
    const { type, tmdbId } = req.params;
    const { season, episode, imdbId: passedImdbId, title = '', year = '', includeDormant } = req.query;

    let imdbId = passedImdbId || null;
    if (!imdbId) {
      const resolved = await resolveCanonicalIds(type, tmdbId);
      imdbId = resolved.imdbId;
    }

    // A client can forget to send the title (and year). Recover them from TMDB
    // so the indexer query is still precise: an empty query returns unrelated
    // releases, every one of which is then filtered out, making the title look
    // like it has no sources at all.
    let queryTitle = title;
    let queryYear = year;
    if (!queryTitle || !queryYear) {
      try {
        const details = await fetchTmdbCached(`${type}/${tmdbId}`);
        if (!queryTitle) queryTitle = details?.title || details?.name || '';
        if (!queryYear) {
          const date = details?.release_date || details?.first_air_date || '';
          if (date) queryYear = String(date).slice(0, 4);
        }
      } catch (_) {}
    }

    const discovered = [];
    let indexerWarning = null;

    if (type === 'movie' && imdbId) {
      try {
        const ytsRes = await axios.get('https://yts.mx/api/v2/list_movies.json', {
          params: { query_term: imdbId },
          timeout: 4500
        });
        const movies = ytsRes.data?.data?.movies || [];
        const requestedImdbForYts = normalizeImdbId(imdbId);
        for (const m of movies) {
          if (normalizeImdbId(m.imdb_code) !== requestedImdbForYts || !m.torrents) continue;
          for (const t of m.torrents) {
            if (!t.hash) continue;
            const relTitle = `${m.title_long} [${t.quality}] [${t.type || 'WEB'}] [YTS]`;
            discovered.push({
              infoHash: t.hash.toLowerCase(),
              imdbId,
              tmdbId: parseInt(tmdbId, 10),
              mediaType: 'movie',
              releaseTitle: relTitle,
              quality: parseQuality(t.quality),
              sizeBytes: t.size_bytes || 0,
              seeders: parseInt(t.seeds, 10) || 0,
              leechers: parseInt(t.peers, 10) || 0,
              seasonNumber: null,
              episodeNumber: null,
              isSeasonPack: false,
              sourceIndexer: 'YTS',
              magnetUrl: buildMagnet(t.hash, relTitle)
            });
          }
        }
      } catch (_) {}
    }

    if (isProwlarrConfigured()) {
      try {
        let preciseQuery = queryTitle;
        if (type === 'movie' && queryYear) {
          preciseQuery = `${queryTitle} ${queryYear}`;
        } else if (type === 'tv' && season) {
          preciseQuery = `${queryTitle} S${String(season).padStart(2, '0')}`;
        }

        // Prowlarr's search is fuzzy and can return unrelated titles. Keep only
        // results that are provably about the requested title: an exact IMDb
        // match when both sides have one, otherwise a parsed title match.
        // Substring matching is not enough: "It" matched "10 bITs", "JItsuryoku"
        // and every other release containing those letters. This is the same
        // approach Torrentio uses: parse the release name, then require the
        // title to match exactly and the year to agree.
        const tokenizeTitle = (value) => String(value || '')
          .toLowerCase()
          .replace(/&/g, ' and ')
          .replace(/[^a-z0-9]+/g, ' ')
          .trim()
          .split(' ')
          .filter(Boolean);

        // Releases often start with a group tag: "[EMBER] Black Clover ...".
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

        // Tokens that end the title portion of a release name.
        const isReleaseStopToken = (token) => {
          if (!token) return false;
          if (/^(19|20)\d{2}$/.test(token)) return true;
          if (/^\d{3,4}p$/.test(token)) return true;
          if (/^s\d{1,2}(e\d{1,3})?$/.test(token)) return true;
          if (/^e\d{1,3}$/.test(token)) return true;
          return RELEASE_STOP_TOKENS.has(token);
        };

        // True when the release name starts with the requested title and the
        // next token is a release marker (year, resolution, codec, SxxExx).
        const startsWithRequestedTitle = (tokens, requested) => {
          if (!requested.length || requested.length > tokens.length) return false;
          for (let i = 0; i < requested.length; i++) {
            if (tokens[i] !== requested[i]) return false;
          }
          return tokens.length === requested.length || isReleaseStopToken(tokens[requested.length]);
        };
        const requestedImdb = normalizeImdbId(imdbId);
        const requestedTitleTokens = tokenizeTitle(queryTitle);
        const requestedYear = parseInt(queryYear, 10) || null;

        const toStream = (item, hash) => {
          const tvMeta = parseTvInfo(item.title, type);
          return {
            infoHash: hash,
            imdbId: normalizeImdbId(item.imdbId) || requestedImdb || imdbId,
            tmdbId: parseInt(tmdbId, 10),
            mediaType: type,
            releaseTitle: item.title,
            quality: parseQuality(item.title),
            sizeBytes: item.size || 0,
            seeders: parseInt(item.seeders, 10) || 0,
            leechers: parseInt(item.leechers, 10) || 0,
            seasonNumber: tvMeta.season,
            episodeNumber: tvMeta.episode,
            isSeasonPack: tvMeta.isSeasonPack,
            sourceIndexer: item.indexer || 'Prowlarr',
            magnetUrl: buildMagnet(hash, item.title)
          };
        };

        const seenHashes = new Set();
        const pushStream = (stream) => {
          if (!stream || seenHashes.has(stream.infoHash)) return;
          seenHashes.add(stream.infoHash);
          discovered.push(stream);
        };

        const acceptItem = (item) => {
          const itemImdb = normalizeImdbId(item.imdbId);
          const releaseTokens = tokenizeTitle(stripLeadingGroups(item.title));
          let titleMatches = startsWithRequestedTitle(releaseTokens, requestedTitleTokens);
          if (titleMatches && type === 'movie' && requestedYear) {
            // A short/generic title ("It", "Up", "Her") needs the year to
            // disambiguate: "It Follows (2014)" is not "It (2017)".
            const releaseYearToken = releaseTokens.find((t) => /^(19|20)\d{2}$/.test(t));
            if (releaseYearToken && Math.abs(parseInt(releaseYearToken, 10) - requestedYear) > 1) {
              titleMatches = false;
            }
          }

          if (requestedImdb && itemImdb) {
            if (itemImdb !== requestedImdb) return null;
          } else if (!titleMatches) {
            return null;
          }

          const hash = extractHashFromRecord(item);
          if (hash) return toStream(item, hash);
          if (item.downloadUrl) {
            const stream = toStream(item, null);
            stream.magnetUrl = null;
            stream.downloadUrl = item.downloadUrl;
            return stream;
          }
          return null;
        };

        // Query every indexer in parallel instead of letting Prowlarr fan out
        // internally. The aggregate endpoint waits for its slowest indexer
        // (LimeTorrents ~13s, 1337x ~9s; measured 35s end-to-end), while doing
        // the fan-out ourselves returns the fast sites in ~2s. Slow indexers
        // keep running after we respond, and their results are stored so the
        // next lookup is complete.
        const SEARCH_DEADLINE_MS = 8000;
        const indexers = await getProwlarrIndexers();
        const collected = [];
        const handled = new Set();
        const collect = (ix, items) => {
          if (handled.has(ix.id)) return;
          handled.add(ix.id);
          for (const item of items) {
            const stream = acceptItem(item);
            if (stream) collected.push(stream);
          }
        };
        const tasks = indexers.map((ix) => axios.get(`${CONFIG.prowlarrUrl}/api/v1/search`, {
          params: { query: preciseQuery, type: 'search', indexerIds: ix.id },
          headers: { 'X-Api-Key': CONFIG.prowlarrApiKey },
          timeout: 60000
        }).then((r) => collect(ix, r.data || [])).catch(() => collect(ix, [])));
        const allDone = Promise.all(tasks);
        await Promise.race([allDone, new Promise((resolve) => setTimeout(resolve, SEARCH_DEADLINE_MS))]);

        const pendingHash = [];
        let cursor = 0;
        const ingestCollected = (persist) => {
          while (cursor < collected.length) {
            const stream = collected[cursor++];
            if (stream.infoHash) {
              if (persist) upsertTorrentStream(stream).catch(() => {});
              else pushStream(stream);
            } else {
              pendingHash.push(stream);
            }
          }
        };
        ingestCollected(false);

        const stillRunning = indexers.length - handled.size;
        if (stillRunning > 0) {
          indexerWarning = `${stillRunning} slower indexer(s) still loading; refresh in a few seconds for more.`;
          allDone.then(() => {
            ingestCollected(true);
            if (pendingHash.length) {
              pendingHash.sort((a, b) => b.seeders - a.seeders);
              scheduleHashRecovery(pendingHash);
              pendingHash.length = 0;
            }
          }).catch(() => {});
        }

        // Most-seeded first so the background queue spends its time on the
        // torrents people will actually pick.
        if (pendingHash.length) {
          pendingHash.sort((a, b) => b.seeders - a.seeders);
          scheduleHashRecovery(pendingHash);
          pendingHash.length = 0;
        }
      } catch (pErr) {
        console.warn('[PROWLARR LIVE WARN]', pErr.message);
        indexerWarning = /timeout/i.test(pErr.message)
          ? 'Indexer search timed out; showing cached results only. Try Deep Search again.'
          : `Indexer search failed: ${pErr.message}`;
      }
    }

    for (const d of discovered) {
      await upsertTorrentStream(d);
    }

    const updatedStreams = await queryLocalStreams({
      imdbId,
      tmdbId: parseInt(tmdbId, 10),
      type,
      season,
      episode,
      includeDormant: includeDormant === 'true'
    });

    const runtimeMinutes = await lookupRuntimeMinutes(type, tmdbId);
    const marked = markBestStream(updatedStreams, { mediaType: type, season, episode, runtimeMinutes });
    res.json({
      source: 'live',
      imdbId,
      tmdbId: parseInt(tmdbId, 10),
      newlyFound: discovered.length,
      warning: indexerWarning,
      streams: marked.streams,
      bestHash: marked.bestHash,
      timeMs: Math.round(performance.now() - startTimer)
    });
  } catch (err) {
    res.status(500).json({ error: err.message, streams: [] });
  }
});

// ============================================================================
// RESOLVE LOCAL OR REMUXED DISK PATHS (MULTI-DRIVE AWARE)
// ============================================================================
async function mapQbitPathToHostPath(qbitSavePath = '') {
  const driveSettings = await getStorageDriveSettings();
  const sorted = [...(driveSettings.customDrives || [])]
    .filter((d) => d && d.qbitPath)
    .sort((a, b) => String(b.qbitPath).length - String(a.qbitPath).length);
  for (const d of sorted) {
    if (d.qbitPath && qbitSavePath.startsWith(d.qbitPath)) {
      return qbitSavePath.replace(d.qbitPath, d.hostPath);
    }
  }
  if (qbitSavePath.startsWith('/downloads')) {
    return qbitSavePath.replace('/downloads', '/root/downloads');
  }
  return qbitSavePath;
}

/**
 * New torrents download in rarest-first order, which leaves the front of the
 * film missing — useless for watching while it downloads. Sequential download
 * plus first/last-piece priority makes the start of the file (and the MP4
 * index at the end) arrive first, so playback can begin after a small buffer
 * and stay ahead of the download.
 */
async function enableSequentialDownload(cleanHash) {
  if (!cleanHash) return;
  try {
    const headers = await getQbitAuthHeaders();
    // The torrent is not always listed the instant it is added.
    let torrent = null;
    for (let attempt = 0; attempt < 4 && !torrent; attempt++) {
      const info = await axios
        .get(`${CONFIG.qbitUrl}/api/v2/torrents/info?hashes=${cleanHash}`, { headers, timeout: 3000 })
        .catch(() => null);
      torrent = info && info.data && info.data[0] ? info.data[0] : null;
      if (!torrent) await new Promise((r) => setTimeout(r, 700));
    }
    if (!torrent) return;
    const post = (path) =>
      axios.post(`${CONFIG.qbitUrl}/api/v2/torrents/${path}`,
        new URLSearchParams({ hashes: cleanHash }),
        { headers: { ...headers, 'Content-Type': 'application/x-www-form-urlencoded' }, timeout: 3000 }
      ).catch(() => {});
    if (!torrent.seq_dl) await post('toggleSequentialDownload');
    if (!torrent.f_l_piece_prio) await post('toggleFirstLastPiecePrio');
  } catch (_) {}
}

// Choose the file inside a torrent that holds the requested episode.
//
// For a TV episode request we return ONLY a provable match, or null — never a
// "largest file" guess. Guessing the largest file is exactly how a season pack
// used to serve the wrong episode. For movies (no episode) the largest file is
// correct, so that is what we return then.
function selectVideoFileForEpisode(videoFiles, season, episode, torrentName = '', allowLargestWithoutEpisode = true) {
  if (!Array.isArray(videoFiles) || !videoFiles.length) return null;
  const sizeOf = (f) => Number(f.size != null ? f.size : f.length) || 0;
  const wantS = parseInt(season, 10);
  const wantE = parseInt(episode, 10);
  const wantsEpisode = Number.isInteger(wantE) && wantE > 0 && Number.isInteger(wantS) && wantS >= 0;
  if (!wantsEpisode) {
    // No episode was named. One video file is unambiguous (a film, or a
    // single-episode torrent) — serve it. Several means a pack, and picking one
    // at random is exactly how the wrong episode used to play — refuse, unless
    // the caller is an internal job (remux/verify) that wants the main file.
    if (allowLargestWithoutEpisode || videoFiles.length === 1) {
      return videoFiles.reduce((a, b) => (sizeOf(a) >= sizeOf(b) ? a : b));
    }
    return null;
  }
  const fallbackSeason = torrentName ? parseTvInfo(torrentName).season : null;
  return videoFiles.find((f) => fileMatchesEpisode(f.name || f.path || '', wantS, wantE, fallbackSeason)) || null;
}

// What the warehouse says this torrent IS (a single episode, or a season pack).
// Used only when a client forgets to name the episode, so a single-episode
// torrent that also ships a sample file still resolves to the right file —
// while a genuine pack is still refused (its episode is unknown). The file
// matcher re-verifies, so a wrong hint can only cause a refusal, never a wrong
// episode.
const torrentHintCache = new Map();
async function torrentStreamRow(infoHash) {
  const key = String(infoHash || '').toLowerCase();
  const hit = torrentHintCache.get(key);
  if (hit && Date.now() - hit.at < 60000) return hit.row;
  let row = null;
  try {
    const { rows } = await pool.query(
      'SELECT media_type, season_number, episode_number, is_season_pack FROM torrent_streams WHERE info_hash = $1',
      [key]
    );
    row = rows[0] || null;
  } catch (_) {}
  torrentHintCache.set(key, { at: Date.now(), row });
  return row;
}

// Learn a season pack's real episode set from its file list, once per process.
// Only a single-season, fully-named list is recorded; anything ambiguous stays
// NULL, so the pack is still offered (never guess). Called from the places that
// already fetch a torrent's real file list — nowhere else.
const packEpisodeScanCache = new Set();
async function recordPackEpisodes(infoHash, fileNames) {
  const key = String(infoHash || '').toLowerCase();
  if (!key || packEpisodeScanCache.has(key)) return;
  try {
    const { rows } = await pool.query(
      'SELECT media_type, season_number, is_season_pack, episode_numbers FROM torrent_streams WHERE info_hash = $1',
      [key]
    );
    const row = rows[0];
    if (!row) return;
    packEpisodeScanCache.add(key); // the row exists; one look is enough
    if (row.media_type !== 'tv' || !row.is_season_pack || row.episode_numbers != null) return;
    const bySeason = new Map();
    for (const name of fileNames || []) {
      const f = parseEpisodeFile(name);
      if (f.from == null || f.season == null) return; // an unnamed file -> unknown, never guess
      if (!bySeason.has(f.season)) bySeason.set(f.season, new Set());
      bySeason.get(f.season).add(f.from);
    }
    if (bySeason.size !== 1) return; // multi-season (or none) -> leave unknown
    const [season, eps] = [...bySeason.entries()][0];
    if (Number(row.season_number) !== Number(season)) return; // season disagrees -> don't guess
    const list = [...eps].sort((a, b) => a - b);
    if (!list.length) return;
    await pool.query(
      'UPDATE torrent_streams SET episode_numbers = $2 WHERE info_hash = $1 AND episode_numbers IS NULL',
      [key, list]
    );
  } catch (_) { /* leave NULL */ }
}

async function resolveLocalQbitTargets(infoHash, season, episode, returnRawOriginal = false, strict = false, opts = {}) {
  const headers = await getQbitAuthHeaders();
  let torrentInfo = opts.torrentInfo || null;
  if (!torrentInfo) {
    const infoRes = await axios.get(`${CONFIG.qbitUrl}/api/v2/torrents/info?hashes=${infoHash.toLowerCase()}`, {
      headers,
      timeout: 3000
    });
    if (!infoRes.data || !infoRes.data.length) return null;
    torrentInfo = infoRes.data[0];
  }

  const savePath = torrentInfo.save_path;
  const hostSavePath = await mapQbitPathToHostPath(savePath);

  const filesRes = await axios.get(`${CONFIG.qbitUrl}/api/v2/torrents/files?hash=${infoHash.toLowerCase()}`, {
    headers,
    timeout: 3000
  });

  const allFiles = filesRes.data || [];
  let videoFiles = allFiles.filter(f => /\.(mp4|mkv|webm|avi|m4v|ts)$/i.test(f.name));
  recordPackEpisodes(infoHash, videoFiles.map((f) => f.name));

  if (!videoFiles.length && allFiles.length > 0) {
    const largest = allFiles.reduce((a, b) => (a.size > b.size ? a : b));
    videoFiles = [largest];
  }

  if (!videoFiles.length) return null;

  let wantSeason = season;
  let wantEpisode = episode;
  if (strict && !(parseInt(wantEpisode, 10) > 0)) {
    const hint = await torrentStreamRow(infoHash);
    if (hint && hint.media_type === 'tv' && hint.episode_number > 0) {
      wantSeason = hint.season_number;
      wantEpisode = hint.episode_number;
    }
  }
  const targetFile = selectVideoFileForEpisode(videoFiles, wantSeason, wantEpisode, torrentInfo.name || '', !strict);
  // A TV episode the torrent does not contain — never guess. A caller that
  // passes { withReason: true } gets a marker (not null) so it can tell "this
  // source has no such episode" apart from "the torrent is not here yet" and
  // skip a wait that cannot help.
  if (!targetFile) return opts.withReason ? { reason: 'episode-absent' } : null;

  const subFiles = allFiles.filter(f => /\.(srt|vtt)$/i.test(f.name));
  const rawVideoPath = path.join(hostSavePath, targetFile.name);

  // Check if an automated post-download `.mh-ready.mp4` remuxed file exists!
  const remuxCandidate = path.join(
    path.dirname(rawVideoPath),
    `${path.basename(rawVideoPath, path.extname(rawVideoPath))}.mh-ready.mp4`
  );
  const remuxJob = activeRemuxJobs.get(infoHash.toLowerCase());
  let hasReadyRemux = false;
  if (!returnRawOriginal && fs.existsSync(remuxCandidate)) {
    if (remuxJob) {
      hasReadyRemux = remuxJob.status === 'ready';
    } else {
      // No in-memory job (typically right after a restart): a file on disk is
      // only trusted when it holds the whole source, not just the first chunk.
      hasReadyRemux = await isRemuxOutputComplete(rawVideoPath, remuxCandidate);
    }
  }

  const fullVideoPath = hasReadyRemux ? remuxCandidate : rawVideoPath;

  return {
    hostSavePath,
    rawVideoPath,
    fullVideoPath,
    isRemuxedMp4: hasReadyRemux,
    torrentName: torrentInfo.name || '',
    videoFiles,
    subFiles: subFiles.map((s, idx) => ({
      index: idx,
      name: path.basename(s.name),
      fullPath: path.join(hostSavePath, s.name)
    }))
  };
}

async function resolveAnyActiveVideoFilePath(infoHash, season, episode, opts = {}) {
  try {
    const localTarget = await resolveLocalQbitTargets(infoHash, season, episode, false, true, opts);
    if (localTarget && localTarget.reason) return localTarget; // provably absent from the local copy
    if (localTarget && fs.existsSync(localTarget.fullVideoPath)) {
      return localTarget.fullVideoPath;
    }
  } catch (_) {}

  try {
    const client = await getWebTorrentClient();
    let torrent = client.get(infoHash.toLowerCase());
    if (torrent && typeof torrent.then === 'function') torrent = await torrent;
    if (torrent && torrent.ready && torrent.files && torrent.files.length) {
      let videoFiles = torrent.files.filter(f => /\.(mp4|mkv|webm|avi|m4v|ts)$/i.test(f.name));
      recordPackEpisodes(infoHash, videoFiles.map((f) => f.name));
      if (!videoFiles.length) {
        videoFiles = [torrent.files.reduce((a, b) => (a.length > b.length ? a : b))];
      }
      let wantSeason = season;
      let wantEpisode = episode;
      if (!(parseInt(wantEpisode, 10) > 0)) {
        const hint = await torrentStreamRow(infoHash);
        if (hint && hint.media_type === 'tv' && hint.episode_number > 0) {
          wantSeason = hint.season_number;
          wantEpisode = hint.episode_number;
        }
      }
      const targetFile = selectVideoFileForEpisode(videoFiles, wantSeason, wantEpisode, torrent.name || '', false);
      if (targetFile) {
        const wtDiskPath = path.join(CONFIG.streamCacheDir, targetFile.path);
        if (fs.existsSync(wtDiskPath)) return wtDiskPath;
      }
    }
  } catch (_) {}

  return null;
}

// --- LIVE SWARM BANDWIDTH & REMUX TELEMETRY ---
app.get('/api/stream/swarm/:infoHash', requireAuthOrShare, async (req, res) => {
  const cleanHash = String(req.params.infoHash || '').toLowerCase();
  try {
    const remuxJob = activeRemuxJobs.get(cleanHash) || null;

    const client = await getWebTorrentClient();
    let torrent = client.get(cleanHash);
    if (torrent && typeof torrent.then === 'function') torrent = await torrent;
    if (torrent && !torrent.destroyed) {
      return res.json({
        active: true,
        source: 'webtorrent',
        peers: torrent.numPeers || 0,
        downloadSpeedBytes: torrent.downloadSpeed || 0,
        uploadSpeedBytes: torrent.uploadSpeed || 0,
        progress: torrent.progress || 0,
        remuxStatus: remuxJob?.status || null,
        remuxProgressPct: remuxJob?.progressPct || null
      });
    }

    const headers = await getQbitAuthHeaders();
    const infoRes = await axios.get(`${CONFIG.qbitUrl}/api/v2/torrents/info?hashes=${cleanHash}`, {
      headers,
      timeout: 2500
    });
    if (infoRes.data && infoRes.data.length) {
      const q = infoRes.data[0];
      return res.json({
        active: true,
        source: q.progress >= 1 ? 'local' : 'qbittorrent',
        peers: (q.num_seeds || 0) + (q.num_leechs || 0),
        downloadSpeedBytes: q.dlspeed || 0,
        uploadSpeedBytes: q.upspeed || 0,
        progress: q.progress || 0,
        remuxStatus: remuxJob?.status || null,
        remuxProgressPct: remuxJob?.progressPct || null
      });
    }

    res.json({ active: false, peers: 0, downloadSpeedBytes: 0, uploadSpeedBytes: 0, progress: 0 });
  } catch (_) {
    res.json({ active: false, peers: 0, downloadSpeedBytes: 0, uploadSpeedBytes: 0, progress: 0 });
  }
});

// --- NON-BLOCKING 2-SECOND CHAPTER, AUDIO & VIDEO CODEC INSPECTOR ---
app.get('/api/stream/meta/:infoHash', requireAuthOrShare, async (req, res) => {
  const { infoHash } = req.params;
  const { season, episode } = req.query;

  try {
    const targetPath = await resolveAnyActiveVideoFilePath(infoHash, season, episode);
    if (!targetPath) {
      return res.json({
        hasCreditsChapter: false,
        creditsStartSec: null,
        chapters: [],
        audioTracks: [],
        needsAudioTranscode: false,
        needsVideoTranscode: false
      });
    }

    // Strict 2-second non-blocking probe so `.mkv` files with PGS subs NEVER hang the player UI!
    const parsed = await probeFileFast(targetPath, 2000);
    if (!parsed || parsed.timedOut) {
      const isMkv = targetPath.toLowerCase().endsWith('.mkv');
      return res.json({
        hasCreditsChapter: false,
        creditsStartSec: null,
        chapters: [],
        audioTracks: [],
        needsAudioTranscode: isMkv,
        needsVideoTranscode: isMkv
      });
    }

    const rawChapters = parsed.chapters || [];
    const chapters = rawChapters.map(c => ({
      title: c.tags?.title || c.tags?.TITLE || 'Chapter',
      startSec: parseFloat(c.start_time) || 0,
      endSec: parseFloat(c.end_time) || 0
    }));

    const creditChapter = chapters.find(c =>
      /credit|end\s*credits|outro|closing|ending/i.test(c.title)
    );
    const introChapter = chapters.find(c => {
      const dur = (c.endSec || 0) - (c.startSec || 0);
      return /^(intro|opening|op\b|title\s*sequence|main\s*title|theme)/i.test(String(c.title || '').trim()) && dur >= 10 && dur <= 180;
    });

    const streams = parsed.streams || [];
    const videoStream = streams.find(s => s.codec_type === 'video') || {};
    const vCodec = (videoStream.codec_name || 'h264').toLowerCase();
    const pixFmt = (videoStream.pix_fmt || '').toLowerCase();
    const needsVideoTranscode = !BROWSER_NATIVE_VIDEO_CODECS.has(vCodec) || pixFmt.includes('10le');

    const audioStreams = streams.filter(s => s.codec_type === 'audio');
    const audioTracks = audioStreams.map((a, idx) => {
      const codec = (a.codec_name || 'unknown').toLowerCase();
      const langCode = a.tags?.language || a.tags?.LANGUAGE || 'en';
      const langName = cleanLanguageLabel(langCode, 'en');
      const channels = a.channels ? `${a.channels}ch` : '';
      const requiresTranscode = BROWSER_UNSUPPORTED_AUDIO_CODECS.has(codec) || needsVideoTranscode;
      return {
        audioIndex: idx,
        streamIndex: a.index,
        codec,
        language: langName,
        label: [langName, channels, codec.toUpperCase()].filter(Boolean).join(' • '),
        requiresTranscode
      };
    });

    const defaultAudioNeedsTranscode =
      needsVideoTranscode || (audioTracks.length > 0 && audioTracks[0].requiresTranscode);

    const formatDur = parseFloat(parsed.format?.duration) || null;

    res.json({
      hasCreditsChapter: Boolean(creditChapter),
      creditsStartSec: creditChapter ? creditChapter.startSec : null,
      hasIntroChapter: Boolean(introChapter),
      introStartSec: introChapter ? introChapter.startSec : null,
      introEndSec: introChapter ? introChapter.endSec : null,
      durationSec: formatDur,
      chapters,
      audioTracks,
      videoCodec: vCodec,
      needsAudioTranscode: defaultAudioNeedsTranscode,
      needsVideoTranscode
    });
  } catch (_) {
    res.json({
      hasCreditsChapter: false,
      creditsStartSec: null,
      chapters: [],
      audioTracks: [],
      needsAudioTranscode: false,
      needsVideoTranscode: false
    });
  }
});

// --- UNIVERSAL 3-TIER SUBTITLE SYSTEM ---
// Every subtitle byte that reaches a browser goes through the strict SRT→WebVTT
// normaliser in lib/subtitles.js (BOM, CRLF, comma→dot, cue counters, SSA tags).
const { srtToVtt } = require('./lib/subtitles');

// Registered before the generic /manual/:type/:tmdbId matcher, otherwise the
// two-parameter route captures "file/<id>" and this handler is unreachable.
app.get('/api/subtitles/manual/file/:id', requireAuthOrShare, async (req, res) => {
  try {
    const { rows } = await pool.query('SELECT file_path FROM manual_subtitles WHERE id = $1', [
      parseInt(req.params.id, 10)
    ]);
    if (!rows.length || !fs.existsSync(rows[0].file_path)) {
      return res.status(404).send('Manual subtitle file not found');
    }
    const vtt = srtToVtt(fs.readFileSync(rows[0].file_path));
    res.setHeader('Content-Type', 'text/vtt; charset=utf-8');
    res.setHeader('Cache-Control', 'no-cache');
    res.send(vtt);
  } catch (_) {
    res.status(500).send('Error reading manual subtitle');
  }
});

app.get('/api/subtitles/manual/:type/:tmdbId', requireAuthOrShare, async (req, res) => {
  const { type, tmdbId } = req.params;
  try {
    const { rows } = await pool.query(
      `SELECT id, tmdb_id, media_type, season_number, episode_number, label, language, created_at
       FROM manual_subtitles
       WHERE tmdb_id = $1 AND media_type = $2
       ORDER BY season_number ASC, episode_number ASC, created_at DESC`,
      [parseInt(tmdbId, 10), type]
    );
    res.json(rows);
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/subtitles/manual', requireAuth, async (req, res) => {
  const { tmdbId, mediaType, seasonNumber = 0, episodeNumber = 0, label, language = 'en', content } = req.body;
  if (!tmdbId || !mediaType || !content) {
    return res.status(400).json({ error: 'tmdbId, mediaType, and subtitle content are required.' });
  }

  try {
    const tmdbDir = path.join(CONFIG.manualSubsDir, `${mediaType}_${parseInt(tmdbId, 10)}`);
    if (!fs.existsSync(tmdbDir)) fs.mkdirSync(tmdbDir, { recursive: true });

    const fileName = `sub_${Date.now()}_${crypto.randomBytes(3).toString('hex')}.vtt`;
    const fullPath = path.join(tmdbDir, fileName);
    const vttContent = srtToVtt(content);
    fs.writeFileSync(fullPath, vttContent, 'utf8');

    const cleanLangName = cleanLanguageLabel(label || language, language);
    const sNum = mediaType === 'tv' ? parseInt(seasonNumber, 10) || 0 : 0;
    const eNum = mediaType === 'tv' ? parseInt(episodeNumber, 10) || 0 : 0;

    const { rows } = await pool.query(
      `INSERT INTO manual_subtitles (tmdb_id, media_type, season_number, episode_number, label, language, file_path, uploaded_by)
       VALUES ($1, $2, $3, $4, $5, $6, $7, $8)
       RETURNING id, tmdb_id, media_type, season_number, episode_number, label, language, created_at`,
      [parseInt(tmdbId, 10), mediaType, sNum, eNum, cleanLangName, language, fullPath, req.user.id]
    );

    await logAuditEvent(req, 'SUBTITLE_UPLOAD', `Uploaded manual subtitle (${cleanLangName}) for TMDB ${mediaType}:${tmdbId}`);
    res.json({ success: true, subtitle: rows[0] });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.delete('/api/subtitles/manual/:id', requireAuth, async (req, res) => {
  try {
    const { rows } = await pool.query('SELECT file_path FROM manual_subtitles WHERE id = $1', [
      parseInt(req.params.id, 10)
    ]);
    if (rows.length && rows[0].file_path && fs.existsSync(rows[0].file_path)) {
      fs.unlinkSync(rows[0].file_path);
    }
    await pool.query('DELETE FROM manual_subtitles WHERE id = $1', [parseInt(req.params.id, 10)]);
    res.json({ success: true });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/subtitles/opensubtitles/vtt/:fileId', requireAuthOrShare, async (req, res) => {
  const { fileId } = req.params;
  try {
    const cacheDir = path.join(CONFIG.manualSubsDir, 'opensub_cache');
    if (!fs.existsSync(cacheDir)) fs.mkdirSync(cacheDir, { recursive: true });
    const cachedFile = path.join(cacheDir, `os_${fileId}.vtt`);

    if (fs.existsSync(cachedFile)) {
      res.setHeader('Content-Type', 'text/vtt; charset=utf-8');
      return res.send(fs.readFileSync(cachedFile, 'utf8'));
    }

    const dlRes = await axios.post(
      'https://api.opensubtitles.com/api/v1/download',
      { file_id: parseInt(fileId, 10) },
      {
        headers: {
          'Api-Key': CONFIG.openSubtitlesApiKey,
          'Content-Type': 'application/json',
          'Accept': 'application/json',
          'User-Agent': 'MediaHub v5.0'
        },
        timeout: 8000
      }
    );

    if (!dlRes.data?.link) {
      return res.status(404).send('OpenSubtitles download link unavailable');
    }

    const rawSub = await axios.get(dlRes.data.link, { responseType: 'text', timeout: 8000 });
    const vtt = srtToVtt(rawSub.data);
    fs.writeFileSync(cachedFile, vtt, 'utf8');

    res.setHeader('Content-Type', 'text/vtt; charset=utf-8');
    res.send(vtt);
  } catch (_) {
    res.status(500).send('Failed to fetch OpenSubtitles track');
  }
});

app.get('/api/subtitles/:infoHash', requireAuthOrShare, async (req, res) => {
  const { infoHash } = req.params;
  const { season, episode, tmdbId, mediaType } = req.query;

  try {
    const rawTracks = [];

    if (tmdbId && mediaType) {
      const sNum = mediaType === 'tv' ? parseInt(season, 10) || 0 : 0;
      const eNum = mediaType === 'tv' ? parseInt(episode, 10) || 0 : 0;
      const { rows: manualRows } = await pool.query(
        `SELECT id, label, language
         FROM manual_subtitles
         WHERE tmdb_id = $1 AND media_type = $2
           AND (season_number = 0 OR (season_number = $3 AND (episode_number = 0 OR episode_number = $4)))
         ORDER BY created_at DESC`,
        [parseInt(tmdbId, 10), mediaType, sNum, eNum]
      );
      for (const m of manualRows) {
        rawTracks.push({
          languageName: cleanLanguageLabel(m.label || m.language, m.language || 'en'),
          srclang: m.language || 'en',
          url: `/api/subtitles/manual/file/${m.id}`
        });
      }
    }

    const localTarget = await resolveLocalQbitTargets(infoHash, season, episode, false, true).catch(() => null);
    if (localTarget && localTarget.subFiles.length) {
      for (const s of localTarget.subFiles) {
        if (fs.existsSync(s.fullPath)) {
          rawTracks.push({
            languageName: cleanLanguageLabel(s.name, 'en'),
            srclang: 'en',
            url: `/api/subtitles/file/${infoHash}/${s.index}`
          });
        }
      }
    }

    if (CONFIG.openSubtitlesApiKey && tmdbId) {
      try {
        const osParams = { languages: 'en,es,fr,de,it' };
        if (mediaType === 'tv') {
          osParams.parent_tmdb_id = parseInt(tmdbId, 10);
          if (season) osParams.season_number = parseInt(season, 10);
          if (episode) osParams.episode_number = parseInt(episode, 10);
        } else {
          osParams.tmdb_id = parseInt(tmdbId, 10);
        }

        const osRes = await axios.get('https://api.opensubtitles.com/api/v1/subtitles', {
          params: osParams,
          headers: {
            'Api-Key': CONFIG.openSubtitlesApiKey,
            'User-Agent': 'MediaHub v5.0'
          },
          timeout: 6000
        });

        const osList = (osRes.data?.data || []).slice(0, 8);
        for (const item of osList) {
          const files = item.attributes?.files || [];
          const langCode = item.attributes?.language || 'en';
          if (files.length && files[0].file_id) {
            rawTracks.push({
              languageName: cleanLanguageLabel(langCode, langCode),
              srclang: langCode,
              url: `/api/subtitles/opensubtitles/vtt/${files[0].file_id}`
            });
          }
        }
      } catch (_) {}
    }

    const langCounts = new Map();
    const tracks = rawTracks.map(t => {
      const count = (langCounts.get(t.languageName) || 0) + 1;
      langCounts.set(t.languageName, count);
      return {
        label: count === 1 ? t.languageName : `${t.languageName} ${count}`,
        srclang: t.srclang,
        url: t.url
      };
    });

    res.json({ tracks });
  } catch (_) {
    res.json({ tracks: [] });
  }
});

app.get('/api/subtitles/file/:infoHash/:index', requireAuthOrShare, async (req, res) => {
  const { infoHash, index } = req.params;
  try {
    const localTarget = await resolveLocalQbitTargets(infoHash);
    if (!localTarget) return res.status(404).send('Subtitle not found');

    const sub = localTarget.subFiles.find(s => s.index === parseInt(index, 10));
    if (!sub || !fs.existsSync(sub.fullPath)) {
      return res.status(404).send('Subtitle file missing on disk');
    }

    const raw = fs.readFileSync(sub.fullPath, 'utf8');
    res.setHeader('Content-Type', 'text/vtt; charset=utf-8');
    res.send(srtToVtt(raw));
  } catch (_) {
    res.status(500).send('Failed to process subtitle');
  }
});

// ============================================================================
// LIVE VIDEO & AUDIO TRANSCODING STREAMING BRIDGE (HANDLES HEVC 10-BIT & E-AC-3)
// ============================================================================
app.get('/api/stream/transcode/:infoHash', requireAuthOrShare, async (req, res) => {
  const { infoHash } = req.params;
  const { season, episode, audioTrack = '0', start = '0', quality = 'orig' } = req.query;
  const qualityPreset = normalizeQualityPreset(quality);

  const quota = registerActiveStream(req.user?.id, req.user?.maxStreams || 3);
  if (!quota.allowed) {
    return res.status(429).send(`Stream quota exceeded (${quota.max} concurrent streams max).`);
  }

  try {
    let targetPath = await resolveAnyActiveVideoFilePath(infoHash, season, episode, { withReason: true });

    if (targetPath && targetPath.reason) {
      // The local copy provably has no such episode; loading the swarm of the
      // SAME torrent cannot help — go straight to the fallback.
      releaseActiveStream(req.user?.id, quota.streamId);
      if (await handleEpisodeNotInSource(res, req, infoHash, season, episode, '/api/stream/transcode')) return;
      return res.status(404).send('Media file not ready on disk for transcoding.');
    }

    if (!targetPath) {
      // Loading the swarm can fail (no peers, dead torrent). That is not a
      // reason to 500 and strand the player — fall through to the 404 below,
      // which tries the next-best source.
      try {
        const client = await getWebTorrentClient();
        const magnetURI = buildMagnet(infoHash, infoHash);
        let torrent = client.get(infoHash.toLowerCase());
        if (torrent && typeof torrent.then === 'function') torrent = await torrent;
        if (!torrent) {
          torrent = await new Promise((resolve, reject) => {
            const timeout = setTimeout(() => reject(new Error('Swarm metadata timeout')), 25000);
            client.add(magnetURI, { path: CONFIG.streamCacheDir }, (readyTorrent) => {
              clearTimeout(timeout);
              resolve(readyTorrent);
            });
          });
        }
        targetPath = await resolveAnyActiveVideoFilePath(infoHash, season, episode);
      } catch (_) { /* fall through to the fallback below */ }
    }

    if (!targetPath || !fs.existsSync(targetPath)) {
      releaseActiveStream(req.user?.id, quota.streamId);
      if (await handleEpisodeNotInSource(res, req, infoHash, season, episode, '/api/stream/transcode')) return;
      return res.status(404).send('Media file not ready on disk for transcoding.');
    }

    // Fast non-blocking probe only when quality=orig (never spawn extra probes!)
    let videoIsNative = false;
    if (qualityPreset.id === 'orig') {
      const probe = await probeFileFast(targetPath, 1500);
      const vStream = (probe?.streams || []).find(s => s.codec_type === 'video') || {};
      const vCodec = String(vStream.codec_name || 'h264').toLowerCase();
      const pixFmt = String(vStream.pix_fmt || '').toLowerCase();
      videoIsNative = BROWSER_NATIVE_VIDEO_CODECS.has(vCodec) && !pixFmt.includes('10le');
    }

    const startSec = Math.max(0, parseFloat(start) || 0);
    const audioIdx = Math.max(0, parseInt(audioTrack, 10) || 0);

    res.writeHead(200, {
      'Content-Type': 'video/mp4',
      'Cache-Control': 'no-cache, no-store'
    });

    const ffArgs = buildTranscodeFfmpegArgs({
      targetPath,
      startSec,
      audioIdx,
      videoIsNative,
      quality: qualityPreset.id
    });

    const ffProc = spawn('ffmpeg', ffArgs, { stdio: ['ignore', 'pipe', 'ignore'] });
    pipeMediaStream(ffProc.stdout, res, () => { try { ffProc.kill('SIGKILL'); } catch (_) {} });

    req.on('close', () => {
      releaseActiveStream(req.user?.id, quota.streamId);
      try { ffProc.kill('SIGKILL'); } catch (_) {}
    });
  } catch (err) {
    releaseActiveStream(req.user?.id, quota.streamId);
    if (!res.headersSent) res.status(500).send(`Transcode stream error: ${err.message}`);
  }
});

// --- LOCAL FILE STREAMING (AUTOMATICALLY SERVES REMUXED `.mh-ready.mp4` IF AVAILABLE) ---
/**
 * Pipes a media stream to a response without letting a client disconnect kill
 * the server.
 *
 * A player that seeks, stops or switches title closes the socket mid-stream.
 * The source then emits 'error' — webtorrent's streamx pipeline reports
 * PREMATURE_CLOSE — and an unhandled 'error' on a Readable ends the whole Node
 * process. That is exactly what happened on the television: the first playback
 * attempt aborted, the server died, systemd restarted it, and the retry got
 * ECONNREFUSED, which the player reported as "This file could not be played."
 */
function pipeMediaStream(stream, res, onClose) {
  let done = false;
  const finish = () => {
    if (done) return;
    done = true;
    try { stream.destroy(); } catch (_) {}
    try { if (onClose) onClose(); } catch (_) {}
  };
  stream.on('error', (err) => {
    // The player leaving is not an error worth a line in the log.
    if (err && err.code !== 'PREMATURE_CLOSE' && err.code !== 'ERR_STREAM_PREMATURE_CLOSE') {
      console.warn('[STREAM] source error:', err.message);
    }
    try { res.destroy(); } catch (_) {}
    finish();
  });
  res.on('close', finish);
  res.on('error', finish);
  stream.pipe(res);
}

app.get('/api/stream/local/:infoHash', requireAuthOrShare, async (req, res) => {
  const { infoHash } = req.params;
  const { season, episode } = req.query;

  const quota = registerActiveStream(req.user?.id, req.user?.maxStreams || 3);
  if (!quota.allowed) {
    return res.status(429).send(`Stream quota exceeded (${quota.max} concurrent streams max).`);
  }

  // Released in every exit path (both range branches and the error path).
  let releaseFile = () => {};

  try {
    let localTarget = await resolveLocalQbitTargets(infoHash, season, episode, false, true, { withReason: true });
    // A source the viewer just pressed Play on is handed to qBittorrent a
    // moment before this request arrives, and the file is written as it
    // downloads. Wait for it to appear rather than failing the player's first
    // request — that wait is what makes "Play" feel immediate instead of
    // "Preparing…". But when the file list has NO such episode the wait cannot
    // help: stop and fall back at once.
    for (let attempt = 0; attempt < 15; attempt++) {
      if (localTarget && localTarget.reason) break;                        // provably absent — stop waiting
      if (localTarget && fs.existsSync(localTarget.fullVideoPath)) break;  // present and on disk — serve
      await new Promise((r) => setTimeout(r, 1000));
      localTarget = await resolveLocalQbitTargets(infoHash, season, episode, false, true, { withReason: true });
    }
    if (localTarget && localTarget.reason) {
      releaseActiveStream(req.user?.id, quota.streamId);
      if (await handleEpisodeNotInSource(res, req, infoHash, season, episode, '/api/stream/local')) return;
      return res.status(404).send('This source does not contain the requested video, or it is not ready yet.');
    }
    if (!localTarget || !fs.existsSync(localTarget.fullVideoPath)) {
      releaseActiveStream(req.user?.id, quota.streamId);
      if (!localTarget && await handleEpisodeNotInSource(res, req, infoHash, season, episode, '/api/stream/local')) return;
      return res.status(404).send('This source does not contain the requested video, or it is not ready yet.');
    }

    const fullPath = localTarget.fullVideoPath;
    // Mark the file live so the remux cleanup cannot delete it mid-film.
    releaseFile = acquireFileStream(fullPath);
    const stat = fs.statSync(fullPath);
    const fileSize = stat.size;
    const range = req.headers.range;

    if (!range) {
      res.writeHead(200, {
        'Content-Length': fileSize,
        'Content-Type': 'video/mp4',
        'Accept-Ranges': 'bytes'
      });
      const stream = fs.createReadStream(fullPath);
      req.on('close', () => {
        releaseActiveStream(req.user?.id, quota.streamId);
        releaseFile();
        maybeRetireServedOriginal(fullPath);
        stream.destroy();
      });
      pipeMediaStream(stream, res);
      return;
    }

    const parts = range.replace(/bytes=/, '').split('-');
    const start = parseInt(parts[0], 10);
    const end = parts[1] ? parseInt(parts[1], 10) : fileSize - 1;
    const chunkSize = end - start + 1;

    res.writeHead(206, {
      'Content-Range': `bytes ${start}-${end}/${fileSize}`,
      'Accept-Ranges': 'bytes',
      'Content-Length': chunkSize,
      'Content-Type': 'video/mp4'
    });

    const stream = fs.createReadStream(fullPath, { start, end });
    req.on('close', () => {
      releaseActiveStream(req.user?.id, quota.streamId);
      releaseFile();
      maybeRetireServedOriginal(fullPath);
      stream.destroy();
    });
    pipeMediaStream(stream, res);
  } catch (err) {
    releaseActiveStream(req.user?.id, quota.streamId);
    releaseFile();
    if (!res.headersSent) res.status(500).send(`Local stream error: ${err.message}`);
  }
});

// --- WEBTORRENT LIVE STREAMING ---
app.get('/api/stream/:infoHash', requireAuthOrShare, async (req, res) => {
  const { infoHash } = req.params;
  const { season, episode } = req.query;

  const quota = registerActiveStream(req.user?.id, req.user?.maxStreams || 3);
  if (!quota.allowed) {
    return res.status(429).send(`Stream quota exceeded (${quota.max} concurrent streams max).`);
  }

  try {
    const client = await getWebTorrentClient();
    const magnetURI = buildMagnet(infoHash, infoHash);

    let torrent = client.get(infoHash.toLowerCase());
    if (torrent && typeof torrent.then === 'function') torrent = await torrent;
    if (torrent && torrent.destroyed) {
      client.remove(infoHash.toLowerCase());
      torrent = null;
    }

    if (!torrent) {
      torrent = await new Promise(async (resolve, reject) => {
        const timeout = setTimeout(() => reject(new Error('Swarm metadata timeout')), 25000);
        try {
          const result = client.add(magnetURI, { path: CONFIG.streamCacheDir }, (readyTorrent) => {
            clearTimeout(timeout);
            resolve(readyTorrent);
          });
          if (result && typeof result.then === 'function') {
            const readyTorrent = await result;
            clearTimeout(timeout);
            resolve(readyTorrent);
          }
        } catch (err) {
          clearTimeout(timeout);
          reject(err);
        }
      });
    }

    if (!torrent || !torrent.files || !torrent.files.length) {
      releaseActiveStream(req.user?.id, quota.streamId);
      return res.status(404).send('Torrent metadata loaded but no files found.');
    }

    let videoFiles = torrent.files.filter(f => /\.(mp4|mkv|webm|avi|m4v|ts)$/i.test(f.name));
    recordPackEpisodes(infoHash, videoFiles.map((f) => f.name));
    if (!videoFiles.length) {
      const largest = torrent.files.reduce((a, b) => (a.length > b.length ? a : b));
      videoFiles = [largest];
    }

    let wantSeason = season;
    let wantEpisode = episode;
    if (!(parseInt(wantEpisode, 10) > 0)) {
      const hint = await torrentStreamRow(infoHash);
      if (hint && hint.media_type === 'tv' && hint.episode_number > 0) {
        wantSeason = hint.season_number;
        wantEpisode = hint.episode_number;
      }
    }
    const targetFile = selectVideoFileForEpisode(videoFiles, wantSeason, wantEpisode, torrent.name || '', false);
    if (!targetFile) {
      releaseActiveStream(req.user?.id, quota.streamId);
      if (await handleEpisodeNotInSource(res, req, infoHash, wantSeason, wantEpisode, '/api/stream')) return;
      return res.status(404).send('This source does not contain the requested episode.');
    }

    const fileSize = targetFile.length;
    const range = req.headers.range;

    if (!range) {
      res.writeHead(200, {
        'Content-Length': fileSize,
        'Content-Type': 'video/mp4',
        'Accept-Ranges': 'bytes'
      });
      const stream = targetFile.createReadStream();
      req.on('close', () => {
        releaseActiveStream(req.user?.id, quota.streamId);
        stream.destroy();
      });
      pipeMediaStream(stream, res);
      return;
    }

    const parts = range.replace(/bytes=/, '').split('-');
    const start = parseInt(parts[0], 10);
    const end = parts[1] ? parseInt(parts[1], 10) : fileSize - 1;
    const chunkSize = end - start + 1;

    res.writeHead(206, {
      'Content-Range': `bytes ${start}-${end}/${fileSize}`,
      'Accept-Ranges': 'bytes',
      'Content-Length': chunkSize,
      'Content-Type': 'video/mp4'
    });

    const stream = targetFile.createReadStream({ start, end });
    req.on('close', () => {
      releaseActiveStream(req.user?.id, quota.streamId);
      stream.destroy();
    });
    pipeMediaStream(stream, res);
  } catch (err) {
    releaseActiveStream(req.user?.id, quota.streamId);
    if (!res.headersSent) res.status(500).send(`Stream error: ${err.message}`);
  }
});

// --- WATCH TOGETHER / PARTY ROOM SYNC ENGINE ---
const watchParties = new Map();
const partyRouter = express.Router();

// --- WATCH PARTY ADMIN ---
// Every active room, for the hub's admin page. Hosts are named by their
// username so the panel reads like a guest list.
app.get('/api/admin/parties', requireAdmin, (_req, res) => {
  const rooms = Array.from(watchParties.values()).map((room) => ({
    roomId: room.roomId,
    title: room.title || 'Untitled',
    mediaType: room.mediaType || 'movie',
    season: room.season || 0,
    episode: room.episode || 0,
    host: room.host,
    hostUserId: room.hostUserId,
    createdAt: room.createdAt || room.updatedAt,
    updatedAt: room.updatedAt,
    isPlaying: Boolean(room.isPlaying),
    currentTimeSec: Math.max(0, Math.round(partyLiveTimeSec(room))),
    memberCount: room.members.size,
    members: Array.from(room.members.values()).map((m) => ({
      memberId: m.memberId,
      username: m.username,
      device: m.device,
      joinedAt: m.joinedAt
    }))
  }));
  rooms.sort((a, b) => (b.createdAt || 0) - (a.createdAt || 0));
  res.json({ rooms, count: rooms.length });
});

app.post('/api/admin/parties/:roomId/close', requireAdmin, async (req, res) => {
  const room = watchParties.get(req.params.roomId);
  if (!room) return res.status(404).json({ error: 'That party has already ended.' });
  partyBroadcast(room, { type: 'closed', by: 'the host' });
  for (const clientRes of room.members.keys()) {
    try { clientRes.end(); } catch (_) {}
  }
  room.members.clear();
  watchParties.delete(room.roomId);
  await logAuditEvent(req, 'PARTY_CLOSED_BY_ADMIN', `Closed Watch Party ${room.roomId} ("${room.title}")`);
  res.json({ success: true });
});

app.post('/api/admin/parties/:roomId/kick', requireAdmin, async (req, res) => {
  const room = watchParties.get(req.params.roomId);
  if (!room) return res.status(404).json({ error: 'That party has already ended.' });
  const memberId = String(req.body?.memberId || '');
  let kicked = false;
  for (const [clientRes, member] of room.members.entries()) {
    if (member.memberId !== memberId) continue;
    try {
      clientRes.write(`data: ${JSON.stringify({ type: 'kicked' })}\n\n`);
      clientRes.end();
    } catch (_) {}
    room.members.delete(clientRes);
    kicked = true;
    break;
  }
  if (!kicked) return res.status(404).json({ error: 'That viewer has already left.' });
  partyBroadcast(room, {
    type: 'presence',
    members: Array.from(room.members.values()).map((m) => m.username)
  });
  await logAuditEvent(req, 'PARTY_VIEWER_KICKED', `Removed a viewer from Watch Party ${room.roomId}`);
  res.json({ success: true });
});

partyRouter.get('/health', (_req, res) => {
  res.json({ ok: true, rooms: watchParties.size, ts: Date.now() });
});

// Where the room's shared playhead is right now (extrapolated while playing)
function partyLiveTimeSec(room) {
  if (!room.isPlaying) return room.currentTimeSec;
  return room.currentTimeSec + (Date.now() - room.updatedAt) / 1000;
}

function partySnapshot(room) {
  return {
    roomId: room.roomId,
    host: room.host,
    tmdbId: room.tmdbId,
    mediaType: room.mediaType,
    season: room.season,
    episode: room.episode,
    title: room.title,
    infoHash: room.infoHash,
    isLocal: room.isLocal,
    isPlaying: room.isPlaying,
    currentTimeSec: partyLiveTimeSec(room)
  };
}

function partyBroadcast(room, payload) {
  const data = `data: ${JSON.stringify(payload)}\n\n`;
  for (const clientRes of room.members.keys()) {
    clientRes.write(data);
  }
}

function cleanPartyTime(value, fallback = 0) {
  const n = Number(value);
  return Number.isFinite(n) && n >= 0 ? n : fallback;
}

partyRouter.post('/create', requireAuth, async (req, res) => {
  const { tmdbId, mediaType, season = 0, episode = 0, title = '', infoHash = '', isLocal = false, currentTimeSec = 0, isPlaying = false } = req.body;
  // Six digits, so the TV can show a plain 1-9 keypad with 0 beneath it.
  // Rooms created before this change keep their letter codes and still work:
  // nothing looks the code up by shape.
  let roomId = '';
  do {
    roomId = `PARTY-${String(crypto.randomInt(0, 1000000)).padStart(6, '0')}`;
  } while (watchParties.has(roomId));
  watchParties.set(roomId, {
    roomId,
    host: req.user.username,
    hostUserId: req.user.id,
    createdAt: Date.now(),
    tmdbId,
    mediaType,
    season,
    episode,
    title,
    infoHash: String(infoHash || '').trim().toLowerCase().slice(0, 64),
    isLocal: Boolean(isLocal),
    isPlaying: Boolean(isPlaying),
    currentTimeSec: cleanPartyTime(currentTimeSec),
    updatedAt: Date.now(),
    members: new Map(),
    chat: []
  });

  await logAuditEvent(req, 'PARTY_CREATED', `Created Watch Party ${roomId} for "${title}"`);
  await notifyAccountsByDiscordHandle(
    req.user.id,
    `Watch Party Created! Room Code: \`${roomId}\` for **${title}**. Join at \`http://${CONFIG.lanIp}:${CONFIG.port}/watch.html?party=${roomId}\``
  );

  res.json({ roomId });
});

// Lets a joiner load the exact stream the host is playing, regardless of their own library or history
partyRouter.get('/:roomId', requireAuth, (req, res) => {
  const room = watchParties.get(req.params.roomId);
  if (!room) return res.status(404).json({ error: 'This watch party has ended or does not exist.' });
  res.json({ ...partySnapshot(room), isHost: room.hostUserId === req.user.id });
});

partyRouter.get('/:roomId/events', requireAuthOrShare, (req, res) => {
  const { roomId } = req.params;
  const room = watchParties.get(roomId);
  if (!room) return res.status(404).json({ error: 'This watch party has ended or does not exist.' });

  res.writeHead(200, {
    'Content-Type': 'text/event-stream',
    'Cache-Control': 'no-cache',
    'Connection': 'keep-alive'
  });

  const username = req.user?.username || 'Guest';
  // A member is identified so the admin page can name and remove one person
  // without disturbing the rest of the room.
  const memberId = crypto.randomBytes(5).toString('hex');
  room.members.set(res, {
    memberId,
    username,
    device: String(req.headers['user-agent'] || '').slice(0, 80),
    joinedAt: Date.now()
  });

  // Only the new connection gets the current playhead; everyone else just sees the updated member list
  res.write(`data: ${JSON.stringify({ type: 'state', ...partySnapshot(room) })}\n\n`);

  partyBroadcast(room, {
    type: 'presence',
    members: Array.from(room.members.values()).map((m) => m.username)
  });

  const keepAlive = setInterval(() => res.write(': keep-alive\n\n'), 25000);

  req.on('close', () => {
    clearInterval(keepAlive);
    room.members.delete(res);
    if (room.members.size === 0) {
      setTimeout(() => {
        if (room.members.size === 0) watchParties.delete(roomId);
      }, 300000);
    } else {
      partyBroadcast(room, {
        type: 'presence',
        members: Array.from(room.members.values()).map((m) => m.username)
      });
    }
  });
});

partyRouter.post('/:roomId/action', requireAuthOrShare, (req, res) => {
  const { roomId } = req.params;
  const { action, currentTimeSec, message, isPlaying, clientId } = req.body;
  const room = watchParties.get(roomId);
  if (!room) return res.status(404).json({ error: 'Party room not found' });

  const sender = req.user?.username || 'Guest';
  const isHost = Boolean(req.user && req.user.id === room.hostUserId);

  if (action === 'play' || action === 'pause' || action === 'seek' || action === 'sync') {
    // Only the host's clock may be used as a heartbeat; anyone can play/pause/seek
    if (action === 'sync' && !isHost) return res.status(403).json({ error: 'Only the host can send sync heartbeats.' });

    // Seeking must not change whether the room is playing; the sender says what state they are in
    if (action === 'play') room.isPlaying = true;
    else if (action === 'pause') room.isPlaying = false;
    else if (typeof isPlaying === 'boolean') room.isPlaying = isPlaying;

    room.currentTimeSec = cleanPartyTime(currentTimeSec, room.currentTimeSec);
    room.updatedAt = Date.now();
  } else if (action === 'media') {
    if (!isHost) return res.status(403).json({ error: 'Only the host can change what the party is watching.' });
    const { infoHash, isLocal, season, episode, title, tmdbId, mediaType } = req.body;
    if (!infoHash) return res.status(400).json({ error: 'infoHash is required.' });
    if (tmdbId !== undefined) room.tmdbId = tmdbId;
    if (mediaType) room.mediaType = mediaType;
    room.infoHash = String(infoHash).trim().toLowerCase().slice(0, 64);
    room.isLocal = Boolean(isLocal);
    if (season !== undefined) room.season = season;
    if (episode !== undefined) room.episode = episode;
    if (title) room.title = title;
    room.isPlaying = false;
    room.currentTimeSec = 0;
    room.updatedAt = Date.now();
  } else if (action !== 'chat') {
    return res.status(400).json({ error: 'Unknown party action.' });
  }

  partyBroadcast(room, {
    type: action,
    sender,
    clientId: typeof clientId === 'string' ? clientId.slice(0, 40) : undefined,
    isPlaying: room.isPlaying,
    currentTimeSec: room.currentTimeSec,
    message: message ? String(message).slice(0, 300) : undefined,
    timestamp: new Date().toLocaleTimeString([], { hour: '2-digit', minute: '2-digit' }),
    ...(action === 'media' ? partySnapshot(room) : {})
  });

  res.json({ success: true });
});

// Canonical mount plus the Discord-Activity-facing alias.
app.use(['/api/party', '/api/watch-party'], partyRouter);

// ============================================================================
// GOOGLE TV STREAMER 4K — CROSS-DEVICE REMOTE & "PLAY ON TV" HANDOFF BRIDGE
// ----------------------------------------------------------------------------
// The Native Android TV app subscribes to GET /api/tv/remote/events?role=device
// and posts its live playback state to POST /api/tv/remote/state. Any web client
// (index/search/watch/modal) subscribes to GET /api/tv/remote/events (role=web)
// and drives the TV via POST /api/tv/remote/command — including mid-watch seeks.
// ============================================================================
const TV_DEVICE_ONLINE_MS = 45000;
const TV_DEVICE_ID = 'google-tv-streamer-4k';

const tvRemote = {
  deviceId: TV_DEVICE_ID,
  deviceName: 'Google TV Streamer 4K',
  appFlavour: '',
  online: false,
  lastSeen: 0,
  connectedAt: 0,
  title: '',
  tmdbId: null,
  mediaType: null,
  season: 0,
  episode: 0,
  infoHash: '',
  isLocal: false,
  positionSec: 0,
  durationSec: 0,
  isPlaying: false,
  playbackState: 'idle',
  subtitleOffsetMs: 0,
  subtitleTrack: null,
  audioTrack: null,
  searchQuery: '',
  updatedAt: 0
};

const tvWebSubscribers = new Set();
const tvDeviceStreams = new Set();

function tvIsOnline() {
  return tvRemote.online && (Date.now() - tvRemote.lastSeen) <= TV_DEVICE_ONLINE_MS;
}

function tvStatePayload() {
  return {
    type: 'tv-state',
    online: tvIsOnline(),
    deviceId: tvRemote.deviceId,
    deviceName: tvRemote.deviceName,
    appFlavour: tvRemote.appFlavour,
    title: tvRemote.title,
    tmdbId: tvRemote.tmdbId,
    mediaType: tvRemote.mediaType,
    season: tvRemote.season,
    episode: tvRemote.episode,
    infoHash: tvRemote.infoHash,
    isLocal: tvRemote.isLocal,
    positionSec: tvRemote.positionSec,
    durationSec: tvRemote.durationSec,
    isPlaying: tvRemote.isPlaying,
    playbackState: tvRemote.playbackState,
    subtitleOffsetMs: tvRemote.subtitleOffsetMs,
    subtitleTrack: tvRemote.subtitleTrack,
    audioTrack: tvRemote.audioTrack,
    searchQuery: tvRemote.searchQuery,
    lastSeen: tvRemote.lastSeen,
    serverTime: Date.now()
  };
}

function tvBroadcastWeb(payload) {
  const data = `data: ${JSON.stringify(payload)}\n\n`;
  for (const client of tvWebSubscribers) {
    try { client.write(data); } catch (_e) { tvWebSubscribers.delete(client); }
  }
}

function tvDispatchDevice(command) {
  const envelope = { type: 'tv-command', issuedAt: Date.now(), ...command };
  const data = `data: ${JSON.stringify(envelope)}\n\n`;
  let delivered = 0;
  for (const client of tvDeviceStreams) {
    try { client.write(data); delivered++; } catch (_e) { tvDeviceStreams.delete(client); }
  }
  return delivered;
}

const TV_ALLOWED_COMMANDS = new Set([
  'play', 'resume', 'pause', 'toggle', 'seek', 'stop',
  'subtitleOffset', 'subtitleTrack', 'audioTrack', 'search',
  'openDetails', 'ping', 'setVolume', 'mute'
]);

function tvCleanNumber(value, fallback = 0) {
  const n = Number(value);
  return Number.isFinite(n) ? n : fallback;
}

async function getUserFromToken(token) {
  if (!token || typeof token !== 'string' || !/^[a-f0-9]{16,128}$/i.test(token)) return null;
  const { rows } = await pool.query(
    `SELECT u.id, u.username, u.is_admin, s.active_profile_id
     FROM user_sessions s JOIN users u ON u.id = s.user_id
     WHERE s.token = $1 AND s.expires_at > CURRENT_TIMESTAMP`,
    [token]
  );
  if (!rows.length) return null;
  const r = rows[0];
  return {
    id: r.id,
    username: r.username,
    isAdmin: r.is_admin,
    activeProfileId: r.active_profile_id || 0
  };
}

async function tvResolveAuth(req) {
  if (req.user) return req.user;
  const token = req.query.token || req.headers['x-session-token'];
  const user = await getUserFromToken(token);
  if (user) return user;
  return getUserFromRequest(req);
}

// --- TV -> SERVER: report live playback state (10s heartbeat driven) ---
app.post('/api/tv/remote/state', async (req, res) => {
  const user = await tvResolveAuth(req);
  if (!user) {
    if (!isPrivateLanRequest(req)) return res.status(401).json({ error: 'Authentication required' });
  }
  const b = req.body || {};
  tvRemote.online = true;
  tvRemote.lastSeen = Date.now();
  tvRemote.updatedAt = Date.now();
  if (b.flavour) tvRemote.appFlavour = String(b.flavour).slice(0, 24);
  if (b.deviceId) tvRemote.deviceId = String(b.deviceId).slice(0, 64);
  if (b.title !== undefined) tvRemote.title = String(b.title).slice(0, 300);
  if (b.tmdbId !== undefined) tvRemote.tmdbId = b.tmdbId;
  if (b.mediaType !== undefined) tvRemote.mediaType = b.mediaType;
  if (b.season !== undefined) tvRemote.season = tvCleanNumber(b.season, 0);
  if (b.episode !== undefined) tvRemote.episode = tvCleanNumber(b.episode, 0);
  if (b.infoHash !== undefined) tvRemote.infoHash = String(b.infoHash || '').slice(0, 64);
  if (b.isLocal !== undefined) tvRemote.isLocal = Boolean(b.isLocal);
  if (b.positionSec !== undefined) tvRemote.positionSec = tvCleanNumber(b.positionSec, 0);
  if (b.durationSec !== undefined) tvRemote.durationSec = tvCleanNumber(b.durationSec, 0);
  if (b.isPlaying !== undefined) tvRemote.isPlaying = Boolean(b.isPlaying);
  if (b.playbackState) tvRemote.playbackState = String(b.playbackState).slice(0, 16);
  if (b.subtitleOffsetMs !== undefined) tvRemote.subtitleOffsetMs = Math.round(tvCleanNumber(b.subtitleOffsetMs, 0));
  if (b.subtitleTrack !== undefined) tvRemote.subtitleTrack = b.subtitleTrack;
  if (b.audioTrack !== undefined) tvRemote.audioTrack = b.audioTrack;
  if (b.searchQuery !== undefined) tvRemote.searchQuery = String(b.searchQuery || '').slice(0, 200);

  tvBroadcastWeb(tvStatePayload());
  res.json({ ok: true, serverTime: Date.now() });
});

app.post('/api/tv/remote/heartbeat', async (req, res) => {
  const user = await tvResolveAuth(req);
  if (!user && !isPrivateLanRequest(req)) {
    return res.status(401).json({ error: 'Authentication required' });
  }
  tvRemote.online = true;
  tvRemote.lastSeen = Date.now();
  if (req.body && req.body.flavour) tvRemote.appFlavour = String(req.body.flavour).slice(0, 24);
  tvBroadcastWeb({ type: 'tv-presence', online: true, lastSeen: tvRemote.lastSeen, serverTime: Date.now() });
  res.json({ ok: true, serverTime: Date.now() });
});

// --- WEB -> TV: issue a remote command / handoff ---
app.post('/api/tv/remote/command', requireAuth, async (req, res) => {
  const b = req.body || {};
  const command = String(b.command || '').trim();
  if (!TV_ALLOWED_COMMANDS.has(command)) {
    return res.status(400).json({ error: `Unsupported TV command: ${command || '(empty)'}` });
  }

  const payload = { command };
  if (b.tmdbId !== undefined) payload.tmdbId = b.tmdbId;
  if (b.mediaType !== undefined) payload.mediaType = String(b.mediaType).slice(0, 16);
  if (b.title !== undefined) payload.title = String(b.title).slice(0, 300);
  if (b.season !== undefined) payload.season = tvCleanNumber(b.season, 0);
  if (b.episode !== undefined) payload.episode = tvCleanNumber(b.episode, 0);
  if (b.infoHash !== undefined) payload.infoHash = String(b.infoHash || '').slice(0, 64);
  if (b.isLocal !== undefined) payload.isLocal = Boolean(b.isLocal);

  if (command === 'seek') {
    payload.positionSec = Math.max(0, tvCleanNumber(b.positionSec, tvRemote.positionSec));
    tvRemote.positionSec = payload.positionSec;
    if (tvRemote.durationSec > 0) payload.positionSec = Math.min(payload.positionSec, tvRemote.durationSec);
  }
  if (command === 'play') {
    payload.positionSec = Math.max(0, tvCleanNumber(b.positionSec ?? b.startPositionSec, 0));
    tvRemote.title = payload.title || tvRemote.title;
    if (payload.tmdbId !== undefined) tvRemote.tmdbId = payload.tmdbId;
    if (payload.mediaType) tvRemote.mediaType = payload.mediaType;
    if (payload.season !== undefined) tvRemote.season = payload.season;
    if (payload.episode !== undefined) tvRemote.episode = payload.episode;
    if (payload.infoHash !== undefined) tvRemote.infoHash = payload.infoHash;
    if (payload.isLocal !== undefined) tvRemote.isLocal = payload.isLocal;
    tvRemote.positionSec = payload.positionSec;
    tvRemote.isPlaying = true;
    tvRemote.playbackState = 'playing';
  }
  if (command === 'openDetails') {
    tvRemote.title = payload.title || tvRemote.title;
    if (payload.tmdbId !== undefined) tvRemote.tmdbId = payload.tmdbId;
    if (payload.mediaType) tvRemote.mediaType = payload.mediaType;
    tvRemote.playbackState = tvRemote.playbackState === 'idle' ? 'idle' : tvRemote.playbackState;
  }
  if (command === 'resume' || command === 'pause' || command === 'toggle') {
    if (command === 'resume') { tvRemote.isPlaying = true; tvRemote.playbackState = 'playing'; }
    else if (command === 'pause') { tvRemote.isPlaying = false; tvRemote.playbackState = 'paused'; }
    else { tvRemote.isPlaying = !tvRemote.isPlaying; tvRemote.playbackState = tvRemote.isPlaying ? 'playing' : 'paused'; }
  }
  if (command === 'stop') {
    tvRemote.isPlaying = false;
    tvRemote.playbackState = 'idle';
    tvRemote.positionSec = 0;
  }
  if (command === 'subtitleOffset') {
    let next = tvRemote.subtitleOffsetMs;
    if (b.valueMs !== undefined) next = tvCleanNumber(b.valueMs, 0);
    else if (b.deltaMs !== undefined) next = tvRemote.subtitleOffsetMs + tvCleanNumber(b.deltaMs, 0);
    next = Math.max(-60000, Math.min(60000, Math.round(next)));
    tvRemote.subtitleOffsetMs = next;
    payload.valueMs = next;
    payload.deltaMs = tvCleanNumber(b.deltaMs, 0);
  }
  if (command === 'subtitleTrack') payload.trackId = b.trackId === undefined ? null : b.trackId;
  if (command === 'audioTrack') payload.trackId = b.trackId === undefined ? null : b.trackId;
  if (command === 'search') {
    payload.query = String(b.query || '').slice(0, 200);
    tvRemote.searchQuery = payload.query;
  }
  if (b.requestId) payload.requestId = String(b.requestId).slice(0, 64);

  const delivered = tvDispatchDevice(payload);
  tvRemote.updatedAt = Date.now();
  tvBroadcastWeb(tvStatePayload());

  if (command !== 'ping') {
    await logAuditEvent(req, 'TV_REMOTE_COMMAND',
      `Sent "${command}" to Google TV Streamer${payload.title ? ` for "${payload.title}"` : ''}`).catch(() => {});
  }

  res.json({
    ok: true,
    command,
    delivered,
    online: tvIsOnline(),
    queued: delivered === 0,
    state: tvStatePayload()
  });
});

// --- GET snapshot (web polls/companion init) ---
app.get('/api/tv/remote/state', requireAuthOrShare, (_req, res) => {
  res.json(tvStatePayload());
});

// --- SSE: role=device => command stream to the TV; anything else => web state stream ---
app.get('/api/tv/remote/events', async (req, res) => {
  const role = String(req.query.role || 'web').toLowerCase();

  if (role === 'device') {
    const user = await tvResolveAuth(req);
    if (!user && !isPrivateLanRequest(req)) {
      return res.status(401).json({ error: 'Authentication required' });
    }
    res.writeHead(200, {
      'Content-Type': 'text/event-stream',
      'Cache-Control': 'no-cache, no-transform',
      'Connection': 'keep-alive',
      'X-Accel-Buffering': 'no'
    });
    res.flushHeaders?.();
    tvDeviceStreams.add(res);
    tvRemote.deviceId = String(req.query.deviceId || tvRemote.deviceId).slice(0, 64);
    if (req.query.flavour) tvRemote.appFlavour = String(req.query.flavour).slice(0, 24);
    tvRemote.online = true;
    tvRemote.lastSeen = Date.now();
    tvRemote.connectedAt = tvRemote.connectedAt || Date.now();

    res.write(`data: ${JSON.stringify({ type: 'tv-connected', deviceId: tvRemote.deviceId, serverTime: Date.now() })}\n\n`);
    tvBroadcastWeb({ type: 'tv-presence', online: true, lastSeen: tvRemote.lastSeen, serverTime: Date.now() });

    const keepAlive = setInterval(() => {
      tvRemote.online = true;
      tvRemote.lastSeen = Date.now();
      res.write(': keep-alive\n\n');
    }, 20000);

    req.on('close', () => {
      clearInterval(keepAlive);
      tvDeviceStreams.delete(res);
      if (tvDeviceStreams.size === 0) {
        tvRemote.online = false;
        tvRemote.playbackState = 'idle';
        tvRemote.isPlaying = false;
        tvBroadcastWeb({ type: 'tv-presence', online: false, lastSeen: tvRemote.lastSeen, serverTime: Date.now() });
      }
    });
    return;
  }

  const user = await tvResolveAuth(req);
  if (!user) return res.status(401).json({ error: 'Authentication required' });

  res.writeHead(200, {
    'Content-Type': 'text/event-stream',
    'Cache-Control': 'no-cache, no-transform',
    'Connection': 'keep-alive',
    'X-Accel-Buffering': 'no'
  });
  res.flushHeaders?.();
  tvWebSubscribers.add(res);
  res.write(`data: ${JSON.stringify(tvStatePayload())}\n\n`);

  const keepAlive = setInterval(() => res.write(': keep-alive\n\n'), 25000);
  req.on('close', () => {
    clearInterval(keepAlive);
    tvWebSubscribers.delete(res);
  });
});

// --- Zero-friction bootstrap: mint/return a persistent session for the operator ---
async function tvMintSession(user, userAgentLabel) {
  const profRes = await pool.query(
    'SELECT id FROM user_profiles WHERE user_id = $1 ORDER BY is_default DESC, id ASC LIMIT 1',
    [user.id]
  );
  const profileId = profRes.rows[0]?.id || 0;
  const token = crypto.randomBytes(48).toString('hex');
  const expiresAt = new Date(Date.now() + SESSION_DURATION_MS);
  await pool.query(
    `INSERT INTO user_sessions (token, user_id, expires_at, user_agent, ip_address, active_profile_id)
     VALUES ($1, $2, $3, $4, $5, $6)`,
    [token, user.id, expiresAt, String(userAgentLabel || 'mediahub-tv-native').slice(0, 200), 'tv-bootstrap', profileId]
  );
  return { token, profileId, expiresAt };
}

async function tvBootstrapHandler(req, res) {
  try {
    if (!isPrivateLanRequest(req)) {
      return res.status(403).json({ error: 'Bootstrap session is restricted to the local network.' });
    }
    const requested = String((req.body && req.body.username) || req.query.username || CONFIG.masterAdminUsername).trim();
    const { rows } = await pool.query(
      'SELECT id, username, is_admin FROM users WHERE LOWER(username) = LOWER($1)',
      [requested]
    );
    if (!rows.length) return res.status(404).json({ error: `User "${requested}" not found.` });
    const user = rows[0];

    const existingToken = (req.body && req.body.token) || req.query.token;
    if (existingToken) {
      const existing = await getUserFromToken(existingToken);
      if (existing && existing.id === user.id) {
        const prof = await pool.query(
          'SELECT id FROM user_profiles WHERE user_id = $1 ORDER BY is_default DESC, id ASC LIMIT 1',
          [user.id]
        );
        res.cookie(SESSION_COOKIE, String(existingToken), { httpOnly: true, sameSite: 'lax', maxAge: SESSION_DURATION_MS });
        return res.json({
          ok: true, reused: true, token: existingToken,
          username: user.username, userId: user.id, isAdmin: Boolean(user.is_admin),
          profileId: existing.activeProfileId || prof.rows[0]?.id || 0
        });
      }
    }

    const minted = await tvMintSession(user, (req.body && req.body.device) || req.headers['user-agent']);
    await logAuditEvent(req, 'TV_BOOTSTRAP_SESSION',
      `Issued bootstrap session for "${user.username}" (profile ${minted.profileId}).`, user).catch(() => {});
    res.cookie(SESSION_COOKIE, minted.token, { httpOnly: true, sameSite: 'lax', maxAge: SESSION_DURATION_MS });
    res.json({
      ok: true, reused: false, token: minted.token,
      username: user.username, userId: user.id, isAdmin: Boolean(user.is_admin),
      profileId: minted.profileId, expiresAt: minted.expiresAt,
      baseUrlHint: `http://${CONFIG.lanIp}:${CONFIG.port}`
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
}

app.post('/api/tv/bootstrap-session', tvBootstrapHandler);
app.get('/api/tv/bootstrap-session', tvBootstrapHandler);

// --- SINGLE-USE / 24-HOUR SECURE SHARE LINKS ---
app.post('/api/share/create', requireAuth, async (req, res) => {
  const { tmdbId, mediaType, seasonNumber = 0, episodeNumber = 0, title, infoHash, isLocal = false, password = '', maxViews = 1 } = req.body;
  if (!tmdbId || !mediaType || !infoHash) {
    return res.status(400).json({ error: 'Missing required fields for share link' });
  }

  try {
    const token = crypto.randomBytes(16).toString('hex');
    const expiresAt = new Date(Date.now() + 24 * 60 * 60 * 1000);
    const pwHash = password && String(password).trim() ? await bcrypt.hash(String(password).trim(), 10) : null;

    await pool.query(
      `INSERT INTO share_links (
         token, created_by, tmdb_id, media_type, season_number, episode_number,
         title, info_hash, is_local, password_hash, max_views, views, expires_at
       ) VALUES ($1,$2,$3,$4,$5,$6,$7,$8,$9,$10,$11,0,$12)`,
      [
        token, req.user.id, parseInt(tmdbId, 10), mediaType,
        parseInt(seasonNumber, 10) || 0, parseInt(episodeNumber, 10) || 0,
        title || 'Shared Stream', String(infoHash).toLowerCase(), Boolean(isLocal),
        pwHash, Math.max(1, parseInt(maxViews, 10) || 1), expiresAt
      ]
    );

    await logAuditEvent(req, 'SHARE_CREATED', `Generated 24h Share Link for "${title}"`);
    await notifyAccountsByDiscordHandle(req.user.id, `24h Secure Share Link created for **${title}** (Token: \`${token.slice(0, 8)}...\`)`);

    res.json({
      token,
      expiresAt,
      shareUrl: `/watch.html?type=${mediaType}&tmdb=${tmdbId}&season=${seasonNumber}&episode=${episodeNumber}&share=${token}`
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.post('/api/share/verify/:token', async (req, res) => {
  const { token } = req.params;
  const { password = '' } = req.body;

  try {
    const { rows } = await pool.query(
      'SELECT * FROM share_links WHERE token = $1 AND expires_at > CURRENT_TIMESTAMP',
      [token]
    );
    if (!rows.length) return res.status(404).json({ error: 'Share link expired or invalid.' });

    const share = rows[0];
    if (share.views >= share.max_views) {
      return res.status(403).json({ error: 'This single-use share link has already been claimed.' });
    }

    if (share.password_hash) {
      const ok = await bcrypt.compare(String(password), share.password_hash);
      if (!ok) return res.status(401).json({ error: 'Password required or incorrect.', requiresPassword: true });
    }

    await pool.query('UPDATE share_links SET views = views + 1 WHERE token = $1', [token]);

    res.json({
      tmdbId: share.tmdb_id,
      mediaType: share.media_type,
      seasonNumber: share.season_number,
      episodeNumber: share.episode_number,
      title: share.title,
      infoHash: share.info_hash,
      isLocal: share.is_local
    });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

const opsNotifier = createNotifier();
opsNotifier.startHealthWatchdog();

// ============================================================================
// PERIODIC MAINTENANCE, HOURLY ON-THE-HOUR WAREHOUSE SYNC & AUTO-REMUX WATCHER
// ============================================================================
let lastLetterboxdCronDate = '';
let lastHourlySyncHourKey = '';

setInterval(async () => {
  // Optional Bitmagnet integration: call only if the function is installed.
  try {
    const fn = await pool.query("SELECT to_regprocedure('sync_bitmagnet_streams()') AS fn");
    if (fn.rows[0]?.fn) await pool.query('SELECT sync_bitmagnet_streams();');
  } catch (_) {}
  await pool.query('DELETE FROM tmdb_cache WHERE expires_at < CURRENT_TIMESTAMP;').catch(() => {});
  await pool.query('DELETE FROM user_sessions WHERE expires_at < CURRENT_TIMESTAMP;').catch(() => {});
  await pool.query('DELETE FROM share_links WHERE expires_at < CURRENT_TIMESTAMP;').catch(() => {});
  await pool.query('UPDATE invite_codes SET is_active = FALSE WHERE is_active = TRUE AND expires_at IS NOT NULL AND expires_at <= CURRENT_TIMESTAMP;').catch(() => {});

  // 1. Hourly On-The-Hour Incremental Warehouse Update
  const now = new Date();
  const currentHourKey = `${now.toISOString().slice(0, 13)}`;
  if (now.getMinutes() === 0 && currentHourKey !== lastHourlySyncHourKey) {
    lastHourlySyncHourKey = currentHourKey;
    runHourlyIncrementalSync().catch(() => {});
  }

  // 1b. A title the importer has never hydrated — including the stubs recorded
  // from a filmography credit — should not wait for someone to press Resume.
  if (!warehouseState.isRunning && warehouseState.unhydratedCount > 0) {
    runWarehouseHydrationWorker({ downloadExportsFirst: false })
      .catch((err) => console.warn('[WAREHOUSE] automatic hydration failed:', err.message));
  }

  // 2. Nightly Letterboxd Auto-Sync
  const todayKey = now.toISOString().slice(0, 10);
  if (todayKey !== lastLetterboxdCronDate) {
    lastLetterboxdCronDate = todayKey;
    try {
      const { rows: lbUsers } = await pool.query("SELECT id, letterboxd_url FROM users WHERE letterboxd_url IS NOT NULL AND letterboxd_url != ''");
      for (const u of lbUsers) {
        await syncLetterboxdForUser(u.id, 0, u.letterboxd_url).catch(() => {});
      }
    } catch (_) {}
  }

  // 3. Background Auto-Remux Scanner + Automated Torrent Cleanup Daemon
  if (isQbitConfigured()) try {
    const headers = await getQbitAuthHeaders();
    const torRes = await axios.get(`${CONFIG.qbitUrl}/api/v2/torrents/info`, { headers, timeout: 3000 });

    for (const t of torRes.data || []) {
      const hash = (t.hash || '').toLowerCase();
      if (hash && t.progress >= 1 && !activeRemuxJobs.has(hash)) {
        evaluateAndTriggerPostDownloadRemux(hash, t.name).catch(() => {});
      }
    }

    const { rows } = await pool.query("SELECT value FROM system_settings WHERE key = 'cleanup_rules'");
    const rules = rows[0]?.value;
    if (rules && rules.enabled) {
      const maxInactiveSec = (parseFloat(rules.maxInactiveDays) || 14) * 86400;
      const minRatio = parseFloat(rules.minRatio) || 1.0;
      const nowSec = Math.floor(Date.now() / 1000);

      const { rows: permRows } = await pool.query('SELECT info_hash FROM permanent_torrents');
      const permSet = new Set(permRows.map(r => r.info_hash.toLowerCase()));

      for (const t of torRes.data || []) {
        const hash = (t.hash || '').toLowerCase();
        if (!hash || permSet.has(hash)) continue;
        const isComplete = t.progress >= 1;
        const inactiveDuration = t.last_activity > 0 ? nowSec - t.last_activity : 0;

        if (isComplete && (inactiveDuration >= maxInactiveSec || (t.ratio || 0) >= minRatio)) {
          const delParams = new URLSearchParams();
          delParams.append('hashes', hash);
          delParams.append('deleteFiles', 'true');
          await axios.post(`${CONFIG.qbitUrl}/api/v2/torrents/delete`, delParams, {
            headers: { ...headers, 'Content-Type': 'application/x-www-form-urlencoded' }
          });
          await logAuditEvent(null, 'AUTO_CLEANUP', `Purged inactive completed torrent: ${t.name}`);
        }
      }
    }
  } catch (_) {}
}, 45000);

/* ------------------------------------------------------------------ intro tunes */

// The launch intro can play a track of your own instead of the sting that ships
// inside the app. lib/intro-tracks.js owns the folder layout, the background
// conversion and the clean-up every file gets on the way in.
// --- INTRO VIDEOS ---
// A ~5s intro (ending with the shared 1s clip) is one mp4 in
// data/intro-tracks/video. Range is supported so the player can seek/loop.
app.get('/api/intro/video/:name', requireAuth, (req, res) => {
  const name = String(req.params.name || '').replace(/[^a-zA-Z0-9._-]/g, '');
  if (!name) return res.status(400).end();
  const file = path.join(__dirname, 'data', 'intro-tracks', 'video', name);
  if (!fs.existsSync(file)) return res.status(404).end();
  try {
    const stat = fs.statSync(file);
    const range = req.headers.range;
    if (range) {
      const m = /bytes=(\d*)-(\d*)/.exec(range) || [];
      let start = m[1] ? parseInt(m[1], 10) : 0;
      let end = m[2] ? parseInt(m[2], 10) : stat.size - 1;
      if (end >= stat.size) end = stat.size - 1;
      if (start > end) return res.status(416).end();
      res.writeHead(206, {
        'Content-Range': `bytes ${start}-${end}/${stat.size}`,
        'Accept-Ranges': 'bytes',
        'Content-Length': end - start + 1,
        'Content-Type': 'video/mp4'
      });
      pipeMediaStream(fs.createReadStream(file, { start, end }), res);
    } else {
      res.writeHead(200, {
        'Content-Length': stat.size,
        'Accept-Ranges': 'bytes',
        'Content-Type': 'video/mp4'
      });
      pipeMediaStream(fs.createReadStream(file), res);
    }
  } catch (err) {
    if (!res.headersSent) res.status(500).end();
  }
});

app.get('/api/intro/tracks', requireAuth, async (req, res) => {
  try {
    const { tracks, pending } = await introTracks.list();
    const pick = await introTracks.choice();
    const manifest = await introTracks.readManifest();
    console.log(`[intro] listed ${tracks.length} track(s) for ${req.user.username}` +
      (pending.length ? `, ${pending.length} converting` : '') +
      (pick ? `, pinned to "${pick}"` : ''));
    res.json({ pick, tracks, pending, manifest });
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

app.get('/api/intro/track', requireAuth, (req, res) => {
  const name = String(req.query.name || '');
  console.log(`[intro] serving ${name} to ${req.user.username}`);
  introTracks.send(name, res);
});

// Prepare the folder and start converting anything new straight away, so a file
// dropped in while the app is closed is ready to play on the next launch rather
// than the one after.
introTracks.ensureFolders()
  .then(() => introTracks.list())
  .then(({ tracks, pending }) => {
    if (tracks.length || pending.length) {
      console.log(`[intro] ${tracks.length} track(s) ready, ${pending.length} converting`);
    }
  })
  .catch((err) => console.error('[intro] could not prepare the tracks folder:', err.message));

// One worker, about two TMDB requests a second, filling in the full cast and
// crew and the vote data that 60% of the catalogue is missing. See
// lib/hydrator.js for why it is built the way it is.
const hydrator = new Hydrator();

// Cast & Crew and Studios: search, and the pages behind them.
app.use('/api/studios', requireAuth, entities.studioRouter());
app.use('/api/people', requireAuth, entities.peopleRouter());

app.get('/api/hydrator', requireAuth, async (_req, res) => {
  try {
    res.setHeader('Cache-Control', 'no-store');
    res.json(await hydrator.stats());
  } catch (err) {
    res.status(500).json({ error: err.message });
  }
});

// --- WATCHTOWER MOBILE AGGREGATION LAYER (read-mostly; see lib/mobile.js) ---
if (CONFIG.enableMobileApi) try {
  require('./lib/mobile').mountMobile(app, {
    pool,
    catalogPool,
    CONFIG,
    requireAdmin,
    logAuditEvent,
    getQbitAuthHeaders,
    axios,
    activeUserStreams
  });
} catch (err) {
  console.error('[MOBILE] mount failed:', err.message);
}

// Startup must never leave a zombie. A database that is still starting up
// (PG 57P03) or not yet accepting connections (ECONNREFUSED) is retried with
// bounded backoff; anything else — or retries exhausted — exits non-zero so
// systemd (Restart=always) brings us back once the database is ready.
const STARTUP_RETRY_CODES = new Set([
  'ECONNREFUSED', 'ECONNRESET', 'ETIMEDOUT', 'EPIPE', 'EHOSTUNREACH', 'ENETUNREACH',
  '57P03', // cannot_connect_now — "the database system is starting up"
  '57P01', // admin_shutdown
  '08006', '08001', '08004' // connection failures
]);
function isRetryableStartupError(err) {
  if (!err) return false;
  if (STARTUP_RETRY_CODES.has(String(err.code || ''))) return true;
  const msg = String(err.message || '').toLowerCase();
  return msg.includes('starting up') || msg.includes('connection refused') || msg.includes('terminating connection');
}

async function startServer() {
  await initDatabaseSchema();
  // TV link requests / paired devices live beside the shared tables.
  await tvDb.ensureSchema();
  warehouseState.nextHourlySyncAt = new Date(Math.ceil(Date.now() / 3600000) * 3600000).toISOString();
  await refreshWarehouseCounts();

  app.listen(CONFIG.port, CONFIG.host, async () => {
    serverListening = true;
    console.log(`[MEDIA HUB v5] Server live at http://${CONFIG.lanIp}:${CONFIG.port}`);

    // A restart kills the ffmpeg child, so any job left in 'remuxing' is orphaned
    // and would otherwise show a frozen progress bar forever.
    pool.query(
      `UPDATE remux_jobs SET status = 'failed', details = 'Interrupted by server restart', updated_at = CURRENT_TIMESTAMP WHERE status = 'remuxing'`
    ).catch(() => {});

    await seedInitialPriorityCatalogIfEmpty();
    backfillWatchlistReleaseDates();

    // Fill in logos for the titles the shelves actually show, so the first
    // Home after an update already has artwork instead of waiting for each
    // title to be opened. Delayed a little so boot traffic is served first.
    setTimeout(() => {
      backfillTitleLogos().catch((err) => console.warn('[LOGOS]', err.message));
    }, 20_000).unref?.();
    setTimeout(() => {
      backfillLastEpisodeFacts().catch((err) => console.warn('[EPISODES]', err.message));
    }, 35_000).unref?.();

    // Daily 04:00 TMDB discovery curation. Enabled only in .env.staging; the
    // module additionally refuses to run against anything but hubdb_test.
    if (process.env.DISCOVERY_CRON_ENABLED === 'true') {
      discoveryCron.start({
        pool,
        catalogPool,
        apiKey: CONFIG.tmdbApiKey,
        enabled: true,
        timeZone: process.env.DISCOVERY_CRON_TZ || 'UTC',
        hour: parseInt(process.env.DISCOVERY_CRON_HOUR || '4', 10),
        minute: parseInt(process.env.DISCOVERY_CRON_MINUTE || '0', 10),
        refreshOnStart: process.env.DISCOVERY_REFRESH_ON_START !== 'false',
        staleHours: parseInt(process.env.DISCOVERY_MAX_STALENESS_HOURS || '20', 10),
        logger: console
      }).catch((err) => console.error('[DISCOVERY CRON] startup failed:', err.message));
    }

    // "Finish ASAP" is the default: a reboot, deploy or crash used to leave the
    // warehouse idle until someone clicked Sync. Pick the work back up on boot
    // whenever there are still unhydrated catalog rows. Set
    // WAREHOUSE_AUTO_RESUME=false to opt out.
    if (warehouseState.unhydratedCount > 0 && process.env.WAREHOUSE_AUTO_RESUME !== 'false') {
      console.log(`[WAREHOUSE] auto-resuming hydration for ${warehouseState.unhydratedCount.toLocaleString()} pending record(s)`);
      runWarehouseHydrationWorker({ downloadExportsFirst: false });
    }
  });
}

(async () => {
  const MAX_ATTEMPTS = Math.max(1, parseInt(process.env.STARTUP_MAX_ATTEMPTS || '60', 10) || 60); // ~5 min at the cap, then exit to systemd
  for (let attempt = 1; attempt <= MAX_ATTEMPTS; attempt++) {
    try {
      await startServer();
      return;
    } catch (err) {
      if (isRetryableStartupError(err) && attempt < MAX_ATTEMPTS) {
        const delay = Math.min(5000, 250 * 2 ** (attempt - 1));
        console.warn(`[STARTUP] database not ready (${err.code || ''} ${err.message}) — retry ${attempt}/${MAX_ATTEMPTS} in ${delay}ms`);
        await new Promise((r) => setTimeout(r, delay));
        continue;
      }
      console.error('[STARTUP] fatal, exiting for a clean restart:', err && err.stack ? err.stack : err);
      process.exit(1);
    }
  }
})();
