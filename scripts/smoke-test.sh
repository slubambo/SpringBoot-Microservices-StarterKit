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

# Reads the access token out of BODY
token() { printf '%s' "$BODY" | sed -E 's/.*"accessToken":"([^"]+)".*/\1/'; }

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
check "a wrong password is refused" 401 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
  -d "{\"usernameOrEmail\":\"$NAME\",\"password\":\"not-the-password\"}"
check "the new user can sign in" 200 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
  -d "{\"usernameOrEmail\":\"$NAME\",\"password\":\"smoke-test-1\"}"
TOKEN="$(token)"

check "a request without a token is refused" 401 "$GATEWAY/user/me"
check "a made-up token is refused" 401 "$GATEWAY/user/me" -H "Authorization: Bearer nonsense"
check "the user sees their own details" 200 "$GATEWAY/user/me" -H "Authorization: Bearer $TOKEN"

# SERVICE_PATHS can list more services made with new-service.sh, for example "template orders"
for path in ${SERVICE_PATHS:-template}; do
  check "$path: the user can create a note" 201 -X POST "$GATEWAY/$path/notes" -H "$JSON" \
    -H "Authorization: Bearer $TOKEN" -d '{"title":"Smoke test","body":"It works"}'
  id="$(printf '%s' "$BODY" | sed -E 's/.*"id":([0-9]+).*/\1/')"
  check "$path: the user can read it" 200 "$GATEWAY/$path/notes/$id" -H "Authorization: Bearer $TOKEN"
  case "$BODY" in
    *'"authorName":"Smoke Test"'*) echo "ok    $path: it asks the user service for the author's name" ;;
    *) echo "FAIL  $path: the author's name is missing: $BODY"; exit 1 ;;
  esac
  check "$path: a note needs a title" 400 -X POST "$GATEWAY/$path/notes" -H "$JSON" \
    -H "Authorization: Bearer $TOKEN" -d '{"title":"","body":""}'
  check "$path: its API is documented" 200 "$GATEWAY/docs/$path-service"
done
check "the API docs page opens" 200 -L "$GATEWAY/swagger-ui.html"

check "a normal user cannot list users" 403 "$GATEWAY/user" -H "Authorization: Bearer $TOKEN"

if [ -n "${ADMIN_USERNAME:-}" ] && [ -n "${ADMIN_PASSWORD:-}" ]; then
  check "the first admin can sign in" 200 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
    -d "{\"usernameOrEmail\":\"$ADMIN_USERNAME\",\"password\":\"$ADMIN_PASSWORD\"}"
  check "an admin can list users" 200 "$GATEWAY/user" -H "Authorization: Bearer $(token)"
fi

echo "All checks passed."
