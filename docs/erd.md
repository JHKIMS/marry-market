# 논리 ERD

물리 스키마는 Flyway 마이그레이션에서 관리한다. 카테고리, 상품, 옵션, 배송 재고는 V2에서 생성한다. 배송 주문과 배송 주문 요청은 V3에서 생성한다. 예약 슬롯과 예약, 예약 요청은 V4에서 생성한다. 리뷰는 V5에서 생성한다. 고객 계정과 세션은 V6에서 생성한다.

```mermaid
erDiagram
    CATEGORY ||--o{ PRODUCT : contains
    PRODUCT ||--o{ PRODUCT_OPTION : offers
    PRODUCT ||--o| SHIPPING_STOCK : stocks
    PRODUCT ||--o{ RESERVATION_SLOT : offers
    CUSTOMER_ACCOUNT ||--o{ CUSTOMER_SESSION : authenticates
    CUSTOMER ||--o{ SHIPPING_ORDER : places
    SHIPPING_STOCK ||--o{ SHIPPING_ORDER : supplies
    CUSTOMER ||--o{ RESERVATION : books
    RESERVATION_SLOT ||--o{ RESERVATION : allocates
    CUSTOMER ||--o{ RESERVATION_REQUEST : sends
    RESERVATION ||--|| RESERVATION_REQUEST : confirms
    CUSTOMER ||--o{ SHIPPING_ORDER_REQUEST : sends
    SHIPPING_ORDER ||--|| SHIPPING_ORDER_REQUEST : confirms
    CUSTOMER ||--o{ REVIEW : writes
    PRODUCT ||--o{ REVIEW : receives
```

| 데이터 | 키 및 제약 |
| --- | --- |
| 카테고리·상품·옵션 | 각각 bigint PK를 사용한다. 상품은 카테고리 FK를, 옵션은 상품 FK와 상품별 옵션 이름 유일 제약을 가진다. 기본가와 옵션 추가 금액은 0원 이상이다. 표시 속성은 JSONB 객체로 저장하고 예약형 상품에만 양수인 예상 소요시간을 저장한다. |
| 배송 재고 | `product_id`를 PK로 사용한다. `(product_id, product_type)`의 복합 FK와 고정 타입 제약으로 배송형 상품만 재고 행을 가질 수 있다. 잔여 수량은 0 이상이다. |
| 예약 슬롯 | 예약형 상품만 복합 FK로 참조한다. 같은 상품의 시작 시각은 유일하다. 시작은 종료보다 앞서고 잔여 수량은 0 이상이며 정원 이하다. |
| 배송 주문 | UUID PK, 인증 고객 UUID와 배송 재고 FK, 수량과 확정 금액 제약. 확정 시 상품명, 옵션명과 개당 추가 금액, 기본 단가, 옵션 포함 단가, 수량, 소계, 배송비, 최종 금액과 통화를 가격 스냅샷으로 보존한다. |
| 배송 주문 요청 | 고객 UUID·키 복합 PK와 요청 지문을 저장한다. 같은 고객의 주문을 참조하는 지연 FK로 키를 먼저 확보한 뒤 주문을 저장할 수 있다. |
| 예약 | 고객 UUID, 상품·슬롯 복합 FK, 확정 시점의 시작·종료와 가격 스냅샷을 저장한다. 수량은 1~100, 확정 금액은 0~100,000,000원이다. 상태는 `CONFIRMED` 또는 `CANCELLED`이고, 취소됐을 때만 취소 시각이 있다. |
| 예약 요청 | 고객 UUID·키 복합 PK, 요청 지문과 같은 고객의 확정 예약을 참조하는 지연 FK를 사용한다. |
| 리뷰 | UUID PK, 상품 FK, 인증 고객 UUID, 별점 1~5, 본문 길이 1~2,000자, 생성·수정 시각을 저장한다. 상품·고객 조합은 유일하다. 구매 근거는 주문·예약 모듈의 이력으로 검증한다. |
| 고객 계정 | 고객 UUID PK, 정규화한 아이디의 유일 제약, 표시 이름, BCrypt 비밀번호 해시를 저장한다. 다이어그램의 `CUSTOMER`는 가입 고객과 설정 기반 데모 고객을 포함한 논리적 소유자다. 역사 데이터에 저장한 고객 UUID는 계정 테이블과 독립적이다. |
| 고객 세션 | SHA-256 토큰 해시가 PK다. 고객 계정 FK와 만료 시각을 보유한다. 계정 삭제 시 세션을 함께 삭제한다. |

상품 목록에는 가격·상품 ID와 카테고리·가격·상품 ID 인덱스를 둔다. 예약 슬롯의 상품·시작 시각 유일 제약은 날짜 범위 조회에 쓸 수 있는 인덱스를 만든다. 주문·예약에는 고객 UUID, 생성 시각 내림차순, ID 내림차순 인덱스가 있다. 인덱스의 실행 계획과 효과 측정은 P1에서 다룬다.
