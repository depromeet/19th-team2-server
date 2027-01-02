# 의사결정 기록

팀에서 정한 것과 그 이유를 남깁니다. 규칙 자체는 해당 문서(architecture · conventions)에 반영하고, 여기에는 **언제 · 무엇을 · 왜** 정했는지만 짧게 적습니다.

## 기록 방법

- 아래 표에 한 줄 추가합니다. 배경이 길면 `NNNN-제목.md` 파일로 따로 쓰고 링크합니다.
- 상태: `확정` · `논의 중` · `폐기`

## 목록

| 날짜 | 결정 | 이유 | 상태 |
|---|---|---|---|
| 2026-11-18 | Kotlin 2.4.21 + Spring Boot 4.1.2 | null 안전성, 코루틴 | 확정 |
| 2026-11-18 | 단일 모듈 · domain - MVC, DDD 모델링 | 가볍게 시작. 헥사고날은 도메인 모델링과 상충, Port 로 파일 증가 | 확정 |
| 2026-11-18 | 인프라 AWS, CI/CD GitHub Actions + Terraform | | 확정 |
| 2026-11-18 | 협업 규칙 · AI 에이전트 설정은 AGENTS.md 로 관리 | Claude Code · Codex 가 같은 규칙을 읽도록 | 확정 |
| 2026-11-20 | JDK 25 | 최신 LTS, 가상 스레드 pinning 해결(JEP 491), 지원 기간 | 확정 |
| 2026-11-20 | DB 는 RDS(RDB), 마이그레이션 Flyway | 핵심 데이터 정합성, RDS 사용 | 확정 |
| 2026-11-20 | 린터 ktlint | Claude · Codex 가 짠 코드를 같은 스타일 기준으로 맞춤 | 확정 |
| 2026-11-20 | Controller 는 DTO 만 반환, Service 는 엔티티 반환 금지 | 엔티티가 API · 계층 밖으로 새지 않게. ArchUnit 테스트로 강제 | 확정 |
| 2026-11-20 | Service 파일 안 data class 금지 | DTO 위치를 dto 패키지로 통일. ArchUnit 테스트로 강제 | 확정 |
| 2026-11-20 | Spring Modulith 로 도메인 경계 검증 · 의존성 맵 자동 생성 | 맵을 코드에서 뽑아 문서와 코드가 어긋나지 않게. 엔티티는 다른 도메인을 ID 로만 참조 | 확정 |
| 2026-11-20 | 도메인 레지스트리(`domains.yaml`) + 영향 범위 문서 자동 생성 | 기획 단계에서 도메인별 영향을 확인하고, 코드가 레지스트리와 어긋나면 테스트로 잡기 위해 | 확정 |
| 2026-11-20 | 응답 형식 `{isSuccess, code, message, result}` (STORIX-BE-2.0 기반) | 클라이언트가 응답 모양 하나만 알면 되게 | 폐기 |
| 2026-11-20 | 성공 코드는 `OK` · `CREATED` 만 | API 별 성공 코드는 수백 개로 늘고 클라이언트가 거의 안 씀 | 확정 |
| 2026-11-20 | 에러 코드는 도메인별 enum, `{도메인}_{사유}` (번호 없음) | 한 enum 을 모든 도메인이 고치면 충돌 · 경계 흐림. 번호는 의미가 없음 | 확정 |
| 2026-11-20 | 비즈니스 예외는 `object` 싱글톤 (스택 트레이스 끔) | 재사용 · 비용 없음. 상세 사유가 필요하면 DynamicException | 확정 |
| 2026-11-20 | detekt 보류 | 1.23.x 가 Kotlin 2.4 · JDK 25 미지원 (우회 설정 필요). 2.0 정식 후 재검토 | 논의 중 |
| 2026-11-21 | DB 엔진 PostgreSQL | 공동 사용량 실시간 합산(`UPDATE ... RETURNING`), 세션 겹침 방지(범위 타입 · `EXCLUDE`), 자정을 넘는 시간대 계산, 잦은 스키마 변경 시 DDL 롤백 | 확정 |
| 2026-11-21 | Spring Modulith 는 도메인 경계 검증 · 맵 생성까지만 | 운영은 어노테이션(`spring-modulith-api`)만, 검증은 테스트에서. 이벤트 저장소는 필요해지면 검토 | 확정 |
| 2026-11-22 | 개발·데모 AWS 인프라는 Terraform, 앱 CI/CD는 GitHub Actions + OIDC + SSM Run Command | 서울의 EC2·RDS PostgreSQL 18 한 벌로 시작. SSH 없이 배포하고, 인프라 변경은 CI 검증 후 로컬 수동 적용. 계정·도메인 미정 값은 예제로 제공하고 배포 기본 비활성화. [구성](../infrastructure.md) | 확정 |
| 2026-11-22 | JDK 공급자는 Eclipse Temurin | 로컬 Gradle toolchain·GitHub Actions·EC2의 JDK 공급자를 통일 | 확정 |
| 2026-11-22 | PostgreSQL 18 버전 사용 | RDS 에서 18 지원 확인 (PR #2 리뷰) | 확정 |
| 2026-11-22 | API 문서는 Swagger (springdoc) | 코드에서 문서를 생성해 API 와 문서가 어긋나지 않게. FE 와 최종 확인 예정. 인증을 붙일 때 운영의 Swagger 경로 접근을 막음 | 확정 |
| 2026-12-15 | REST 컨트롤러에 `@Tag`, 요청 메서드에 `@Operation` 요약 작성 | 앱 개발자가 Swagger에서 API를 기능별로 찾고 호출 목적을 확인할 수 있게 함. ArchUnit으로 누락 검사 | 확정 |
| 2026-12-16 | 기본 타임존은 UTC, 오늘 활동 집계의 기본 시간대는 `Asia/Seoul`| 발생·만료·응답 시각의 전송 형식을 통일 | 확정 |
| 2026-12-16 | 서버가 공통 미션 목록을 관리하고 조회 API로 제공 | 양쪽 앱과 서버가 같은 목록을 사용하도록 조회와 ID 검증의 기준을 통일 | 확정 |
| 2026-12-16 | 공통 응답 형식 `{success, code, message, result}`과 JSON Boolean 필드의 상태명 사용 | FE 연동 전에 성공·오류 응답의 필드명과 Swagger 명세를 맞춤 | 확정 |
| 2026-12-19 | 공통 미션 목록은 enum으로 관리 | 서버 배포 시 확정하는 목록이므로 코드에서 관리하고, 안정적인 ID로 기존 설정과 수행 기록을 유지 | 확정 |
| 2026-12-19 | 업로드 프로필 사진은 CloudFront에서 15분간 캐싱하고 S3 쓰기는 DB 트랜잭션 밖에서 수행 | 객체마다 새 UUID를 사용해 캐시를 재사용할 수 있고, 이미지 처리와 스토리지 응답을 기다리는 동안 DB 커넥션과 행 락 점유 방지 | 확정 |
| 2026-12-19 | 프로필 사진은 단말에서 가공한 뒤 S3 Presigned PUT으로 직접 업로드 | 서버의 이미지 변환 CPU·메모리·업로드 대역폭 사용을 줄이고, 서버는 업로드 권한 발급·파일 확인·프로필 연결만 수행 | 확정 |
| 2026-12-19 | 시각은 `Instant` + `TIMESTAMPTZ` 로 저장 (`BaseTimeEntity` 포함) | `LocalDateTime` / `TIMESTAMP WITHOUT TIME ZONE` 은 JVM 타임존에 따라 저장 값의 의미가 바뀜. 발생 · 만료 시각 테이블과 형식을 통일 (PR #12 리뷰) | 확정 |
| 2026-12-19 | 카카오 로그인은 앱이 받은 access token 을 서버가 `access_token_info` 로 확인하고 `app_id` 를 비교 | 다른 카카오 앱에서 발급한 토큰으로 로그인하는 것을 막음. 카카오 토큰은 저장하지 않음 | 확정 |
| 2026-12-19 | access · refresh token 은 JWT 의 `type` 클레임(`access` · `refresh`)으로 구분하고, refresh token 은 해시를 DB(`refresh_tokens`)에 저장, 재발급 시 교체, 로그아웃은 세션(`sid`) 단위 | Redis 없이 로그아웃 · 교체 즉시 무효화. API 인증은 `type=access` 만 받아 refresh token 을 Bearer 로 쓰지 못함 (STORIX 와 같은 방식) | 확정 |
| 2026-12-19 | 개발 프로필 사진용 비공개 S3와 서명 조회 전용 CloudFront는 Terraform으로 관리하며 서명 개인 키는 SSM에 저장 | EC2 역할 권한과 캐시 정책을 관리하고 Spring Boot 외부 설정으로 기존 인스턴스에 연결 | 확정 |
| 2026-12-19 | AWS 배포 환경의 앱 비밀값은 Parameter Store의 환경별 SecureString으로 관리, RDS 관리형 비밀번호는 Secrets Manager 사용 | 비밀값을 Terraform 상태와 서버 설정 파일에 보관할 필요를 없애고, RDS 비밀번호 관리 기능을 유지. [구성](../infrastructure.md#애플리케이션-비밀값-관리) | 확정 |
| 2026-12-19 | 회원 탈퇴는 소셜 연결 끊기를 먼저 하고 성공해야 계정을 지움, 데이터는 FK `ON DELETE CASCADE` 로 즉시 삭제 | 계정을 먼저 지우면 끊기 실패 시 우리 쪽 기록 없이 카카오 연결만 남음. 실패 시 사용자가 다시 시도할 수 있음 | 확정 |
| 2026-12-26 | 로그는 stdout 한 줄 JSON(`prod`)으로 내보내고, 요청 상관키 `traceId` · `endpoint` · `httpMethod` · `userId` 는 MDC 로 자동 부착, 검색할 값은 `kv()` 로 남김. `traceId` 는 Micrometer Tracing(OpenTelemetry)의 trace ID 를 씀 | 수집기에서 필드로 검색하고 요청 하나의 로그를 `traceId` 로 묶기 위함. OTel trace ID 를 쓰면 Grafana 에서 로그와 trace 를 같은 값으로 찾음. 리소스 ID 는 MDC 키로 따로 넣지 않음(`endpoint` 경로에는 그대로 남음). [로깅 전략](../logging.md) | 확정 |
| 2026-12-26 | 모니터링은 메인 EC2 의 Grafana Alloy 가 앱 지표 · journald 로그 · OTLP trace 를 Grafana Cloud(free, pauz 전용 스택)로 push. Alloy 는 user data 로 설치하고, Grafana Cloud 주소 · 사용자 ID · 토큰은 Parameter Store 에서 시작할 때 읽음 | 별도 모니터링 서버 없이 free 한도 안에서 운영. 서버 인바운드 포트를 열지 않음. 설치는 기존 부팅 방식과 같게 두고, 연결값은 Parameter Store 에 둬서 바꿀 때 EC2 교체 없이 재시작으로 반영. 수집 설정 변경이 잦아지면 SSM Association 으로 옮김. [모니터링](../monitoring.md) | 확정 |
| 2026-12-26 | `prod` 의 actuator 는 `127.0.0.1:9100` 관리 포트로 분리하고, 배포 health 체크는 메인 포트 `/readyz`(readiness + DB) 사용 | Caddy 가 8080 전체를 외부로 넘겨 지표가 공개되는 것을 막음 | 확정 |
| 2026-12-26 | 알림은 저장소의 룰 파일을 Grafana 프로비저닝 API 로 적용하고, 데이터가 10분 이상 끊기면 "메인 서버 응답 없음" 으로 알림. 나머지 룰은 NoData 를 정상으로 봄 | 룰 변경 이력을 코드로 남기고, 서버 · 수집기 장애를 한 룰로 알려 중복 알림을 막음 | 확정 |
| 2026-12-27 | 알림 채널은 Discord. webhook 주소는 Parameter Store 에 두고, 적용 스크립트가 연락처와 `service=pauz` 알림 경로를 룰과 함께 프로비저닝 | 팀 소통 채널이 Discord 이고, 채널 설정도 룰처럼 코드로 남김 | 확정 |
| 2026-12-26 | 서버 정상 여부는 Grafana Cloud Synthetic Monitoring 이 외부에서 `/readyz` 를 1분마다 호출해 판단하고, 지표는 push 로 보냄 | 사용자와 같은 경로로 EC2 · Caddy · 인증서 · DNS · DB 장애를 알 수 있음(장애 후 약 4~5분). Grafana Cloud 가 지표를 직접 수집하는 방식은 지표 경로를 외부에 공개해야 하고 서버 장애 판단도 덜 정확함 | 확정 |
