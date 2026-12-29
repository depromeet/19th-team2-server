mock_provider "aws" {
  mock_data "aws_availability_zones" {
    defaults = { names = ["ap-northeast-2a", "ap-northeast-2c"] }
  }
  mock_data "aws_ssm_parameter" {
    defaults = { value = "ami-0123456789abcdef0" }
  }
  mock_resource "aws_db_instance" {
    defaults = {
      master_user_secret = [{
        secret_arn    = "arn:aws:secretsmanager:ap-northeast-2:123456789012:secret:test"
        secret_status = "active"
        kms_key_id    = "arn:aws:kms:ap-northeast-2:123456789012:key/test"
      }]
    }
  }
  mock_resource "aws_iam_role" {
    defaults = { arn = "arn:aws:iam::123456789012:role/test" }
  }
  mock_resource "aws_kms_key" {
    defaults = { arn = "arn:aws:kms:ap-northeast-2:123456789012:key/test" }
  }
}

variables {
  aws_account_id                   = "123456789012"
  artifact_bucket_name             = "team2-artifacts-test-123456789012"
  db_engine_version                = "18.1"
  db_instance_class                = "db.t4g.micro"
  frontend_origin                  = "https://app.test"
  avatar_cloudfront_public_key_pem = <<-PEM
    -----BEGIN PUBLIC KEY-----
    MIIBIjANBgkqhkiG9w0BAQEFAAOCAQ8AMIIBCgKCAQEAvZ5RFWDR79Fq/Lu5h42M
    67r6BJhj++lEksdNGR1FPesok9+nX9GdxRj3MEAZzA/h0u4IZ/+cqyT9qceQJcVV
    0fpfPKJOu9+QgEJMx6z+SLvg4bgTeIx02QBuLzAbG5XWs+hJCZEE8zPNR1RuSO20
    n7/qypqc4v9oQ8yCmJe4uHBqDM3jdAo8fYwMMIwaU22WgyiEoKQVgAIfJpXvstbl
    cA2/Z0eHRBjVQSg/JTvxD1TqrGRjwfZd9dIs5WmA4Yvu7HYFSSDih3xmwFYQJ8RT
    cBzqpkheyTKVeshpYwsRsWeHGagoEGr4CqGmPnVgPX6lmQ/Vs3sHOfAFXp2A2eU9
    wQIDAQAB
    -----END PUBLIC KEY-----
  PEM
}

