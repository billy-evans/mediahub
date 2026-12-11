#!/usr/bin/env bash
# Rotate the PostgreSQL `postgres` superuser password.
#
# The MediaHub app does NOT use this role (it connects as `mediahub`), so this
# is a hardening step and does not require touching .env.
#
# Run with sudo:
#   sudo bash scripts/rotate-pg-password.sh
set -euo pipefail

if [[ "${EUID}" -ne 0 ]]; then
  echo "ERROR: run with sudo: sudo bash $0" >&2
  exit 1
fi

NEW_PASS="$(openssl rand -base64 48 | tr -dc 'A-Za-z0-9' | cut -c1-40)"

echo "==> Rotating the postgres superuser password"
sudo -u postgres psql -v ON_ERROR_STOP=1 -q \
  -c "ALTER ROLE postgres WITH PASSWORD '${NEW_PASS}';"

OUT="/root/.postgres-superuser-password"
umask 077
printf 'postgres superuser password: %s\n' "$NEW_PASS" > "$OUT"
chmod 600 "$OUT"

echo "==> Done."
echo "    The new password is stored in $OUT (mode 600, root only)."
echo "    The MediaHub app is unaffected (it uses the mediahub role)."
