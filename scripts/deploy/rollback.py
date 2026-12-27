#!/usr/bin/env python3
"""Redeploy the JAR of a published release to the running EC2 instance and wait for health."""

import hashlib
import os
from pathlib import Path
import re
import subprocess
import sys
import tempfile

from dispatch import aws, send_deployment_command, wait_for_command, wait_for_https

VERSION = re.compile(r"v[0-9]+\.[0-9]+\.[0-9]+")
RELEASE_JAR = re.compile(r"releases/[0-9a-f]{40}/[0-9]+-[0-9]+/app\.jar")


def release_commit(version):
    if not VERSION.fullmatch(version):
        raise ValueError(f"Rollback version must look like v1.2.3: {version}")
    result = subprocess.run(
        ["git", "rev-parse", "--verify", "--quiet", f"refs/tags/{version}^{{commit}}"],
        capture_output=True, text=True, timeout=30,
    )
    if result.returncode:
        raise ValueError(f"Release tag {version} does not exist.")
    return result.stdout.strip()


def latest_artifact(bucket, sha):
    listing = aws("s3api", "list-objects-v2", "--bucket", bucket, "--prefix", f"releases/{sha}/")
    jars = [item for item in listing.get("Contents", []) if RELEASE_JAR.fullmatch(item["Key"])]
    if not jars:
        raise RuntimeError(f"No deployed artifact is stored for commit {sha}.")
    return max(jars, key=lambda item: item["LastModified"])["Key"]


def running_instance(name):
    reservations = aws(
        "ec2", "describe-instances",
        "--filters", f"Name=tag:Name,Values={name}", "Name=instance-state-name,Values=running",
    )["Reservations"]
    instances = [instance["InstanceId"] for reservation in reservations for instance in reservation["Instances"]]
    if len(instances) != 1:
        raise RuntimeError(f"Expected one running {name} instance, found {len(instances)}.")
    return instances[0]


def sha256(path):
    digest = hashlib.sha256()
    with path.open("rb") as source:
        for block in iter(lambda: source.read(1024 * 1024), b""):
            digest.update(block)
    return digest.hexdigest()


def s3_copy(source, target):
    subprocess.run(
        ["aws", "s3", "cp", source, target, "--region", os.environ["AWS_REGION"], "--only-show-errors"],
        check=True, timeout=300,
    )


def main():
    if os.environ.get("GITHUB_REF") != "refs/heads/main":
        raise ValueError("Rollback is allowed only from main.")
    if os.environ.get("ROLLBACK_DB_CONFIRMED") != "true":
        raise ValueError("Confirm that the release works with the current DB schema before rolling back.")
    version = os.environ.get("ROLLBACK_VERSION", "")
    sha = release_commit(version)
    bucket = os.environ["DEV_ARTIFACT_BUCKET"]
    source = latest_artifact(bucket, sha)
    # 같은 EC2 에 그 릴리스 폴더가 남아 있어도 새 릴리스로 배포되도록 이번 실행의 키로 복사한다.
    key = f"releases/{sha}/{os.environ['GITHUB_RUN_ID']}-{os.environ['GITHUB_RUN_ATTEMPT']}"
    with tempfile.TemporaryDirectory() as directory:
        jar = Path(directory) / "app.jar"
        s3_copy(f"s3://{bucket}/{source}", str(jar))
        digest = sha256(jar)
        s3_copy(str(jar), f"s3://{bucket}/{key}/app.jar")
    instance_id = running_instance(os.environ["DEV_INSTANCE_NAME"])
    command_id = send_deployment_command(instance_id, key, digest, sha)
    print(f"Rolling back to {version} ({sha}) on {instance_id}; SSM command: {command_id}", flush=True)
    wait_for_command(command_id, instance_id)
    api_url = os.environ.get("DEV_API_URL", "")
    if api_url:
        wait_for_https(api_url)
    if os.environ.get("GITHUB_STEP_SUMMARY"):
        with open(os.environ["GITHUB_STEP_SUMMARY"], "a", encoding="utf-8") as summary:
            summary.write(
                f"Rollback succeeded\n\n- Version: `{version}`\n- Commit: `{sha}`\n"
                f"- Artifact: `{source}`\n- EC2: `{instance_id}`\n- SSM: `{command_id}`\n"
            )


if __name__ == "__main__":
    try:
        main()
    except (ValueError, RuntimeError, TimeoutError, OSError, subprocess.SubprocessError) as error:
        sys.exit(str(error))