run "private_database_and_no_ssh" {
  command = apply
  assert {
    condition     = !aws_db_instance.database.publicly_accessible && !aws_db_instance.database.multi_az && aws_db_instance.database.storage_encrypted && aws_db_instance.database.deletion_protection
    error_message = "The development database must be private, encrypted and deletion protected."
  }
  assert {
    condition     = toset([for rule in aws_vpc_security_group_ingress_rule.http : rule.from_port]) == toset([80, 443])
    error_message = "Only HTTP and HTTPS can be publicly exposed."
  }
  assert {
    condition = toset(jsondecode(aws_iam_role.deploy.assume_role_policy).Statement[0].Condition.StringEquals["token.actions.githubusercontent.com:sub"]) == toset([
      "repo:depromeet@18240792/19th-team2-server@1453943813:ref:refs/heads/main",
      "repo:depromeet/19th-team2-server:ref:refs/heads/main",
      "repo:depromeet@18240792/19th-team2-server@1453943813:environment:production",
      "repo:depromeet/19th-team2-server:environment:production",
    ])
    error_message = "Only main and the approved rollback environment may obtain the deployment role."
  }
  assert {
    condition     = !var.enable_https && jsondecode(aws_ssm_document.deploy.content).parameters.ReleaseKey.interpolationType == "ENV_VAR"
    error_message = "DNS can remain pending and SSM parameters must not be interpolated as shell source."
  }
  assert {
    condition     = jsondecode(local.server_config).release_retention_count == 5
    error_message = "EC2 deployment configuration must retain five releases by default."
  }
  assert {
    condition     = jsondecode(local.server_config).jvm_max_heap == "384m"
    error_message = "The default maximum heap must remain 384m."
  }
  assert {
    condition     = length(aws_s3_bucket.avatars) == 0 && length(aws_cloudfront_distribution.avatars) == 0 && length(aws_iam_role_policy.avatars) == 0 && local.avatar_environment.AVATAR_UPLOADS_ENABLED == "false"
    error_message = "Avatar infrastructure must be opt-in and uploads must be disabled by default."
  }
  assert {
    condition     = output.avatar_application_properties == "app.member.avatar-uploads.enabled=false"
    error_message = "The external configuration must disable uploads when storage is disabled."
  }
  assert {
    condition = (
      aws_db_instance.database.manage_master_user_password &&
      jsondecode(local.server_config).deployment_env == "dev" &&
      jsondecode(local.server_config).secret_parameters == {
        AUTH_JWT_SECRET_BASE64     = "/team2/dev/secrets/AUTH_JWT_SECRET_BASE64"
        AVATAR_SIGNING_KEY         = "/team2/dev/secrets/AVATAR_SIGNING_KEY"
        KAKAO_APP_ID               = "/team2/dev/secrets/KAKAO_APP_ID"
        KAKAO_ADMIN_KEY            = "/team2/dev/secrets/KAKAO_ADMIN_KEY"
        APPLE_CLIENT_ID            = "/team2/dev/secrets/APPLE_CLIENT_ID"
        APPLE_TEAM_ID              = "/team2/dev/secrets/APPLE_TEAM_ID"
        APPLE_KEY_ID               = "/team2/dev/secrets/APPLE_KEY_ID"
        APPLE_PRIVATE_KEY          = "/team2/dev/secrets/APPLE_PRIVATE_KEY"
        APPLE_TOKEN_ENCRYPTION_KEY = "/team2/dev/secrets/APPLE_TOKEN_ENCRYPTION_KEY"
      }
    )
    error_message = "RDS manages its password and application secrets use environment-specific parameter names."
  }
  assert {
    condition = anytrue([
      for statement in jsondecode(aws_iam_role_policy.app.policy).Statement : try(
        statement.Sid == "RestrictParameterReads" && statement.Effect == "Deny" &&
        toset(statement.Action) == toset(["ssm:GetParameter*"]) &&
        toset(statement.NotResource) == toset(concat(local.secret_parameter_arns, local.avatar_configuration_arns)),
        false
      )
    ])
    error_message = "The EC2 SSM managed policy must not grant access to unrelated parameter values."
  }
  assert {
    condition = anytrue([
      for statement in jsondecode(aws_iam_role_policy.app.policy).Statement : try(
        statement.Sid == "DecryptApplicationSecrets" && statement.Effect == "Allow" &&
        toset(statement.Action) == toset(["kms:Decrypt"]) && statement.Resource == aws_kms_key.parameter_store.arn &&
        statement.Condition.StringEquals["kms:ViaService"] == "ssm.ap-northeast-2.amazonaws.com" &&
        toset(statement.Condition.StringEquals["kms:EncryptionContext:PARAMETER_ARN"]) == toset(local.secret_parameter_arns),
        false
      )
    ]) && aws_kms_key.parameter_store.enable_key_rotation
    error_message = "Only the designated application secrets may be decrypted with the environment's rotating key."
  }
}

run "reject_heap_smaller_than_initial_heap" {
  command = plan
  variables {
    jvm_max_heap = "64m"
  }
  expect_failures = [var.jvm_max_heap]
}

run "reject_heap_just_below_initial_heap" {
  command = plan
  variables {
    jvm_max_heap = "127m"
  }
  expect_failures = [var.jvm_max_heap]
}

run "reject_invalid_heap_unit" {
  command = plan
  variables {
    jvm_max_heap = "128mb"
  }
  expect_failures = [var.jvm_max_heap]
}

run "allow_heap_equal_to_initial_heap" {
  command = plan
  variables {
    jvm_max_heap = "128m"
  }
}

run "allow_heap_in_gibibytes" {
  command = plan
  variables {
    jvm_max_heap = "1g"
  }
}

run "reject_retention_that_cannot_preserve_rollback_targets" {
  command = plan
  variables {
    release_retention_count = 2
  }
  expect_failures = [var.release_retention_count]
}

run "reject_placeholder_https" {
  command = plan
  variables {
    enable_https = true
  }
  expect_failures = [aws_instance.app]
}

run "avatar_storage_only_plan" {
  command = plan
  variables {
    enable_avatar_uploads = true
    avatar_bucket_name    = "team2-avatars-test-123456789012"
  }
  plan_options {
    target = [
      aws_s3_bucket_policy.avatars,
      aws_s3_bucket_ownership_controls.avatars,
      aws_s3_bucket_server_side_encryption_configuration.avatars,
      aws_s3_bucket_cors_configuration.avatars,
      aws_s3_object.default_avatar,
      aws_iam_role_policy.avatars,
    ]
  }
  assert {
    condition     = aws_s3_bucket.avatars[0].bucket == var.avatar_bucket_name && aws_cloudfront_distribution.avatars[0].enabled && aws_iam_role_policy.avatars[0].name == "team2-dev-avatar-uploads"
    error_message = "The targeted plan must select the avatar storage, distribution and IAM policy."
  }
  assert {
    condition     = aws_s3_object.default_avatar[0].key == "avatars/defaults/default-v1.webp"
    error_message = "The storage plan must include the default avatar upload."
  }
}

