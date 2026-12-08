#!/usr/bin/env bash
# Prints a BCrypt (cost 12) hash for ADMIN_PASSWORD_HASH. The password never leaves your machine.
# Usage: scripts/hash-password.sh            (asks for the password, hidden)
#        scripts/hash-password.sh 'password'
set -euo pipefail
if [ $# -ge 1 ]; then
  pw="$1"
else
  read -r -s -p "Password (8+ characters): " pw
  echo >&2
fi
if [ "${#pw}" -lt 8 ]; then
  echo "Use at least 8 characters." >&2
  exit 1
fi
# htpasswd prints "user:$2y$12$..."; the app accepts $2y$ as well as $2a$.
htpasswd -bnBC 12 "" "$pw" | tr -d ':\n'
echo
