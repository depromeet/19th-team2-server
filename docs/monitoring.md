# 모니터링

앱 지표 · 로그 · trace 를 Grafana Cloud(free)로 모으고, 저장소의 룰로 알림을 보냅니다.
로그 레벨 · 상관키 기준은 [로깅 전략](logging.md)을 봅니다.

## 구조

```text
EC2 (메인 서버)
├── team2-server (Spring)
│   ├── 127.0.0.1:8080        API, /readyz · /livez  ← Caddy(HTTPS) 가 외부 요청을 넘김
│   ├── 127.0.0.1:9100        actuator (/actuator/prometheus · /actuator/health), 서버 안에서만 접근
│   └── stdout (JSON 로그)     → journald
└── alloy
    ├── 지표   앱의 지표 경로(/actuator/prometheus)를 60초마다 읽음 ─┐
    ├── 로그   journald 의 team2-server.service 를 읽음 ───────────┼─ push → Grafana Cloud
    └── trace  127.0.0.1:4318 (OTLP) 로 앱이 보낸 trace 를 받음 ───┘     (Prometheus · Loki · Tempo)

Grafana Cloud Synthetic Monitoring (서울 · 도쿄)
└── 1분마다 https://api.pauz.cloud/readyz 호출 → 결과를 Grafana Cloud Prometheus 에 기록
```

