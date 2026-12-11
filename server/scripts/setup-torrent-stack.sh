#!/usr/bin/env bash
# Start the optional qBittorrent + Prowlarr stack and wire the generated
# credentials into .env.
#
# Prerequisite: the current user must be able to talk to Docker, e.g.
#   sudo usermod -aG docker "$USER"
# then re-login, or run this through `sg docker`:
#   sg docker -c "bash scripts/setup-torrent-stack.sh"
#
# The MediaHub app itself only needs the resulting HTTP URLs in .env; it does
# not need Docker access.
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
ENV_FILE="$ROOT/.env"

if [[ ! -f "$ENV_FILE" ]]; then
  echo "ERROR: $ENV_FILE not found." >&2
  exit 1
fi

if ! docker info >/dev/null 2>&1; then
  echo "ERROR: Docker is not accessible to $(id -un)." >&2
  echo "Run: sudo usermod -aG docker $(id -un)" >&2
  echo "Then re-login, or: sg docker -c \"bash $0\"" >&2
  exit 1
fi

mkdir -p docker/qbittorrent/config docker/prowlarr/config
# Containers run as uid/gid 1000; keep the bind mounts writable even if this
# script is invoked through sudo.
if [[ "${EUID}" -eq 0 ]]; then
  chown -R 1000:1000 docker 2>/dev/null || true
fi

echo "==> Starting containers"
docker compose up -d

echo "==> Waiting for Prowlarr API key"
PROWLARR_KEY=""
CFG="$ROOT/docker/prowlarr/config/config.xml"
for _ in $(seq 1 90); do
  if [[ -f "$CFG" ]]; then
    PROWLARR_KEY="$(sed -n 's:.*<ApiKey>\([^<]*\)</ApiKey>.*:\1:p' "$CFG" | head -n1)"
    [[ -n "$PROWLARR_KEY" ]] && break
  fi
  sleep 2
done
if [[ -z "$PROWLARR_KEY" ]]; then
  echo "ERROR: could not read the Prowlarr API key from $CFG" >&2
  echo "Check: docker logs mediahub-prowlarr" >&2
  exit 1
fi

QBIT="http://127.0.0.1:8080"
echo "==> Waiting for qBittorrent WebUI"
for _ in $(seq 1 60); do
  curl -sf -o /dev/null "$QBIT" && break
  sleep 2
done

echo "==> Resolving qBittorrent admin password"
# linuxserver.io generates a random WebUI password on first boot and prints it
# once to the container log. Reuse it instead of guessing.
QBIT_PASS=""
for _ in $(seq 1 30); do
  LOG="$(docker logs mediahub-qbittorrent 2>&1 || true)"
  QBIT_PASS="$(printf '%s\n' "$LOG" \
    | grep -iE 'administrator password|temporary password' \
    | tail -n1 \
    | sed -E 's/.*: *//' \
    | tr -d '\r' \
    | awk '{print $1}')"
  [[ -n "$QBIT_PASS" ]] && break
  sleep 2
done
if [[ -z "$QBIT_PASS" ]]; then
  echo "ERROR: could not find the generated qBittorrent password in the logs." >&2
  echo "Inspect: docker logs mediahub-qbittorrent" >&2
  exit 1
fi

# Verify the credentials actually work before writing them to .env.
COOKIE="$(mktemp)"
trap 'rm -f "$COOKIE"' EXIT
LOGIN="$(curl -s -c "$COOKIE" \
  --data-urlencode 'username=admin' \
  --data-urlencode "password=$QBIT_PASS" \
  "$QBIT/api/v2/auth/login" || true)"
if [[ "$LOGIN" != "Ok." ]]; then
  echo "WARN: qBittorrent login check returned '$LOGIN' (expected 'Ok.')." >&2
  echo "      Writing the password from the log anyway; check the WebUI if dispatch fails." >&2
fi

echo "==> Writing integration settings to .env (values masked)"
node - "$ENV_FILE" "$QBIT_PASS" "$PROWLARR_KEY" <<'NODE'
const fs = require('fs');
const [file, qbitPass, prowlarrKey] = process.argv.slice(2);
let text = fs.readFileSync(file, 'utf8');

const quote = (v) => `"${String(v).replace(/\\/g, '\\\\').replace(/"/g, '\\"')}"`;
const set = (key, value) => {
  const line = `${key}=${quote(value)}`;
  const re = new RegExp(`^${key}=.*$`, 'm');
  text = re.test(text) ? text.replace(re, line) : `${text.replace(/\s*$/, '')}\n${line}\n`;
};

set('QBIT_URL', 'http://127.0.0.1:8080');
set('QBIT_USER', 'admin');
set('QBIT_PASS', qbitPass);
set('PROWLARR_URL', 'http://127.0.0.1:9696');
set('PROWLARR_API_KEY', prowlarrKey);

fs.writeFileSync(file, text, { mode: 0o600 });
fs.chmodSync(file, 0o600);
NODE

if [[ "${EUID}" -eq 0 ]]; then
  chown 1000:1000 "$ENV_FILE" 2>/dev/null || true
fi

echo "    QBIT_URL=http://127.0.0.1:8080"
echo "    QBIT_USER=admin"
echo "    QBIT_PASS=<set, ${#QBIT_PASS} chars>"
echo "    PROWLARR_URL=http://127.0.0.1:9696"
echo "    PROWLARR_API_KEY=<set, ${#PROWLARR_KEY} chars>"
echo
echo "==> Done. Restart MediaHub to pick up the new settings:"
echo "    sudo systemctl restart mediahub"
echo
echo "Next: open Prowlarr at http://localhost:9696 and add indexers."
echo "      MediaHub will not find live sources until at least one indexer is configured."