run "avatar_uploads_private_storage" {
  command = apply
  variables {
    enable_avatar_uploads = true
    avatar_bucket_name    = "team2-avatars-test-123456789012"
  }

  assert {
    condition     = aws_instance.app.id == run.private_database_and_no_ssh.ec2_instance_id && aws_eip.app.public_ip == run.private_database_and_no_ssh.public_ip
    error_message = "Enabling avatar storage must preserve the existing EC2 instance and public IP."
  }
  assert {
    condition     = !contains(keys(jsondecode(local.server_config)), "avatar_environment")
    error_message = "Avatar configuration must remain independent of EC2 user data."
  }
  assert {
    condition = alltrue([
      for name, parameter in aws_ssm_parameter.avatar_configuration : parameter.name == "/team2/dev/${name}" &&
      parameter.type == "String" && parameter.value == local.avatar_environment[name]
    ]) && length(aws_ssm_parameter.avatar_configuration) == length(local.avatar_environment)
    error_message = "Non-secret avatar configuration must be available in Parameter Store."
  }
  assert {
    condition = alltrue([
      !aws_s3_bucket.avatars[0].force_destroy,
      one(aws_s3_bucket_ownership_controls.avatars[0].rule).object_ownership == "BucketOwnerEnforced",
      one(one(aws_s3_bucket_server_side_encryption_configuration.avatars[0].rule).apply_server_side_encryption_by_default).sse_algorithm == "AES256",
    ])
    error_message = "Avatar objects must be private bucket-owned objects encrypted at rest and protected from forced deletion."
  }
  assert {
    condition = alltrue([
      aws_s3_bucket_public_access_block.avatars[0].block_public_acls,
      aws_s3_bucket_public_access_block.avatars[0].ignore_public_acls,
      aws_s3_bucket_public_access_block.avatars[0].block_public_policy,
      aws_s3_bucket_public_access_block.avatars[0].restrict_public_buckets,
    ])
    error_message = "All S3 public access controls must be enabled for uploaded photos."
  }
  assert {
    condition = alltrue([
      toset(one(aws_s3_bucket_cors_configuration.avatars[0].cors_rule).allowed_origins) == toset([var.frontend_origin]),
      toset(one(aws_s3_bucket_cors_configuration.avatars[0].cors_rule).allowed_methods) == toset(["PUT"]),
      contains(one(aws_s3_bucket_cors_configuration.avatars[0].cors_rule).allowed_headers, "if-none-match"),
    ])
    error_message = "Browser direct upload CORS must allow PUT from only the configured frontend origin."
  }
  assert {
    condition = alltrue([
      jsondecode(aws_s3_bucket_policy.avatars[0].policy).Statement[0].Condition.Bool["aws:SecureTransport"] == "false",
      jsondecode(aws_s3_bucket_policy.avatars[0].policy).Statement[1].Principal.Service == "cloudfront.amazonaws.com",
      jsondecode(aws_s3_bucket_policy.avatars[0].policy).Statement[1].Condition.StringEquals["AWS:SourceArn"] == aws_cloudfront_distribution.avatars[0].arn,
      toset(jsondecode(aws_s3_bucket_policy.avatars[0].policy).Statement[1].Resource) == toset([
        "${aws_s3_bucket.avatars[0].arn}/avatars/uploads/*",
        "${aws_s3_bucket.avatars[0].arn}/avatars/defaults/default-v1.webp",
      ]),
    ])
    error_message = "The bucket must deny insecure transport and restrict CloudFront access to avatar objects."
  }
  assert {
    condition = alltrue([
      aws_cloudfront_origin_access_control.avatars[0].signing_behavior == "always",
      one(aws_cloudfront_distribution.avatars[0].origin).origin_access_control_id == aws_cloudfront_origin_access_control.avatars[0].id,
      toset(one(aws_cloudfront_distribution.avatars[0].default_cache_behavior).trusted_key_groups) == toset([aws_cloudfront_key_group.avatars[0].id]),
      toset(aws_cloudfront_key_group.avatars[0].items) == toset([aws_cloudfront_public_key.avatars[0].id]),
    ])
    error_message = "CloudFront must sign origin requests and require signed viewer URLs for uploaded photos."
  }
  assert {
    condition = alltrue([
      one(aws_cloudfront_distribution.avatars[0].ordered_cache_behavior).path_pattern == aws_s3_object.default_avatar[0].key,
      length(coalesce(one(aws_cloudfront_distribution.avatars[0].ordered_cache_behavior).trusted_key_groups, toset([]))) == 0,
      toset(one(aws_cloudfront_distribution.avatars[0].ordered_cache_behavior).allowed_methods) == toset(["GET", "HEAD"]),
      one(aws_cloudfront_distribution.avatars[0].ordered_cache_behavior).viewer_protocol_policy == "https-only",
      aws_s3_object.default_avatar[0].bucket == aws_s3_bucket.avatars[0].id,
      aws_s3_object.default_avatar[0].key == "avatars/defaults/default-v1.webp",
      aws_s3_object.default_avatar[0].content_type == "image/webp",
    ])
    error_message = "The default WebP must be uploaded to S3 and available by unsigned HTTPS GET and HEAD through CloudFront."
  }
  assert {
    condition = alltrue([
      toset(one(aws_cloudfront_distribution.avatars[0].default_cache_behavior).allowed_methods) == toset(["GET", "HEAD"]),
      one(aws_cloudfront_distribution.avatars[0].default_cache_behavior).viewer_protocol_policy == "https-only",
      one(aws_cloudfront_distribution.avatars[0].default_cache_behavior).cache_policy_id == aws_cloudfront_cache_policy.avatars[0].id,
      one(aws_cloudfront_distribution.avatars[0].default_cache_behavior).response_headers_policy_id == aws_cloudfront_response_headers_policy.avatars[0].id,
    ])
    error_message = "Uploaded photos must use the signed HTTPS read-only behavior."
  }
  assert {
    condition = alltrue([
      aws_cloudfront_cache_policy.avatars[0].min_ttl == 0,
      aws_cloudfront_cache_policy.avatars[0].default_ttl == 0,
      aws_cloudfront_cache_policy.avatars[0].max_ttl == 900,
      one(one(aws_cloudfront_cache_policy.avatars[0].parameters_in_cache_key_and_forwarded_to_origin).query_strings_config).query_string_behavior == "none",
    ])
    error_message = "The private image cache must use origin headers with a 15-minute limit and exclude query strings."
  }
  assert {
    condition = alltrue([
      one(one(aws_cloudfront_response_headers_policy.avatars[0].custom_headers_config).items).value == "private, no-store",
      one(one(aws_cloudfront_response_headers_policy.avatars[0].custom_headers_config).items).override,
      one(one(aws_cloudfront_response_headers_policy.avatars[0].security_headers_config).content_type_options).override,
    ])
    error_message = "The CDN must override client cache headers and enable nosniff."
  }
  assert {
    condition = alltrue([
      aws_iam_role_policy.avatars[0].role == aws_iam_role.app.id,
      toset(jsondecode(aws_iam_role_policy.avatars[0].policy).Statement[0].Action) == toset(["s3:PutObject", "s3:GetObject", "s3:DeleteObject"]),
      jsondecode(aws_iam_role_policy.avatars[0].policy).Statement[0].Resource == "${aws_s3_bucket.avatars[0].arn}/avatars/uploads/*",
      toset(jsondecode(aws_iam_role_policy.avatars[0].policy).Statement[1].Condition.StringLike["s3:prefix"]) == toset(["avatars/uploads/", "avatars/uploads/*"]),
    ])
    error_message = "The EC2 avatar role must be restricted to upload-prefix objects and listings."
  }
  assert {
    condition = alltrue([
      jsondecode(aws_iam_role_policy.avatars[0].policy).Statement[2].Resource == "arn:aws:ssm:ap-northeast-2:123456789012:parameter/team2/dev/secrets/AVATAR_SIGNING_KEY",
      jsondecode(aws_iam_role_policy.avatars[0].policy).Statement[2].Action == "ssm:GetParameter",
    ])
    error_message = "The avatar role must reference the exact private key SecureString parameter."
  }
  assert {
    condition = tomap(output.avatar_environment) == tomap({
      AVATAR_UPLOADS_ENABLED          = "true"
      AVATAR_AWS_REGION               = var.aws_region
      AVATAR_UPLOADS_BUCKET           = aws_s3_bucket.avatars[0].id
      AVATAR_IMAGE_BASE_URL           = "https://${aws_cloudfront_distribution.avatars[0].domain_name}"
      AVATAR_CLOUDFRONT_PUBLIC_KEY_ID = aws_cloudfront_public_key.avatars[0].id
      AVATAR_SIGNING_KEY_PARAMETER    = var.avatar_signing_key_parameter
    })
    error_message = "The output must expose the avatar storage configuration and the signing parameter name."
  }
  assert {
    condition = output.avatar_application_properties == join("\n", [
      "app.member.avatar-uploads.enabled=true",
      "app.member.avatar-uploads.region=${var.aws_region}",
      "app.member.avatar-uploads.bucket=${aws_s3_bucket.avatars[0].id}",
      "app.member.avatar-uploads.base-url=https://${aws_cloudfront_distribution.avatars[0].domain_name}",
      "app.member.avatar-uploads.public-key-id=${aws_cloudfront_public_key.avatars[0].id}",
      "app.member.avatar-uploads.signing-key-parameter=${var.avatar_signing_key_parameter}",
    ])
    error_message = "The Spring Boot external configuration must contain the enabled avatar storage settings."
  }
}


