# 인프라 구성

서울 리전(`ap-northeast-2`)의 개발·데모 환경을 관리하는 Terraform 코드와 관련 배포 파일의 구조입니다.
인프라는 Terraform, 앱 빌드·배포는 GitHub Actions, DB 스키마는 Flyway가 담당합니다.

AWS 환경 생성과 GitHub 등록은 [최초 세팅 가이드](infrastructure-setup.md)를 참고합니다.

## Terraform 디렉터리

```text
infra/
├── bootstrap/                  # Terraform state 저장소를 관리하는 독립 구성
│   ├── main.tf                 # State용 S3와 암호화·버전 관리·접근 정책
│   ├── backend.tf.example      # bootstrap 자체의 state를 S3에 보관하는 backend 선언 예제
│   └── tests/state.tftest.hcl   # State 버킷 보호·placeholder 검증
├── dev/                        # 개발·데모 서비스 인프라를 관리하는 독립 구성
│   ├── network.tf              # VPC·서브넷·라우팅·보안 그룹
│   ├── compute.tf              # EC2·고정 IP·user data·SSM 배포 문서
│   ├── database.tf             # RDS PostgreSQL·DB 서브넷 그룹·비밀번호 회전 설정
│   ├── storage.tf              # JAR 배포용 S3와 암호화·버전 관리·접근 정책
│   ├── avatar.tf               # 선택적 프로필 사진용 S3·CloudFront·서명 공개 키·캐시 정책
│   ├── parameters.tf           # 앱의 비밀값 경로·KMS 키와 아바타 설정용 String 파라미터
│   ├── monitoring.tf           # 선택적 Alloy 가 읽는 Grafana Cloud 파라미터 이름·권한
│   ├── iam.tf                  # EC2 실행 역할·GitHub OIDC provider·배포 역할
│   └── tests/dev.tftest.hcl     # 네트워크·DB·OIDC·HTTPS placeholder 검증
└── templates/
    ├── user-data.sh.tftpl      # EC2 최초 부팅: Temurin·SSM Agent·스크립트·스왑·Caddy·Alloy 설치
    ├── team2-server.service    # 앱 프로세스의 systemd 실행·재시작·권한 설정
    ├── config.alloy            # Alloy 수집 설정: 앱 지표·journald 로그·OTLP trace → Grafana Cloud (서버의 /etc/alloy/team2.alloy)
    ├── team2-alloy-install.sh  # 부팅과 분리된 Alloy 설치. team2-alloy-install 서비스가 성공할 때까지 재시도
    └── team2-alloy-start.sh    # Alloy 시작 시 Grafana Cloud 주소·토큰을 Parameter Store에서 읽어 전달
```

`bootstrap`과 `dev`는 모두 AWS 리소스를 정의합니다. State 저장소를 서비스 인프라보다 먼저 만들고 수명도 별도로 관리하기 위해 분리되어 있습니다.
`bootstrap`은 최초에 로컬 state를 사용하며, S3 backend 선언은 별도 예제로 둡니다. `dev`의 S3 backend는 `versions.tf`에 선언되어 있습니다.

두 구성에는 다음 파일도 공통으로 있습니다.

| 파일                       | 역할                                                                                            |
|----------------------------|-------------------------------------------------------------------------------------------------|
| `versions.tf`              | Terraform·AWS provider 버전 제약, AWS 리전·계정 제한·공통 태그                                  |
| `variables.tf`             | 입력값의 타입·기본값·검증 조건                                                                  |
| `terraform.tfvars.example` | 계정·리소스 사양 등 실제 입력값 파일의 예제                                                     |
| `backend.hcl.example`      | State 버킷·key·리전·암호화·S3 잠금 설정 예제                                                    |
| `outputs.tf`               | bootstrap은 State 버킷·리전, dev는 EC2 ID·고정 IP·RDS endpoint·Secret ARN·Parameter Store 이름·KMS 키 별칭·GitHub Variables·사진 저장소 외부 설정 출력 |
| `.terraform.lock.hcl`      | 선택된 provider 버전과 플랫폼별 패키지 체크섬 고정                                              |

저장소 루트의 `.terraform-version`은 로컬 도구와 CI에서 사용할 Terraform 버전을 지정합니다.

