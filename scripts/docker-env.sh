#!/usr/bin/env bash
# Creates .env for docker compose: random database and JWT secrets, and the admin password hashed.
# Usage: scripts/docker-env.sh [admin-username]   (asks for the admin password, hidden)
set -euo pipefail
cd "$(dirname "$0")/.."
if [ -e .env ]; then
  echo ".env already exists. Delete it first if you want a new one." >&2
  exit 1
fi
user="${1:-admin}"
hash="$(scripts/hash-password.sh)"
rand() { openssl rand -base64 48 | tr -d '/+=\n' | cut -c1-"$1"; }
cat > .env <<ENV
DB_PASSWORD=$(rand 24)
DB_ROOT_PASSWORD=$(rand 24)
JWT_SECRET=$(rand 48)
ADMIN_USERNAME=$user
ADMIN_PASSWORD_HASH='$hash'
ENV
chmod 600 .env
echo "Wrote .env (admin user: $user). Next: docker compose up --build"
