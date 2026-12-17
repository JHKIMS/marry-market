# 고객 계정

[PRD](../../docs/PRD.md#p2-고객-계정) · [작업 목록](../../docs/TASKS.md#p2) · [도메인 규칙](../../docs/DOMAIN_RULES.md#고객-계정) · [API 계약](../../docs/TECH_SPEC.md#p2-고객-계정-api)

- 고객은 상단 **내 계정**에서 가입하거나 로그인한다. 가입한 고객은 표시 이름을 수정하고 현재 비밀번호를 확인한 뒤 비밀번호 변경 또는 탈퇴를 할 수 있다. 기존 로컬 테스트 고객은 로그인해 주문·예약을 사용할 수 있다. [회원가입](../../frontend/app/customer/signup/page.tsx) · [내 계정](../../frontend/app/customer/account/page.tsx)
- Flyway V6으로 계정과 세션 테이블을 추가했다. 가입, 로그인과 재로그인에 기존 고객 역할과 Bearer 인증을 사용한다. 비밀번호 변경과 탈퇴는 모든 세션을 폐기하며, 로그아웃은 현재 세션을 폐기한다. 탈퇴한 고객의 거래 기록과 공개 리뷰는 기존 UUID 아래 보존하고 재가입 시 새 UUID를 발급한다. [V6 마이그레이션](../../backend/src/main/resources/db/migration/V6__create_customer_accounts.sql) · [계정 API](../../backend/src/main/kotlin/com/marrymarket/identity/CustomerAccountController.kt)

## 검증

- JDK 21에서 `./gradlew build --offline`로 PostgreSQL Testcontainers를 포함한 백엔드 테스트 48건을 통과했다. 중복·예약 아이디 거부, 본인 정보 조회·수정, 비밀번호 변경 후 모든 세션 폐기, 본인 탈퇴와 재가입 시 UUID 변경, 로그아웃 범위 및 세션 만료를 확인했다. [통합 테스트](../../backend/src/test/kotlin/com/marrymarket/PostgresBootstrapTest.kt)
- Node.js 22.13.1에서 `pnpm lint`, `pnpm typecheck`, `pnpm build --webpack`을 통과했다.
- `bash /tmp/marry-account-browser.sh`로 격리된 PostgreSQL 데모와 Headless Chrome을 띄웠다. 390px 모바일 뷰포트에서 가입과 자동 로그인, 표시 이름 변경 후 새로고침, 비밀번호 변경 후 새 비밀번호 로그인, 탈퇴 후 로그인 거부, 기존 테스트 계정 로그인이 통과했다. 내 계정 화면의 가로 넘침도 확인했다.
- `git diff --check`를 통과했다.
- 공개 배포 환경과 원격 CI는 검증하지 않았다.

## 로그인 화면 버튼 정리

- 회원가입 링크에 기존 공통 버튼 스타일을 적용하고 로그인 버튼과 같은 줄에 배치했다. 주문·예약 화면에서 넘어온 복귀 경로를 가입 링크에도 전달한다. [로그인 폼](../../frontend/app/customer/sign-in-form.tsx)
- Node.js 22.13.1에서 `pnpm lint`와 `pnpm typecheck`가 통과했다. 이번 배치 변경 후 브라우저 확인은 수행하지 않았다.

## 로그인·가입 화면 세로 배치

- 로그인과 가입 폼의 너비를 맞추고 중앙에 배치했다. 제출 버튼은 폼 너비를 채우고, 회원가입 링크는 로그인 버튼 아래로 이동했다. 로그인 비밀번호 표시와 숨기기를 추가했다. [로그인 폼](../../frontend/app/customer/sign-in-form.tsx) · [가입 폼](../../frontend/app/customer/signup/registration-form.tsx)
- Node.js 22.13.1에서 `pnpm lint`와 `pnpm typecheck`, 저장소에서 `git diff --check`를 통과했다. 브라우저 확인은 수행하지 않았다.
- 로그인 비밀번호 표시·숨기기 버튼을 눈 아이콘으로 교체하고 화면 읽기 도구용 이름을 유지했다. Node.js 22.13.1에서 `pnpm lint`와 `pnpm typecheck`를 다시 통과했다. 아이콘 변경 후 브라우저 확인은 수행하지 않았다.
