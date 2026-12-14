#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
umask 077
state="$(mktemp -d "${TMPDIR:-/tmp}/marry-demo.XXXXXX")"
project="marry-demo-$$"
export DB_NAME=marry_demo DB_USER=marry_demo DB_PORT="${DEMO_DB_PORT:-55445}"
export DB_PASSWORD="$(openssl rand -hex 20)"
export DB_URL="jdbc:postgresql://127.0.0.1:$DB_PORT/$DB_NAME"
export REDIS_PORT="${DEMO_REDIS_PORT:-56381}" SPRING_DATA_REDIS_PORT="${DEMO_REDIS_PORT:-56381}"
export MOCK_PORT="${DEMO_MOCK_PORT:-18095}" MOCK_SETTINGS="$state/mock"
export MARRY_CACHE_ENABLED=true MARRY_SUPPLEMENT_BASE_URL="http://127.0.0.1:$MOCK_PORT"
api_port="${DEMO_API_PORT:-8082}"
web_port="${DEMO_WEB_PORT:-3002}"
export BACKEND_URL="http://localhost:$api_port"
mkdir "$MOCK_SETTINGS"
printf 'ok\n' > "$MOCK_SETTINGS/mode"
customer_token="$(openssl rand -hex 32)"
admin_token="$(openssl rand -hex 32)"
printf '%s\n' "$customer_token" > "$state/customer.token"
printf '%s\n' "$admin_token" > "$state/admin.token"
export MARRY_ACCESS_ACCOUNTS_0_ID="$(uuidgen)" MARRY_ACCESS_ACCOUNTS_1_ID="$(uuidgen)"
export MARRY_ACCESS_ACCOUNTS_0_ROLE=CUSTOMER MARRY_ACCESS_ACCOUNTS_1_ROLE=ADMIN
export MARRY_ACCESS_ACCOUNTS_0_TOKENSHA256="$(printf '%s' "$customer_token" | shasum -a 256 | cut -d ' ' -f 1)"
export MARRY_ACCESS_ACCOUNTS_1_TOKENSHA256="$(printf '%s' "$admin_token" | shasum -a 256 | cut -d ' ' -f 1)"

compose=(docker compose -p "$project" -f docker-compose.yml -f infra/demo.compose.yml)
api_pid= web_pid=
cleanup() {
  [[ -z "$web_pid" ]] || kill "$web_pid" 2>/dev/null || true
  [[ -z "$api_pid" ]] || kill "$api_pid" 2>/dev/null || true
  "${compose[@]}" down -v
}
trap cleanup EXIT
trap 'exit 0' INT TERM
jar="${DEMO_JAR:-backend/build/libs/marry-market-backend-0.1.0-SNAPSHOT.jar}"
[[ -f "$jar" && -f frontend/.next/BUILD_ID ]]
"${compose[@]}" up -d --wait postgres redis supplement-mock
"${JAVA_BIN:-java}" -jar "$jar" --spring.profiles.active=local-test --server.port="$api_port" > "$state/api.log" 2>&1 &
api_pid=$!
wait_for() {
  for attempt in {1..30}; do
    if curl -fsS "$1" >/dev/null 2>&1; then return; fi
    sleep 1
  done
  tail -30 "$2"
  return 1
}
wait_for "$BACKEND_URL/actuator/health" "$state/api.log"
for seed in catalog reservation_slots; do
  "${compose[@]}" exec -T postgres psql -v ON_ERROR_STOP=1 --single-transaction \
    -U "$DB_USER" -d "$DB_NAME" -f - < "backend/src/main/resources/db/demo/$seed.sql"
done
(
  cd frontend
  exec node node_modules/next/dist/bin/next start --hostname 127.0.0.1 --port "$web_port"
) > "$state/frontend.log" 2>&1 &
web_pid=$!
wait_for "http://localhost:$web_port/" "$state/frontend.log"
printf '%s\n' "$project" > "$state/compose.project"
printf '%s\n' "$BACKEND_URL" > "$state/api.url"
printf '%s\n' "http://localhost:$web_port" > "$state/frontend.url"
printf 'Demo: http://localhost:%s/\nSwagger: %s/swagger-ui/index.html\nState and local credentials: %s\n' "$web_port" "$BACKEND_URL" "$state"
wait "$web_pid"
