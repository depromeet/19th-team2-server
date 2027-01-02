import importlib.util
import json
import sys
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "scripts/monitoring"))
spec = importlib.util.spec_from_file_location("apply_grafana_dashboards", ROOT / "scripts/monitoring/apply_grafana_dashboards.py")
dashboards = importlib.util.module_from_spec(spec)
spec.loader.exec_module(dashboards)


def targets(dashboard):
    return [target for panel in dashboard["panels"] for target in panel.get("targets", [])]


class DashboardsTest(unittest.TestCase):
    def setUp(self):
        self.overview = next(d for d in dashboards.load_dashboards() if d["uid"] == "pauz-overview")
        rules = json.loads(dashboards.RULES_FILE.read_text(encoding="utf-8"))
        self.thresholds = {rule["uid"]: rule["condition"]["value"] for group in rules["groups"] for rule in group["rules"]}

    def test_every_query_reads_only_this_service(self):
        for target in targets(self.overview):
            with self.subTest(expr=target["expr"]):
                self.assertIn('job="pauz"', target["expr"])

    def test_request_panels_follow_the_selected_api(self):
        for target in targets(self.overview):
            if "http_server_requests" in target["expr"]:
                with self.subTest(expr=target["expr"]):
                    self.assertIn('uri=~"$uri"', target["expr"])
        variable = self.overview["templating"]["list"][0]
        self.assertEqual((variable["name"], variable["includeAll"], variable["allValue"]), ("uri", True, "/api/.*"))

    def test_threshold_lines_match_the_alert_rules(self):
        expected = {
            "응답시간 p50, p95, p99": self.thresholds["pauz-p99-latency"],
            "JVM 힙 사용률": self.thresholds["pauz-jvm-heap"],
            "DB 커넥션 풀 사용률": self.thresholds["pauz-hikari"],
            "CPU 사용률": self.thresholds["pauz-cpu"],
        }
        panels = {panel["title"]: panel for panel in self.overview["panels"]}
        for title, value in expected.items():
            with self.subTest(title=title):
                steps = panels[title]["fieldConfig"]["defaults"]["thresholds"]["steps"]
                self.assertEqual(steps[-1]["value"], value)

    def test_panels_do_not_overlap(self):
        cells = set()
        for panel in self.overview["panels"]:
            grid = panel["gridPos"]
            for x in range(grid["x"], grid["x"] + grid["w"]):
                for y in range(grid["y"], grid["y"] + grid["h"]):
                    self.assertNotIn((x, y), cells, panel["title"])
                    cells.add((x, y))
            self.assertLessEqual(grid["x"] + grid["w"], 24, panel["title"])

    def test_datasource_uid_can_be_replaced_for_another_stack(self):
        replaced = dashboards.with_datasource(self.overview, "other-prom")
        self.assertEqual({target["datasource"]["uid"] for target in targets(replaced)}, {"other-prom"})

    def test_apply_requires_grafana_cloud_url_and_token(self):
        with patch.object(sys, "argv", ["apply"]), patch.dict("os.environ", {"GRAFANA_URL": "http://localhost"}, clear=True), \
                patch.object(dashboards, "request") as call:
            with self.assertRaises(SystemExit):
                dashboards.main()
            call.assert_not_called()


if __name__ == "__main__":
    unittest.main()
