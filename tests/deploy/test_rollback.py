import importlib
import os
from pathlib import Path
import io
import sys
import unittest
from unittest.mock import patch
from urllib.error import HTTPError

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts" / "deploy"))
rollback = importlib.import_module("rollback")

SHA = "a" * 40


class FakeResponse(io.BytesIO):
    status = 200

    def __enter__(self):
        return self

    def __exit__(self, *_):
        return False


def environment(**overrides):
    values = {
        "GITHUB_REF": "refs/heads/main",
        "GITHUB_RUN_ID": "200",
        "GITHUB_RUN_ATTEMPT": "1",
        "AWS_REGION": "ap-northeast-2",
        "DEV_ARTIFACT_BUCKET": "artifacts",
        "DEV_SSM_DOCUMENT_NAME": "team2-dev-deploy",
        "DEV_DEPLOY_ROLE_ARN": "arn:aws:iam::123456789012:role/team2-dev-github-deploy",
        "DEV_INSTANCE_NAME": "team2-dev-app",
        "DEV_API_URL": "https://api.example.com",
        "ROLLBACK_VERSION": "v1.0.0",
        "ROLLBACK_DB_CONFIRMED": "true",
    }
    values.update(overrides)
    return values


class RollbackTest(unittest.TestCase):
    def test_rollback_requires_main_db_confirmation_and_a_release_version(self):
        for overrides in ({"GITHUB_REF": "refs/heads/develop"}, {"ROLLBACK_DB_CONFIRMED": "false"},
                          {"ROLLBACK_VERSION": "1.0.0"}, {"ROLLBACK_VERSION": "v1.0.0; rm -rf /"}):
            with self.subTest(overrides=overrides), patch.dict(os.environ, environment(**overrides), clear=True), \
                    patch.object(rollback, "aws") as aws_call, self.assertRaises(ValueError):
                rollback.main()
            aws_call.assert_not_called()

    def test_latest_artifact_of_the_release_commit_is_chosen(self):
        listing = {"Contents": [
            {"Key": f"releases/{SHA}/100-1/app.jar", "LastModified": "2026-12-01T00:00:00Z"},
            {"Key": f"releases/{SHA}/150-2/app.jar", "LastModified": "2026-12-02T00:00:00Z"},
            {"Key": f"releases/{SHA}/150-2/other.txt", "LastModified": "2026-12-03T00:00:00Z"},
        ]}
        with patch.dict(os.environ, environment(), clear=True), patch.object(rollback, "aws", return_value=listing):
            self.assertEqual(rollback.latest_artifact("artifacts", SHA), f"releases/{SHA}/150-2/app.jar")
        with patch.dict(os.environ, environment(), clear=True), patch.object(rollback, "aws", return_value={}), \
                self.assertRaises(RuntimeError):
            rollback.latest_artifact("artifacts", SHA)

    def test_exactly_one_running_instance_is_required(self):
        for count in (0, 2):
            reservations = {"Reservations": [{"Instances": [{"InstanceId": f"i-{n}"} for n in range(count)]}]}
            with self.subTest(count=count), patch.dict(os.environ, environment(), clear=True), \
                    patch.object(rollback, "aws", return_value=reservations), self.assertRaises(RuntimeError):
                rollback.running_instance("team2-dev-app")

    def test_release_artifact_is_redeployed_under_this_run_and_health_is_checked(self):
        with (
            patch.dict(os.environ, environment(), clear=True),
            patch.object(rollback, "release_commit", return_value=SHA),
            patch.object(rollback, "latest_artifact", return_value=f"releases/{SHA}/100-1/app.jar"),
            patch.object(rollback, "s3_copy") as copy,
            patch.object(rollback, "sha256", return_value="b" * 64),
            patch.object(rollback, "running_instance", return_value="i-new"),
            patch.object(rollback, "send_deployment_command", return_value="command") as send,
            patch.object(rollback, "wait_for_command") as wait,
            patch.object(rollback, "wait_for_https") as https,
        ):
            rollback.main()
        self.assertEqual(copy.call_args_list[0].args[0], f"s3://artifacts/releases/{SHA}/100-1/app.jar")
        self.assertEqual(copy.call_args_list[1].args[1], f"s3://artifacts/releases/{SHA}/200-1/app.jar")
        send.assert_called_once_with("i-new", f"releases/{SHA}/200-1", "b" * 64, SHA)
        wait.assert_called_once_with("command", "i-new")
        https.assert_called_once_with("https://api.example.com", paths=("/readyz", "/actuator/health"))

    def test_missing_or_placeholder_configuration_is_rejected_before_aws(self):
        for name, value in (("DEV_DEPLOY_ROLE_ARN", ""), ("DEV_API_URL", ""), ("DEV_API_URL", "http://api.example.com"),
                            ("DEV_ARTIFACT_BUCKET", "REPLACE_ME")):
            with self.subTest(name=name, value=value), patch.dict(os.environ, environment(**{name: value}), clear=True), \
                    patch.object(rollback, "aws") as aws_call, self.assertRaises(ValueError) as raised:
                rollback.main()
            self.assertIn(name, str(raised.exception))
            aws_call.assert_not_called()

    def test_older_release_without_readyz_passes_on_actuator_health(self):
        responses = {"https://api.example.com/readyz": None, "https://api.example.com/actuator/health": b'{"status":"UP"}'}

        def fake_urlopen(url, timeout):
            body = responses[url]
            if body is None:
                raise HTTPError(url, 404, "Not Found", {}, None)
            return FakeResponse(body)

        with patch("dispatch.urlopen", side_effect=fake_urlopen):
            rollback.wait_for_https("https://api.example.com", attempts=1, paths=rollback.HEALTH_PATHS)
        with patch("dispatch.urlopen", side_effect=fake_urlopen), self.assertRaises(RuntimeError):
            rollback.wait_for_https("https://api.example.com", attempts=1)


if __name__ == "__main__":
    unittest.main()
