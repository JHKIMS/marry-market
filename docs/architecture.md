# 아키텍처

Next.js 프론트엔드와 Kotlin Spring Boot 백엔드를 한 저장소에서 독립 빌드한다. 백엔드는 단일 배포 단위의 모듈러 모놀리스로 운영한다.

```mermaid
flowchart LR
    Client[고객 및 관리자] --> Web[Next.js]
    Web --> API[Spring Boot API]
    API --> DB[(PostgreSQL)]
    API -. P1 .-> Redis[(Redis)]
    API -. P1 .-> Mock[외부 부가 정보 Mock]
```

| 모듈 | 책임 |
| --- | --- |
| catalog | 카테고리, 상품, 옵션과 공개 조회 |
| pricing | 상품 및 옵션, 수량, 배송 정책을 적용한 가격 계산 |
| order | 배송 주문과 재고 변경 |
| reservation | 슬롯과 예약, 취소 |
| identity | 사용자 식별과 권한 확인 |
| review | P1 구매 이력 확인과 리뷰·집계 |

주문과 예약은 상품과 가격 모듈의 공개 기능을 사용한다. 리뷰의 구매 검증은 주문과 예약의 조회 기능을 사용한다. 관리자 진입점은 각 모듈의 변경 기능을 호출하고, 고객용 화면과 관리자 화면은 같은 API의 권한 경계를 따르는 방향을 제안한다. 모듈 간 호출은 상대 모듈의 저장소 구현에 직접 의존하지 않는다.

PostgreSQL이 영속 데이터의 기준이다. Redis와 외부 Mock은 P1에서 추가한다. 초기 Compose는 로컬 인프라에 사용한다. 배포 환경과 인증 방식은 미결이다. 구현 계약은 [기술 명세](TECH_SPEC.md), 데이터 관계는 [ERD](erd.md)에 둔다.
