# 논리 ERD

아래 모델은 설계 초안이다. 물리 스키마는 Flyway 마이그레이션에서 관리한다.

```mermaid
erDiagram
    CATEGORY ||--o{ PRODUCT : contains
    PRODUCT ||--o{ PRODUCT_OPTION : offers
    PRODUCT ||--o{ SHIPPING_STOCK : stocks
    PRODUCT ||--o{ RESERVATION_SLOT : offers
    CUSTOMER ||--o{ SHIPPING_ORDER : places
    SHIPPING_STOCK ||--o{ SHIPPING_ORDER : supplies
    CUSTOMER ||--o{ RESERVATION : books
    RESERVATION_SLOT ||--o{ RESERVATION : allocates
    CUSTOMER ||--o{ IDEMPOTENCY_REQUEST : sends
    CUSTOMER ||--o{ REVIEW : writes
    PRODUCT ||--o{ REVIEW : receives
```

| 데이터 | 키 및 제약 제안 |
| --- | --- |
| 카테고리·상품·옵션 | 각각 PK, 상품의 카테고리 FK, 옵션의 상품 FK. 상품에 타입과 기본가를 저장하고 카테고리별 표시 속성에 JSONB를 사용한다. |
| 배송 재고 | 상품 FK 및 재고 단위의 유일성. 옵션 조합 모델 확정 후 재고 키를 정한다. 잔여 수량은 0 이상이다. |
| 예약 슬롯 | 상품 FK 및 일시 범위. 시작은 종료보다 앞서며 잔여 수량은 0 이상이고 정원을 넘을 수 없다. 자원 공유나 임의 구간 도입 시 자원 키와 중첩 제약을 검토한다. |
| 주문·예약 | 고객과 재고 또는 슬롯 FK, 상태, 양수 수량, 확정 금액. 주문 시점 옵션·금액 스냅샷은 확정 당시 값으로 보존한다. |
| 멱등 요청 | 고객·작업·키의 유일 제약. 요청 지문과 확정 결과 참조를 저장하는 방향을 검토한다. |
| 리뷰 | P1 상품·작성자 FK, 구매 근거 저장 방식과 유일 제약은 리뷰 규칙 확정 후 선정한다. |

목록의 카테고리·가격·상품 ID 정렬과 슬롯의 상품·시작 시각을 인덱스 후보로 둔다. 실제 인덱스는 쿼리와 실행 계획을 기준으로 확정한다.
