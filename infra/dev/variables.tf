variable "aws_region" {
  type    = string
  default = "ap-northeast-2"
}

variable "aws_account_id" {
  type = string
  validation {
    condition     = can(regex("^[0-9]{12}$", var.aws_account_id)) && var.aws_account_id != "000000000000"
    error_message = "실제 12자리 AWS 계정 ID를 입력하세요."
  }
}

variable "artifact_bucket_name" {
  type = string
  validation {
    condition     = can(regex("^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$", var.artifact_bucket_name)) && !strcontains(lower(var.artifact_bucket_name), "replace")
    error_message = "실제 고유한 소문자 배포 버킷 이름을 입력하세요."
  }
}

variable "enable_avatar_uploads" {
  description = "프로필 사진용 S3·CloudFront와 관련 IAM 권한을 생성합니다."
  type        = bool
  default     = false
}

variable "avatar_bucket_name" {
  description = "프로필 사진 업로드용 비공개 S3 버킷 이름."
  type        = string
  default     = null
  validation {
    condition = var.avatar_bucket_name == null ? !var.enable_avatar_uploads : (
      can(regex("^[a-z0-9][a-z0-9-]{1,61}[a-z0-9]$", var.avatar_bucket_name)) &&
      !strcontains(lower(var.avatar_bucket_name), "replace") && var.avatar_bucket_name != var.artifact_bucket_name
    )
    error_message = "사진 업로드를 켜려면 배포 버킷과 다른 실제 고유 S3 버킷 이름을 입력하세요."
  }
}

variable "avatar_cloudfront_public_key_pem" {
  description = "SSM에 따로 저장한 RSA-2048 개인 키와 짝을 이루는 CloudFront 공개 키 PEM."
  type        = string
  default     = null
  validation {
    condition     = var.avatar_cloudfront_public_key_pem == null ? !var.enable_avatar_uploads : can(regex("^-----BEGIN PUBLIC KEY-----\\r?\\n[A-Za-z0-9+/=\\r\\n]+-----END PUBLIC KEY-----$", trimspace(var.avatar_cloudfront_public_key_pem)))
    error_message = "사진 업로드를 켜려면 RSA-2048 공개 키 PEM을 입력하세요."
  }
}

variable "avatar_signing_key_parameter" {
  description = "RSA-2048 개인 키를 Base64 PKCS#8 DER로 저장한 SSM SecureString 경로."
  type        = string
  default     = "/team2/dev/secrets/AVATAR_SIGNING_KEY"
  validation {
    condition     = can(regex("^(/[A-Za-z0-9_.-]+)+$", var.avatar_signing_key_parameter))
    error_message = "SSM SecureString의 절대 경로를 입력하세요."
  }
}

variable "github_oidc_subject_prefix" {
  description = "GitHub OIDC 토큰 sub 의 저장소 부분. 저장소가 불변 subject(use_immutable_subject)를 쓰면 조직 · 저장소 ID 가 붙는다."
  type        = string
  default     = "repo:depromeet@18240792/19th-team2-server@1453943813"
  validation {
    condition     = can(regex("^repo:[^:]+$", var.github_oidc_subject_prefix))
    error_message = "github_oidc_subject_prefix는 repo:로 시작하고 ref 부분은 포함하지 않습니다."
  }
}

variable "github_rollback_environment" {
  description = "롤백 workflow 가 쓰는 GitHub environment. 승인자를 지정해 둔다."
  type        = string
  default     = "production"
  validation {
    condition     = can(regex("^[A-Za-z0-9_.-]+$", var.github_rollback_environment))
    error_message = "github_rollback_environment는 영문 · 숫자 · _ . - 만 씁니다."
  }
}

variable "github_repository" {
  type    = string
  default = "depromeet/19th-team2-server"
  validation {
    condition     = can(regex("^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$", var.github_repository)) && !strcontains(lower(var.github_repository), "replace_me")
    error_message = "github_repository는 실제 OWNER/REPOSITORY여야 합니다."
  }
}

variable "existing_github_oidc_provider_arn" {
  description = "계정에 GitHub OIDC provider가 이미 있으면 ARN을 입력합니다. 없으면 새로 만듭니다."
  type        = string
  default     = null
  nullable    = true
  validation {
    condition     = var.existing_github_oidc_provider_arn == null ? true : can(regex("^arn:aws:iam::[0-9]{12}:oidc-provider/token.actions.githubusercontent.com$", var.existing_github_oidc_provider_arn))
    error_message = "기존 GitHub OIDC provider의 ARN을 입력하세요."
  }
}

