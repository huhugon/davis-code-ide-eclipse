# DAVIS Code 개발 표준 시나리오 (최종본)

## 브랜치 전략
```
main          ← 운영 배포
 └── staging       ← QA 검증
      └── dev           ← 개발 통합
           └── feature/기능명  ← 실제 개발
```

---

## 1단계 - 작업 시작 전 준비

```bash
git checkout dev
# (dev 브랜치로 이동)

git fetch origin
# (리모트 저장소의 최신 변경사항 정보를 가져옴, 로컬엔 아직 반영 안됨)

git pull origin dev
# (리모트 dev의 최신 소스를 로컬에 반영)

git checkout -b feature/DAVIS-11-runtime-timeout
# (dev 기준으로 새 피처 브랜치 생성 및 이동, 티켓번호-기능명 형식)

git push origin feature/DAVIS-11-runtime-timeout
# (빈 브랜치라도 즉시 리모트에 올려서 팀원들에게 작업중임을 알림)
```

---

## 2단계 - Draft PR 생성 (작업중 선언)

GitHub에서 즉시 **Draft PR** 생성:
```
feature/DAVIS-11-runtime-timeout → dev
제목: [WIP] feat: runtime sLLM 타임아웃 처리 로직 추가
```

> Draft PR이란? 아직 리뷰 요청 전 상태의 PR로 "나 이거 작업중" 을 팀원에게 알리는 용도

---

## 3단계 - 개발 작업 중 (주기적으로 반복)

```bash
git fetch origin
# (다른 개발자가 dev에 머지했는지 확인)

git diff HEAD origin/dev
# (내 작업과 리모트 dev의 차이점 확인)
```

변경사항이 있으면:
```bash
git rebase origin/dev
# (리모트 dev 변경사항을 내 브랜치에 적용, 커밋 히스토리 깔끔하게 유지)
```

충돌 발생시 Claude Code에게:
```
충돌난 파일 확인하고 conflict 해결해줘
```

해결 후:
```bash
git rebase --continue
# (충돌 해결 후 rebase 계속 진행)
```

---

## 4단계 - 개발 완료 후 커밋

```bash
git fetch origin
# (커밋 전 마지막으로 리모트 변경사항 재확인)

git rebase origin/dev
# (최신 dev 내용 반영 후 커밋)

git diff
# (내가 변경한 내용 최종 확인)

git add .
# (변경된 모든 파일 스테이징 영역에 추가)

git commit -m "feat: runtime sLLM 타임아웃 처리 로직 추가"
# (커밋 메시지 작성 후 로컬에 커밋)

git push origin feature/DAVIS-11-runtime-timeout
# (작업 내용을 리모트 피처 브랜치에 업로드)
```

---

## 5단계 - feature → dev PR

GitHub에서 Draft PR을 **정식 PR로 전환** 후 리뷰 요청:
```
feature/DAVIS-11-runtime-timeout → dev
```

PR 체크리스트:
- 코드리뷰 완료
- 기능 동작 확인
- 충돌 없음 확인

머지 완료 후:
```bash
git checkout dev
# (dev 브랜치로 이동)

git pull origin dev
# (머지된 내용 로컬에 반영)

git branch -d feature/DAVIS-11-runtime-timeout
# (작업 완료된 피처 브랜치 로컬에서 삭제)

git push origin --delete feature/DAVIS-11-runtime-timeout
# (리모트 피처 브랜치도 삭제)
```

---

## 6단계 - dev → staging PR

```bash
git checkout staging
# (staging 브랜치로 이동)

git pull origin staging
# (staging 최신 소스 반영)
```

GitHub에서 PR 생성:
```
dev → staging
```

staging 체크리스트:
- QA 검증 완료
- 통합 테스트 통과
- 이슈 없음 확인

이슈 발생시:
```bash
git checkout dev
# (dev로 돌아가서)

git checkout -b fix/DAVIS-11-runtime-timeout-bug
# (버그 수정 브랜치 생성 후 재작업)

git push origin fix/DAVIS-11-runtime-timeout-bug
# (즉시 리모트에 올려서 팀원들에게 알림)
```

---

## 7단계 - staging → main PR (운영 배포)

GitHub에서 PR 생성:
```
staging → main
```

main 체크리스트:
- 최종 승인자 리뷰 완료
- 배포 일정 확인
- 롤백 계획 수립

머지 완료 후:
```bash
git tag v1.0.1
# (운영 배포 버전 태그 생성)

git push origin v1.0.1
# (태그 리모트에 업로드)
```

---

## 전체 흐름 요약

```
티켓 할당
    ↓
feature 브랜치 생성 + 즉시 push (팀원 공유)
    ↓
Draft PR 생성 (작업중 선언)
    ↓
개발 중 주기적 fetch + rebase
    ↓
개발 완료 후 최종 fetch + rebase + commit + push
    ↓
Draft PR → 정식 PR 전환 (리뷰 요청)
    ↓
PR (feature → dev) 코드리뷰 + 머지
    ↓
PR (dev → staging) QA 검증 + 머지
    ↓
PR (staging → main) 최종승인 + 태그 + 운영배포
```

---

## CLAUDE.md 등록 내용

```markdown
## 브랜치 전략
- main: 운영 배포
- staging: QA 검증
- dev: 개발 통합
- feature/티켓번호-기능명: 실제 개발
- fix/티켓번호-버그명: 버그 수정

## 작업 순서
1. 티켓 본인에게 할당
2. dev 최신화 후 feature 브랜치 생성
3. 즉시 push로 팀원에게 작업중 알림
4. GitHub에서 Draft PR 생성
5. 개발 중 주기적으로 fetch + rebase
6. 커밋 전 마지막 fetch + rebase 확인
7. 완료 후 Draft PR → 정식 PR 전환
8. feature → dev PR (코드리뷰)
9. dev → staging PR (QA 검증)
10. staging → main PR (운영배포 + 태그)

## 커밋 컨벤션
- feat: 신규 기능
- fix: 버그 수정
- refactor: 코드 구조 개선
- docs: 문서 수정
- chore: 빌드/설정 변경

## 브랜치명 규칙
- feature/티켓번호-기능명 (예: feature/DAVIS-11-runtime-timeout)
- fix/티켓번호-버그명 (예: fix/DAVIS-11-runtime-bug)
```