## 현재 AWS 구성

| 대상     | 코드에 정의된 구성                                                                                                                                                        |
|----------|---------------------------------------------------------------------------------------------------------------------------------------------------------------------------|
| EC2      | ARM64 Amazon Linux 2023, Eclipse Temurin JDK 25, `t4g.micro`, 암호화된 gp3 8GiB, 고정 IP. JVM heap 상한 `384m`, CPU credit은 Standard 모드. `t4g.small`도 입력값으로 허용 |
| 네트워크 | VPC `10.20.0.0/16`, EC2용 퍼블릭 서브넷 하나, 서로 다른 AZ의 DB용 프라이빗 서브넷 둘. 외부 인바운드는 80·443, DB 5432는 EC2 보안 그룹에서만 허용                          |
| RDS      | PostgreSQL 18.x, Single-AZ, 암호화된 gp3, DB 이름 `team2`. 백업 1일(무료 플랜 상한, 입력값으로 변경 가능)·삭제 보호·최종 스냅샷 사용, 자동 마이너 업그레이드 비활성화. 버전·클래스·용량·백업 보관 기간은 입력값으로 지정 |
| DB 인증  | RDS가 관리 계정 비밀번호를 생성해 Secrets Manager에 저장. 자동 회전 비활성화. 앱 시작마다 조회해 환경 변수로 전달하고 `team2` 사용자로 JVM 실행                           |
| 앱 비밀값 | Parameter Store의 환경별 `SecureString` 사용. 전용 KMS 키로 암호화하고 EC2 실행 역할에 지정한 파라미터의 조회·복호화 권한 부여 |
| HTTPS·앱 | `enable_https=true`일 때 Caddy가 인증서를 관리하고 `127.0.0.1:8080`으로 프록시. Spring은 `prod` 프로필을 사용하며 프론트 origin은 `SPRING_APPLICATION_JSON`으로 주입. actuator는 `127.0.0.1:9100`에서만 열고 health 체크는 메인 포트의 `/readyz`를 사용      |
| 모니터링 | 1GB 스왑 파일(`swap_size_mib`). `enable_monitoring=true`일 때 Grafana Alloy가 앱 지표·로그·trace를 Grafana Cloud로 push. [모니터링](monitoring.md) |
| S3       | State용 버킷과 배포 JAR용 버킷 분리. 모두 비공개·암호화·버전 관리·TLS 접근 정책 적용. State 버킷에는 `prevent_destroy` 적용. 프로필 사진 업로드 활성화 시 비공개·SSE-S3·TLS 전용 사진 버킷 별도 생성 |
| CloudFront | 프로필 사진 업로드 활성화 시 OAC, 신뢰 키 그룹 및 최대 TTL 900초 캐시 정책 적용. 조회에는 서명 URL 사용, 업로드는 S3 Presigned PUT 사용 |
| IAM·SSM  | GitHub는 OIDC 임시 권한으로 배포용 S3·SSM에 접근. 저장소 OIDC 설정이 불변 subject 라 배포 역할은 `repo:depromeet@{조직 ID}/19th-team2-server@{저장소 ID}:ref:refs/heads/main`(`github_oidc_subject_prefix`)을 허용합니다. 롤백 workflow 를 위해 승인이 필요한 `production` environment 의 subject(`…:environment:production`, 이름은 `rollback.yml` 과 같게 고정)도 허용하고, 배포 역할은 이전 JAR 을 찾도록 `releases/` 읽기 · 목록과 EC2 조회 권한을 가집니다. EC2는 IAM 역할로 JAR·DB 비밀번호·앱 비밀값 조회 및 활성화된 사진 버킷의 업로드 접두사·SSM 서명 키 파라미터 접근. 개발자 접속은 Session Manager, 배포는 Run Command 사용. SSH 키·22번 포트 미사용  |

State는 같은 버킷의 `bootstrap/terraform.tfstate`와 `dev/terraform.tfstate`로 분리하고 S3 `use_lockfile`로 잠급니다.
EC2·GitHub 배포 역할에는 State 접근 권한을 부여하지 않습니다. NAT Gateway·ALB·전용 SSM endpoint·DNS 레코드는 Terraform 관리 대상에 포함하지 않습니다.

