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
- **배포 health 실패:** 서버는 직전 성공 릴리스 기록을 남겨 둡니다. DB 마이그레이션이 이전 JAR 과 호환되는지 확인한 뒤 직전 JAR 로 되돌립니다.

  ```bash
  instance=$(aws --profile team2-dev --region ap-northeast-2 ec2 describe-instances \
    --filters Name=tag:Name,Values=team2-dev-app Name=instance-state-name,Values=running \
    --query 'Reservations[].Instances[].InstanceId' --output text)
  aws --profile team2-dev --region ap-northeast-2 ssm send-command --document-name team2-dev-deploy \
    --instance-ids "$instance" --parameters Operation=rollback,ConfirmRollback=yes
  ```

- **GitHub Release 만 실패:** 배포는 끝난 상태입니다. `gh release create vX.Y.Z --target <main 머지 커밋> --title vX.Y.Z --notes-file <노트>` 로 만듭니다.

## 급한 수정

`hotfix/{이슈번호}-{설명}` 을 `develop` 에 머지한 뒤 PATCH 릴리스로 내보냅니다. 순서는 위와 같습니다. 그 사이 `develop` 에 아직 내보내면 안 되는 변경이 있으면 사람에게 먼저 묻습니다.
