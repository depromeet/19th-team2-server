# 릴리스

`develop` 에 모인 변경을 `main` 으로 내보내 운영에 배포하는 규칙입니다. 브랜치 · 머지 방식은 [브랜치 전략](conventions/git.md)을 따릅니다.
에이전트는 `release` 스킬(`.agents/skills/release/`)로 같은 순서를 실행합니다.

## 버전

`vMAJOR.MINOR.PATCH` 형식이고, 직전 Release 에서 하나만 올립니다.

| 올리는 자리 | 언제 |
|---|---|
| MAJOR | 앱이 고쳐야 동작하는 API 변경 (필드 삭제 · 이름 변경 · 응답 구조 변경 · 필수 요청값 추가) |
| MINOR | 포함 PR 에 `Feat` 가 있음 (하위 호환되는 API · 기능 추가) |
| PATCH | `Fix` · `Refactor` · `Chore` · `Docs` · `Test` 만 있음 |

API 를 깨는지는 PR 제목만으로 알 수 없으니, 포함 PR 의 컨트롤러 · DTO 변경을 확인하고 정합니다.

## 순서

1. 직전 Release 이후 `develop` 에 머지된 PR 을 확인합니다. 아직 `develop` 에 안 들어간 PR 은 이번 릴리스에 넣지 않습니다.
2. `develop` 의 최신 커밋(또는 사람이 정한 머지 커밋)에서 `release/vX.Y.Z` 를 땁니다.
3. `main` 대상으로 `Release vX.Y.Z` PR 을 올립니다. 본문은 PR 템플릿을 따르고, 포함 PR 을 한 줄에 하나씩 `- #번호 제목` 으로 적습니다. 이 줄들이 GitHub Release 노트가 됩니다.
4. PR 의 `Terraform Plan and Apply` 결과를 확인합니다. 교체(`must be replaced`) · 삭제되는 리소스가 있으면 PR 본문 확인 칸에 적고 사람이 판단합니다. EC2 가 교체되면 몇 분간 API 가 응답하지 않습니다.
5. 사람이 **Squash and merge** 로 머지합니다.
6. `main` 실행에서 CI → Terraform apply → SSM 배포 → GitHub Release 가 차례로 성공하는지 확인합니다. 배포 후 `https://api.pauz.cloud/readyz` 가 200 이어야 합니다.

## 실패했을 때

