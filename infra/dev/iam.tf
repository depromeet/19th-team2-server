resource "aws_iam_role" "app" {
  name = "team2-dev-ec2"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect    = "Allow"
      Principal = { Service = "ec2.amazonaws.com" }
      Action    = "sts:AssumeRole"
    }]
  })
}

resource "aws_iam_role_policy_attachment" "ssm" {
  role       = aws_iam_role.app.name
  policy_arn = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
}

resource "aws_iam_role_policy" "app" {
  role = aws_iam_role.app.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["s3:GetObject"]
        Resource = "${aws_s3_bucket.artifacts.arn}/releases/*"
      },
      {
        Effect   = "Allow"
        Action   = ["secretsmanager:GetSecretValue"]
        Resource = aws_db_instance.database.master_user_secret[0].secret_arn
      },
      {
        Sid      = "ReadApplicationSecrets"
        Effect   = "Allow"
        Action   = ["ssm:GetParameter"]
        Resource = local.secret_parameter_arns
      },
      {
        Sid      = "ReadAvatarConfiguration"
        Effect   = "Allow"
        Action   = ["ssm:GetParameters"]
        Resource = local.avatar_configuration_arns
      },
      {
        # AmazonSSMManagedInstanceCore also allows GetParameter(s) on every parameter.
        Sid         = "RestrictParameterReads"
        Effect      = "Deny"
        Action      = ["ssm:GetParameter*"]
        NotResource = concat(local.secret_parameter_arns, local.avatar_configuration_arns)
      },
      {
        Sid      = "DenyParameterHistoryAndPathReads"
        Effect   = "Deny"
        Action   = ["ssm:GetParameterHistory", "ssm:GetParametersByPath"]
        Resource = "*"
      },
      {
        Sid      = "DecryptApplicationSecrets"
        Effect   = "Allow"
        Action   = ["kms:Decrypt"]
        Resource = aws_kms_key.parameter_store.arn
        Condition = {
          StringEquals = {
            "kms:ViaService"                      = "ssm.${var.aws_region}.amazonaws.com"
            "kms:EncryptionContext:PARAMETER_ARN" = local.secret_parameter_arns
          }
        }
      }
    ]
  })
}

resource "aws_iam_role_policy" "avatars" {
  count = var.enable_avatar_uploads ? 1 : 0
  name  = "team2-dev-avatar-uploads"
  role  = aws_iam_role.app.id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["s3:PutObject", "s3:GetObject", "s3:DeleteObject"]
        Resource = "${aws_s3_bucket.avatars[0].arn}/avatars/uploads/*"
      },
      {
        Effect    = "Allow"
        Action    = "s3:ListBucket"
        Resource  = aws_s3_bucket.avatars[0].arn
        Condition = { StringLike = { "s3:prefix" = ["avatars/uploads/", "avatars/uploads/*"] } }
      },
      {
        Effect   = "Allow"
        Action   = "ssm:GetParameter"
        Resource = "arn:aws:ssm:${var.aws_region}:${var.aws_account_id}:parameter${var.avatar_signing_key_parameter}"
      }
    ]
  })
}

resource "aws_iam_instance_profile" "app" {
  name = "team2-dev"
  role = aws_iam_role.app.name
}

resource "aws_iam_openid_connect_provider" "github" {
  count          = var.existing_github_oidc_provider_arn == null ? 1 : 0
  url            = "https://token.actions.githubusercontent.com"
  client_id_list = ["sts.amazonaws.com"]
}

resource "aws_iam_role" "deploy" {
  name = "team2-dev-github-deploy"
  assume_role_policy = jsonencode({
    Version = "2012-10-17"
    Statement = [{
      Effect = "Allow"
      Principal = {
        Federated = var.existing_github_oidc_provider_arn != null ? var.existing_github_oidc_provider_arn : aws_iam_openid_connect_provider.github[0].arn
      }
      Action = "sts:AssumeRoleWithWebIdentity"
      Condition = {
        StringEquals = {
          "token.actions.githubusercontent.com:aud" = "sts.amazonaws.com"
          # 저장소 OIDC 설정이 불변 subject 를 쓰면 sub 에 조직 · 저장소 ID 가 붙는다. 이전 형식도 함께 허용한다.
          # 롤백 workflow 는 승인이 필요한 production environment 에서만 실행된다.
          "token.actions.githubusercontent.com:sub" = [
            "${var.github_oidc_subject_prefix}:ref:refs/heads/main",
            "repo:${var.github_repository}:ref:refs/heads/main",
            "${var.github_oidc_subject_prefix}:environment:${var.github_rollback_environment}",
            "repo:${var.github_repository}:environment:${var.github_rollback_environment}",
          ]
        }
      }
    }]
  })
}

resource "aws_iam_role_policy" "deploy" {
  role = aws_iam_role.deploy.id
  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Effect   = "Allow"
        Action   = ["s3:PutObject", "s3:AbortMultipartUpload", "s3:GetObject"]
        Resource = "${aws_s3_bucket.artifacts.arn}/releases/*"
      },
      {
        Effect    = "Allow"
        Action    = ["s3:ListBucket"]
        Resource  = aws_s3_bucket.artifacts.arn
        Condition = { StringLike = { "s3:prefix" = ["releases/*"] } }
      },
      {
        Effect   = "Allow"
        Action   = ["ec2:DescribeInstances"]
        Resource = "*"
      },
      {
        Effect   = "Allow"
        Action   = ["ssm:SendCommand"]
        Resource = [aws_instance.app.arn, aws_ssm_document.deploy.arn]
      },
      {
        Effect   = "Allow"
        Action   = ["ssm:GetCommandInvocation"]
        Resource = "*"
      }
    ]
  })
}
