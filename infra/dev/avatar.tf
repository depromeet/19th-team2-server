resource "aws_s3_bucket" "avatars" {
  count         = var.enable_avatar_uploads ? 1 : 0
  bucket        = var.avatar_bucket_name
  force_destroy = false
}

resource "aws_s3_bucket_ownership_controls" "avatars" {
  count  = var.enable_avatar_uploads ? 1 : 0
  bucket = aws_s3_bucket.avatars[0].id

  rule {
    object_ownership = "BucketOwnerEnforced"
  }
}

resource "aws_s3_bucket_server_side_encryption_configuration" "avatars" {
  count  = var.enable_avatar_uploads ? 1 : 0
  bucket = aws_s3_bucket.avatars[0].id

  rule {
    apply_server_side_encryption_by_default {
      sse_algorithm = "AES256"
    }
  }
}

resource "aws_s3_bucket_public_access_block" "avatars" {
  count                   = var.enable_avatar_uploads ? 1 : 0
  bucket                  = aws_s3_bucket.avatars[0].id
  block_public_acls       = true
  block_public_policy     = true
  ignore_public_acls      = true
  restrict_public_buckets = true
}

resource "aws_s3_bucket_cors_configuration" "avatars" {
  count  = var.enable_avatar_uploads ? 1 : 0
  bucket = aws_s3_bucket.avatars[0].id

  cors_rule {
    allowed_origins = [var.frontend_origin]
    allowed_methods = ["PUT"]
    allowed_headers = ["cache-control", "content-length", "content-type", "if-none-match", "x-amz-*"]
    max_age_seconds = 300
  }
}

resource "aws_s3_object" "default_avatar" {
  count         = var.enable_avatar_uploads ? 1 : 0
  bucket        = aws_s3_bucket.avatars[0].id
  key           = local.default_avatar_key
  source        = "${path.module}/../../src/main/resources/static/${local.default_avatar_key}"
  source_hash   = filemd5("${path.module}/../../src/main/resources/static/${local.default_avatar_key}")
  content_type  = "image/webp"
  cache_control = "public, max-age=86400, immutable"
}

resource "aws_cloudfront_origin_access_control" "avatars" {
  count                             = var.enable_avatar_uploads ? 1 : 0
  name                              = "team2-dev-avatars"
  origin_access_control_origin_type = "s3"
  signing_behavior                  = "always"
  signing_protocol                  = "sigv4"
}

resource "aws_cloudfront_public_key" "avatars" {
  count       = var.enable_avatar_uploads ? 1 : 0
  name_prefix = "team2-dev-avatar-"
  encoded_key = "${trimspace(var.avatar_cloudfront_public_key_pem)}\n"

  lifecycle {
    create_before_destroy = true
  }
}

resource "aws_cloudfront_key_group" "avatars" {
  count = var.enable_avatar_uploads ? 1 : 0
  name  = "team2-dev-avatars"
  items = [aws_cloudfront_public_key.avatars[0].id]
}

resource "aws_cloudfront_cache_policy" "avatars" {
  count       = var.enable_avatar_uploads ? 1 : 0
  name        = "team2-dev-avatar-uploads"
  min_ttl     = 0
  default_ttl = 0
  max_ttl     = 900

  parameters_in_cache_key_and_forwarded_to_origin {
    cookies_config {
      cookie_behavior = "none"
    }
    headers_config {
      header_behavior = "none"
    }
    query_strings_config {
      query_string_behavior = "none"
    }
  }
}

resource "aws_cloudfront_response_headers_policy" "avatars" {
  count = var.enable_avatar_uploads ? 1 : 0
  name  = "team2-dev-avatar-uploads"

  custom_headers_config {
    items {
      header   = "Cache-Control"
      value    = "private, no-store"
      override = true
    }
  }

  security_headers_config {
    content_type_options {
      override = true
    }
  }
}

resource "aws_cloudfront_distribution" "avatars" {
  count           = var.enable_avatar_uploads ? 1 : 0
  enabled         = true
  is_ipv6_enabled = true
  price_class     = "PriceClass_200"
  comment         = "Team2 development private profile avatars"

  origin {
    domain_name              = aws_s3_bucket.avatars[0].bucket_regional_domain_name
    origin_id                = "avatar-s3"
    origin_access_control_id = aws_cloudfront_origin_access_control.avatars[0].id
  }

  default_cache_behavior {
    target_origin_id           = "avatar-s3"
    allowed_methods            = ["GET", "HEAD"]
    cached_methods             = ["GET", "HEAD"]
    viewer_protocol_policy     = "https-only"
    cache_policy_id            = aws_cloudfront_cache_policy.avatars[0].id
    response_headers_policy_id = aws_cloudfront_response_headers_policy.avatars[0].id
    trusted_key_groups         = [aws_cloudfront_key_group.avatars[0].id]
  }

  ordered_cache_behavior {
    path_pattern           = local.default_avatar_key
    target_origin_id       = "avatar-s3"
    allowed_methods        = ["GET", "HEAD"]
    cached_methods         = ["GET", "HEAD"]
    viewer_protocol_policy = "https-only"
    cache_policy_id        = aws_cloudfront_cache_policy.avatars[0].id
  }

  restrictions {
    geo_restriction {
      restriction_type = "none"
    }
  }

  viewer_certificate {
    cloudfront_default_certificate = true
  }
}

resource "aws_s3_bucket_policy" "avatars" {
  count  = var.enable_avatar_uploads ? 1 : 0
  bucket = aws_s3_bucket.avatars[0].id

  policy = jsonencode({
    Version = "2012-10-17"
    Statement = [
      {
        Sid       = "RequireTLS"
        Effect    = "Deny"
        Principal = "*"
        Action    = "s3:*"
        Resource  = [aws_s3_bucket.avatars[0].arn, "${aws_s3_bucket.avatars[0].arn}/*"]
        Condition = { Bool = { "aws:SecureTransport" = "false" } }
      },
      {
        Sid       = "AllowCloudFrontRead"
        Effect    = "Allow"
        Principal = { Service = "cloudfront.amazonaws.com" }
        Action    = "s3:GetObject"
        Resource = [
          "${aws_s3_bucket.avatars[0].arn}/avatars/uploads/*",
          "${aws_s3_bucket.avatars[0].arn}/${local.default_avatar_key}"
        ]
        Condition = { StringEquals = { "AWS:SourceArn" = aws_cloudfront_distribution.avatars[0].arn } }
      }
    ]
  })

  depends_on = [aws_s3_bucket_public_access_block.avatars]
}

locals {
  default_avatar_key = "avatars/defaults/default-v1.webp"

  avatar_environment = var.enable_avatar_uploads ? {
    AVATAR_UPLOADS_ENABLED          = "true"
    AVATAR_AWS_REGION               = var.aws_region
    AVATAR_UPLOADS_BUCKET           = aws_s3_bucket.avatars[0].id
    AVATAR_IMAGE_BASE_URL           = "https://${aws_cloudfront_distribution.avatars[0].domain_name}"
    AVATAR_CLOUDFRONT_PUBLIC_KEY_ID = aws_cloudfront_public_key.avatars[0].id
    AVATAR_SIGNING_KEY_PARAMETER    = var.avatar_signing_key_parameter
  } : { AVATAR_UPLOADS_ENABLED = "false" }
}
