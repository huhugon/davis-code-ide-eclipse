# DC-702 코드 블록 실행 정상화 — 터미널 네임스페이스 · 폴백 계약 · 프로젝트 해석 · `/validate` 파싱 · `tool_invoke` 수명 (Eclipse 측)

| 항목 | 내용 |
|---|---|
| Jira | DC-702 |
| 작성자 | 김현수 |
| 관련 PR | 본 PR (IntelliJ 선행: DC-700 · DC-701 / VSCode 정본) |
| 대상 컴포넌트 | eclipse (Java) |

## 1. 개요

DC-702 는 Phase 3 착수 전 TM Terminal 의존을 검증하는 티켓이나, Phase 3 본 작업이 DC-1070(#253)에 이미 들어가 있어 **출하된 구현의 전제 검증**이 됐다. 검증 과정에서 Eclipse 코드 블록 실행(ADR-012 경로 A/B)의 결함 다섯을 찾아 함께 고쳤다.

본 문서는 **세 작업 단위**를 함께 다룬다. 셋 다 같은 기능(코드 블록 `>_ Run` / `✨ Run & Send to AI`)의 서로 다른 결함이고 한 PR 로 나간다.

| 단위 | 내용 | 원본 |
|---|---|---|
| **A. DC-702 본체** | 신 네임스페이스 지원 · 폴백 계약 통일 · 프로젝트 해석 | 본 티켓 |
| **B. DC-700 대응** | `/validate` 응답 엄격 파싱 + `reason` 기반 승인 모달 | DC-700(IntelliJ)이 고친 것과 **동일 결함이 Eclipse 에 잔존** |
| **C. DC-701 대응** | `tool_invoke` 30초 상한 + 취소·에러 경로 해제 | DC-701(IntelliJ) 동일. **Eclipse 고유 경로 1건 추가** |

보장해야 할 핵심 동작.

1. **구·신 두 네임스페이스 모두에서** Eclipse 통합 터미널이 열린다. TM Terminal 이 Platform 으로 이관되며 심볼릭명에서 `tm.` 이 빠졌고(2025-12 부터 구 ID 소멸), 구 ID 만 찾던 코드는 신규 Eclipse 에서 터미널이 설치돼 있는데도 네이티브 폴백으로 조용히 강등됐다.
2. **폴백이 명령을 실행하지 않는다.** 세 플랫폼 모두 "클립보드 적재 + 빈 터미널 + 안내" 로 통일한다. Runtime 이 `ide_terminal` 채널의 워크스페이스 경계를 완화하는 근거가 *"엔터 없이 붙여넣기만 되므로 직접 실행이 아니다"* 이므로, 폴백이 실행해 버리면 그 전제가 무너진다.
3. **명령이 사용자가 편집 중인 프로젝트에서 실행된다.**
4. **검증 실패는 안전한 쪽(deny)으로 떨어진다.** `reason` 을 파싱하지 않아 `{"decision":"allow"}` 같은 계약 위반 응답도 통과시키던 fail-open 을 닫는다.
5. **어떤 경로로 끝나든 `tool_invoke` 추적이 풀린다.** 안 풀리면 그 명령은 세션 내내 재실행이 막힌다.

## 2. 사전 조건

**환경**

- Eclipse **2025-12 이상**(신 네임스페이스 `org.eclipse.terminal.*`) — TC-01 · TC-04 검증용
- Eclipse **2023-12 ~ 2025-09**(구 네임스페이스 `org.eclipse.tm.terminal.*`) — TC-02 회귀 확인용
- JDK 21 (Eclipse 2025-12 이상 요구), 플러그인 컴파일 타깃은 JavaSE-11
- Runtime 연결 + 라이센스 인증 완료 (`>_ Run` 은 실행 직전 `POST /api/runtime/command/validate` 를 호출한다)

**플러그인 기동 방법 — 둘 중 하나**

- PDE runtime workbench: 세 프로젝트 import 후 `davis-code-ide-plugin` → `Run As` → `Eclipse Application`
- p2 CLI 설치:
  ```
  eclipsec.exe -application org.eclipse.equinox.p2.director -noSplash ^
    -repository file:/<update-site>/target/repository ^
    -installIU com.skax.davis.feature.feature.group
  ```

> **GUI 설치 대화상자(`Help > Install New Software`)를 쓰지 않는다.** 기본 체크된 *"Contact all update sites during install to find required software"* 가 켜져 있으면 p2 가 플러그인 설치를 빌미로 무관한 플랫폼 IU 를 함께 올린다. 실측에서 `ch.qos.logback.core` 만 1.5.34 → 1.6.3 으로 올라가고 `classic` 은 1.5.34 에 남아 `spifly → jsvg → swt.svg → JFace` 연쇄가 끊겨 **IDE 가 기동 불가**가 됐다(설치본 2개에서 재현). 꼭 GUI 를 써야 하면 그 체크를 해제한다.

**워크스페이스**

- **프로젝트 2개 이상**(예: `test-a`, `test-b`) — 빈 `General > Project` 로 충분하다
- **두 번째 프로젝트(`test-b`)의 파일을 에디터에 열어둔 상태** — TC-04 는 이 조건이 없으면 판정 불가
- PDE 샌드박스는 워크스페이스가 호스트와 별개(`…/runtime-EclipseApplication`)이고 **설정 영역도 분리**돼 있다. Runtime 연결·라이센스를 샌드박스에서 다시 설정해야 한다

**채팅 유도**

버튼은 코드블록 언어가 `bash`/`sh`/`shell`/`zsh`/`fish`/`powershell`/`ps1`/`cmd`/`bat` 일 때만, **스트리밍이 끝난 뒤** 붙는다. 예: `ipconfig 명령어를 bash 코드블록 하나로만 출력해줘. 설명은 생략.`

## 3. 테스트 케이스

### 3.1 A. 터미널 네임스페이스 · 폴백 · 프로젝트 해석 (DC-702 본체)

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 신 네임스페이스에서 통합 터미널 열림 | 1. Eclipse 2025-12+ 기동<br>2. 셸 코드블록 생성<br>3. `>_ Run` 클릭 | **Eclipse 터미널 뷰**가 열리고 명령이 입력됨. 로그에 `Platform terminal opened: workDir=…` | 정상 | High |
| TC-02 | 구 네임스페이스 회귀 없음 | Eclipse 2023-12~2025-09 에서 TC-01 과 동일 | **Eclipse 터미널 뷰** 열림. 로그에 `Legacy terminal opened: …` | 회귀 | High |
| TC-03 | Enter 없이 붙여넣기만 | TC-01 수행 후 터미널 관찰 | 명령이 입력만 되고 **실행되지 않음** | 정상 | High |
| TC-04 | 편집 중인 프로젝트에서 열림 | 1. `test-a`·`test-b` 생성<br>2. **`test-b`** 파일을 열어둠<br>3. `>_ Run` | 터미널 cwd 가 **`test-b`**. `test-a`(첫 프로젝트)면 실패 | 정상 | High |
| TC-05 | 프로젝트 없음 가드 | 프로젝트 0개 워크스페이스에서 `>_ Run` | `"명령을 실행할 프로젝트를 찾을 수 없습니다."` 경고, 터미널 미개방 | 예외 | Mid |
| TC-06 | 터미널 미탑재 시 폴백 | 터미널 번들이 없는 Eclipse 에서 `>_ Run` | OS 기본 터미널이 작업 디렉터리에서 열리고 **명령은 클립보드에만**. 안내 다이얼로그 표시 | 예외 | High |
| TC-07 | 폴백 argv 에 명령 미포함 (Linux) | `NativeTerminalCommands.linuxCandidates()` argv 검사 | 어떤 후보에도 사용자 명령·`bash`·`-c`·`-e`·`--` 없음 | 회귀 | High |
| TC-08 | 폴백이 작업 디렉터리 전달 (macOS) | `NativeTerminalCommands.mac()` argv 검사 | argv 에 작업 디렉터리 포함, 사용자 명령 미포함 | 회귀 | High |
| TC-09 | 폴백 argv 에 명령 미포함 (Windows) | `NativeTerminalCommands.windows()` argv 검사 | `cmd.exe` 만, 사용자 명령 미포함 | 회귀 | Mid |
| TC-10 | 터미널 탭 재사용 | TC-01 후 같은 코드블록 `>_ Run` 재클릭 | 새 탭을 만들지 않고 기존 탭에 붙여넣음 | 경계 | Mid |
| TC-11 | 설치 차단 위험 없음 | 빌드 산출물의 `MANIFEST.MF` · `feature.xml` 확인 | 터미널 관련 `Require-Bundle`/`Import-Package`/feature 항목 **추가 0** | 회귀 | High |

### 3.2 B. `/validate` 엄격 파싱 · 승인 모달 (DC-700 대응)

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-12 | `reason`·`message` 누락 응답 | Runtime 이 `{"decision":"allow"}` 반환 | **deny 폴백** (`reason.type = default`). 예전에는 allow 로 통과했다 | 예외 | High |
| TC-13 | `reason` 만 누락 | `{"decision":"allow","message":"ok"}` | deny 폴백 | 예외 | High |
| TC-14 | 미지의 `reason.type` | `{"reason":{"type":"bogus"},…}` | deny 폴백 | 예외 | High |
| TC-15 | `message` 가 문자열 아님 | `{"message":42,…}` | deny 폴백 | 예외 | Mid |
| TC-16 | 계약 준수 allow | `{"decision":"allow","reason":{"type":"default"},"message":""}` | allow, `reason.type = default` | 정상 | High |
| TC-17 | `safetyCheck` 사유 매핑 | `reason.type=safetyCheck`, `safety_check=destructive_command` | `getSource()` = `safetyCheck`, 안전 점검 값 보존 | 정상 | High |
| TC-18 | `rule` 사유 매핑 | `reason.type=rule`, `rule.source=project` | `getSource()` = **`project`**(룰의 source). VSCode `reasonSource` 규칙과 동일 | 정상 | High |
| TC-19 | 승인 모달에 정책 출처 표시 | `ask` 판정 명령에 `>_ Run` | 모달에 사유 + `정책 출처: …` + `안전 점검: …` + 명령 + Enter 안내 | 정상 | High |
| TC-20 | deny 사유 표시 | `cat ~/.ssh/id_rsa` 코드블록에서 `>_ Run` | 차단 사유가 다이얼로그로 표시되고 터미널 미개방 | 예외 | Mid |

### 3.3 C. `tool_invoke` 수명 관리 (DC-701 대응)

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-21 | 중복 클릭 억제 | 같은 코드블록의 `✨ Run & Send to AI` 를 연속 2회 클릭 | 두 번째에 `"이미 실행 중인 명령입니다."` 경고, 재전송 없음 | 정상 | High |
| TC-22 | 정상 완료 후 재실행 가능 | `✨` → 결과 수신 → 같은 명령 `✨` 재클릭 | 정상 재실행. 타임아웃 리스너 미발화 | 정상 | High |
| TC-23 | **취소 후 재실행** (Eclipse 고유) | 1. 스트리밍 중 `✨` 클릭<br>2. 즉시 중단(ESC/정지)<br>3. 같은 명령 `✨` 재클릭 | **재실행됨.** 수정 전에는 `shouldDropStreamChunk()` 가 `tool_result` 를 `completeRunAndSend()` 이전에 잘라내 **세션 내내 잠김** | 회귀 | High |
| TC-24 | 에러 응답 시 해제 | Runtime 이 `tool/error` 반환 | 추적 해제 + 로그 기록. 같은 명령 재실행 가능 | 예외 | High |
| TC-25 | 30초 상한 | Runtime 이 결과·에러 모두 미전송 | 30초 뒤 추적 해제 + 사용자 알림 1회. 재실행 가능 | 예외 | High |
| TC-26 | 늦은 결과 무시 | 상한 초과 후 `tool_result` 도착 | 중복 처리 없음(리스너 요청당 최대 1회) | 경계 | Mid |
| TC-27 | 전송 중 채팅 전환 | `tryBegin()` 과 `bind()` 사이에 `clear()` | `bind()` 가 false 반환, **타이머 미예약**. 30초 뒤 엉뚱한 알림이 뜨지 않음 | 경계 | High |
| TC-28 | 무관한 `replyTo` 무시 | 일반 채팅 턴의 에러 수신 | 남의 추적을 건드리지 않음 | 경계 | Mid |
| TC-29 | 명령에 `:` 포함 | 키 `proj:git log --format=%H:%s` | 첫 `:` 만 프로젝트 구분자. 명령이 잘리지 않음 | 경계 | Mid |
| TC-30 | 상한값 정본 일치 | `RunAndSendTracker.DEFAULT_TIMEOUT_MS` | **30,000ms** — VSCode `TOOL_INVOKE_TIMEOUT_MS` 와 동일 | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

**2025-09 전환 릴리스** — 구·신 번들이 **둘 다 존재**한다. 코드는 `구 → 신` 순으로 해석하므로 이 릴리스에서는 구 경로를 탄다(TC-02 와 동일 동작). 의도된 우선순위다.

**구 경로 무변경 원칙** — 이미 운영에서 동작하는 2024-12 이하 환경에 회귀를 만들지 않으려고, 구 경로는 형태를 바꾸지 않았다(`TerminalService` protected 리플렉션 유지). 신 경로만 공개 OSGi 서비스(`ILauncherDelegateManager` · `ITerminalConsoleViewManager`)로 새로 썼다. TC-02 가 이 원칙의 안전망이다.

**feature.xml 에 터미널을 넣지 않는다** — DC-450 / DC-884 전례. `version="0.0.0"` 으로 넣어도 Tycho 가 빌드 시점 정확 버전으로 고정해 다른 Eclipse 에서 *conflicting dependency* 로 설치 자체가 막힌다. 터미널은 릴리스마다 버전이 다르고(4.11.300 / .500 / .700 / .800 / 소멸) 2025-12 이상에는 그 IU 가 저장소에 아예 없어, 빌드 타깃(2023-12)이 고정한 값은 **영원히 만족될 수 없다**. 그래서 런타임 리플렉션만 쓴다 — TC-11 이 이 결정을 고정한다.

**Linux 폴백 자동실행 재발** — 예전 폴백은 `{"gnome-terminal", …, "--", "bash", "-c", command + "; exec bash"}` 로 명령을 **즉시 실행**했다. `ide_terminal` 채널의 정책 완화 전제를 정면으로 어기는 동작이다. TC-07 이 셸 실행 토큰(`bash`/`-c`/`-e`/`-x`/`--`)의 재유입을 차단한다. **Linux 사용자 체감상 회귀**이므로 릴리스 노트에 명시가 필요하다 — 지금까지 클릭하면 실행되던 것이 안 된다.

**macOS 폴백 명령 유실 재발** — `setSwtClipboard(command)` 가 `if (isWindows())` 안에만 있어 macOS 는 명령을 어디에도 쓰지 않았다. 빈 터미널만 뜨고 안내도 로그 경고도 없는 **무언의 실패**였다. TC-08 이 작업 디렉터리 전달을, TC-06 이 안내 표시를 확인한다.

**프로젝트 해석의 성질** — `PlatformUI.getWorkbench().getActiveWorkbenchWindow()` 는 UI 스레드가 아니면 **예외가 아니라 조용히 `null`** 을 반환한다(Platform 사양, `Workbench.java` 의 *"Return null if called from a non-UI thread"*). 코드 블록 실행은 `RunCodeCommandFunction` 이 띄운 워커 스레드에서 들어오므로(BrowserFunction 이 UI 스레드를 3초간 붙잡지 않게 한 결과) `resolve()` 를 UI 스레드로 올려야 한다. `EditorInfoExtractor` 를 전역으로 고치면 채팅 컨텍스트 수집 전체가 영향권이라 `ActiveProjectResolver` 만 좁게 고쳤다 — 다른 호출자(`ChatWebSocketManager.sendChatMessage`)는 이미 UI 스레드다.

**fail-open 의 성질** — 예전 파서는 `decision` 값만 보고 통과시켰다. VSCode `parseDecision()` 은 `reason`·`message` 타입까지 검사해 malformed 를 deny 로 떨어뜨린다. **검증 실패가 안전한 쪽이 아니라 위험한 쪽으로 떨어지고 있었다.** TC-12~TC-15 가 이 기준을 고정한다.

**`reason` 이 필요한 이유는 모달 표시만이 아니다** — ADR-012 §결정 0 이 정책을 두 Layer 로 나눠 놓았고 **사용자가 취할 액션이 다르다**. `rule`/`mode`/`default` 는 Layer 1(운영 정책, admin 에서 조정 가능), `safetyCheck` 는 Layer 2(코드 박제, 어떤 룰로도 못 풂). 출처를 감추면 사용자가 둘을 구분할 수 없어 admin 문의가 헛돈다.

**취소 드롭 경로는 Eclipse 고유다** — `shouldDropStreamChunk()` 가 `TOOL_CALL` 을 `completeRunAndSend()` **호출 이전에** 잘라낸다. `streamCancelled` 는 다음 `STREAM_START` 에서만 리셋되는데 `Run & Send to AI` 는 `STREAM_START` 를 만들지 않으므로, 취소 후에는 도착한 `tool_result` 가 통째로 버려지고 30초 상한도 이미 취소돼 **아무도 키를 풀어주지 않는다**. IntelliJ DC-701 에는 없던 경로다 — TC-23.

**빌드 시 `-implicit:none`** — 클래스패스 jar 안에 `.java` 가 들어 있는 번들(예: `org.osgi.service.prefs`)이 있어, 이 플래그 없이 `javac` 하면 **남의 클래스가 산출물에 섞인다**. 실측에서 `org/osgi/service/prefs/` 2개가 딸려 들어왔다.

**미검증으로 남는 것 (TC-19)** — `>_ Run` 경로에서 `ask` 판정이 사실상 나오지 않아 승인 모달을 실기동으로 볼 수 없다. Runtime 이 `ide_terminal` 채널의 Layer 2 ask 승격을 완화로 스킵하기 때문이며, **IDE 결함이 아니라 ADR-012 와 정책 구현의 불일치**다(DC-700 에서 규명, `/validate` 라우터가 `policy_provider` 미전달 — DC-692 대기).

**본 PR 범위 밖** — 경로 B 의 `ask` 무승인 실행은 Runtime 문제다. `invoke_tool_externally()` 가 `deny` 만 막고 `ask` 는 그대로 실행하며(그래프 밖 실행이라 interrupt 미적용), Eclipse 가 보내는 `requires_runtime_approval` 은 `ToolInvokeData` 에 필드가 없어 무시된다. VSCode 는 `tool_args` 안, Eclipse 는 `data` 직속으로 **위치도 서로 다르다**. Runtime 계약 확정 후 3개 IDE 동기화 필요.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-07 | `NativeTerminalCommandsTest::linuxCandidatesCarryNoCommand`<br>`NativeTerminalCommandsTest::linuxCandidatesHaveNoShellExecutionFlags`<br>`NativeTerminalCommandsTest::linuxCandidatesAreProbedInOrderAndNonEmpty` |
| TC-08 | `NativeTerminalCommandsTest::macArgvOpensWorkingDirectoryAndCarriesNoCommand` |
| TC-09 | `NativeTerminalCommandsTest::windowsArgvCarriesNoCommand` |
| TC-12 | `CommandValidatorTest::deniesWhenReasonAndMessageAreMissing` |
| TC-13 | `CommandValidatorTest::deniesWhenReasonIsMissing` |
| TC-14 | `CommandValidatorTest::deniesWhenReasonTypeIsUnknown` |
| TC-15 | `CommandValidatorTest::deniesWhenMessageIsNotAString` |
| TC-16 | `CommandValidatorTest::acceptsContractCompliantAllow` |
| TC-17 | `CommandValidatorTest::mapsSafetyCheckReasonAndExposesItAsSource`<br>`CommandApprovalTextTest::safetyCheckReasonExposesLayer2Source` |
| TC-18 | `CommandValidatorTest::mapsRuleReasonAndUsesRuleSourceAsSource`<br>`CommandApprovalTextTest::ruleReasonShowsRuleSourceAndId`<br>`CommandApprovalTextTest::ruleWithBlankSourceFallsBackToType` |
| TC-19 | `CommandApprovalTextTest::plainMessageCarriesReasonSourceCommandAndEnterNotice`<br>`CommandApprovalTextTest::modeReasonShowsPermissionMode`<br>`CommandApprovalTextTest::reasonMessageFallsBackWhenRuntimeSentBlank`<br>`CommandApprovalTextTest::blankOptionalFieldsAreOmitted` (문구 조립만. 실제 모달 표시는 수동) |
| TC-21 | `RunAndSendTrackerTest::duplicateBeginIsRejectedUntilCompleted` |
| TC-22 | `RunAndSendTrackerTest::completeReturnsKeyAndContext`<br>`RunAndSendTrackerTest::completeCancelsTheTimeoutSoListenerNeverFires` |
| TC-23 · TC-24 | `RunAndSendTrackerTest::completeReturnsKeyAndContext` (해제 계약). 드롭·에러 경로의 **배선**은 수동 |
| TC-25 | `RunAndSendTrackerTest::timeoutReleasesKeyAndNotifiesOnce` |
| TC-26 | `RunAndSendTrackerTest::lateResultAfterTimeoutIsIgnored` |
| TC-27 | `RunAndSendTrackerTest::bindRefusesWhenClearHappenedBetweenBeginAndBind`<br>`RunAndSendTrackerTest::clearCancelsPendingTimeoutsWithoutNotifying`<br>`RunAndSendTrackerTest::bindRejectsBlankReqIdSoNoOrphanTimerIsLeft`<br>`RunAndSendTrackerTest::abandonReleasesKeyWhenSendNeverHappened` |
| TC-28 | `RunAndSendTrackerTest::unknownReqIdIsNotTreatedAsRunAndSend` |
| TC-29 | `RunAndSendTrackerTest::commandExtractionHandlesProjectlessAndColonBearingCommands` |
| TC-30 | `RunAndSendTrackerTest::defaultTimeoutMatchesVsCodeReference` |

TC-01 · TC-02 · TC-10 은 실제 Eclipse OSGi 런타임의 터미널 번들이 필요해 단위 테스트로 덮지 않는다. 대신 **설치본 실물 jar 를 `javap` 로 열어 리플렉션 대상 시그니처를 전수 대조**했다.

| 대상 | 구(`…tm.terminal.view.ui` 4.11.500) | 신(`…terminal.view.ui` 1.1.100) |
|---|---|---|
| 번들 존재 | ✅ | ✅ |
| 커넥터 생성 | `protected TerminalService.createTerminalConnector(Map)` | `ILauncherDelegate.createTerminalConnector(Map)` (공개) |
| 매니저 획득 | `ConsoleManager.getInstance()` static | `ITerminalConsoleViewManager` OSGi DS 서비스 |
| 콘솔 열기 | `CTabItem openConsole(String,String,String,String,…)` | `Widget openConsole(TerminalViewId,String,String,…)` |
| 붙여넣기 | `ITerminalViewControl.pasteString(String)` | 동일 |
| 프로퍼티 키 | `delegateId`/`title`/`encoding`/`process.working_dir`/`terminal.forceNew` | 동일 |
| delegate id | `org.eclipse.tm.terminal.connector.local.launcher.local` | `org.eclipse.terminal.connector.local.launcher.local` |

TC-04 · TC-05 는 SWT Display 와 워크스페이스가 필요해 수동 검증 대상이다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-07 ~ TC-09 | ✅ Pass | 유닛 5건 |
| TC-11 | ✅ Pass | `MANIFEST.MF` · `feature.xml` diff 0. 신규 사용 클래스(`BundleContext`·`FrameworkUtil`·`ServiceReference`)도 기존에 쓰던 `org.osgi.framework` 와 같은 패키지라 **새 패키지 의존 0** |
| TC-12 ~ TC-18 | ✅ Pass | 유닛 7건 (`CommandValidatorTest`) + 사유 매핑 |
| TC-21 · TC-22 · TC-25 ~ TC-30 | ✅ Pass | 유닛 12건 (`RunAndSendTrackerTest`) |
| TC-19 | ⚠️ 부분 | 문구 조립은 유닛 통과. **모달 실기동은 `ask` 미재현으로 불가** — §4 참조 |
| TC-01 ~ TC-06, TC-10, TC-20, TC-23, TC-24 | ⬜ 미실시 | 실기동 필요 |

**빌드·유닛 전체**

| 항목 | 결과 |
|---|---|
| main 291파일 `javac` (`-Xlint:all`, Java 11 타깃) | 에러 0 — 경고는 기존 `new URL(String)` deprecation 2건뿐 |
| 전체 유닛 | **821 / 821 통과, 실패 0** (기존 793 → **+28**) |

신규 유닛 28건 내역: `NativeTerminalCommandsTest` 5 · `CommandApprovalTextTest` 9 · `RunAndSendTrackerTest` 12 · `CommandValidatorTest` +7(기존 3 유지)

> CI 원본 게이트(`mvn clean verify -B`)는 로컬 `~/.m2` 에 2023-12 타깃 플랫폼 p2 캐시가 없어 미실시. `javac` 전체 컴파일 + JUnit Platform Launcher 직접 실행으로 대체했다. **PR 전 CI 원본 명령 재확인 필요.**
