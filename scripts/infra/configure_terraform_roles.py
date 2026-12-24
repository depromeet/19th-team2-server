#!/usr/bin/env python3
"""Validate and configure the two GitHub OIDC roles outside Terraform state."""

import argparse
import json
from pathlib import Path
import re
import subprocess
import tempfile


REGION = "ap-northeast-2"
SUBJECT = "repo:depromeet@18240792/19th-team2-server@1453943813"
TAG = {"Project": "team2", "Environment": "dev", "ManagedBy": "AWSCLI", "Purpose": "TerraformCI"}
DEFAULT_AVATAR_KEY = "avatars/defaults/default-v1.webp"


def statement(actions, resources="*", condition=None):
    result = {"Effect": "Allow", "Action": actions, "Resource": resources}
    if condition:
        result["Condition"] = condition
    return result


def policy(*statements):
    return {"Version": "2012-10-17", "Statement": list(statements)}


def trust(provider, context):
    condition = {"StringEquals": {
        "token.actions.githubusercontent.com:aud": "sts.amazonaws.com",
        "token.actions.githubusercontent.com:sub": f"{SUBJECT}:{context}",
    }}
    if context == "pull_request":
        condition["StringLike"] = {"token.actions.githubusercontent.com:ref": "refs/pull/*/merge"}
    return policy({
        "Effect": "Allow",
        "Principal": {"Federated": provider},
        "Action": "sts:AssumeRoleWithWebIdentity",
        "Condition": condition,
    })


def read_policy(account, state_bucket, bucket_prefix):
    state_arn = f"arn:aws:s3:::{state_bucket}"
    dev_state = f"{state_arn}/dev/terraform.tfstate"
    bucket_arn = f"arn:aws:s3:::{bucket_prefix}*"
    role_arns = [f"arn:aws:iam::{account}:role/team2-dev-{name}" for name in ("ec2", "github-deploy")]
    parameters = f"arn:aws:ssm:{REGION}:{account}:parameter/team2/dev/AVATAR_*"
    region_scope = {"StringEquals": {"aws:RequestedRegion": REGION}}
    return policy(
        statement(["s3:ListBucket"], state_arn, {"StringLike": {"s3:prefix": ["dev/terraform.tfstate*", "env:/", "env:/*"]}}),
        statement(["s3:GetBucketLocation"], state_arn),
        statement(["s3:GetObject"], dev_state),
        statement(["s3:GetObject", "s3:PutObject", "s3:DeleteObject"], f"{dev_state}.tflock"),
        statement(["s3:GetBucket*", "s3:GetAccelerateConfiguration", "s3:GetEncryptionConfiguration", "s3:GetLifecycleConfiguration", "s3:GetReplicationConfiguration", "s3:ListBucket"], bucket_arn),
        statement(["s3:GetObject", "s3:GetObjectTagging"], f"{bucket_arn}/{DEFAULT_AVATAR_KEY}", {"StringEquals": {"s3:ResourceAccount": account}}),
        statement(["ec2:Describe*", "rds:Describe*", "rds:ListTagsForResource"], condition=region_scope),
        statement(["iam:GetRole", "iam:GetRolePolicy", "iam:ListRolePolicies", "iam:ListAttachedRolePolicies", "iam:ListRoleTags", "iam:ListInstanceProfilesForRole"], role_arns),
        statement(["iam:GetInstanceProfile", "iam:ListInstanceProfileTags"], f"arn:aws:iam::{account}:instance-profile/team2-dev"),
        statement(["iam:GetPolicy", "iam:GetPolicyVersion"], "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"),
        statement(["iam:GetOpenIDConnectProvider"], f"arn:aws:iam::{account}:oidc-provider/token.actions.githubusercontent.com"),
        statement(["kms:DescribeKey", "kms:GetKeyPolicy", "kms:GetKeyRotationStatus", "kms:ListResourceTags"], f"arn:aws:kms:{REGION}:{account}:key/*"),
        statement(["kms:ListAliases"], condition=region_scope),
        statement(["secretsmanager:DescribeSecret", "secretsmanager:GetResourcePolicy", "secretsmanager:ListSecretVersionIds"], f"arn:aws:secretsmanager:{REGION}:{account}:secret:rds!db-*"),
        statement(["ssm:GetParameter"], [f"arn:aws:ssm:{REGION}::parameter/aws/service/ami-amazon-linux-latest/al2023-ami-kernel-default-arm64", parameters]),
        statement(["ssm:DescribeParameters"], condition=region_scope),
        statement(["ssm:ListTagsForResource"], [parameters, f"arn:aws:ssm:{REGION}:{account}:document/team2-dev-deploy"]),
        statement(["ssm:DescribeDocument", "ssm:DescribeDocumentPermission", "ssm:GetDocument", "ssm:ListDocumentVersions"], f"arn:aws:ssm:{REGION}:{account}:document/team2-dev-deploy"),
        statement(["cloudfront:Get*", "cloudfront:List*"]),
    )


