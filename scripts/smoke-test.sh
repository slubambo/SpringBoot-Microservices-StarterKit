#!/usr/bin/env bash
# Checks a running stack the way a new user would, through the gateway.
#   docker compose up -d --build --wait && ./scripts/smoke-test.sh
set -euo pipefail

# Use the settings in .env, unless they are already set. Docker Compose does the same.
ENV_FILE="$(dirname "$0")/../.env"
if [ -f "$ENV_FILE" ]; then
  while IFS='=' read -r name value || [ -n "$name" ]; do
    if [[ "$name" =~ ^[A-Z_]+$ ]] && [ -z "${!name+set}" ]; then
      value="${value%$'\r'}"
      export "$name=$value"
    fi
  done < "$ENV_FILE"
fi

GATEWAY="${GATEWAY_URL:-http://localhost:${API_GATEWAY_PORT:-18765}}"
JSON="Content-Type: application/json"
NAME="smoke$(date +%s | tail -c 8)"
BODY=""
# Emails can only be read here when they go to the test mailbox
MAILBOX=""
[ "${MAIL_HOST:-mail}" != mail ] || MAILBOX="http://localhost:${MAILBOX_PORT:-18025}"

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

# read_link <page>: finds the newest email with a link to that page, and leaves its token in LINK_TOKEN
read_link() {
  local text
  for _ in $(seq 1 15); do
    text="$(curl -s -m 5 -G "$MAILBOX/view/latest.txt" --data-urlencode "query=to:$NAME@example.com \"/$1#token\"" || true)"
    LINK_TOKEN="$(printf '%s' "$text" | sed -nE "s|.*/$1#token=([A-Za-z0-9_-]+).*|\1|p")"
    [ -z "$LINK_TOKEN" ] || return 0
    sleep 1
  done
  echo "FAIL  there is no email with a link to /$1"
  exit 1
}

# The gateway needs a few seconds to learn about services that have just started
for _ in $(seq 1 30); do
  status="$(curl -s -m 5 -o /dev/null -w '%{http_code}' "$GATEWAY/.well-known/jwks.json" || true)"
  [ "$status" = 200 ] && break
  sleep 1
done

check "gateway is healthy" 200 "$GATEWAY/actuator/health"
if [ "${NAMING_SERVER_PORT:-18761}" != none ]; then # There is none in Kubernetes
  check "the naming server needs a password" 401 "http://localhost:${NAMING_SERVER_PORT:-18761}/eureka/apps"
fi
check "sign-up rejects invalid input" 400 -X POST "$GATEWAY/auth/sign-up" -H "$JSON" -d '{"username":"x"}'
check "sign-up creates an account" 201 -X POST "$GATEWAY/auth/sign-up" -H "$JSON" \
  -d "{\"name\":\"Smoke Test\",\"username\":\"$NAME\",\"email\":\"$NAME@example.com\",\"password\":\"smoke-test-1\"}"
if [ -n "$MAILBOX" ]; then
  read_link confirm-email
  check "the link in the email confirms the address" 204 -X POST "$GATEWAY/auth/confirm-email" -H "$JSON" \
    -d "{\"token\":\"$LINK_TOKEN\"}"
fi
check "a wrong password is refused" 401 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
  -d "{\"usernameOrEmail\":\"$NAME\",\"password\":\"not-the-password\"}"
check "the new user can sign in" 200 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
  -d "{\"usernameOrEmail\":\"$NAME\",\"password\":\"smoke-test-1\"}"
TOKEN="$(token)"

check "a request without a token is refused" 401 "$GATEWAY/user/me"
check "a made-up token is refused" 401 "$GATEWAY/user/me" -H "Authorization: Bearer nonsense"
check "the user sees their own details" 200 "$GATEWAY/user/me" -H "Authorization: Bearer $TOKEN"

check "the user's token only works at the gateway" 401 "http://localhost:${USER_SERVICE_PORT:-18000}/user/me" \
  -H "Authorization: Bearer $TOKEN"

# SERVICE_PATHS can list more services made with new-service.sh, for example "template orders"
for path in ${SERVICE_PATHS:-template}; do
  check "$path: the user can create a note" 201 -X POST "$GATEWAY/$path/notes" -H "$JSON" \
    -H "Authorization: Bearer $TOKEN" -d '{"title":"Smoke test","body":"It works"}'
  id="$(printf '%s' "$BODY" | sed -E 's/.*"id":([0-9]+).*/\1/')"
  check "$path: the user can read it" 200 "$GATEWAY/$path/notes/$id" -H "Authorization: Bearer $TOKEN"
  # Services that have just started need a few seconds to find each other
  for _ in $(seq 1 15); do
    case "$BODY" in *'"authorName":"Smoke Test"'*) break ;; esac
    sleep 1
    BODY="$(curl -s -m 5 "$GATEWAY/$path/notes/$id" -H "Authorization: Bearer $TOKEN" || true)"
  done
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

