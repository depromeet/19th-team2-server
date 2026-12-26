#!/usr/bin/env python3
"""Create or update the Grafana Cloud Synthetic Monitoring checks in monitoring/grafana/synthetic-checks.json.

Checks are matched by job name, so changing a target updates the existing check instead of adding another.

  SM_API_URL=https://synthetic-monitoring-api-<region>.grafana.net SM_TOKEN=<synthetic monitoring token> \\
    python3 scripts/monitoring/apply_synthetic_checks.py [--dry-run]
"""

import argparse
import json
import os
import re
import sys
from pathlib import Path
from urllib.request import Request, urlopen

CHECKS_FILE = Path(__file__).resolve().parents[2] / "monitoring" / "grafana" / "synthetic-checks.json"


def build_check(spec, probe_ids):
    if not re.fullmatch(r"https://[a-z0-9.-]+/[A-Za-z0-9/_-]*", spec["target"]):
        raise ValueError(f"Synthetic check target must be an HTTPS URL: {spec['target']}")
    if not 60 <= spec["frequencySeconds"] <= 3600 or not 1 <= spec["timeoutSeconds"] < spec["frequencySeconds"]:
        raise ValueError(f"Invalid frequency or timeout: {spec['job']}")
    missing = [name for name in spec["probes"] if name not in probe_ids]
    if missing or not spec["probes"]:
        raise ValueError(f"Unknown synthetic monitoring probes: {missing or spec['probes']}")
    return {
        "job": spec["job"],
        "target": spec["target"],
        "frequency": spec["frequencySeconds"] * 1000,
        "timeout": spec["timeoutSeconds"] * 1000,
        "enabled": True,
        "basicMetricsOnly": True,
        "alertSensitivity": "none",
        "labels": [{"name": "service", "value": "pauz"}],
        "probes": [probe_ids[name] for name in spec["probes"]],
        "settings": {
            "http": {
                "method": "GET",
                "ipVersion": "V4",
                "failIfNotSSL": True,
                "validStatusCodes": spec["validStatusCodes"],
                "failIfBodyNotMatchesRegexp": [spec["bodyRegexp"]],
            }
        },
    }


def request(base_url, token, method, path, body=None):
    data = None if body is None else json.dumps(body).encode()
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json", "Accept": "application/json"}
    with urlopen(Request(base_url.rstrip("/") + path, data=data, headers=headers, method=method), timeout=30) as response:
        return json.loads(response.read() or b"null")


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dry-run", action="store_true", help="Print the checks with placeholder probe IDs")
    arguments = parser.parse_args()
    specs = json.loads(CHECKS_FILE.read_text(encoding="utf-8"))["checks"]
    if len({spec["job"] for spec in specs}) != len(specs):
        sys.exit("Synthetic check job names must be unique.")
    if arguments.dry_run:
        names = {name for spec in specs for name in spec["probes"]}
        placeholder = {name: index for index, name in enumerate(sorted(names), start=1)}
        print(json.dumps([build_check(spec, placeholder) for spec in specs], ensure_ascii=False, indent=2))
        return
    base_url, token = os.environ.get("SM_API_URL", ""), os.environ.get("SM_TOKEN", "")
    if not re.fullmatch(r"https://synthetic-monitoring-api[a-z0-9.-]*\.grafana\.net/?", base_url) or not token:
        sys.exit("Set SM_API_URL (https://synthetic-monitoring-api-<region>.grafana.net) and SM_TOKEN.")
    probe_ids = {probe["name"]: probe["id"] for probe in request(base_url, token, "GET", "/api/v1/probe/list")}
    existing = {check["job"]: check for check in request(base_url, token, "GET", "/api/v1/check/list")}
    for spec in specs:
        check = build_check(spec, probe_ids)
        current = existing.get(check["job"])
        if current:
            request(base_url, token, "POST", "/api/v1/check/update", {**check, "id": current["id"], "tenantId": current["tenantId"]})
            print(f"Updated {check['job']}")
        else:
            request(base_url, token, "POST", "/api/v1/check/add", check)
            print(f"Added {check['job']}")


if __name__ == "__main__":
    main()