run "reject_enabled_avatars_without_bucket" {
  command = plan
  variables {
    enable_avatar_uploads = true
  }
  expect_failures = [var.avatar_bucket_name]
}

run "reject_enabled_avatars_without_public_key" {
  command = plan
  variables {
    enable_avatar_uploads            = true
    avatar_bucket_name               = "team2-avatars-test-123456789012"
    avatar_cloudfront_public_key_pem = null
  }
  expect_failures = [var.avatar_cloudfront_public_key_pem]
}

run "reject_private_key_as_cloudfront_public_key" {
  command = plan
  variables {
    enable_avatar_uploads            = true
    avatar_bucket_name               = "team2-avatars-test-123456789012"
    avatar_cloudfront_public_key_pem = <<-PEM
      -----BEGIN PRIVATE KEY-----
      INVALID
      -----END PRIVATE KEY-----
    PEM
  }
  expect_failures = [var.avatar_cloudfront_public_key_pem]
}

run "reject_reusing_artifact_bucket_for_avatars" {
  command = plan
  variables {
    enable_avatar_uploads = true
    avatar_bucket_name    = "team2-artifacts-test-123456789012"
  }
  expect_failures = [var.avatar_bucket_name]
}

run "monitoring_is_off_by_default_but_swap_is_created" {
  command = plan
  assert {
    condition = (
      !jsondecode(local.server_config).monitoring_enabled &&
      !contains(keys(local.secret_parameters), "GRAFANA_CLOUD_TOKEN") &&
      !strcontains(local.user_data, "alloy") &&
      strcontains(local.user_data, "count=1024") &&
      strcontains(local.user_data, "vm.swappiness = 10")
    )
    error_message = "Without monitoring the server must not install Alloy, but it still gets the default swap file."
  }
}

