-- ============================================================================
-- MediaHub v5 - PostgreSQL schema
--
-- Reconciled column-by-column against the live production database
-- (pg_dump --schema-only, captured in backups/schema-live.sql).
--
-- The five "core" tables (users, user_sessions, invite_codes, watch_progress,
-- user_watchlist) are ALTERed by initDatabaseSchema() at startup but never
-- created by it, so they must exist first. Everything else is created here as
-- well so a fresh database is fully usable before the first boot.
--
-- Apply with:
--   psql -h 127.0.0.1 -U mediahub -d hubdb -v ON_ERROR_STOP=1 -f scripts/schema.sql
-- ============================================================================

BEGIN;

-- Extensions the accent-folded trigram indexes depend on (created in server.js
-- as idx_lmc_title_unaccent_trgm, idx_title_credits_name_trgm and
-- idx_studios_name_trgm). initDatabaseSchema() also runs CREATE EXTENSION IF
-- NOT EXISTS for both, so a server-booted database is fine either way; listing
-- them here keeps a plain `psql -f scripts/schema.sql` fresh database usable.
CREATE EXTENSION IF NOT EXISTS pg_trgm;
CREATE EXTENSION IF NOT EXISTS unaccent;

-- ---------------------------------------------------------------------------
-- users
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS users (
  id                   SERIAL PRIMARY KEY,
  username             VARCHAR(50) NOT NULL UNIQUE,
  password_hash        TEXT NOT NULL,
  is_admin             BOOLEAN DEFAULT FALSE,
  created_at           TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  discord_username     TEXT DEFAULT '',
  discord_user_id      TEXT DEFAULT '',
  max_streams          INTEGER DEFAULT 3,
  can_delete_permanent BOOLEAN DEFAULT FALSE,
  sub_prefs            JSONB DEFAULT '{"fontSize":"22px","color":"#ffffff","bgOpacity":"0.75"}'::jsonb,
  letterboxd_url       TEXT DEFAULT '',
  trakt_token          TEXT DEFAULT ''
);
-- Username uniqueness is case-sensitive at the DB level (as in the original
-- schema); registration/login enforce case-insensitive matching in app code.

-- ---------------------------------------------------------------------------
-- user_sessions (cookie sessions)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS user_sessions (
  token             VARCHAR(128) PRIMARY KEY,
  user_id           INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  expires_at        TIMESTAMP NOT NULL,
  created_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  user_agent        TEXT DEFAULT '',
  ip_address        TEXT DEFAULT '',
  active_profile_id INTEGER
);
CREATE INDEX IF NOT EXISTS idx_user_sessions_user    ON user_sessions (user_id);
CREATE INDEX IF NOT EXISTS idx_user_sessions_expires ON user_sessions (expires_at);
CREATE INDEX IF NOT EXISTS idx_sessions_token        ON user_sessions (token, expires_at);

