#!/usr/bin/env bash
set -euo pipefail
root="$(cd "$(dirname "$0")/.." && pwd)"
cd "$root"
: "${RESULT_DIR:?Set the output directory}"
: "${CACHE_ENABLED:=false}"
: "${DURATION:=60s}"
mkdir -p "$RESULT_DIR"
result="$(cd "$RESULT_DIR" && pwd)"
export DB_NAME=marry_bench DB_USER=marry_bench DB_PORT="${BENCH_DB_PORT:-55443}"
export DB_PASSWORD="$(openssl rand -hex 20)"
export DB_URL="jdbc:postgresql://127.0.0.1:$DB_PORT/$DB_NAME"
export REDIS_PORT="${BENCH_REDIS_PORT:-56379}"
export MARRY_CACHE_ENABLED="$CACHE_ENABLED"
jar="${BENCH_JAR:-backend/build/libs/marry-market-backend-0.1.0-SNAPSHOT.jar}"
export BENCH_JAR="$(cd "$(dirname "$jar")" && pwd)/$(basename "$jar")"
[[ -f "$BENCH_JAR" ]]
project="marry-bench-$$"
compose=(docker compose -p "$project" -f docker-compose.yml -f load-tests/compose.yml)
api_port="${BENCH_API_PORT:-18099}"
cleanup() { "${compose[@]}" down -v; }
trap cleanup EXIT
services=(postgres)
if [[ "$CACHE_ENABLED" == true ]]; then services+=(redis); fi
"${compose[@]}" up -d --wait "${services[@]}"
"${compose[@]}" up -d benchmark-api
ready=false
for attempt in {1..30}; do
  if curl -fsS "http://localhost:$api_port/actuator/health" >/dev/null 2>&1; then ready=true; break; fi
  sleep 1
done
"${compose[@]}" logs --no-color benchmark-api > "$result/backend.log"
[[ "$ready" == true ]]
psql_run() { "${compose[@]}" exec -T postgres psql -v ON_ERROR_STOP=1 -U "$DB_USER" -d "$DB_NAME" "$@"; }
psql_run -c 'CREATE EXTENSION IF NOT EXISTS pg_stat_statements'
psql_run -f - < load-tests/seed.sql
psql_run -f - < load-tests/explain.sql > "$result/explain.txt"
psql_run -Atc "SELECT 'products=' || count(*) FROM product UNION ALL SELECT 'reviews=' || count(*) FROM review" > "$result/dataset.txt"
first_id="$(psql_run -Atc "SELECT min(id) FROM product WHERE slug LIKE 'bench-%'")"
k6_image="${K6_IMAGE:-grafana/k6:1.4.0}"
run_k6() {
  docker run --rm -i --network "${project}_default" -e API_URL="http://benchmark-api:8080" -e FIRST_ID="$first_id" \
    -e DURATION="$1" -e VUS="$2" -v "$result:/results" "$k6_image" \
    run --quiet --summary-export "/results/$3.json" - < load-tests/product-reads.js >"$result/$3.txt"
}
for vus in 10 50 100; do
  run_k6 "${WARMUP_DURATION:-5s}" "$vus" "warmup-$vus"
  psql_run -Atc 'SELECT pg_stat_statements_reset()' >/dev/null
  run_k6 "$DURATION" "$vus" "vus-$vus"
  psql_run -Atc "SELECT coalesce(sum(calls), 0) FROM pg_stat_statements WHERE lower(query) LIKE 'select %' AND query ~* 'from (category|product|review)([[:space:]]|$)'" > "$result/vus-$vus-db-queries.txt"
done
