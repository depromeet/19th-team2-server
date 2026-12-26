import os
import re
import stat
import subprocess
import tempfile
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCRIPT = ROOT / "infra/templates/team2-alloy-start.sh"
VALUES = {
    "/team2/dev/secrets/GRAFANA_CLOUD_PROMETHEUS_URL": "https://prometheus-prod-1-prod-ap-northeast-2.grafana.net/api/prom/push",
    "/team2/dev/secrets/GRAFANA_CLOUD_PROMETHEUS_USER": "1001",
    "/team2/dev/secrets/GRAFANA_CLOUD_LOKI_URL": "https://logs-prod-1.grafana.net/loki/api/v1/push",
    "/team2/dev/secrets/GRAFANA_CLOUD_LOKI_USER": "1002",
    "/team2/dev/secrets/GRAFANA_CLOUD_OTLP_URL": "https://otlp-gateway-prod-ap-northeast-2.grafana.net/otlp",
    "/team2/dev/secrets/GRAFANA_CLOUD_OTLP_USER": "1003",
    "/team2/dev/secrets/GRAFANA_CLOUD_TOKEN": "glc_secret",
}


class AlloyStartTest(unittest.TestCase):
    def run_script(self, values):
        with tempfile.TemporaryDirectory() as directory:
            root = Path(directory)
            store = root / "store"
            store.write_text("".join(f"{name}\t{value}\n" for name, value in values.items()))
            aws = root / "aws"
            aws.write_text(
                "#!/usr/bin/env python3\nimport sys\n"
                f"values = dict(line.rstrip('\\n').split('\\t', 1) for line in open({str(store)!r}))\n"
                "print(values.get(sys.argv[sys.argv.index('--name') + 1], 'None'))\n"
            )
            alloy = root / "alloy"
            alloy.write_text("#!/bin/sh\necho \"args=$*\"\nenv | grep '^GRAFANA_CLOUD_' | sort\n")
            for path in (aws, alloy):
                path.chmod(path.stat().st_mode | stat.S_IEXEC)
            environment = {
                "PATH": f"{root}:/usr/bin:/bin",
                "AWS_REGION": "ap-northeast-2",
                "PARAMETER_PREFIX": "/team2/dev/secrets",
                "ALLOY_BIN": str(alloy),
            }
            return subprocess.run(["bash", str(SCRIPT)], env=environment, capture_output=True, text=True, timeout=30)

    def test_settings_and_token_are_passed_only_through_the_environment(self):
        result = self.run_script(VALUES)
        self.assertEqual(result.returncode, 0, result.stderr)
        self.assertIn("args=run --storage.path=/var/lib/alloy/data", result.stdout)
        self.assertIn("/etc/alloy/config.alloy", result.stdout)
        self.assertIn("GRAFANA_CLOUD_TOKEN=glc_secret", result.stdout)
        self.assertIn("GRAFANA_CLOUD_OTLP_USER=1003", result.stdout)
        self.assertNotIn("glc_secret", result.stderr)

    def test_every_variable_the_alloy_config_reads_is_provided(self):
        required = set(re.findall(r'sys\.env\("([A-Z_]+)"\)', (ROOT / "infra/templates/config.alloy").read_text()))
        exported = set(re.findall(r"GRAFANA_CLOUD_[A-Z_]+", SCRIPT.read_text()))
        environment_file = re.search(r"alloy_environment = .*?\{(.*?)\}", (ROOT / "infra/dev/monitoring.tf").read_text(), re.S)
        written = set(re.findall(r"^\s+([A-Z_]+)\s+=", environment_file.group(1), re.M))
        self.assertEqual(required - exported - written, set())

    def test_placeholder_or_malformed_values_stop_startup_and_name_the_parameter(self):
        for name, value in (
            ("/team2/dev/secrets/GRAFANA_CLOUD_LOKI_URL", "REPLACE_ME"),
            ("/team2/dev/secrets/GRAFANA_CLOUD_PROMETHEUS_USER", "REPLACE_ME"),
            ("/team2/dev/secrets/GRAFANA_CLOUD_OTLP_URL", "http://otlp.internal/otlp"),
            ("/team2/dev/secrets/GRAFANA_CLOUD_TOKEN", "REPLACE_ME"),
        ):
            with self.subTest(parameter=name):
                result = self.run_script({**VALUES, name: value})
                self.assertNotEqual(result.returncode, 0)
                self.assertIn(name, result.stderr)
                self.assertNotIn("args=", result.stdout)


if __name__ == "__main__":
    unittest.main()
