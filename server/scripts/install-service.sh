#!/usr/bin/env bash
# Install/refresh the MediaHub systemd unit and restart the service.
# Run once (or after editing the unit):   sudo bash scripts/install-service.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
UNIT=/etc/systemd/system/mediahub.service

if [[ "${EUID}" -ne 0 ]]; then
  echo "ERROR: run this with sudo:  sudo bash scripts/install-service.sh" >&2
  exit 1
fi

if [[ ! -f "$ROOT/.env" ]]; then
  echo "ERROR: $ROOT/.env not found. Create it from .env.example first." >&2
  exit 1
fi

echo "==> Writing $UNIT"
cat > "$UNIT" <<EOF
[Unit]
Description=MediaHub Streaming Server
After=network.target postgresql.service
Wants=postgresql.service

[Service]
Type=simple
User=${MEDIAHUB_USER:-mediahub}
WorkingDirectory=$ROOT
# Node reads the project .env (mode 600, owned by the service user). The service runs as
# the service user, so it can read it. This is what supplies PG_USER=mediahub etc.
ExecStart=/usr/bin/node --env-file-if-exists=$ROOT/.env $ROOT/server.js
Restart=always
RestartSec=5
Environment=NODE_ENV=production
StandardOutput=journal
StandardError=journal

[Install]
WantedBy=multi-user.target
EOF

echo "==> Reloading systemd"
systemctl daemon-reload
systemctl enable mediahub.service >/dev/null

echo "==> Restarting mediahub"
systemctl restart mediahub.service

echo "==> Waiting for startup"
for i in $(seq 1 20); do
  if curl -sf -o /dev/null http://127.0.0.1:3000/ 2>/dev/null; then
    echo "==> Service is answering on :3000"
    break
  fi
  sleep 0.5
done

systemctl --no-pager --full status mediahub.service || true
echo
echo "==> Last 20 journal lines"
journalctl -u mediahub.service -n 20 --no-pager || true