- 지표 · 로그 · trace 는 **push** 입니다. Alloy 가 같은 서버에서 읽어 Grafana Cloud 로 보냅니다. 서버에 들어오는 포트를 새로 열지 않습니다.
- `/actuator/prometheus` 는 앱이 지금 지표 값을 Prometheus 형식으로 보여 주는 경로일 뿐이고, EC2 에 Prometheus 를 설치하지 않습니다. 지표를 저장 · 조회하는 Prometheus 와 Loki · Tempo · Grafana 는 모두 Grafana Cloud 의 free 스택에 있습니다. EC2 에는 전송이 막혔을 때 다시 보낼 Alloy 의 작은 버퍼(`/var/lib/alloy/data`)만 남습니다.
- 서버가 살아 있는지는 지표가 아니라 **외부 health 체크**로 봅니다. 아래 [서버 정상 여부](#서버-정상-여부)를 봅니다.
- 라벨: 지표는 `job="pauz"` 와 앱이 붙이는 `application="team2-server"` · `env`, 로그는 `job="pauz"` · `env` 입니다.

## 앱 설정

| 설정 | 값 | 이유 |
|---|---|---|
| actuator 위치 (`prod`) | `management.server.port=9100`, `address=127.0.0.1` | Caddy 가 `8080` 전체를 외부로 넘기므로, 지표가 외부에 보이지 않게 관리 포트를 분리합니다 |
| 배포 health 체크 | 메인 포트 `/readyz` (readiness + DB) | actuator 가 9100 으로 옮겨져서, 내부(`server-deploy.sh`) · 외부(`dispatch.py`) health 체크가 `/readyz` 를 봅니다. 상세는 보이지 않고 `UP` · `DOWN` 만 응답합니다 |
| 요청 시간 히스토그램 | `http.server.requests` SLO 구간 `50ms · 100ms · 200ms · 500ms · 1s · 2s · 5s` | free 지표 한도(활성 시계열 수) 안에서 p99 를 계산합니다 |
| 제외 경로 | `/actuator` · `/livez` · `/readyz` | 수집 · health 요청은 요청 지표와 trace 에서 뺍니다 (`ObservationConfig`) |
| trace 내보내기 | 기본 꺼짐. `enable_monitoring=true` 인 서버에서만 시작 스크립트가 `127.0.0.1:4318/v1/traces` 로 켭니다 | Alloy 가 없는 서버에서 내보내기 실패 로그가 쌓이지 않게 합니다 |
| OTLP 로그 내보내기 | 꺼짐 | 로그는 stdout → journald → Alloy 로 한 번만 모읍니다 |

## 서버 설정 (Terraform)

| 입력값 (`infra/dev`) | 기본값 | 설명 |
|---|---|---|
| `enable_monitoring` | `false` | `true` 면 부팅 후 `team2-alloy-install` 서비스가 Alloy 를 설치 · 실행합니다 |
| `alloy_version` | `1.22.1` | 설치할 Alloy 버전. CI 의 `alloy validate` 도 같은 버전을 씁니다 |
| `swap_size_mib` | `1024` | 스왑 파일 크기. 모니터링 여부와 관계없이 만듭니다 (`0` 이면 만들지 않음) |

- Grafana Cloud 주소 · 사용자 ID · 토큰은 모두 Parameter Store 의 SecureString 으로 둡니다. 주소 · ID 는 비밀은 아니지만 `KAKAO_APP_ID` 처럼 앱 비밀값과 같은 방식으로 관리합니다.

  | 파라미터 | 타입 | 값 |
  |---|---|---|
  | `/team2/dev/secrets/GRAFANA_CLOUD_PROMETHEUS_URL` | SecureString | Prometheus **Details** 의 Remote Write Endpoint (`https://…grafana.net/api/prom/push`) |
  | `/team2/dev/secrets/GRAFANA_CLOUD_PROMETHEUS_USER` | SecureString | Prometheus **Details** 의 Username (숫자) |
  | `/team2/dev/secrets/GRAFANA_CLOUD_LOKI_URL` | SecureString | Loki **Details** 의 URL 뒤에 `/loki/api/v1/push` 를 붙인 주소 |
  | `/team2/dev/secrets/GRAFANA_CLOUD_LOKI_USER` | SecureString | Loki **Details** 의 User (숫자) |
  | `/team2/dev/secrets/GRAFANA_CLOUD_OTLP_URL` | SecureString | OpenTelemetry **Configure** 의 OTLP Endpoint (`https://…grafana.net/otlp`) |
  | `/team2/dev/secrets/GRAFANA_CLOUD_OTLP_USER` | SecureString | OpenTelemetry **Configure** 의 Instance ID (숫자) |
  | `/team2/dev/secrets/GRAFANA_CLOUD_TOKEN` | SecureString | Access Policy 토큰 (`metrics:write` · `logs:write` · `traces:write`) |

- Alloy 시작 스크립트(`team2-alloy-start`)가 시작할 때마다 이 값을 읽어 환경 변수로만 넘기고 파일에 쓰지 않습니다. `REPLACE_ME` 가 남아 있거나 형식이 틀리면 어떤 파라미터인지 로그(`journalctl -u alloy`)에 남기고 시작하지 않습니다.
- 값을 바꾼 뒤에는 EC2 교체 없이 `sudo systemctl restart alloy` 로 반영합니다.
- EC2 역할의 기존 비밀값 조회 · 복호화 권한에 `enable_monitoring=true` 일 때만 이 7개가 추가됩니다. 수집 설정은 `infra/templates/config.alloy` 이고 서버에서는 `/etc/alloy/team2.alloy` 로 둡니다(RPM 기본 설정 파일과 겹치지 않게).
- Alloy 설치는 부팅 스크립트와 분리했습니다. 부팅 스크립트는 설치 서비스(`team2-alloy-install`)만 켜 두고 바로 끝나므로, Grafana 패키지 저장소가 장애여도 앱 배포는 막히지 않습니다. 설치 서비스는 성공할 때까지 1분마다 다시 시도하고, 성공하면 `/var/lib/team2/alloy-installed` 를 남깁니다. 상태는 `systemctl status team2-alloy-install` 로 봅니다.
- 메모리: `t4g.micro`(910MB)에서 앱이 약 430MB 를 씁니다. Alloy 는 `GOMEMLIMIT=100MiB` · systemd `MemoryMax=160M` 으로 묶어 앱 메모리를 밀어내지 않게 하고, 1GB 스왑으로 순간적인 부족에 대비합니다. 계속 부족하면 `instance_type` 을 `t4g.small` 로 올립니다.
- 부팅 스크립트(user data)를 바꾸므로 **모니터링을 켜거나 Alloy 설정 · 버전을 바꾸면 EC2 가 교체됩니다.** main 의 Apply 가 새 EC2 ID 를 배포 단계로 넘기므로 CD 가 그대로 새 EC2 에 배포합니다. 교체부터 배포까지 API 가 몇 분 끊깁니다.

## 서버 정상 여부

Grafana Cloud Synthetic Monitoring 이 사용자와 같은 경로로 `https://api.pauz.cloud/readyz` 를 호출합니다. 정의는 `monitoring/grafana/synthetic-checks.json` 입니다.

| 항목 | 값 |
|---|---|
| 주기 · 시간 제한 | 1분 · 10초 |
| 위치 | 서울 · 도쿄 (한 곳의 일시 장애로 알림이 울리지 않게 두 곳에서 호출) |
| 성공 조건 | HTTPS, 응답 코드 200, 본문에 `"status":"UP"` |

- `/readyz` 는 DB 까지 확인하므로 EC2 · Caddy · 인증서 · DNS · 앱 · DB 중 어디가 문제여도 실패합니다.
- 최근 3분 동안 두 위치 결과의 절반 넘게 실패한 상태가 2분 이어지면 "API 외부 응답 실패"(critical)로 알립니다. 장애 후 알림까지 약 4~5분 걸립니다.
- 지표 경로를 외부에 공개하지 않아도 되고, 서버 설정을 바꾸지 않아 EC2 교체도 없습니다.
- 체크를 바꿀 때는 파일을 고친 뒤 적용 스크립트를 다시 실행합니다. 같은 `job` 의 체크는 대상 주소가 바뀌어도 새로 만들지 않고 갱신하므로, 알림 룰(`job` 기준)과 항상 같은 체크를 봅니다.

## Grafana Cloud 연결

처음 한 번만 합니다.

1. [grafana.com](https://grafana.com) 에서 pauz 전용 free 스택을 만듭니다. 리전은 서버와 같은 서울을 고릅니다.
2. **Access Policies** 에서 `metrics:write` · `logs:write` · `traces:write` 권한만 가진 정책을 만들고 토큰을 발급합니다.
3. [서버 설정](#서버-설정-terraform)의 파라미터 7개에 실제 값을 넣습니다. 처음에는 `REPLACE_ME` 로 만들어 둡니다. 토큰은 셸 기록에 남지 않도록 입력받아 넣습니다.

   ```bash
   aws --profile team2-dev --region ap-northeast-2 ssm put-parameter --overwrite --type SecureString \
     --key-id alias/team2-dev-parameter-store \
     --name /team2/dev/secrets/GRAFANA_CLOUD_PROMETHEUS_URL --value 'https://…grafana.net/api/prom/push'
   read -rs GRAFANA_CLOUD_TOKEN && aws --profile team2-dev --region ap-northeast-2 ssm put-parameter \
     --name /team2/dev/secrets/GRAFANA_CLOUD_TOKEN --type SecureString \
     --key-id alias/team2-dev-parameter-store --value "$GRAFANA_CLOUD_TOKEN" --overwrite; unset GRAFANA_CLOUD_TOKEN
   ```

4. GitHub Variables 의 `TF_DEV_TFVARS` 에 `"enable_monitoring": true` 를 추가합니다. main 에 반영되면 EC2 가 교체되고 Alloy 가 함께 설치됩니다.

5. 알림 룰과 [알림 채널](#알림-채널)을 적용합니다. 스택에서 **Editor** 역할의 서비스 계정 토큰을 만들어 실행합니다. Discord webhook 주소는 Parameter Store 에서 읽습니다. 적용한 룰 · 연락처 · 알림 정책은 Grafana UI 에서 수정할 수 없고, 바꿀 때는 룰 파일을 고친 뒤 다시 실행합니다.

   ```bash
   python3 scripts/monitoring/apply_grafana_alerts.py --dry-run   # 보낼 내용만 확인
   # 조회가 실패하거나 값이 비면 적용하지 않습니다.
   DISCORD_WEBHOOK_URL=$(aws --profile team2-dev --region ap-northeast-2 ssm get-parameter --with-decryption \
       --name /team2/dev/secrets/GRAFANA_DISCORD_WEBHOOK_URL --query Parameter.Value --output text) &&
     test -n "$DISCORD_WEBHOOK_URL" &&
     DISCORD_WEBHOOK_URL="$DISCORD_WEBHOOK_URL" GRAFANA_URL=https://<stack>.grafana.net GRAFANA_TOKEN=<서비스 계정 토큰> \
       python3 scripts/monitoring/apply_grafana_alerts.py
   unset DISCORD_WEBHOOK_URL
   ```

   `DISCORD_WEBHOOK_URL` 없이 실행하면 룰만 바꾸고 연락처 · 알림 정책은 그대로 둡니다.

6. 외부 health 체크를 적용합니다. 스택 Grafana 의 **Testing & synthetics → Synthetics** 를 처음 열면 초기화되고, **Config** 에서 API 주소와 Synthetic Monitoring 토큰을 확인할 수 있습니다.

   ```bash
   python3 scripts/monitoring/apply_synthetic_checks.py --dry-run   # 보낼 내용만 확인
   SM_API_URL=https://synthetic-monitoring-api-<리전>.grafana.net SM_TOKEN=<Synthetic Monitoring 토큰> \
     python3 scripts/monitoring/apply_synthetic_checks.py
   ```

7. [대시보드](#대시보드)를 적용합니다. 알림 룰과 같은 서비스 계정 토큰을 씁니다.

   ```bash
   python3 scripts/monitoring/apply_grafana_dashboards.py --dry-run   # 보낼 내용만 확인
   GRAFANA_URL=https://<stack>.grafana.net GRAFANA_TOKEN=<서비스 계정 토큰> \
     python3 scripts/monitoring/apply_grafana_dashboards.py
   ```

8. 확인합니다.
   - Explore (Prometheus): `up{job="pauz"}` 가 `1`
   - Explore (Loki): `{job="pauz"} | json`
   - 응답 헤더 `X-Trace-Id` 값으로 Tempo 에서 trace 검색, 같은 값으로 Loki 에서 `| json | traceId="…"`
   - 서버에서: `systemctl status alloy`, `journalctl -u alloy`

## 대시보드

대시보드 JSON 은 `monitoring/grafana/dashboards/` 에 있고, Grafana 의 `PAUZ` 폴더에 적용합니다.

**PAUZ 서비스 개요** (`pauz-overview.json`): 평소에 띄워 두거나 알림이 오면 먼저 여는 화면입니다. 위쪽 `API` 변수로 요청 패널을 API 별로 거를 수 있고, 기본값은 `/api/` 로 시작하는 전체 API 입니다.

| 유형 | 패널 |
|---|---|
| 트래픽 | 요청 처리량 (API 별 RPS), 상태코드별 비율 (2xx, 4xx, 5xx) |
| 응답시간 | p50, p95, p99 추이 |
| 자원 | JVM 힙 사용률, DB 커넥션 풀 사용률, CPU 사용률 |

- 응답시간, 힙, 커넥션 풀, CPU 패널의 빨간 선은 알림 룰의 기준값입니다. 룰 기준을 바꾸면 대시보드도 같이 바꿉니다 (테스트가 둘이 같은지 확인합니다).
- 최근 5분에 요청이 없으면 비율과 응답시간은 비어 보입니다. 계산할 요청이 없다는 뜻입니다.
- 대시보드는 알림 룰과 달리 Grafana UI 에서 고칠 수 있지만, 적용 스크립트를 다시 실행하면 파일 내용으로 덮어씁니다. UI 에서 고친 것은 **Export → Export as JSON** 으로 내보내 파일에 반영합니다.

## 알림 룰

룰은 `monitoring/grafana/alert-rules.json` 에 있고, Grafana 의 `PAUZ` 폴더에 그룹별로 적용합니다. 모든 룰은 1분마다 평가합니다.

| 그룹 | 룰 | 트리거 조건 | 지속 시간 | 등급 |
|---|---|---|---|---|
| `pauz-infra` | API 외부 응답 실패 | 외부 `/readyz` 체크의 최근 3분 성공률 < 50% | 2분 | critical |
| | 외부 health 체크 결과 없음 | 체크 결과가 전혀 들어오지 않음 (NoData) | 10분 | warning |
| | 메인 서버 응답 없음 | 서버 지표가 전혀 들어오지 않음 (NoData) | 10분 | critical |
| | 서비스 다운 | `up < 1` (Alloy 는 살아 있지만 앱 수집 실패) | 2분 | critical |
| | GC 스레싱 | GC pause 시간이 실행 시간의 20% 이상 | 5분 | critical |
| | JVM 힙 사용률 85% 초과 | heap used / max > 0.85 | 5분 | warning |
| | Full GC 분당 1회 초과 | 최근 5분 평균 major GC 횟수 > 1/분 | 2분 | warning |
| | CPU 사용률 90% 초과 | `system_cpu_usage` > 0.9 | 1분 | warning |
| | DB 커넥션 풀 90% 초과 | HikariCP active / max > 0.9 | 5분 | warning |
| `pauz-service` | 5xx 에러율 1% 초과 | 5xx / 전체 > 1% (요청이 0.05 rps 미만이면 평가하지 않음) | 5분 | critical |
| | p99 응답시간 1초 초과 | `http.server.requests` p99 > 1s | 10분 | warning |
| `pauz-logs` | ERROR 로그 급증 | 5분간 `level="ERROR"` 로그 10건 초과 | 5분 | warning |

- 서버 다운은 "API 외부 응답 실패" 가 먼저 알립니다. 최근 3분 성공률이 50% 아래로 내려간 뒤(장애 후 약 2분) 그 상태가 2분 더 이어져야 울리므로, 장애가 나고 약 4~5분 뒤에 알림이 옵니다.
- "외부 health 체크 결과 없음" 은 체크가 지워지거나 꺼져서 결과가 10분 넘게 끊긴 경우입니다. 이 동안에는 외부 장애를 알 수 없어 따로 알립니다.
- 데이터 없음(NoData): "메인 서버 응답 없음" 과 "외부 health 체크 결과 없음" 만 NoData 를 알림으로 봅니다. API 는 살아 있는데 Alloy 가 멈추거나 Grafana Cloud 로 보내지 못하는 경우를 10분 뒤 알립니다. 나머지 룰은 NoData 를 정상(`OK`)으로 봐서 같은 장애로 알림이 겹치지 않습니다.
- 앱만 내려가고 Alloy 가 살아 있으면 `up=0` 이 들어오므로 "서비스 다운" 이 2분 뒤 먼저 알립니다.
- 보안 필터의 인증 실패는 `WARN` 이라 "ERROR 로그 급증" 에 세지 않습니다.
- 등급은 룰의 `severity` 라벨입니다. critical 은 지금 사람이 봐야 하는 장애(서비스 다운 · GC 스레싱 · 5xx 급증), warning 은 다음 근무 시간에 봐도 되는 리소스 압박 · 정체입니다.

### 룰 추가 · 수정

`alert-rules.json` 에 룰을 추가합니다. 각 룰은 쿼리(A) 결과를 임계값(B)과 비교합니다.

| 필드 | 값 |
|---|---|
| `uid` | 바꾸지 않는 고유 ID (`pauz-` 로 시작) |
| `datasource` | `prometheus` · `loki` |
| `query` | 순간값 쿼리 (PromQL · LogQL) |
| `condition` | `{ "type": "gt" \| "lt", "value": 숫자 }` |
| `for` | 조건이 이 시간만큼 연속으로 참이어야 알림 (`2m`, `10m` …) |
| `noData` | `OK`(기본으로 사용) · `Alerting`(데이터 없음이 곧 장애일 때만) · `NoData` |
| `severity` | `critical` · `warning` |
| `unit` | 알림 메시지에 값을 보일 단위. `percent`(0~1 비율을 %로), `seconds`, `per_minute`, `count` |
| `panel` | 선택. 알림 메시지의 대시보드 링크가 열 `pauz-overview` 패널 id |

수정한 뒤 `python3 -m unittest discover -s tests/monitoring` 로 형식을 확인하고 적용 스크립트를 다시 실행합니다.

## 알림 채널

알림은 Discord 채널로 받습니다. 적용 스크립트가 Grafana 에 연락처 `pauz-discord` 를 만들고, 알림 정책 맨 앞에 `service=pauz` 알림을 이 연락처로 보내는 경로를 둡니다. 다른 경로와 기본 수신처는 그대로 둡니다. 설정은 `alert-rules.json` 의 `notification` 에 있습니다.

| 등급 | 재알림 주기 |
|---|---|
| critical | 1시간 |
| warning | 12시간 |

같은 알림은 `alertname` 으로 묶습니다. 해결되면 해결 메시지도 보냅니다.

메시지 형식은 `monitoring/grafana/discord.tmpl` 에 있고, 적용 스크립트가 Grafana 알림 템플릿 `pauz-discord` 로 올립니다.

- 제목: `[Critical]`, `[Warning]`, `[Resolved]` 뒤에 룰 이름. 여러 알림이 묶이면 `알림 N건`
- 본문: 룰의 `summary`, 단위를 붙인 값, 기준(`condition` 과 `for`, 예: `1% 초과, 5분 지속`), 시작 시각, `runbook`, 룰 보기와 알림 끄기(Silence) 링크. 룰에 `panel` 이 있으면 알림 시각 범위로 그 패널을 여는 대시보드 링크도 붙습니다. 해결 메시지는 시작과 해결 시각만 보냅니다.
- 시각: 서버와 로그가 UTC 라 `2027-01-02T06:21:07Z (2027-01-02 15:21:07 KST)` 처럼 UTC 와 KST 를 함께 적습니다. 시작 시각은 룰이 `for` 대기 시간을 채워 알림 상태가 된 평가 시각입니다. 실제 장애는 그 룰의 `for` 만큼 먼저 시작됐을 수 있으니, 로그는 그만큼 앞부터 봅니다.
- 값: 값을 계산할 수 없을 때는 이유가 나옵니다. `NoData` 는 데이터가 들어오지 않은 것이고, `Error` 는 쿼리가 실패한 것입니다. 쿼리 실패 알림은 Grafana 가 이름을 `DatasourceError` 로 바꿔 보내지만 메시지에는 원래 룰 이름을 적습니다.

webhook 주소는 비밀값이라 커밋하지 않고 Parameter Store 에 둡니다. Discord 채널의 **설정 → 연동 → 웹후크** 에서 만든 주소를 넣습니다.

```bash
read -rs DISCORD_WEBHOOK_URL && aws --profile team2-dev --region ap-northeast-2 ssm put-parameter \
  --name /team2/dev/secrets/GRAFANA_DISCORD_WEBHOOK_URL --type SecureString \
  --key-id alias/team2-dev-parameter-store --value "$DISCORD_WEBHOOK_URL" --overwrite; unset DISCORD_WEBHOOK_URL
```

webhook 을 다시 만들면 Parameter Store 값을 바꾸고 적용 스크립트를 다시 실행합니다.

## Grafana Cloud free 한도

작성 시점 기준이며 바뀔 수 있으니 Grafana Cloud 요금 페이지에서 확인합니다.

- 지표: 활성 시계열 약 1만 개, 보관 14일. 수집 주기 60초 기준입니다. Grafana 의 **Cardinality management** 에서 사용량을 봅니다.
- 로그 · trace: 각각 월 50GB 수준, 보관 14일.
- Synthetic Monitoring: 실행 횟수 한도가 있습니다. 지금 체크는 1분 × 2곳이라 월 약 8.6만 회입니다. 체크를 늘리기 전에 스택의 한도를 확인합니다.
- 시계열이 많아지면 히스토그램 구간이나 URI 수(경로 변수 사용 여부)를 먼저 확인합니다.

## S3 백업 (필요할 때)

지금은 백업하지 않습니다. 필요해지면 Alloy 에 목적지를 하나 더 붙여 Grafana Cloud 와 S3 로 함께 보냅니다.

- 로그가 백업 효과가 큽니다. JSON 로그를 S3 에 두면 Athena 로 바로 검색할 수 있습니다.
- S3 에 쌓은 지표는 그대로 그래프로 볼 수 없습니다. 오래된 지표를 봐야 하면 백업보다 보관 기간이 긴 Grafana Cloud 유료 플랜이 간단합니다.
- 붙일 때 EC2 역할에 해당 버킷 쓰기 권한을 주고, Alloy 메모리가 `MemoryMax` 안에 드는지 확인합니다. Alloy 설정이 바뀌므로 EC2 가 교체됩니다.
