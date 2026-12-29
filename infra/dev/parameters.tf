locals {
  deployment_env = "dev"
  secret_parameters = merge({
    AUTH_JWT_SECRET_BASE64     = "/team2/${local.deployment_env}/secrets/AUTH_JWT_SECRET_BASE64"
    AVATAR_SIGNING_KEY         = var.avatar_signing_key_parameter
    KAKAO_APP_ID               = "/team2/${local.deployment_env}/secrets/KAKAO_APP_ID"
    KAKAO_ADMIN_KEY            = "/team2/${local.deployment_env}/secrets/KAKAO_ADMIN_KEY"
    APPLE_CLIENT_ID            = "/team2/${local.deployment_env}/secrets/APPLE_CLIENT_ID"
    APPLE_TEAM_ID              = "/team2/${local.deployment_env}/secrets/APPLE_TEAM_ID"
    APPLE_KEY_ID               = "/team2/${local.deployment_env}/secrets/APPLE_KEY_ID"
    APPLE_PRIVATE_KEY          = "/team2/${local.deployment_env}/secrets/APPLE_PRIVATE_KEY"
    APPLE_TOKEN_ENCRYPTION_KEY = "/team2/${local.deployment_env}/secrets/APPLE_TOKEN_ENCRYPTION_KEY"
  }, local.monitoring_secret_parameters)
  monitoring_secret_parameters = var.enable_monitoring ? {
    for name in local.monitoring_parameter_names : name => "/team2/${local.deployment_env}/secrets/${name}"
  } : {}
  secret_parameter_arns = [
    for name in values(local.secret_parameters) : "arn:aws:ssm:${var.aws_region}:${var.aws_account_id}:parameter${name}"
  ]
  avatar_configuration_names = [
    "AVATAR_UPLOADS_ENABLED",
    "AVATAR_AWS_REGION",
    "AVATAR_UPLOADS_BUCKET",
    "AVATAR_IMAGE_BASE_URL",
    "AVATAR_CLOUDFRONT_PUBLIC_KEY_ID",
    "AVATAR_SIGNING_KEY_PARAMETER",
  ]
  avatar_configuration_arns = [
    for name in local.avatar_configuration_names : "arn:aws:ssm:${var.aws_region}:${var.aws_account_id}:parameter/team2/${local.deployment_env}/${name}"
  ]
}

# Only non-secret application settings are managed by Terraform.
resource "aws_ssm_parameter" "avatar_configuration" {
  for_each = local.avatar_environment
  name     = "/team2/${local.deployment_env}/${each.key}"
  type     = "String"
  value    = each.value
}

# Values are registered separately in Parameter Store, so Terraform state never contains them.
resource "aws_kms_key" "parameter_store" {
  description         = "Team2 dev application secrets in Parameter Store"
  enable_key_rotation = true

  lifecycle {
    prevent_destroy = true
  }
}

resource "aws_kms_alias" "parameter_store" {
  name          = "alias/team2-dev-parameter-store"
  target_key_id = aws_kms_key.parameter_store.key_id
}
