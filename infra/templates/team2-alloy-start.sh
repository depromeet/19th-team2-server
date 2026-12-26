#!/bin/bash
# Reads Grafana Cloud settings and the token at every start so they never land in a file, then replaces itself with Alloy.
set -Eeuo pipefail

valid() {
  case "$1" in
    *_URL) [[ "$2" =~ ^https://[a-z0-9.-]+\.grafana\.net/[A-Za-z0-9/._-]*$ ]] ;;
    *_USER) [[ "$2" =~ ^[0-9]+$ ]] ;;
    *) [[ -n "$2" && "$2" != "None" && "$2" != *REPLACE_ME* ]] ;;
  esac
}

for name in GRAFANA_CLOUD_PROMETHEUS_URL GRAFANA_CLOUD_PROMETHEUS_USER GRAFANA_CLOUD_LOKI_URL \
  GRAFANA_CLOUD_LOKI_USER GRAFANA_CLOUD_OTLP_URL GRAFANA_CLOUD_OTLP_USER GRAFANA_CLOUD_TOKEN; do
  value=$(aws ssm get-parameter --name "$PARAMETER_PREFIX/$name" --with-decryption --region "$AWS_REGION" \
    --query Parameter.Value --output text --no-cli-pager)
  if ! valid "$name" "$value"; then
    echo "Set a real value for $PARAMETER_PREFIX/$name in Parameter Store." >&2
    exit 1
  fi
  export "$name=$value"
done
unset value

exec "${ALLOY_BIN:-/usr/bin/alloy}" run --storage.path=/var/lib/alloy/data \
  --server.http.listen-addr=127.0.0.1:12345 --disable-reporting /etc/alloy/config.alloy
