# DC-704 [Eclipse] 도구 실행 + 검증 통합

| 항목 | 내용 |
|---|---|
| Jira | DC-704 |
| 작성자 | 김현수 |
| 관련 PR | (미생성) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Phase 3 의 마지막 조각 — Eclipse 가 `tool_invoke` 를 내보내고 `tool_result` 를 채팅 버블로
되받는 경로 B(`✨ Run & Send to AI`) 전체를 검증한다.

계획 §5.2 의 항목 6·7 은 **이미 출하돼 있었다** — 항목 6(`invokeTool()`)은 DC-701 에서,
항목 7(feature.xml)은 DC-702 의 PoC 결론("추가하면 안 된다")대로 미반영이 정답이다.
DC-700·701·702·703 과 같은 패턴으로 본 건도 신규 구현이 아니라 검증이 됐고, 그 과정에서
**VSCode 레퍼런스와 어긋난 3건**을 고쳤다.

고정하려는 성질은 셋이다.

1. `tool_invoke` 봉투가 VSCode 와 **같은 자리에 같은 필드**를 싣는다 — Runtime 은 미지 필드를
   오류 없이 버리므로, 어긋나도 아무 신호가 나지 않는다.
2. 응답을 기다리는 요청은 **어떤 경로로 끝나든 반드시 끝난다** — 결과·에러·타임아웃·단절·
   채팅 전환 다섯 가지.
3. 결과 버블은 **자기 채팅에만** 붙는다.

## 2. 사전 조건

- Eclipse 2024-03 이상 + JDK 21, `com.skax.davis.ui` 플러그인 설치
- Runtime 기동 후 라이센스 인증·워크스페이스 등록 완료(채팅 입력이 활성 상태)
- 프로젝트 1개 이상 등록 — 경로 B 는 `tool_args.project` 로 프로젝트명을 보낸다
- 터미널 검증(TC-01)은 TM Terminal 번들이 있는 배포본에서만 내부 터미널로 열린다.
  미포함 배포본은 OS 네이티브 터미널로 폴백한다(DC-702 §4)

## 3. 테스트 케이스

계획 §7 검증 매트릭스 12케이스를 Eclipse 관점으로 옮긴 것이다(#13 은 Runtime frozen 번들
케이스라 제외).

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 경로 A 정상 | 워크스페이스 내 `ls -la` 코드블록 → `>_ Run` | validate=allow, 터미널 표시 + 명령 붙여넣기(실행은 사용자 Enter) | 정상 | High |
| TC-02 | 경로 B 정상 | 같은 블록 → `✨ Run & Send to AI` | validate=allow, `tool_invoke` 송신 → `tool_result` 수신 → 부모 턴 밑에 run_command 버블 소급 생성, 다음 LLM 턴에 결과 주입 | 정상 | High |
| TC-03 | 워크스페이스 밖 | `cat ~/.ssh/id_rsa` → 두 버튼 각각 | validate=deny, 에러 모달 표시, 실행·송신 없음 | 예외 | High |
| TC-04 | destructive 패턴 | `rm -rf /tmp/build` → `>_ Run` | validate=ask, 승인 모달에 사유 + 정책 출처(Layer 1/2) 표시 | 예외 | High |
| TC-05 | 승인 거부 | TC-04 모달에서 취소 | 붙여넣기 안 함, 추가 알림 없음 | 예외 | High |
| TC-06 | 승인 수락 | TC-04 모달에서 확인 | 터미널에 붙여넣기 진행 | 정상 | Mid |
| TC-07 | Plan 모드 | 모드를 plan 으로 전환 후 코드블록 확인 | 두 버튼 disabled + "Plan 모드에서는 명령 실행을 사용할 수 없습니다." 툴팁 | 경계 | High |
| TC-08 | Plan 모드 우회 | disabled 를 무시하고 `runCodeBlockCommand` 직접 호출 | 웹뷰 가드 토스트, 통과해도 `/validate` 가 deny (Runtime 이 모드 확인) | 예외 | High |
| TC-09 | session_id 누락 | Runtime 세션 미확립 상태에서 클릭 | `/validate` 400 → deny 폴백, 실행 없음 | 예외 | Mid |
| TC-10 | Runtime 미연결 | Runtime 중지 후 클릭 | "명령을 검증할 수 없어 실행하지 않았습니다" 모달, 실행 없음 | 예외 | High |
| TC-11 | 비-셸 언어 | `python` 코드블록 | Run 버튼 2종 미표시 (Copy 만) | 경계 | Mid |
| TC-12 | 이중 모달 없음 | ask 판정 명령을 `✨ Run & Send to AI` | IDE 사전 모달 없음(ADR-012 §3). Runtime 승인 카드 1회만 — **[R-1] 참조** | 경계 | High |

