#!/usr/bin/env bash
# ============================================================================
# MediaHub Modular Installer (Linux / macOS / Headless Servers)
# ============================================================================
# Supports interactive setup or non-interactive flags for headless automation.
# Run: ./install.sh --help
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

NON_INTERACTIVE=false
MODE=""          # docker | bare
USE_BUNDLED_PG="" # yes | no
USE_TORRENTS=""   # yes | no
ENABLE_TV_API="true"
ENABLE_MOBILE_API="true"
PORT="3000"
LAN_IP=""
ADMIN_USER="admin"
MEDIA_DIR="./media"
PG_HOST="postgres"
PG_PORT="5432"
PG_DB="hubdb"
PG_USER="mediahub"
PG_PASSWORD=""
TMDB_API_KEY=""
OMDB_API_KEY=""
OPENSUBTITLES_API_KEY=""
START_NOW="yes"

usage() {
  cat <<'EOF'
MediaHub Installer (Linux / macOS / Headless)

Usage: ./install.sh [options]

Options:
  --non-interactive          Run without prompts (uses flags/defaults)
  --mode docker|bare         Install via Docker Compose (default) or bare-metal Node.js
  --bundled-pg yes|no        Use bundled PostgreSQL container (docker mode) or existing DB
  --torrents yes|no          Include optional Prowlarr + qBittorrent containers (docker mode)
  --tv-api true|false        Enable Android TV companion API (default: true)
  --mobile-api true|false    Enable Mobile Watchtower API (default: true)
  --port PORT                HTTP port for MediaHub web & API (default: 3000)
  --lan-ip IP_OR_HOST        LAN IP or hostname for QR pairing & local links
  --admin-user NAME          Master admin username (default: admin)
  --media-dir PATH           Directory for media files (default: ./media)
  --pg-host HOST             PostgreSQL host (default: postgres in docker, 127.0.0.1 in bare)
  --pg-port PORT             PostgreSQL port (default: 5432)
  --pg-db NAME               PostgreSQL database name (default: hubdb)
  --pg-user USER             PostgreSQL username (default: mediahub)
  --pg-password PASS         PostgreSQL password (auto-generated if omitted)
  --tmdb-key KEY             TMDB API key (free at https://www.themoviedb.org/settings/api)
  --omdb-key KEY             Optional OMDb API key
  --opensubtitles-key KEY    Optional OpenSubtitles API key
  --no-start                 Write .env only without starting services
  -h, --help                 Show this help message
EOF
}

while [[ $# -gt 0 ]]; do
  case "$1" in
    --non-interactive) NON_INTERACTIVE=true; shift ;;
    --mode) MODE="$2"; shift 2 ;;
    --bundled-pg) USE_BUNDLED_PG="$2"; shift 2 ;;
    --torrents) USE_TORRENTS="$2"; shift 2 ;;
    --tv-api) ENABLE_TV_API="$2"; shift 2 ;;
    --mobile-api) ENABLE_MOBILE_API="$2"; shift 2 ;;
    --port) PORT="$2"; shift 2 ;;
    --lan-ip) LAN_IP="$2"; shift 2 ;;
    --admin-user) ADMIN_USER="$2"; shift 2 ;;
    --media-dir) MEDIA_DIR="$2"; shift 2 ;;
    --pg-host) PG_HOST="$2"; shift 2 ;;
    --pg-port) PG_PORT="$2"; shift 2 ;;
    --pg-db) PG_DB="$2"; shift 2 ;;
    --pg-user) PG_USER="$2"; shift 2 ;;
    --pg-password) PG_PASSWORD="$2"; shift 2 ;;
    --tmdb-key) TMDB_API_KEY="$2"; shift 2 ;;
    --omdb-key) OMDB_API_KEY="$2"; shift 2 ;;
    --opensubtitles-key) OPENSUBTITLES_API_KEY="$2"; shift 2 ;;
    --no-start) START_NOW="no"; shift ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown option: $1"; usage; exit 1 ;;
  esac
done

detect_lan_ip() {
  if command -v hostname >/dev/null 2>&1; then
    local ip
    ip="$(hostname -I 2>/dev/null | awk '{print $1}' || true)"
    if [[ -n "$ip" ]]; then echo "$ip"; return; fi
  fi
  echo "127.0.0.1"
}

gen_password() {
  if command -v openssl >/dev/null 2>&1; then
    openssl rand -hex 16
  elif command -v python3 >/dev/null 2>&1; then
    python3 -c "import secrets; print(secrets.token_hex(16))"
  else
    date +%s%N | sha256sum | head -c 32
  fi
}

port_in_use() {
  local p="$1"
  if command -v ss >/dev/null 2>&1; then
    ss -tln 2>/dev/null | awk '{print $4}' | grep -qE "[:.]${p}$"
  elif command -v lsof >/dev/null 2>&1; then
    lsof -iTCP:"$p" -sTCP:LISTEN >/dev/null 2>&1
  else
    return 1
  fi
}