def write_policy(account, state_bucket, bucket_prefix):
    state_arn = f"arn:aws:s3:::{state_bucket}/dev/terraform.tfstate"
    bucket_arn = f"arn:aws:s3:::{bucket_prefix}*"
    ec2 = f"arn:aws:ec2:{REGION}:{account}:*"
    app_role = f"arn:aws:iam::{account}:role/team2-dev-ec2"
    deploy_role = f"arn:aws:iam::{account}:role/team2-dev-github-deploy"
    profile = f"arn:aws:iam::{account}:instance-profile/team2-dev"
    ssm_policy = "arn:aws:iam::aws:policy/AmazonSSMManagedInstanceCore"
    region_scope = {"StringEquals": {"aws:RequestedRegion": REGION}}
    project_tag = {"StringEquals": {"aws:ResourceTag/Project": "team2"}}
    request_tag = {"StringEquals": {"aws:RequestTag/Project": "team2"}}
    return policy(
        statement(["s3:PutObject"], state_arn),
        statement(["s3:CreateBucket"], bucket_arn, {"StringEquals": {"s3:LocationConstraint": REGION}}),
        statement([
            "s3:DeleteBucket", "s3:PutBucketVersioning", "s3:PutEncryptionConfiguration", "s3:PutBucketPublicAccessBlock",
            "s3:PutBucketPolicy", "s3:DeleteBucketPolicy", "s3:PutBucketTagging", "s3:PutBucketCORS", "s3:PutBucketOwnershipControls",
        ], bucket_arn, {"StringEquals": {"s3:ResourceAccount": account}}),
        statement(["s3:PutObject", "s3:DeleteObject", "s3:PutObjectTagging", "s3:DeleteObjectTagging"], f"{bucket_arn}/{DEFAULT_AVATAR_KEY}", {"StringEquals": {"s3:ResourceAccount": account}}),
        statement([
            "ec2:CreateVpc", "ec2:DeleteVpc", "ec2:ModifyVpcAttribute", "ec2:CreateSubnet", "ec2:DeleteSubnet", "ec2:ModifySubnetAttribute",
            "ec2:CreateInternetGateway", "ec2:AttachInternetGateway", "ec2:DetachInternetGateway", "ec2:DeleteInternetGateway",
            "ec2:CreateRouteTable", "ec2:DeleteRouteTable", "ec2:AssociateRouteTable", "ec2:DisassociateRouteTable", "ec2:ReplaceRouteTableAssociation",
            "ec2:CreateRoute", "ec2:DeleteRoute", "ec2:ReplaceRoute", "ec2:CreateSecurityGroup", "ec2:DeleteSecurityGroup",
            "ec2:AuthorizeSecurityGroupIngress", "ec2:AuthorizeSecurityGroupEgress", "ec2:RevokeSecurityGroupIngress", "ec2:RevokeSecurityGroupEgress",
            "ec2:ModifySecurityGroupRules", "ec2:UpdateSecurityGroupRuleDescriptionsIngress", "ec2:UpdateSecurityGroupRuleDescriptionsEgress",
            "ec2:TerminateInstances", "ec2:StartInstances", "ec2:StopInstances", "ec2:ModifyInstanceAttribute", "ec2:ModifyInstanceMetadataOptions",
            "ec2:ModifyInstanceCreditSpecification", "ec2:AllocateAddress", "ec2:ReleaseAddress", "ec2:AssociateAddress", "ec2:DisassociateAddress",
            "ec2:CreateTags", "ec2:DeleteTags", "ec2:AssociateIamInstanceProfile", "ec2:DisassociateIamInstanceProfile", "ec2:ReplaceIamInstanceProfileAssociation",
        ], ec2, region_scope),
        statement(["ec2:RunInstances"], [ec2, f"arn:aws:ec2:{REGION}::image/*"], region_scope),
        statement([
            "rds:CreateDBInstance", "rds:ModifyDBInstance", "rds:DeleteDBInstance", "rds:CreateDBSubnetGroup", "rds:ModifyDBSubnetGroup",
            "rds:DeleteDBSubnetGroup", "rds:AddTagsToResource", "rds:RemoveTagsFromResource", "rds:CreateDBSnapshot",
        ], [f"arn:aws:rds:{REGION}:{account}:{resource}" for resource in ("db:team2-dev", "subgrp:team2-dev", "snapshot:team2-dev-*")]),
        statement(["secretsmanager:CreateSecret", "secretsmanager:TagResource", "secretsmanager:UntagResource", "secretsmanager:RotateSecret", "secretsmanager:CancelRotateSecret"], f"arn:aws:secretsmanager:{REGION}:{account}:secret:rds!db-*"),
        statement(["iam:CreateRole", "iam:DeleteRole", "iam:UpdateRole", "iam:UpdateAssumeRolePolicy", "iam:TagRole", "iam:UntagRole", "iam:PutRolePolicy", "iam:DeleteRolePolicy"], [app_role, deploy_role]),
        statement(["iam:AttachRolePolicy", "iam:DetachRolePolicy"], app_role, {"ArnEquals": {"iam:PolicyARN": ssm_policy}}),
        statement(["iam:CreateInstanceProfile", "iam:DeleteInstanceProfile", "iam:AddRoleToInstanceProfile", "iam:RemoveRoleFromInstanceProfile", "iam:TagInstanceProfile", "iam:UntagInstanceProfile"], profile),
        statement(["iam:PassRole"], app_role, {"StringEquals": {"iam:PassedToService": "ec2.amazonaws.com"}}),
        statement(["iam:CreateServiceLinkedRole"], f"arn:aws:iam::{account}:role/aws-service-role/rds.amazonaws.com/AWSServiceRoleForRDS*", {"StringEquals": {"iam:AWSServiceName": "rds.amazonaws.com"}}),
        statement(["kms:CreateKey"], condition=request_tag),
        statement(["kms:TagResource"], f"arn:aws:kms:{REGION}:{account}:key/*", request_tag),
        statement(["kms:EnableKeyRotation", "kms:DisableKeyRotation", "kms:UpdateKeyDescription", "kms:PutKeyPolicy", "kms:TagResource", "kms:UntagResource", "kms:CreateAlias", "kms:UpdateAlias", "kms:DeleteAlias"], f"arn:aws:kms:{REGION}:{account}:key/*", project_tag),
        statement(["kms:CreateAlias", "kms:UpdateAlias", "kms:DeleteAlias"], f"arn:aws:kms:{REGION}:{account}:alias/team2-dev-*"),
        statement(["ssm:PutParameter", "ssm:DeleteParameter", "ssm:AddTagsToResource", "ssm:RemoveTagsFromResource"], f"arn:aws:ssm:{REGION}:{account}:parameter/team2/dev/AVATAR_*"),
        statement(["ssm:CreateDocument", "ssm:UpdateDocument", "ssm:UpdateDocumentDefaultVersion", "ssm:DeleteDocument", "ssm:AddTagsToResource", "ssm:RemoveTagsFromResource"], f"arn:aws:ssm:{REGION}:{account}:document/team2-dev-deploy"),
        statement([
            "cloudfront:CreateDistribution", "cloudfront:CreateOriginAccessControl", "cloudfront:CreatePublicKey",
            "cloudfront:CreateKeyGroup", "cloudfront:CreateCachePolicy", "cloudfront:CreateResponseHeadersPolicy",
        ]),
        statement([
            "cloudfront:UpdateDistribution", "cloudfront:DeleteDistribution", "cloudfront:UpdateOriginAccessControl", "cloudfront:DeleteOriginAccessControl",
            "cloudfront:UpdatePublicKey", "cloudfront:DeletePublicKey", "cloudfront:UpdateKeyGroup", "cloudfront:DeleteKeyGroup",
            "cloudfront:UpdateCachePolicy", "cloudfront:DeleteCachePolicy", "cloudfront:UpdateResponseHeadersPolicy", "cloudfront:DeleteResponseHeadersPolicy",
            "cloudfront:TagResource", "cloudfront:UntagResource",
        ], f"arn:aws:cloudfront::{account}:*"),
    )