- **CI · Terraform 실패:** 배포하지 않습니다. 원인을 고친 PR 을 `develop` 에 머지하고 PATCH 를 올려 다시 릴리스합니다.
- **배포 health 실패 · 배포 후 장애:** 이전 Release 로 되돌립니다. [롤백](#롤백)을 봅니다.
- **GitHub Release 만 실패:** 배포는 끝난 상태입니다. 먼저 같은 버전 태그가 있는지 봅니다 (`gh api repos/{owner}/{repo}/commits/refs/tags/vX.Y.Z --jq .sha`).
  - 태그가 없으면 `gh release create vX.Y.Z --target <main 머지 커밋> --title vX.Y.Z --notes-file <노트>` 로 만듭니다.
  - 태그가 배포한 커밋이 아닌 다른 커밋을 가리키면 Release 를 만들지 않습니다. `--target` 은 태그를 새로 만들 때만 쓰여서, 그대로 만들면 엉뚱한 커밋에 Release 가 붙고 롤백도 그 커밋의 JAR 을 찾습니다. 사람이 태그를 정리하거나 다른 버전을 정한 뒤 대상 커밋을 다시 확인하고 만듭니다.

## 롤백

지금까지 배포한 JAR 은 S3 배포 버킷(`releases/<커밋>/<실행>/app.jar`)에 남아 있습니다. 롤백은 Release 버전의 JAR 을 지금 EC2 에 다시 배포합니다. EC2 가 교체된 뒤에도 됩니다. 인프라(Terraform)는 되돌리지 않습니다.

1. 되돌릴 버전과 지금 버전 사이에 들어간 Flyway 마이그레이션을 확인합니다. 마이그레이션은 되돌려지지 않으므로, 컬럼 삭제 · 이름 변경처럼 이전 JAR 이 못 읽는 변경이 있으면 롤백하지 말고 hotfix 로 고칩니다. 컬럼 · 테이블 추가만 있으면 보통 괜찮습니다.
2. 실행합니다. Actions → **Rollback** → Run workflow (branch `main`, 버전 입력, DB 호환 체크) 또는:

   ```bash
   gh workflow run rollback.yml --ref main -f version=v1.0.0 -f db_compatible=true
   ```

3. `production` environment 승인자가 승인하면 진행합니다. 승인자는 레포 **Settings → Environments → production** 에서 정합니다. 실행한 사람이 직접 승인할 수 있습니다.
4. workflow 가 SSM 실행 결과와 외부 health 를 확인합니다. `/readyz` 가 없는 이전 릴리스(v1.0.0 등)는 `/actuator/health` 로 확인합니다. 실패하면 workflow 가 실패로 끝납니다.

workflow 는 GitHub Variables `AWS_REGION` · `DEV_DEPLOY_ROLE_ARN` · `DEV_ARTIFACT_BUCKET` · `DEV_SSM_DOCUMENT_NAME` · `DEV_API_URL` 을 씁니다. 하나라도 비어 있거나 형식이 틀리면 AWS 에 접근하기 전에 실패합니다. 값은 `terraform -chdir=infra/dev output github_variables` 와 같아야 합니다([최초 세팅](infrastructure-setup.md)).

롤백 workflow 를 쓸 수 없을 때(GitHub 장애 등)는 AWS 관리자 권한으로 같은 EC2 의 직전 성공 릴리스로 되돌릴 수 있습니다. 이 방법은 버전을 고를 수 없습니다. 서버가 `current` 와 `last-successful` 이 다르면 `last-successful` 로, 같으면 `previous` 로 되돌립니다. EC2 가 교체된 직후에는 대상이 없어 실패합니다.

먼저 실제로 되돌아갈 릴리스를 확인합니다. 출력의 `releases/<커밋>/<실행>` 에서 커밋을 보고, 그 커밋과 지금 커밋 사이의 마이그레이션으로 위 1번의 DB 호환을 확인합니다. 원하는 버전이 아니거나 호환을 확인하지 못하면 실행하지 않습니다.

```bash
export AWS_PROFILE=team2-dev AWS_REGION=ap-northeast-2
instance=$(aws ec2 describe-instances --filters Name=tag:Name,Values=team2-dev-app \
  Name=instance-state-name,Values=running --query 'Reservations[].Instances[].InstanceId' --output text)
check=$(aws ssm send-command --document-name AWS-RunShellScript --instance-ids "$instance" \
  --parameters '{"commands":["for name in current last-successful previous; do echo \"$name $(readlink /opt/team2/$name)\"; done"]}' \
  --query Command.CommandId --output text)
aws ssm wait command-executed --command-id "$check" --instance-id "$instance"
aws ssm get-command-invocation --command-id "$check" --instance-id "$instance" --query StandardOutputContent --output text
```

확인했으면 되돌립니다.

```bash
command=$(aws ssm send-command --document-name team2-dev-deploy --instance-ids "$instance" \
  --parameters Operation=rollback,ConfirmRollback=yes --query Command.CommandId --output text)
aws ssm wait command-executed --command-id "$command" --instance-id "$instance"   # 실패하면 0 이 아닌 값으로 끝남
aws ssm get-command-invocation --command-id "$command" --instance-id "$instance" \
  --query '[Status,StandardErrorContent]' --output text
curl -s -o /dev/null -w '%{http_code}\n' https://api.pauz.cloud/readyz   # 200 이어야 함
```

롤백은 응급처치입니다. 다음 main 배포가 최신 main 을 다시 배포하므로, 원인을 고친 hotfix 를 PATCH 릴리스로 내보냅니다.

## 급한 수정

`hotfix/{이슈번호}-{설명}` 을 `develop` 에 머지한 뒤 PATCH 릴리스로 내보냅니다. 순서는 위와 같습니다. 그 사이 `develop` 에 아직 내보내면 안 되는 변경이 있으면 사람에게 먼저 묻습니다.
