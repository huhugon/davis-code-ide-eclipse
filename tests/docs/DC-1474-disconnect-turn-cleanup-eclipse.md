# DC-1474 연결 끊김 시 멈춘 응답 정리 표시 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | DC-1474 |
| 작성자 | yoomisun |
| 관련 PR | #331 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

응답 스트리밍 도중 런타임 연결이 끊기면 Eclipse 는 화면 정리 없이 그대로 멈춰 있었다 — 로딩 스피너가 계속 돌고 중단(interrupted) 표기도 뜨지 않아 사용자가 턴이 죽은 것을 알 수 없다. VSCode 는 끊김 시 진행 중 턴을 정리하고 있어(`ChatContext.tsx` 의 `hadActiveTurn` 판정 → `cancelStream()`) 3종 IDE 표시를 맞춘다.

데이터 계층 정리(큐 복원·상태 플래그 종결)는 DC-938 에서 이미 `onConnectionStatusChanged(false)` 에 들어와 있다. 본 작업은 **그 블록에서 웹뷰 화면 종결만 추가**한다.

### 변경 내용

| 책임 | 파일 |
|---|---|
| 끊김 시 진행 중 턴의 화면 종결 | `ChatContentView.java` — `onConnectionStatusChanged(boolean)` 의 `isProcessingMessage` 종결 블록에 `markStreamInterrupted('{reqId}_ai')` 추가 |

`markStreamInterrupted`(`web/js/chatview.js`)는 이미 존재하는 취소 경로용 함수로, 한 번 호출로 아래를 모두 처리한다:
interrupted 라벨 1회 추가(중복 가드) → `data-turn-interrupted` 설정 → `stopTurnTicker`·`freezeTurnDuration`(경과시간 동결) → `cancelRunningTools`(진행 도트 정지) → `davisOnStreamEnd` → `finalizeMessageStreamingUi` → `hideMessageStreamingIndicator`(스피너 제거) + `davisSetMode('idle')`(전역 인디케이터) → `finalizeTurn`.

## 2. 사전 조건

