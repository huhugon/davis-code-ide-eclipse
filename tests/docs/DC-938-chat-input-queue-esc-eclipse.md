# DC-938 응답 중 채팅 입력 큐잉 + ESC 중단 키 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | DC-938 |
| 작성자 | yoomisun |
| 관련 PR | #329 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

VSCode 선행 구현(davis-code-ide-vscode PR #319)의 Eclipse 이식. 동작 스펙 정본:
vscode 레포 `docs/convention-guides/chat-input-queueing/README.md` (§10 이식 체크리스트 기준).

- 응답 생성 중에도 채팅 입력창 enabled 유지, 전송 시 큐잉(FIFO 칩 UI) 후 정상 turn 완료 시에만 자동 전송.
- 취소·에러·재연결로 턴이 끝나면 자동 전송하지 않고 입력창 복원 (오발사 방지).
- ESC 중단은 Eclipse 에 기존 존재 — **IME 조합 취소 ESC 가 스트림을 끊는 결함 방지 가드(4중 방어)만 신규 이식**.

### VSCode 와의 구조 차이 (이식 결정)

| 관심사 | VSCode | Eclipse |
|---|---|---|
| 큐 상태 정본 | webview React 훅 | **Java `ChatContentView`** (`isProcessingMessage`·turn 종료 판정이 Java 에 있음) |
| flush 신호 | `turnCompletionCount` 카운터 | **terminal STREAM_END 처리 경로 자체** (그 지점이 곧 정상 완료 신호) + `streamCancelled` 가드 |
| 슬래시 인터셉트 시점 | flush 시 dispatchSend | 입력 시점 인터셉트를 **처리 중엔 우회**(`__davisProcessing`)하고 flush 시 JS `davisDispatchQueuedWire` 가 판정. 로컬 소비(/rename·/model) 시 `davisFlushQueuedNext` 로 다음 항목 연속 flush |
| 칩 UI | React 컴포넌트 | JS `renderQueuedChips` (Java 가 큐 변경 시 호출) |
| 취소 시 복원 | ChatScreen restore | Java `restoreQueuedMessagesToInput` → SWT inputArea + HTML input 동시 복원 |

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
- 자동화 검증: `mvn -pl davis-code-ide-plugin test` (JUnit — UI 큐잉 로직은 SWT Browser 의존이라 수동 E2E 중심).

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

## 5. 자동화 테스트 결과

- `mvnw -q compile -pl davis-code-ide-plugin` — 컴파일 통과.
- `mvnw -pl davis-code-ide-plugin test` — 679건 전체 통과 (Failures 0, Errors 0).

## 6. 수동 E2E 시나리오

VSCode 문서 §6 시나리오 A~G 를 Eclipse 에 동일 적용하되:

- 시나리오 D(HIL): 도구 승인은 Eclipse 승인 다이얼로그 기준. 모달 전 스트리밍 구간에 큐잉.
  모달 표시 중 칩은 전면 dim 배경(rgba 0.55) 아래 흐리게 보인다(테마·화면에 따라 안 보일 수도
  있으며 어느 쪽이든 무방 — 큐 데이터는 Java 에 유지). 핵심 검증: ① 도구 실행·재개 중 미전송
  ② 최종 턴 완료 후에만 자동 전송. (2026-07-27 수동 검증 통과)
- 시나리오 E(오발사 금지): Runtime 프로세스 강제 종료 → 재연결(`resetUIStateForReconnection`) 시 입력창 복원 확인.
- 시나리오 F(`/clear` 큐잉): flush 시 새 채팅 전환 + 남은 큐 폐기. Ctrl+L 변형도 확인.
- 추가 G-4: `/rename 새제목` + 일반 메시지 2건 큐잉 → 턴 완료 시 제목 변경 후 곧바로 일반 메시지 전송(연속 flush).
