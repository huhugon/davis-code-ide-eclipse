# DC-938 응답 중 채팅 입력 큐잉 + ESC 중단 키 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | DC-938 |
| 작성자 | yoomisun |
| 관련 PR | #329, #486 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

VSCode 선행 구현(davis-code-ide-vscode PR #319)의 Eclipse 이식. 동작 스펙 정본:
vscode 레포 `docs/convention-guides/chat-input-queueing/README.md` (§4-1 턴 도중 입력, §10 이식 체크리스트 기준).
턴 도중 입력의 서버 계약 정본은 메타 레포 `docs/design-docs/adr/071-mid-turn-input.md` 이다.

- 응답 생성 중에도 채팅 입력창 enabled 유지, 전송 시 큐잉(FIFO 칩 UI) 후 정상 turn 완료 시에만 자동 전송.
- 취소·에러·재연결로 턴이 끝나면 자동 전송하지 않고 입력창 복원 (오발사 방지).
- ESC 중단은 Eclipse 에 기존 존재 — **IME 조합 취소 ESC 가 스트림을 끊는 결함 방지 가드(4중 방어)만 신규 이식**.
- **턴 도중 입력**: Runtime 이 `/info` 의 `features.midTurnInput: true` 를 광고하면 턴 진행 중(스트리밍·승인/질문 대기) 입력을
  대기열에 두는 동시에 `chat_request` 를 `data.midTurnInject: true` 로 즉시 보낸다. 접수(ack `queued: true`)되면 칩에
  "전달됨(반영 대기)" 를 표시하고 ✕ 를 숨긴다. `user_message_injected` 를 받으면 대기열에서 빼고 대화에
  [답변1][사용자][답변2] 순서로 그린다. 종단 턴 종료까지 반영되지 않은 항목은 플래그 없는 요청으로 다시 보내고,
  비종단 `stream_end` 에서는 다시 보내지 않는다. 기능이 없는 구버전 Runtime 은 위 기존 동작 그대로다.
  TC-01~20 은 구버전 Runtime 기준이고, 턴 도중 입력은 TC-21~32 가 기준이다.

### VSCode 와의 구조 차이 (이식 결정)

| 관심사 | VSCode | Eclipse |
|---|---|---|
| 큐 상태 정본 | webview React 훅 | **Java `ChatContentView`** (`isProcessingMessage`·turn 종료 판정이 Java 에 있음) |
| flush 신호 | `turnCompletionCount` 카운터 | **terminal STREAM_END 처리 경로 자체** (그 지점이 곧 정상 완료 신호) + `streamCancelled` 가드 |
| 슬래시 인터셉트 시점 | flush 시 dispatchSend | 입력 시점 인터셉트를 **처리 중엔 우회**(`__davisProcessing`)하고 flush 시 JS `davisDispatchQueuedWire` 가 판정. 로컬 소비(/rename·/model) 시 `davisFlushQueuedNext` 로 다음 항목 연속 flush |
| 칩 UI | React 컴포넌트 | JS `renderQueuedChips` (Java 가 큐 변경 시 호출) |
| 취소 시 복원 | ChatScreen restore | Java `restoreQueuedMessagesToInput` → SWT inputArea + HTML input 동시 복원 |
| 턴 도중 입력 기능 협상 | extension host `runtimeFeatures.ts` | `ChatWebSocketManager.refreshRuntimeFeaturesAsync` — 연결(onOpen)마다 별도 스레드로 `/info` 조회(`RuntimeManager.fetchMidTurnInputSupport` → `RuntimeFeatures.supportsMidTurnInput`). 조회 전·실패·키 없음·연결 종료는 `false` |
| 즉시 전송 | `dispatchSend` 분기 | `handleSendMessage` 큐잉 분기 → `MidTurnInputPolicy.shouldSendImmediately` → `sendMidTurnInput`(전송과 reqId 기록을 대기열 락으로 묶음) |
| 항목 전송·전달 상태 | 큐 항목 필드 | 불변 `QueuedChatMessage` 의 `midTurnReqId`·`delivered`. 칩 렌더에 `sent`(✕ 숨김)·`delivered`(전달됨 표시)로 전달 |
| 접수·거부 처리 | `midTurn.ts` | `handleMidTurnQueueAck` → `QueuedChatMessage.applyMidTurnAck` — 접수면 전달됨, 거부면 즉시 전송 상태를 풀어 로컬 대기(✕ 다시 표시). 거부 이유는 웹뷰 토스트 |
| 반영 렌더 | 버블 분리 | `handleUserMessageInjected` → `confirmPendingAiText`(진행 중 답변 확정) → JS `davisInsertInjectedUserMessage`(답변 버블 마감 → 사용자 버블 → 새 답변 버블, `_turnBubbleAlias` 로 이후 청크를 새 버블로) |
| 종단 재전송 | `resetDelivery` 후 flush | `maybeFlushQueuedMessage` 에서 `QueuedChatMessage.resetMidTurnState`(전체 항목) 후 선두를 플래그 없이 전송 |

### 주요 변경 파일

| 책임 | 파일 |
|---|---|
| 큐 상태·enqueue·flush·복원·processing 입력 상태 | `ChatContentView.java` (`QueuedChatMessage`, `maybeFlushQueuedMessage`, `restoreQueuedMessagesToInput`, `setProcessingInputState`) |
| 칩 제거·연속 flush BrowserFunction | `RemoveQueuedMessageFunction.java`, `FlushQueuedNextFunction.java` (+ `BrowserFunctionRegistry`) |
| 새 채팅·클리어 시 큐 폐기 | `ClearChatFunction.java`, `ClearChatKeepSessionFunction.java` |
| processing 플래그·ESC IME 가드·칩 렌더·디스패처·복원 | `chatview.js` (`davisSetProcessing`, `isCompositionEscEvent`, `renderQueuedChips`, `davisDispatchQueuedWire`, `restoreQueuedTextToInput`) |
| 칩 영역 마크업·스타일 | `chatview.html` (`#queued-msg-area` — **input-container 밖(위)에 배치**), `chatview.base.css` — **base(테마 무관)에 둘 것**. ① 컨테이너 안에 두면 `#chat-input-highlight`(컨테이너 기준 top:0 절대 위치 오버레이)가 칩 위에 타이핑 텍스트를 겹쳐 그린다 ② 테마 파일(chatview.css)에 스타일을 두면 라이트 테마에서 누락돼 칩이 한 줄로 뭉개진다 — 둘 다 수동 검증 실측 |

## 2. 사전 조건

- Eclipse 플러그인 실행(런타임 워크벤치 또는 설치본) + Runtime 연결, 채팅 스트리밍 가능 상태.
- 자동화 검증: `mvn -pl davis-code-ide-plugin test` (JUnit — UI 큐잉 로직은 SWT Browser 의존이라 수동 E2E 중심), `node --test tests/*.test.cjs` (웹뷰 JS).
- 턴 도중 입력 케이스(TC-21~32)는 Runtime 두 종이 필요하다.
  - **신버전**: `curl -s http://127.0.0.1:<port>/info` 응답의 `features.midTurnInput` 이 `true`.
  - **구버전**: 같은 응답에 `features.midTurnInput` 키가 없는 Runtime.
- 반영을 일으키려면 모델 호출이 여러 번 일어나는 요청이 필요하다. 도구 호출이 이어지는 요청을 쓴다.
  - 예(반영 유도): `src 아래 파일 3개를 하나씩 읽고 각각 한 줄로 요약해줘`
  - 예(마지막 모델 호출 뒤 입력 유도 — 도구 호출 없는 긴 답변): `1부터 100까지 숫자마다 설명을 한 줄씩 써줘`

## 3. 테스트 케이스

VSCode 테스트 문서(`davis-code-ide-vscode/tests/docs/DC-938-chat-input-queue-esc-vscode.md`) §3 의
TC-01~15 를 Eclipse 에 동일 적용한다. Eclipse 특이사항만 아래에 보충:

| ID | Eclipse 보충 | 유형 | 우선순위 |
|---|---|---|---|
| TC-02 보충 | 큐잉 칩은 `#queued-msg-area`(입력창 위) 렌더. 첨부 이미지 스냅샷은 flush 시 pendingImages 로 복원되어 전송 버블에 썸네일 표시 | 정상 | High |
| TC-05 보충 | ESC 중단은 기존 기능 — 회귀 확인만 (`davisCancelStream` 경로 불변) | 회귀 | High |
| TC-08 보충 | **Eclipse 환경 차이로 해당 없음** (2026-07-27 수동 검증 실측). 판정 근거는 밑줄 유무가 아니라(밑줄은 VSCode 도 없음) **이중 작용 여부**: `ㅎ` 입력 후 ESC → 글자는 입력창에 **남고** 스트림만 취소 = ESC 시점에 글자가 이미 확정돼 있어 조합 취소와 스트림 취소가 동시에 일어나는 이중 작용이 없다 → ESC 즉시 취소가 사다리상 올바른 동작. (글자가 사라지면서 스트림도 끊기면 그때가 진짜 버그.) IME 가드(`davisIsImeComposingRecently` — Java `handleEscapeKey` 가 evaluate 로 질의)는 조합 이벤트가 발화하는 환경 대비 방어적으로 유지 | 경계 | Low |
| TC-09 보충 | 비정상 종료 복원 경로 4종: 사용자 취소(`onStreamCancelledFinalize`) / ERROR 응답 / **연결 끊김(`onConnectionStatusChanged(false)` — 1차 훅**, 프로세스가 죽은 채면 재연결 훅은 영영 안 옴, 수동 검증 실측) / 재연결(`resetUIStateForReconnection` — 방어적 2차) — 각각 입력창 복원 확인 | 예외 | High |
| TC-18 (신규) | **runtime kill → 재기동 후 일반 전송 정상** (수동 검증 실측 회귀): 끊김 시 stale `isProcessingMessage` 를 종결하지 않으면 큐 분기가 이 플래그를 키로 쓰므로 재연결 후 모든 전송이 큐로 들어간다 (기존엔 이 플래그가 전송을 막지 않아 잠복해 있던 결함). `onConnectionStatusChanged(false)` 가 플래그·streamId·취소 버튼을 함께 종결 | 회귀 | High |
| TC-19 (신규) | **ESC 복원 텍스트 상태에서 새 채팅 → 입력창까지 비워짐** (수동 검증 실측): 복원 텍스트는 복원 시점부터 일반 초안 — 새 채팅의 "이전 맥락 폐기" 규칙을 동일 적용. `clearInputArea` 가 SWT 미러만 비우고 HTML `#chat-input` 을 안 비우던 기존 잠복 버그(일반 초안도 새 채팅 후 잔존, `isPromptInputBusy` 오판)를 함께 수정 | 경계 | Mid |
| TC-20 (신규) | **HIL 모달 표시 중 입력창 큐잉 차단** (수동 검증 실측): 오버레이는 클릭만 막아 모달 등장 직전 입력창에 있던 키보드 포커스가 살아남으면 타이핑·Enter 큐잉이 계속된다 → 모달(도구 승인·Plan 승인)이 표시 시점에 위젯 컨테이너로 포커스를 가져간다(`_takeHilModalFocus`). 승인 버튼이 아닌 컨테이너 포커스라 큐잉하려던 Enter 연타가 승인 오입력으로 이어지지 않음 | 경계 | High |
| TC-10 보충 | Eclipse HIL 은 terminal=false 세그먼트 종료로 유지되므로 flush 미도달 — 승인 후 최종 terminal 에서만 전송 | 경계 | High |
| TC-11 보충 | `/clear` 큐잉 flush → `davisClearChat` → `ClearChatFunction` 이 큐 폐기. Ctrl+L(`ClearChatKeepSessionFunction`)도 동일 | 경계 | Mid |
| TC-16 (신규) | 처리 중 `/rename 제목` 큐잉 → flush 시 로컬 소비(제목 변경) 후 `davisFlushQueuedNext` 로 남은 큐 연속 처리 | 경계 | Mid |
| TC-17 (신규) | SWT inputArea 미러 — 복원 시 HTML input 과 SWT inputArea 양쪽에 텍스트 반영 | 경계 | Low |

TC-01~20 은 **구버전 Runtime** 기준이다. 신버전 Runtime 에서는 다음이 달라지고, 나머지(ESC 사다리·취소 복원·
세션 전환 폐기·IME·포커스)는 그대로 적용한다.

- TC-02·03 의 "턴 완료 후 전송" — 일반 입력은 즉시 전달되어 턴 도중에 반영된다(TC-22~25). 슬래시 명령과 거부된 항목만 턴 완료 후 전송한다.
- TC-04 의 ✕ 제거 — 즉시 전송한 항목은 ✕ 가 없다(TC-23). 슬래시 명령·거부된 항목에서 확인한다(TC-26·27).
- TC-10 의 HIL 새치기 금지 — 플래그 없는 일반 요청은 여전히 종단 턴 종료 뒤에만 나간다. 입력 가능한 승인·질문 대기 구간의 입력은 즉시 전달된다(TC-28).

### 3-1. 턴 도중 입력

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-21 | 기능 협상 | 1. 신버전 Runtime 에 연결.<br>2. 스트리밍 중 입력. | 즉시 전송된다(TC-22). 연결이 끊기면 기능 없음으로 돌아가고, 재연결 때 `/info` 를 다시 조회한다. 조회가 끝나기 전의 입력은 로컬 대기. | 정상 | High |
| TC-22 | 즉시 전송 | 1. 반영 유도 요청 전송.<br>2. 스트리밍 중 `짧게 답해줘` 입력 + Enter. | 입력창이 비워지고 칩이 생긴다. 같은 시점에 `midTurnInject: true` 요청이 나간다. 새 스트림·새 턴은 시작되지 않고 진행 중 턴이 계속된다. | 정상 | High |
| TC-23 | 전달됨 표시 | TC-22 직후 칩 확인. | ack(`queued: true`) 를 받으면 칩에 `전달됨(반영 대기)` 가 붙는다. 전송 직후부터 ✕ 가 없다. | 정상 | High |
| TC-24 | 반영 순서 | TC-22 에서 다음 모델 호출까지 대기. | 칩이 사라지고, 진행 중 답변 버블이 그 자리에서 마감(인디케이터·턴 타이머 정지)된 뒤 사용자 버블이 붙고, 이후 답변은 새 답변 버블로 이어진다([답변1][사용자][답변2]). 입력 시 첨부한 이미지는 사용자 버블에 표시된다. 턴 종료·토큰 사용량·취소는 한 턴으로 처리된다. | 정상 | High |
| TC-25 | 여러 건 반영 | 스트리밍 중 `첫째`·`둘째` 를 연달아 입력. | 두 칩 모두 전달됨. 반영 시 합쳐지지 않고 입력 순서대로 각각 사용자 버블로 그려지며, 반영될 때마다 새 답변 버블로 이어진다. | 정상 | Mid |
| TC-26 | 슬래시 명령은 로컬 대기 | 스트리밍 중 `/rename 새제목` 입력. | 즉시 전송되지 않는다(전달됨 표시 없음, ✕ 표시). 종단 턴 종료 뒤 기존 flush 로 실행된다. | 경계 | High |
| TC-27 | 접수 거부 → ✕ 복귀 | 1. 스트리밍 중 20,000자를 넘는 글을 한 번에 입력(Runtime 대기 입력 상한 초과).<br>2. 칩의 ✕ 확인 후 클릭. | ack `queued: false`, `reason: queue_full`. 전달됨 표시가 없고 ✕ 가 **다시 보이며 눌러서 지울 수 있다**. 토스트 `대기 입력이 많아 턴이 끝난 뒤 보냅니다`. 지우지 않으면 턴 종료 뒤 플래그 없는 요청으로 전송되고, 지우면 전송되지 않는다. | 예외 | High |
| TC-28 | 승인·질문 대기 중 입력 | 1. 입력이 가능한 승인·질문 대기 구간(루프 턴의 HIL 카드 등 — `hasActiveInterrupts`)에 입력.<br>2. 카드에 응답. | 입력은 즉시 전달되고 카드는 그대로 남는다(자동 취소 없음). 응답 후 재개된 턴의 다음 모델 호출에서 반영된다. | 경계 | Mid |
| TC-29 | 비종단 종료에서 재전송 없음 | 1. 전달됨 칩이 있는 상태에서 도구 승인 대기로 스트림이 `terminal: false` 로 끝남.<br>2. 승인. | 승인 대기 동안 칩(전달됨)이 유지되고 플래그 없는 요청이 나가지 않는다. 재개 뒤 반영되거나, 반영 없이 종단 종료되면 TC-30 으로 이어진다. | 경계 | High |
| TC-30 | 종단 턴 종료 재전송 | 1. 도구 호출 없는 긴 답변 요청 전송.<br>2. 스트리밍 중 두 건 입력(마지막 모델 호출 뒤라 반영될 수 없음).<br>3. 턴 완료까지 대기. | 턴 도중에는 전달됨 표시만 있고 반영되지 않는다. 턴 완료 시 **모든 항목**의 전달됨이 풀리고, 선두가 플래그 없는 새 요청으로 전송되어 새 턴이 시작된다. 남은 항목은 로컬 대기(✕ 표시)로 다음 턴 완료 때 전송된다. 사용자 메시지는 한 번씩만 보인다(중복 없음). | 경계 | High |
| TC-31 | 취소 시 복원 | 1. 전달됨 칩이 있는 상태에서 ESC(또는 중지).<br>2. 입력창 확인. | 전달됨 항목도 미전달 항목과 같게 입력창으로 복원되고 자동 전송되지 않는다. 이미 반영된 입력은 대화에 남는다. 취소 뒤 늦게 온 반영 통지는 무시된다. | 예외 | High |
| TC-32 | 구버전 Runtime 폴백 | 1. 구버전 Runtime 에 연결.<br>2. 스트리밍 중 입력 + Enter. | 즉시 전송이 없고 전달됨 표시도 없다. ✕ 가 보이고, 정상 턴 완료 뒤 FIFO 전송(TC-02·03 과 같음). `/info` 조회 실패도 같은 동작이다. | 회귀 | High |

## 4. 엣지 케이스 · 회귀 포인트

- **flush 는 terminal STREAM_END 경로에서만** 호출된다 (`maybeFlushQueuedMessage`). 세그먼트 종료(terminal=false)는 해당 case 에서 조기 break 라 도달 불가. `streamCancelled` 면 flush 대신 복원 — 늦은 STREAM_END 가 취소 턴을 완료로 오인하지 않게 하는 가드.
- **`setProcessingInputState`**: SWT/HTML 입력은 enabled, 전송 버튼만 비활성(취소 버튼 대체). `stateManager.setInputEnabled(false)` 는 유지 — 상태 폴러 자동 복구 가드의 기존 시맨틱 보존.
- **입력 잠금은 전송 시작(`handleSendMessage`)과 STREAM_START 두 곳에서 걸린다** — 전송 시작만 바꾸면 스트림 시작 시 `setInputEnabled(false)` 가 큐잉 상태를 덮어써 입력이 다시 잠긴다 (수동 검증에서 실제 재현). STREAM_START 는 라이브 턴(`!isHistoryLoading && isProcessingMessage`)이면 `setProcessingInputState`, replay·stray 스트림이면 종전대로 잠금. HIL 재개 세그먼트의 STREAM_START 도 라이브 조건에 걸려 큐잉 상태가 유지된다.
- **`setInputEnabled` 는 양방향 모두 `davisSetProcessing(false)`** 를 내보낸다 — 큐잉 모드 진입은 `setProcessingInputState` 전용. 처리 중 세션 무효화로 입력이 잠겨도 JS 플래그가 stale true 로 남지 않는다.
- **입력 시점 인터셉트 우회**: `__davisProcessing` 이 true 면 Enter 경로의 /clear·/rename·/model 로컬 인터셉트를 건너뛰고 wire 를 Java 큐로 보낸다. 판정은 flush 시 `davisDispatchQueuedWire` 에서 — 우회 없이 두면 스트리밍 중 `/clear` 가 즉시 새 채팅을 열어버린다.
- **재연결 복원 vs 새 채팅 폐기 순서**: `ClearChatFunction` 이 큐를 먼저 폐기한 뒤 facade 재연결 → `resetUIStateForReconnection` 의 복원은 no-op. 순서가 뒤집히면 새 채팅 입력창에 이전 세션 큐가 복원된다.
- **외부 IDE 연동(spec §6.2)**: `isChatBusy()` busy 가드는 종전대로 — 외부 호출은 큐잉하지 않고 `chat_busy` abort (기존 계약 유지).
- **Eclipse 의 실제 ESC 취소 경로는 JS keydown 이 아니라 Java SWT KeyListener** (`handleEscapeKey`) — SWT Browser 가 ESC keydown 을 HTML JS 로 넘기지 않는다. 따라서 IME 가드도 Java 쪽에 있어야 한다: `handleEscapeKey` 가 `browser.evaluate` 로 JS `davisIsImeComposingRecently()`(수동 추적 플래그 + 100ms 유예창)를 동기 질의해 조합 ESC 면 스트림 취소·더블 ESC 입력 비우기 모두 건너뛴다 (수동 검증 실측 — JS keydown 가드만으론 미동작). JS keydown 쪽 가드는 방어적으로 유지.
- ESC IME 가드 세부(compositionend 선행·keyCode 229·100ms 유예)는 VSCode 문서 §4 및 스펙 가이드 §5 참조.

### 턴 도중 입력

- **거부 ack 는 즉시 전송 상태를 풀어야 한다**: `QueuedChatMessage.applyMidTurnAck` 가 거부된 항목의 `midTurnReqId`·`delivered` 를 지운다(`withoutMidTurnState`). 남겨 두면 칩이 `sent=true` 로 렌더돼 ✕ 가 숨겨지고 `removeQueuedMessageById` 도 삭제를 거부해, 서버 큐에 없는 항목을 사용자가 지울 수 없다(TC-27).
- **종단 종료 초기화는 전체 항목**: `resetMidTurnState` 가 선두만이 아니라 모든 항목을 초기화해야 남은 항목이 다음 턴 동안 "전달됨" 으로 잘못 표시되지 않는다(TC-30).
- **재전송은 종단 종료에서만**: 초기화·flush 는 terminal STREAM_END 경로의 `maybeFlushQueuedMessage` 에서만 일어난다. 비종단 종료(terminal=false)에서 초기화하면 서버 큐에 남은 항목이 플래그 없는 요청으로 한 번 더 나가 같은 입력이 두 번 들어간다.
- **전송과 reqId 기록은 한 락 안에서**: `sendMidTurnInput` 이 전송~`withMidTurnReqId` 기록을 대기열 락으로 묶는다. 풀면 빠른 ack 가 reqId 기록 전에 처리돼 항목을 찾지 못한다.
- **반영 뒤 답변은 새 버블로**: `davisInsertInjectedUserMessage` 가 `_turnBubbleAlias` 를 새 답변 버블로 옮기므로 Java 는 같은 `aiMessageId` 로 계속 호출하고 턴 단위 처리(turn_end·토큰 사용량·취소)는 같은 턴으로 유지된다. 진행 중 답변 버블이 없으면 사용자 버블만 붙이고 턴 매핑·스트리밍 추적을 보존한다. 이 함수가 새 JS 헬퍼를 부르게 되면 `tests/injected-split.test.cjs` 의 샌드박스(`makeSandbox`)에도 같은 이름의 대역을 추가한다 — 없으면 `ReferenceError` 로 실패한다(AGENTS.md 함정 16 과 같은 구조).
- **반영 직전 확정 렌더**: `confirmPendingAiText` 가 확정 커서 이후의 답변을 먼저 확정해야 사용자 버블 뒤로 답변 꼬리가 밀려나지 않는다. 세그먼트 종료와 같은 경로다.
- **취소 뒤 늦은 통지**: `handleUserMessageInjected` 는 `shouldDropStreamChunk` 로 취소된 스트림의 반영 통지를 버린다.

## 5. 자동화 테스트 결과

- `mvnw -q compile -pl davis-code-ide-plugin` — 컴파일 통과.
- `mvnw -pl davis-code-ide-plugin test` — 679건 전체 통과 (Failures 0, Errors 0).

### 턴 도중 입력 자동화 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-21·32 | `src/test/java/com/skax/davis/runtime/RuntimeFeaturesTest.java` (`supportsWhenFlagTrue`, `notSupportedWhenKeyMissing`, `notSupportedOnFalseOrMalformed`), `MidTurnInputPolicyTest::keepsLocalQueueWhenUnsupported` |
| TC-22 | `MidTurnInputPolicyTest::sendsImmediatelyWhenSupported`, `QueuedChatMessageTest::sentFlag` |
| TC-23 | `MessageFactoryMidTurnTest::queuedAck`, `QueuedChatMessageTest::acceptedAckMarksDelivered`, `tests/injected-split.test.cjs` (`renderQueuedChips: sent 항목은 ✕ 를 숨기고…`) |
| TC-24·25 | `MessageFactoryMidTurnTest::injected`, `tests/injected-split.test.cjs` ([답변1][사용자][답변2] 분리·별칭 이동·연속 반영·버블 없음) |
| TC-26 | `MidTurnInputPolicyTest::slashCommandStaysLocal` |
| TC-27 | `MessageFactoryMidTurnTest::rejectedAck`, `MidTurnInputPolicyTest::rejectionNotices`, `QueuedChatMessageTest::rejectedAckReleasesItem`, `QueuedChatMessageTest::unknownAckIsIgnored` |
| TC-30 | `QueuedChatMessageTest::resetClearsAllItems` |

TC-28·29·31 은 Runtime 의 큐·주입 시점과 SWT Browser 에 의존해 수동 검증한다.

## 6. 수동 E2E 시나리오

VSCode 문서 §6 시나리오 A~G 를 **구버전 Runtime** 에서 Eclipse 에 동일 적용하되:

- 시나리오 D(HIL): 도구 승인은 Eclipse 승인 다이얼로그 기준. 모달 전 스트리밍 구간에 큐잉.
  모달 표시 중 칩은 전면 dim 배경(rgba 0.55) 아래 흐리게 보인다(테마·화면에 따라 안 보일 수도
  있으며 어느 쪽이든 무방 — 큐 데이터는 Java 에 유지). 핵심 검증: ① 도구 실행·재개 중 미전송
  ② 최종 턴 완료 후에만 자동 전송. (2026-07-27 수동 검증 통과)
- 시나리오 E(오발사 금지): Runtime 프로세스 강제 종료 → 재연결(`resetUIStateForReconnection`) 시 입력창 복원 확인.
- 시나리오 F(`/clear` 큐잉): flush 시 새 채팅 전환 + 남은 큐 폐기. Ctrl+L 변형도 확인.
- 추가 G-4: `/rename 새제목` + 일반 메시지 2건 큐잉 → 턴 완료 시 제목 변경 후 곧바로 일반 메시지 전송(연속 flush).

### 시나리오 H — 턴 도중 입력 반영 (신버전 Runtime, TC-21~25)

1. 신버전 Runtime 에 연결(`/info` 의 `features.midTurnInput: true` 확인).
2. 반영 유도 요청(`src 아래 파일 3개를 하나씩 읽고 각각 한 줄로 요약해줘`) 전송.
3. 첫 도구 호출이 보이면 `요약은 영어로 해줘` 입력 + Enter → 칩 생성, 곧 `전달됨(반영 대기)` 표시, ✕ 없음. ☑ TC-21·22·23
4. 이어서 `마지막에 한 줄 총평도 붙여줘` 입력 → 두 번째 칩도 전달됨. ☑ TC-25 전반
5. 다음 모델 호출에서 칩이 사라지고 [답변1][사용자][답변2] 순서로 버블이 나뉘는지, 두 입력이 각각 사용자 버블로 입력 순서대로 나오는지 확인. 턴 헤더 타이머는 마지막 답변 버블에서 이어진다. ☑ TC-24·25
6. 턴 완료 후 새 턴이 추가로 시작되지 않는지(반영된 입력이 다시 나가지 않음) 확인.

### 시나리오 I — 반영되지 않은 입력·거부·명령 (신버전 Runtime, TC-26·27·30·31)

1. 도구 호출 없는 긴 답변 요청(`1부터 100까지 숫자마다 설명을 한 줄씩 써줘`) 전송.
2. 스트리밍 중 `여기까지 요약해줘`, `그리고 표로 정리해줘` 두 건 입력 → 둘 다 전달됨. 턴 완료까지 반영되지 않는다.
3. 턴 완료 시 두 칩 모두 전달됨이 풀리고, `여기까지 요약해줘` 가 새 턴으로 전송되며 남은 칩은 ✕ 가 보이는 로컬 대기가 되는지 확인. 그 턴이 끝나면 `그리고 표로 정리해줘` 가 전송된다. ☑ TC-30
4. 다시 긴 답변 요청 → 스트리밍 중 `/rename 테스트제목` 입력 → 전달됨 없이 ✕ 유지. 턴 완료 뒤 제목 변경. ☑ TC-26
5. 다시 긴 답변 요청 → 스트리밍 중 20,000자를 넘는 글 붙여넣기 + Enter → 토스트 `대기 입력이 많아 턴이 끝난 뒤 보냅니다`, ✕ 다시 표시. ✕ 를 눌러 칩이 지워지는지, 턴 완료 뒤 그 글이 전송되지 않는지 확인. ☑ TC-27
6. 다시 반영 유도 요청 → 스트리밍 중 입력해 전달됨 표시가 뜨면 즉시 ESC → 입력창으로 복원, 자동 전송 없음. ☑ TC-31

### 시나리오 J — 승인 대기 (신버전 Runtime, TC-28·29)

1. permission mode default 에서 `이 프로젝트 구조를 두 문장으로 설명한 다음, ls 명령을 실행해서 결과를 보여줘` 전송.
2. 설명이 스트리밍되는 동안(승인 다이얼로그 전) `결과는 표로 정리해줘` 입력 → 전달됨.
3. 승인 다이얼로그 표시(비종단 `stream_end`) 동안 칩이 전달됨으로 유지되고 새 요청이 나가지 않는지 확인. ☑ TC-29
4. 승인 → 재개된 턴의 다음 모델 호출에서 입력이 반영되고 답변이 표로 정리되는지 확인.
5. 루프 턴의 승인 카드처럼 입력창이 잠기지 않는 대기 구간이 있으면, 그 구간에서 입력해 카드가 유지된 채 전달됨이 되는지 확인. ☑ TC-28

### 시나리오 K — 구버전 Runtime 폴백 (TC-32)

1. 구버전 Runtime 에 연결(`/info` 에 `features.midTurnInput` 없음 확인).
2. 긴 답변 요청 → 스트리밍 중 메시지 입력 → 전달됨 표시 없음, ✕ 표시.
3. 턴 완료 뒤 FIFO 자동 전송. 시나리오 A 와 같은 결과인지 확인. ☑ TC-32
