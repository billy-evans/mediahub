#!/usr/bin/env bash
# Install the daily MediaHub backup timer and run one backup immediately.
# Run once:   sudo bash scripts/install-backup.sh
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

if [[ "${EUID}" -ne 0 ]]; then
  echo "ERROR: run this with sudo:  sudo bash scripts/install-backup.sh" >&2
  exit 1
fi

if [[ ! -x "$ROOT/scripts/backup-db.sh" ]]; then
  echo "ERROR: $ROOT/scripts/backup-db.sh is missing or not executable." >&2
  exit 1
fi

echo "==> Writing mediahub-backup.service"
cat > /etc/systemd/system/mediahub-backup.service <<EOF
[Unit]
Description=MediaHub PostgreSQL backup
After=postgresql.service
Wants=postgresql.service

[Service]
Type=oneshot
User=${MEDIAHUB_USER:-mediahub}
WorkingDirectory=$ROOT
ExecStart=$ROOT/scripts/backup-db.sh
EOF

echo "==> Writing mediahub-backup.timer"
cat > /etc/systemd/system/mediahub-backup.timer <<EOF
[Unit]
Description=Daily MediaHub PostgreSQL backup

[Timer]
OnCalendar=*-*-* 03:30:00
Persistent=true
RandomizedDelaySec=300

[Install]
WantedBy=timers.target
EOF

echo "==> Enabling timer"
systemctl daemon-reload
systemctl enable --now mediahub-backup.timer

echo "==> Running one backup now (this can take a minute for ~2.4 GB)"
systemctl start mediahub-backup.service
systemctl --no-pager --full status mediahub-backup.service || true

echo
echo "==> Timer schedule"
systemctl list-timers mediahub-backup.timer --no-pager || true

echo
echo "==> Backups on disk"
ls -lh "$ROOT/backups"/hubdb-*.dump 2>/dev/null | tail -n 10 || echo "(none yet)"