### 본 건에서 고친 3건의 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-13 | 승인 플래그 자리 | ask 판정 명령을 `✨ Run & Send to AI` 후 송신 원문 확인 | `data.tool_args.requires_runtime_approval = true` (VSCode 와 같은 자리). `data` 레벨에는 없다 | 회귀 | High |
| TC-14 | 전송 실패 즉시 통보 | 소켓이 닫힌 순간 `✨ Run & Send to AI` | 30초를 기다리지 않고 즉시 "명령을 Runtime에 전달하지 못했습니다" 모달. 중복 억제 키 즉시 해제 | 예외 | High |
| TC-15 | 결과 대기 중 채팅 전환 | `✨ Run & Send to AI` 직후 다른 채팅 열기 / 새 채팅 | 진행 중 요청 폐기 + "채팅이 전환되어 실행 결과를 표시할 수 없습니다" 토스트. 늦게 온 `tool_result` 가 새 채팅에 붙지 않는다. 전환 후 같은 명령 재실행 가능 | 예외 | High |

## 4. 엣지 케이스 · 회귀 포인트

- **봉투 필드의 "자리"** — Runtime `ToolInvokeData` 는 pydantic 기본값(`extra=ignore`)이라
  `data` 레벨의 미지 필드를 오류 없이 버린다. Eclipse 는 `requires_runtime_approval` 을 거기
  두고 있었다. 지금은 Runtime 이 이 플래그를 아예 읽지 않아 증상이 없지만, 게이트가 구현되는
  날 **Eclipse 만 신호가 닿지 않는데 아무 오류도 나지 않는다.** TC-13 이 이 자리를 고정한다.
- **호출자 맵 오염** — 플래그를 `tool_args` 에 넣으면서 호출자 맵을 복사한다. 복사하지 않으면
  같은 맵을 재사용하는 호출부에 키가 새어 나간다.
- **30초 상한의 오용** — 소켓이 닫혀 있으면 `sendMessageDirect` 는 메시지를 조용히 버린다.
  그때도 reqId 를 돌려주면 오지 않을 응답을 상한까지 기다린 뒤 "결과를 받지 못했습니다"로
  끝난다 — 원인이 단절임을 즉시 알 수 있는데 30초를 쓴다(TC-14).
- **채팅 전환** — 경로 B 의 결과 버블은 도착 시점에 **부모 턴 밑으로 소급 생성**되는데, 그
  부모 턴은 떠나온 채팅의 것이다. `RunAndSendTracker.clear()` 는 처음부터 "채팅 전환·연결
  끊김"용으로 쓰라고 문서화돼 있었지만 **호출부가 dispose 와 단절 두 곳뿐이라 채팅 전환에서는
  아무도 부르지 않았다.** 전환 판정 자체는 "이전 id 가 비어 있지 않고 다를 때" — 세션을 처음
  발급받는 흐름(새 채팅 정상 경로)을 전환으로 세면 매번 폐기 알림이 뜬다(TC-15).
