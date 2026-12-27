#!/usr/bin/env bash
# Checks a running stack the way a new user would, through the gateway.
#   docker compose up -d --build --wait && ./scripts/smoke-test.sh
set -euo pipefail

GATEWAY="${GATEWAY_URL:-http://localhost:${API_GATEWAY_PORT:-18765}}"
JSON="Content-Type: application/json"
NAME="smoke$(date +%s | tail -c 8)"
BODY=""

# check <what> <expected status> <curl arguments...>, leaves the response in BODY
check() {
  local what="$1" expected="$2" response status
  shift 2
  response="$(curl -sS -m 15 -w '\n%{http_code}' "$@" || true)"
  status="${response##*$'\n'}"
  BODY="${response%$'\n'*}"
  if [ "$status" != "$expected" ]; then
    printf 'FAIL  %s: expected %s, got %s\n%s\n' "$what" "$expected" "$status" "$BODY"
    exit 1
  fi
  printf 'ok    %s\n' "$what"
}

# The gateway needs a few seconds to learn about services that have just started
for _ in $(seq 1 30); do
  status="$(curl -s -m 5 -o /dev/null -w '%{http_code}' -X POST -H "$JSON" -d '{}' "$GATEWAY/auth/sign-in" || true)"
  [ "$status" = 400 ] && break
  sleep 1
done

check "gateway is healthy" 200 "$GATEWAY/actuator/health"
check "sign-up rejects invalid input" 400 -X POST "$GATEWAY/auth/sign-up" -H "$JSON" -d '{"username":"x"}'
check "sign-up creates an account" 201 -X POST "$GATEWAY/auth/sign-up" -H "$JSON" \
  -d "{\"name\":\"Smoke Test\",\"username\":\"$NAME\",\"email\":\"$NAME@example.com\",\"password\":\"smoke-test-1\"}"
check "the new user can sign in" 200 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
  -d "{\"usernameOrEmail\":\"$NAME\",\"password\":\"smoke-test-1\"}"

echo "All checks passed."
