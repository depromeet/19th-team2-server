output "ec2_instance_id" {
  value = aws_instance.app.id
}

output "public_ip" {
  value = aws_eip.app.public_ip
}

output "rds_endpoint" {
  value = aws_db_instance.database.endpoint
}

output "db_secret_arn" {
  value = aws_db_instance.database.master_user_secret[0].secret_arn
}

output "avatar_environment" {
  description = "프로필 사진 저장소와 CloudFront 공개 키 ID, SSM 파라미터 경로를 앱에 전달하는 환경 변수."
  value       = local.avatar_environment
}

output "avatar_application_properties" {
  description = "기존 EC2의 Spring Boot 외부 설정 파일에 저장할 프로필 사진 구성."
  value = join("\n", concat(
    ["app.member.avatar-uploads.enabled=${local.avatar_environment.AVATAR_UPLOADS_ENABLED}"],
    var.enable_avatar_uploads ? [
      "app.member.avatar-uploads.region=${local.avatar_environment.AVATAR_AWS_REGION}",
      "app.member.avatar-uploads.bucket=${local.avatar_environment.AVATAR_UPLOADS_BUCKET}",
      "app.member.avatar-uploads.base-url=${local.avatar_environment.AVATAR_IMAGE_BASE_URL}",
      "app.member.avatar-uploads.public-key-id=${local.avatar_environment.AVATAR_CLOUDFRONT_PUBLIC_KEY_ID}",
      "app.member.avatar-uploads.signing-key-parameter=${local.avatar_environment.AVATAR_SIGNING_KEY_PARAMETER}"
    ] : []
  ))
}

output "secret_parameter_names" {
  description = "Parameter Store에 등록할 애플리케이션 SecureString 이름"
  value       = local.secret_parameters
}

output "secret_parameter_kms_key_alias" {
  value = aws_kms_alias.parameter_store.name
}

output "github_variables" {
  description = "GitHub Settings > Secrets and variables > Actions > Variables에 등록. 배포 활성화는 설정 확인 후 수동으로 변경하세요."
  value = {
    AWS_REGION            = var.aws_region
    DEV_DEPLOY_ROLE_ARN   = aws_iam_role.deploy.arn
    DEV_EC2_INSTANCE_ID   = aws_instance.app.id
    DEV_ARTIFACT_BUCKET   = aws_s3_bucket.artifacts.id
    DEV_SSM_DOCUMENT_NAME = aws_ssm_document.deploy.name
    DEV_API_URL           = var.enable_https ? "https://${var.api_domain}" : ""
    DEV_DEPLOY_ENABLED    = "false"
  }
}
