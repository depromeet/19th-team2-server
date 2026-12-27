#!/bin/bash
# Runs from team2-alloy-install.service so a package repository outage never blocks the application bootstrap.
set -Eeuo pipefail

version="$1"
cat > /etc/yum.repos.d/grafana.repo <<'REPO'
[grafana]
name=grafana
baseurl=https://rpm.grafana.com
repo_gpgcheck=1
enabled=1
gpgcheck=1
gpgkey=https://rpm.grafana.com/gpg.key
sslverify=1
sslcacert=/etc/pki/tls/certs/ca-bundle.crt
REPO
dnf install -y "alloy-$version"
systemctl daemon-reload
systemctl enable alloy
systemctl start --no-block alloy
touch /var/lib/team2/alloy-installed
