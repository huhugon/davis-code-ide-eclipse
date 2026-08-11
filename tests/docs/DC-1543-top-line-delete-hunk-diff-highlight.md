# DC-1543 파일 맨 위 삭제 hunk의 inline diff 미표시 수정

| 항목 | 내용 |
|---|---|
| Jira | [DC-1543](https://sk-ai-act.atlassian.net/browse/DC-1543) |
| 작성자 | (davis-code 세션) |
| 관련 PR | (생성 후 갱신) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

AI 편집으로 파일의 **맨 첫 줄부터 삭제만 발생한 hunk**(delete-only, 다른 곳에 삽입 없음)는 변경사항 박스 파일 클릭 후 에디터 inline diff에서 삭제 표시가 화면 밖으로 그려져 보이지 않았다. 파일 중간·아래쪽 hunk는 정상 표시됐다. 이 문서는 이 특수 케이스(anchor=위젯 라인 0)가 다시 화면에 정상 표시되는지 검증한다.

## 2. 사전 조건

- Eclipse 플러그인 빌드 완료 (`mvn -pl davis-code-ide-plugin test`)
- Runtime 연결 후 AI에게 파일 맨 위 몇 줄을 삭제만 하는 편집을 요청할 수 있는 상태 (수동 검증 시)
- 단위 테스트는 IDE/Runtime 연결 없이 `StructuredChangeMapper` + `DeleteHunkAnchorCalculator`만으로 실행 가능

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 파일 맨 위 4줄 Javadoc 삭제(재현 스크린샷과 동일) | changeBlock(KIND_DELETE, old 1~4, new 1~0)을 hunk로 변환 | `header.newStart=0`, `findPostDeleteModelLine`=0 (anchor가 위젯 라인 0) | 회귀 | High |
| TC-02 | anchor=0일 때 spacingLineFor의 한계 | `spacingLineFor(0)` 호출 | 앞선(더 작은) 라인을 반환하지 못함(0==anchor) — 이 값을 그대로 쓰면 화면 밖 렌더링이 재발함을 문서화 | 예외 | Mid |
| TC-03 | anchor=0 → top margin 경로로 라우팅 (수정 확인) | `needsTopMarginPush(0)` 호출 | `true` — `TurnInlineDiffManager.reserveDeleteSpace`가 `DiffLineSpacingProvider` 대신 `StyledText.setTopMargin`으로 우회 | 정상 | High |
| TC-04 | 파일 중간(anchor=3) 삭제 전용 hunk — 대조군 | changeBlock(KIND_DELETE, old 5~7, new 5~4) | `needsTopMarginPush(3)`=false, `spacingLineFor(3)`=2 (`< anchor`) — 기존 경로 그대로 정상 동작 | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- **재발 방지 대상**: 파일 맨 위(위젯 라인 0)에 anchor가 걸리는 delete-only hunk. 원인은 "삭제 블록을 그릴 여백을 anchor 바로 앞 줄에 붙인다"는 규칙이 앞 줄 자체가 없는 0번째 줄에서 무너져, 삭제 블록이 뷰포트 밖(y<0)으로 그려지던 것.
- 같은 패턴(anchor=0)은 delete+insert 혼합 hunk(파일 맨 위를 다른 내용으로 교체하는 경우)에서도 발생할 수 있어 `reserveDeleteSpace` 헬퍼로 두 분기(`setupHunkVisuals`의 delete-only / delete+insert) 모두에 동일하게 적용했다.
- top margin 조정은 detach 시 원래 값으로 복구된다(왼쪽 여백 복구와 동일 패턴) — 복구 누락 시 이후 다른 턴/파일에서 에디터 상단이 계속 밀려 보이는 회귀가 재발할 수 있다.
- SWT `StyledText` 페인팅(top margin이 실제 픽셀 단위로 밀어내는지, GC가 그 공간에 정확히 그리는지)은 헤드리스 환경에서 유닛 테스트 대상이 아니므로(AGENTS.md 함정 #3) **수동 실기 확인 필요**.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `TurnInlineDiffManagerDeleteAnchorTest::topOfFileJavadocDeletion_anchorsAtWidgetLineZero` |
| TC-02 | `TurnInlineDiffManagerDeleteAnchorTest::spacingLineFor_cannotReserveAboveWidgetLineZero` |
| TC-03 | `TurnInlineDiffManagerDeleteAnchorTest::deleteOnlyHunkAtFileTop_routesToTopMarginPush` |
| TC-04 | `TurnInlineDiffManagerDeleteAnchorTest::deleteOnlyHunkInMiddleOfFile_keepsSpacingProviderPath` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~04 | ✅ Pass | `mvn -pl davis-code-ide-plugin test -Dtest=TurnInlineDiffManagerDeleteAnchorTest` — Tests run: 4, Failures: 0 |
| 전체 회귀 | ✅ Pass | `mvn -pl davis-code-ide-plugin test` (CI 동일) — Tests run: 744, Failures: 0, Errors: 0 |
| 실기 확인(Eclipse 에디터에서 실제로 눈으로 보이는지) | ✅ Pass | 워크스페이스 소스 프로젝트로 재임포트 후 Run As Eclipse Application으로 재현 — 파일 맨 위 삭제 hunk 정상 표시 확인 |
