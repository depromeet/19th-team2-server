import copy
import importlib.util
import json
import re
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("apply_grafana_alerts", ROOT / "scripts/monitoring/apply_grafana_alerts.py")
alerts = importlib.util.module_from_spec(spec)
spec.loader.exec_module(alerts)


class AlertRulesTest(unittest.TestCase):
    def setUp(self):
        self.definition = json.loads(alerts.RULES_FILE.read_text(encoding="utf-8"))

    def rules(self):
        return [rule for group in alerts.build_groups(self.definition) for rule in group["rules"]]

    def test_every_rule_queries_then_thresholds_with_a_routable_severity(self):
        for rule in self.rules():
            with self.subTest(rule=rule["uid"]):
                query, threshold = rule["data"]
                self.assertEqual(rule["condition"], "B")
                self.assertIn(query["datasourceUid"], ("grafanacloud-prom", "grafanacloud-logs"))
                self.assertEqual(threshold["datasourceUid"], "__expr__")
                self.assertEqual(threshold["model"]["expression"], "A")
                self.assertIn(rule["labels"]["severity"], ("critical", "warning"))
                self.assertEqual(rule["folderUID"], "pauz")

    def test_only_the_silence_rules_alert_on_missing_data_after_ten_minutes(self):
        alerting = {rule["uid"]: rule for rule in self.rules() if rule["noDataState"] == "Alerting"}
        self.assertEqual(set(alerting), {"pauz-server-no-data", "pauz-api-check-no-data"})
        self.assertTrue(all(rule["for"] == "10m" for rule in alerting.values()))
        self.assertEqual(alerting["pauz-server-no-data"]["labels"]["severity"], "critical")
        self.assertEqual(alerting["pauz-api-check-no-data"]["labels"]["severity"], "warning")

    def test_external_check_rules_watch_the_configured_synthetic_job(self):
        jobs = {check["job"] for check in json.loads((alerts.RULES_FILE.parent / "synthetic-checks.json").read_text())["checks"]}
        queries = [rule["data"][0]["model"]["expr"] for rule in self.rules() if "probe_" in rule["data"][0]["model"]["expr"]]
        self.assertEqual(len(queries), 2)
        self.assertTrue(all(any(f'job="{job}"' in query for job in jobs) for query in queries))

    def test_messages_show_the_value_with_its_unit_and_the_threshold(self):
        rules = {rule["uid"]: rule["annotations"] for rule in self.rules()}
        self.assertEqual(rules["pauz-5xx-rate"]["value"], "{{ humanizePercentage $values.A.Value }}")
        self.assertEqual(rules["pauz-5xx-rate"]["threshold"], "1% 초과, 5분 지속")
        self.assertEqual(rules["pauz-p99-latency"]["threshold"], "1초 초과, 10분 지속")
        self.assertEqual(rules["pauz-api-unreachable"]["threshold"], "50% 미만, 2분 지속")

    def test_dashboard_links_point_to_existing_panels(self):
        dashboard = json.loads((alerts.RULES_FILE.parent / "dashboards" / f"{self.definition['dashboard']}.json").read_text())
        panels = {str(panel["id"]) for panel in dashboard["panels"] if panel["type"] != "row"}
        linked = [rule["annotations"] for rule in self.rules() if "__panelId__" in rule["annotations"]]
        self.assertTrue(linked)
        for annotations in linked:
            self.assertEqual(annotations["__dashboardUid__"], dashboard["uid"])
            self.assertIn(annotations["__panelId__"], panels)

    def test_invalid_definitions_are_rejected_before_calling_grafana(self):
        for path, value in (("severity", "info"), ("noData", "Ignore"), ("for", "10 minutes"), ("datasource", "tempo"), ("unit", "bytes"), ("panel", "7")):
            broken = copy.deepcopy(self.definition)
            broken["groups"][0]["rules"][0][path] = value
            with self.subTest(field=path), self.assertRaises(ValueError):
                alerts.build_groups(broken)
        duplicated = copy.deepcopy(self.definition)
        duplicated["groups"][1]["rules"].append(duplicated["groups"][0]["rules"][0])
        with self.assertRaises(ValueError):
            alerts.build_groups(duplicated)

    def test_apply_requires_grafana_cloud_url_and_token(self):
        with patch.dict(alerts.os.environ, {"GRAFANA_URL": "http://grafana.internal", "GRAFANA_TOKEN": "t"}, clear=True), \
                patch.object(alerts.sys, "argv", ["apply"]), patch.object(alerts, "urlopen") as call:
            with self.assertRaises(SystemExit):
                alerts.main()
            call.assert_not_called()

    def test_pauz_alerts_route_to_discord_with_repeat_interval_by_severity(self):
        route = alerts.build_route(self.definition["notification"])
        self.assertEqual(route["receiver"], "pauz-discord")
        self.assertEqual(route["object_matchers"], [["service", "=", "pauz"]])
        repeat = {child["object_matchers"][0][2]: child["repeat_interval"] for child in route["routes"]}
        self.assertEqual(repeat, {"critical": "1h", "warning": "12h"})

    def test_policy_keeps_other_routes_and_replaces_only_the_pauz_route(self):
        route = alerts.build_route(self.definition["notification"])
        other = {"receiver": "email", "object_matchers": [["team", "=", "ops"]]}
        old = {"receiver": "old", "object_matchers": [["service", "=", "pauz"]]}
        policy = alerts.with_route({"receiver": "grafana-default-email", "routes": [old, other]}, route)
        self.assertEqual(policy["receiver"], "grafana-default-email")
        self.assertEqual(policy["routes"], [route, other])
        self.assertEqual(alerts.with_route({"receiver": "grafana-default-email"}, route)["routes"], [route])

    def test_policy_refuses_to_drop_a_separate_route_that_also_matches_pauz(self):
        route = alerts.build_route(self.definition["notification"])
        composite = {"receiver": "oncall", "object_matchers": [["service", "=", "pauz"], ["env", "=", "prod"]]}
        with self.assertRaises(ValueError):
            alerts.with_route({"receiver": "grafana-default-email", "routes": [composite]}, route)

    def test_contact_point_accepts_only_discord_webhooks(self):
        notification = self.definition["notification"]
        point = alerts.build_contact_point(notification, "https://discord.com/api/webhooks/123/abc_DEF-1")
        self.assertEqual((point["uid"], point["type"]), ("pauz-discord", "discord"))
        for url in ("http://discord.com/api/webhooks/1/a", "https://example.com/api/webhooks/1/a", "REPLACE_ME"):
            with self.subTest(url=url), self.assertRaises(ValueError):
                alerts.build_contact_point(notification, url)

    def test_contact_point_uses_templates_defined_in_the_discord_template_file(self):
        point = alerts.build_contact_point(self.definition["notification"], "https://discord.com/api/webhooks/123/abc")
        defined = set(re.findall(r'{{ define "([^"]+)"', alerts.TEMPLATE_FILE.read_text(encoding="utf-8")))
        used = {re.fullmatch(r'{{ template "([^"]+)" \. }}', point["settings"][key]).group(1) for key in ("title", "message")}
        self.assertLessEqual(used, defined)


if __name__ == "__main__":
    unittest.main()
