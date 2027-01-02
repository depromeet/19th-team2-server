#!/usr/bin/env python3
"""Create or replace the Grafana alert rule groups defined in monitoring/grafana/alert-rules.json.

Uses the Grafana alerting provisioning API, so rules applied here are read-only in the Grafana UI.
Change the JSON file and run this script again instead of editing rules in the UI.
With DISCORD_WEBHOOK_URL it also uploads the Discord message template (discord.tmpl),
creates the Discord contact point and routes service=pauz alerts to it.

  GRAFANA_URL=https://<stack>.grafana.net GRAFANA_TOKEN=<service account token> \\
    [DISCORD_WEBHOOK_URL=https://discord.com/api/webhooks/...] \\
    python3 scripts/monitoring/apply_grafana_alerts.py [--dry-run]
"""

import argparse
import json
import os
import re
import sys
from pathlib import Path
from urllib.error import HTTPError
from urllib.parse import quote
from urllib.request import Request, urlopen

RULES_FILE = Path(__file__).resolve().parents[2] / "monitoring" / "grafana" / "alert-rules.json"
TEMPLATE_FILE = RULES_FILE.parent / "discord.tmpl"
TEMPLATE_NAME = "pauz-discord"
DATASOURCES = {
    "prometheus": os.environ.get("GRAFANA_PROMETHEUS_UID", "grafanacloud-prom"),
    "loki": os.environ.get("GRAFANA_LOKI_UID", "grafanacloud-logs"),
}
SEVERITIES = {"critical", "warning"}
NO_DATA_STATES = {"OK", "Alerting", "NoData"}
QUERY_RANGE_SECONDS = 600
SERVICE_MATCHER = ["service", "=", "pauz"]
# 알림 메시지에 값을 단위와 함께 보이려고 룰 annotation 에서 서식을 정한다. 알림 템플릿에는 humanize 함수가 없다.
UNITS = {
    "percent": ("{{ humanizePercentage $values.A.Value }}", lambda value: f"{value * 100:g}%"),
    "seconds": ("{{ humanizeDuration $values.A.Value }}", lambda value: f"{value:g}초"),
    "per_minute": ('분당 {{ printf "%.2g" $values.A.Value }}회', lambda value: f"분당 {value:g}회"),
    "count": ('{{ printf "%.3g" $values.A.Value }}', lambda value: f"{value:g}"),
}
DURATION_WORDS = {"s": "초", "m": "분", "h": "시간"}
DISCORD_WEBHOOK = re.compile(r"https://(discord\.com|discordapp\.com)/api/webhooks/[0-9]+/[A-Za-z0-9_-]+")


def duration_seconds(value):
    match = re.fullmatch(r"([1-9][0-9]*)([smh])", value)
    if not match:
        raise ValueError(f"Invalid duration: {value}")
    return int(match.group(1)) * {"s": 1, "m": 60, "h": 3600}[match.group(2)]


def query_model(rule):
    if rule["datasource"] == "prometheus":
        return {"refId": "A", "expr": rule["query"], "instant": True, "range": False}
    return {"refId": "A", "expr": rule["query"], "queryType": "instant"}


def threshold_text(rule):
    value = UNITS[rule["unit"]][1](rule["condition"]["value"])
    direction = "초과" if rule["condition"]["type"] == "gt" else "미만"
    number, unit = re.fullmatch(r"([0-9]+)([smh])", rule["for"]).groups()
    return f"{value} {direction}, {number}{DURATION_WORDS[unit]} 지속"


def build_annotations(rule, dashboard_uid):
    annotations = {
        "summary": rule["summary"],
        "runbook": rule["runbook"],
        "value": UNITS[rule["unit"]][0],
        "threshold": threshold_text(rule),
    }
    if "panel" in rule:
        annotations |= {"__dashboardUid__": dashboard_uid, "__panelId__": str(rule["panel"])}
    return annotations


def build_rule(rule, folder_uid, group, dashboard_uid):
    if rule["severity"] not in SEVERITIES or rule["noData"] not in NO_DATA_STATES:
        raise ValueError(f"Invalid severity or noData state: {rule['uid']}")
    if rule["datasource"] not in DATASOURCES or rule["condition"]["type"] not in ("gt", "lt"):
        raise ValueError(f"Invalid datasource or condition: {rule['uid']}")
    if rule.get("unit") not in UNITS or not isinstance(rule.get("panel", 0), int):
        raise ValueError(f"Invalid unit or dashboard panel: {rule['uid']}")
    duration_seconds(rule["for"])
    return {
        "uid": rule["uid"],
        "title": rule["title"],
        "folderUID": folder_uid,
        "ruleGroup": group,
        "condition": "B",
        "for": rule["for"],
        "noDataState": rule["noData"],
        "execErrState": "Error",
        "labels": {"severity": rule["severity"], "service": "pauz"},
        "annotations": build_annotations(rule, dashboard_uid),
        "data": [
            {
                "refId": "A",
                "relativeTimeRange": {"from": QUERY_RANGE_SECONDS, "to": 0},
                "datasourceUid": DATASOURCES[rule["datasource"]],
                "model": query_model(rule),
            },
            {
                "refId": "B",
                "relativeTimeRange": {"from": 0, "to": 0},
                "datasourceUid": "__expr__",
                "model": {
                    "refId": "B",
                    "type": "threshold",
                    "expression": "A",
                    "conditions": [{"evaluator": {"type": rule["condition"]["type"], "params": [rule["condition"]["value"]]}}],
                },
            },
        ],
    }


