# 브랜치 · 커밋 · PR

## 브랜치 전략

| 브랜치 | 용도 | 머지 대상 |
|---|---|---|
| `main` | 운영(prod) 배포 | - |
| `develop` | 개발(dev) 통합 | `main` |
| `feature/{이슈번호}-{설명}` | 기능 개발 · 리팩터링 · 환경 설정 | `develop` |
| `hotfix/{이슈번호}-{설명}` | 버그 수정 | `develop` |
| `release/vX.Y.Z` | 운영 배포 준비 | `main` |

```
feature/12-kakao-login ─┐
hotfix/15-token-expire ─┼─▶ develop ─▶ release/v1.0.0 ─▶ main
```

- 작업 흐름은 항상 **이슈 → 브랜치 → PR** 순서입니다.
- 브랜치는 최신 `develop` 에서 땁니다. 작업 중 `develop` 이 바뀌면 rebase 로 따라갑니다.
- `main` · `develop` 에 직접 push 하지 않고 PR 로만 머지합니다.
- 머지 방식은 대상 브랜치마다 다릅니다.
  - `feature` · `hotfix` → `develop`: **Create a merge commit**
  - `release` → `main`: **Squash and merge**
- 운영 배포는 `develop` 에서 `release/vX.Y.Z` 를 따서 `main` 으로 PR 을 올립니다. 버전 · 순서 · 실패 대응은 [릴리스](../release.md)를 봅니다.

## CI · 개발 배포

- `develop` · `main` 대상 PR과 두 브랜치 push에서 앱 build · Terraform 정적 검증 · 배포 스크립트 테스트를 실행합니다.
- `App CI` · `Terraform and deployment checks`를 필수 검사로 등록합니다.
- 같은 저장소의 `develop` · `main` 대상 PR은 Terraform의 실제 `plan`을 실행합니다. `develop` 병합 후에는 CI를 실행합니다.
- `main` 병합 후에는 CI 통과 → Terraform plan · apply → SSM Run Command 배포 순서로 실행합니다. Apply 실패 시 배포하지 않습니다.
- `Release vX.Y.Z` PR 의 머지 커밋이 배포까지 성공하면 `vX.Y.Z` 태그와 GitHub Release 를 만듭니다. 릴리스 노트에는 Release PR 본문에서 `- #번호 제목` 으로 시작하는 줄을 모아 씁니다. 목록이 없으면 GitHub 자동 생성 노트를 씁니다. 이미 있는 버전이면 건너뜁니다.
- Terraform plan 역할, apply 역할과 앱 배포 역할을 분리합니다. PR에는 리소스 조회와 State 잠금에 필요한 권한만 허용합니다.
- Terraform·배포 파일의 구조와 설정값의 위치는 [인프라 구성](../infrastructure.md)을 참고합니다.

## 커밋 · PR 제목

```
Type: [도메인] 내용
```

| Type | 용도 | 라벨 |
|---|---|---|
| `Feat` | 기능 개발 | 🚀 feat |
| `Fix` | 버그 수정 | 🐛 bug |
| `Refactor` | 리팩터링 | 🔨 refactor |
| `Chore` | 빌드 · 환경 설정 · 배포 | 🌐 chore |
| `Docs` | 문서 | 📝 docs |
| `Test` | 테스트 | - |

예시
- `Feat: [회원] 카카오 로그인`
- `Fix: [인증] 토큰 만료 시 재발급 실패 수정`
- `Release v1.0.0` (release PR)

내용은 명사형으로 끝냅니다. 커밋 제목에 이슈 번호는 붙이지 않고, PR 본문의 관련 이슈 칸에 적습니다.

## PR

- 본문은 `.github/PULL_REQUEST_TEMPLATE.md` 양식을 따릅니다.
- 리뷰어는 `.github/CODEOWNERS` 로 자동 지정됩니다. PR 을 올리면 작성자를 뺀 다른 팀원이 리뷰어로 들어갑니다.
- 이슈는 `.github/ISSUE_TEMPLATE/` 의 기능 · 버그 · 리팩터 템플릿으로 만듭니다.
- 리뷰는 CodeRabbit 을 함께 씁니다.
