# DC-3011 질문에 답한 뒤 AI 의 마지막 답변 표시

| 항목 | 내용 |
|---|---|
| Jira | [DC-3011](https://sk-ai-act.atlassian.net/browse/DC-3011) |
| 작성자 | 유미선 |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

AI 가 선택지 질문(ask_user)을 하고 사용자가 답을 고르면 스트림이 같은 요청 id 로 재개된다. 재개 첫 답변이 빈 줄 없는 한 문단이면 Eclipse 라이브 화면에 답변이 나오지 않았다(대화를 다시 열면 보임, VSCode 는 정상). 원인은 두 가지다 — 상태 전용 청크(`context_status`·`tool_call_progress`)가 빈 텍스트 메시지로 변환되어 텍스트 렌더 경로의 첫 렌더와 스로틀 기준 시각을 소비하고, 종단 확정(`finalizeLastSegment`)이 세그먼트 래퍼가 없으면 아무 일도 하지 않아 스로틀에 걸린 답변이 유실된다. 이 문서는 그 재현·수정 확인과 최소 회귀를 다룬다.

## 2. 사전 조건

- 자동 테스트: Node 20 이상(`node --test tests/*.test.cjs`), Java 17 + Maven wrapper(`.\mvnw.cmd -pl davis-code-ide-plugin test`).
- 수동 확인: 수정된 플러그인이 설치된 Eclipse, Runtime 3.6.x 이상(ask_user 도구·segmentId 를 보내는 버전)과 WebSocket 연결, 인증 완료.
- 수동 재현의 기준 기록: `~/.davis-code/projects/<pid>/workspaces/<ws>/sessions/<chat_id>.jsonl` 에서 재개 턴이 `context_status` → `text`(선행 `\n\n`, segmentId 있음, 내부 빈 줄 없음) → `type_revision` → `text "\n\n"` → `turn_end` → `stream_end` 순서로 남는 턴.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 질문 답변 뒤 한 문단 답변 표시 (재현·수정 확인) | 1. 새 대화에서 "나한테 좋아하는 과일 물어봐줘" 전송<br>2. 질문 카드에서 선택지 하나 클릭 | 선택 직후 AI 의 한 문단 답변(예: "딸기를 좋아하신다니 …")이 질문 카드 아래에 바로 표시된다. 대화를 다시 열었을 때의 본문과 같다 | 정상 | High |
| TC-02 | 래퍼 없는 세그먼트의 종단 확정 렌더 | 세그먼트 래퍼가 없는 턴 컨테이너에 `finalizeLastSegment('r1_ai', 1, '<p>…</p>')` 호출 | `.cc-assistant-message[data-seg="1"]` 래퍼 1개와 그 안의 `.text-block.complete` 1개가 생기고 내용이 넘긴 HTML 과 같다. 빈 상태 표시(`ai-message-empty`)가 풀린다 | 정상 | High |
| TC-03 | 상태 전용 청크는 텍스트 메시지가 아니다 | 픽스처 `chat.context_status.usage.s2c.json`·`chat.tool_call_progress.s2c.json` 을 `MessageFactory.toLegacyChatResponse` 에 넣는다 | 둘 다 null(무시). 대조군 `chat.stream_chunk.s2c.json`(text) 은 종전처럼 `CHAT_MESSAGE` 에 본문이 있다 | 정상 | High |
| TC-04 | 질문 버블에 빈 세그먼트 래퍼 없음 | 1. 이미 한 턴 이상 끝난 대화에서 TC-01 의 1~2 반복 | 질문 카드 버블 안에 내용 없는 도트 줄(빈 `.cc-assistant-message`)이 생기지 않는다 | 정상 | Mid |
| TC-05 | 빈 꼬리·기존 래퍼 경로 회귀 | (a) 공백만 있는 HTML 로 `finalizeLastSegment(…, 1, '  ')`<br>(b) 래퍼와 incomplete 블록이 있는 세그먼트에 확정 호출<br>(c) segmentId null 로 블록 없는 컨테이너에 호출<br>(d) 수동: 두 문단 이상 답변, run_command 승인 뒤 재개 | (a)(c) 아무 노드도 생기지 않는다 (b) 새 래퍼 없이 기존 블록이 제자리에서 complete 로 바뀐다 (d) 답변이 한 번만 렌더되고 도트 두 벌이 생기지 않는다 | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- 종단에서 새로 만든 래퍼는 semanticType 클래스가 없다(종단 호출부가 유형을 넘기지 않고, 그 사이 온 `type_revision` 은 래퍼가 없어 적용되지 않음). 기본 세그먼트 스타일로 표시되며 본문 내용은 같다.
- `finalizeLastSegment` 가 래퍼를 만드는 것은 segmentId 가 있고 내용이 있을 때만이다. segmentId 없는 구버전 런타임 경로와 빈 꼬리에서는 종전처럼 아무것도 만들지 않는다 — 과거 도트없음/도트 두 벌 중복 버블 회귀를 막는 조건.
- 본문이 있는 알 수 없는 messageType 청크는 종전처럼 텍스트로 표시된다. 바뀐 것은 본문이 빈 청크만이다.
- 상태 청크가 더 이상 텍스트 경로를 타지 않아, 그 청크가 유발하던 '응답 중' 모드 조기 전환과 추론 블록 닫기도 다음 실제 청크 시점으로 옮겨진다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-02 | `tests/finalize-last-segment-missing-wrapper.test.cjs::래퍼가 없는 세그먼트의 확정 꼬리는 래퍼와 블록을 만들어 렌더한다` |
| TC-03 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/MessageFactoryRetryStatusTest.java::emptyMessageStatusChunksAreDroppedInsteadOfBecomingText` |
| TC-05 (a)(b)(c) | `tests/finalize-last-segment-missing-wrapper.test.cjs` 나머지 3건 |

TC-01·TC-04·TC-05(d) 는 `ChatContentView`(SWT 브라우저·스로틀 타이밍)를 거치므로 자동 테스트 대상이 아니다 — Eclipse 에서 직접 확인한다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-02, TC-05(a)(b)(c) | ✅ Pass | `node --test tests/finalize-last-segment-missing-wrapper.test.cjs` 4 통과. 수정 전에는 TC-02 가 "세그먼트 래퍼 하나가 생겨야 한다" 로 실패 |
| TC-03 | ✅ Pass | `.\mvnw.cmd -pl davis-code-ide-plugin test -Dtest=MessageFactoryRetryStatusTest,MessageFactoryStreamChunkTaskIdTest,ProtocolFixtureContractTest*,ProtocolForwardCompatTest` 192 통과·0 실패. 수정 전에는 `context_status` 픽스처가 `ChatResponse` 로 변환되어 실패 |
| TC-01 | ✅ Pass | 2026-10-20 수정 플러그인 설치 후 확인. 선택 직후 한 문단 답변이 라이브로 표시되고(`chat-20261020T080326Z-9b1465.jsonl`), 재열기 본문도 같음(`chat-20261020T082235Z-987aaa.jsonl`). 참고: 같은 대화의 앞 턴이 오류(`stream_end` 없음)로 끝난 경우에는 재열기 때 다음 턴이 외부 lane 으로 분류되어 안내문이 ask_user 행 뒤에 답변과 한 세그먼트로 묶여 보인다 — 이번 변경 범위 밖의 기존 재생 결함(별도 티켓 후보) |
| TC-04 | ✅ Pass | 이전 턴이 있는 대화에서 질문 버블에 빈 도트 줄 없음 |
| TC-05(d) | ✅ Pass | 두 문단 답변 한 번만 렌더, run_command 승인 재개 정상 |
