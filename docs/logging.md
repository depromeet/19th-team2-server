# 로깅 전략

로그를 남길 때 레벨을 고르는 기준, 요청마다 자동으로 붙는 상관키, 출력 형식을 정리합니다.

## 로그 레벨

운영(`prod` 프로필) 루트 레벨은 `INFO` 입니다. `DEBUG` 는 로컬 · 테스트에서 패키지별로 켜서 씁니다.

| 레벨 | 언제 | 예 |
|---|---|---|
| `DEBUG` | 개발 · 문제 진단용 상세 흐름 | 내부 객체 상태, 매개변수 값, 요청 · 응답 상세 |
| `INFO` | 정상 동작의 주요 이벤트 | 서버 시작 · 종료, 로그인 · 탈퇴 완료 같은 주요 비즈니스 처리의 완료 |
| `WARN` | 잠재적 문제지만 요청 처리에는 큰 지장이 없음 | 사용자 입력 오류, 만료 · 위조 토큰(4xx), 재시도로 복구된 일시 오류, try-catch 로 삼킨 부수 기능 실패(사진 정리 · Apple revoke 실패), fallback 발동 |
| `ERROR` | 사람이 확인해야 하는 치명적 문제 | 예상 못 한 예외(500), 외부 연동 장애(502), 설정 · 자격증명 오류(OAuth `invalid_client`, Apple 개인 키), DB 접근 실패, OOM, 재시도를 다 쓰고 최종 실패해 데이터가 유실된 경우 |

- 4xx 는 `WARN`, 5xx 는 `ERROR` 로 한 번만 남깁니다. 예외를 던지는 쪽에서 같은 내용을 또 찍지 않습니다.
  - MVC 예외는 `GlobalExceptionHandler` 가 남깁니다.
  - 토큰이 없거나 만료 · 위조된 요청은 보안 필터 체인에서 끝나므로 `SecurityConfiguration` 의 인증 실패 처리(`authenticationEntryPoint`)가 `WARN` 으로 남깁니다. 토큰 내용은 남기지 않고 예외 종류만 `reason` 으로 남깁니다.
- 반복 횟수 자체가 중요한 값(대량 처리 건수 등)은 로그를 줄마다 남기지 않고 지표(metric)로 봅니다.
- 토큰 · 비밀번호 · 키 · 인가 코드 같은 비밀값과 개인정보는 로그에 남기지 않습니다. 계정은 `accountId` 로만 남깁니다.

## 상관키 (MDC)

요청마다 아래 키가 MDC 에 자동으로 들어갑니다. 코드에서 직접 넣지 않습니다.

| 키 | 넣는 곳 | 값 |
|---|---|---|
| `traceId` · `spanId` | Micrometer Tracing (OpenTelemetry) | 요청마다 여는 OTel trace 의 ID. 앱이 W3C `traceparent` 헤더를 보내면 그 trace 를 이어 씁니다. `MdcContextFilter` 가 응답 헤더 `X-Trace-Id` 로 돌려줍니다 |
| `endpoint` · `httpMethod` | `MdcContextFilter` (`global/logging`) | 요청 경로와 HTTP 메서드 |
| `userId` | `UserIdMdcFilter` (`auth/config`) | JWT 인증을 통과한 요청의 계정 ID. 로그인 · 재발급처럼 인증 전 요청에는 없습니다 |