- **회귀 주의** — `sendWebSocketMessage` 반환형이 `void → boolean` 으로 바뀌었다.
  기존 호출부는 반환값을 쓰지 않아 소스 호환이지만, 새 호출부는 버려졌는지 확인해야 한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-02 | `ui/chat/protocol/MessageFactoryToolInvokeTest::createsRuntimeToolInvokeEnvelope` |
| TC-02 | `ui/chat/protocol/ProtocolFixtureContractTest::validateC2SContract[tool.tool_invoke.c2s.json]` |
| TC-13 | `ui/chat/protocol/MessageFactoryToolInvokeTest::putsRuntimeApprovalFlagInsideToolArgs` |
| TC-13 | `ui/chat/protocol/MessageFactoryToolInvokeTest::alwaysSendsRuntimeApprovalFlagEvenWhenFalse` |
| TC-13 | `ui/chat/protocol/MessageFactoryToolInvokeTest::doesNotMutateCallerArguments` |
| TC-15 | `commands/RunAndSendTrackerTest::switchToAnotherChatDiscardsPendingRequests` |
| TC-15 | `commands/RunAndSendTrackerTest::switchToEmptyChatIdDiscardsPendingRequests` |
| TC-15 | `commands/RunAndSendTrackerTest::firstAssignmentIsNotASwitch` |
| TC-15 | `commands/RunAndSendTrackerTest::reassigningSameChatIdIsNotASwitch` |
| TC-15 | `commands/RunAndSendTrackerTest::clearReleasesKeysReservedBeforeBind` |

**TC-14 는 자동화 테스트가 없다.** 소켓 상태에 의존하는 `ChatWebSocketManager` 경로라
`WebSocketClient` 를 세우지 않고는 재현할 수 없다. TC-15 도 마찬가지로 **판정 규칙만**
(`RunAndSendTracker.isDiscardingSwitch`) 단위 테스트로 고정했고, 그 규칙을 부르는
`ChatContentView.applyChatSessionId` 는 SWT `Browser` 수명에 묶여 대상이 아니다
(AGENTS.md 함정 3 — 이 플러그인 테스트 879건 중 `BrowserFunction`/`Browser` 를 다루는 것이
하나도 없는 것과 같은 이유).

**뮤테이션 확인** — `requires_runtime_approval` 을 `data` 레벨로 되돌리면 TC-13 계열 3건이
정확히 실패한다(나머지 876건은 통과). 통과가 우연이 아님을 확인했다.

## 6. 검증 결과

### 자동화

| 대상 | 결과 |
|---|---|
| 플러그인 전체 (`mvn -pl davis-code-ide-plugin test`) | ✅ **879건 통과** (DC-703 시점 869건 + 신규 10건) |
| `MessageFactoryToolInvokeTest` | ✅ 6건 (기존 1 + 신규 5) |
| `RunAndSendTrackerTest` | ✅ 17건 (기존 12 + 신규 5) |
| `ProtocolFixtureContractTest` | ✅ 114건 — `tool.tool_invoke.c2s.json` 이 SKIP 에서 검증으로 전환됨 |

### 정적 검증 — feature.xml (계획 §5.2 항목 7)

DC-702 PoC 결론은 **"추가할 수 있지만 하면 안 된다"**(DC-450/DC-884 전례가 그대로 재현된다)
였다. 따라서 이 항목의 정답은 미반영이고, 아래를 실측해 확인했다.

| 확인 대상 | 결과 |
|---|---|
| `davis-code-ide-feature/feature.xml` | ✅ `com.skax.davis.ui` 단일 plugin — TM Terminal 없음 |
| `davis-code-ide-plugin/META-INF/MANIFEST.MF` `Require-Bundle` | ✅ 14개 번들 모두 Platform 기본 — `org.eclipse.tm.*` / `org.eclipse.terminal.*` 없음 |
| `EclipseCommandExecutor` 의 터미널 접근 | ✅ 전부 문자열 상수 + 리플렉션 (구 `org.eclipse.tm.terminal.view.ui` / 신 `org.eclipse.terminal.view.ui` 이중 네임스페이스). 컴파일 타임 의존 0 |

