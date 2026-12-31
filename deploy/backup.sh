#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
COMPOSE_FILE="$ROOT/deploy/docker-compose.yml"
BACKUP_DIR="$ROOT/deploy/backups"
STAMP="$(date +%Y%m%d-%H%M%S)"
ARCHIVE="$BACKUP_DIR/spm-backup-$STAMP.tgz"

mkdir -p "$BACKUP_DIR" "$ROOT/data" "$ROOT/uploads"

restart_backend() {
  docker compose -f "$COMPOSE_FILE" start backend >/dev/null 2>&1 || true
}
trap restart_backend EXIT

# H2 is an embedded single-writer file database. Stop writes before copying the data directory.
docker compose -f "$COMPOSE_FILE" stop backend >/dev/null 2>&1 || true
tar -czf "$ARCHIVE" -C "$ROOT" data uploads
docker compose -f "$COMPOSE_FILE" start backend

# Keep the latest 14 daily archives.
find "$BACKUP_DIR" -maxdepth 1 -type f -name 'spm-backup-*.tgz' -mtime +13 -delete
printf 'Backup created: %s\n' "$ARCHIVE"