def build_groups(definition):
    folder_uid = definition["folder"]["uid"]
    uids = [rule["uid"] for group in definition["groups"] for rule in group["rules"]]
    if len(uids) != len(set(uids)):
        raise ValueError("Alert rule UIDs must be unique.")
    return [
        {
            "title": group["name"],
            "interval": duration_seconds(group["interval"]),
            "rules": [build_rule(rule, folder_uid, group["name"], definition["dashboard"]) for rule in group["rules"]],
        }
        for group in definition["groups"]
    ]


def build_contact_point(notification, webhook_url):
    if not DISCORD_WEBHOOK.fullmatch(webhook_url):
        raise ValueError("DISCORD_WEBHOOK_URL must be a Discord webhook URL.")
    name = notification["contactPoint"]
    settings = {"url": webhook_url, "title": '{{ template "pauz.title" . }}', "message": '{{ template "pauz.message" . }}'}
    return {"uid": name, "name": name, "type": "discord", "settings": settings, "disableResolveMessage": False}


def build_route(notification):
    intervals = notification["repeatInterval"]
    if set(intervals) != SEVERITIES:
        raise ValueError("repeatInterval must cover every severity.")
    for value in intervals.values():
        duration_seconds(value)
    return {
        "receiver": notification["contactPoint"],
        "object_matchers": [SERVICE_MATCHER],
        "group_by": notification["groupBy"],
        "routes": [
            {"object_matchers": [["severity", "=", severity]], "repeat_interval": intervals[severity]}
            for severity in sorted(SEVERITIES)
        ],
    }


def with_route(policy, route):
    # 이 스크립트의 경로는 matcher 가 service=pauz 하나뿐이다. 다른 matcher 와 묶인 경로는 사람이 따로 둔 것이라 지우지 않는다.
    routes = policy.get("routes") or []
    others = [child for child in routes if (child.get("object_matchers") or []) != [SERVICE_MATCHER]]
    if any(SERVICE_MATCHER in (child.get("object_matchers") or []) for child in others):
        raise ValueError("The notification policy has another route matching service=pauz. Remove or merge it first.")
    return {**policy, "routes": [route, *others]}


def request(base_url, token, method, path, body=None):
    data = None if body is None else json.dumps(body).encode()
    headers = {"Authorization": f"Bearer {token}", "Content-Type": "application/json", "Accept": "application/json"}
    with urlopen(Request(base_url.rstrip("/") + path, data=data, headers=headers, method=method), timeout=30) as response:
        return json.loads(response.read() or b"{}")


def ensure_folder(base_url, token, folder):
    try:
        request(base_url, token, "GET", f"/api/folders/{quote(folder['uid'])}")
    except HTTPError as error:
        if error.code != 404:
            raise
        request(base_url, token, "POST", "/api/folders", {"uid": folder["uid"], "title": folder["title"]})


def main():
    parser = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    parser.add_argument("--dry-run", action="store_true", help="Print the request bodies without calling Grafana")
    arguments = parser.parse_args()
    definition = json.loads(RULES_FILE.read_text(encoding="utf-8"))
    groups = build_groups(definition)
    route = build_route(definition["notification"])
    webhook_url = os.environ.get("DISCORD_WEBHOOK_URL", "")
    contact_point = build_contact_point(definition["notification"], webhook_url) if webhook_url else None
    if arguments.dry_run:
        print(json.dumps({"groups": groups, "route": route}, ensure_ascii=False, indent=2))
        return
    base_url, token = os.environ.get("GRAFANA_URL", ""), os.environ.get("GRAFANA_TOKEN", "")
    if not re.fullmatch(r"https://[a-z0-9-]+\.grafana\.net/?", base_url) or not token:
        sys.exit("Set GRAFANA_URL (https://<stack>.grafana.net) and GRAFANA_TOKEN.")
    # 알림 정책 충돌은 룰을 바꾸기 전에 확인해 반쯤 적용된 상태를 남기지 않는다.
    policy = with_route(request(base_url, token, "GET", "/api/v1/provisioning/policies"), route) if contact_point else None
    folder = definition["folder"]
    ensure_folder(base_url, token, folder)
    for group in groups:
        path = f"/api/v1/provisioning/folder/{quote(folder['uid'])}/rule-groups/{quote(group['title'])}"
        request(base_url, token, "PUT", path, group)
        print(f"Applied {group['title']}: {len(group['rules'])} rules")
    if contact_point is None:
        print("DISCORD_WEBHOOK_URL is not set, so the contact point and notification policy are unchanged.")
        return
    template = TEMPLATE_FILE.read_text(encoding="utf-8")
    request(base_url, token, "PUT", f"/api/v1/provisioning/templates/{TEMPLATE_NAME}", {"template": template})
    try:
        request(base_url, token, "PUT", f"/api/v1/provisioning/contact-points/{quote(contact_point['uid'])}", contact_point)
    except HTTPError as error:
        if error.code not in (400, 404):
            raise
        request(base_url, token, "POST", "/api/v1/provisioning/contact-points", contact_point)
    request(base_url, token, "PUT", "/api/v1/provisioning/policies", policy)
    print(f"Routed service=pauz alerts to {contact_point['name']}")


if __name__ == "__main__":
    try:
        main()
    except ValueError as error:
        sys.exit(str(error))
