#!/usr/bin/env bash
set -Eeuo pipefail
umask 077

readonly PROJECT_DIRECTORY="$(cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.." && pwd)"
readonly BACKUP_DIRECTORY="${BACKUP_DIRECTORY:-/home/ubuntu/pulse-chat-backups}"
readonly BACKUP_OWNER="${BACKUP_OWNER:-ubuntu:ubuntu}"
readonly RETENTION_MINUTES=10080
readonly BACKUP_PREFIX="lightsail-auto-"
readonly DATABASE_NAME="pulse_chat_staging"
readonly DATABASE_ADMIN="postgres"
readonly MINIMUM_FREE_KIB=1048576
readonly COMPOSE=(docker compose --env-file .env.staging -f compose.staging.yaml -f compose.server.yaml)

if [[ ! -d "$BACKUP_DIRECTORY" || -L "$BACKUP_DIRECTORY" ]]; then
    printf 'Backup directory must already exist and must not be a symlink.\n' >&2
    exit 1
fi

cd -- "$PROJECT_DIRECTORY"
exec 9>"$BACKUP_DIRECTORY/.auto-backup.lock"
if ! flock --nonblock 9; then
    printf 'Another database backup is already running.\n' >&2
    exit 1
fi

available_kib="$(df -Pk "$BACKUP_DIRECTORY" | awk 'NR == 2 {print $4}')"
if [[ ! "$available_kib" =~ ^[0-9]+$ ]] || (( available_kib < MINIMUM_FREE_KIB )); then
    printf 'Backup aborted: less than 1 GiB available or disk space could not be checked.\n' >&2
    exit 1
fi

readonly BACKUP_FILE="$BACKUP_DIRECTORY/${BACKUP_PREFIX}$(date -u +%Y%m%dT%H%M%SZ).dump"
if [[ -e "$BACKUP_FILE" ]]; then
    printf 'Backup filename already exists; refusing to overwrite it.\n' >&2
    exit 1
fi

temporary_file="$(mktemp "$BACKUP_DIRECTORY/.lightsail-backup.XXXXXX.partial")"
trap 'if [[ -n "$temporary_file" ]]; then rm -f -- "$temporary_file"; fi' EXIT

"${COMPOSE[@]}" exec -T db pg_dump -U "$DATABASE_ADMIN" -d "$DATABASE_NAME" -Fc > "$temporary_file"
if [[ ! -s "$temporary_file" ]]; then
    printf 'Backup archive is empty.\n' >&2
    exit 1
fi

# Read the complete archive without executing its SQL against a database.
"${COMPOSE[@]}" exec -T db pg_restore --file=/dev/null < "$temporary_file"
chown "$BACKUP_OWNER" "$temporary_file"
chmod 600 "$temporary_file"
mv -- "$temporary_file" "$BACKUP_FILE"
temporary_file=""
printf 'Database backup verified: %s\n' "$BACKUP_FILE"

# Prune only this job's old archives, and only after a verified new backup.
find "$BACKUP_DIRECTORY" -maxdepth 1 -type f \
    -name "${BACKUP_PREFIX}*.dump" \
    ! -name "$(basename -- "$BACKUP_FILE")" \
    -mmin "+$RETENTION_MINUTES" -print -delete
