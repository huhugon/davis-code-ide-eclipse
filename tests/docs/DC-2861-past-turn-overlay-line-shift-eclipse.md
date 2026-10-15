# DC-2861 Eclipse 과거 턴 변경 파일을 다시 열면 강조 위치가 어긋남

| 항목 | 내용 |
|---|---|
| Jira | [DC-2861](https://sk-ai-act.atlassian.net/browse/DC-2861) |
| 작성자 | TBD |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

같은 파일을 여러 턴에 걸쳐 고친 뒤 앞선 턴의 변경 박스에서 파일을 다시 열면, 에디터는 현재 파일을 보여 주는데 inline 강조(초록 배경·삭제 줄)는 그 턴 직후 기준 줄 번호를 그대로 써서 어긋났다. 이후 턴들의 변경 블록(oldRange → newRange)만큼 강조 줄과 삭제 위치를 현재 문서로 옮기고, 이후 턴이 다시 고치거나 지운 줄은 강조에서 빼는지 검증한다. 처음 열 때 이동하는 첫 변경 줄도 옮긴 위치 기준이어야 한다.

## 2. 사전 조건

- Eclipse 에 이 변경이 포함된 플러그인이 로드되어 있고 Runtime 에 연결되어 있어야 한다. 소스 Runtime 으로 검증할 때는 실행 구성 VM 인자에 `-Ddavis.runtime.external=true -Ddavis.runtime.port=<Runtime 포트>` 를 준다.
- 각 TC 는 새 채팅에서 시작한다. 승인 창이 뜨면 "이번만 허용" 으로 승인한다.
- 자동화 검증: 레포 루트에서 `mvnw.cmd -pl davis-code-ide-plugin test -Dtest=TurnLineShiftTest,TurnReviewCacheTest`.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 앞선 턴 재오픈 (재현 시나리오) | 1. `axg-cua-test/calc.py 파일을 새로 만들어줘. add(a, b)와 divide(a, b) 두 함수만 넣고, divide는 b가 0이면 ValueError를 발생시켜줘.`<br>2. `calc.py의 add 함수 바로 아래에 multiply(a, b) 함수를 추가해줘. 다른 부분은 건드리지 마.`<br>3. 1턴 변경 박스의 `calc.py` 를 클릭한다. | 1턴에서 만든 줄만 초록으로 강조된다. 2턴에서 넣은 multiply 줄은 강조되지 않고, divide 끝(`return a / b`)까지 강조된다. | 회귀 | High |
| TC-02 | 최신 턴 재오픈 | TC-01 다음에 2턴 변경 박스의 `calc.py` 를 클릭한다. | multiply 로 추가된 줄만 강조된다(기존 동작 유지). | 정상 | High |
| TC-03 | 턴 전환 | 1턴 → 2턴 → 1턴 순서로 같은 파일을 클릭한다. | 클릭할 때마다 해당 턴 기준 강조로 바뀐다. | 정상 | Mid |
| TC-04 | 이후 턴이 앞선 턴의 줄을 고침 | TC-01 다음에 `divide 함수의 에러 메시지를 '0으로 나눌 수 없음'으로 바꿔줘.` 를 보낸 뒤 1턴 파일을 클릭한다. | 3턴이 바꾼 줄은 1턴 강조에서 빠지고, 나머지 1턴 줄은 현재 위치에 강조된다. | 경계 | High |
| TC-05 | 여러 턴 누적 | 3턴 이상 같은 파일에 함수 추가를 반복한 뒤 1턴 파일을 클릭한다. | 1턴 줄이 모든 이후 추가를 건너뛴 현재 위치에 강조되고, 첫 변경 줄로 스크롤된다. | 경계 | Mid |
| TC-06 | 최신 턴 되돌리기 후 앞선 턴 재오픈 | TC-01 다음에 2턴 변경 박스의 되돌리기를 누르고 1턴 파일을 클릭한다. | multiply 가 사라진 현재 파일 위에 1턴 줄 전체가 그대로 강조된다. | 회귀 | Mid |
| TC-07 | 대화 되감기 후 앞선 턴 재오픈 | 3턴까지 진행한 뒤 3턴으로 되감기하고 1턴 파일을 클릭한다. | 되감기로 사라진 3턴 변경은 위치 계산에 쓰이지 않는다(2턴 기준으로만 옮겨짐). | 회귀 | Mid |
| TC-08 | 대용량 파일 | 256KB 를 넘는 파일(1만~2만 줄 이상)에서 TC-01 과 같은 2턴 흐름을 진행하고 1턴 파일을 클릭한다. | TC-01 과 같이 1턴 줄만 현재 위치에 강조된다(원문 조회 없이 동작). | 경계 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **재발 방지 대상**: `DiffController.openTurnReviewFile` 이 현재 파일을 연 뒤 그 턴의 hunk 줄 번호(턴 직후 기준)를 그대로 칠했다. 이제 `collectLaterTurns` 로 이후 턴 블록을 모아 `TurnInlineDiffManager.attach(editor, file, laterTurns)` 로 넘기고, 칠하기 직전에 `TurnLineShift.shiftHunks` 로 옮긴다.
- `TurnReviewCache` 는 접근 순서 LRU 라 순회 순서가 시간 순이 아니다. 도착 순번을 따로 두고 `reviewsAfter(turnId)` 로 이후 턴을 고른다. 같은 턴이 다시 와도 순번은 유지된다.
- 되돌리기는 캐시된 review 의 파일 목록을 바꾸지 않으므로, 되돌리기 결과의 `filesRestored` 를 (턴, 파일) 단위로 기록해 계산에서 뺀다. `REJECTED`/`REJECTING` 턴도 뺀다.
- 되감기(`onChatRewound`)는 대상 턴 직전 상태로 복원하므로 대상 턴과 **같은 대화**의 그 뒤 review 를 캐시에서 지운다. 되감기 알림은 같은 워크스페이스의 모든 세션에 오므로, 대상 턴을 모르면(다른 대화·다른 창, 이미 지움) 아무것도 지우지 않는다.
- 캐시는 대화를 바꿔도 비워지지 않아 예전 대화를 열면 그 대화의 과거 턴이 나중에 도착한 것처럼 보인다. 위치 계산에는 **같은 대화의 이후 턴만** 쓴다(다른 대화에서 같은 파일을 고친 경우는 반영되지 않음 — VSCode 와 같은 한계).
- 이후 턴이 같은 파일을 새로 만들거나(`create`) 지웠으면(`delete`) 앞선 턴 강조는 표시하지 않는다. 이후 턴의 변경 범위를 알 수 없으면 옮기지 않고 기존처럼 표시한다.
- 활성 턴 자동 부착(`attachInlineDiffsForReview`)은 이후 턴이 없어 기존과 같다.
- 알려진 한계: 턴 사이에 사용자가 직접 편집한 내용은 어느 턴 기록에도 없어 위치가 어긋날 수 있다.
- 성능: 강조 줄과 변경 블록을 턴마다 한 번만 훑는다(2만 줄 × 10턴 × 턴당 100블록 기준 테스트 상한 2초, 실측은 수 ms).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `TurnLineShiftTest::shiftHunks_calcScenario` |
| TC-02 | `TurnLineShiftTest::shiftHunks_noLaterTurns` |
| TC-04, TC-05 | `TurnLineShiftTest::shiftLine_replaceAndDelete`, `shiftHunks_multiTurnDropAndClamp` |
| TC-06 | `TurnLineShiftTest::collectLaterTurns_filters` (되돌린 파일·거부된 턴 제외) |
| TC-07 | `TurnReviewCacheTest::removeFrom_dropsTargetAndLaterIdempotent`, `removeFrom_unknownOrNullTargetNoOp`, `removeFrom_keepsOtherChats` |
| (회귀) | `TurnLineShiftTest::collectLaterTurns_otherChatSkipped` — 다른 대화 turn 으로 옮기지 않음 |
| TC-08 | `TurnLineShiftTest::shiftHunks_largeInput` |
| (경계) | `TurnLineShiftTest` — 변경 블록 추출(changeBlocks·diffText), 삭제 위치 이동, 파일 재생성(replaced), 범위 불명 · `TurnReviewCacheTest::reviewsAfter_*` |
| TC-03 | 수동 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 자동화 | ✅ Pass | `TurnLineShiftTest` 16건, `TurnReviewCacheTest` 10건(신규 5), `StructuredChangeMapperTest` 17건 통과 |
| 전체 `mvnw.cmd -pl davis-code-ide-plugin test` | ⚠️ | 1289건 중 3건 실패 — `ArchiveExtractorTest` 2건(Windows 심볼릭 링크), `E2eReplayFramesTmpTest`(git 에 없는 다른 세션의 잔여 클래스). 이번 변경과 무관 |
| TC-01 ~ TC-08 | 미실시 | 수동 검증 필요 |
