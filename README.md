# Marry Market

청첩장과 답례품을 주문하고 본식 스냅, 스튜디오, 메이크업 일정을 예약하는 웨딩 커머스 서비스다. 로컬 데모에서 상품을 탐색하고 배송 주문과 예약·취소를 이용할 수 있다.

## 저장소 구조

| 경로 | 용도 |
| --- | --- |
| `frontend/` | Next.js, TypeScript, Tailwind CSS |
| `backend/` | Kotlin, Spring Boot, JPA, Flyway |
| `docs/` | 서비스 요구사항, 기술 설계, 개발 작업 |
| `infra/`, `load-tests/` | 인프라 및 부하 테스트 구성 |
| `.github/workflows/` | 프론트엔드와 백엔드 독립 CI |

## 로컬 실행

Node.js 22, pnpm 10.32.1, JDK 21, Docker 및 Compose 플러그인이 필요하다. 프론트엔드는 별도로 실행할 수 있다.

Docker가 처음이라면 [Mac용 Docker 가이드와 튜토리얼](docs/DOCKER_TUTORIAL.md)에서 설치부터 PostgreSQL과 통합 테스트 실행까지 따라 할 수 있다.

```sh
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

브라우저에서 `http://localhost:3000`을 연다. 메인의 **상품 둘러보기**에서 목록과 상세를 이용하려면 백엔드를 함께 실행하고 아래 예시 데이터를 추가한다. Next.js 서버는 기본으로 `http://localhost:8080`의 API를 호출한다. 백엔드 주소가 다르면 프론트엔드 실행 환경의 `BACKEND_URL`을 설정한다.

백엔드는 저장소 루트에서 `.env.example`을 `.env`로 복사하고 `DB_PASSWORD`에 로컬 비밀번호를 입력한 뒤 다음 명령으로 실행한다.

```sh
(
  set -a
  . ./.env &&
  set +a &&
  docker compose up -d --wait postgres &&
  export DB_URL="jdbc:postgresql://127.0.0.1:${DB_PORT:-5432}/${DB_NAME}" &&
  cd backend &&
  ./gradlew bootRun --args='--spring.profiles.active=local-test'
)
```

백엔드 기본 포트는 8080이다. 상태는 `/actuator/health`, Swagger UI는 `/swagger-ui/index.html`, OpenAPI JSON은 `/v3/api-docs`에서 확인할 수 있다. 애플리케이션 시작 시 Flyway가 마이그레이션을 적용한다.

### 배송 주문과 예약 화면

상단 **내 계정**에서 **회원가입**을 선택하면 가입과 동시에 로그인된다. 내 계정에서 표시 이름과 비밀번호를 변경하거나 탈퇴할 수 있다. 비밀번호를 바꾸면 다시 로그인한다.

위의 `local-test` 프로필로 백엔드를 실행한 뒤 [고객 로그인](http://localhost:3000/customer)에서 다음 공개 테스트 계정을 사용한다. 각 계정에는 별도의 주문·예약 내역이 쌓인다.

| 아이디 | 비밀번호 |
| --- | --- |
| `customer01` | `MarryTest01!` |
| `customer02` | `MarryTest02!` |

`local-test` 프로필은 로컬 테스트와 통합 데모에서 사용하며 백엔드는 루프백 주소에 바인딩된다. Swagger 또는 API 직접 호출은 [개발용 Bearer 인증 절차](docs/TECH_SPEC.md#p0-02-인증과-접근-제어)를 따른다.

본식 스냅 상세에서 한국 시간 기준으로 날짜를 조회하고 시간을 선택한다. 아래 예시 슬롯은 실행일 기준 3일 뒤에 있다. 옵션과 수량을 고르고 견적을 확인한 뒤 예약하면 **내 예약**에서 예약 상태와 취소 가능 여부를 확인할 수 있다.

## 상품 API 예제

백엔드가 시작해 Flyway 마이그레이션이 적용된 뒤, `.env`의 DB 환경 변수를 불러온 터미널에서 저장소 루트에서 실행한다. 예시 데이터는 개발 DB에만 필요한 경우 추가한다. 다시 실행해도 이미 추가한 예시 상품·옵션과 재고 수량은 그대로 유지된다.

```sh
docker compose exec -T postgres psql -v ON_ERROR_STOP=1 --single-transaction \
  -U "$DB_USER" -d "$DB_NAME" -f - < backend/src/main/resources/db/demo/catalog.sql
curl -fsS 'http://localhost:8080/api/products?size=10&sort=PRICE_ASC'
```

목록에서 반환한 상품 ID를 `/api/products/{id}`에 넣어 상세를 조회한다. [상품 조회 계약](docs/TECH_SPEC.md#p0-03-상품-조회)

본식 스냅 예시 상품에 슬롯을 추가하려면 같은 터미널에서 아래 스크립트를 실행한다. 실행일 기준 한국 시간으로 3일 뒤 14시 슬롯을 등록한다. 동일한 날짜에 다시 실행하면 기존 잔여 수량을 유지한다.

```sh
docker compose exec -T postgres psql -v ON_ERROR_STOP=1 --single-transaction \
  -U "$DB_USER" -d "$DB_NAME" -f - < backend/src/main/resources/db/demo/reservation_slots.sql
```

[예약 조회와 확정 계약](docs/TECH_SPEC.md#p0-06-예약과-취소)

## P1 통합 데모

[통합 데모 운영 문서](infra/README.md)에서 Redis와 부가 정보 Mock을 포함한 실행 방법을 확인할 수 있다. [성능 실험](load-tests/README.md)에는 k6 기준선과 캐시 비교의 재현 절차가 있다.

## 검증

- 프론트엔드 디렉터리에서 `pnpm lint`, `pnpm typecheck`, `pnpm build`를 실행한다.
- 백엔드 디렉터리에서 `./gradlew build`를 실행한다. PostgreSQL 통합 테스트는 Testcontainers를 사용하며 Docker 엔진이 필요하다.
- Compose로 실행한 PostgreSQL은 저장소 루트에서 `docker compose stop postgres`로 중지한다.

## 개발 문서

[제품 요구사항](docs/PRD.md) · [도메인 규칙](docs/DOMAIN_RULES.md) · [기술 명세](docs/TECH_SPEC.md) · [아키텍처](docs/architecture.md) · [ERD](docs/erd.md) · [작업 목록](docs/TASKS.md) · [개발 규칙](AGENTS.md)

- [초기 설계 및 환경 구축 작업 기록](<작업내용 정리/01-프로젝트 초기 설계 및 환경 구축.md>)
- [단계별 작업 기록과 문서별 기록 기준](<작업내용 정리/README.md>)
- [프론트엔드 스킬 참고 자료](프론트엔드-스킬-정리.md)