-- ---------------------------------------------------------------------------
-- invite_codes
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS invite_codes (
  code        VARCHAR(32) PRIMARY KEY,
  created_by  INTEGER REFERENCES users(id) ON DELETE SET NULL,
  max_uses    INTEGER DEFAULT 1 NOT NULL,
  uses        INTEGER DEFAULT 0 NOT NULL,
  grants_admin BOOLEAN DEFAULT FALSE NOT NULL,
  is_active   BOOLEAN DEFAULT TRUE NOT NULL,
  created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  expires_at  TIMESTAMP,
  claimed_by  INTEGER,
  claimed_at  TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_invite_codes_created ON invite_codes (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_invite_codes_lookup  ON invite_codes (code, is_active, expires_at);

-- ---------------------------------------------------------------------------
-- user_profiles (multi-profile per account)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS user_profiles (
  id           SERIAL PRIMARY KEY,
  user_id      INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  profile_name TEXT NOT NULL,
  avatar_color TEXT DEFAULT '#e50914',
  is_default   BOOLEAN DEFAULT FALSE,
  created_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_user_profiles_user ON user_profiles (user_id);

-- ---------------------------------------------------------------------------
-- watch_progress (resume playback)
-- ON CONFLICT target: unique_user_media_progress
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS watch_progress (
  id                  SERIAL PRIMARY KEY,
  user_id             INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  tmdb_id             INTEGER NOT NULL,
  media_type          VARCHAR(10) NOT NULL,
  season_number       INTEGER DEFAULT 0 NOT NULL,
  episode_number      INTEGER DEFAULT 0 NOT NULL,
  title               TEXT NOT NULL,
  poster_path         TEXT,
  backdrop_path       TEXT,
  current_time_sec    DOUBLE PRECISION DEFAULT 0 NOT NULL,
  total_duration_sec  DOUBLE PRECISION DEFAULT 0 NOT NULL,
  last_info_hash      VARCHAR(40),
  updated_at          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  profile_id          INTEGER DEFAULT 0,
  CONSTRAINT unique_user_media_progress
    UNIQUE (user_id, tmdb_id, media_type, season_number, episode_number)
);
CREATE INDEX IF NOT EXISTS idx_watch_progress_user   ON watch_progress (user_id, updated_at DESC);
CREATE INDEX IF NOT EXISTS idx_watch_progress_lookup ON watch_progress (user_id, tmdb_id, media_type);

-- ---------------------------------------------------------------------------
-- user_watchlist
-- ON CONFLICT target: primary key (user_id, tmdb_id, media_type)
-- release_year is VARCHAR because backfillWatchlistReleaseDates() uses
-- NULLIF(release_year, '') which is invalid for an integer column.
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS user_watchlist (
  user_id      INTEGER NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  tmdb_id      INTEGER NOT NULL,
  media_type   VARCHAR(10) NOT NULL,
  title        TEXT NOT NULL,
  poster_path  TEXT,
  release_year VARCHAR(10),
  added_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  profile_id   INTEGER DEFAULT 0,
  release_date TEXT DEFAULT '',
  PRIMARY KEY (user_id, tmdb_id, media_type)
);
CREATE INDEX IF NOT EXISTS idx_user_watchlist_user ON user_watchlist (user_id, added_at DESC);

-- ---------------------------------------------------------------------------
-- torrent_streams (live-discovered sources)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS torrent_streams (
  info_hash      VARCHAR(40) PRIMARY KEY,
  imdb_id        VARCHAR(20),
  tmdb_id        INTEGER,
  media_type     VARCHAR(10) NOT NULL,
  release_title  TEXT NOT NULL,
  quality        VARCHAR(20) DEFAULT 'Unknown',
  size_bytes     BIGINT DEFAULT 0,
  seeders        INTEGER DEFAULT 0,
  leechers       INTEGER DEFAULT 0,
  season_number  INTEGER,
  episode_number INTEGER,
  is_season_pack BOOLEAN DEFAULT FALSE,
  episode_numbers INT[],
  source_indexer VARCHAR(50) DEFAULT 'Unknown',
  magnet_url     TEXT NOT NULL,
  last_checked   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_streams_lookup          ON torrent_streams (imdb_id, tmdb_id, media_type);
CREATE INDEX IF NOT EXISTS idx_streams_seeders         ON torrent_streams (seeders DESC);
CREATE INDEX IF NOT EXISTS idx_torrent_streams_checked ON torrent_streams (last_checked DESC);

-- ---------------------------------------------------------------------------
-- tmdb_cache (6h metadata response cache)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tmdb_cache (
  cache_key     TEXT PRIMARY KEY,
  response_data JSONB NOT NULL,
  expires_at    TIMESTAMP NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_tmdb_cache_expires ON tmdb_cache (expires_at);

-- ---------------------------------------------------------------------------
-- manual_subtitles
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS manual_subtitles (
  id             SERIAL PRIMARY KEY,
  tmdb_id        INTEGER NOT NULL,
  media_type     TEXT NOT NULL,
  season_number  INTEGER DEFAULT 0,
  episode_number INTEGER DEFAULT 0,
  label          TEXT NOT NULL,
  language       TEXT DEFAULT 'en',
  file_path      TEXT NOT NULL,
  uploaded_by    INTEGER REFERENCES users(id) ON DELETE SET NULL,
  created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_manual_subtitles_media ON manual_subtitles (tmdb_id, media_type);

-- ---------------------------------------------------------------------------
-- permanent_torrents (never auto-cleaned)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS permanent_torrents (
  info_hash  TEXT PRIMARY KEY,
  tmdb_id    INTEGER,
  media_type TEXT,
  title      TEXT,
  marked_by  INTEGER REFERENCES users(id) ON DELETE SET NULL,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ---------------------------------------------------------------------------
-- audit_logs
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS audit_logs (
  id         SERIAL PRIMARY KEY,
  user_id    INTEGER,
  username   TEXT,
  event_type TEXT NOT NULL,
  details    TEXT,
  ip_address TEXT,
  created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_audit_logs_created ON audit_logs (created_at DESC);

-- ---------------------------------------------------------------------------
-- share_links (single-use / password-protected share tokens)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS share_links (
  token          TEXT PRIMARY KEY,
  created_by     INTEGER REFERENCES users(id) ON DELETE CASCADE,
  tmdb_id        INTEGER NOT NULL,
  media_type     TEXT NOT NULL,
  season_number  INTEGER DEFAULT 0,
  episode_number INTEGER DEFAULT 0,
  title          TEXT NOT NULL,
  info_hash      TEXT NOT NULL,
  is_local       BOOLEAN DEFAULT FALSE,
  password_hash  TEXT,
  max_views      INTEGER DEFAULT 1,
  views          INTEGER DEFAULT 0,
  expires_at     TIMESTAMP NOT NULL,
  created_at     TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX IF NOT EXISTS idx_share_links_expires ON share_links (expires_at);

-- ---------------------------------------------------------------------------
-- system_settings (JSONB key/value store)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS system_settings (
  key        TEXT PRIMARY KEY,
  value      JSONB NOT NULL,
  updated_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

INSERT INTO system_settings (key, value)
VALUES ('cleanup_rules', '{"enabled":false,"maxInactiveDays":14,"minRatio":1.0}'::jsonb)
ON CONFLICT (key) DO NOTHING;

INSERT INTO system_settings (key, value)
VALUES ('integrations_config', '{"omdbApiKey":"","discordBotToken":"","webhookUrl":""}'::jsonb)
ON CONFLICT (key) DO NOTHING;

-- Default storage points at this project's media/ directory.
-- qbitPath stays /downloads until a real qBittorrent instance is wired up.
INSERT INTO system_settings (key, value)
VALUES (
  'storage_drives',
  '{"defaultPath":"/media","qbitDefaultPath":"/downloads","customDrives":[{"id":"primary","label":"Primary Server Drive","hostPath":"/media","qbitPath":"/downloads","isDefault":true}]}'::jsonb
)
ON CONFLICT (key) DO NOTHING;

-- ---------------------------------------------------------------------------
-- local_media_catalog (single-table TMDB warehouse)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS local_media_catalog (
  tmdb_id            INTEGER NOT NULL,
  media_type         TEXT NOT NULL,
  imdb_id            TEXT,
  title              TEXT NOT NULL,
  original_title     TEXT,
  overview           TEXT DEFAULT '',
  release_date       TEXT DEFAULT '',
  release_year       INTEGER,
  status             TEXT DEFAULT 'Released',
  runtime            INTEGER DEFAULT 0,
  number_of_seasons  INTEGER DEFAULT 0,
  vote_average       REAL DEFAULT 0,
  vote_count         INTEGER DEFAULT 0,
  popularity         REAL DEFAULT 0,
  bayesian_score     REAL DEFAULT 0,
  original_language  TEXT DEFAULT 'en',
  poster_path        TEXT,
  backdrop_path      TEXT,
  genre_ids          INTEGER[] DEFAULT '{}',
  genres             JSONB DEFAULT '[]'::jsonb,
  company_ids        INTEGER[] DEFAULT '{}',
  network_ids        INTEGER[] DEFAULT '{}',
  cast_ids           INTEGER[] DEFAULT '{}',
  crew_ids           INTEGER[] DEFAULT '{}',
  cast_names         TEXT[] DEFAULT '{}',
  director_names     TEXT[] DEFAULT '{}',
  credits            JSONB DEFAULT '{"cast":[],"crew":[]}'::jsonb,
  seasons            JSONB DEFAULT '[]'::jsonb,
  youtube_trailer_key TEXT,
  trending_rank      INTEGER DEFAULT 999999,
  is_adult           BOOLEAN DEFAULT FALSE,
  is_hydrated        BOOLEAN DEFAULT FALSE,
  updated_at         TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (media_type, tmdb_id)
);

CREATE INDEX IF NOT EXISTS idx_lmc_type_votes    ON local_media_catalog (media_type, vote_count DESC);
CREATE INDEX IF NOT EXISTS idx_lmc_type_bayesian ON local_media_catalog (media_type, bayesian_score DESC);
CREATE INDEX IF NOT EXISTS idx_lmc_type_pop      ON local_media_catalog (media_type, popularity DESC);
CREATE INDEX IF NOT EXISTS idx_lmc_type_date     ON local_media_catalog (media_type, release_date DESC);
CREATE INDEX IF NOT EXISTS idx_lmc_type_year     ON local_media_catalog (media_type, release_year DESC);
CREATE INDEX IF NOT EXISTS idx_lmc_trending      ON local_media_catalog (trending_rank ASC) WHERE trending_rank < 999999;
CREATE INDEX IF NOT EXISTS idx_lmc_unhydrated    ON local_media_catalog (popularity DESC) WHERE is_hydrated = FALSE;
CREATE INDEX IF NOT EXISTS idx_lmc_genres_gin    ON local_media_catalog USING GIN (genre_ids);
CREATE INDEX IF NOT EXISTS idx_lmc_companies_gin ON local_media_catalog USING GIN (company_ids);
CREATE INDEX IF NOT EXISTS idx_lmc_networks_gin  ON local_media_catalog USING GIN (network_ids);
CREATE INDEX IF NOT EXISTS idx_lmc_cast_gin      ON local_media_catalog USING GIN (cast_ids);
CREATE INDEX IF NOT EXISTS idx_lmc_crew_gin      ON local_media_catalog USING GIN (crew_ids);
CREATE INDEX IF NOT EXISTS idx_lmc_title_lower   ON local_media_catalog (LOWER(title));
-- Search paging: scans the most-voted titles in index order and stops as soon
-- as a page's worth of matches is found, so a short common word ("the", "star")
-- does not sort the whole matching set. The trigram index still answers rarer,
-- more specific queries.
CREATE INDEX IF NOT EXISTS idx_lmc_votes_adult   ON local_media_catalog (vote_count DESC, popularity DESC, tmdb_id) WHERE is_adult = FALSE;

-- ---------------------------------------------------------------------------
-- remux_jobs (post-download auto-remux tracking)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS remux_jobs (
  info_hash    TEXT PRIMARY KEY,
  torrent_name TEXT,
  status       TEXT DEFAULT 'pending' NOT NULL,
  progress_pct INTEGER DEFAULT 0,
  input_path   TEXT,
  output_path  TEXT,
  video_codec  TEXT,
  audio_codec  TEXT,
  details      TEXT,
  updated_at   TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

-- ---------------------------------------------------------------------------
-- tv_control_devices & tv_control_logs (multi-device TV control plane)
-- ---------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tv_control_devices (
  device_id           TEXT PRIMARY KEY,
  friendly_name       TEXT NOT NULL DEFAULT '',
  model_name          TEXT NOT NULL DEFAULT '',
  app_version         TEXT NOT NULL DEFAULT '',
  build_code          INTEGER NOT NULL DEFAULT 0,
  flavour             TEXT NOT NULL DEFAULT 'native-tv',
  adb_target          TEXT NOT NULL DEFAULT '',
  last_ip             TEXT NOT NULL DEFAULT '',
  user_id             INTEGER,
  username            TEXT NOT NULL DEFAULT '',
  active_profile_id   INTEGER NOT NULL DEFAULT 0,
  active_profile_name TEXT NOT NULL DEFAULT '',
  design_override     JSONB,
  settings_override   JSONB,
  last_state          JSONB NOT NULL DEFAULT '{}'::jsonb,
  created_at          TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
  last_seen_at        TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS tv_control_logs (
  id          SERIAL PRIMARY KEY,
  device_id   TEXT NOT NULL,
  device_name TEXT NOT NULL DEFAULT '',
  command     TEXT NOT NULL,
  payload     JSONB,
  issued_by   TEXT NOT NULL DEFAULT '',
  status      TEXT NOT NULL DEFAULT 'sent',
  created_at  TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

COMMIT;
