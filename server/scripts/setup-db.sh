#!/usr/bin/env bash
# Create the MediaHub PostgreSQL role + database and apply scripts/schema.sql.
# Run once, as root:   sudo bash scripts/setup-db.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
ENV_FILE="$ROOT/.env"

if [[ "${EUID}" -ne 0 ]]; then
  echo "ERROR: run this with sudo:  sudo bash scripts/setup-db.sh" >&2
  exit 1
fi

if [[ ! -f "$ENV_FILE" ]]; then
  echo "ERROR: $ENV_FILE not found. Create it from .env.example first." >&2
  exit 1
fi

# Load PG_* values from .env
set -a
# shellcheck disable=SC1090
source "$ENV_FILE"
set +a

: "${PG_HOST:?PG_HOST missing in .env}"
: "${PG_PORT:?PG_PORT missing in .env}"
: "${PG_DB:?PG_DB missing in .env}"
: "${PG_USER:?PG_USER missing in .env}"
: "${PG_PASSWORD:?PG_PASSWORD missing in .env}"

# Keep identifiers/password safe to inline into SQL.
[[ "$PG_USER" =~ ^[a-z_][a-z0-9_]*$ ]] || { echo "ERROR: PG_USER must match ^[a-z_][a-z0-9_]*$" >&2; exit 1; }
[[ "$PG_DB"   =~ ^[a-z_][a-z0-9_]*$ ]] || { echo "ERROR: PG_DB must match ^[a-z_][a-z0-9_]*$" >&2; exit 1; }
[[ "$PG_PASSWORD" =~ ^[A-Za-z0-9._-]+$ ]] || { echo "ERROR: PG_PASSWORD must be alphanumeric (plus . _ -)" >&2; exit 1; }

echo "==> Ensuring role '$PG_USER' exists and password is current"
sudo -u postgres psql -v ON_ERROR_STOP=1 -q -c "
DO \$\$
BEGIN
  IF NOT EXISTS (SELECT 1 FROM pg_roles WHERE rolname = '${PG_USER}') THEN
    CREATE ROLE ${PG_USER} LOGIN PASSWORD '${PG_PASSWORD}';
  ELSE
    ALTER ROLE ${PG_USER} WITH LOGIN PASSWORD '${PG_PASSWORD}';
  END IF;
END
\$\$;"

echo "==> Ensuring database '$PG_DB' exists"
if ! sudo -u postgres psql -tAc "SELECT 1 FROM pg_database WHERE datname = '${PG_DB}'" | grep -q 1; then
  sudo -u postgres createdb -O "$PG_USER" "$PG_DB"
fi
sudo -u postgres psql -v ON_ERROR_STOP=1 -q -c "ALTER DATABASE ${PG_DB} OWNER TO ${PG_USER};"

# If the database was created/restored by another role, take ownership of its
# objects so the app role can ALTER tables and write data. Non-destructive.
echo "==> Reassigning existing object ownership to '$PG_USER' (if needed)"
# Feed the SQL through stdin: the root shell opens the file, so the postgres
# user never needs traverse permission on $ROOT (e.g. /opt/mediahub is 0750).
sudo -u postgres psql -d "$PG_DB" -v ON_ERROR_STOP=1 -v owner="$PG_USER" -q \
  -f - < "$ROOT/scripts/fix-db-ownership.sql"

echo "==> Applying schema"
PGPASSWORD="$PG_PASSWORD" psql \
  -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" \
  -v ON_ERROR_STOP=1 -f "$ROOT/scripts/schema.sql"

echo "==> Tables now present:"
PGPASSWORD="$PG_PASSWORD" psql \
  -h "$PG_HOST" -p "$PG_PORT" -U "$PG_USER" -d "$PG_DB" -tAc \
  "SELECT tablename FROM pg_tables WHERE schemaname='public' ORDER BY tablename;"

echo "==> Done. Verify from the app user with:  npm run db:verify"
