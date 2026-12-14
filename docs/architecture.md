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
| catalog | 카테고리, 상품, 옵션과 공개 조회. 명시적인 조인·페이지 SQL과 조회 모델을 사용 |
| pricing | 카탈로그에서 현재 가격을 읽어 견적과 확정용 가격 스냅샷을 계산하고 금액 변경을 검증 |
| order | 재고 조건부 차감, 배송 주문 저장, 멱등 재시도와 본인 내역 조회 |
| reservation | 가용 슬롯 조회, 예약·멱등 재시도, 본인 내역, 취소와 재고 복구 |
| identity | 고객 가입·프로필·탈퇴, DB 세션과 데모 Bearer 토큰 인증, 경로별 역할 검사, 고객 ID와 리소스 소유권 검사 |
| common.web | MVC 입력 검증 오류와 보안 오류의 공통 응답 형식 |
| review | 구매 이력 확인, 리뷰 CRUD와 집계 |
| admin | 관리자 API 진입점. 카탈로그·예약 관리와 주문·예약 조회 기능을 호출 |

주문과 예약은 상품과 가격 모듈의 공개 기능을 사용한다. 리뷰의 구매 검증은 주문과 예약의 조회 기능을 사용한다. 관리자 진입점은 각 모듈의 변경 기능을 호출하고, 관리자 API와 고객 API는 역할별 접근 규칙을 적용한다. 모듈 간 호출은 상대 모듈의 저장소 구현에 직접 의존하지 않는다.

PostgreSQL이 영속 데이터의 기준이다. Redis는 공개 조회 캐시로 사용한다. 외부 Mock은 상품 부가 안내를 제공하며 핵심 상품 조회와 별도 요청으로 호출한다. 초기 Compose는 로컬 인프라에 사용한다. P1 데모는 호스트 애플리케이션과 Docker Compose 의존성을 사용하는 로컬 환경에 배치한다. 원격 배포 환경과 공개 배포용 인증 제공자는 미결이다. P0의 개발·데모 인증은 설정 기반 Bearer 토큰을 사용한다. 구현 계약은 [기술 명세](TECH_SPEC.md), 데이터 관계는 [ERD](erd.md)에 둔다.

주문·예약 모듈은 `CustomerAccess.customerId`로 조회 범위를 정하고 단건 작업에서는 `CustomerAccess.requireOwner`에 저장된 소유자 ID를 전달한다. 배송 주문은 본인 내역 조회에서 인증 고객 UUID를 사용한다. 예약 취소에서는 DB에서 읽은 소유자 UUID를 검사한 뒤 상태를 변경한다.

상품 목록과 상세에는 이미 Spring Boot가 제공하는 JDBC 템플릿을 사용한다. 상품 상세에 필요한 DB 행을 한 SQL로 조회하며, 응답에서 JPA 관계를 지연 로딩하는 경로가 없다.

공개 상품·슬롯 조회는 Next.js 서버에서 Spring Boot에 요청한다. 견적·확정·취소는 Next.js 서버 액션이 현재 고객 쿠키를 확인해 Bearer 토큰으로 전달한다. 서버 렌더링한 내역은 인증 고객의 최신 API 결과를 사용한다. 슬롯 재고와 취소 마감·소유권은 Spring Boot와 PostgreSQL에서 확인한다. [공개 경로와 고객 계약](TECH_SPEC.md#p0-api)
