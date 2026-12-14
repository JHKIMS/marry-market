# 통합 데모 운영

P1 데모는 로컬 워크스테이션에 배치한다. PostgreSQL 17, Redis 7.4, 부가 상품 안내 Mock은 격리 Compose 프로젝트로 띄운다. Spring Boot JAR와 Next.js 프로덕션 서버는 호스트에서 실행하며 loopback에 바인딩한다.

## 실행

Node.js 22와 JDK 21을 선택한 뒤 저장소 루트에서 실행한다.

```sh
(cd backend && ./gradlew build)
(cd frontend && pnpm install --frozen-lockfile && pnpm lint && pnpm typecheck && pnpm build)
bash infra/demo.sh
```

- 웹은 `http://localhost:3002/`, Swagger는 `http://localhost:8082/swagger-ui/index.html`이다. 점유된 포트는 `DEMO_WEB_PORT`, `DEMO_API_PORT`, `DEMO_DB_PORT`, `DEMO_REDIS_PORT`, `DEMO_MOCK_PORT`로 변경할 수 있다.
- 웹 고객 로그인에는 [로컬 테스트 계정](../README.md#배송-주문과-예약-화면)을 사용한다.
- 데모 스크립트가 화면에 표시한 상태 디렉터리에 고객·관리자 토큰 파일과 로그가 들어 있다. 토큰 파일은 소유자만 읽을 수 있으며 계정 해시는 실행 환경으로 주입된다. Swagger의 Authorize에서 각 역할을 별도로 입력한다.
- 초기 DB는 Flyway V1~V6을 적용한 뒤 상품·예약 슬롯 데모 데이터를 추가한다. 데모를 중지하면 스크립트가 해당 격리 프로젝트와 볼륨을 정리한다.

## 스모크 테스트와 장애 주입

다른 터미널에서 다음을 실행한다. 첫 번째 인자에는 데모 시작 시 출력된 상태 디렉터리를 넣는다.

```sh
python3 infra/demo-smoke.py /path/to/marry-demo-state
```

배송 주문, 예약 확정·취소, 리뷰 캐시 무효화, Mock 지연·오류·복구, 관리자 메트릭 접근을 검증한다. 수동 장애 주입은 상태 디렉터리의 `mock/mode`에 `delay`, `error`, `ok` 중 하나를 기록한다. Redis를 중지하면 공개 상품 조회가 DB로 전환되고 브라우저의 핵심 상품 정보는 계속 제공된다.

프론트엔드·백엔드 GitHub Actions는 각각 독립 워크플로다. 배포 전에는 **대상 커밋**의 원격 실행 결과까지 확인한다. 원격 공개 배포 환경과 인증 제공자는 별도 운영 결정 사항이다.

[성능 실험](../load-tests/README.md) · [기술 명세](../docs/TECH_SPEC.md#p1-캐시와-장애-대응)
