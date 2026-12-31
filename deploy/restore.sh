#!/usr/bin/env bash
set -euo pipefail

if [[ "${CONFIRM_RESTORE:-NO}" != "YES" ]]; then
  echo "Refusing to restore without CONFIRM_RESTORE=YES" >&2
  exit 1
fi
if [[ $# -ne 1 || ! -f "$1" ]]; then
  echo "Usage: CONFIRM_RESTORE=YES $0 /path/to/spm-backup-YYYYMMDD-HHMMSS.tgz" >&2
  exit 1
fi

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="$ROOT/deploy/docker-compose.yml"
ARCHIVE="$(cd "$(dirname "$1")" && pwd)/$(basename "$1")"
tar -tzf "$ARCHIVE" >/dev/null

docker compose -f "$COMPOSE_FILE" stop backend >/dev/null 2>&1 || true
rm -rf "$ROOT/data" "$ROOT/uploads"
tar -xzf "$ARCHIVE" -C "$ROOT"
docker compose -f "$COMPOSE_FILE" start backend
printf 'Restore completed from: %s\n' "$ARCHIVE"
