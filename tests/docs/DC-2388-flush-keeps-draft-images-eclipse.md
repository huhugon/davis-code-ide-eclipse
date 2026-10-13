# DC-2388 대기열 자동 전송이 입력창에 첨부해 둔 이미지를 버리지 않게 한다 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2388](https://sk-ai-act.atlassian.net/browse/DC-2388) |
| 작성자 | 박완배 |
| 관련 PR | feature/DC-2388-flush-keeps-draft-images → dev |
| 대상 컴포넌트 | eclipse |

## 1. 개요

`maybeFlushQueuedMessage` 는 대기열 항목을 자동 전송할 때 그 항목의 이미지로 입력창 첨부 목록(`pendingImages`)을 통째로 바꿨다. 그래서 사용자가 턴 도중 다음 입력용으로 첨부해 둔 이미지가 알림 없이 사라졌다. 이제 자동 전송은 항목 id 를 JS 슬래시 판정(`davisDispatchQueuedWire`)과 전송 브릿지(`davisHtmlSendMessage` 4번째 인자)로 넘기고, `handleSendMessage` 가 같은 id 의 항목을 한 번 가져가 그 이미지만 싣는다. 첨부 목록은 건드리지 않으므로 잠시 바꿨다 되돌리는 경합 창도 없다.

자동 전송이 전송 직전에 막히면(채팅 세션 없음·WebSocket 관리자 없음) 항목이 이미 대기열에서 빠진 상태라 텍스트까지 사라졌다. 이제는 항목을 텍스트·이미지 그대로 대기열 맨 앞에 되돌리고 칩을 다시 그린 뒤 한 줄로 알린다. 다음 정상 턴 종료 때 기존 대기열 규칙대로 다시 보낸다.

## 2. 사전 조건

- 플러그인 설치, Runtime 연결·인증 완료
- 응답 생성 중 입력을 대기열에 넣을 수 있는 채팅 세션, 클립보드 이미지 붙여넣기 가능

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 이미지가 있는 항목 자동 전송 | 응답 생성 중 이미지 Q 를 첨부한 입력을 대기열에 넣고, 턴 종료 전에 입력창에 이미지 D 를 첨부한다 → 턴 종료 | 자동 전송 요청에는 Q 만 실리고, 입력창 미리보기에 D 가 남는다 | 회귀 | High |
| TC-02 | 이미지가 없는 항목 자동 전송 | 이미지 없는 입력을 대기열에 넣고 입력창에 이미지 D 를 첨부한다 → 턴 종료 | 자동 전송 요청에 이미지가 없고, D 가 남는다 | 회귀 | High |
| TC-03 | 남은 첨부 이미지로 다음 입력 | TC-01 뒤 새 입력을 전송한다 | D 가 그 요청에 실리고 입력창 첨부가 비워진다 | 정상 | High |
| TC-04 | 일반 전송 | 대기열 없이 이미지를 첨부해 전송한다 | 종전처럼 첨부 이미지를 보내고 비운다 | 정상 | Mid |
| TC-07 | 전송 직전에 막힌 자동 전송 | 대기열에 A(이미지 첨부), B 를 넣고 턴 종료 직후 채팅 세션을 잃게 한다(연결 끊김 등) | A 가 텍스트·이미지 그대로 대기열 맨 앞에 돌아오고 칩이 다시 보이며, 한 줄 안내가 뜬다 | 회귀 | High |
| TC-05 | 로컬 처리 슬래시 명령 | 대기열에 `/rename x` 를 넣고 턴 종료 | 전송 없이 다음 항목으로 넘어가고, 입력창 첨부 이미지는 그대로다 | 경계 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- 자동 전송 항목이 다시 대기열로 가는 경우(전송 직전 다시 응답 중)에도 항목 이미지를 쓰고 입력창 첨부는 비우지 않는다.
- 로컬 처리된 슬래시 명령 항목의 이미지는 입력창 첨부로 옮겨지지 않는다(종전에는 입력창 첨부로 남았다).
- 일반 전송·외부 호출 전송은 종전과 같다(항목 id 없음).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `QueuedFlushImagesTest::flushWithImagesKeepsDraft` |
| TC-02 | `QueuedFlushImagesTest::flushWithoutImagesKeepsDraft` |
| TC-04 | `QueuedFlushImagesTest::normalSendTakesDraft` |
| TC-07 | `QueuedFlushImagesTest::blockedItemReturnsToFront`, `blockedItemReturnsToEmptyQueue` |
| TC-05 | `tests/queued-dispatch.test.cjs` — 로컬 처리 슬래시 명령 |
| (id 전달) | `tests/queued-dispatch.test.cjs` — 항목 id 전달, `QueuedFlushImagesTest::claimMatchesIdOnce` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01·02·04 | ✅ Pass | 수정 전 형태에서 TC-01·02 가 입력창 첨부 이미지 유실(`[]`)로 실패 확인 |
| TC-07 | ✅ Pass | 수정 전 형태(막힌 항목을 되돌리지 않음)에서 실패 확인 |
| id 전달 | ✅ Pass | dev 의 `chatview.js` 로 돌리면 실패 확인 |
| 전체 | ✅ Pass | `mvn -o clean verify` 1054건, JS 63건 |
| TC-03·05·07 수동 | 미실시 | 실제 IDE 수동 확인은 하지 않음 |
