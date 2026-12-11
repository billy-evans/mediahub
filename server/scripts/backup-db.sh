#!/usr/bin/env bash
# Compressed PostgreSQL backup with 7-day retention.
# Run manually:   bash scripts/backup-db.sh
# Scheduled by:   mediahub-backup.timer (see scripts/install-backup.sh)
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT/.env"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "ERROR: $ENV_FILE not found." >&2
  exit 1
fi

set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a

: "${PG_HOST:?PG_HOST missing in .env}"
: "${PG_PORT:?PG_PORT missing in .env}"
: "${PG_DB:?PG_DB missing in .env}"
: "${PG_USER:?PG_USER missing in .env}"
: "${PG_PASSWORD:?PG_PASSWORD missing in .env}"

mkdir -p "$ROOT/backups"
STAMP="$(date -u +%Y%m%d-%H%M%S)"
OUT="$ROOT/backups/hubdb-$STAMP.dump"

echo "==> Dumping ${PG_DB} to ${OUT}"
PGPASSWORD="$PG_PASSWORD" pg_dump \
  -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" \
  -Fc -f "$OUT"

# Verify the archive is readable before deleting any older backups.
if ! pg_restore --list "$OUT" >/dev/null 2>&1; then
  echo "ERROR: backup verification failed; keeping file for inspection: $OUT" >&2
  exit 1
fi

# Keep 7 daily dumps.
find "$ROOT/backups" -maxdepth 1 -name 'hubdb-*.dump' -type f -mtime +7 -delete

echo "==> OK: $OUT ($(du -h "$OUT" | cut -f1))"