- Eclipse 플러그인 실행(런타임 워크벤치 또는 설치본) + Runtime 연결, 채팅 스트리밍 가능 상태.
- 끊김 유발 수단: Runtime 프로세스 강제 종료 또는 Runtime 재시작(업데이트).
- 자동화 검증: `mvnw -q compile -pl davis-code-ide-plugin`, `mvnw -pl davis-code-ide-plugin test`.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 스트리밍 중 끊김 → 중단 표기 | 1. 긴 응답을 유발하는 요청을 보낸다.<br>2. 스트리밍 진행 중 Runtime 프로세스를 종료한다. | 진행 중이던 턴 말미에 `interrupted` 라벨이 1회 표시된다. | 정상 | High |
| TC-02 | 스트리밍 중 끊김 → 스피너 정지 | TC-01 과 동일 절차 | 해당 버블의 로딩 스피너(`.taz-thinking`)가 사라지고 전역 진행 인디케이터가 idle 로 내려간다. | 정상 | High |
| TC-03 | 도구 실행 중 끊김 | 1. 도구를 호출하는 요청을 보낸다.<br>2. 도구 실행(진행 도트 노란색) 중 Runtime 을 종료한다. | 진행 중 도구가 `taz-cancelled` 로 닫히고 카운터·경과시간이 멈춘다. | 정상 | High |
| TC-04 | 유휴 상태 끊김 시 오표시 없음 | 1. 요청을 보내 응답이 정상 완료될 때까지 대기한다.<br>2. Runtime 을 재시작한다. | 마지막 정상 응답에 `interrupted` 가 붙지 않는다 (DC-1454 회귀). | 회귀 | High |
| TC-05 | 재연결 후 새 요청 정상 동작 | 1. TC-01 수행 후 Runtime 재기동·재연결을 확인한다.<br>2. 새 채팅 요청을 보낸다. | 새 요청이 정상 스트리밍·완료된다 (큐로 새지 않음 — DC-938 TC-18 회귀). | 회귀 | High |
| TC-06 | 사용자 Stop 취소 경로 불변 | 1. 스트리밍 중 Stop 버튼(또는 ESC)을 누른다. | 기존과 동일하게 interrupted 표기·입력 복원이 일어난다. | 회귀 | High |
| TC-07 | 늦은 STREAM_END 중복 라벨 없음 | 1. 끊김 직후 재연결로 지연된 STREAM_END 가 도착하는 상황을 만든다. | `interrupted` 라벨이 두 번 붙지 않는다 (idempotent). | 경계 | Mid |
| TC-08 | 큐잉 메시지 복원 동시 동작 | 1. 스트리밍 중 메시지를 큐잉한 뒤 Runtime 을 종료한다. | 화면은 interrupted 로 종결되고, 큐잉 메시지는 입력창으로 복원된다 (오발사 없음). | 회귀 | High |
| TC-09 | 히스토리 재생 중 끊김 | 1. 대화 히스토리 로드 중 Runtime 을 종료한다. | replay 종료 경로(`restoreInterruptedHistoryTurns`)와 중복 마킹이 생기지 않는다. | 경계 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **활성 턴 가드**: 마킹은 기존 `if (this.isProcessingMessage)` 블록 안에서만 일어난다. 유휴 상태에서 무조건 마킹하면 정상 완료된 마지막 응답을 오염시킨다 — VSCode 가 DC-1454 로 고친 바로 그 결함이므로 이 가드를 풀지 말 것.
- **reqId 캡처 시점**: `stateManager.getCurrentReqId()` 는 상태 종결(`clearCurrentStreamId`) **이전에** 읽어야 한다. Eclipse 는 `currentReqId` 를 끊김 블록에서 지우지 않지만, 순서 의존을 남기지 않도록 캡처를 앞에 둔다.
- **스레드**: `onConnectionStatusChanged` 는 WebSocket 스레드에서 호출된다. `browser.execute` 는 `SwtUtils.invokeOnDisplayThread(..., this.browser)` 로 감싸고, 람다 안에서 `browser` null·dispose 를 다시 확인한다 (해당 오버로드는 control 이 null 이면 그대로 실행하는 폴백이 있어 가드가 필요).
- **호출 경로 2종**: `onConnectionError` 가 내부에서 `onConnectionStatusChanged(false)` 를 재호출하므로 끊김 블록 하나로 두 경로가 함께 커버된다. 브라우저 로드 시점의 `onConnectionStatusChanged(false)`(연결 미시도)는 `isProcessingMessage=false` 라 가드에 걸려 no-op.
- **알려진 한계 — HIL 대기 중 끊김**: 웹뷰의 `davisSetMode('idle')` 은 HIL 위젯이 열려 있으면 무시된다(`chatview.js` 의 HIL 가드). 이 경우 턴 말미 interrupted 라벨·도구 정지·버블 스피너 제거는 정상 동작하지만 전역 진행 인디케이터는 남는다. 사용자 Stop 취소 경로도 동일하게 동작하므로 본 작업에서 별도 처리하지 않았다 (HIL 위젯 자체의 끊김 정리는 별도 과제).

## 5. 자동화 테스트 결과

- `mvnw -q compile -pl davis-code-ide-plugin` — 통과 (2026-07-28).
- `mvnw -pl davis-code-ide-plugin test` — 681건 전체 통과 (Failures 0, Errors 0).
- TC-01~TC-09 는 SWT Browser 의존이라 수동 검증 대상 (§6).

> 이 머신에서 Maven/Gradle 실행 시 `Unable to establish loopback connection` 이 나면 JDK 가 `%TEMP%` 경로에 AF_UNIX 소켓을 만들지 못하는 환경 문제다. `MAVEN_OPTS="-Djdk.net.unixdomain.tmpdir=C:\Temp -Djava.io.tmpdir=C:\Temp"` 로 우회한다 (코드 문제 아님).

## 6. 수동 E2E 시나리오

- **시나리오 A (핵심)**: 긴 응답 요청 → 스트리밍 중 Runtime 프로세스 kill → 스피너 즉시 정지 + `interrupted` 라벨 확인 → Runtime 재기동 → 새 요청 정상 처리.
- **시나리오 B (오표시 금지)**: 정상 응답 완료 후 Runtime 재시작 → 마지막 응답이 그대로 보존되는지 확인.
- **시나리오 C (3종 IDE 일치)**: 동일 절차를 VSCode·IntelliJ 에서 수행해 표시(라벨 문구·위치·스피너 정지 시점)가 같은지 대조.

## 7. 검증 결과

| 대상 | 결과 | 비고 |
|---|---|---|
| TC-01~TC-09 | Pass | 2026-07-28 수동 E2E 검증 — 전 케이스 정상 동작 확인 |
| 전체 회귀 | Pass | 2026-07-28 `mvnw -pl davis-code-ide-plugin test` 681건 통과 (Failures 0, Errors 0) |
