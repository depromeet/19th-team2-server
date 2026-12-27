import json
from pathlib import Path
import sys
import tempfile
import unittest


sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "scripts" / "infra"))
from prepare_ci import prepare_inputs


class TerraformCiTest(unittest.TestCase):
    def configuration(self, temporary):
        return {
            "GITHUB_EVENT_NAME": "pull_request",
            "GITHUB_REF": "refs/pull/19/merge",
            "AWS_REGION": "ap-northeast-2",
            "TF_PLAN_ROLE_ARN": "arn:aws:iam::123456789012:role/team2-terraform-plan",
            "TF_APPLY_ROLE_ARN": "arn:aws:iam::123456789012:role/team2-terraform-apply",
            "TF_STATE_BUCKET": "team2-tfstate-test",
            "TF_DEV_TFVARS": json.dumps({
                "aws_account_id": "123456789012",
                "artifact_bucket_name": "team2-artifacts-test",
            }),
            "RUNNER_TEMP": temporary,
        }

    def test_pr_never_falls_back_to_apply_role(self):
        with tempfile.TemporaryDirectory() as temporary:
            values = self.configuration(temporary)
            self.assertEqual(prepare_inputs(values)["role_arn"], values["TF_PLAN_ROLE_ARN"])
            values["TF_PLAN_ROLE_ARN"] = ""
            with self.assertRaises(ValueError):
                prepare_inputs(values)

    def test_apply_role_requires_main(self):
        with tempfile.TemporaryDirectory() as temporary:
            values = self.configuration(temporary)
            values.update(GITHUB_EVENT_NAME="push", GITHUB_REF="refs/heads/develop")
            with self.assertRaises(ValueError):
                prepare_inputs(values)
            values["GITHUB_REF"] = "refs/heads/main"
            self.assertEqual(prepare_inputs(values)["role_arn"], values["TF_APPLY_ROLE_ARN"])

    def test_rejects_account_mismatch(self):
        with tempfile.TemporaryDirectory() as temporary:
            values = self.configuration(temporary)
            values["TF_DEV_TFVARS"] = '{"aws_account_id":"111111111111"}'
            with self.assertRaises(ValueError):
                prepare_inputs(values)


if __name__ == "__main__":
    unittest.main()
