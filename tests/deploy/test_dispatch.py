import hashlib
import importlib.util
from io import StringIO
import json
import os
from pathlib import Path
import subprocess
import sys
import tempfile
from types import SimpleNamespace
import unittest
from unittest.mock import patch

SCRIPTS = Path(__file__).resolve().parents[2] / "scripts" / "deploy"
sys.path.insert(0, str(SCRIPTS))
dispatch = importlib.import_module("dispatch")
validate = dispatch.validate
launcher_spec = importlib.util.spec_from_file_location("server_start", SCRIPTS / "server-start.py")
launcher = importlib.util.module_from_spec(launcher_spec)
launcher_spec.loader.exec_module(launcher)


def configuration():
    return {
        "AWS_REGION": "ap-northeast-2",
        "DEV_DEPLOY_ROLE_ARN": "arn:aws:iam::123456789012:role/team2-dev-github-deploy",
        "DEV_EC2_INSTANCE_ID": "i-1234567890abcdef0",
        "DEV_ARTIFACT_BUCKET": "team2-dev-artifacts-123456789012",
        "DEV_SSM_DOCUMENT_NAME": "team2-dev-deploy",
        "DEV_API_URL": "",
    }


class DispatchTest(unittest.TestCase):
    def test_placeholder_rejected_before_aws_authentication(self):
        for key in ("DEV_DEPLOY_ROLE_ARN", "DEV_EC2_INSTANCE_ID", "DEV_ARTIFACT_BUCKET", "DEV_SSM_DOCUMENT_NAME"):
            values = configuration()
            values[key] = "REPLACE_ME"
            with self.subTest(key=key), self.assertRaises(ValueError):
                validate(values)

    def test_dns_can_be_pending_but_placeholder_https_cannot_be_enabled(self):
        self.assertEqual(validate(configuration()), "123456789012")
        for url in ("https://api.example.com", "http://api.my-team.dev", "https://user:pass@api.my-team.dev"):
            values = configuration()
            values["DEV_API_URL"] = url
            with self.subTest(url=url), self.assertRaises(ValueError):
                validate(values)
        values["DEV_API_URL"] = "https://api.my-team.dev"
        validate(values)

    def test_tampered_artifact_is_rejected(self):
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            (root / "app.jar").write_bytes(b"verified")
            digest = hashlib.sha256(b"verified").hexdigest()
            (root / "app.jar.sha256").write_text(f"{digest}  app.jar\n")
            self.assertEqual(dispatch.verify_artifact(root)[1], digest)
            (root / "app.jar").write_bytes(b"changed")
            with self.assertRaises(ValueError):
                dispatch.verify_artifact(root)

    @patch.object(dispatch.time, "sleep")
    def test_ssm_eventual_consistency_then_success(self, _sleep):
        results = [
            RuntimeError("InvocationDoesNotExist"),
            {"Status": "InProgress"},
            {"Status": "Success", "ResponseCode": 0},
        ]
        with patch.object(dispatch, "aws", side_effect=results) as calls:
            dispatch.wait_for_command("command", "instance")
            self.assertEqual(calls.call_count, 3)

    def test_ssm_terminal_errors_and_nonzero_exit_are_failures(self):
        for result in (
            {"Status": "Failed", "ResponseCode": 1},
            {"Status": "TimedOut"},
            {"Status": "Cancelled"},
            {"Status": "Success", "ResponseCode": 1},
        ):
            with self.subTest(result=result), patch.object(dispatch, "aws", return_value=result):
                with self.assertRaises(RuntimeError):
                    dispatch.wait_for_command("command", "instance")

    def test_ssm_wait_is_bounded(self):
        with self.assertRaises(TimeoutError):
            dispatch.wait_for_command("command", "instance", timeout=0)

    @patch.object(dispatch.time, "sleep")
    def test_deploy_waits_for_replaced_instance_to_register_with_ssm(self, _sleep):
        results = [RuntimeError("InvalidInstanceId"), {"Command": {"CommandId": "command"}}]
        with (
            patch.dict(os.environ, configuration(), clear=True),
            patch.object(dispatch, "aws", side_effect=results) as calls,
        ):
            self.assertEqual(dispatch.send_deployment_command("instance", "release", "digest", "sha"), "command")
            self.assertEqual(calls.call_count, 2)

    @patch.object(dispatch.time, "sleep")
    def test_https_failure_propagates(self, _sleep):
        with patch.object(dispatch, "urlopen", side_effect=TimeoutError):
            with self.assertRaises(RuntimeError):
                dispatch.wait_for_https("https://api.my-team.dev", attempts=2)

    def test_non_main_execution_does_not_call_aws(self):
        values = configuration()
        values["GITHUB_REF"] = "refs/heads/develop"
        with patch.dict(os.environ, values, clear=True), patch.object(dispatch, "aws") as call:
            with self.assertRaises(ValueError):
                dispatch.main()
            call.assert_not_called()

    def test_stale_deployment_only_rerun_does_not_send_deployment_command(self):
        values = configuration()
        values.update(
            {
                "GITHUB_REF": "refs/heads/main",
                "GITHUB_SHA": "a" * 40,
                "GITHUB_RUN_ID": "100",
                "GITHUB_RUN_ATTEMPT": "2",
                "APPLIED_RELEASE": f"{'a' * 40}/100-1",
            }
        )
        with (
            patch.dict(os.environ, values, clear=True),
            patch.object(dispatch, "verify_artifact", return_value=(Path("app.jar"), "b" * 64)),
            patch.object(dispatch, "aws", return_value={"Account": "123456789012"}) as aws_call,
            patch.object(dispatch.subprocess, "run"),
            patch.object(dispatch, "is_current_main", return_value=False),
            tempfile.NamedTemporaryFile("r") as output,
        ):
            os.environ["GITHUB_OUTPUT"] = output.name
            dispatch.main()
            self.assertEqual(aws_call.call_count, 1)
            self.assertEqual(aws_call.call_args.args, ("sts", "get-caller-identity"))
            self.assertNotIn("deployed=true", output.read())

    def test_successful_apply_deploys_even_if_main_advances(self):
        sha = "a" * 40
        values = configuration()
        values.update(
            {
                "GITHUB_REF": "refs/heads/main",
                "GITHUB_SHA": sha,
                "GITHUB_RUN_ID": "100",
                "GITHUB_RUN_ATTEMPT": "1",
                "APPLIED_RELEASE": f"{sha}/100-1",
            }
        )
        with (
            patch.dict(os.environ, values, clear=True),
            patch.object(dispatch, "verify_artifact", return_value=(Path("app.jar"), "b" * 64)),
            patch.object(dispatch, "aws", return_value={"Account": "123456789012"}),
            patch.object(dispatch.subprocess, "run"),
            patch.object(dispatch, "is_current_main", return_value=False) as current_main,
            patch.object(dispatch, "send_deployment_command", return_value="command") as send,
            patch.object(dispatch, "wait_for_command") as wait,
            tempfile.NamedTemporaryFile("r") as output,
        ):
            os.environ["GITHUB_OUTPUT"] = output.name
            dispatch.main()
            self.assertIn("deployed=true", output.read())
            current_main.assert_not_called()
            send.assert_called_once_with(values["DEV_EC2_INSTANCE_ID"], f"releases/{sha}/100-1", "b" * 64, sha)
            wait.assert_called_once_with("command", values["DEV_EC2_INSTANCE_ID"])


