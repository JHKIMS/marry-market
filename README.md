# Marry Market

청첩장과 답례품을 주문하고 본식 스냅, 스튜디오, 메이크업 일정을 예약하는 웨딩 커머스 서비스다. 현재는 설계와 개발 환경을 구성한 단계다.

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

```sh
cd frontend
pnpm install --frozen-lockfile
pnpm dev
```

브라우저에서 `http://localhost:3000`을 연다.

백엔드는 저장소 루트에서 `.env.example`을 `.env`로 복사하고 `DB_PASSWORD`에 로컬 비밀번호를 입력한 뒤 다음 명령으로 실행한다.

```sh
set -a
. ./.env
set +a
docker compose up -d --wait postgres
export DB_URL="jdbc:postgresql://localhost:${DB_PORT:-5432}/${DB_NAME}"
cd backend
./gradlew bootRun
```

백엔드 기본 포트는 8080이다. 상태는 `/actuator/health`, Swagger UI는 `/swagger-ui/index.html`, OpenAPI JSON은 `/v3/api-docs`에서 확인할 수 있다. 애플리케이션 시작 시 Flyway가 마이그레이션을 적용한다.

## 검증

- 프론트엔드 디렉터리에서 `pnpm lint`, `pnpm typecheck`, `pnpm build`를 실행한다.
- 백엔드 디렉터리에서 `./gradlew build`를 실행한다. PostgreSQL 통합 테스트는 Testcontainers를 사용하며 Docker 엔진이 필요하다.
- Compose로 실행한 PostgreSQL은 저장소 루트에서 `docker compose stop postgres`로 중지한다.

## 개발 문서

[제품 요구사항](docs/PRD.md) · [도메인 규칙](docs/DOMAIN_RULES.md) · [기술 명세](docs/TECH_SPEC.md) · [아키텍처](docs/architecture.md) · [ERD](docs/erd.md) · [작업 목록](docs/TASKS.md) · [개발 규칙](AGENTS.md)

- [초기 설계 및 환경 구축 작업 기록](<작업내용 정리/01-프로젝트 초기 설계 및 환경 구축.md>)
- [프론트엔드 스킬 참고 자료](프론트엔드-스킬-정리.md)
