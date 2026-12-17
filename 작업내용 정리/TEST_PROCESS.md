# Marry Market 테스트 흐름과 재현 절차

P0 고객 흐름, P1 리뷰·관리자·캐시·장애 대응, P2 고객 계정을 검증하는 순서를 정리한다. 아래 순서는 로컬에서 실패 원인을 좁히고 배포 대상을 확인하기 위한 흐름이다. GitHub Actions의 프론트엔드와 백엔드 워크플로는 독립적으로 동작한다.

[작업 목록](../docs/TASKS.md) · [P0 검증 기록](P0/README.md) · [P1 검증 기록](P1/README.md)

## 1. 전체 흐름

```mermaid
flowchart TD
    A["환경과 변경 범위 확인"]
    A --> B["프론트엔드 lint · 타입 검사 · 프로덕션 빌드"]
    A --> C["백엔드 Gradle 빌드 · JUnit · Testcontainers"]
    B --> D["Flyway 적용 · 데모 시드 · 서버 기동"]
    C --> D
    D --> E["HTTP 스모크 · Swagger 계약 · 브라우저 화면"]
    E --> F["Redis 장애 · 외부 Mock 지연 · 실패 · 복구"]
    E --> G["격리 환경에서 캐시 전후 k6 측정"]
    F --> H["검증 결과와 미검증 항목 기록"]
    G --> H
    H --> I["원격 대상 커밋의 독립 CI 확인"]
```

| 단계 | 통과 기준 |
| --- | --- |
| 빌드 | 코드 규칙과 타입 검사를 통과하고 실행 가능한 Next.js 출력과 백엔드 JAR가 만들어진다. |
| 자동 테스트 | 가격, 인증, DB 제약, 트랜잭션, 동시성, 캐시 검증에서 실패·오류가 없다. |
| 통합 데모 | 초기 DB에서 마이그레이션이 성공하고 웹·API가 응답한다. |
| 스모크·브라우저 | 화면, 실제 HTTP 응답, 저장된 주문·예약·리뷰 상태가 일치한다. |
| 장애·성능 | 장애 범위와 복구를 확인하고 측정 조건과 실측 결과를 기록한다. |
| 원격 CI | 변경 범위에 해당하는 독립 워크플로가 배포 대상 커밋에서 성공한다. |

## 2. 환경 확인과 빌드

Node.js 22, 저장소가 지정한 pnpm, JDK 21, Docker Compose를 사용한다. Testcontainers를 실행하려면 Docker 엔진이 필요하다. 아래 명령은 저장소 루트에서 실행한다.

```sh
node --version
pnpm --version
java -version
docker compose version

(cd frontend && pnpm install --frozen-lockfile && pnpm lint && pnpm typecheck && pnpm build)
(cd backend && ./gradlew build --rerun-tasks)
```