prompt() {
  local label="$1" default="$2" varname="$3"
  if [[ "$NON_INTERACTIVE" == "true" ]]; then
    eval "$varname=\"\${$varname:-$default}\""
    return
  fi
  local input
  read -r -p "$label [$default]: " input
  eval "$varname=\"\${input:-$default}\""
}

prompt_yn() {
  local label="$1" default="$2" varname="$3"
  if [[ "$NON_INTERACTIVE" == "true" ]]; then
    eval "$varname=\"\${$varname:-$default}\""
    return
  fi
  local hint="Y/n"
  [[ "$default" == "no" ]] && hint="y/N"
  local input
  read -r -p "$label ($hint): " input
  input="${input,,}"
  if [[ -z "$input" ]]; then
    eval "$varname=\"$default\""
  elif [[ "$input" == "y" || "$input" == "yes" ]]; then
    eval "$varname=\"yes\""
  else
    eval "$varname=\"no\""
  fi
}

echo "============================================================"
echo "  MediaHub Modular Server Installer"
echo "============================================================"
echo

HAS_DOCKER=false
if command -v docker >/dev/null 2>&1 && docker compose version >/dev/null 2>&1; then
  HAS_DOCKER=true
fi

HAS_NODE=false
if command -v node >/dev/null 2>&1; then
  NODE_MAJOR="$(node -v | sed 's/^v//' | cut -d. -f1)"
  if [[ "${NODE_MAJOR:-0}" -ge 22 ]]; then
    HAS_NODE=true
  fi
fi

if [[ -z "$MODE" ]]; then
  if [[ "$HAS_DOCKER" == "true" ]]; then
    prompt "Install mode (docker / bare)" "docker" MODE
  elif [[ "$HAS_NODE" == "true" ]]; then
    echo "Docker Compose not detected; defaulting to bare-metal Node.js mode."
    MODE="bare"
  else
    echo "ERROR: Neither Docker Compose nor Node.js 22+ was found."
    echo "Install Docker (https://docs.docker.com/get-docker/) or Node.js 22+ and re-run."
    exit 1
  fi
fi

if [[ "$MODE" == "docker" ]]; then
  [[ "$HAS_DOCKER" == "true" ]] || { echo "ERROR: Docker Compose is required for --mode docker."; exit 1; }
  [[ -z "$USE_BUNDLED_PG" ]] && prompt_yn "Run bundled PostgreSQL container? (Choose 'no' to use your existing PostgreSQL)" "yes" USE_BUNDLED_PG
  [[ -z "$USE_TORRENTS" ]] && prompt_yn "Include optional Torrent/Indexer stack (Prowlarr + qBittorrent)?" "no" USE_TORRENTS
else
  [[ "$HAS_NODE" == "true" ]] || { echo "ERROR: Node.js 22+ is required for --mode bare."; exit 1; }
  USE_BUNDLED_PG="no"
  USE_TORRENTS="no"
fi

echo
echo "--- Server & Companion Apps ---"
prompt "HTTP Port for MediaHub" "$PORT" PORT
if port_in_use "$PORT"; then
  echo "WARNING: Port $PORT appears to be in use on this machine."
  if [[ "$NON_INTERACTIVE" == "false" ]]; then
    prompt "Choose a different port (or press Enter to keep $PORT)" "$PORT" PORT
  fi
fi

DEFAULT_LAN_IP="${LAN_IP:-$(detect_lan_ip)}"
prompt "LAN IP or hostname (for QR pairing & local URLs)" "$DEFAULT_LAN_IP" LAN_IP
prompt "Master admin username (account you will register first)" "$ADMIN_USER" ADMIN_USER
prompt "Media storage directory" "$MEDIA_DIR" MEDIA_DIR

local_tv="yes"
[[ "$ENABLE_TV_API" == "false" ]] && local_tv="no"
prompt_yn "Enable Android TV companion app API?" "$local_tv" local_tv
[[ "$local_tv" == "yes" ]] && ENABLE_TV_API="true" || ENABLE_TV_API="false"

local_mobile="yes"
[[ "$ENABLE_MOBILE_API" == "false" ]] && local_mobile="no"
prompt_yn "Enable Mobile monitoring app (Watchtower) API?" "$local_mobile" local_mobile
[[ "$local_mobile" == "yes" ]] && ENABLE_MOBILE_API="true" || ENABLE_MOBILE_API="false"

echo
echo "--- PostgreSQL Database ---"
if [[ "$USE_BUNDLED_PG" == "yes" ]]; then
  PG_HOST="postgres"
  [[ -z "$PG_PASSWORD" ]] && PG_PASSWORD="$(gen_password)"
  echo "Using bundled PostgreSQL container (db=$PG_DB, user=$PG_USER, password auto-generated)."
