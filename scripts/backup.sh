#!/usr/bin/env bash
# Nightly database backup for a Linux server (cron: 0 2 * * * /opt/pos/scripts/backup.sh).
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
out="$root/backups"; mkdir -p "$out"
file="$out/pos_$(date +%Y-%m-%d_%H%M).dump"
cd "$root"
docker compose exec -T postgres pg_dump -U pos -d pos -Fc > "$file"
[ "$(stat -c%s "$file")" -gt 1024 ] || { echo "Backup too small - dump failed" >&2; exit 1; }
find "$out" -name 'pos_*.dump' -mtime +30 -delete
remote="$(grep -E '^BACKUP_RCLONE_REMOTE=' .env | cut -d= -f2- || true)"
[ -n "$remote" ] && rclone copy "$file" "$remote"
echo "Backup written: $file"