→ **변경 없음이 결론.** 번들이 없는 배포본에서도 설치가 막히지 않고 네이티브 터미널로 폴백한다.

### 미실시

| 항목 | 사유 |
|---|---|
| TC-01 ~ TC-12 Eclipse 실기동 수동 확인 | ⬜ IDE 실행 환경이 없어 실시하지 못함. **검증 담당자가 수행해야 한다** |
| 사내 파일럿 배포 + 피드백 수집 | ⬜ 배포 권한 밖 |

## 7. 경로 B 자체의 Runtime 측 결함 — 본 티켓 범위 밖

Eclipse 코드가 아니라 **경로 B 자체**의 문제이고 IDE 3종에 똑같이 나타난다.

### [R-1] `ask` 판정이 경로 B 에서 아무 승인 없이 실행된다 — TC-12 미충족 예상 (이월)

**신규 발견이 아니다.** DC-700 · DC-701 · DC-702 §8 "본 티켓 범위 밖으로 남는 것" 에 같은
항목이 이미 기록돼 있다("Runtime 계약 확정 후 3개 IDE 동기화 필요"). 본 건은 **세 티켓 연속
이월된 항목이 여전히 열려 있음을 재확인**한 것이다. 새 티켓 대신 에픽 이월 항목으로 추적한다.

`AgentOrchestrator.invoke_tool_externally()` 는 `evaluate_tool_permission()` 의 결과 중
**`deny` 만** 조기 반환하고 `ask` 는 그대로 실행으로 흘려보낸다. `ask` → HIL interrupt 는
`wrap_tool_call` 체인의 `tool_permission` 미들웨어에 있는데, 이 채널은 그 체인 밖이다.

경로 B 의 설계는 "IDE 는 사전 모달을 생략하고 Runtime 의 HIL 게이트에 위임"(ADR-012 §3)이다.
위임받는 쪽이 게이트를 걸지 않으므로 **ask 명령의 승인 지점이 어디에도 없다.** 경로 A(터미널)는
IDE 가 직접 모달을 띄우므로 해당 없다.

`requires_runtime_approval` 은 이 게이트에 쓰라고 IDE 3종이 모두 보내고 있지만 Runtime 코드
어디에서도 읽지 않는다(`grep -rn requires_runtime_approval src/` → 0건).

- 위치: `davis-code-runtime/src/app/agent/orchestrator.py` `invoke_tool_externally()`
- 확인: TC-12 를 실기동으로 먼저 확인할 것. 승인 카드가 뜨지 않고 바로 실행되면 이 건이다.

### [R-2] `run_command` 의 `ToolRuntime` 주입 여부 미검증 — TC-02 의 선결 확인 사항 (신규)

R-1 과 달리 기존 문서 어디에도 기록이 없다. 후속 티켓이 필요한 쪽은 이 건이다.

`invoke_tool_externally()` 는 `_EXTERNAL_RUNTIME_INJECT_TOOLS = {"get_job_output", "kill_job"}`
에 든 도구에만 합성 `ToolRuntime` 을 주입한다. `run_command` 는 목록에 없고, 그 함수는
첫 인자로 `runtime: ToolRuntime[AgentRuntimeContext]` 를 받아 `resolve_workspace(runtime)` 을
호출한다. 주입이 없으면 `denied=true` 로 끝난다.

Runtime 단위 테스트(`tests/unit/websocket/test_tool_invoke.py`)는 `invoke_tool_externally` 를
통째로 mock 하므로 **이 지점이 실행된 적이 없다.** LangChain 이 `ainvoke(config=...)` 에서
자체 주입을 해 주는지에 달려 있어 정적으로 단정할 수 없다.

- 확인: **TC-02 를 제일 먼저 돌릴 것.** 결과 버블이 실패로 채워지면 이 건이다.
- 위치: `davis-code-runtime/src/app/agent/orchestrator.py:397` 및 `tools/run_command.py:267`
