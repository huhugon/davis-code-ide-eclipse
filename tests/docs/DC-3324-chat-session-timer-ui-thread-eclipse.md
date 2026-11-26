# DC-3324 채팅 세션 복구 타이머가 걸리지 않는 문제

| 항목 | 내용 |
|---|---|
| Jira | [DC-3324](https://sk-ai-act.atlassian.net/browse/DC-3324) |
| 작성자 | skaxp-20073961 |
| 관련 PR | [#999](https://github.com/skccmygit/davis-code-ide-eclipse/pull/999) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

채팅 세션 요청의 **복구 타이머(5초)가 한 번도 걸리지 않았다.** 응답이 유실되면 재요청하라고 둔 장치인데, 등록 자체가 매번 실패해 그 자리가 비어 있었다.

```
org.eclipse.swt.SWTException: Invalid thread access
	at org.eclipse.swt.widgets.Display.checkDevice(Display.java:876)
	at org.eclipse.swt.widgets.Display.timerExec(Display.java:4929)
	at ChatContentView.registerChatSessionRequestTimeout(ChatContentView.java:8639)
	at ChatContentView.onMessageReceived(ChatContentView.java:5021)
	at ChatWebSocketManager.receiveMessage(ChatWebSocketManager.java:2084)
	at org.java_websocket.client.WebSocketClient.onWebsocketMessage(WebSocketClient.java:636)
```

`Display.timerExec` 은 `checkDevice()` 를 거쳐 **UI 스레드가 아니면 반드시 던진다.** 호출부 `onMessageReceived` 는 `java_websocket` 수신 스레드에서 돌고 메서드 머리에 `asyncExec` 감싸기가 없다. 그래서 **간헐이 아니라 100% 재현**이다.

**조용한 이유가 둘이다.**

1. 등록부가 `catch (Exception e) { logger.warn(...) }` 로 삼킨다 — 오류 창도 없고 동작도 겉보기에 멀쩡하다. 로그에 WARN 한 줄만 남는다.
2. **같은 메서드를 부르는 두 경로 중 하나만 깨진다.** `startNewChatSession()`(＝[새 채팅] 버튼)은 UI 스레드라 정상이고, `WORKSPACE_STATE → "ready"`(＝패널을 처음 여는 주 경로)만 깨진다. 버튼으로 눌러 보는 수동 시험으로는 아무것도 안 보인다.

실제 피해는 **응답이 유실된 날**에만 드러난다. 재요청도 플래그 해제도 없어 `isChatSessionRequestPending` 이 선 채로 남고, 그 플래그가 다음 `ready` 통지의 재요청 조건(`!pending`)까지 막아 **대화를 시작할 수 없는 상태가 영구히 지속**된다.

## 2. 사전 조건

- Eclipse 플러그인을 워크스페이스 소스 프로젝트로 임포트해 PDE 런타임 워크벤치(`Run As > Eclipse Application`)로 실행
- 외부 런타임 모드로 기동 — VM 인자 `-Ddavis.runtime.external=true -Ddavis.runtime.port=8000`
- 런타임이 **8000 에서 LISTEN** 중일 것. 연결이 없으면 `workspace_state: ready` 가 오지 않아 **결함 경로를 아예 타지 않는다** — 이 상태의 "WARN 없음" 은 GREEN 이 아니다
- `.metadata/.log` 에서 `ChatContentView` 의 `Failed to register timeout timer` 확인 가능
- **브랜치를 바꿨다면 `Project > Clean` 을 먼저 할 것.** 이 수정은 staging 기준이라 dev 기준 산출물이 섞인 `bin/` 으로 띄우면 `NoSuchMethodError: DiffController.<init>(ChatWebSocketManager, Browser)` 로 `initCommAfterConnected` 가 터져 검증 전에 화면이 죽는다(실측)

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | workspace ready 경로의 타이머 등록 (버그 재현 케이스) | 런타임 기동 후 Eclipse 를 띄워 채팅 패널 연결까지 진행 | `runtime session ID received` 뒤에 `Failed to register timeout timer` 가 **찍히지 않음** | 회귀 | High |
| TC-02 | [새 채팅] 버튼 경로 (대조군) | 연결된 상태에서 [새 채팅] 클릭 | 기존과 동일하게 정상. 원래 UI 스레드라 수정 전에도 WARN 이 없던 경로 | 정상 | High |
| TC-03 | 응답 유실 시 재요청 | 세션 요청에 런타임이 5초 안에 답하지 않는 상황 | `Chat session request timeout, retry 1/3` → `2/3` 이 **5초 간격**으로 찍히고 런타임에 재요청이 도달 | 회귀 | High |
| TC-04 | 취소 직후 재등록 | 응답 수신으로 취소된 뒤 새 세션 요청 | `already registered, skipping` 으로 빠지지 않고 타이머가 다시 걸림 | 경계 | High |
| TC-05 | 등록 실패 시 플래그 해제 | `timerExec` 이 던지도록 강제 | `logger.error` + `isChatSessionRequestPending=false` — 다음 `ready` 통지의 재요청 길이 남음 | 경계 | Mid |
| TC-06 | 교착 없음 | WS 스레드 등록과 UI 스레드 `startNewChatSession` 동시 진입 | 멈추지 않음. 두 메서드 어디에도 `syncExec` 경로가 없을 것 | 경계 | High |

## 4. 엣지 케이스 · 회귀 포인트

- **`syncExec` 으로 고치면 교착이다.** `registerChatSessionRequestTimeout`·`cancelChatSessionRequestTimeout` 은 `synchronized` 다. WS 스레드가 `this` 를 쥔 채 UI 스레드를 기다리는 사이, UI 스레드는 `startNewChatSession` → `resetChatSessionRequestState`(역시 `synchronized`)에서 같은 모니터를 기다린다. **반드시 `invokeOnDisplayThreadAsync`(항상 `display.asyncExec`)** 여야 한다.
- **취소는 상태 필드를 넘기기 *전에* 비운다.** UI 스레드로 미루면 그사이 들어온 새 세션 요청이 `chatSessionRequestTimeoutCallback != null` 을 보고 `already registered, skipping` 으로 빠져 **타이머 없이 진행한다** — 고치려던 증상이 다른 이유로 그대로 재발한다. 등록과 취소의 비대칭(등록은 상태를 세운 뒤 미루고, 취소는 비운 뒤 미룬다)은 의도된 것이다.
- **거는 단계는 콜백 동일성으로 거른다.** `asyncExec` 으로 넘어가는 사이 취소되거나 다른 등록으로 교체될 수 있다. `armChatSessionRequestTimeout(callback)` 이 `this.chatSessionRequestTimeoutCallback != callback` 이면 걸지 않고 **상태를 건드리지 않고** 돌아간다 — 이미 교체한 쪽의 상태이기 때문이다. 여기서 상태를 비우면 새로 건 타이머를 남이 지운다.
- **등록 실패를 WARN 으로 삼키면 안 되는 이유.** 실패해도 `isChatSessionRequestPending` 이 서 있으면 재요청 조건(`!pending`)이 다음 `ready` 통지까지 막는다. 타이머도 없고 재요청도 없는 **완전한 데드엔드**라, 실패 시 `logger.error` 로 올리고 pending·callback·display·시작시각을 모두 되돌린다.
- **`onMessageReceived` 의 다른 SWT 접근 지점은 없다.** 같은 경로를 전수로 훑었다 — `handleBypassAllowedChanged`(5263)·`handleReasoningEffortNotification`(5333)은 이미 `SwtUtils.invokeOnDisplayThread` 를 거치고, 앞선 `case` 들은 `browser.execute` 를 전부 감싸고 있다. 타이머 등록이 **유일한 미보호 호출**이었다.
- **`chatSessionRequestTimeoutTimerActive` 는 죽은 필드다.** `volatile` 로 쓰기만 4곳이고 읽는 곳이 없다. 기존부터 그랬고 이번 범위 밖이라 그대로 뒀다 — 이 필드로 타이머 생존을 판정하는 코드를 새로 쓰지 말 것.
- **재발 방지 대상**: `onMessageReceived` 안에서 SWT(`Display`·`Browser`·위젯)를 건드리는 코드를 새로 넣을 때는 **수신 스레드라는 것을 전제**한다. `timerExec` 처럼 `checkDevice()` 를 거치는 API 는 예외를 던지고, 그 예외를 넓은 `catch` 가 삼키면 기능이 통째로 꺼진 채 조용히 지나간다.
- **연관 이슈**: DC-1206(복구 타이머 원 구현).

## 5. 자동화 테스트 매핑

`ChatContentView` 는 SWT 위젯 클래스라 헤드리스 surefire 에서 적재할 수 없다(AGENTS.md 함정 #11). 그래서 둘로 나눠 덮었다.

| 시험 | 대상 | 건수 |
|---|---|---|
| `ChatSessionTimeoutLogicTest` | 재시도 판정표 (`ChatSessionTimeoutLogic.decide`) | 7 |
| `ChatSessionTimeoutDispatchTest` | UI 스레드 전환 배선 (소스 단정) | 5 |

- **판정 로직만 떼어냈다.** `ChatSessionTimeoutLogic` 은 SWT 가 없는 package-private 클래스로, `(pending, retryCount, maxRetries, connected) → NONE·GIVE_UP·RETRY·RELEASE` 만 답한다. 상태 변경은 전부 `ChatContentView` 원래 자리에 남겼다 — 이 레포의 `SettingsTabsLogic`·`ProjectSwitchLogic` 과 같은 방식이다.
- **배선은 소스 텍스트로 단정한다.** `SettingsTwoTabsStructureTest.asyncExecGuarded()` 선례와 같다. 등록이 `timerExec` 을 직접 부르지 않을 것, 두 메서드 어디에도 `syncExec` 경로가 없을 것, 거는 단계가 콜백 동일성을 먼저 볼 것, 취소가 상태를 먼저 비울 것, 등록 실패가 pending 을 풀 것 — 다섯 가지를 고정한다.
- **이 매핑이 덮지 못하는 것**: 실제 스레드에서 `timerExec` 이 던지는지, `asyncExec` 이 UI 스레드에서 실행되는지는 SWT `Display` 가 필요해 자동화하지 않았다. TC-01·TC-03 실기 검증에 의존한다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 단위 (`ChatSessionTimeoutLogicTest`) | ✅ Pass | 7건 |
| 단위 (`ChatSessionTimeoutDispatchTest`) | ✅ Pass | 5건 |
| 전체 회귀 (`mvnw clean test`) | ✅ Pass | 1,413건 / 실패 2건. 두 건 모두 `ArchiveExtractorTest`(심볼릭 링크)이고 **`origin/staging` 기준선 워크트리에서 동일하게 실패** — 신규 실패 0 |
| TC-01 (실기) | ✅ Pass | 아래 A/B 참조 |
| TC-02 (실기) | ⬜ 미검증 | 수정 전후 모두 UI 스레드라 동작이 바뀌지 않는 경로. 소스 단정으로 갈음 |
| TC-03 (실기) | ⬜ 미검증 | 응답 유실을 결정적으로 만들려면 런타임을 조작해야 해 생략. 참고로 수정 전 프로세스에서 `retry 1/3`·`2/3` 이 5초 간격으로 찍히고 런타임 `chat_history_add` 가 같은 시각에 두 번 발급된 기록이 있어, 타이머가 걸리기만 하면 재요청이 실제로 도달하는 것은 확인된다 |
| TC-04·TC-05·TC-06 | ✅ Pass (단위) | 소스 단정으로 고정. 실기로는 재현 조건을 만들지 못했다 |

### 실기 A/B

수정 전후가 **같은 워크스페이스·같은 외부 런타임 모드**에서 비교됐다.

**수정 전 (2026-11-20)** — 연결이 성립한 4번 **모두** 같은 모양이다.

```
[INFO] External Runtime mode — connecting directly to configured port (skipping runtime management)
[INFO] External Runtime connected on attempt 1
[INFO] ChatWebSocketManager: runtime session ID received: sess-202...
[WARN] ⚠️ Failed to register timeout timer          ← 0.3~0.4초 뒤
```

| # | 시각 |
|---|---|
| 1 | 2026-11-20 09:51:58.185 |
| 2 | 2026-11-20 10:03:26.718 |
| 3 | 2026-11-20 10:33:08.368 |
| 4 | 2026-11-20 10:50:44.180 |

**수정 후 (2026-11-26 13:36)** — 앞 세 줄까지 글자 그대로 같고 네 번째 줄만 없다.

```
13:36:07.423  External Runtime mode — connecting directly to configured port
13:36:08.238  External Runtime connected on attempt 1
13:36:08.293  ChatWebSocketManager: runtime session ID received: sess-202...
13:36:08.548  LLM config status: source=project, provider=vllm, model=qwen3.8-27b
```

런타임 쪽도 전 구간 완주했다 — 인증 완료(project_id=62) → 프로젝트 컨텍스트 사전 로드 → `workspace_registry` 등록(`ws-workspace-c835f6ac`) → `chat_history_add` 발급(13:36:09). `.metadata/.log` 의 `Failed to register timeout timer` 는 **총 4건, 최신이 여전히 2026-11-20 10:50:44** 로 오늘 것이 없다.

**판정에 쓴 것은 음성 신호 하나다.** 양성 신호인 `Chat session request timeout timer registered (5000ms)` 는 `logger.debug` 인데 `logback.xml` 의 root level 이 `INFO` 라 콘솔에도 파일에도 나가지 않는다. 다시 확인할 사람은 그 한 줄을 보려면 로그 레벨을 먼저 내려야 한다.

### 화면 캡처

없음 — 증상이 화면에 나타나지 않는 결함이다. 복구 타이머가 걸리지 않는 것은 UI 변화가 없고, 피해(대화 시작 불가)도 응답이 유실된 경우에만 드러난다. 증적은 위 `.metadata/.log` A/B 로 갈음한다.
