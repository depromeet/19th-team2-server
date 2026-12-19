# 인프라 최초 세팅

AWS 개발·데모 환경을 처음 만드는 담당자를 위한 절차입니다. 모든 명령은 저장소 루트에서 실행합니다.
평소 구성 확인과 변경 반영은 [인프라 구성](infrastructure.md)을 참고합니다.
이미 구축된 환경에 합류한다면 1·2단계에서 기존 설정값을 준비한 뒤 [기존 환경 연결](#7-기존-환경-연결)로 이동합니다.

## 1. 도구·AWS 인증 준비

- Terraform: 저장소의 [`.terraform-version`](../.terraform-version)에 지정된 버전. `tfenv`를 쓰면 이 파일을 읽어 같은 버전을 설치합니다.
- AWS CLI v2. 플랜 상태 확인 명령은 2.27.50 이상이 필요합니다. `aws --version`으로 확인하고 낮으면 [AWS CLI 설치·업데이트 안내](https://docs.aws.amazon.com/cli/latest/userguide/getting-started-install.html)에 따라 업데이트합니다.
- 인프라 관리 권한이 있는 IAM 사용자와 CLI용 액세스 키

인프라 관리 권한에는 VPC·EC2·RDS·S3·IAM·SSM·KMS·Secrets Manager 구성 권한과 State S3 key·`.tflock` 접근 권한이 필요합니다. 프로필 사진 업로드를 활성화하는 경우 CloudFront 구성 권한도 필요합니다.
앱 배포용 GitHub 역할은 이후 Terraform이 별도로 생성합니다.

> [!WARNING]
> AWS **무료 플랜** 계정에서는 IAM Identity Center를 활성화하지 않습니다.
> 콘솔 기본값인 조직 인스턴스는 AWS Organizations를 함께 만들고, Organizations 가입은 계정을 **유료 플랜으로 자동 전환**합니다.
> 전환되면 무료 플랜으로 되돌릴 수 없고 Free Tier 크레딧이 즉시 만료됩니다.
> Control Tower 설정, AWS Artifact의 HIPAA·SEC 계약 수락도 같은 전환 조건입니다. 자세한 조건은 [AWS Free Tier 플랜 안내](https://docs.aws.amazon.com/awsaccountbilling/latest/aboutv2/free-tier-plans.html)를 참고합니다.

무료 플랜 계정은 root 사용자로 다음을 한 번 설정합니다.

1. **계정 → IAM 사용자 및 역할의 결제 정보 액세스**를 활성화합니다.
2. 전환 조건을 막는 고객 관리형 정책 `BlockFreePlanUpgrade`를 만듭니다.
3. 사용자 그룹을 만들어 `AdministratorAccess`와 `BlockFreePlanUpgrade`를 연결합니다.
4. 사용자 생성 화면에서 **IAM 사용자를 생성하고 싶음**을 선택해 팀원별 IAM 사용자를 그룹에 추가합니다. Identity Center를 권장하는 선택지는 고르지 않습니다.
5. 이후 root 사용자는 아래 예외 작업에만 사용합니다. IAM 정책은 root 사용자를 제한하지 못합니다.

`ACCOUNT_ID`와 `GROUP_NAME`은 실제 값으로 바꿉니다. 정책 자체와 그룹 연결을 해제하는 동작도 함께 막습니다.

이 정책은 실수를 막는 장치이며 계정 전체를 막지는 못합니다.

- Deny는 정책이 연결된 그룹의 사용자에게만 적용됩니다. 그룹 밖의 IAM 사용자·역할과 root 사용자는 전환 조건을 실행할 수 있습니다.
- `AdministratorAccess` 사용자는 새 IAM 사용자·역할을 만들 수 있습니다. 사람이 쓰는 새 사용자는 이 그룹에 추가하고, 관리자 권한을 주는 새 역할에는 `BlockFreePlanUpgrade`를 함께 연결합니다.
- 전환 조건을 계정 전체에서 막는 SCP는 AWS Organizations가 필요하므로 무료 플랜에서 사용할 수 없습니다.

그룹 탈퇴·그룹 삭제·보호 정책 수정은 이 정책이 막으므로 root 사용자가 처리하는 예외 작업입니다.
IAM 사용자는 그룹에 속한 동안 삭제할 수 없으므로 팀원 사용자 삭제도 root 사용자가 그룹에서 제외한 뒤 진행합니다.
root 작업을 바로 할 수 없다면 그룹 구성원이 해당 사용자의 콘솔 암호와 액세스 키를 먼저 삭제해 접근을 막습니다.

```json
{
  "Version": "2012-10-17",
  "Statement": [
    {
      "Sid": "BlockFreePlanUpgradeTriggers",
      "Effect": "Deny",
      "Action": [
        "freetier:UpgradeAccountPlan",
        "organizations:CreateOrganization",
        "organizations:AcceptHandshake",
        "sso:CreateInstance",
        "controltower:CreateLandingZone",
        "controltower:SetupLandingZone",
        "artifact:AcceptAgreement"
      ],
      "Resource": "*"
    },
    {
      "Sid": "ProtectThisPolicy",
      "Effect": "Deny",
      "Action": [
        "iam:DeletePolicy",
        "iam:CreatePolicyVersion",
        "iam:DeletePolicyVersion",
        "iam:SetDefaultPolicyVersion"
      ],
      "Resource": "arn:aws:iam::ACCOUNT_ID:policy/BlockFreePlanUpgrade"
    },
    {
      "Sid": "ProtectPolicyAttachment",
      "Effect": "Deny",
      "Action": [
        "iam:DetachGroupPolicy",
        "iam:DetachUserPolicy",
        "iam:DetachRolePolicy"
      ],
      "Resource": "*",
      "Condition": {
        "ArnEquals": {
          "iam:PolicyARN": "arn:aws:iam::ACCOUNT_ID:policy/BlockFreePlanUpgrade"
        }
      }
    },
    {
      "Sid": "ProtectGroupMembership",
      "Effect": "Deny",
      "Action": [
        "iam:RemoveUserFromGroup",
        "iam:DeleteGroup"
      ],
      "Resource": "arn:aws:iam::ACCOUNT_ID:group/GROUP_NAME"
    }
  ]
}
```

IAM 사용자의 **보안 자격 증명 → 액세스 키 만들기**에서 CLI용 키를 발급한 뒤 프로필을 등록합니다.
이전 안내로 `team2-dev` SSO 프로필을 만든 적이 있다면 `~/.aws/config`의 `[profile team2-dev]`에서 `sso_`로 시작하는 줄을 먼저 지웁니다. SSO 설정이 남아 있으면 액세스 키 대신 SSO 토큰을 찾습니다.

```bash
aws configure --profile team2-dev
export AWS_PROFILE=team2-dev
aws sts get-caller-identity
aws freetier get-account-plan-state --region us-east-1
```

기본 AWS 리전은 `ap-northeast-2`, 출력 형식은 `json`으로 지정합니다.
`get-caller-identity`의 `Account`가 배포할 계정인지 확인하고, 무료 플랜 계정은 `accountPlanType`이 `FREE`인지 확인합니다.

## 2. 입력 파일 준비

```bash
cp infra/bootstrap/terraform.tfvars.example infra/bootstrap/terraform.tfvars
cp infra/bootstrap/backend.hcl.example infra/bootstrap/backend.hcl
cp infra/dev/terraform.tfvars.example infra/dev/terraform.tfvars
cp infra/dev/backend.hcl.example infra/dev/backend.hcl
```

생성된 파일의 placeholder를 교체합니다. `bootstrap/backend.tf`는 State 버킷을 만든 뒤 3단계에서 생성합니다.

| 값 | 설정 위치 |
|---|---|
| 실제 12자리 AWS 계정 ID | 두 `terraform.tfvars`의 `aws_account_id` |
| 고유한 State 버킷 이름 | bootstrap의 `state_bucket_name`, 두 `backend.hcl`의 `bucket`에 동일하게 |
| 고유한 배포 버킷 이름 | dev의 `artifact_bucket_name` |
| 프로필 사진 업로드 설정 | 선택적으로 dev의 `enable_avatar_uploads`·`avatar_bucket_name`·`avatar_cloudfront_public_key_pem`·`avatar_signing_key_parameter`. 아래 설정 절차 참고 |
| PostgreSQL 18.x 버전·클래스·gp3 용량 | dev의 `db_engine_version`·`db_instance_class`·`db_allocated_storage` |
| RDS 자동 백업 보관 기간 | dev의 `db_backup_retention_period`. 기본 1일(무료 플랜 상한)이며 유료 플랜 전환 후 늘릴 수 있음 |
| GitHub 저장소·기존 OIDC provider | dev의 `github_repository`·`existing_github_oidc_provider_arn`. 기본 저장소는 `depromeet/19th-team2-server` |
| 도메인·HTTPS 여부 | 우선 `enable_https=false`로 시작. 실제 도메인 연결은 6단계 |

서울 리전에서 생성 가능한 PostgreSQL 18 버전과 사양을 조회합니다. 두 번째 명령의 버전은 첫 번째 조회 결과로 교체합니다.

```bash
aws rds describe-db-engine-versions \
  --engine postgres --region ap-northeast-2 \
  --query "DBEngineVersions[?starts_with(EngineVersion, '18.')].EngineVersion" \
  --output table

aws rds describe-orderable-db-instance-options \
  --engine postgres \
  --engine-version REPLACE_ME_POSTGRES_18_MINOR_VERSION \
  --region ap-northeast-2 \
  --query "OrderableDBInstanceOptions[?StorageType=='gp3'].{Class:DBInstanceClass,MinGiB:MinStorageSize}" \
  --output table

aws iam list-open-id-connect-providers
```

RDS 클래스와 최소 저장 용량은 조회 결과에 맞춥니다. GitHub의 `token.actions.githubusercontent.com` provider가 이미 있다면 그 ARN을 입력합니다.
provider가 없으면 Terraform이 생성합니다.

실제 입력 파일은 Git에서 제외됩니다. DB 비밀번호는 RDS가 생성하므로 입력 파일에 넣지 않습니다.

### 프로필 사진 저장소 설정

프로필 사진 PUT 업로드와 CloudFront 서명 조회를 사용하려는 환경에서 준비합니다. AWS CLI 인증 계정이 `infra/dev/terraform.tfvars`의 `aws_account_id`와 일치하는지 먼저 확인합니다. 서명은 RSA-2048 키 쌍을 사용하며, 백엔드는 PKCS#8 DER를 표준 Base64로 인코딩한 개인 키를 SSM SecureString에서 조회합니다.

최초 한 번만 키 쌍을 생성합니다. 개인 키 파일은 임시 디렉터리에서 다루고 공개 키 PEM은 이후 Terraform 실행에서 재사용합니다. 개인 키는 전용 KMS 키가 생성된 뒤 [애플리케이션 비밀값 등록](#애플리케이션-비밀값-등록) 단계에서 SSM에 등록합니다.

```bash
umask 077
AVATAR_KEY_DIR="$(mktemp -d)"
openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out "$AVATAR_KEY_DIR/private.pem"
openssl pkey -in "$AVATAR_KEY_DIR/private.pem" -pubout -out "$AVATAR_KEY_DIR/public.pem"
cp "$AVATAR_KEY_DIR/public.pem" infra/dev/avatar-public.pem
export TF_VAR_avatar_cloudfront_public_key_pem="$(cat infra/dev/avatar-public.pem)"
```

이미 사용 중인 키 쌍이 있는 경우 해당 공개 키와 개인 키를 재사용합니다. 기존 SSM 경로를 유지할 수도 있습니다. 개인 키는 전용 KMS 키로 등록될 때까지 보관합니다.

`infra/dev/terraform.tfvars`에 다음 설정을 추가하고 버킷 이름을 실제 계정에서 사용할 고유 이름으로 교체합니다.

```hcl
enable_avatar_uploads        = true
avatar_bucket_name           = "team2-dev-avatars-REPLACE_ME_ACCOUNT_ID"
avatar_signing_key_parameter = "/team2/dev/secrets/AVATAR_SIGNING_KEY"
```

`terraform plan`을 실행하는 셸에서 공개 키 환경 변수를 제공합니다. 공개 키 PEM은 `terraform.tfvars`의 `avatar_cloudfront_public_key_pem`에 저장해도 됩니다. 브라우저 S3 직접 업로드의 CORS 설정에는 기존 `frontend_origin`을 사용합니다.

Terraform은 비공개 업로드 버킷, CloudFront OAC·공개 키·신뢰 키 그룹·캐시 정책, EC2 실행 역할의 사진 경로 권한을 생성합니다. 서명 개인 키는 SSM에 저장하고 Terraform에는 공개 키와 파라미터 경로를 제공합니다. [CloudFront 원본 접근 제어](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/private-content-restricting-access-to-s3.html) · [CloudFront 서명 키 설정](https://docs.aws.amazon.com/AmazonCloudFront/latest/DeveloperGuide/private-content-trusted-signers.html)

AWS 무료 플랜 계정에서 지원하는 일반 CloudFront 배포 기능을 사용합니다. [AWS 무료 플랜 지원 서비스](https://docs.aws.amazon.com/accounts/latest/reference/supported-services-sign-up-new.html)

#### 기존 EC2에 사진 저장소 추가

Parameter Store 구성이 적용된 개발 환경에 사진 저장소를 추가할 때는 아래 plan으로 사진 관련 리소스와 필요한 의존 리소스만 선택합니다. 기존 `avatar_signing_key_parameter` 설정을 유지하면 EC2 ID와 기존 서비스 설정도 유지할 수 있습니다. Parameter Store로 전환하거나 파라미터 경로를 변경하는 경우 전체 plan·apply가 필요합니다. [Terraform 리소스 대상 지정](https://developer.hashicorp.com/terraform/cli/commands/plan#resource-targeting)

```bash
terraform -chdir=infra/dev plan -out=tfplan \
  -target=aws_s3_bucket_policy.avatars \
  -target=aws_s3_bucket_ownership_controls.avatars \
  -target=aws_s3_bucket_server_side_encryption_configuration.avatars \
  -target=aws_s3_bucket_cors_configuration.avatars \
  -target=aws_iam_role_policy.avatars
terraform -chdir=infra/dev show tfplan
```

S3·CloudFront·사진 IAM 권한의 추가 내역을 확인하고 `aws_instance.app`이나 기존 RDS 등의 변경이 없다면 검토한 plan을 적용합니다.

```bash
terraform -chdir=infra/dev apply tfplan
rm infra/dev/tfplan
terraform -chdir=infra/dev output -raw avatar_application_properties
```

최초 환경 구축 시에는 4단계의 전체 plan·apply를 사용합니다. 사진 관련 리소스 추가를 완료한 이후에는 다음 변경 시 전체 plan으로 인프라 상태를 확인합니다.

#### 기존 EC2에서 앱 설정 연결

앱 설정을 연결하기 전에 [애플리케이션 비밀값 등록](#애플리케이션-비밀값-등록)에 따라 사진 서명 키를 등록합니다.

Spring Boot는 기존 서비스의 작업 디렉터리(`/var/lib/team2`) 아래 `config/*/`에 위치한 프로필별 외부 설정을 읽습니다. Terraform의 `avatar_application_properties` 출력 전체를 SSM Session Manager로 접속한 기존 EC2의 `/var/lib/team2/config/avatar/application-prod.properties`에 저장합니다. [Spring Boot 외부 설정](https://docs.spring.io/spring-boot/reference/features/external-config.html)

```bash
sudo install -d -o team2 -g team2 -m 0750 /var/lib/team2/config/avatar
sudo tee /var/lib/team2/config/avatar/application-prod.properties > /dev/null
```

`tee` 실행 후 Terraform에서 출력한 설정 전체를 붙여넣고 `Ctrl+D`를 누릅니다. 앱이 읽을 수 있도록 권한을 지정하고 기존 서비스만 재시작합니다.

```bash
sudo chown root:team2 /var/lib/team2/config/avatar/application-prod.properties
sudo chmod 0640 /var/lib/team2/config/avatar/application-prod.properties
sudo systemctl restart team2-server
curl --fail http://localhost:8080/actuator/health
```

사진 업로드 인프라를 비활성화하는 환경에서는 `avatar_application_properties` 출력의 `app.member.avatar-uploads.enabled=false`를 같은 파일에 적용해 앱 설정을 맞춥니다.

## 3. State 버킷 생성·S3 이전

이 버킷 생성 작업은 팀에서 최초 한 번 수행합니다.

```bash
terraform fmt -recursive infra
terraform -chdir=infra/bootstrap init -lockfile=readonly
terraform -chdir=infra/bootstrap validate
terraform -chdir=infra/bootstrap plan -out=tfplan
terraform -chdir=infra/bootstrap show tfplan
```

대상 AWS 계정과 생성될 버킷·설정을 확인한 뒤 적용합니다. 저장한 plan을 적용하면 추가 승인 입력 없이 바로 반영됩니다.

```bash
terraform -chdir=infra/bootstrap apply tfplan
rm infra/bootstrap/tfplan

cp infra/bootstrap/backend.tf.example infra/bootstrap/backend.tf
terraform -chdir=infra/bootstrap init \
  -migrate-state \
  -backend-config=backend.hcl \
  -lockfile=readonly

terraform -chdir=infra/bootstrap state list
```

이전 확인 질문에는 `yes`를 입력합니다. `-migrate-state`는 기존 로컬 state를 S3로 복사합니다.
이전 완료를 확인할 때까지 로컬 state 파일을 보관합니다. 자세한 동작은 [Terraform backend 이전 안내](https://developer.hashicorp.com/terraform/cli/commands/init#backend-initialization)를 참고합니다.

## 4. 서비스 인프라 생성

```bash
terraform -chdir=infra/dev init \
  -backend-config=backend.hcl \
  -lockfile=readonly
terraform -chdir=infra/dev validate
terraform -chdir=infra/dev plan -out=tfplan
terraform -chdir=infra/dev show tfplan
```

EC2·RDS·네트워크·IAM 등 생성 내역을 검토한 뒤 적용합니다.

```bash
terraform -chdir=infra/dev apply tfplan
rm infra/dev/tfplan

terraform -chdir=infra/dev output -json github_variables
```

EC2의 최초 부팅 설정은 자동으로 진행됩니다. SSM 배포 명령은 초기 설정 완료를 기다립니다.
DB 비밀번호는 RDS가 생성해 Secrets Manager에 저장하며, 앱 시작 스크립트가 조회합니다.

## 5. GitHub Variables·첫 배포

### 애플리케이션 비밀값 등록

인프라를 적용한 뒤 첫 JAR 배포 전에 다음 출력값을 확인합니다. 출력에는 파라미터 이름과 KMS 키 별칭만 포함됩니다.

```bash
terraform -chdir=infra/dev output -json secret_parameter_names
terraform -chdir=infra/dev output -raw secret_parameter_kms_key_alias
```

아래 파라미터를 생성합니다.

| 이름 | 값 | 필수 여부 |
|---|---|---|
| `/team2/dev/secrets/AUTH_JWT_SECRET_BASE64` | 32바이트 이상을 Base64로 표현한 JWT 서명 키 | 필수 |
| `/team2/dev/secrets/KAKAO_APP_ID` | 카카오 앱 ID(숫자) | 필수 |
| `/team2/dev/secrets/KAKAO_ADMIN_KEY` | 카카오 어드민 키 | 필수 |
| `/team2/dev/secrets/AVATAR_SIGNING_KEY` | CloudFront 공개 키에 대응하는 RSA-2048 PKCS#8 DER의 Base64 개인 키 | 아바타 업로드 활성화 시 필수 |

`avatar_signing_key_parameter`를 지정한 경우 `secret_parameter_names` 출력에 표시된 실제 경로를 아래 콘솔과 CLI 예제에 사용합니다.

등록하는 IAM 주체에는 해당 파라미터의 `ssm:PutParameter`와 키의 `kms:Encrypt` 권한이 필요합니다. 기존 환경에서는 EC2 교체 전에 기존 JWT와 CloudFront 키의 원본을 확보해 같은 값으로 등록합니다. JWT 키가 바뀌면 기존 액세스 토큰은 무효화됩니다.

#### AWS 콘솔에서 등록

서울 리전(`ap-northeast-2`)의 [Systems Manager 콘솔](https://console.aws.amazon.com/systems-manager/)에서 **Parameter Store → Create parameter**를 선택합니다.

| 입력 항목 | 설정 |
|---|---|
| Name | `/team2/dev/secrets/AUTH_JWT_SECRET_BASE64` 또는 `/team2/dev/secrets/AVATAR_SIGNING_KEY` |
| Tier | `Standard` |
| Type | `SecureString` |
| Data type | `text` |
| KMS key ID | 내 계정의 `alias/team2-dev-parameter-store` 선택 |
| Value | 해당 키의 Base64 문자열을 그대로 입력 |

**Create parameter**를 누르면 등록됩니다. 프로필 사진 업로드를 사용하는 경우 두 번째 파라미터도 같은 방식으로 등록합니다. [AWS 콘솔 등록 안내](https://docs.aws.amazon.com/systems-manager/latest/userguide/parameter-create-console.html)

#### AWS CLI에서 등록

새 개발 환경의 JWT 키는 생성과 동시에 Parameter Store에 전달할 수 있습니다. 다음 명령은 값을 파일이나 터미널에 출력하지 않습니다.

```bash
openssl rand -base64 32 | tr -d '\n' | aws --profile team2-dev --region ap-northeast-2 \
  ssm put-parameter \
  --name /team2/dev/secrets/AUTH_JWT_SECRET_BASE64 \
  --type SecureString --tier Standard \
  --key-id alias/team2-dev-parameter-store --value file:///dev/stdin
```

기존 JWT 키를 옮길 때는 아래 명령으로 기존 Base64 값을 입력합니다. 입력할 때 화면에 표시되지 않습니다.

```bash
python3 -c 'import getpass, sys; sys.stdout.write(getpass.getpass("Existing JWT key: "))' | \
  aws --profile team2-dev --region ap-northeast-2 ssm put-parameter \
  --name /team2/dev/secrets/AUTH_JWT_SECRET_BASE64 \
  --type SecureString --tier Standard \
  --key-id alias/team2-dev-parameter-store --value file:///dev/stdin
```

CloudFront 개인 키는 대응하는 공개 키가 등록된 상태에서 다음과 같이 PKCS#8 DER를 Base64로 인코딩해 저장합니다. 앞에서 키 쌍을 생성했다면 `/path/to/private-key.pem` 대신 `$AVATAR_KEY_DIR/private.pem`을 사용합니다.

```bash
openssl pkcs8 -topk8 -nocrypt -in /path/to/private-key.pem -outform DER | openssl base64 -A | \
  aws --profile team2-dev --region ap-northeast-2 ssm put-parameter \
  --name /team2/dev/secrets/AVATAR_SIGNING_KEY \
  --type SecureString --tier Standard \
  --key-id alias/team2-dev-parameter-store --value file:///dev/stdin
```

이미 존재하는 파라미터의 값을 의도적으로 변경할 때만 `--overwrite`를 추가합니다. [AWS CLI 등록 안내](https://docs.aws.amazon.com/systems-manager/latest/userguide/param-create-cli.html)

사진 서명 키 등록에 성공한 뒤 앞에서 생성한 임시 개인 키 파일을 정리합니다.

```bash
rm "$AVATAR_KEY_DIR/private.pem" "$AVATAR_KEY_DIR/public.pem"
rmdir "$AVATAR_KEY_DIR"
```

#### 등록 확인 및 적용

값을 출력하지 않고 등록된 이름, 타입, 암호화 키, 버전을 확인합니다.

```bash
aws --profile team2-dev --region ap-northeast-2 ssm describe-parameters \
  --parameter-filters 'Key=Name,Option=BeginsWith,Values=/team2/dev/secrets/' \
  --query 'Parameters[].{Name:Name,Type:Type,Key:KeyId,Version:Version}' --output table
```

등록 후 앱이 시작될 때 자동으로 읽습니다. 기존 서비스에 설정한 `AUTH_JWT_SECRET_BASE64` 값이 남아 있다면 파라미터를 등록하고 배포 성공을 확인한 뒤 해당 systemd 설정을 제거합니다.
값을 갱신할 때도 같은 파라미터의 버전을 업데이트하고 Session Manager에서 `sudo systemctl restart team2-server`를 실행한 뒤 `curl --fail http://127.0.0.1:8080/actuator/health`로 확인합니다. CloudFront 개인 키 교체 시 대응하는 공개 키를 먼저 신뢰 키 그룹에 추가하고 서비스에 설정합니다.

### 앱 설정

카카오 앱 ID와 어드민 키는 JWT 키와 같은 방식으로 `/team2/dev/secrets/KAKAO_APP_ID` · `/team2/dev/secrets/KAKAO_ADMIN_KEY`에 `SecureString`(전용 KMS 키)으로 등록합니다. 서버 설정에 따로 넣을 값은 없습니다.

프로필 사진 업로드를 활성화한 경우 [앱 설정 연결](#기존-ec2에서-앱-설정-연결)의 외부 설정 파일도 준비합니다. EC2를 교체하면 새 인스턴스에 다시 적용합니다.

### GitHub Variables 등록·첫 배포

저장소의 **Settings → Secrets and variables → Actions → Variables**에 `github_variables` 출력의 키와 값을 등록합니다.

| Variable | 초기 설정 |
|---|---|
| `AWS_REGION` | 출력값 (`ap-northeast-2`) |
| `DEV_DEPLOY_ROLE_ARN` | 생성된 GitHub 배포 역할 ARN |
| `DEV_EC2_INSTANCE_ID` | 생성된 EC2 ID |
| `DEV_ARTIFACT_BUCKET` | 생성된 배포 버킷 이름 |
| `DEV_SSM_DOCUMENT_NAME` | 출력값 (`team2-dev-deploy`) |
| `DEV_API_URL` | 도메인 연결 전 빈 값 |
| `DEV_DEPLOY_ENABLED` | 처음에는 `false`, 설정 확인 후 `true` |

AWS Access Key·DB 비밀번호·SSH 키를 GitHub Secrets에 등록하는 단계는 없습니다.
`github_variables`의 `DEV_DEPLOY_ENABLED` 출력은 항상 `false`이므로 이후 출력값 갱신 시 기존 활성화 설정을 확인합니다.

워크플로를 포함한 PR을 `develop`으로 머지하면 CI 통과 후 배포됩니다. 이미 머지했다면 최신 develop 실행의 **Re-run all jobs**로 시작할 수 있습니다.
기본 브랜치에도 워크플로가 있으면 **Run workflow → develop**도 가능합니다. 개발 CD는 `develop`에서 동작합니다.

Actions에서 `App CI`·`Terraform and deployment checks`·`Deploy dev via SSM`의 성공을 확인합니다.
배포 성공에는 EC2 내부 health 확인이 포함됩니다. 브랜치 보호의 필수 검사에는 앞의 두 CI 검사를 등록합니다.

## 6. 도메인·HTTPS 연결

도메인이 준비되면 DNS에서 API 도메인의 A 레코드를 다음 고정 IP로 지정하고 잘못된 AAAA 레코드를 정리합니다.

```bash
terraform -chdir=infra/dev output -raw public_ip
```

dev 입력값의 `api_domain`·`frontend_origin`을 실제 값으로 바꾸고 `enable_https=true`로 설정합니다.
[로컬 변경 반영 순서](infrastructure.md#로컬에서-인프라-변경-반영)로 적용한 뒤, 새 EC2 ID와 HTTPS API 주소를 GitHub Variables에 갱신하고 앱을 재배포합니다.
이 변경에서는 EC2가 교체됩니다. `DEV_API_URL`은 `https://실제-API-도메인` 형식이며, Caddy 인증서 발급 후 외부 HTTPS health까지 배포 검증에 포함됩니다.

## 7. 기존 환경 연결

이미 구축된 환경에 합류할 때는 담당자에게 현재 계정·버킷·사양 등 입력값을 받아 1·2단계를 완료합니다.
기존 State 버킷에 연결합니다.

```bash
cp infra/bootstrap/backend.tf.example infra/bootstrap/backend.tf
terraform -chdir=infra/bootstrap init -backend-config=backend.hcl -lockfile=readonly
terraform -chdir=infra/dev init -backend-config=backend.hcl -lockfile=readonly
```

이후의 변경 작업은 [로컬 변경 반영 순서](infrastructure.md#로컬에서-인프라-변경-반영)를 따릅니다.

기존 환경을 Parameter Store 기반으로 전환하는 경우 EC2 시작 설정이 변경되어 EC2가 교체됩니다. 기존 서명 키를 확보하고 Terraform plan을 검토한 후 적용합니다. 새 EC2에 JAR을 배포하기 전에 [애플리케이션 비밀값 등록](#애플리케이션-비밀값-등록)과 [앱 설정](#앱-설정)을 완료하고 변경된 EC2 ID를 GitHub Variables에 갱신합니다.