run "swap_can_be_disabled" {
  command = plan
  variables {
    swap_size_mib = 0
  }
  assert {
    condition     = !strcontains(local.user_data, "/swapfile")
    error_message = "A zero swap size must not create a swap file."
  }
}

run "monitoring_installs_alloy_with_parameter_store_settings" {
  command = plan
  variables {
    enable_monitoring = true
  }
  assert {
    condition = (
      jsondecode(local.server_config).monitoring_enabled &&
      toset(keys(local.monitoring_secret_parameters)) == toset([
        "GRAFANA_CLOUD_PROMETHEUS_URL", "GRAFANA_CLOUD_PROMETHEUS_USER", "GRAFANA_CLOUD_LOKI_URL",
        "GRAFANA_CLOUD_LOKI_USER", "GRAFANA_CLOUD_OTLP_URL", "GRAFANA_CLOUD_OTLP_USER", "GRAFANA_CLOUD_TOKEN",
      ]) &&
      alltrue([for path in values(local.monitoring_secret_parameters) : startswith(path, "/team2/dev/secrets/GRAFANA_CLOUD_")]) &&
      contains(local.secret_parameter_arns, "arn:aws:ssm:ap-northeast-2:123456789012:parameter/team2/dev/secrets/GRAFANA_CLOUD_TOKEN")
    )
    error_message = "Grafana Cloud settings must be SecureString parameters covered by the existing secret read and decrypt grants."
  }
  assert {
    condition = (
      strcontains(local.user_data, "ExecStart=/usr/local/sbin/team2-alloy-install 1.22.1") &&
      strcontains(local.user_data, "MemoryMax=160M") &&
      strcontains(local.user_data, "GOMEMLIMIT=100MiB") &&
      strcontains(local.user_data, "systemctl start --no-block team2-alloy-install.service") &&
      !strcontains(local.user_data, "dnf install -y 'alloy") &&
      local.alloy_environment == "AWS_REGION=ap-northeast-2\nDEPLOYMENT_ENV=dev\nPARAMETER_PREFIX=/team2/dev/secrets\n"
    )
    error_message = "Alloy must be installed outside the bootstrap path, pinned, memory-limited and given only the parameter prefix."
  }
}