# The optional parts are checked when COMPOSE_PROFILES lists them, as it does for Docker Compose
case ",${COMPOSE_PROFILES:-}," in *,events,*)
  for path in ${SERVICE_PATHS:-template}; do
    for _ in $(seq 1 20); do
      BODY="$(curl -s -m 5 "$GATEWAY/$path/notes" -H "Authorization: Bearer $TOKEN" || true)"
      case "$BODY" in *'"title":"Welcome"'*) break ;; esac
      sleep 1
    done
    case "$BODY" in
      *'"title":"Welcome"'*) echo "ok    $path: it heard about the new user, and wrote a welcome note" ;;
      *) echo "FAIL  $path: there is no welcome note: $BODY"; exit 1 ;;
    esac
  done
esac

case ",${COMPOSE_PROFILES:-}," in *,config-server,*)
  check "the config server needs a password" 401 "http://localhost:${CONFIG_SERVER_PORT:-18888}/template-service/default"
  # settings/application.yml limits the size of a page to 100
  check "a service asks the config server for its settings" 200 "$GATEWAY/template/notes?size=1000" \
    -H "Authorization: Bearer $TOKEN"
  case "$BODY" in *'"size":100,'*) ;; *) echo "FAIL  the page size is not limited: $BODY"; exit 1 ;; esac
esac

check "the user can sign out" 204 -X POST "$GATEWAY/auth/sign-out" -H "Authorization: Bearer $TOKEN"
check "their token no longer works" 401 "$GATEWAY/user/me" -H "Authorization: Bearer $TOKEN"

if [ -n "$MAILBOX" ]; then
  check "a user can ask for a new password" 202 -X POST "$GATEWAY/auth/forgot-password" -H "$JSON" \
    -d "{\"email\":\"$NAME@example.com\"}"
  read_link reset-password
  check "the link in the email sets it" 204 -X POST "$GATEWAY/auth/reset-password" -H "$JSON" \
    -d "{\"token\":\"$LINK_TOKEN\",\"newPassword\":\"smoke-test-2\"}"
  check "the user can sign in with it" 200 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
    -d "{\"usernameOrEmail\":\"$NAME\",\"password\":\"smoke-test-2\"}"
fi

if [ -n "${ADMIN_USERNAME:-}" ] && [ -n "${ADMIN_PASSWORD:-}" ]; then
  check "the first admin can sign in" 200 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
    -d "{\"usernameOrEmail\":\"$ADMIN_USERNAME\",\"password\":\"$ADMIN_PASSWORD\"}"
  check "an admin can list users" 200 "$GATEWAY/user" -H "Authorization: Bearer $(token)"
fi

case ",${COMPOSE_PROFILES:-}," in *,observability,*)
  GRAFANA="http://localhost:${GRAFANA_PORT:-13000}/api/datasources/proxy/uid"
  QUERY='{resource.service.name="api-gateway"} && {resource.service.name="template-service"} && {resource.service.name="user-service"}'
  for _ in $(seq 1 30); do
    BODY="$(curl -s -m 5 -G "$GRAFANA/tempo/api/search" --data-urlencode "q=$QUERY" || true)"
    case "$BODY" in *'"traceID"'*) break ;; esac
    sleep 1
  done
  case "$BODY" in
    *'"traceID"'*) echo "ok    one trace follows a request through the gateway and both services" ;;
    *) echo "FAIL  no trace covers the gateway and both services: $BODY"; exit 1 ;;
  esac
  for service in api-gateway user-service template-service; do
    check "$service: its logs arrive" 200 -G "$GRAFANA/loki/loki/api/v1/query_range" \
      --data-urlencode "query={service_name=\"$service\"}" --data-urlencode limit=1
    case "$BODY" in *'"service_name"'*) ;; *) echo "FAIL  $service: no log lines"; exit 1 ;; esac
  done
esac

case ",${COMPOSE_PROFILES:-}," in *,rate-limit,*)
  for _ in $(seq 1 "$((${SIGN_IN_ATTEMPTS_PER_MINUTE:-10} + 1))"); do
    curl -s -o /dev/null -X POST "$GATEWAY/auth/sign-in" -H "$JSON" -d '{"usernameOrEmail":"x","password":"x"}'
  done
  check "too many sign-in attempts are stopped" 429 -X POST "$GATEWAY/auth/sign-in" -H "$JSON" \
    -d '{"usernameOrEmail":"x","password":"x"}'
esac

echo "All checks passed."
