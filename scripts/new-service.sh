#!/usr/bin/env bash
# Creates a new service from template-service and connects it to everything:
# the Maven build, the gateway, the API docs, Docker Compose, Kubernetes, the database and the
# token exchange.
#
#   ./scripts/new-service.sh orders 8200
#
# This creates orders-service on port 8200, with its API at /orders on the gateway.
set -euo pipefail
cd "$(dirname "$0")/.."

fail() { echo "$1" >&2; exit 1; }

BASE="${1:-}"
PORT="${2:-}"
BASE="${BASE%-service}"
[[ "$BASE" =~ ^[a-z][a-z0-9]*(-[a-z0-9]+)*$ && "$PORT" =~ ^[0-9]{4}$ ]] ||
  fail "Usage: $0 <name> <port>, for example: $0 orders 8200
The name uses lower-case letters, digits and dashes. The port has four digits."

# order-items -> order-items-service, order_items_service, orderitemsservice, ORDER_ITEMS_SERVICE, OrderItems
SERVICE="$BASE-service"
SNAKE="$(printf '%s' "$SERVICE" | tr - _)"
PACKAGE="$(printf '%s' "$SERVICE" | tr -d -)"
UPPER="$(printf '%s' "$SNAKE" | tr '[:lower:]' '[:upper:]')"
PASCAL="$(printf '%s' "$BASE" | awk -F- '{ for (i = 1; i <= NF; i++) printf "%s%s", toupper(substr($i, 1, 1)), substr($i, 2) }')"

[ ! -e "$SERVICE" ] || fail "$SERVICE already exists."
! grep -Eq "Path=/$BASE/|:-1?$PORT\}" api-gateway/src/main/resources/application.yml docker-compose.yml ||
  fail "The path /$BASE or the port $PORT is already used by another service."

rename() {
  sed -e "s/template-service/$SERVICE/g" -e "s/template_service/$SNAKE/g" -e "s/templateservice/$PACKAGE/g" \
    -e "s/TEMPLATE_SERVICE/$UPPER/g" -e "s/TemplateService/${PASCAL}Service/g" \
    -e "s#/template/#/$BASE/#g" -e "s/8100/$PORT/g" \
    -e "s/Starting point for a new service/$PASCAL/g"
}

# Rewrites a file through a command, keeping its permissions
rewrite() {
  local file="$1" content
  shift
  content="$("$@" < "$file")"
  printf '%s\n' "$content" > "$file"
}

# Repeats each block or line about template-service, renamed for the new service.
# A block is a line that names the service plus the lines indented under it.
repeat_for_new_service() {
  local line indent block="" depth=0
  while IFS= read -r line || [ -n "$line" ]; do
    indent="${line%%[! ]*}"
    if [ -n "$block" ]; then
      if [ -n "$line" ] && [ "${#indent}" -gt "$depth" ]; then
        printf '%s\n' "$line"
        block+="$line"$'\n'
        continue
      fi
      # Services in Docker Compose are separated by an empty line
      [ "$depth" -ne 2 ] || printf '\n'
      printf '%s' "$block" | rename
      block=""
    fi
    printf '%s\n' "$line"
    if [[ "$line" =~ ^\ *(-\ (id|name):\ (docs-)?)?template-service:?$ ||
      "$line" =~ ^\ *-\ name:\ TEMPLATE_SERVICE_(DB_PASSWORD|SECRET)$ ]]; then
      depth="${#indent}"
      block="$line"$'\n'
    elif [[ "$line" =~ \<module\>template-service|^\ *-\ k8s/template-service|^\ *TEMPLATE_SERVICE_(PORT|DB_PASSWORD|SECRET)[=:] ]]; then
      printf '%s\n' "$line" | rename
    fi
  done
  [ -z "$block" ] || printf '%s' "$block" | rename
}

# 1. Copy the template, renaming folders, files and their contents
while IFS= read -r file; do
  target="$(printf '%s' "$file" | rename)"
  mkdir -p "$(dirname "$target")"
  rename < "$file" > "$target"
done < <(find template-service/pom.xml template-service/src k8s/template-service.yaml -type f -not -name '.*' 2>/dev/null)

# 2. Connect it
for file in pom.xml docker-compose.yml .env.example {api-gateway,user-service}/src/main/resources/application.yml; do
  rewrite "$file" repeat_for_new_service
done
rewrite docker-compose.yml sed -E "s/^( +SERVICE_DATABASES: .*)$/\1 $SNAKE/"

if [ -d k8s ]; then
  for file in kustomization.yaml k8s/{settings.yml,postgres.yaml,user-service.yaml}; do
    rewrite "$file" repeat_for_new_service
  done
  rewrite k8s/postgres.yaml sed -E "s/^( +value: user_service .*)$/\1 $SNAKE/"
fi

cat <<EOF
Created $SERVICE. Its API is at /$BASE on the gateway.

Next:
  1. Turn the example in $SERVICE/src/main/java/com/microservices/$PACKAGE/note into your own feature,
     and its table in $SERVICE/src/main/resources/db/migration.
  2. Run its tests:        ./mvnw -pl $SERVICE -am verify
  3. Start everything:     docker compose up -d --build --wait

If you have started the stack before, its database already exists. Add one for this service first:
  docker compose up -d --wait postgres
  docker compose exec postgres /docker-entrypoint-initdb.d/create-databases.sh $SNAKE
EOF
