# 상품 조회 성능 실험

저장소 루트에서 백엔드 JAR를 먼저 만든다. 실험은 Docker Compose의 별도 PostgreSQL과 백엔드, k6 1.4.0을 같은 네트워크에 연결한다. 결과 폴더는 저장소 밖에 둔다.

```sh
(cd backend && ./gradlew bootJar)
RESULT_DIR=/tmp/marry-baseline CACHE_ENABLED=false bash load-tests/run.sh
RESULT_DIR=/tmp/marry-cache CACHE_ENABLED=true bash load-tests/run.sh
```

두 실행에서 같은 JAR를 사용하려면 위 명령을 그대로 실행한다. 과거 빌드와 비교할 때는 `BENCH_JAR`로 각 JAR 경로를 전달한다. 백그라운드 실험이 같은 자원을 사용하면 지연과 처리량이 달라질 수 있으므로 두 실험을 순서대로 실행한다. 기본 포트가 사용 중이면 `BENCH_DB_PORT`, `BENCH_REDIS_PORT`, `BENCH_API_PORT`를 바꾼다.

- 시드는 상품 10,000건, 상품당 리뷰 10건을 만든다. 리뷰는 측정용 합성 데이터다. 데모에서 사용자가 작성하는 리뷰의 자격 검증은 실제 API에서 실행한다.
- 각 VU는 상품 20개를 순환하며 카테고리, 상품 상세, 리뷰 첫 페이지를 병렬 요청한다. 10·50·100 VU에서 각 5초 예열 뒤 60초 측정한다. `WARMUP_DURATION`과 `DURATION`은 짧은 재현에 쓸 수 있다.
- `explain.txt`는 카테고리·가격·상품 ID 복합 인덱스의 유무를 같은 트랜잭션에서 각각 세 번 비교한다. 트랜잭션을 롤백해 인덱스를 복구한다.
- `vus-*.json`과 `vus-*.txt`에서 평균·P95·P99·RPS·오류율을 확인한다. `vus-*-db-queries.txt`는 본 측정 직전에 초기화한 `pg_stat_statements`에서 카테고리·상품·리뷰 SELECT 호출 수를 집계한다. 캐시 적중률은 `cache_hits.count / cache_reads.count`다.

[성능 검증 명세](../docs/TECH_SPEC.md#성능-검증)
