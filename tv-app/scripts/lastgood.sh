#!/usr/bin/env bash
# Mark the current state as the last known-good point so any later change can be
# undone in one command. Safe to run any time.
set -euo pipefail
git tag -f lastgood HEAD >/dev/null
echo "lastgood -> $(git rev-parse --short HEAD)  ($(git log -1 --pretty=%s))"
echo "Undo everything since: git reset --hard lastgood"
