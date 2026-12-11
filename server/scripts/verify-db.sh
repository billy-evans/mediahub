#!/usr/bin/env bash
# Verify the MediaHub database is reachable and populated with the expected tables.
# Run as the normal user:  bash scripts/verify-db.sh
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

echo "==> Connecting as ${PG_USER}@${PG_HOST}:${PG_PORT}/${PG_DB}"
PGPASSWORD="$PG_PASSWORD" psql \
  -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" \
  -v ON_ERROR_STOP=1 \
  -c "SELECT current_user, current_database(), version();" \
  -c "\dt"
