import copy
import importlib.util
import json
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

    def test_invalid_definitions_are_rejected_before_calling_grafana(self):
        for path, value in (("severity", "info"), ("noData", "Ignore"), ("for", "10 minutes"), ("datasource", "tempo")):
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


if __name__ == "__main__":
    unittest.main()
