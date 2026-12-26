locals {
  # 값은 Parameter Store 에 직접 등록하고, Alloy 시작 스크립트가 시작할 때마다 읽는다.
  monitoring_parameter_names = [
    "GRAFANA_CLOUD_PROMETHEUS_URL",
    "GRAFANA_CLOUD_PROMETHEUS_USER",
    "GRAFANA_CLOUD_LOKI_URL",
    "GRAFANA_CLOUD_LOKI_USER",
    "GRAFANA_CLOUD_OTLP_URL",
    "GRAFANA_CLOUD_OTLP_USER",
    "GRAFANA_CLOUD_TOKEN",
  ]
  alloy_environment = var.enable_monitoring ? join("", [
    for name, value in {
      AWS_REGION       = var.aws_region
      DEPLOYMENT_ENV   = local.deployment_env
      PARAMETER_PREFIX = "/team2/${local.deployment_env}/secrets"
    } : "${name}=${value}\n"
  ]) : ""
}
