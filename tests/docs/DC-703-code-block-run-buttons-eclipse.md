# DC-703 [Eclipse] 코드 블록 두 버튼 UI

| 항목 | 내용 |
|---|---|
| Jira | [DC-703](https://jira/browse/DC-703) |
| 작성자 | 김현수 |
| 관련 PR | #(미정) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

셸 코드 블록의 두 실행 액션(`>_ Run` = 터미널 붙여넣기, `✨` = Run & Send to AI)이 ADR-012 §결정 3의 사전 검증 절차를 지키는지 확인한다. 두 버튼 모두 실행 전 `POST /api/runtime/command/validate` 를 통과해야 하고, `deny` 는 차단, `ask` 는 승인 절차를 거쳐야 하며, 검증에 실패하면 실행하지 않아야 한다(fail-close).

계획 §5.2 작업 항목 8개 중 **7개는 DC-1070(PR #253, 2026-07-08)에서 이미 출하돼 있었다.** 본 티켓의 신규 구현은 항목 5(비동기 처리) 하나이며, 검증 과정에서 드러난 UI 피드백·수명 관리 결함 3건을 함께 고쳤다. DC-700·DC-701·DC-702와 같은 패턴이다.

**본 티켓 변경 범위**

| # | 내용 | 티켓 항목 |
|---|---|---|
| ① | 클릭당 `new Thread` → Eclipse `Job` (플랫폼 워커 풀) | 항목 5 |
| ② | 중복 클릭 시 무표시 → 웹뷰 토스트 | 범위 밖 |
| ③ | 검증 중 뷰가 닫히면 결과를 적용하지 않음 | 범위 밖 |
| ④ | 검증 중 Runtime 세션 교체 시 판정 폐기 | 범위 밖 |

## 2. 사전 조건

- Eclipse 2023-12 이상(구 `org.eclipse.tm.terminal.*`) 또는 2025-12 이상(신 `org.eclipse.terminal.*`), JDK 21
- 플러그인 기동: `Debug As → Eclipse Application`(런타임 워크벤치) 또는 `build-local.cmd` 로 빌드해 p2 설치
  - 설치본으로 검증할 때는 `configuration/org.eclipse.equinox.simpleconfigurator/bundles.info` 의 `com.skax.davis.ui` qualifier 로 실제 로드 버전을 확인한다(About 화면은 p2 half-install 시 구버전을 감춘다)
- Runtime 연결 + 워크스페이스 등록 완료(상태줄 연결됨)
- 채팅 응답에 셸 코드 블록(` ```bash ` 등)이 있을 것
- **TC-03~05 재현 전용 조건**: `/validate` 는 정상 시 P95 50ms 라 3초 창을 손으로 맞출 수 없다. Runtime `app/api/runtime/command.py` 의 `validate_command` 첫 줄에 `await asyncio.sleep(1.5)` 를 임시로 넣는다. Eclipse read timeout 이 2초이므로 **2초 이상은 넣지 않는다** — deny 폴백으로 빠져 정작 볼 경로를 안 탄다. 검증 후 반드시 제거한다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 터미널 붙여넣기 | 1. ` ```bash ` 블록에서 `>_ Run` 클릭 | IDE 내부 터미널이 열리고 명령이 **Enter 없이** 붙여넣어짐. 실행은 사용자가 Enter | 정상 | High |
| TC-02 | Run & Send to AI | 1. 같은 블록에서 `✨` 클릭 | Runtime `run_command` 실행 후 결과가 **클릭한 블록의 턴**에 도구 버블로 부착 | 정상 | High |
| TC-03 | 중복 클릭 | 1. 지연 적용<br>2. 같은 블록 `>_ Run` 을 1.5초 안에 두 번 클릭 | 두 번째 클릭에 토스트 **"이미 검증 중인 명령입니다."** 표시, 명령은 1회만 처리 | 경계 | Mid |
| TC-04 | 검증 중 뷰 닫기 | 1. 지연 적용<br>2. `>_ Run` 클릭 후 1.5초 안에 채팅 뷰 닫기 | 모달이 뜨지 않고 터미널에도 붙지 않음. 로그 `검증 중 뷰가 닫혀 실행을 중단한다` | 예외 | Mid |
| TC-05 | 검증 중 세션 교체 | 1. 지연 적용<br>2. `>_ Run` 클릭 후 1.5초 안에 Runtime 연결 끊기/재연결 | 실행하지 않고 **"명령을 검증할 수 없어 실행하지 않았습니다..."** 표시. 로그 `Runtime 세션이 바뀌어 판정을 폐기한다` | 예외 | High |
| TC-06 | Runtime 미연결 | 1. Runtime 중지<br>2. `>_ Run` 클릭 | 검증 실패 → deny 폴백. 실행 안 함 | 예외 | High |
| TC-07 | deny 판정 | 1. `cat ~/.ssh/id_rsa` 블록에서 `>_ Run` | 실행 차단 + 사유 표시(`safetyCheck`/`sensitive_file`) | 예외 | High |
| TC-08 | ask 판정 — 거부 | 1. `rm -rf /tmp/build` 블록에서 `>_ Run`<br>2. 승인 모달에서 **아니오** | 터미널에 붙여넣지 않음 | 예외 | High |
| TC-09 | ask 판정 — 승인 | TC-08 에서 **예** 선택 | 터미널에 붙여넣기 진행 | 정상 | Mid |
| TC-10 | 연타 시 스레드 상한 | 1. 서로 다른 셸 블록 10개를 빠르게 클릭 | 스레드가 무제한 증가하지 않음(Job 풀). 검증이 직렬화되지 않아 두 번째 클릭이 첫 번째를 기다리지 않음 | 회귀 | Mid |
| TC-11 | Plan 모드 | 1. Plan 모드로 전환 | 두 버튼 disabled + 툴팁 "Plan 모드에서는 명령 실행을 사용할 수 없습니다." | 회귀 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **Enter 를 붙이지 않는 것은 UX 취향이 아니라 정책의 전제다.** Runtime 이 `ide_terminal` 채널의 워크스페이스 경계 거부를 완화하는 근거가 "엔터 없이 붙여넣기만 되므로 직접 실행이 아니다" 이다. `pasteString` 을 `sendCommandToExecute` 류로 바꾸면 정책 전제가 깨진다.
- **Job 에 스케줄링 룰을 주면 안 된다.** 룰을 걸거나 단일 스레드 실행기로 바꾸면 검증이 직렬화돼, 코드 블록 두 개를 연달아 누를 때 두 번째가 첫 번째의 3초를 기다린다. 필요한 것은 스레드 상한이지 직렬화가 아니다(TC-10).
- **`ChatContentView.runAndSendScheduler` 를 검증에 재사용하면 안 된다.** 경로 B 의 30초 상한을 지키는 단일 스레드 스케줄러다. 3초 블로킹 HTTP 를 얹으면 그 상한이 밀린다.
- **중복 억제 창의 길이는 `/validate` 응답 시간과 같다.** 정상 Runtime 이면 ~50ms 라 TC-03 은 지연 없이는 재현되지 않는다. 반대로 Runtime 이 느릴수록 사용자가 연타할 확률이 높아 이 경로를 탄다.
- **연타 시 명령이 누적 붙여넣기 된다.** Enter 를 붙이지 않으므로 세 번 누르면 터미널 입력줄이 `ipconfigipconfigipconfig` 가 된다. 세 IDE 공통이며 버튼 pending 표시(미구현)로 해소될 성질이다.
- **터미널 번들 활성화 실패는 우리 코드로 못 막는다.** `org.eclipse.terminal.view.ui` 의 activator 가 `PlatformUI.getWorkbench()` 를 호출해, Workbench 생성 전에 활성화되면 `IllegalStateException` 으로 죽고 그 세션 내내 복구되지 않는다. 이 경우 OS 터미널 폴백 모달이 뜬다. 런타임 워크벤치에서 관측됐고, "Clear the configuration area" 후 재기동하면 정상화된 사례가 있다. 원인 특정은 미완이며 폴백 모달에 안내 문구를 넣는 완화책이 후속 과제다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-05, TC-06 | `src/test/java/com/skax/davis/commands/CommandValidatorTest.java` |
| TC-07, TC-08 | `src/test/java/com/skax/davis/commands/CommandApprovalTextTest.java` (모달 문구·정책 출처 조립) |
| TC-02 | `src/test/java/com/skax/davis/commands/RunAndSendTrackerTest.java` (중복 억제·30초 상한·해제) |
| TC-01 | `src/test/java/com/skax/davis/commands/NativeTerminalCommandsTest.java` (폴백 명령 조립) |
| — | `src/test/java/com/skax/davis/commands/CommandValidationDecisionTest.java` |

본 티켓의 신규 코드(Job 전환, 토스트, 뷰 생존 가드)는 **자동화 테스트가 없다.** `BrowserFunction`·SWT `Browser` 수명에 의존해 헤드리스 단위 테스트로 덮을 수 없다(AGENTS.md 함정 3). 이 플러그인 전체 테스트 869건 중 `BrowserFunction` 을 다루는 것이 하나도 없는 것과 같은 이유다.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 | ✅ Pass | 런타임 워크벤치 실기동. 로그 `Platform terminal opened` → `Reused terminal, pasted (no Enter): ipconfig` |
| TC-02 ~ TC-11 | ⬜ 미실시 | 실기동 미검증 |
| 자동화 전체 | ✅ Pass | `mvnw -pl davis-code-ide-plugin test` — 869건 통과 |

**미검증 범위를 명시한다.** 확인된 것은 컴파일, 기존 자동화 869건 무회귀, TC-01 실기동 셋이다. TC-03~05 는 `/validate` 지연 주입이 필요해 실시하지 않았고, TC-07~09 는 Runtime 정책 판정을 유발해야 해 실시하지 않았다.

또한 계획 §7 검증 매트릭스의 4·7·8번(`ask` 승격, Plan 모드 확정 deny)은 **현재 Runtime 상태에서는 통과할 수 없다.** `/validate` 라우터가 `policy_provider` 와 `permission_mode` 를 넘기지 않아 Layer 1 과 PermissionMode 가 평가되지 않는다(`app/api/runtime/command.py` 주석에 DC-692 대기로 명시). Eclipse 측 결함이 아니며 Runtime 후속 작업이다.