else
  DEFAULT_PG_HOST="127.0.0.1"
  [[ "$MODE" == "docker" ]] && DEFAULT_PG_HOST="host.docker.internal"
  prompt "Existing PostgreSQL host" "$DEFAULT_PG_HOST" PG_HOST
  prompt "Existing PostgreSQL port" "$PG_PORT" PG_PORT
  prompt "PostgreSQL database name" "$PG_DB" PG_DB
  prompt "PostgreSQL username" "$PG_USER" PG_USER
  prompt "PostgreSQL password" "${PG_PASSWORD:-change-me}" PG_PASSWORD
fi

echo
echo "--- Free API Keys (You can also add/edit these later in .env) ---"
echo "  * TMDB (free, recommended for posters & discovery): https://www.themoviedb.org/settings/api"
echo "  * OMDb (free, optional IMDb/RT ratings):            https://www.omdbapi.com/apikey.aspx"
echo "  * OpenSubtitles (free, optional subtitle search):   https://www.opensubtitles.com/consumers"
echo
prompt "TMDB API Key (leave blank to skip for now)" "$TMDB_API_KEY" TMDB_API_KEY
prompt "OMDb API Key (optional)" "$OMDB_API_KEY" OMDB_API_KEY
prompt "OpenSubtitles API Key (optional)" "$OPENSUBTITLES_API_KEY" OPENSUBTITLES_API_KEY

mkdir -p "$MEDIA_DIR"

ENV_PATH="$SCRIPT_DIR/.env"
cat > "$ENV_PATH" <<EOF
# Generated by MediaHub install.sh on $(date -u +"%Y-%m-%dT%H:%M:%SZ")
NODE_ENV=production
HOST=0.0.0.0
PORT=${PORT}
LAN_IP=${LAN_IP}
MASTER_ADMIN_USERNAME=${ADMIN_USER}

ENABLE_TV_API=${ENABLE_TV_API}
ENABLE_MOBILE_API=${ENABLE_MOBILE_API}

PG_HOST=${PG_HOST}
PG_PORT=${PG_PORT}
PG_DB=${PG_DB}
PG_USER=${PG_USER}
PG_PASSWORD=${PG_PASSWORD}

TMDB_API_KEY=${TMDB_API_KEY}
OMDB_API_KEY=${OMDB_API_KEY}
OPENSUBTITLES_API_KEY=${OPENSUBTITLES_API_KEY}
DISCORD_WEBHOOK_URL=
DISCORD_BOT_TOKEN=
DISCORD_TARGET_USERNAME=
DISCORD_TARGET_USER_ID=

PROWLARR_URL=
PROWLARR_API_KEY=
QBIT_URL=
QBIT_USER=
QBIT_PASS=

MEDIA_DIR=${MEDIA_DIR}
STREAM_CACHE_DIR=./data/tmp
EOF
chmod 600 "$ENV_PATH"

if [[ "$MODE" == "bare" ]]; then
  cp "$ENV_PATH" "$SCRIPT_DIR/server/.env"
  chmod 600 "$SCRIPT_DIR/server/.env"
fi

echo
echo "[OK] Configuration written to $ENV_PATH (mode 600)."

if [[ "$START_NOW" == "no" ]]; then
  echo "Skipping start (--no-start)."
  exit 0
fi

if [[ "$MODE" == "docker" ]]; then
  PROFILES=()
  [[ "$USE_BUNDLED_PG" == "yes" ]] && PROFILES+=(--profile postgres)
  [[ "$USE_TORRENTS" == "yes" ]] && PROFILES+=(--profile torrents)
  echo "Starting MediaHub via Docker Compose..."
  docker compose "${PROFILES[@]}" up -d --build
  echo
  echo "============================================================"
  echo "  MediaHub is running!"
  echo "  Web UI: http://${LAN_IP}:${PORT}"
  [[ "$USE_TORRENTS" == "yes" ]] && echo "  Prowlarr: http://${LAN_IP}:9696  |  qBittorrent: http://${LAN_IP}:8080"
  echo "  Open the Web UI and register your master admin account: ${ADMIN_USER}"
  echo "============================================================"
else
  echo "Installing server dependencies (bare-metal Node.js)..."
  (cd "$SCRIPT_DIR/server" && npm ci --omit=dev)
  echo
  echo "============================================================"
  echo "  MediaHub server dependencies installed!"
  echo "  1. Ensure PostgreSQL schema is applied:"
  echo "     psql -h ${PG_HOST} -p ${PG_PORT} -U ${PG_USER} -d ${PG_DB} -f server/scripts/schema.sql"
  echo "  2. Start the server:"
  echo "     cd server && npm start"
  echo "  3. Open http://${LAN_IP}:${PORT} and register admin account: ${ADMIN_USER}"
  echo "============================================================"
fi
