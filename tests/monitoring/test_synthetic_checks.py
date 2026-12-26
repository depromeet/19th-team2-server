import importlib.util
import json
import unittest
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parents[2]
spec = importlib.util.spec_from_file_location("apply_synthetic_checks", ROOT / "scripts/monitoring/apply_synthetic_checks.py")
synthetic = importlib.util.module_from_spec(spec)
spec.loader.exec_module(synthetic)

PROBES = {"Seoul": 11, "Tokyo": 12}


class SyntheticChecksTest(unittest.TestCase):
    def setUp(self):
        self.spec = json.loads(synthetic.CHECKS_FILE.read_text(encoding="utf-8"))["checks"][0]

    def test_api_readiness_check_requires_https_and_an_up_body(self):
        check = synthetic.build_check(self.spec, PROBES)
        self.assertEqual(check["target"], "https://api.pauz.cloud/readyz")
        self.assertEqual((check["frequency"], check["timeout"]), (60000, 10000))
        self.assertEqual(check["probes"], [11, 12])
        http = check["settings"]["http"]
        self.assertTrue(http["failIfNotSSL"])
        self.assertEqual(http["validStatusCodes"], [200])
        self.assertEqual(http["failIfBodyNotMatchesRegexp"], ['"status":"UP"'])

    def test_invalid_checks_are_rejected_before_calling_grafana(self):
        for field, value in (("target", "http://api.pauz.cloud/readyz"), ("probes", ["Mars"]), ("timeoutSeconds", 60)):
            with self.subTest(field=field), self.assertRaises(ValueError):
                synthetic.build_check({**self.spec, field: value}, PROBES)

    def test_check_with_the_same_job_is_updated_even_when_its_target_changed(self):
        calls = []

        def fake(_url, _token, method, path, body=None):
            calls.append((method, path, body))
            if path == "/api/v1/probe/list":
                return [{"name": name, "id": probe_id} for name, probe_id in PROBES.items()]
            if path == "/api/v1/check/list":
                return [{"job": self.spec["job"], "target": "https://old.pauz.cloud/readyz", "id": 7, "tenantId": 3}]
            return {}

        environment = {"SM_API_URL": "https://synthetic-monitoring-api-test.grafana.net", "SM_TOKEN": "t"}
        with patch.dict(synthetic.os.environ, environment, clear=True), patch.object(synthetic, "request", fake), \
                patch.object(synthetic.sys, "argv", ["apply"]):
            synthetic.main()
        method, path, body = calls[-1]
        self.assertEqual((method, path), ("POST", "/api/v1/check/update"))
        self.assertEqual((body["id"], body["tenantId"]), (7, 3))
        self.assertEqual(body["target"], self.spec["target"])
        self.assertEqual([call[1] for call in calls].count("/api/v1/check/add"), 0)

        calls.clear()
        with patch.dict(synthetic.os.environ, environment, clear=True), \
                patch.object(synthetic, "request", lambda *a, **k: fake(*a, **k) if a[3] != "/api/v1/check/list" else []), \
                patch.object(synthetic.sys, "argv", ["apply"]):
            synthetic.main()
        self.assertEqual(calls[-1][:2], ("POST", "/api/v1/check/add"))
        self.assertNotIn("id", calls[-1][2])


if __name__ == "__main__":
    unittest.main()