## 설정값의 위치

| 설정                                                         | 위치                                                                      |
|--------------------------------------------------------------|---------------------------------------------------------------------------|
| AWS 계정·리전                                                | 각 구성의 `terraform.tfvars`                                              |
| State 버킷 이름                                              | bootstrap의 `terraform.tfvars`, 두 구성의 `backend.hcl`                   |
| EC2·JVM·RDS 사양, JAR 보관 개수, 배포 버킷, 도메인·프론트 origin·HTTPS 여부 | dev의 `terraform.tfvars`                                                  |
| 프로필 사진 업로드 활성화, 버킷 이름, CloudFront 공개 키, SSM SecureString 경로 | dev의 `terraform.tfvars` 및 [사진 저장소 설정](infrastructure-setup.md#프로필-사진-저장소-설정) |
| GitHub 저장소·기존 OIDC provider ARN                         | dev의 `terraform.tfvars`. 기본 저장소는 `depromeet/19th-team2-server`     |
| 앱 비밀값                                                    | AWS Parameter Store의 `/team2/dev/secrets/` 또는 해당 환경 경로의 `SecureString` |
| CI의 State 및 dev 입력값, Terraform 실행 역할                | GitHub Actions Variables `TF_STATE_BUCKET`, `TF_DEV_TFVARS`, `TF_PLAN_ROLE_ARN`, `TF_APPLY_ROLE_ARN` |
| 배포 대상·권한                                              | Apply 후 dev의 `github_variables` Terraform 출력에서 자동 전달 |

미정 값은 `.example` 파일의 `REPLACE_ME`·`example.com`으로 표시합니다. 기본값은 HTTPS와 프로필 사진 업로드가 비활성화된 상태입니다.
계정·버킷·DB 사양의 placeholder와 HTTPS 활성화 시의 예제 도메인은 검증 조건으로 차단합니다. RDS 18.x의 실제 지원 사양은 적용 리전에서 확인해야 합니다.

실제 입력 파일(`terraform.tfvars`·`backend.hcl`·bootstrap의 `backend.tf`), state·plan·`.terraform/`는 Git에서 제외합니다.
예제 파일과 두 구성의 `.terraform.lock.hcl`은 공유합니다. DB 비밀번호·JWT 서명 키·CloudFront 서명 개인 키·AWS Access Key·SSH 키는 Terraform 입력값이나 GitHub Secrets에 넣지 않습니다.

## 애플리케이션 비밀값 관리

AWS 배포 환경에서 애플리케이션 비밀값은 기본적으로 Parameter Store의 `/team2/{env}/secrets/{이름}` 경로에 `Standard` 티어의 `SecureString`으로 저장합니다. `dev`와 `prod`는 다른 값을 사용합니다.
현재 Terraform 구성은 `dev`의 파라미터 이름, 전용 KMS 키(`alias/team2-dev-parameter-store`), EC2 조회·복호화 권한을 관리합니다. 실제 파라미터와 값은 인프라 담당자가 Parameter Store에 직접 등록합니다.
고객 관리형 KMS 키에는 월 1달러의 기본 요금이 발생하며 최초 두 번의 키 회전과 API 사용에 따른 비용이 추가될 수 있습니다. [KMS 요금](https://aws.amazon.com/kms/pricing/)

| 파라미터 이름 | 값 | 등록 시점 |
|---|---|---|
| `/team2/dev/secrets/AUTH_JWT_SECRET_BASE64` | 32바이트 이상의 Base64 JWT 서명 키 | 배포 전 필수 |
| `/team2/dev/secrets/KAKAO_APP_ID` | 카카오 앱 ID(숫자). 비밀값은 아니지만 같은 방식으로 관리 | 배포 전 필수 |
| `/team2/dev/secrets/KAKAO_ADMIN_KEY` | 카카오 어드민 키. 탈퇴 시 연결 끊기 | 배포 전 필수 |
| `/team2/dev/secrets/APPLE_CLIENT_ID` | iOS 앱 번들 ID (예: `cloud.pauz.app`) | 필수 |
| `/team2/dev/secrets/APPLE_TEAM_ID` | Apple Developer Team ID (10자) | 필수 |
| `/team2/dev/secrets/APPLE_KEY_ID` | Sign in with Apple 키 ID (10자) | 필수 |
| `/team2/dev/secrets/APPLE_PRIVATE_KEY` | Sign in with Apple `.p8` 파일 내용 (`file://AuthKey_XXXX.p8`) | 필수 |
| `/team2/dev/secrets/APPLE_TOKEN_ENCRYPTION_KEY` | 저장하는 Apple refresh token 의 AES-256-GCM 암호화 키 (32바이트 Base64, `openssl rand -base64 32`). 다른 값과 달리 한 번 정하면 바꾸지 않습니다. 바꾸면 이미 저장된 토큰을 복호화하지 못해 그 사용자들은 탈퇴 때 Apple revoke 가 건너뛰어집니다. 바꿔야 하면 기존 토큰을 새 키로 다시 암호화한 뒤 교체합니다 | 필수 |
| `/team2/dev/secrets/AVATAR_SIGNING_KEY` | RSA-2048 PKCS#8 DER 개인 키의 Base64 값 | 아바타 업로드 활성화 전 |
| `/team2/dev/secrets/GRAFANA_CLOUD_TOKEN` | Grafana Cloud access policy 토큰(`metrics:write`·`logs:write`·`traces:write`). Alloy 가 시작할 때 읽습니다. 주소·사용자 ID 도 같은 경로의 `GRAFANA_CLOUD_*` SecureString 파라미터([모니터링](monitoring.md#서버-설정-terraform)) | 모니터링 활성화 전 |
| `/team2/dev/secrets/GRAFANA_DISCORD_WEBHOOK_URL` | 모니터링 알림을 받을 Discord 채널 webhook 주소. Terraform 이 만들지 않고 EC2 도 읽지 않으며, 알림 적용 스크립트를 실행할 때만 씁니다([알림 채널](monitoring.md#알림-채널)) | 알림 적용 전 |

기존 사진 서명 키의 경로를 유지하려면 `avatar_signing_key_parameter`에 해당 경로를 지정합니다. IAM 권한, 시작 설정, 사진 저장소 출력에는 같은 경로를 사용합니다.

JVM 시작 전 EC2 실행 역할로 `ssm:GetParameter`와 복호화 옵션을 사용해 JWT 키를 읽고 환경 변수로 전달합니다. 프로필 사진 업로드가 활성화된 경우 앱이 같은 역할로 CloudFront 개인 키를 읽습니다.
파라미터가 없거나 `SecureString`이 아니면 필요한 비밀값을 사용하는 앱이 시작에 실패합니다. EC2의 SSM 관리형 정책에도 파라미터 조회 권한이 있어 별도 명시적 거부로 허용된 이름 외의 조회, 경로 전체 조회, 이력 조회를 제한합니다. KMS 복호화도 같은 파라미터 ARN에 한정하며 키 자동 회전을 활성화합니다.
새 비밀값을 추가할 때는 `infra/dev/parameters.tf`에 이름을 등록하고 해당 값을 사용하는 시작 코드 또는 앱 설정을 연결합니다. 운영 환경을 구성할 때도 `prod` 경로·별도 키·운영 역할을 사용합니다.

RDS 관리 계정 비밀번호는 RDS의 관리형 기능을 통해 Secrets Manager에 보관합니다. 로컬 실행과 테스트에서는 [환경 변수](development.md#환경-변수)를 계속 사용합니다.
값을 등록하거나 변경하는 절차는 [최초 세팅 가이드](infrastructure-setup.md#애플리케이션-비밀값-등록)를 참고합니다.

## 배포·검증 관련 파일

| 위치                                | 역할                                                                                                                                     |
|-------------------------------------|------------------------------------------------------------------------------------------------------------------------------------------|
| `.github/workflows/ci-cd.yml`       | `app-ci`: 앱 빌드·테스트·JAR 생성. `terraform-ci`: 정적 검증·mock 테스트. `terraform-infrastructure`: PR plan·main apply. `deploy-dev`: SSM 배포. `github-release`: 배포 성공한 `Release vX.Y.Z` 커밋에 태그 · Release 생성 |
| `scripts/infra/configure_terraform_roles.py` | AWS CLI로 Terraform plan/apply OIDC 역할과 권한을 검증 및 관리 |
| `scripts/infra/prepare_ci.py`        | Terraform 입력 검증 및 Apply 출력값 전달 |
| `scripts/deploy/validate_config.py` | OIDC 인증 전 배포 설정의 누락·placeholder 검사 |
| `scripts/deploy/dispatch.py`        | JAR 체크섬·AWS 계정 검사, 최신 main 확인, S3 업로드·SSM 요청·외부 `/readyz` 확인 |
| `.github/workflows/rollback.yml`, `scripts/deploy/rollback.py` | 승인된 `production` environment 에서 지정한 Release 의 JAR 을 S3 에서 찾아 지금 EC2 에 다시 배포 · health 확인 ([릴리스](release.md#롤백)) |
| `scripts/monitoring/apply_grafana_alerts.py` | `monitoring/grafana/alert-rules.json`의 알림 룰을 Grafana Cloud에 적용 |
| `scripts/monitoring/apply_synthetic_checks.py` | `monitoring/grafana/synthetic-checks.json`의 외부 health 체크를 Grafana Cloud Synthetic Monitoring에 적용 |
| `scripts/monitoring/apply_grafana_dashboards.py` | `monitoring/grafana/dashboards/`의 대시보드를 Grafana Cloud에 적용 |
| `scripts/deploy/server-deploy.sh`   | EC2의 JAR 다운로드·검증·교체·재시작·성공 이력 관리·명시적 복구. 파일 잠금으로 중복 실행 방지                                             |
| `scripts/deploy/server-start.py`    | 앱 시작 시 Secrets Manager·Parameter Store 조회, DB·JWT·CORS 설정 주입, 사용자 권한을 내린 뒤 JVM 실행                                                       |
| `infra/*/tests`                     | 실제 AWS 리소스 생성 없이 Terraform의 네트워크·DB·권한·보호 정책 검사                                                                    |
| `tests/deploy`                      | 배포 설정·체크섬·실패·복구·중복 실행 검사                                                                                                |
| `tests/monitoring`                  | 알림 룰 파일 형식·NoData 처리·적용 스크립트 입력 검사. CI 는 `alloy validate` 로 Alloy 설정도 검사 |

앱 배포 경로는 GitHub Actions → 배포용 S3 → SSM Run Command → EC2의 `server-deploy.sh` → systemd입니다.
`develop`·`main` 대상 PR과 두 브랜치 push는 CI를 실행합니다. 원본 저장소의 PR에는 Terraform plan 역할을 부여해 실제 State 기준 변경 내역을 확인합니다.
`main` 병합 또는 현재 main의 수동 실행에서는 CI 통과 후 Apply 역할을 사용해 새 plan을 생성한 뒤 같은 실행에서 apply합니다. Apply 직전에 최신 main 커밋을 확인하고, Apply 성공 후에는 main에 새 커밋이 들어와도 같은 실행에서 검증한 JAR을 배포하여 EC2의 서비스를 복구합니다. main 배포는 한 번에 하나씩 실행하며, 이전 실행의 배포 job만 재실행할 때는 현재 main 커밋인지 다시 확인합니다.

Terraform 실행 역할은 AWS CLI로 별도 생성합니다. 기존 OIDC provider를 재사용하고 plan은 내부 PR, apply는 main branch의 불변 OIDC subject로 제한합니다. Plan 역할은 State 읽기와 lockfile 읽기·쓰기·삭제, 인프라 조회를 허용하며 Apply 역할은 dev State 쓰기와 정의된 리소스 관리 권한을 추가로 허용합니다. State 버킷의 생성 및 Terraform 실행 역할의 관리는 별도로 수행합니다. 생성 방법은 [최초 세팅 가이드](infrastructure-setup.md#github-variables-등록첫-배포)를 참고합니다.

JAR을 배포하기 전에 해당 환경의 JWT 키와 카카오 앱 ID · 어드민 키를 Parameter Store에 등록합니다.
개발·데모에는 `dev`, 운영에는 `prod`를 사용합니다. 실행 스크립트가 환경 이름과 이 값들을 JVM에 전달합니다.
앱을 시작해 Flyway를 적용한 뒤 [임시 계정 등록](development.md#임시-계정-등록)의 SQL을 해당 환경의 DB에서 실행합니다.

프로필 사진은 `enable_avatar_uploads=true`일 때 저장소·CDN·IAM 권한과 비밀값이 아닌 `/team2/dev/AVATAR_*` String 파라미터를 생성합니다. 앱 시작 시 EC2 실행 역할로 해당 설정을 읽으므로 아바타 설정 변경만으로 EC2를 교체할 필요가 없습니다. 서명 개인 키는 앱 시작 전에 전용 KMS 키로 암호화한 SSM SecureString에 등록하고 Terraform에는 공개 키와 파라미터 경로만 전달합니다. 사진 버킷에는 버전 관리를 적용하지 않으므로 사진 교체로 인한 삭제와 기존 미참조 객체 정리 작업이 객체를 실제로 제거합니다.

EC2의 JAR 릴리스는 `release_retention_count`로 보관 개수를 정하며 기본값은 5개입니다.
`infra/dev/terraform.tfvars`에서 3 이상의 정수로 바꿀 수 있습니다.
배포 성공·실패 또는 복구 후 실행본(`current`)과 복구 대상(`previous`·`last-successful`)을 우선 보존하고,
남은 자리에는 다운로드 시각이 최신인 릴리스를 남깁니다. 보관 개수를 넘긴 릴리스와 비어 있는 커밋 디렉터리는 삭제합니다.

JVM 초기 heap은 `-Xms128m`으로 고정되어 있으므로 `jvm_max_heap`은 128MiB 이상이어야 합니다.
Terraform은 `m`·`g` 단위를 환산해 검사합니다. `128m`·`384m`·`1g`는 허용하고 `64m`·`127m`은 거부합니다.

## 로컬에서 인프라 변경 반영

일반 변경은 GitHub Actions에서 적용합니다. 최초 설정이나 복구를 위해 로컬에서 작업할 때는 저장소 루트 기준으로 다음을 실행합니다. 인증 명령은 [최초 세팅 1단계](infrastructure-setup.md#1-도구aws-인증-준비)에서 등록한 `team2-dev` 프로필 기준입니다.

```bash
export AWS_PROFILE=team2-dev
aws sts get-caller-identity

terraform fmt -recursive infra
terraform -chdir=infra/dev init -backend-config=backend.hcl -lockfile=readonly
terraform -chdir=infra/dev validate
terraform -chdir=infra/dev plan -out=tfplan
terraform -chdir=infra/dev show tfplan
```

대상 AWS 계정과 plan의 생성·교체·삭제 내역을 확인한 뒤, 검토한 plan을 적용합니다.

```bash
terraform -chdir=infra/dev apply tfplan
terraform -chdir=infra/dev output
rm infra/dev/tfplan
```

State 버킷 설정 변경은 위 명령의 `infra/dev`를 `infra/bootstrap`으로 바꿔 실행합니다.
EC2 교체 등으로 출력값이 달라지면 GitHub Variables의 해당 값을 갱신하고 앱을 재배포합니다.

## 변경 시 연결되는 부분

- `compute.tf`가 템플릿과 EC2 실행 스크립트를 user data에 포함합니다. 이 내용이나 JVM·도메인 설정 변경 시 EC2가 교체되며, GitHub의 EC2 ID도 갱신 대상입니다.
  고정 IP·RDS·S3는 별도 리소스로 유지되지만 EC2 디스크의 JAR 이력·인증서는 이전되지 않습니다.
- DB 비밀번호·JWT 서명 키·CloudFront 개인 키는 앱 시작 때 읽으므로 값 변경 후 재시작해야 반영됩니다. JAR 복구는 DB 스키마를 되돌리지 않습니다.
- Provider 버전 변경은 두 구성의 버전 제약·lock 파일과 macOS ARM64/Linux AMD64 체크섬을 함께 갱신합니다. Actions는 메이저 버전 태그를 사용하고, 태그 변경은 PR로 관리합니다.
