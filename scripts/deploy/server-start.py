#!/usr/bin/python3
"""Retrieve credentials at every start, then replace this root process with an unprivileged JVM."""

import json
import os
import pwd
import subprocess


def read_secure_parameter(region, name):
    result = subprocess.run(
        [
            "aws",
            "ssm",
            "get-parameter",
            "--name",
            name,
            "--with-decryption",
            "--region",
            region,
            "--query",
            "Parameter",
            "--output",
            "json",
            "--no-cli-pager",
        ],
        check=True,
        capture_output=True,
        text=True,
        timeout=60,
    )
    parameter = json.loads(result.stdout)
    value = parameter["Value"]
    if parameter["Type"] != "SecureString" or not isinstance(value, str) or not value.strip():
        raise ValueError("Application secret must be a non-empty SecureString")
    return value


def main():
    with open("/etc/team2/deploy.json", encoding="utf-8") as source:
        config = json.load(source)
    result = subprocess.run(
        [
            "aws",
            "secretsmanager",
            "get-secret-value",
            "--secret-id",
            config["db_secret_arn"],
            "--region",
            config["region"],
            "--query",
            "SecretString",
            "--output",
            "text",
            "--no-cli-pager",
        ],
        check=True,
        capture_output=True,
        text=True,
        timeout=60,
    )
    secret = json.loads(result.stdout)
    parameters = config["secret_parameters"]
    application_secrets = {
        name: read_secure_parameter(config["region"], parameters[name])
        for name in ("AUTH_JWT_SECRET_BASE64", "KAKAO_APP_ID", "KAKAO_ADMIN_KEY")
    }
    optional_variables = (
        "AUTH_JWT_ISSUER",
        "AVATAR_UPLOADS_ENABLED",
        "AVATAR_UPLOADS_BUCKET",
        "AVATAR_IMAGE_BASE_URL",
        "AVATAR_CLOUDFRONT_PUBLIC_KEY_ID",
    )
    environment = {
        "PATH": "/usr/local/bin:/usr/bin:/bin",
        "LANG": "C.UTF-8",
        "HOME": "/var/lib/team2",
        "SPRING_PROFILES_ACTIVE": "prod",
        "DB_URL": config["db_url"],
        "DB_USERNAME": secret["username"],
        "DB_PASSWORD": secret["password"],
        "APP_DEPLOYMENT_ENV": config["deployment_env"],
        **application_secrets,
        "AVATAR_AWS_REGION": config["region"],
        "AVATAR_SIGNING_KEY_PARAMETER": parameters["AVATAR_SIGNING_KEY"],
        **{name: os.environ[name] for name in optional_variables if name in os.environ},
        "SPRING_APPLICATION_JSON": json.dumps(
            {
                "server": {"address": "127.0.0.1", "port": 8080},
                "app": {"cors": {"allowed-origins": [config["frontend_origin"]]}},
            }
        ),
    }
    user = pwd.getpwnam("team2")
    os.setgroups([])
    os.setgid(user.pw_gid)
    os.setuid(user.pw_uid)
    os.execve(
        "/usr/bin/java",
        [
            "/usr/bin/java",
            "-Xms128m",
            f"-Xmx{config['jvm_max_heap']}",
            "-XX:+ExitOnOutOfMemoryError",
            "-jar",
            "/opt/team2/current/app.jar",
        ],
        environment,
    )


if __name__ == "__main__":
    try:
        main()
    except Exception:
        # Never put decrypted secrets or AWS CLI stdout/stderr in journald.
        raise SystemExit("Application startup failed; check IAM, Secrets Manager and Parameter Store configuration.") from None