variable "instance_type" {
  type    = string
  default = "t4g.micro"
  validation {
    condition     = contains(["t4g.micro", "t4g.small"], var.instance_type)
    error_message = "검증한 ARM64 사양인 t4g.micro 또는 t4g.small을 선택하세요."
  }
}

variable "jvm_max_heap" {
  type    = string
  default = "384m"
  validation {
    condition = try(
      tonumber(regex("^([1-9][0-9]*)([mg])$", var.jvm_max_heap)[0]) * (endswith(var.jvm_max_heap, "g") ? 1024 : 1) >= 128,
      false
    )
    error_message = "jvm_max_heap은 초기 heap(-Xms128m) 이상이어야 합니다. 예: 128m, 384m, 1g."
  }
}

variable "release_retention_count" {
  description = "EC2에 보관할 JAR 릴리스 개수. 실행본과 복구 대상을 우선 보존합니다."
  type        = number
  default     = 5
  validation {
    condition     = var.release_retention_count >= 3 && floor(var.release_retention_count) == var.release_retention_count
    error_message = "실행본과 복구 대상을 보존할 수 있도록 3 이상의 정수를 입력하세요."
  }
}

variable "db_engine_version" {
  description = "서울에서 지원되는 PostgreSQL 18 마이너 버전. AWS CLI로 확인 후 입력합니다."
  type        = string
  validation {
    condition     = can(regex("^18\\.[0-9]+$", var.db_engine_version))
    error_message = "지원되는 PostgreSQL 18 마이너 버전(18.x)을 입력하세요."
  }
}

variable "db_instance_class" {
  type = string
  validation {
    condition     = can(regex("^db\\.[a-z0-9]+\\.[a-z0-9]+$", var.db_instance_class))
    error_message = "PostgreSQL 18에서 생성 가능한 실제 DB 클래스를 입력하세요."
  }
}

variable "db_allocated_storage" {
  type    = number
  default = 20
  validation {
    condition     = var.db_allocated_storage >= 20 && floor(var.db_allocated_storage) == var.db_allocated_storage
    error_message = "gp3 최소 용량과 AWS 조회 결과에 맞는 정수 GiB를 입력하세요."
  }
}

variable "db_backup_retention_period" {
  type    = number
  default = 1
  validation {
    condition     = var.db_backup_retention_period >= 1 && var.db_backup_retention_period <= 35 && floor(var.db_backup_retention_period) == var.db_backup_retention_period
    error_message = "RDS 자동 백업 보관 기간은 1~35 사이의 정수 일수로 입력하세요. AWS 무료 플랜 계정은 1일까지만 허용됩니다."
  }
}

variable "enable_https" {
  type    = bool
  default = false
}

variable "api_domain" {
  type    = string
  default = "api.example.com"
  validation {
    condition     = can(regex("^[a-z0-9]([a-z0-9.-]*[a-z0-9])?\\.[a-z]{2,}$", var.api_domain))
    error_message = "api_domain에는 프로토콜 없이 소문자 DNS 이름만 입력하세요."
  }
}

variable "frontend_origin" {
  type    = string
  default = "https://app.example.com"
  validation {
    condition     = can(regex("^https?://[A-Za-z0-9.-]+(:[0-9]+)?$", var.frontend_origin))
    error_message = "경로와 마지막 / 없이 실제 프론트 origin을 입력하세요."
  }
}

variable "caddy_version" {
  type    = string
  default = "2.11.9"
  validation {
    condition     = can(regex("^[0-9]+\\.[0-9]+\\.[0-9]+$", var.caddy_version))
    error_message = "검증한 Caddy 릴리스 버전을 입력하세요."
  }
}

variable "swap_size_mib" {
  description = "EC2 스왑 파일 크기(MiB). 0이면 만들지 않습니다."
  type        = number
  default     = 1024
  validation {
    condition     = var.swap_size_mib >= 0 && var.swap_size_mib <= 4096 && floor(var.swap_size_mib) == var.swap_size_mib
    error_message = "스왑 크기는 0~4096 사이의 정수 MiB로 입력하세요."
  }
}

variable "enable_monitoring" {
  description = "EC2에 Grafana Alloy를 설치해 지표 · 로그 · trace를 Grafana Cloud로 보냅니다. 주소 · 사용자 ID · 토큰은 Parameter Store에 등록합니다."
  type        = bool
  default     = false
}


variable "alloy_version" {
  type    = string
  default = "1.22.1"
  validation {
    condition     = can(regex("^[0-9]+\\.[0-9]+\\.[0-9]+$", var.alloy_version))
    error_message = "검증한 Grafana Alloy 릴리스 버전을 입력하세요."
  }
}
