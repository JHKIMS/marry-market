# 기술 명세

이 문서는 P0에서 구현한 API 계약과 P1 검증 계획을 다룬다. 비즈니스 규칙은 [도메인 규칙](DOMAIN_RULES.md), 데이터 제약은 [ERD](erd.md)를 따른다.

## P0 API

| 경로 | 계약 |
| --- | --- |
| `GET /api/categories` | 공개 카테고리 목록. |
| `GET /api/products` | 상품명·카테고리명 검색, 카테고리 필터, 페이지와 크기, 가격 정렬. 가격이 같으면 ID로 순서를 고정한다. |
| `GET /api/products/{id}` | 상품, 기본가, 선택 옵션, 유형별 배송 또는 예약 정보. 조인한 단일 SQL로 조회한다. |
| `GET /api/products/{id}/slots` | 조회 기간과 슬롯별 예약 가능 여부. 조회 결과는 확정 시 다시 검증한다. |
| `POST /api/quotes` | 상품·옵션·수량을 받아 확인용 금액을 계산한다. |
| `POST /api/orders`, `POST /api/reservations` | 선택 내역과 확인 금액을 검증한다. 멱등성 키와 고객 식별자를 적용한다. |
| `GET /api/orders`, `GET /api/reservations` | 인증된 고객의 내역을 조회한다. |
| `POST /api/reservations/{id}/cancel` | 소유권과 상태를 검증한 후 취소한다. |

## P0-02 인증과 접근 제어

