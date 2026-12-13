# Mac에서 Docker로 Marry Market 실행하기

이 튜토리얼에서는 Docker Desktop을 설치하고, PostgreSQL 17을 띄운 뒤 Spring Boot가 연결되어 Flyway V1을 적용했는지 확인한다. 마지막에 Gradle 통합 테스트와 컨테이너 정리까지 해본다. Spring Boot는 Mac에서 JDK 21로 실행하고 PostgreSQL은 Docker에서 실행한다. 프론트엔드도 [README](../README.md)의 절차대로 별도로 실행할 수 있다.

## Docker에서 쓰는 용어

| 용어 | Marry Market에서 하는 일 |
| --- | --- |
| 이미지 | PostgreSQL을 실행하는 데 필요한 파일을 담은 패키지다. 이 프로젝트는 `postgres:17`을 쓴다. |
| 컨테이너 | 이미지에서 만든 실행 인스턴스다. PostgreSQL 서버가 컨테이너 안에서 실행된다. |
| 볼륨 | 컨테이너를 중지하거나 다시 만들어도 DB 파일을 보관하는 저장 공간이다. 이 프로젝트는 `postgres_data`를 사용한다. |
| 포트 매핑 | Mac의 `127.0.0.1:5432`를 컨테이너의 `5432`에 연결한다. Mac에서 실행한 Spring Boot가 이 주소로 접속한다. |
| Compose | [docker-compose.yml](../docker-compose.yml)에 적힌 이미지, 포트, 볼륨, 상태 확인 설정을 한 명령으로 적용한다. |

## 1. Docker Desktop 설치

1. Apple 메뉴 → **이 Mac에 관하여**에서 칩 또는 프로세서를 확인한다. Apple M 시리즈면 **Apple silicon**, Intel이면 **Intel chip** 설치 파일을 받는다.
2. 다운로드한 `Docker.dmg`를 열고 Docker 아이콘을 Applications 폴더로 옮긴다.
3. 응용 프로그램에서 Docker를 열고 초기 설정을 마친다. Docker 엔진이 시작된 뒤 터미널을 열어 아래 명령을 실행한다.

