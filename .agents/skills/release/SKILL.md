---
name: release
description: develop 의 변경을 main 으로 내보내는 Release PR 을 만들고 배포 · GitHub Release 까지 확인한다. "릴리스", "Release PR", "main 배포", "vX.Y.Z 로 배포" 요청 시 사용.
---

# 릴리스

규칙은 `docs/release.md` 에 있습니다. 먼저 읽고 그 순서를 따릅니다. 이 문서는 실행 방법만 적습니다.

## 1. 포함 PR 과 버전

```bash
git fetch origin --tags
last=$(gh release list --limit 1 --json tagName --jq '.[0].tagName')
last_pr=$(git log -1 --format=%s "$last" | sed -nE 's/.*\(#([0-9]+)\)$/\1/p')
base=$(gh pr view "$last_pr" --json headRefOid --jq .headRefOid)   # 직전 릴리스를 딴 develop 커밋
target=origin/develop
git log --first-parent --reverse --format=%s "$base..$target" | sed -nE 's/^(.*) \(#([0-9]+)\)$/- #\2 \1/p'
```

- 사람이 "#N 까지" 처럼 범위를 정하면 `target` 을 그 PR 의 머지 커밋(`gh pr view N --json mergeCommit --jq .mergeCommit.oid`)으로 바꿉니다.
- `docs/release.md` 의 버전 표로 다음 버전을 정해 근거와 함께 제안합니다. MAJOR 여부는 포함 PR 의 컨트롤러 · DTO diff 를 보고 판단합니다.
- 범위나 버전이 사람 요청과 다르면 만들기 전에 묻습니다.

## 2. 브랜치와 PR

```bash
git push origin "$target":refs/heads/release/vX.Y.Z
git merge-tree --write-tree origin/main origin/release/vX.Y.Z >/dev/null && echo "충돌 없음"
gh pr create --base main --head release/vX.Y.Z --title "Release vX.Y.Z" \
  --label ":globe_with_meridians: chore" --assignee @me --body-file <본문>
```

본문은 `.github/PULL_REQUEST_TEMPLATE.md` 를 채우고 `배포` 에 체크합니다. 세부 작업 내용에 1단계의 `- #번호 제목` 목록을 그대로 넣습니다.

## 3. Terraform plan 확인

```bash
gh pr checks <PR>
run=$(gh run list --branch release/vX.Y.Z --limit 1 --json databaseId --jq '.[0].databaseId')
gh run view "$run" --log | grep -E 'Plan:|must be replaced|will be destroyed|forces replacement'
```

교체 · 삭제가 있으면 무엇이 왜 바뀌는지 사람에게 알립니다.

## 4. 머지 후 확인

머지는 사람이 합니다. 머지했다고 하면 그 Release PR 의 머지 커밋으로 실행을 고릅니다. 그 사이 main 에 다른 커밋이 들어와도 섞이지 않습니다.

```bash
sha=$(gh pr view <PR> --json mergeCommit --jq .mergeCommit.oid)
run=$(gh run list --workflow ci-cd.yml --event push --commit "$sha" --limit 1 --json databaseId --jq '.[0].databaseId')
gh run watch "$run" --exit-status
gh run view "$run" --json jobs --jq '.jobs[] | "\(.name) \(.conclusion)"'
curl -s -o /dev/null -w '%{http_code}\n' https://api.pauz.cloud/readyz
gh release view vX.Y.Z
```

실패하면 `docs/release.md` 의 "실패했을 때" 를 따릅니다. 롤백 workflow 는 사람이 DB 호환을 확인하고 실행 · 승인합니다. 에이전트가 대신 실행하지 않습니다.
