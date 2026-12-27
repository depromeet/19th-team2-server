# 개발 환경

## 기술 스택

| 항목 | 버전 · 선택 | 비고 |
|---|---|---|
| 언어 | Kotlin 2.4.21 | |
| 프레임워크 | Spring Boot 4.1.2 (Web MVC) | |
| JDK | Eclipse Temurin 25 | Gradle toolchain 은 `ADOPTIUM` 으로 지정. 없으면 자동으로 받음 (foojay) |
| 빌드 | Gradle 9.9.1 · Kotlin DSL | 래퍼(`./gradlew`) 사용, 따로 설치 불필요 |
| 코루틴 | kotlinx-coroutines 1.10.2 (core · reactor) | Spring Boot 가 버전 관리. MVC 컨트롤러 · 서비스에서 `suspend` 사용 가능 |
| ORM | Spring Data JPA | `plugin.jpa` · `allOpen` 적용 |
| 마이그레이션 | Flyway | `src/main/resources/db/migration` |
| DB | PostgreSQL 18 (운영 AWS RDS) | 로컬은 Docker Compose, 테스트는 Testcontainers 로 같은 PostgreSQL 을 씁니다 |
| 도메인 경계 | Spring Modulith 2.1.1 | 운영은 `spring-modulith-api`(어노테이션만), 검증 · 맵 생성은 테스트(`spring-modulith-starter-test`)에서만 돕니다. [architecture.md](architecture.md#도메인-경계-spring-modulith) |
| API 문서 | springdoc-openapi 3.2.0 (Swagger UI) | 3.2.0 이 Spring Boot 4.1.x 용이고 3.2.1 부터 Boot 4.2.x 용이라, Boot 를 올릴 때 함께 올립니다. `global/config/SwaggerConfig` |
| 린터 | ktlint 1.8.0 | [code.md](conventions/code.md#린터--포매터) |
| 인프라 · CI/CD | AWS · GitHub Actions · Terraform | 파일 구조·설정값의 위치는 [인프라 구성](infrastructure.md) 참고. 미정 값은 placeholder로 제공 |

## 로컬 실행

Docker 가 켜져 있어야 합니다. 처음 한 번 `.env.example` 을 `.env` 로 복사합니다. (`.env` 는 커밋하지 않습니다)

```bash
cp .env.example .env
export APP_DEPLOYMENT_ENV=dev
export AUTH_JWT_SECRET_BASE64="$(openssl rand -base64 32)"
export KAKAO_APP_ID=123456   # 카카오 개발자 콘솔 > 앱 > 앱 ID
read -rs KAKAO_ADMIN_KEY      # 실행 후 어드민 키를 붙여 넣고 Enter (셸 기록에 남지 않음)
export KAKAO_ADMIN_KEY
./gradlew bootRun
curl localhost:8080/actuator/health   # {"status":"UP"}
```

- API 문서: http://localhost:8080/swagger-ui/index.html (JSON 은 `/v3/api-docs`)
  - 서버 주소는 상대 경로(`/`)로 고정했습니다. 비워 두면 springdoc 이 절대 URL 을 만드는데, HTTPS 프록시(Caddy) 뒤에서는 `http://` 로 잡혀 Swagger 의 요청이 막힙니다.
  - 태그(컨트롤러)와 API 는 이름 · 경로순으로 정렬합니다. (`springdoc.swagger-ui.tags-sorter` · `operations-sorter`)
  - 임시 계정을 등록한 뒤 `POST /api/v1/auth/temporary-login`에 코드 원문을 보냅니다. 응답의 `result.accessToken`을 Swagger의 Authorize에 입력하면 `/api/v1/me/profile`을 호출할 수 있습니다.

- `bootRun` 이 `compose.yaml` 의 PostgreSQL 컨테이너를 자동으로 띄우고 접속 정보도 자동으로 연결합니다 (`spring-boot-docker-compose`). 따로 DB 를 설치하거나 설정할 필요가 없습니다.
- 로컬 DB 계정은 `.env` 의 `POSTGRES_DB` · `POSTGRES_USER` · `POSTGRES_PASSWORD` 로 정합니다. `compose.yaml` 에는 기본값이 없어서 `.env` 가 없으면 DB 가 뜨지 않습니다.
  - DB 는 처음 만들 때의 계정으로 초기화되고 데이터가 남습니다. `.env` 값을 바꿨다면 `docker compose down -v` 로 기존 DB 를 지운 뒤 다시 실행합니다. (로컬 데이터가 사라집니다)
- DB 클라이언트로 붙을 때: `localhost:5432` (`127.0.0.1` 에만 열려 있음) / 계정은 `.env` 값
- 테스트(`./gradlew test`)는 Testcontainers 가 PostgreSQL 컨테이너를 따로 띄워서 씁니다. 테스트에서 DB 가 필요하면 `@Import(TestcontainersConfiguration::class)` 를 붙입니다.
- 이미지 버전(`postgres:18`)은 `compose.yaml` · `TestcontainersConfiguration` 두 곳에 있습니다. RDS 버전과 맞춰 함께 바꿉니다.

IntelliJ 에서는 Project SDK 를 Eclipse Temurin 25 로 맞춥니다.

## 카카오 로그인

1. 앱이 카카오 SDK 로 로그인해 받은 **카카오** access token 을 `POST /api/v1/auth/login/kakao` 의 `kakaoAccessToken` 으로 보냅니다. 응답으로 받은 우리 서버 토큰을 이후 모든 API 에 씁니다.
2. 서버는 카카오 [토큰 정보 보기](https://developers.kakao.com/docs/latest/ko/kakaologin/rest-api#get-token-info)(`GET /v1/user/access_token_info`)로 토큰을 확인합니다. 응답의 `app_id` 가 `KAKAO_APP_ID` 와 다르면 거절합니다. 카카오 토큰은 저장하지 않습니다.
3. `member_accounts('kakao', 카카오 회원번호)` 를 찾고, 처음이면 만듭니다. 응답으로 access token(1시간) · refresh token(30일) · `hasProfile` 을 줍니다.
4. `hasProfile` 이 `false` 면 앱이 온보딩을 진행하고 `POST /api/v1/me/profile` 로 가입을 마칩니다.

- refresh token 은 로그인 세션(`sid`)마다 현재 토큰 하나를 DB(`refresh_tokens`)에 SHA-256 해시로 저장합니다. `POST /api/v1/auth/reissue` 는 쓴 토큰을 지우고 같은 세션으로 새로 발급하고(교체), `POST /api/v1/auth/logout` 은 그 세션을 통째로 끝냅니다. 같은 세션의 재발급 · 로그아웃은 `pg_advisory_xact_lock` 으로 하나씩 처리합니다.
- 탈퇴(`DELETE /api/v1/me`)는 카카오 계정이면 어드민 키로 [연결 끊기](https://developers.kakao.com/docs/ko/kakaologin/rest-api#unlink)(`POST /v1/user/unlink`)를 먼저 하고, 성공하면 계정을 지웁니다. 프로필 · 앱 제한 · 미션 설정 · 수행 기록 · refresh token 은 FK `ON DELETE CASCADE` 로 함께 지워지고, 업로드한 프로필 사진은 커밋 후 저장소에서 지웁니다. 연결 끊기가 실패하면 `502 AUTH_KAKAO_UNLINK_FAILED` 로 탈퇴하지 않으며, 이미 끊긴 사용자(`-101`)는 성공으로 봅니다.
- 카카오 호출은 `RestClient` + `@HttpExchange` 인터페이스(`auth/client/KakaoApiClient`)로 합니다. 연결 3초 · 응답 5초 시간 제한이 있고, 카카오 장애 · 시간 초과는 `502 AUTH_KAKAO_UNAVAILABLE` 입니다.

## 임시 계정 등록

소셜 로그인으로 전환하기 전까지 개발·테스트·운영 환경에서 임시 로그인을 제공합니다. Flyway가 적용된 해당 환경의 DB에 계정을 등록합니다. 로그인 코드는 난수로 만들고 DB에는 SHA-256 해시만 저장합니다. 아래 예시는 로컬 Docker DB에 `tester`를 등록합니다.

```bash
TEMP_LOGIN_CODE="$(openssl rand -hex 24)"
TEMP_LOGIN_HASH="$(printf '%s' "$TEMP_LOGIN_CODE" | openssl dgst -sha256 -r | cut -d ' ' -f 1)"

docker compose exec -T postgres \
  sh -c 'exec psql -U "$POSTGRES_USER" -d "$POSTGRES_DB" -v ON_ERROR_STOP=1 "$@"' sh \
  -v login_alias=tester -v login_hash="$TEMP_LOGIN_HASH" <<'SQL'
SET TIME ZONE 'UTC';
INSERT INTO member_accounts (login_issuer, login_subject, temporary_code_hash, created_at, updated_at)
VALUES ('temporary', :'login_alias', :'login_hash', now(), now())
ON CONFLICT (login_issuer, login_subject) DO UPDATE
SET temporary_code_hash = EXCLUDED.temporary_code_hash, updated_at = EXCLUDED.updated_at;
SQL
```

로그인 요청의 `code`에는 `TEMP_LOGIN_CODE`를 사용합니다. 기존 별칭으로 다시 등록하면 그 계정의 코드가 교체되고 프로필이 유지됩니다.

## 설정 파일

- `src/main/resources/application.yaml`: 공통 설정
  - `spring.jpa.hibernate.ddl-auto: validate`: 스키마는 Flyway 가 관리
  - `spring.jpa.open-in-view: false`
  - `springdoc.writer-with-order-by-keys`: API 문서 JSON 의 키(경로 · 스키마 · 필드)를 이름순으로 고정. 출력 순서가 항상 같아 스펙 비교 · 코드 생성 시 순서 차이가 생기지 않습니다
  - `springdoc.swagger-ui`: Swagger UI 정렬 옵션
  - `app.cors.allowed-origins`: 허용할 프론트 origin 목록. 공개되는 값이라 yaml 에 바로 적습니다
- `src/main/resources/application-prod.yaml`: 운영(RDS) 접속 정보를 환경 변수로 받습니다. `SPRING_PROFILES_ACTIVE=prod` 로 실행합니다. actuator 는 `127.0.0.1:9100` 으로 옮기고, health 체크는 메인 포트의 `/readyz` 를 씁니다. 로컬은 `localhost:8080/actuator/health` 그대로입니다.
- `src/main/resources/logback-spring.xml`: 로그 출력 형식. `prod` 는 한 줄 JSON, 그 외 프로필은 콘솔 텍스트입니다. 기준은 [로깅 전략](logging.md)을 봅니다.
- `src/main/resources/default-avatars.json`: 기본 이미지의 `avatarId`와 `avatarUrl`을 관리합니다. 목록에서 선택 가능한 첫 이미지를 새 프로필에 배정합니다. `selectable: false` 항목은 기존 프로필에서 계속 조회됩니다. 이미지 경로는 `app.member.default-avatar-base-url`을 기준으로 공개 HTTPS 주소로 변환합니다. 이 설정은 `AVATAR_IMAGE_BASE_URL`이 있으면 해당 주소를 사용하고, 기본값은 `https://api.pauz.cloud`입니다.
- `mission/entity/Mission.kt`: enum으로 공통 미션의 `id`와 `title`을 관리합니다. 로그인한 앱은 프로필 생성 전에도 `GET /api/v1/missions`에서 enum 선언 순서대로 각 미션의 `missionId`와 `title`을 조회할 수 있습니다. 프로필 생성 후에는 `GET /api/v1/me/mission-settings`의 `disabledMissionIds`로 각 미션의 상태를 표시합니다. 설정 조회는 현재 카탈로그에 있는 미션의 ID만 반환하며, 같은 카탈로그로 설정 변경과 신규 수행 기록의 ID를 검증합니다. API의 `missionId`와 DB에는 enum의 `id`를 사용하므로 배포한 미션의 ID는 유지합니다. 목록 변경은 다음 서버 배포에 반영됩니다.

## 타임존

서버 기본 타임존은 `UTC`로 고정합니다. 로그 시각과 `LocalDate`·`LocalTime` 계산의 기준을 맞추기 위해서입니다.

- 시각(생성 · 수정 · 발생 · 만료)은 `Instant` + `TIMESTAMPTZ` 로 저장합니다. JVM 타임존과 관계없이 같은 순간으로 저장됩니다. `BaseTimeEntity` 의 `createdAt` · `updatedAt` 도 `Instant` 입니다.
- 새 테이블의 시각 컬럼은 `TIMESTAMPTZ` 로 만들고, 엔티티 · 쿼리에서 `LocalDateTime` 을 쓰지 않습니다.

- `GET /api/v1/me/activity-counts`의 `timeZone`이 생략되거나 빈 값이면 요청 기본값인 `Asia/Seoul`을 사용합니다. IANA 시간대를 지정하면 해당 시간대의 오늘을 집계합니다.
- 프로필 이미지 미참조 업로드 정리 작업은 UTC 기준 매일 18:30(한국 시각 다음 날 03:30)에 실행합니다.
- 실행: `Team2ServerApplication.kt` 의 `main()` 에서 Spring 을 띄우기 전에 고정합니다.
- 테스트: 테스트는 `main()`을 거치지 않으므로 `build.gradle.kts`에서 `-Duser.timezone=UTC`를 지정합니다.
- 기존 `created_at`·`updated_at`(`TIMESTAMP WITHOUT TIME ZONE`)은 `V7` 이 `TIMESTAMPTZ` 로 바꿉니다. 운영 DB 에는 기존 데이터가 없어 값 보정은 하지 않습니다. 로컬 DB 는 `docker compose down -v` 로 정리한 뒤 실행합니다.

## 환경 변수

비밀값은 코드 · yaml에 넣지 않습니다. 로컬 실행과 테스트에서는 환경 변수를 사용하고, AWS 배포 시에는 시작 스크립트가 DB 비밀번호를 Secrets Manager에서, JWT 서명 키를 Parameter Store에서 읽어 환경 변수로 전달합니다. 로컬 `.env`는 커밋하지 않습니다(`.gitignore`). [AWS 비밀값 관리](infrastructure.md#애플리케이션-비밀값-관리)를 참고합니다.

| 변수 | 용도 | 상태 |
|---|---|---|
| `DB_URL` | RDS 접속 URL (예: `jdbc:postgresql://{RDS 엔드포인트}:5432/team2`) | `prod` 필수 |
| `DB_USERNAME` | RDS 계정 | `prod` 필수 |
| `DB_PASSWORD` | RDS 비밀번호 | `prod` 필수 |
| `SPRING_PROFILES_ACTIVE` | 운영은 `prod` | 운영 필수 |
| `APP_DEPLOYMENT_ENV` | `dev`·`test`·`prod` 중 하나. Spring 프로필과 별도 | 시작 시 필수 |
| `AUTH_JWT_SECRET_BASE64` | 32바이트 이상인 서명 키를 Base64로 인코딩한 값. 환경별로 다른 키 사용 | 시작 시 필수 |
| `AUTH_JWT_ISSUER` | JWT 발급자 | 기본값 `team2-server-${APP_DEPLOYMENT_ENV}` |
| `KAKAO_APP_ID` | 카카오 개발자 콘솔의 앱 ID(숫자). 로그인한 카카오 토큰이 우리 앱에서 발급됐는지 비교합니다. 비밀값은 아닙니다 | 시작 시 필수 |
| `KAKAO_ADMIN_KEY` | 카카오 개발자 콘솔의 어드민 키. 탈퇴할 때 카카오 연결 끊기(unlink)에 씁니다. **비밀값**이라 커밋하지 않고 로그에도 남기지 않습니다 | 시작 시 필수 |

## 프로필 사진 저장소 연결

기본 이미지 목록은 `GET /api/v1/profile-avatars`에서 조회합니다. 프로필 사진은 단말에서 긴 변 1,024px 이하, 5MiB 이하의 JPEG로 변환하고 EXIF 등 개인정보를 포함한 메타데이터를 제거한 뒤 S3로 직접 올립니다. 업로드 저장소를 켜지 않은 환경은 유효한 업로드 요청에 `503 MEMBER_AVATAR_STORAGE_UNAVAILABLE`을 반환합니다.

### 단말 업로드 흐름

1. 변환한 JPEG 바이트 수(`contentLength`)와 해당 바이트의 SHA-256을 표준 Base64로 인코딩한 값(`checksumSha256`)을 JSON으로 `POST /api/v1/me/profile/avatar/uploads`에 보냅니다. 로그인 및 프로필 생성이 필요합니다. 응답(`201`)의 `result`에는 `uploadId`, `uploadUrl`, `headers`, `uploadUrlExpiresAt`(5분), `completeBy`(그 후 10분)가 포함됩니다.
2. `uploadUrl`에 JPEG 바이트를 본문으로 `PUT`합니다. 응답의 `headers`를 모두 그대로 사용합니다. `Content-Length`는 HTTP 클라이언트가 동일한 바이트 수로 설정하면 됩니다. S3에는 백엔드의 JWT를 보내지 않습니다. S3는 서명된 JPEG 타입, 크기, SHA-256과 `If-None-Match: *`를 확인합니다. 재시도 시 S3가 `412`를 반환하면 이미 해당 객체가 존재하므로 완료 요청으로 확인할 수 있습니다.
3. S3 업로드가 완료되면 `POST /api/v1/me/profile/avatar/uploads/{uploadId}/complete`를 요청합니다. 요청 본문은 없습니다. 응답(`200`)의 `result`에는 새로운 `avatarId`, CloudFront 서명 조회 URL 및 기존 프로필 정보가 있습니다. 현재 프로필에 이미 반영된 동일 요청은 재전송할 수 있습니다. 이후 교체된 사진의 완료 요청은 `409 MEMBER_AVATAR_UPLOAD_ALREADY_COMPLETED`를 반환합니다.

서버는 완료 시 S3 HEAD로 업로드 크기·타입·SHA-256을 확인하고 최대 64KiB의 JPEG 헤더만 읽어 형식과 크기를 확인합니다. 전체 이미지 디코딩, 리사이징과 메타데이터 제거는 단말이 담당합니다. 발급과 완료 API는 같은 로그인 계정에서 요청해야 하며, Presigned URL과 헤더는 만료 전에 외부로 공유하지 않습니다. 직접 업로드 완료 시 파일 확인과 이전 객체 삭제는 프로필 교체 트랜잭션 밖에서 수행합니다. 교체가 커밋되면 이전 객체를 삭제하고, DB 롤백 시 새 객체를 유지해 완료 요청을 재시도할 수 있습니다. 24시간이 지난 미참조 객체와 만료 후 24시간이 지난 업로드 요청은 매일 정리합니다.

| 환경 변수 | 값 |
|---|---|
| `AVATAR_UPLOADS_ENABLED` | AWS 이미지 저장소를 연결할 때 `true` |
| `AVATAR_AWS_REGION` | S3 버킷과 Parameter Store의 AWS 리전 |
| `AVATAR_UPLOADS_BUCKET` | 비공개 이미지 S3 버킷 이름 |
| `AVATAR_IMAGE_BASE_URL` | CloudFront 배포의 HTTPS 주소 |
| `AVATAR_CLOUDFRONT_PUBLIC_KEY_ID` | 업로드 경로에 연결한 신뢰 키 그룹의 공개 키 ID |
| `AVATAR_SIGNING_KEY_PARAMETER` | RSA-2048 개인 키의 PKCS#8 DER를 Base64로 인코딩해 저장한 Parameter Store `SecureString` 이름 |

EC2 배포에서 시작 스크립트는 `AVATAR_AWS_REGION`과 `AVATAR_SIGNING_KEY_PARAMETER`를 자동으로 설정합니다. 개발 환경의 개인 키 경로는 기본적으로 `/team2/dev/secrets/AVATAR_SIGNING_KEY`입니다. 개발 환경은 [Terraform 사진 저장소 설정](infrastructure-setup.md#프로필-사진-저장소-설정)의 `avatar_application_properties` 출력을 기존 EC2의 Spring Boot 외부 설정으로 전달합니다. 서버는 실행 역할로 지정한 SSM 파라미터를 시작할 때 읽습니다. 실행 역할에는 해당 파라미터의 `ssm:GetParameter`와 `kms:Decrypt`, `avatars/uploads/*`에 대한 `s3:PutObject`, `s3:GetObject`, `s3:DeleteObject`, `avatars/uploads/` 및 그 하위 접두사의 `s3:ListBucket` 권한이 필요합니다. S3 PUT 서명은 같은 실행 역할의 자격 증명으로 발급합니다. SSE-KMS를 사용한다면 업로드와 HEAD 체크섬 조회에 필요한 KMS 권한도 부여합니다. CloudFront는 OAC로 비공개 버킷을 읽고, `/avatars/uploads/*` 경로에 신뢰 키 그룹을 연결해 서명 조회를 요구합니다. [S3 Presigned URL](https://docs.aws.amazon.com/AmazonS3/latest/userguide/using-presigned-url.html) · [CloudFront 서명 URL](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/private-content-signed-urls.html)

브라우저에서도 S3 직접 업로드를 지원하는 환경이라면 비공개 버킷의 CORS에 해당 웹 origin, `PUT` 메서드와 `content-type`, `content-length`, `cache-control`, `if-none-match`, `x-amz-checksum-sha256` 헤더를 허용합니다. 네이티브 앱에는 브라우저 CORS 설정이 적용되지 않습니다.

### CloudFront 이미지 캐싱

`/avatars/uploads/*`의 CloudFront 캐시 동작에 다음 설정을 적용합니다.

- 캐시 정책의 최소 TTL은 0초, 기본 TTL은 0초, 최대 TTL은 900초로 설정합니다. 새 S3 객체의 `Cache-Control: max-age=0, s-maxage=900, must-revalidate`에 따라 엣지에서 15분간 캐싱합니다.
- 캐시 키에는 헤더·쿠키·쿼리 문자열을 포함하지 않고 이미지 경로를 사용합니다. 신뢰 키 그룹의 서명 검증은 캐시 적중 시에도 적용됩니다.
- 응답 헤더 정책에서 클라이언트에 전달하는 `Cache-Control`을 `private, no-store`로 덮어쓰고 `X-Content-Type-Options: nosniff`를 설정합니다. 프로필 사진의 서명 조회 URL 유효 기간은 15분입니다. [CloudFront 캐시 정책](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/cache-key-understand-cache-policy.html) · [응답 헤더 정책](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/modifying-response-headers.html)
- 기존 S3 객체에는 이전 `no-store` 메타데이터가 남아 있습니다. 기존 사진에도 캐싱을 적용하려면 S3에서 해당 객체의 메타데이터를 교체하면서 `Content-Type`과 다른 메타데이터를 보존하고 새 `Cache-Control`을 지정합니다.
- 사진 교체 후 기존 서명 URL은 만료 시점까지 캐시에서 조회될 수 있습니다. 즉시 제거가 필요한 경우 해당 객체 경로의 CloudFront 캐시 무효화를 실행합니다.

## 알아둘 것: ktlint 와 Kotlin 버전

`build.gradle.kts` 에 ktlint 용 우회 설정이 있습니다. 지우면 ktlint 가 깨집니다.

- Spring 의존성 관리 플러그인이 모든 configuration 의 Kotlin 을 2.4.21 로 올립니다. ktlint 는 내장 Kotlin 컴파일러(2.2.21)로 돌아야 해서 ktlint configuration 만 되돌립니다.
- ktlint 버전을 올릴 때는 그 버전의 내장 Kotlin 버전으로 이 값도 같이 바꿉니다.