class ServerStartTest(unittest.TestCase):
    def setUp(self):
        self.jwt_parameter = "/team2/dev/secrets/AUTH_JWT_SECRET_BASE64"
        self.avatar_parameter = "/team2/dev/secrets/AVATAR_SIGNING_KEY"
        self.config = StringIO(json.dumps(
            {
                "region": "ap-northeast-2",
                "db_secret_arn": "secret",
                "db_url": "jdbc:test",
                "frontend_origin": "https://front.test",
                "jvm_max_heap": "384m",
                "deployment_env": "dev",
                "secret_parameters": {
                    "AUTH_JWT_SECRET_BASE64": self.jwt_parameter,
                    "AVATAR_SIGNING_KEY": self.avatar_parameter,
                    "KAKAO_APP_ID": "/team2/dev/secrets/KAKAO_APP_ID",
                    "KAKAO_ADMIN_KEY": "/team2/dev/secrets/KAKAO_ADMIN_KEY",
                    "APPLE_CLIENT_ID": "/team2/dev/secrets/APPLE_CLIENT_ID",
                    "APPLE_TEAM_ID": "/team2/dev/secrets/APPLE_TEAM_ID",
                    "APPLE_KEY_ID": "/team2/dev/secrets/APPLE_KEY_ID",
                    "APPLE_PRIVATE_KEY": "/team2/dev/secrets/APPLE_PRIVATE_KEY",
                    "APPLE_TOKEN_ENCRYPTION_KEY": "/team2/dev/secrets/APPLE_TOKEN_ENCRYPTION_KEY",
                },
            }
        ))
        self.db_secret = SimpleNamespace(stdout='{"username":"user","password":"never-log-me"}')
        self.jwt_secret = SimpleNamespace(stdout='{"Type":"SecureString","Value":"test-key"}')
        self.kakao_app_id = SimpleNamespace(stdout='{"Type":"SecureString","Value":"1234"}')
        self.kakao_admin_key = SimpleNamespace(stdout='{"Type":"SecureString","Value":"admin-key"}')
        self.avatar_config = {
            "AVATAR_UPLOADS_ENABLED": "true",
            "AVATAR_AWS_REGION": "ap-northeast-2",
            "AVATAR_UPLOADS_BUCKET": "test-bucket",
            "AVATAR_IMAGE_BASE_URL": "https://images.test",
            "AVATAR_CLOUDFRONT_PUBLIC_KEY_ID": "test-key-id",
            "AVATAR_SIGNING_KEY_PARAMETER": self.avatar_parameter,
        }
        self.avatar_parameters = SimpleNamespace(stdout=json.dumps({"Parameters": [
            {"Name": f"/team2/dev/{name}", "Type": "String", "Value": value}
            for name, value in self.avatar_config.items()
        ]}))
        self.apple = [
            SimpleNamespace(stdout=json.dumps({"Type": "SecureString", "Value": value}))
            for value in ("cloud.pauz.app", "TEAMID1234", "KEYID12345", "apple-private-key", "token-key")
        ]
        self.user = SimpleNamespace(pw_gid=1000, pw_uid=1000)

    def test_startup_drops_privileges_and_never_writes_secret_file(self):
        environment = {
            "APP_DEPLOYMENT_ENV": "prod",
            "AUTH_JWT_SECRET_BASE64": "stale-key",
            "AUTH_JWT_ISSUER": "test-issuer",
            "KAKAO_APP_ID": "stale-app-id",
            "AVATAR_UPLOADS_ENABLED": "true",
            "AVATAR_UPLOADS_BUCKET": "test-bucket",
            "AVATAR_IMAGE_BASE_URL": "https://images.test",
            "AVATAR_CLOUDFRONT_PUBLIC_KEY_ID": "test-key-id",
            "AVATAR_SIGNING_KEY_PARAMETER": "/wrong/key",
        }
        order = []
        with (
            patch("builtins.open", return_value=self.config) as opened,
            patch.dict(launcher.os.environ, environment, clear=True),
            patch.object(
                launcher.subprocess,
                "run",
                side_effect=[self.db_secret, self.jwt_secret, self.kakao_app_id, self.kakao_admin_key, *self.apple, self.avatar_parameters],
            ) as aws,
            patch.object(launcher.pwd, "getpwnam", return_value=self.user),
            patch.object(launcher.os, "setgroups", side_effect=lambda _: order.append("groups")),
            patch.object(launcher.os, "setgid", side_effect=lambda _: order.append("gid")),
            patch.object(launcher.os, "setuid", side_effect=lambda _: order.append("uid")),
            patch.object(launcher.os, "execve", side_effect=lambda *args: order.append("exec")) as execute,
        ):
            launcher.main()
            self.assertEqual(order, ["groups", "gid", "uid", "exec"])
            self.assertEqual(opened.call_count, 1)
            self.assertEqual(aws.call_count, 10)
            self.assertEqual(
                [call.args[0][4] for call in aws.call_args_list[1:9]],
                [
                    self.jwt_parameter,
                    *(f"/team2/dev/secrets/{name}" for name in ("KAKAO_APP_ID", "KAKAO_ADMIN_KEY", "APPLE_CLIENT_ID", "APPLE_TEAM_ID", "APPLE_KEY_ID", "APPLE_PRIVATE_KEY", "APPLE_TOKEN_ENCRYPTION_KEY")),
                ],
            )
            self.assertEqual(aws.call_args_list[0].args[0][:3], ["aws", "secretsmanager", "get-secret-value"])
            self.assertEqual(
                aws.call_args_list[1].args[0],
                [
                    "aws", "ssm", "get-parameter", "--name", self.jwt_parameter, "--with-decryption",
                    "--region", "ap-northeast-2", "--query", "Parameter", "--output", "json", "--no-cli-pager",
                ],
            )
            jvm_environment = execute.call_args.args[2]
            self.assertEqual(jvm_environment["DB_PASSWORD"], "never-log-me")
            self.assertEqual(jvm_environment["APP_DEPLOYMENT_ENV"], "dev")
            self.assertEqual(jvm_environment["AUTH_JWT_SECRET_BASE64"], "test-key")
            self.assertEqual(jvm_environment["KAKAO_APP_ID"], "1234")
            self.assertEqual(jvm_environment["KAKAO_ADMIN_KEY"], "admin-key")
            self.assertEqual(jvm_environment["APPLE_CLIENT_ID"], "cloud.pauz.app")
            self.assertEqual(jvm_environment["APPLE_TEAM_ID"], "TEAMID1234")
            self.assertEqual(jvm_environment["APPLE_KEY_ID"], "KEYID12345")
            self.assertEqual(jvm_environment["APPLE_PRIVATE_KEY"], "apple-private-key")
            self.assertEqual(jvm_environment["APPLE_TOKEN_ENCRYPTION_KEY"], "token-key")
            self.assertEqual(jvm_environment["AVATAR_SIGNING_KEY_PARAMETER"], self.avatar_parameter)
            self.assertEqual(jvm_environment["AVATAR_AWS_REGION"], "ap-northeast-2")
            self.assertEqual(jvm_environment["AUTH_JWT_ISSUER"], environment["AUTH_JWT_ISSUER"])
            for name, value in self.avatar_config.items():
                self.assertEqual(jvm_environment[name], value)

    def test_traces_are_exported_only_when_monitoring_is_enabled(self):
        config = {"frontend_origin": "https://front.test"}
        self.assertNotIn("management", launcher.application_settings(config))
        self.assertNotIn("management", launcher.application_settings({**config, "monitoring_enabled": False}))
        management = launcher.application_settings({**config, "monitoring_enabled": True})["management"]
        self.assertTrue(management["tracing"]["export"]["otlp"]["enabled"])
        self.assertEqual(
            management["opentelemetry"]["tracing"]["export"]["otlp"]["endpoint"],
            "http://127.0.0.1:4318/v1/traces",
        )

    def test_disabled_avatar_configuration_does_not_require_other_parameters(self):
        result = SimpleNamespace(stdout=json.dumps({"Parameters": [
            {"Name": "/team2/dev/AVATAR_UPLOADS_ENABLED", "Type": "String", "Value": "false"}
        ]}))
        with patch.object(launcher.subprocess, "run", return_value=result):
            self.assertEqual(launcher.read_avatar_configuration("ap-northeast-2", "dev"), {"AVATAR_UPLOADS_ENABLED": "false"})

    def test_startup_fails_if_parameter_store_lookup_fails(self):
        with (
            patch("builtins.open", return_value=self.config),
            patch.dict(launcher.os.environ, {"AUTH_JWT_SECRET_BASE64": "stale-key"}, clear=True),
            patch.object(
                launcher.subprocess,
                "run",
                side_effect=[self.db_secret, subprocess.CalledProcessError(1, "aws")],
            ),
            patch.object(launcher.os, "execve") as execute,
        ):
            with self.assertRaises(subprocess.CalledProcessError):
                launcher.main()
            execute.assert_not_called()

    def test_parameter_store_rejects_plaintext_or_empty_values(self):
        for parameter in ({"Type": "String", "Value": "key"}, {"Type": "SecureString", "Value": " "}):
            with (
                self.subTest(parameter_type=parameter["Type"]),
                patch.object(launcher.subprocess, "run", return_value=SimpleNamespace(stdout=json.dumps(parameter))),
                self.assertRaises(ValueError),
            ):
                launcher.read_secure_parameter("ap-northeast-2", self.jwt_parameter)


if __name__ == "__main__":
    unittest.main()
