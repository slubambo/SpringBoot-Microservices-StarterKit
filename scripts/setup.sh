#!/usr/bin/env bash
# Turns the starter kit into your own project: gives it your names, and leaves out the optional
# parts that you do not want. Run it once, at the start.
#
#   ./scripts/setup.sh com.example.shop shop
#   ./scripts/setup.sh com.example.shop shop --without events,kubernetes --docker-hub your-name
#
# The first name is your Java package, the second your project's name.
set -euo pipefail
cd "$(dirname "$0")/.."

PARTS="events config-server observability rate-limit kubernetes"
USAGE="Usage: $0 <java package> <project name> [--without <parts>] [--docker-hub <account>]
For example: $0 com.example.shop shop --without events,kubernetes

The parts are: ${PARTS// /, }. Separate them with commas.
You can also set the Docker Hub account later, in .env."

fail() { printf '%s\n' "$1" >&2; exit 1; }

[ $# -ge 2 ] || fail "$USAGE"
PACKAGE="$1"
NAME="$2"
shift 2
WITHOUT=""
# Images with this name are never looked for on the internet, where somebody else could offer them
ACCOUNT=localhost
while [ $# -gt 0 ]; do
  [ $# -ge 2 ] || fail "$USAGE"
  case "$1" in
    --without) WITHOUT="$2"; shift 2 ;;
    --docker-hub) ACCOUNT="$2"; shift 2 ;;
    *) fail "$USAGE" ;;
  esac
done

JAVA_WORDS=" abstract assert boolean break byte case catch char class const continue default do double else enum
 extends false final finally float for goto if implements import instanceof int interface long native new null
 package private protected public return short static strictfp super switch synchronized this throw throws
 transient true try void volatile while "
[[ "$PACKAGE" =~ ^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$ ]] ||
  fail "\"$PACKAGE\" cannot be a Java package. Use lower-case letters, digits and dots, for example com.example.shop"
for word in ${PACKAGE//./ }; do
  [[ "$JAVA_WORDS" != *[[:space:]]"$word"[[:space:]]* ]] ||
    fail "\"$PACKAGE\" cannot be a Java package, because \"$word\" has a meaning in Java."
done
[[ "$NAME" =~ ^[a-z][a-z0-9]*(-[a-z0-9]+)*$ && ${#NAME} -le 40 ]] ||
  fail "\"$NAME\" cannot be the project's name. Use lower-case letters, digits and dashes, for example online-shop"
[[ "$PACKAGE$NAME" != *template* ]] ||
  fail "The names cannot contain \"template\", because new-service.sh replaces that word."
[[ "$ACCOUNT" =~ ^[a-z0-9]+$ ]] || fail "\"$ACCOUNT\" cannot be a Docker Hub account."
for part in ${WITHOUT//,/ }; do
  [[ " $PARTS " = *" $part "* ]] || fail "There is no part \"$part\". The parts are: ${PARTS// /, }."
done
[ -z "$(git status --porcelain 2>/dev/null)" ] ||
  fail "You have changes that are not committed. Commit them first, so that you can see and undo what this script does."

without() { [[ ",$WITHOUT," = *",$1,"* ]]; }

# --- Ways to change a file. Each stops the script if there is nothing to change.

not_found() {
  fail "setup.sh does not fit this version of the kit: $1
Undo what it has done so far with: git restore . && git clean -fd"
}

# change <file> <command...>: rewrites a file through a command, keeping its permissions
change() {
  local file="$1" before after
  shift
  before="$(cat "$file"; echo x)"
  after="$("$@" < "$file"; echo x)"
  [ "$before" != "$after" ] || not_found "there is nothing to change in $file with: $*"
  printf '%s' "${after%x}" > "$file"
}

drop_files() { local file; for file; do [ -e "$file" ] || not_found "there is no $file"; rm -r "$file"; done; }

drop_lines() { change "$1" sed -E "/$2/d"; }

# Drops each line that matches, what is indented under it, and the comment above it
drop_block() {
  change "$1" awk -v start="$2" '
    function depth(line) { match(line, /^ */); return RLENGTH }
    dropping { if ($0 != "" && depth($0) > level) next; dropping = 0; if ($0 == "" && blank) next }
    $0 ~ start { dropping = 1; level = depth($0); comment = ""; next }
    /^ *#/ { comment = comment $0 "\n"; next }
    { printf "%s", comment; comment = ""; blank = ($0 == ""); print }
    END { printf "%s", comment }'
}

# Drops everything from a line that matches the first pattern up to one that matches the second
drop_range() {
  change "$1" awk -v start="$2" -v end="$3" '
    dropping { if ($0 ~ end) { dropping = 0; after = 1 } next }
    after { after = 0; if ($0 == "") next }
    $0 ~ start { dropping = 1; next }
    { print }'
}

drop_dependency() {
  change "$1" awk -v artifact="<artifactId>$2</artifactId>" '
    /<dependency>/ { block = $0 "\n"; inside = 1; next }
    inside { block = block $0 "\n"; if (/<\/dependency>/) { inside = 0; if (!index(block, artifact)) printf "%s", block } next }
    { print }'
}

# Drops a heading and everything under it
drop_section() {
  change "$1" awk -v heading="$2" '
    /^```/ { code = !code }
    /^#+ / && !code { match($0, /^#+/); if (dropping && RLENGTH <= level) dropping = 0; if ($0 == heading) { dropping = 1; level = RLENGTH } }
    !dropping { print }'
}

# --- 1. Leave out parts

COMPOSE=docker-compose.yml
JAVA=src/main/java/com/microservices
TEST=src/test/java/com/microservices
RESOURCES=src/main/resources

# What the parts that are listed in COMPOSE_PROFILES have in common
drop_profile() {
  drop_lines .env.example "^#   $1 "
  drop_lines README.md "^\| \`$1\` \|"
  drop_range scripts/smoke-test.sh "^case .*,$1,[*][)]$" "^esac"
  change .github/workflows/ci.yml sed -E "/profiles: ./s/(,$1|$1,|$1)//"
}

if without events; then
  drop_profile events
  drop_files docs/events.md docs/adr/0006-*.md service-test/$JAVA/test/TestKafka.java \
    template-service/$JAVA/templateservice/note/WelcomeNotes.java \
    template-service/$TEST/templateservice/WelcomeNoteTests.java \
    template-service/$RESOURCES/db/migration/V*__create_handled_events.sql \
    user-service/{$JAVA,$TEST}/userservice/event user-service/$JAVA/userservice/account/UserSignedUp.java \
    user-service/$RESOURCES/db/migration/V*__create_outbox.sql
  drop_range template-service/$JAVA/templateservice/note/Note.java "For a note that is not made in a request" "^	}"
  drop_range user-service/$JAVA/userservice/account/AccountService.java "private final ApplicationEventPublisher" ";|^$"
  drop_lines user-service/$JAVA/userservice/account/AccountService.java "ApplicationEventPublisher|UserSignedUp|this\.events"
  drop_dependency service-test/pom.xml testcontainers-kafka
  for library in snappy-java lz4-java; do drop_dependency pom.xml $library; done
  for service in user-service template-service; do
    drop_dependency $service/pom.xml spring-boot-starter-kafka
    drop_block $service/$RESOURCES/application.yml "^  kafka:"
  done
  drop_block user-service/$RESOURCES/application.yml "^  events:"
  drop_block $COMPOSE "^ +kafka:$"
  drop_lines $COMPOSE "KAFKA_SERVERS|^  kafka-data:"
  drop_lines .env.example "^KAFKA_PORT"
  drop_lines README.md "docs\/events\.md"
  drop_range GLOSSARY.md "^[*][*]Event[*][*]" "^_Avoid_"
  drop_range GLOSSARY.md "^[*][*]Outbox[*][*]" "^_Avoid_"
  drop_lines template-service/README.md "WelcomeNotes"
  change template-service/README.md sed 's/ and `WelcomeNoteTests`//'
fi

if without config-server; then
  drop_profile config-server
  drop_files config-server service-config settings docs/config-server.md
  drop_lines pom.xml "<module>(config-server|service-config)<"
  for file in pom.xml service-common/pom.xml api-gateway/pom.xml; do drop_dependency $file service-config; done
  drop_block $COMPOSE "^ +config-server:$"
  drop_lines $COMPOSE "CONFIG_SERVER_"
  drop_lines .env.example "^CONFIG_SERVER_"
  drop_lines README.md "config-server|service-config"
  drop_lines .github/workflows/docker-publish.yml "COMPOSE_PROFILES: config-server"
  drop_lines .dockerignore "^settings$"
fi

if without observability; then
  drop_profile observability
  drop_files service-observability docs/observability.md
  drop_lines pom.xml "<module>service-observability<|opentelemetry-logback-appender\.version"
  for file in pom.xml service-common/pom.xml api-gateway/pom.xml; do drop_dependency $file service-observability; done
  drop_block template-service/$RESOURCES/application.yml "^management:"
  for service in user-service api-gateway; do drop_block $service/$RESOURCES/application.yml "^  otlp:"; done
  drop_lines api-gateway/$RESOURCES/application.yml "^# Traces, metrics"
  drop_block $COMPOSE "^  observability:$"
  drop_lines $COMPOSE "OTLP_ENDPOINT|TRACE_SAMPLING"
  drop_lines .env.example "^(GRAFANA_PORT|OTLP_PORT|TRACE_SAMPLING)"
  drop_lines README.md "docs\/observability\.md|service-observability"
fi

if without rate-limit; then
  drop_profile rate-limit
  drop_files docs/adr/0003-*.md api-gateway/$JAVA/apigateway/SignInRateLimit.java \
    api-gateway/$TEST/apigateway/SignInRateLimitTests.java
  drop_dependency api-gateway/pom.xml spring-boot-starter-data-redis-reactive
  for block in "^  data:" "^  health:" "^  sign-in-limit:"; do drop_block api-gateway/$RESOURCES/application.yml "$block"; done
  drop_block $COMPOSE "^  valkey:$"
  drop_lines $COMPOSE "VALKEY_|SIGN_IN_ATTEMPTS_PER_MINUTE|TRUSTED_PROXIES"
  drop_lines .env.example "^(VALKEY_PORT|SIGN_IN_ATTEMPTS_PER_MINUTE|TRUSTED_PROXIES)|proxies of your own"
  drop_section docs/security.md "## Limiting sign-in attempts"
  change docs/kubernetes.md sed 's/ Set `TRUSTED_PROXIES`[^.]*\.//'
  ! without observability || drop_lines api-gateway/$RESOURCES/application.yml "^management:"
fi

if without kubernetes; then
  drop_files k8s kustomization.yaml docs/kubernetes.md docs/adr/0007-*.md
  drop_block .github/workflows/ci.yml "^  kubernetes:"
  drop_section README.md "## Kubernetes"
  drop_lines README.md "docs\/kubernetes\.md"
  drop_lines .dockerignore "^k8s$|^kustomization"
  change template-service/README.md sed 's/, Kubernetes and/ and/'
  change README.md sed 's/, Kubernetes and its own/ and its own/'
fi

if [[ $(for part in events config-server observability rate-limit; do without $part && echo x; done | wc -l) -eq 4 ]]; then
  drop_section README.md "## Optional parts"
  drop_block .github/workflows/ci.yml "^ +- stack: all optional parts"
fi

# --- 2. What is about the kit, and not about your project

VERSION="$(sed -n '/<artifactId>starter-kit</{n;s/.*<version>\(.*\)<.*/\1/p;}' pom.xml)"
drop_files CHANGELOG.md CONTRIBUTING.md docs/upgrading-from-*.md .github/ISSUE_TEMPLATE .github/LABELS.md \
  .github/pull_request_template.md
drop_block .github/workflows/ci.yml "^  setup:"
drop_section README.md "## See it work"
drop_section README.md "## How it compares"
drop_files docs/images
drop_section README.md "## Start your own project"
drop_section README.md "## Older versions"
drop_lines README.md "^\[!\[|^Coming from an older|^git clone|^cd SpringBoot|CHANGELOG\.md|CONTRIBUTING\.md"
change README.md awk -v name="$NAME" 'NR == 1 { print "# " name; next } /^A working set of Spring Boot/ { print "ORIGIN"; next } { print }'

# --- 3. Your names

change docs/security.md sed "s#slubambo/SpringBoot-Microservices-StarterKit#your-name/your-repository#"

find . -type f -not -path './.git/*' -not -path '*/target/*' -not -path './secrets/*' -not -name '.env' -not -name LICENSE |
  xargs grep -lIE 'com[./]microservices|starter-kit|starterkit|springboot-ms|slubambo|Microservices Starter Kit' |
  while IFS= read -r file; do
    [ "$file" != ./scripts/setup.sh ] || continue
    change "$file" sed -e "s/com\.microservices/$PACKAGE/g" -e "s#com/microservices#${PACKAGE//./\/}#g" \
      -e "s/springboot-microservices-starterkit/$NAME/g" -e "s/springboot-ms-/$NAME-/g" -e "s/springboot-ms/$NAME-/g" \
      -e "s/starter-kit/$NAME/g" -e "s/slubambo/$ACCOUNT/g" -e "s/Spring Boot Microservices Starter Kit/$NAME/g"
  done
for pom in pom.xml */pom.xml; do
  change "$pom" awk -v artifact="<artifactId>$NAME</artifactId>" '
    ours { sub(/<version>.*<\/version>/, "<version>0.1.0</version>"); ours = 0 }
    index($0, artifact) { ours = 1 }
    { print }'
done
change README.md sed "s#^ORIGIN\$#Made with version $VERSION of the [Spring Boot Microservices Starter Kit](https://github.com/slubambo/SpringBoot-Microservices-StarterKit).#"
change GLOSSARY.md sed "1s/.*/# $NAME/"
change docs/security.md sed -E "s/library\. This works for images published after [0-9.]+:/library:/"

for folder in */src/main/java */src/test/java; do
  [ -d "$folder/com/microservices" ] || continue
  mv "$folder/com/microservices" "$folder/moving"
  rmdir "$folder/com"
  mkdir -p "$folder/$(dirname "${PACKAGE//.//}")"
  mv "$folder/moving" "$folder/${PACKAGE//.//}"
done

# Removed lines can leave two empty lines behind
for file in README.md */src/main/resources/application.yml; do
  squeezed="$(cat -s "$file")"
  printf '%s\n' "$squeezed" > "$file"
done

rm scripts/setup.sh

cat <<EOF
This is now $NAME, with the package $PACKAGE${WITHOUT:+, without ${WITHOUT//,/, }}.

Next:
  1. Look at what changed:   git add -A && git status
  2. Write your own README, and choose a license. Keep the notice in LICENSE for the parts from the kit.
  3. Start it:               cp .env.example .env && docker compose up -d --build --wait
  4. Try it out:             ./scripts/smoke-test.sh
  5. Add your first service: ./scripts/new-service.sh orders 8200

This script has removed itself, because it only works once.
EOF