- `pnpm lint`는 코드 규칙, `pnpm typecheck`는 Next.js 경로 타입과 TypeScript, `pnpm build`는 프로덕션 출력을 확인한다. 주문과 예약 화면의 실제 동작은 이후 브라우저 단계에서 검증한다.
- `./gradlew build`는 Kotlin 컴파일, JAR 생성과 테스트를 수행한다. `--rerun-tasks`는 기존 결과의 최신 상태 판정을 건너뛰고 태스크를 다시 실행한다.
- 실패하면 최초 실패 명령과 종료 코드를 찾는다. Node.js 버전이 다르면 수정한 후 같은 명령을 재실행한다. 기본 빌드가 환경 문제로 실패해 `pnpm build --webpack`으로 확인했다면 두 명령의 결과를 각각 기록한다.
- 백엔드 HTML 보고서는 `backend/build/reports/tests/test/index.html`, 개별 JUnit 결과는 `backend/build/test-results/test/TEST-*.xml`에 생성된다. [로컬 실행 가이드](../README.md#로컬-실행)

## 3. 백엔드 자동 테스트의 내부 흐름

Gradle은 테스트 구성에 맞는 환경을 실행한다. 가격 계산은 데이터베이스 없이 검증하고, 접근 제어는 Spring MVC 테스트 환경에서 필터와 공통 오류를 확인한다. 통합 테스트는 Spring Boot에 Testcontainers의 PostgreSQL 또는 Redis 연결 정보를 주입한다. PostgreSQL에는 Flyway를 적용한 뒤 테스트별 시드를 사용한다.

| 범위 | 확인하는 과정과 결과 |
| --- | --- |
| 견적 계산 | 기본가·옵션·수량으로 합계를 검증한다. 배송비, 예약 배송비 0원, 잘못된 옵션, 금액 한도와 정수 오버플로를 검사한다. [가격 테스트](../backend/src/test/kotlin/com/marrymarket/pricing/QuotePricingTest.kt) |
| 인증과 공통 오류 | 공개·보호 API를 익명·고객·관리자 권한으로 호출한다. 401·403, 타인 리소스 차단과 입력 오류 응답을 비교한다. [접근 제어 테스트](../backend/src/test/kotlin/com/marrymarket/identity/ApiAccessTest.kt) |
| 기동과 OpenAPI | Flyway V1 적용 성공, Actuator health, Swagger 공개 접근, API 요약과 선택한 응답 스키마를 검증한다. [기동 테스트](../backend/src/test/kotlin/com/marrymarket/PostgresBootstrapTest.kt) |
| 카탈로그와 실제 가격 | 상품 필터·페이지·가격 정렬, 옵션·재고 DB 제약과 상세 조회 SQL 호출 수를 본다. 실제 가격을 바꿔 확정 요청이 최신 견적을 반환하는지 확인한다. [카탈로그 테스트](../backend/src/test/kotlin/com/marrymarket/catalog/ProductCatalogTest.kt) |
| 배송 주문 | 주문 생성과 본인 조회, 동일 키 재시도, 키 충돌, 마지막 재고 경합을 확인한다. 차감 뒤 저장을 실패시켜 재고와 멱등 기록이 함께 롤백되는지 검사한다. [주문 테스트](../backend/src/test/kotlin/com/marrymarket/order/ShippingOrderTest.kt) |
| 예약과 취소 | 서울 자정 경계의 슬롯 조회를 확인한다. 잔여 1개에 동시 요청 100건을 보내 성공 1건과 재고 부족 99건을 확인한다. 취소 마감과 중복 취소를 호출한 뒤 DB의 최종 잔여 수량을 비교한다. [예약 테스트](../backend/src/test/kotlin/com/marrymarket/reservation/ReservationTest.kt) |
| 리뷰와 관리자 | 구매 이력과 예약 종료 조건, 리뷰 소유권·중복·집계를 확인한다. 관리자 권한, 상품·옵션 소속, 슬롯 정원 변경과 취소 수량 복구를 검증한다. [P1 통합 테스트](../backend/src/test/kotlin/com/marrymarket/p1/ReviewAndAdminTest.kt) |
| Redis 캐시 | DB 조회를 정지시킨 사이 변경을 커밋해 캐시 세대를 바꾼다. 이전 조회가 늦게 끝나도 새 값이 유지되는지 확인한다. 롤백 시 기존 값 유지와 Redis 명령 오류 시 DB 로더 전환도 검사한다. [캐시 통합 테스트](../backend/src/test/kotlin/com/marrymarket/common/ReadCacheTest.kt) |

실패를 좁힐 때는 관련 클래스를 먼저 재실행하고, 수정 후 전체 빌드에서 회귀를 확인한다.

```sh
(cd backend && ./gradlew test --tests '*ReservationTest')
(cd backend && ./gradlew test --tests '*ReadCacheTest')
(cd backend && ./gradlew build --rerun-tasks)
```

## 4. 통합 데모에서 HTTP와 화면 검증

빌드가 성공한 상태에서 저장소 루트의 한 터미널에서 데모를 시작한다. 스크립트는 PostgreSQL·Redis·Mock을 격리된 Compose 프로젝트에 띄운다. 백엔드가 새 DB에 Flyway를 적용하면 상품과 예약 슬롯을 시드하고 Next.js 프로덕션 서버를 시작한다.

```sh
bash infra/demo.sh
```

- 기본 주소는 [웹](http://localhost:3002/), [Swagger UI](http://localhost:8082/swagger-ui/index.html), [OpenAPI JSON](http://localhost:8082/v3/api-docs)이다. 포트를 바꿨다면 시작 시 출력된 주소를 사용한다.
- 시작 로그에 표시된 상태 디렉터리에 고객·관리자 토큰 파일과 서버 로그가 있다. 스모크에는 디렉터리 경로를 전달한다. 토큰 값은 작업 기록이나 공유 로그에 복사하지 않는다.
- 스모크 테스트는 데모 DB에 주문·예약·리뷰를 실제로 만든다. 별도 터미널에서 아래 명령을 실행한다.

```sh
python3 infra/demo-smoke.py /path/to/marry-demo-state
```

HTTP 테스트는 웹·Swagger 접근 → 견적·배송 주문·내역 → 슬롯·예약·취소·재고 복구 → 리뷰 캐시 → 관리자 메트릭 → Mock 장애·복구 순으로 확인한다. 실패하면 해당 요청의 상태 코드, 필요한 시드와 권한, 상태 디렉터리의 `api.log`와 `frontend.log`를 대조한다. [데모 운영](../infra/README.md) · [스모크 테스트 코드](../infra/demo-smoke.py)

### 브라우저에서 보는 고객 흐름

1. 모바일과 데스크톱 뷰포트에서 메인 → 목록 → 상세로 이동한다. 상품 유형별 옵션과 배송 재고 또는 예약 소요 시간을 확인한다.
2. 청첩장 옵션과 수량을 고르고 견적을 확인한다. 주문 완료 화면의 주문 번호와 합계를 **내 주문**의 가격 스냅샷과 대조한다.
3. 본식 스냅 상세에서 시드 실행일 기준 한국 시간으로 3일 뒤 슬롯을 조회한다. 시간 선택 → 견적 → 예약 → **내 예약**으로 이동하고 취소 뒤 내역 상태와 슬롯 재고를 확인한다.
4. 구매 이력이 있는 계정으로 리뷰를 등록·수정·삭제한다. 상품 상세의 평균 평점과 리뷰 수가 갱신되는지 확인한다. 구매 이력이 없는 계정의 작성 제한도 확인한다.
5. Swagger의 공개·고객·관리자 요청을 구분한다. 실제 성공·오류 상태와 JSON 필드를 화면의 가격 변경·품절·취소 마감 동작과 대조한다.

확정 요청 재시도 검증은 **서버가 커밋한 뒤 응답만 유실되는 상황**에서 수행한다. 새로고침한 뒤 같은 요청을 재확인하고 동일한 주문·예약 번호가 돌아오며 재고가 한 번만 차감되는지 본다. 과거 자동 브라우저 검증에는 임시 스크립트를 사용했다. 재현 절차와 관측 결과는 작업 기록에서 확인할 수 있다. [P0 화면 검증](P0/P0-08.md) · [P1 리뷰 검증](P1/P1-01.md) · [P1 데모 검증](P1/P1-06.md)

### 가입 고객의 주문·예약 검증

위 통합 데모를 기동한 뒤 새 브라우저 세션에서 시작한다. 기존 HTTP 스모크는 데모용 고객 토큰을 사용한다. 아래 순서에서는 새로 가입한 고객 계정을 사용한다.

1. 모바일 뷰포트에서 청첩장 상세의 주문 흐름을 시작한다. 로그인 화면을 거쳐 회원가입하고, 가입 직후 같은 상품 상세로 복귀하는지 확인한다. 로그인 화면의 비밀번호 표시·숨기기와 가입 화면의 입력·제출 버튼 배치도 확인한다.
2. 옵션과 수량을 선택해 견적을 확인하고 주문한다. 완료 화면의 주문 번호와 합계를 **내 주문**에서 대조한다.
3. 데스크톱 뷰포트에서 같은 계정으로 로그인한다. 본식 스냅 상품의 가용 슬롯을 예약하고 **내 예약**에서 취소한다. 예약 상태와 동일 슬롯의 잔여 수량이 복구됐는지 확인한다.
4. 로그아웃한 뒤 주문·예약 내역이 인증을 요구하는지 확인한다. 다시 로그인해 앞서 만든 주문과 취소한 예약이 해당 계정에 남아 있는지 확인한다.

실제 검증에 사용한 커밋, 브라우저와 뷰포트, 관찰한 결과를 [P2 고객 계정 기록](P2/customer-accounts.md)에 남긴다.

## 5. 장애를 주입하고 복구까지 확인

장애 검증은 격리된 데모에서 수행한다. 정상 시의 응답을 먼저 확인하고, 장애를 주입한 뒤 핵심 기능과 부가 응답을 각각 비교한다. 실험 이후에는 정상 상태로 되돌리고 다시 요청해 복구를 확인한다.

| 장애 | 적용 순서 | 기대 결과 |
| --- | --- | --- |
| Redis 명령 실패 | 상품을 한 번 조회해 캐시를 채우고 격리 데모 Redis를 잠시 멈춘다. 같은 상품을 호출한 후 즉시 Redis를 재개한다. | 상품 API가 PostgreSQL 결과와 `X-Marry-Cache: FALLBACK`을 반환한다. |
| Mock 지연 | 데모 상태 디렉터리의 `mock/mode`를 `delay`로 바꾼 뒤 상품 부가 안내를 조회한다. | 부가 호출은 타임아웃 이후 `UNAVAILABLE`을 반환한다. 핵심 상품 상세는 계속 열린다. |
| Mock 오류 | `error`로 바꾸어 실패를 누적한다. 서킷이 열린 것을 확인한 뒤 `ok`로 되돌리고 복구 대기 후 재호출한다. | 부가 안내가 다시 제공되고 timeout·error·open 카운터와 OPEN·CLOSED 전이가 관측된다. |
| 핵심 재고 조회 실패 | 격리 DB에 조회 실패를 주입해 견적을 호출하고 원상 복구한다. | 견적 API가 오류로 응답한다. |

관리자 토큰으로 Actuator의 요청 지연, 캐시 조회 결과와 외부 호출 상태를 살핀다. 고객 토큰과 익명 요청은 메트릭에 접근할 수 없어야 한다. [Redis 장애 검증](P1/P1-04.md) · [Mock과 지표 검증](P1/P1-05.md)

## 6. 성능 기준선과 캐시 적용 후 비교

부하 측정 DB는 데모와 분리한다. 두 설정에서 같은 데이터·요청·예열·측정 시간을 사용하고 실험은 순서대로 진행한다.

```sh
(cd backend && ./gradlew bootJar)
RESULT_DIR=/tmp/marry-baseline CACHE_ENABLED=false bash load-tests/run.sh
RESULT_DIR=/tmp/marry-cache CACHE_ENABLED=true bash load-tests/run.sh
```

1. 스크립트가 PostgreSQL과 Spring Boot를 k6와 같은 Docker 네트워크에 띄우고 상품 10,000건, 리뷰 100,000건을 시드한다.
2. 같은 조건의 PostgreSQL 조회를 `EXPLAIN (ANALYZE, BUFFERS)`로 비교한다. 복합 인덱스를 제거한 구간도 측정하고 트랜잭션을 롤백한다. 실행 시간과 PostgreSQL이 실제 선택한 인덱스를 함께 확인한다.
3. 각 VU는 카테고리·상품 상세·리뷰 첫 페이지를 병렬로 요청한다. 10·50·100 VU별 5초 예열 후 `pg_stat_statements`를 초기화하고 60초간 본 측정을 진행한다.
4. `vus-*.json`과 `vus-*.txt`에서 평균·P95·P99·RPS·HTTP 오류율을 확인하고, `vus-*-db-queries.txt`의 조회 SQL 호출과 캐시 카운터를 비교한다.
5. 지연·처리량과 함께 데이터 분포와 실험 환경을 기록한다. P1 실측은 상품 키 20개를 반복하는 로컬 Docker 단일 실험이다. 운영 트래픽의 캐시 적중률은 별도 측정이 필요하다.

[실행과 결과 파일](../load-tests/README.md) · [기준선 실측](P1/P1-03.md) · [캐시 비교 실측](P1/P1-04.md)

## 7. 원격 CI와 완료 기록

- **Frontend CI**는 고정 의존성 설치 → lint → 타입 검사 → 기본 빌드를 실행한다. **Backend CI**는 Compose 구문 확인 → Gradle 빌드와 테스트를 실행한다. 각 워크플로는 설정된 경로가 바뀐 push 또는 pull request에서 시작한다. [Frontend CI 설정](../.github/workflows/frontend.yml) · [Backend CI 설정](../.github/workflows/backend.yml)
- 원격 결과는 성공 여부와 함께 **배포 대상 커밋 SHA**가 맞는지 확인한다. 로컬 빌드, 데모 스모크와 원격 워크플로 판정을 구분해 기록한다.
- 기존 작업 기록에 남은 결과는 백엔드 **42건 통과**, 프론트엔드 lint·타입 검사·기본 및 Webpack 빌드 통과, 로컬 데모·장애·k6 검증 완료다. P1 구현을 포함한 원격 커밋 `3670386`에서 프론트엔드·백엔드 CI의 성공을 확인했다. [Frontend CI](https://github.com/JHKIMS/marry-market/actions/runs/49086958785) · [Backend CI](https://github.com/JHKIMS/marry-market/actions/runs/49086958848) · [P1 배포 기록](P1/P1-06.md)

완료 문서에는 실제 명령, 실행 환경과 커밋, 기대한 결과와 관측 결과, 실패 원인과 재검증, 미검증 범위를 남긴다. 테스트 로그와 스크린샷을 공유할 때는 토큰·고객 정보가 포함됐는지 확인한다.
