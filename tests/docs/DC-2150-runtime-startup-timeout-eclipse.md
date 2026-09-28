# DC-2150 런타임 기동 대기 한도 60/30초 → 180초 상향 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-2150](https://sk-ai-act.atlassian.net/browse/DC-2150) |
| 작성자 | 김다은 |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

새 런타임 버전 설치 직후 첫 실행은 macOS(AMFI/XProtect)·Windows가 번들 `.so` 파일을 개별
서명 검사하면서 chat_ready까지 최대 1분 가까이 걸릴 수 있다(CLI 쪽 동일 결함 DC-2146 실측
56초). `RuntimeManager.java`의 `waitForHealthy(60)`(`start()` 내부, 핵심 경로)과
`StartRuntimeFunction.java`의 `waitForHealthy(30)`("Runtime 시작" 버튼 클릭 후 2차 대기)이
이 콜드 스타트 시간과 겹쳐 런타임이 준비되기 전에 강제 종료됐다. 이 문서는 두 지점이 모두
180초로 올랐는지, 에러 메시지가 새 값과 어긋나지 않는지, 이미 있는 프로세스 종료 즉시 감지
로직이 한도 상향 후에도 그대로 동작하는지를 확인한다.

## 2. 사전 조건

- `mvn -pl davis-code-ide-plugin test-compile` / `mvn -pl davis-code-ide-plugin test`
- `RuntimeManager`가 OSGi 의존 정적 `Logger` 필드를 갖고 있어(AGENTS.md gotcha #11) 일반
  JUnit으로 직접 테스트하면 클래스 초기화 단계에서 실패한다 — `waitForHealthy`/타임아웃 값에
  대한 기존 테스트가 없고, 이번 변경은 숫자 리터럴 교체뿐이라 순수 로직 추출 리팩터링까지
  벌이지 않았다

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 핵심 기동 대기 한도가 180초로 올랐다 | `RuntimeManager.java`의 `HEALTH_CHECK_TIMEOUT_SECONDS` 상수 확인 | `180` | 정상 | High |
| TC-02 | "Runtime 시작" 버튼 경로의 2차 대기도 180초로 올랐다 | `StartRuntimeFunction.java`의 `manager.waitForHealthy(...)` 인자 확인 | `180` | 정상 | High |
| TC-03 | 타임아웃 에러 메시지가 실제 값과 일치한다 | `RuntimeManager.start()` 타임아웃 시 예외 메시지 확인 | `"Runtime 시작 시간 초과 (180초)"` | 정상 | Mid |
| TC-04 | 플러그인 모듈 컴파일 성공(회귀) | `mvn -pl davis-code-ide-plugin test-compile` | 성공, 에러 없음 | 회귀 | High |
| TC-05 | 죽은 프로세스는 한도와 무관하게 몇 초 안에 감지된다 (수동) | PDE 워크벤치에서 런타임 기동 중 프로세스를 작업 관리자로 kill | `waitForHealthy` 루프가 다음 폴링 주기(~1초)에 `Process.isAlive()==false`를 감지해 즉시 예외 — 180초를 다 기다리지 않음 | 정상 | High |
| TC-06 | 새 버전 설치 직후 콜드 스타트가 한도 안에 끝난다 (수동) | 런타임 버전 디렉터리를 지우거나 새 버전으로 재설치 후 PDE 워크벤치로 기동 | 180초 안에 healthy, 중간에 강제 종료되지 않음 | 정상 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **즉시 종료 감지는 이번 변경과 무관하게 이미 존재한다**: `waitForHealthy` 루프가 HTTP
  `/health` 시도마다 `runtimeProcess.isAlive()`를 확인해, 죽었으면 `exitValue()`와 함께 즉시
  예외를 던진다(폴링 로직 자체는 이번에 손대지 않음).
- **`ChatWebSocketManager.java:2170`의 `waitForHealthy(60)`은 의도적으로 남겨뒀다**: 같은
  `RuntimeManager.waitForHealthy()`를 부르지만 이미 진행 중인 `start()`(이제 최대 180초)를
  "옆에서 기다리는" 동시 연결 시도용 경로다. 티켓이 명시한 `RuntimeManager.java` 자체의 대상이
  아니라 이번 스코프(사용자 지시: 티켓에 언급된 부분만) 밖으로 뒀는데, 실제 콜드 스타트
  상황에서 동시 연결 시도가 있으면 이 경로만 60초에 먼저 타임아웃될 수 있는 갭이 남아 있다 —
  후속 티켓 후보로 남겨둔다.
- **미사용 상수 `DavisPluginConstants.RUNTIME_STARTUP_TIMEOUT_SECONDS`(=60)는 그대로 뒀다**:
  아무 데서도 참조되지 않는 죽은 코드지만 이번 변경과 무관해 건드리지 않았다.
- **TC-05/06은 이 세션에서 직접 실행하지 못했다** — 이 저장소는 Tycho `eclipserun` 같은 CLI
  샌드박스 실행 goal이 없어 Eclipse IDE(PDE)를 직접 열어 "Run As → Eclipse Application"으로
  띄워야 한다. macOS 전용 원인(AMFI/XProtect)이라 Windows에서는 TC-06이 재현 안 될 수 있다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01, TC-02, TC-03 | 해당 없음 — 자동화 테스트 없음, 코드 리뷰(`grep`)로 확인 |
| TC-04 | `mvn -pl davis-code-ide-plugin test-compile` (CI 빌드 게이트) |
| TC-05, TC-06 | 해당 없음 — 수동 검증 필요 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01, TC-02, TC-03 | ✅ Pass (코드 확인) | `grep -n "HEALTH_CHECK_TIMEOUT_SECONDS\|waitForHealthy(180)"`로 상수 선언·두 호출부·에러 메시지 모두 일치 확인 |
| TC-04 | ✅ Pass | `mvn -pl davis-code-ide-plugin test-compile -q` 성공(출력 없음 = 에러 없음) |
| TC-05, TC-06 | ⬜ 미실행 | 실제 PDE 워크벤치에서의 프로세스 조작·콜드 스타트 재현 필요 |
