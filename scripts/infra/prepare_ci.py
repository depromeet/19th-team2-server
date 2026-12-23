#!/usr/bin/env python3
"""Prepare non-secret Terraform inputs and export validated deployment outputs."""

import json
import os
from pathlib import Path
import re
import sys

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "deploy"))
from validate_config import validate


def prepare_inputs(environment):
    event = environment["GITHUB_EVENT_NAME"]
    if event == "pull_request":
        role_name = "team2-terraform-plan"
        role_arn = environment.get("TF_PLAN_ROLE_ARN", "")
    elif event in ("push", "workflow_dispatch") and environment.get("GITHUB_REF") == "refs/heads/main":
        role_name = "team2-terraform-apply"
        role_arn = environment.get("TF_APPLY_ROLE_ARN", "")
    else:
        raise ValueError("Terraform credentials are only available to PRs and main releases.")

    role = re.fullmatch(rf"arn:aws:iam::([0-9]{{12}}):role/{role_name}", role_arn)
    if not role or role[1] == "000000000000":
        raise ValueError(f"Set the AWS role ARN for {role_name}.")
    account_id = role[1]
    region = environment.get("AWS_REGION", "")
    if region != "ap-northeast-2":
        raise ValueError("The dev Terraform backend uses ap-northeast-2.")

    bucket = environment.get("TF_STATE_BUCKET", "")
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{1,61}[a-z0-9]", bucket) or "replace" in bucket.lower():
        raise ValueError("Set TF_STATE_BUCKET to the existing Terraform state bucket.")

    try:
        variables = json.loads(environment.get("TF_DEV_TFVARS", ""))
    except json.JSONDecodeError:
        raise ValueError("TF_DEV_TFVARS must contain a JSON object of Terraform inputs.") from None
    if not isinstance(variables, dict):
        raise ValueError("TF_DEV_TFVARS must contain a JSON object of Terraform inputs.")
    if variables.get("aws_account_id") != account_id or variables.get("aws_region", region) != region:
        raise ValueError("Terraform input account and region must match the CI role and backend.")
    if variables.get("artifact_bucket_name") == bucket:
        raise ValueError("Terraform state and application artifacts must use separate buckets.")

    target = Path(environment["RUNNER_TEMP"]) / "team2-dev.tfvars.json"
    target.write_text(json.dumps(variables), encoding="utf-8")
    return {"role_arn": role_arn, "aws_account_id": account_id}


def deployment_outputs(values):
    validate(values)
    return {name: values[name] for name in (
        "AWS_REGION",
        "DEV_DEPLOY_ROLE_ARN",
        "DEV_EC2_INSTANCE_ID",
        "DEV_ARTIFACT_BUCKET",
        "DEV_SSM_DOCUMENT_NAME",
        "DEV_API_URL",
    )}


def main():
    if sys.argv[1:] == ["--deployment-outputs"]:
        values = deployment_outputs(json.load(sys.stdin))
    else:
        values = prepare_inputs(os.environ)
    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as output:
        for name, value in values.items():
            if not isinstance(value, str) or "\n" in value or "\r" in value:
                raise ValueError("Invalid CI output value.")
            output.write(f"{name}={value}\n")


if __name__ == "__main__":
    try:
        main()
    except (KeyError, OSError, ValueError) as error:
        raise SystemExit(str(error)) from None