def aws(profile, *arguments, allow_missing=False):
    result = subprocess.run(
        ["aws", "--profile", profile, "--region", REGION, *arguments, "--output", "json", "--no-cli-pager"],
        capture_output=True, text=True, check=False,
    )
    if result.returncode:
        if allow_missing and "NoSuchEntity" in result.stderr:
            return None
        raise RuntimeError(result.stderr.strip())
    return json.loads(result.stdout) if result.stdout.strip() else {}


def validate_policy(profile, path, trust_policy=False):
    arguments = ["accessanalyzer", "validate-policy", "--policy-document", f"file://{path}", "--policy-type"]
    if trust_policy:
        arguments += ["RESOURCE_POLICY", "--validate-policy-resource-type", "AWS::IAM::AssumeRolePolicyDocument"]
    else:
        arguments.append("IDENTITY_POLICY")
    findings = aws(profile, *arguments)["findings"]
    for finding in findings:
        print(f"{path.name}: {finding['findingType']} {finding['issueCode']}: {finding['findingDetails']}")
    if any(finding["findingType"] == "ERROR" for finding in findings):
        raise RuntimeError(f"Access Analyzer rejected {path.name}.")


def configure_role(profile, name, trust_path, policies):
    current = aws(profile, "iam", "get-role", "--role-name", name, allow_missing=True)
    if current:
        tags = {tag["Key"]: tag["Value"] for tag in current["Role"].get("Tags", [])}
        if tags.get("Purpose") != TAG["Purpose"] or tags.get("Project") != TAG["Project"]:
            raise RuntimeError(f"Existing role {name} is not managed by this script.")
        aws(profile, "iam", "update-assume-role-policy", "--role-name", name, "--policy-document", f"file://{trust_path}")
    else:
        aws(profile, "iam", "create-role", "--role-name", name, "--assume-role-policy-document", f"file://{trust_path}",
            "--tags", *[f"Key={key},Value={value}" for key, value in TAG.items()])
    for policy_name, path in policies.items():
        aws(profile, "iam", "put-role-policy", "--role-name", name, "--policy-name", policy_name, "--policy-document", f"file://{path}")
    role = aws(profile, "iam", "get-role", "--role-name", name)["Role"]
    print(role["Arn"])


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--profile", default="team2-dev")
    parser.add_argument("--state-bucket", required=True)
    parser.add_argument("--dev-bucket-prefix", required=True, help="Prefix for the team's artifact and avatar buckets")
    parser.add_argument("--apply", action="store_true", help="Create or update the roles after validation")
    arguments = parser.parse_args()
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{1,61}[a-z0-9]", arguments.state_bucket):
        parser.error("Specify the actual S3 state bucket name.")
    if not re.fullmatch(r"[a-z0-9][a-z0-9-]{1,60}-", arguments.dev_bucket_prefix) or arguments.state_bucket.startswith(arguments.dev_bucket_prefix):
        parser.error("The dev bucket prefix must exclude the state bucket.")
    account = aws(arguments.profile, "sts", "get-caller-identity")["Account"]
    provider = f"arn:aws:iam::{account}:oidc-provider/token.actions.githubusercontent.com"
    aws(arguments.profile, "iam", "get-open-id-connect-provider", "--open-id-connect-provider-arn", provider)

    documents = {
        "plan-trust": trust(provider, "pull_request"),
        "apply-trust": trust(provider, "ref:refs/heads/main"),
        "terraform-read": read_policy(account, arguments.state_bucket, arguments.dev_bucket_prefix),
        "terraform-write": write_policy(account, arguments.state_bucket, arguments.dev_bucket_prefix),
    }
    with tempfile.TemporaryDirectory() as temporary:
        paths = {}
        for name, document in documents.items():
            path = Path(temporary) / f"{name}.json"
            path.write_text(json.dumps(document, separators=(",", ":")), encoding="utf-8")
            validate_policy(arguments.profile, path, trust_policy=name.endswith("-trust"))
            paths[name] = path
        read_size = paths["terraform-read"].stat().st_size
        write_size = paths["terraform-write"].stat().st_size
        if read_size + write_size > 10240:
            raise RuntimeError("Terraform Apply inline policies exceed the IAM role size limit.")
        print("Terraform role policies passed Access Analyzer validation without errors.")
        if arguments.apply:
            configure_role(arguments.profile, "team2-terraform-plan", paths["plan-trust"], {"terraform-read": paths["terraform-read"]})
            configure_role(arguments.profile, "team2-terraform-apply", paths["apply-trust"], {
                "terraform-read": paths["terraform-read"], "terraform-write": paths["terraform-write"],
            })


if __name__ == "__main__":
    main()