P0 개발·데모에서 서버 설정으로 발급 계정과 역할을 관리하며, 세션 없이 `Authorization: Bearer <token>`으로 인증한다. Spring Security Resource Server로 HTTP 인증과 권한 처리를 공통화한다. 서버는 토큰의 SHA-256 해시를 설정에서 받아 검증하고, 설정된 UUID를 요청의 고객 식별자로 사용한다. 설정이 비어 있으면 인증 가능한 계정이 없다. 토큰은 256비트 난수를 16진수로 인코딩해 발급하고, 폐기할 때는 설정에서 해당 해시를 제거하거나 교체한 뒤 재시작한다. 원격 데모는 HTTPS로만 제공한다. 공개 배포의 계정 등록, 인증 제공자, 만료·갱신 방식은 배포 설계에서 결정한다. [Spring Security Opaque Token](https://docs.spring.io/spring-security/reference/6.5/servlet/oauth2/resource-server/opaque-token.html)

| 대상 | 접근 규칙 |
| --- | --- |
| 카테고리·상품 목록·상세·슬롯의 `GET` | 공개 |
| `/api/quotes`, `/api/orders`, `/api/reservations` 및 주문·예약 하위 경로 | `CUSTOMER` |
| `/api/admin/**` | `ADMIN` |
| Actuator health, Swagger UI, OpenAPI 문서의 `GET` | 공개 |
| 그 외 경로 | 기본 거부 |

개발 환경에서 계정 하나를 추가하려면 백엔드를 실행하기 전에 다음 변수를 설정한다. `marry_access_token`은 클라이언트에 전달할 원본 토큰이다. 같은 터미널에서 각 계정에 새 토큰을 생성하고 환경 변수 인덱스를 `1`, `2` 순으로 늘린다. ID는 계정마다 고유하고, 고객의 주문·예약 내역이 생긴 뒤에는 같은 UUID를 유지한다. 원본 토큰과 해시는 공유 파일과 로그에 기록하지 않는다.

```sh
marry_access_token="$(openssl rand -hex 32)"
export MARRY_ACCESS_ACCOUNTS_0_ID="$(uuidgen)"
export MARRY_ACCESS_ACCOUNTS_0_ROLE=CUSTOMER
export MARRY_ACCESS_ACCOUNTS_0_TOKENSHA256="$(printf '%s' "$marry_access_token" | shasum -a 256 | cut -d ' ' -f 1)"
```

## P0-02 공통 오류와 입력 검증

인증 필터와 MVC 입력 오류는 `code`, `message`, `fieldErrors`를 포함하는 JSON으로 응답한다. 필드 오류는 `field`와 `message`로 구성한다. DTO에는 Bean Validation 제약을 선언하고 경로·쿼리 파라미터에는 Spring MVC의 타입 변환과 메서드 검증을 사용한다.

| HTTP 상태 | 오류 코드 | 적용 조건 |
| --- | --- | --- |
| 400 | `INVALID_REQUEST` | JSON 구문, 타입 변환, 필수 파라미터 또는 검증 제약 오류 |
| 401 | `UNAUTHENTICATED` | 인증이 필요한 경로에서 토큰이 없거나 유효하지 않음 |
| 403 | `FORBIDDEN` | 역할이 부족하거나 고객이 다른 고객의 리소스에 접근 |
| 404 | `NOT_FOUND` | MVC가 처리하는 경로에서 요청 리소스를 찾을 수 없음 |

업무 오류가 추가 데이터를 제공할 때는 `details`를 포함한다. 가격 변경은 아래 견적 계약을 따르며, 품절과 멱등성 충돌 코드는 해당 기능에서 정의한다.

## P0-03 상품 조회

- `GET /api/categories`는 목록 필터에 사용할 카테고리의 `id`, `slug`, `name` 배열을 반환한다. ID 오름차순으로 반환한다.

- `GET /api/products`는 선택 파라미터 `categoryId`(양의 정수), `page`(0부터 시작, 기본 0), `size`(1~100, 기본 20), `sort`(`PRICE_ASC` 또는 `PRICE_DESC`, 기본 `PRICE_ASC`)를 받는다. 선택적 검색어 `q`(최대 80자)는 상품명 또는 카테고리명에서 대소문자를 구별하지 않고 부분 일치한다. 검색은 카테고리 필터·정렬·페이지와 함께 적용되며 공백만 입력하면 전체를 조회한다. 정렬은 기본가 기준이고, 가격이 같으면 양 방향 모두 상품 ID 오름차순이다.
- 목록은 `items`, `page`, `size`, `hasNext`를 반환한다. 상품 요약은 `id`, `name`, `type`, `basePrice`, `category`를 담고, 카테고리는 `id`, `slug`, `name`을 담는다. 일치하는 상품이 없거나 마지막 페이지를 넘겼으면 빈 목록을 반환한다.
- `GET /api/products/{id}`는 상품 요약에 `description`, `attributes`, `options`, `shipping`, `reservation`을 포함한다. 옵션은 `id`, `name`, `priceDelta`를 담고 ID 오름차순이다. 옵션이 없으면 빈 배열이다. 금액의 단위는 원이다.
- 배송형은 `shipping.remainingQuantity`를 제공한다. 재고 행이 없으면 0을 반환한다. 예약형은 `reservation.durationMinutes`에 예상 소요시간을 제공한다. 해당하지 않는 유형 정보는 `null`이며, 날짜별 슬롯 조회는 P0-06에서 제공한다.
- 잘못된 파라미터는 400, 존재하지 않는 상품은 404로 공통 오류를 반환한다. 상세 응답은 카테고리·옵션·재고를 조인한 단일 SQL로 읽는다.

## P0-04 서버 견적과 가격 재확인

- `POST /api/quotes`는 고객 토큰과 JSON 본문을 받는다. 예시 본문은 `{"productId":1,"optionIds":[2],"quantity":3}`이다. 상품 ID와 수량은 필수이며 옵션 ID 배열은 생략하거나 비울 수 있다. 옵션 ID는 양수이고 대상 상품에 속해야 하며 중복할 수 없다.
- 응답에는 `productId`, `productName`, `productType`, `baseUnitPrice`, `options`, `quantity`, `unitPrice`, `subtotal`, `shippingFee`, `total`, `currency`가 포함된다. 각 옵션은 `id`, `name`, `unitPriceDelta`를 담고 상품 상세와 같은 ID 순서로 반환된다. `currency`는 `KRW`다. [가격 규칙](DOMAIN_RULES.md#가격)
- 상품이 없으면 404, 선택이나 금액이 유효하지 않으면 400이다. 합계 한도를 넘는 경우 공통 오류의 `fieldErrors`에서 `total`을 확인할 수 있다.
- 주문·예약 확정에서 기존 트랜잭션 안에서 `QuotePricing.confirm`에 동일한 선택과 `confirmedTotal`을 전달한다. 서버가 다시 계산한 결과와 같으면 최신 `PriceSnapshot`을 반환한다. 다르면 HTTP 409 `PRICE_CHANGED`와 `details.latestQuote`를 반환한다. 클라이언트는 최신 견적을 보여 주고 고객 확인을 받은 뒤 다시 요청한다.
- 주문과 예약에는 응답 형식과 같은 서버 생성 스냅샷을 저장한다. 배송 주문과 예약 확정은 각각 재고 차감과 스냅샷 저장을 같은 트랜잭션에서 처리한다.

## P0-05 배송 주문과 내역

- `POST /api/orders`는 고객 토큰, `Idempotency-Key` 헤더, `productId`, `quantity`, `confirmedTotal`, 선택적인 `optionIds`를 받는다. 고객 ID는 인증 정보에서 읽는다. 키는 영문·숫자·점·밑줄·하이픈으로 1~128자다.
- 최초 성공과 같은 요청의 재시도는 모두 HTTP 201이며, 같은 `id`, `createdAt`, `priceSnapshot`을 반환한다. 서버는 상품 ID, 수량, 확인 금액, 오름차순으로 정렬한 옵션 ID로 요청 지문을 만든다. 다른 내용으로 같은 키를 사용하면 409 `IDEMPOTENCY_CONFLICT`다.
- 배송형 상품만 주문할 수 있다. 가격이 변경되면 409 `PRICE_CHANGED`, 재고 행이 없거나 수량이 부족하면 409 `OUT_OF_STOCK`이다. 실패는 재고와 키를 함께 롤백한다. 주문 성공 키는 주문 보관 기간 동안 유지한다.
- `GET /api/orders`는 인증 고객의 내역을 최신순으로 반환하며, 생성 시각이 같으면 주문 ID 내림차순으로 정렬한다. `page`의 기본값은 0, `size`의 기본값은 20이고 최대 100이다. 응답은 `items`, `page`, `size`, `hasNext`이며 각 항목은 확정 시 저장한 가격 스냅샷을 포함한다.

### P0-07 개발·데모 고객 화면 인증

- `local-test` 프로필의 `POST /api/test-customer/login`은 고정 고객 UUID에 연결된 테스트 아이디와 비밀번호를 확인한다. 비밀번호는 BCrypt 해시로 확인하며 자격 증명이 일치하지 않으면 `401 INVALID_CREDENTIALS`를 반환한다. 프로필은 기본적으로 루프백에 바인딩되며 프로필을 활성화한 경우에만 로그인 API가 등록된다.
- Next.js 서버는 로그인 성공 응답의 Bearer 토큰을 HttpOnly 세션 쿠키에 저장하고 주문·예약 등 기존 API에 전달한다. 운영 빌드는 Secure 쿠키를 사용하며 로그아웃은 쿠키를 삭제한다. 테스트 계정의 토큰은 백엔드가 재시작할 때 교체되고 고객 UUID는 유지된다.
- 배송 주문과 예약 화면은 결과를 받지 못한 확정 요청의 본문과 멱등성 키를 고객·상품별로 같은 브라우저 탭에 보관한다. 다시 확인할 때 같은 본문과 키를 전송한다. 탭 저장소에는 토큰을 넣지 않는다.

## P0-06 예약과 취소

- 공개 `GET /api/products/{id}/slots?from=YYYY-MM-DD&to=YYYY-MM-DD`는 한국 시간 기준 시작일 포함·종료일 제외의 1~31일 범위에서 슬롯을 시작 시각 순으로 반환한다. 각 항목은 `id`, `startsAt`, `endsAt`, `remainingQuantity`, `available`을 담는다. 시작 전이고 잔여 수량이 양수일 때 `available`은 참이다. 응답 시각은 UTC ISO 8601이다.
- `POST /api/reservations`는 고객 토큰과 `Idempotency-Key`, `productId`, `slotId`, `quantity`, `confirmedTotal`, 선택적인 `optionIds`를 받는다. 가격을 재확인하고 같은 상품의 시작 전 슬롯에서 수량을 차감한다. 가격 변경은 409 `PRICE_CHANGED`, 시작했거나 수량이 부족하면 409 `OUT_OF_STOCK`이다.
- 예약 성공은 201이다. 같은 키의 같은 요청은 이후에 취소됐어도 최초 201 응답을 돌려준다. 슬롯이나 다른 내용이 바뀌면 409 `IDEMPOTENCY_CONFLICT`다. 성공 응답은 `id`, `slotId`, `startsAt`, `endsAt`, `createdAt`, `status`, `cancelledAt`, `priceSnapshot`을 포함한다.
- `GET /api/reservations`는 배송 주문 내역과 같은 페이지·정렬 계약으로 인증 고객의 현재 예약 내역을 반환한다. `POST /api/reservations/{id}/cancel`은 본인 예약에만 허용하며, 성공하거나 이미 취소됐다면 현재 취소 결과를 200으로 반환한다. 시작까지 24시간 이하면 409 `CANCEL_WINDOW_CLOSED`, 타인 예약은 403, 없는 예약은 404다.

### P0-07 예약 고객 화면

- 상품 상세에서 날짜 하루(한국 시간)의 슬롯을 공개 조회한다. 시작 전이고 잔여 수량이 있는 시간만 선택할 수 있다. 고객 로그인 후 선택한 시간과 옵션·수량으로 서버 견적을 받아 예약을 확정한다. 예약형 견적의 배송비는 0원이다.
- `/reservations`는 본인 예약, 스냅샷과 현재 상태를 표시한다. 시작까지 24시간보다 많이 남은 확정 건에 취소 동작을 제공하며, 실제 요청 시 백엔드가 소유권·마감·상태를 검사한다.

### P0-08 Swagger 계약

- `/swagger-ui/index.html`과 `/v3/api-docs`는 공개다. Swagger UI의 Authorize에서 발급받은 고객 토큰을 입력하면 보호 API를 실행할 수 있다. 공개 조회에는 토큰이 필요하지 않다.
- OpenAPI에 요청 파라미터와 본문, JSON 성공·오류 응답, 고객 Bearer 인증, 업무 오류 코드를 명시한다. 주문과 예약 확정의 409 `PRICE_CHANGED`에서 `details.latestQuote`의 필드는 견적 응답과 같다. [검증과 재현 절차](../complete-docs/P0/P0-08.md)

## 트랜잭션과 재시도

조건부 UPDATE는 단일 재고 행의 수량 검증과 차감을 묶는다. 갱신 행이 0개일 때 재고 부족을 판별한다. 여러 행의 불변식을 다뤄야 하면 락 순서를 통일한 비관적 락을 비교한다. 단일 자원의 시간 중첩은 필요 시 DB 배제 제약으로 보장한다. 배송 주문 확정은 상품과 선택 옵션 행을 `FOR SHARE`로 읽어 커밋까지 가격 변경을 막은 뒤 가격을 다시 계산한다. 상품과 옵션을 함께 수정하는 작업은 상품을 먼저, 옵션을 ID 순으로 잠근다. [PostgreSQL 행 잠금](https://www.postgresql.org/docs/17/explicit-locking.html#LOCKING-ROWS)

배송 주문은 PostgreSQL Read Committed에서 키를 먼저 삽입하고, 재고 차감과 주문·스냅샷 저장을 같은 트랜잭션에 둔다. 동일 키가 경합하면 `INSERT ... ON CONFLICT DO NOTHING` 이후 별도 조회로 성공 결과를 읽는다. 키가 참조하는 주문은 지연 외래 키로 커밋 때 확인한다. 예약 확정도 동일한 키 확보 방식과 가격 잠금을 사용한다. 취소는 `CONFIRMED`를 `CANCELLED`로 바꾼 요청만 같은 트랜잭션에서 슬롯 재고를 복구한다. [PostgreSQL Read Committed](https://www.postgresql.org/docs/17/transaction-iso.html#XACT-READ-COMMITTED)

JUnit 5와 PostgreSQL Testcontainers로 차감 후 저장 실패 롤백, 재전송, 중복 취소를 검증한다. 잔여 수량 1개에서 100개의 서로 다른 요청을 동시에 시작해 성공 1건, 재고 부족 99건, 초과 예약 0건, 음수 재고 0건을 검사한다. HTTP 응답과 DB 상태를 함께 확인한다. 예약 테스트의 실제 결과는 작업 목록에 기록한다. [P0-06 검증 기록](TASKS.md#p0-06-검증-기록)

## P1-01 리뷰

| 요청 | 계약 |
| --- | --- |
| `GET /api/products/{id}/reviews` | 공개 조회. `summary`에 `reviewCount`와 소수 둘째 자리까지 반올림한 `averageRating`을 반환한다. 리뷰가 없으면 평균은 `null`이다. `items`, `page`, `size`, `hasNext`를 반환하며 생성 시각과 리뷰 ID의 내림차순으로 정렬한다. |
| `GET /api/products/{id}/reviews/mine` | 인증 고객의 `eligible`과 `review`를 반환한다. |
| `POST /api/products/{id}/reviews` | 별점과 본문을 검증해 201을 반환한다. 구매 이력이 부족하면 403 `REVIEW_NOT_ELIGIBLE`, 이미 리뷰가 있으면 409 `REVIEW_ALREADY_EXISTS`다. |
| `PUT /api/reviews/{id}` | 작성자만 별점과 본문을 수정하고 200을 받는다. |
| `DELETE /api/reviews/{id}` | 작성자만 삭제하며 성공 시 204를 반환한다. |

상품 상세 화면은 리뷰 조회를 별도로 실행해 핵심 상품 정보를 먼저 렌더링할 수 있다. 집계 및 목록 조회에 실패하면 리뷰 영역에 조회 불가 상태를 표시한다. 공개 응답에 고객 UUID를 포함하지 않는다. [리뷰 작성 규칙](DOMAIN_RULES.md#리뷰)

## P1-02 관리자 API

모든 `/api/admin/**` 경로는 `ADMIN` 역할이 필요하다. 시작 시 관리자 토큰을 개발·데모 계정에 별도로 등록한다.

| 요청 | 계약 |
| --- | --- |
| `POST /api/admin/products` · `PUT /api/admin/products/{productId}` | 생성과 수정. `categoryId`, `slug`, `type`, `name`, `description`, `basePrice`를 받는다. 예약 상품은 양수 `reservationDurationMinutes`가 필요하다. 배송 상품 생성 시 `initialShippingQuantity`를 생략하면 0이다. |
| `POST /api/admin/products/{productId}/options` · `PUT /api/admin/products/{productId}/options/{optionId}` | `name`, `priceDelta`로 옵션을 생성하거나 수정한다. 대상 옵션의 상품 소속을 검증한다. |
| `DELETE /api/admin/products/{productId}/options/{optionId}` | 해당 상품의 옵션을 삭제한다. 성공 시 204다. |
| `GET /api/admin/products/{productId}/slots` · `POST /api/admin/products/{productId}/slots` | 예약 슬롯과 정원을 페이지로 조회하거나 `startsAt`, `endsAt`, `capacity`로 미래 슬롯을 추가한다. |
| `PATCH /api/admin/products/{productId}/slots/{slotId}` | `capacity`를 변경한다. 확정 수량보다 작은 정원은 409 `CAPACITY_BELOW_BOOKINGS`다. |
| `GET /api/admin/orders` · `GET /api/admin/reservations` | 전체 내역을 최신순으로 페이지 조회한다. `customerId`를 전달하면 해당 고객의 내역으로 제한한다. |

페이지 기본값은 `page=0`, `size=20`이며 최대 크기는 100이다. 상품 슬러그, 상품 내 옵션명, 상품 내 슬롯 시작 시각이 중복되면 각각 409 `PRODUCT_SLUG_EXISTS`, `OPTION_NAME_EXISTS`, `SLOT_START_EXISTS`다. [관리자 변경 규칙](DOMAIN_RULES.md#관리자-상품과-일정-관리)

## P1 캐시와 장애 대응

- `MARRY_CACHE_ENABLED=true`에서 공개 카테고리, 상품 상세, 리뷰 첫 페이지(크기 5·10·20)에 Redis Cache-Aside를 적용한다. 구매·예약 확정과 고객별 조회는 DB를 사용한다. 캐시가 적용된 응답에는 `X-Marry-Cache`로 `HIT`, `MISS`, `FALLBACK`을 표시한다.
- 본문 TTL은 30초, 세대 키 TTL은 5분이다. 상품·옵션·배송 재고와 리뷰 변경은 커밋 후 관련 세대 키를 교체한다. 교체 이전의 조회가 뒤늦게 저장해도 이전 세대에만 저장된다. Redis 오류면 DB에서 조회하며 무효화 오류가 나면 기존 캐시는 본문 TTL 안에 만료된다. 읽기·연결 타임아웃은 각각 100ms다.
- `GET /api/products/{id}/supplement`는 설정된 Mock의 상품별 `note`를 조회한다. 성공은 `AVAILABLE`, 장애는 `UNAVAILABLE`, 설정이 비어 있으면 `DISABLED`다. 보조 호출의 200ms 제한과 서킷 브레이커(최근 4건, 실패율 50%, 개방 5초)를 적용한다. 가격·재고는 기존 핵심 경로의 계약을 유지하고, 리뷰 조회 실패는 화면에서 별도로 표시한다.
- 관리자 역할로 `/actuator/metrics`의 `http.server.requests`, `marry.cache.requests`, `marry.cache.invalidation.errors`, `marry.supplement.requests`, `marry.supplement.transitions`를 조회할 수 있다. [데모 장애 주입과 스모크 테스트](../infra/README.md#스모크-테스트와-장애-주입)

## 성능 검증

상품 10,000건, 리뷰 100,000건을 재현 가능한 시드로 구성한다. 동일 환경과 쿼리 조건에서 인덱스 적용 전후 `EXPLAIN ANALYZE`를 비교한다. k6는 캐시 적용 전후 각 10·50·100 VU에서 조건별 60초 동안 실행한다. 데이터, 실행 명령, 예열 조건을 기록하고 평균, P95, P99, RPS, 오류율, DB 쿼리 수, 캐시 적중률을 비교한다. 실제 측정값만 결과로 기록한다.

초기 버전 호환성은 [Spring Boot 시스템 요구사항](https://docs.spring.io/spring-boot/3.5/system-requirements.html), [Springdoc 호환표](https://springdoc.org/v2/faq.html), [Next.js 실행 환경](https://nextjs.org/docs/app/getting-started/installation)을 기준으로 확인한다. 구체 버전은 Gradle과 pnpm 설정에 기록한다.

## P2 고객 계정 API

| 메서드와 경로 | 요청과 응답 |
| --- | --- |
| `POST /api/customers` | 공개 가입. `username`, `displayName`, `password`를 받아 계정과 첫 세션을 생성하고 201로 `token`, `customerId`를 반환한다. 중복·예약 아이디는 409 `USERNAME_TAKEN`이다. |
| `POST /api/customers/sessions` | 공개 로그인. `username`, `password`를 받아 200으로 `token`, `customerId`를 반환한다. 자격 증명이 틀리면 401 `INVALID_CREDENTIALS`다. |
| `DELETE /api/customers/sessions/current` | 인증한 현재 세션을 폐기하고 204를 반환한다. |
| `GET /api/customers/me` | 본인의 `username`, `displayName`을 반환한다. |
| `PUT /api/customers/me` | 본인의 `displayName`을 변경하고 변경된 회원정보를 반환한다. |
| `PUT /api/customers/me/password` | `currentPassword`, `newPassword`를 받아 비밀번호를 변경하고 모든 세션을 폐기한다. 성공은 204다. |
| `DELETE /api/customers/me` | `password`를 확인한 뒤 계정 및 세션을 삭제한다. 성공은 204다. |

- 설정 기반 데모 계정의 회원정보 요청에는 404 `CUSTOMER_ACCOUNT_NOT_FOUND`를 반환한다. 비밀번호 변경·탈퇴에서 현재 비밀번호가 일치하지 않으면 400 `INCORRECT_PASSWORD`를 반환한다. 인증 토큰이 만료되었거나 폐기되면 401이다.
- 비밀번호는 BCrypt 해시를, 세션은 32바이트 난수 토큰의 SHA-256 해시를 저장한다. 가입 고객 세션은 발급 24시간 후 만료된다. 로그인과 비밀번호 변경·탈퇴는 계정 행 잠금으로 직렬화한다. 비밀번호 변경과 전체 세션 폐기, 계정 삭제와 세션 삭제는 각각 하나의 트랜잭션으로 처리한다.
- Next.js는 토큰을 HttpOnly 쿠키에 저장해 서버에서만 Bearer 인증에 사용한다. 가입 고객의 주문·예약 재시도 범위는 고객 UUID를 기준으로 유지한다. 기존 데모 토큰 쿠키도 읽을 수 있다.
