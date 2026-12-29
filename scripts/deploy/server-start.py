#!/usr/bin/python3
"""Retrieve credentials at every start, then replace this root process with an unprivileged JVM."""

import json
import os
import pwd
import subprocess


ALLOY_OTLP_TRACES_ENDPOINT = "http://127.0.0.1:4318/v1/traces"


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


def read_avatar_configuration(region, deployment_env):
    names = [
        "AVATAR_UPLOADS_ENABLED",
        "AVATAR_AWS_REGION",
        "AVATAR_UPLOADS_BUCKET",
        "AVATAR_IMAGE_BASE_URL",
        "AVATAR_CLOUDFRONT_PUBLIC_KEY_ID",
        "AVATAR_SIGNING_KEY_PARAMETER",
    ]
    prefix = f"/team2/{deployment_env}/"
    result = subprocess.run(
        ["aws", "ssm", "get-parameters", "--names", *[prefix + name for name in names],
         "--region", region, "--output", "json", "--no-cli-pager"],
        check=True, capture_output=True, text=True, timeout=60,
    )
    values = {}
    for parameter in json.loads(result.stdout)["Parameters"]:
        name = parameter["Name"].removeprefix(prefix)
        if name not in names or parameter["Type"] != "String" or not parameter["Value"]:
            raise ValueError("Invalid avatar configuration parameter.")
        values[name] = parameter["Value"]
    enabled = values.get("AVATAR_UPLOADS_ENABLED")
    if enabled == "false":
        return {"AVATAR_UPLOADS_ENABLED": "false"}
    if enabled != "true" or set(values) != set(names):
        raise ValueError("Avatar configuration is incomplete.")
    return values


def application_settings(config):
    settings = {
        "server": {"address": "127.0.0.1", "port": 8080},
        "app": {"cors": {"allowed-origins": [config["frontend_origin"]]}},
    }
    # Traces go to the Alloy agent on this host, which only exists when monitoring is enabled.
    if config.get("monitoring_enabled") is True:
        settings["management"] = {
            "tracing": {"export": {"otlp": {"enabled": True}}},
            "opentelemetry": {"tracing": {"export": {"otlp": {"endpoint": ALLOY_OTLP_TRACES_ENDPOINT}}}},
        }
    return settings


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
        for name in (
            "AUTH_JWT_SECRET_BASE64",
            "KAKAO_APP_ID",
            "KAKAO_ADMIN_KEY",
            "APPLE_CLIENT_ID",
            "APPLE_TEAM_ID",
            "APPLE_KEY_ID",
            "APPLE_PRIVATE_KEY",
            "APPLE_TOKEN_ENCRYPTION_KEY",
        )
    }
    avatar_configuration = read_avatar_configuration(config["region"], config["deployment_env"])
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
        **{name: os.environ[name] for name in ("AUTH_JWT_ISSUER",) if name in os.environ},
        **avatar_configuration,
        "SPRING_APPLICATION_JSON": json.dumps(application_settings(config)),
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
