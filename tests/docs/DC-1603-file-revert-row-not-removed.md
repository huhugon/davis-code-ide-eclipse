# DC-1603 파일 단위 되돌리기 시 변경사항 박스 행 미제거 수정

| 항목 | 내용 |
|---|---|
| Jira | [DC-1603](https://sk-ai-act.atlassian.net/browse/DC-1603) |
| 작성자 | (davis-code 세션) |
| 관련 PR | (생성 후 갱신) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

변경사항 박스에서 파일 단위 [되돌리기]를 누르면 파일은 정상 복구되지만, **턴에 남은 마지막(유일한) 파일을 되돌리는 경우에 한해** 그 파일 행이 변경사항 박스에서 제거되지 않던 문제. 여러 파일이 남아있는 상태에서 그중 하나를 되돌리는 경우는 원래도 정상 동작했다. 이 문서는 두 경우(마지막 파일 / 남은 파일 있음) 모두 행이 정상 제거되는지 검증한다.

## 2. 사전 조건

- Eclipse 플러그인이 워크스페이스 소스 프로젝트로 임포트되어 최신 코드로 빌드/실행 중
- Runtime 연결 후 AI에게 파일 편집을 요청할 수 있는 상태
- `.metadata/.log`에서 `[DC-976-IDE]`, `[DC-603-IDE]` 로그 확인 가능

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 턴에 파일 1개뿐일 때 되돌리기 (버그 재현 케이스) | 파일 1개만 수정하는 턴에서 그 파일 [되돌리기] 클릭 | 파일 원복 + 변경사항 박스에서 해당 파일 행 제거. 로그: `turn/reject ok ... turnFinalized=true` 이후 `davisRemoveTurnReviewFileRow` 디스패치 | 회귀 | High |
| TC-02 | 여러 파일 중 하나만 되돌리기 (기존 정상 케이스, 대조군) | 파일 2개 이상 수정하는 턴에서 그중 1개만 [되돌리기] 클릭 | 그 파일만 원복 + 해당 행만 제거, 나머지 파일 행은 그대로 유지. 로그: `turnFinalized=false` | 정상 | High |
| TC-03 | 마지막 파일 되돌리기 후 패널 상태 | TC-01 이후 변경사항 박스 확인 | 패널 자체는 "거부됨" 상태로 남거나(구현에 따라) 최소한 삭제된 파일 행은 더 이상 안 보임. inline diff도 해당 파일에서 해제됨 | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- **원인**: `DiffController.rejectTurnFile()`이 `turnFinalized=false`(다른 파일이 턴에 남아있음) 분기에서만 `removeTurnReviewFileRow()`를 호출했다. `turnFinalized=true`(마지막/유일한 파일을 되돌려 턴 전체가 종료되는 경우)는 대신 `detachActiveTurnInlineDiff()` + `activeTurnReview=null`만 수행하고 행 제거 호출이 없었다. 이후 도착하는 `turn_status`가 JS `updateTurnReviewStatus()`를 호출하지만, 이 함수는 "기존 file 목록을 보존하기 위해 footer + status badge만 갱신"하도록 설계되어 있어(주석 그대로) 파일 행을 다시 지울 기회가 없었다.
- **수정**: `removeTurnReviewFileRow(turnId, filePath)` 호출을 `turnFinalized` 값과 무관하게 항상 실행하도록 위치를 옮겼다. `turnFinalized`별 분기는 그 이후의 inline diff detach 범위(파일 단위 vs 전체)에만 남긴다.
- **재발 방지 대상**: "파일 단위 되돌리기" 관련 코드를 다시 만질 때, turnFinalized 분기 양쪽 모두에서 UI 행 제거가 유지되는지 확인.
- **연관 이슈**: DC-976(원 구현), DC-1542(같은 코드 경로, staging 검증 중 — 이 수정과 함께 재검증 필요).

## 5. 자동화 테스트 매핑

해당 없음 — `rejectTurnFile()`은 `client.rejectTurn(...).thenAccept(...)` 비동기 콜백과 SWT `Browser`/`Display`에 강결합되어 있고, 클래스 자체도 OSGi 의존 static 로거(`Platform.getLog()`) 때문에 헤드리스 JUnit에서 클래스 로딩이 실패한다(AGENTS.md 함정 #11). 분기 조건(`turnFinalized` 여부)과 호출 대상(`removeTurnReviewFileRow`)이 단순 위치 이동이라 DC-1543처럼 분리 추출할 만한 순수 계산 로직도 없다. 회귀 방지는 아래 실기 검증에 의존한다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 전체 회귀(자동) | ✅ Pass | `mvn -pl davis-code-ide-plugin test` — Tests run: 762, Failures: 0, Errors: 0 (기존 스위트 회귀 없음 확인, 이 변경 자체를 검증하는 신규 케이스는 없음) |
| TC-01 (실기) | ✅ Pass | 파일 1개짜리 턴 되돌리기 — 행 정상 제거 확인 |
| TC-02 (실기) | ✅ Pass | 여러 파일 중 하나만 되돌리기 — 기존 정상 동작 회귀 없음 확인 |
| TC-03 (실기) | ✅ Pass | TC-01 확인에 포함 |
