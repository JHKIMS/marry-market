# 로컬 테스트 고객 로그인

P0-02 접근 제어와 P0-07 고객 화면의 후속 작업이다. [기존 인증 기록](P0-02.md) · [배송 주문 화면 이슈 #8](https://github.com/JHKIMS/marry-market/issues/8) · [예약 화면 이슈 #9](https://github.com/JHKIMS/marry-market/issues/9)

- 로컬 실행과 통합 데모에서 고정 아이디와 비밀번호를 사용하는 고객 계정 두 개를 제공한다. 로그인 화면은 세션 쿠키를 설정한 뒤 상품 상세, 내 주문 또는 내 예약으로 이동한다. [계정과 실행 절차](../../README.md#배송-주문과-예약-화면) · [로그인 서버 액션](../../frontend/app/customer/actions.ts)
- `local-test` 프로필에서 루프백에 바인딩하고 BCrypt 해시로 비밀번호를 확인한다. 고객마다 고정 UUID를 사용해 서버 재시작 후에도 같은 데이터베이스의 내역을 조회한다. 로그인 응답의 토큰은 실행마다 교체하며 기존 API의 고객 권한 및 소유권 검사를 재사용한다. [백엔드 로그인 구현](../../backend/src/main/kotlin/com/marrymarket/identity/TestCustomerLogin.kt) · [기술 명세](../../docs/TECH_SPEC.md#p0-07-개발데모-고객-화면-인증)

## 검증

- JDK 21에서 `./gradlew test --tests 'com.marrymarket.identity.*' --offline`을 실행해 11건을 통과했다. 두 계정으로 인증한 뒤 각자의 리소스만 접근할 수 있는지, 틀린 비밀번호와 관리자 접근을 거부하는지, 기본 프로필에서 테스트 로그인을 막는지 확인했다. 첫 실행은 샌드박스에서 Gradle 사용자 캐시 잠금에 접근하지 못했다. 캐시 접근을 허용한 실행에서는 테스트 컨트롤러가 새 UUID를 기존 고객으로 매핑해 소유권 검증에 실패했다. 테스트 경로의 UUID를 소유자로 사용하도록 수정하고 동일 명령을 다시 실행했다. [인증 테스트](../../backend/src/test/kotlin/com/marrymarket/identity/ApiAccessTest.kt)
- Node.js 22.13.1에서 `pnpm lint`, `pnpm typecheck`, `pnpm build --webpack`을 통과했다. 최초 린트와 타입 검사는 프론트엔드 작업 디렉터리에서 Node.js 16이 선택돼 중단됐으며 Node.js 22의 경로를 지정해 다시 실행했다.
- `bash -n infra/demo.sh`와 `git diff --check`를 통과했다.
- 실제 PostgreSQL을 연결한 브라우저 로그인과 주문·예약 생성, 통합 데모 스모크 테스트는 이번에 실행하지 않았다.