- trace 는 모든 요청에서 만듭니다(`management.tracing.sampling.probability: 1.0`). 로그의 `traceId` 로 Grafana 에서 같은 trace 를 찾을 수 있습니다. trace 를 Grafana Cloud 로 내보내는 설정은 [모니터링](monitoring.md)을 봅니다.
- `MdcContextFilter` 는 trace 를 여는 `ServerHttpObservationFilter` 바로 뒤, Spring Security 필터보다 앞에서 실행합니다. 그래서 인증 실패 · 예외 처리 로그에도 키가 붙습니다.
- 트레이싱이 꺼져 있으면 `MdcContextFilter` 가 `traceId` 를 직접 만듭니다. 요청 헤더 `X-Trace-Id` 가 `[A-Za-z0-9_-]{1,64}` 형식이면 그 값, 아니면 새 32자리 hex 입니다.
- Spring Security 관찰(`spring.security`)은 요청마다 구간이 여러 개 생겨 끕니다.
- `UserIdMdcFilter` 는 보안 필터 체인 안에서 `BearerTokenAuthenticationFilter` 바로 뒤에 둡니다. 빈으로 등록하면 서블릿 필터로 한 번 더 걸리므로 `SecurityConfiguration` 에서만 만듭니다.
- 앱이 `traceparent` 를 보내거나 응답의 `X-Trace-Id` 를 남기면 앱 로그와 서버 로그를 같은 값으로 찾을 수 있습니다.
- 리소스 ID(미션 ID · 제한 ID 등)는 MDC 키로 따로 넣지 않습니다. 요청 단위 값은 `traceId` 로 묶입니다.
- `endpoint` 는 실제 요청 경로라 경로에 있는 ID 가 그대로 남고, 모니터링을 켜면 Grafana Cloud 로도 전송됩니다. 경로의 ID 는 비밀값이 아니어서 디버깅을 위해 그대로 둡니다. 경로에 토큰 · 개인정보가 들어가는 API 는 만들지 않습니다.

## 로그에 필드 추가하기

검색할 값은 메시지 문자열에 이어 붙이지 않고 `StructuredArguments.kv()` 로 넘깁니다. prod JSON 에서는 최상위 필드가 되고, 콘솔 텍스트에서는 `key=value` 로 찍힙니다.

```kotlin
import net.logstash.logback.argument.StructuredArguments.kv

log.info("카카오 로그인 완료 {} {}", kv("accountId", accountId), kv("hasProfile", hasProfile))
// 콘솔: 카카오 로그인 완료 accountId=1 hasProfile=false
// JSON: {"message":"카카오 로그인 완료 accountId=1 hasProfile=false","accountId":1,"hasProfile":false, ...}
```

> MDC 는 요청 전체에 퍼뜨릴 값, `kv()` 는 로그 한 줄에 붙일 값입니다.

## 출력 형식

`src/main/resources/logback-spring.xml` 에서 프로필별로 정합니다.

| 프로필 | 형식 | 비고 |
|---|---|---|
| `prod` 외 (로컬 · 테스트) | Spring Boot 기본 콘솔 텍스트 | `logging.pattern.level` 로 레벨 옆에 `[traceId,spanId]` 를 찍습니다 |
| `prod` | 한 줄 JSON (`LogstashEncoder`) | MDC 키와 `kv()` 값이 최상위 필드가 되고, 값이 없으면 필드가 빠집니다. 배너는 끕니다 |

prod JSON 예시:

```json
{
  "@timestamp": "2026-12-26T04:48:05.067Z",
  "level": "WARN",
  "logger_name": "com.depromeet.team2.global.exception.GlobalExceptionHandler",
  "message": ">>> [Http] 처리 실패 code=AUTH_INVALID_TEMP_CODE status=401 ...",
  "traceId": "89e080c08935671fa6bf3f39de58aeaa",
  "spanId": "70cc60d7bd6c6bb5",
  "endpoint": "/api/v1/auth/temporary-login",
  "httpMethod": "POST",
  "userId": "1",
  "app": "pauz-api",
  "env": "dev"
}
```

- 시각은 UTC 입니다. `app` 은 `pauz-api` 로 고정하고, `env` 는 `APP_DEPLOYMENT_ENV` 값입니다.
- 예외는 `stack_trace` 필드에 한 줄로 들어갑니다.
- 앱은 stdout 으로만 씁니다. 서버에서는 systemd 가 journald 로 받고, Alloy 가 읽어 Grafana Cloud Loki 로 보냅니다. [모니터링](monitoring.md)

## 인증 로그

카카오 · Apple 로그인과 탈퇴 연동이 끝나면 `INFO` 로 남깁니다. 실패는 `GlobalExceptionHandler` 가 남깁니다.

| 메시지 | 필드 |
|---|---|
| `카카오 로그인 완료` · `Apple 로그인 완료` | `accountId` · `hasProfile` |
| `카카오 연결 끊기 완료` · `카카오 연결이 이미 끊긴 계정` | `accountId` |
| `Apple 토큰 revoke 완료` | `accountId` |
| `소셜 계정 탈퇴 완료` | `accountId` · `loginIssuer` |