[Docker Desktop Mac 공식 설치 안내](https://docs.docker.com/desktop/setup/install/mac-install/)

```sh
docker version
docker compose version
docker run --rm hello-world
```

`docker version`에 `Client`와 `Server`가 모두 표시되고, 마지막 명령에서 `Hello from Docker!`가 나오면 준비된 것이다. 첫 실행은 이미지를 내려받으므로 인터넷 연결이 필요하다. `--rm`은 종료된 예제 컨테이너를 정리한다.

## 2. PostgreSQL 시작

터미널에서 `README.md`와 `docker-compose.yml`이 있는 저장소 루트로 이동한다. 처음 설정할 때만 `.env`를 만들고, 에디터에서 `DB_PASSWORD=` 뒤에 로컬 개발 전용 비밀번호를 입력한다. 아래 셸 로딩 명령을 그대로 사용하려면 영문과 숫자로 구성된 비밀번호를 사용하면 된다. `.env`는 Git에서 제외되어 있다.

```sh
test -f .env || cp .env.example .env
```

```sh
set -a
. ./.env
set +a

docker compose config --quiet
docker compose up -d --wait postgres
docker compose ps
```

`-d`는 백그라운드 실행, `--wait`는 시작한 서비스가 준비될 때까지 기다리는 옵션이다. `docker compose ps`의 `postgres` 상태에 `healthy`가 표시되면 DB가 접속을 받을 준비가 된 것이다. 기본 포트는 `5432`이고, 다른 프로그램이 점유 중이면 `.env`의 `DB_PORT`를 예를 들어 `5433`으로 바꾼 뒤 위 블록을 다시 실행한다. [Compose up 공식 문서](https://docs.docker.com/reference/cli/docker/compose/up/)

Spring Boot에서 `08001` 또는 `Connection refused`가 발생하면 저장소 루트에서 `docker compose ps postgres`와 `docker compose port postgres 5432`를 확인한다. DB가 `healthy` 상태인지 확인하고 `DB_URL`을 표시된 호스트 주소와 포트에 맞춘다. `.env`가 없어 Compose가 시작되지 않은 경우 [README의 백엔드 실행 절차](../README.md)를 따라 환경 변수를 설정한 뒤 다시 시작한다.

DB에 직접 SQL을 보내 연결을 확인할 수도 있다. 아래 명령은 컨테이너 안에 포함된 `psql`을 사용한다.

```sh
docker compose exec -T postgres psql -U "$DB_USER" -d "$DB_NAME" -c 'SELECT 1;'
```

결과에 `1`이 한 행으로 표시된다.

## 3. Spring Boot 연결과 Flyway V1 확인

2단계에서 환경 변수를 불러온 터미널에서 실행한다.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
export DB_URL="jdbc:postgresql://127.0.0.1:${DB_PORT:-5432}/${DB_NAME}"
cd backend
./gradlew bootRun
```

애플리케이션이 시작되면 새 터미널에서 저장소 루트로 이동해 아래 명령을 실행한다. 첫 명령의 응답에는 `"status":"UP"`이 나타나고, SQL 조회에는 `version`이 `1`, `success`가 `t`인 행이 나타난다.

```sh
curl -fsS http://localhost:8080/actuator/health

set -a
. ./.env
set +a
docker compose exec -T postgres psql -U "$DB_USER" -d "$DB_NAME" \
  -c "SELECT version, description, success FROM flyway_schema_history WHERE version = '1';"
```

## 4. Testcontainers로 통합 테스트 실행

`bootRun`을 실행한 터미널에서 `Ctrl+C`로 Spring Boot를 중지한다. Docker Desktop을 켜 둔 채 저장소 루트에서 실행한다.

```sh
export JAVA_HOME="$(/usr/libexec/java_home -v 21)"
cd backend
./gradlew build
```

`PostgresBootstrapTest`는 Docker에 별도의 임시 PostgreSQL 컨테이너를 띄우고, 애플리케이션이 Flyway V1을 성공적으로 적용했는지 확인한다. 이 테스트는 앞에서 띄운 Compose DB와 독립적이며 테스트가 끝나면 임시 컨테이너가 정리된다. `BUILD SUCCESSFUL`을 확인하고, 실패하면 `backend/build/reports/tests/test/index.html`을 열어 원인을 확인한다. [Testcontainers 실행 환경](https://java.testcontainers.org/supported_docker_environment/)

## 5. 컨테이너 중지

저장소 루트에서 실행한다. PostgreSQL이 중지되고 로컬 DB 데이터는 볼륨에 남는다. 다음 실행 때 2단계의 `docker compose up -d --wait postgres`를 실행하면 된다.

```sh
docker compose stop postgres
docker compose ps -a
```

컨테이너와 프로젝트 네트워크를 정리하려면 `docker compose down`을 사용할 수 있다. `--volumes` 옵션은 PostgreSQL 데이터까지 삭제하므로, 로컬 DB를 의도적으로 초기화할 때만 사용한다. [Compose down 공식 문서](https://docs.docker.com/reference/cli/docker/compose/down/)

## 막혔을 때

| 증상 | 확인할 것 |
| --- | --- |
| `command not found: docker` | Docker Desktop 설치와 초기 설정을 완료한 뒤 새 터미널에서 `docker version`을 실행한다. |
| `Cannot connect to the Docker daemon` 또는 Testcontainers의 `Could not find a valid Docker environment` | Docker Desktop을 켜고 엔진이 시작될 때까지 기다린 뒤 `docker info`가 성공하는지 확인한다. |
| `port is already allocated` | `.env`의 `DB_PORT`를 비어 있는 포트로 바꾸고 환경 변수를 다시 불러온다. 백엔드도 3단계의 `DB_URL`을 다시 설정해 시작한다. |
| DB가 `healthy`가 되지 않음 | 저장소 루트에서 `docker compose ps -a`와 `docker compose logs --tail=100 postgres`로 상태와 로그를 확인한다. |
| `password authentication failed` | `.env`를 다시 불러왔는지 확인한다. 이미 초기화한 볼륨의 DB 계정 비밀번호는 `.env`만 수정해도 바뀌지 않으므로, 최초 실행 때 설정한 값과 일치하는지 확인한다. |
| `flyway_schema_history` 테이블이 없음 | SQL을 실행하기 전에 Spring Boot가 시작했는지 확인하고, 백엔드 로그에서 Flyway 오류와 `DB_URL`이 가리키는 DB를 확인한다. |
