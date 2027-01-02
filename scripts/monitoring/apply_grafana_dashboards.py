#!/usr/bin/env python3
"""Create or replace the Grafana dashboards in monitoring/grafana/dashboards/ inside the PAUZ folder.

Dashboards stay editable in the Grafana UI, but the next run overwrites them.
Export the edited JSON (Share > Export) into this directory instead of keeping UI-only changes.

  GRAFANA_URL=https://<stack>.grafana.net GRAFANA_TOKEN=<service account token> \\
    python3 scripts/monitoring/apply_grafana_dashboards.py [--dry-run]
"""

import argparse
import json
import os
import re
import sys
from pathlib import Path

from apply_grafana_alerts import RULES_FILE, ensure_folder, request

DASHBOARD_DIR = RULES_FILE.parent / "dashboards"
PROMETHEUS_UID = os.environ.get("GRAFANA_PROMETHEUS_UID", "grafanacloud-prom")


def load_dashboards():
    dashboards = []
    for path in sorted(DASHBOARD_DIR.glob("*.json")):
        dashboard = json.loads(path.read_text(encoding="utf-8"))
        if not re.fullmatch(r"pauz-[a-z0-9-]+", dashboard.get("uid", "")):
            raise ValueError(f"{path.name}: uid must start with pauz-")
        dashboard.pop("id", None)
        dashboards.append(with_datasource(dashboard, PROMETHEUS_UID))
    return dashboards


def with_datasource(node, uid):
    if isinstance(node, dict):
        if node.get("type") == "prometheus" and "uid" in node:
            return {**node, "uid": uid}
        return {key: with_datasource(value, uid) for key, value in node.items()}
    if isinstance(node, list):
        return [with_datasource(value, uid) for value in node]
    return node


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dry-run", action="store_true", help="Print the dashboards without calling Grafana")
    arguments = parser.parse_args()
    dashboards = load_dashboards()
    if arguments.dry_run:
        print(json.dumps(dashboards, ensure_ascii=False, indent=2))
        return
    base_url, token = os.environ.get("GRAFANA_URL", ""), os.environ.get("GRAFANA_TOKEN", "")
    if not re.fullmatch(r"https://[a-z0-9-]+\.grafana\.net/?", base_url) or not token:
        sys.exit("Set GRAFANA_URL (https://<stack>.grafana.net) and GRAFANA_TOKEN.")
    folder = json.loads(RULES_FILE.read_text(encoding="utf-8"))["folder"]
    ensure_folder(base_url, token, folder)
    for dashboard in dashboards:
        body = {"dashboard": dashboard, "folderUid": folder["uid"], "overwrite": True, "message": "apply_grafana_dashboards.py"}
        result = request(base_url, token, "POST", "/api/dashboards/db", body)
        print(f"Applied {dashboard['title']}: {base_url.rstrip('/')}{result['url']}")


if __name__ == "__main__":
    try:
        main()
    except ValueError as error:
        sys.exit(str(error))
