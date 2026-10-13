# DC-2502 정상 종료에서도 서브에이전트 하위 작업 종료 신호 누락 시 "진행 중" 카드를 정리한다

| 항목 | 내용 |
|---|---|
| Jira | [DC-2502](https://sk-ai-act.atlassian.net/browse/DC-2502) |
| 작성자 | skaxp-2500144 |
| 관련 PR | (push 후 생성) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

서브에이전트 카드의 "진행 중" → "취소됨" 전환은 `cancelRunningTools`(`chatview.js`) 하나만 수행하는데,
`ChatContentView.java`에서 이 함수 호출이 `markStreamInterrupted`를 거쳐야만 일어나고,
`markStreamInterrupted`는 사용자가 실제로 턴을 취소했을 때(`wasCancelled == true`)만 호출됐다.
그런데 "턴이 취소됐는지"와 "서브에이전트 하위 작업의 종료 신호(`AGENT_TASK_END`)가 실제로
도착했는지"는 서로 다른 축이다 — 백엔드 레이스로 하위 작업의 종료 신호만 누락되고 턴 자체는
정상 완료되는 경우, 안 끝난 카드가 영구히 "진행 중"으로 남고 입력창 위 "서브에이전트 N개 실행
중" 패널도 그 채팅 세션이 끝날 때까지 잘못된 카운트를 보여줬다. VSCode·IntelliJ는 취소 여부와
무관하게 모든 terminal 스트림 종료에서 안 끝난 서브태스크를 정리하는 안전장치가 있어 이 문제가
없다.

정상 종료 분기(AI 본문 있음/tool-only 두 경로 모두)에 `cancelRunningTools` 호출을 추가해 맞춘다.
`markStreamInterrupted` 전체를 쓰지 않고 `cancelRunningTools`만 호출한다 — 실제로 취소된 턴이
아니므로 턴 전체에 "interrupted" 라벨을 붙이면 안 된다(VSCode도 서브태스크 단위로만 "취소됨"
처리하고 턴 전체를 interrupted로 표시하지 않는 것과 동일한 범위).

## 2. 사전 조건

- `ChatContentView` 자체는 SWT 의존이라 plain JVM 유닛 테스트에서 인스턴스화할 수 없다. 이번
  수정이 의존하는 JS 쪽 핵심 함수(`cancelRunningTools`, `isAgentTaskInProgress`)를
  `tests/cancel-running-tools-normal-end.test.cjs`가 직접 검증한다 — `chatview.js` 전체는
  DOM에 기대 로드할 수 없으므로(`injected-split.test.cjs`와 같은 이유) 두 함수만 추출해 손수
  만든 최소 DOM 모형 위에서 돌린다.
- `node --test tests/cancel-running-tools-normal-end.test.cjs`

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | `cancelRunningTools`가 진행 중 카드를 취소됨으로 바꾼다 | `agent-task-running` 컨테이너 + `task-status running` 상태 span을 가진 messageElement에 `cancelRunningTools(id)` 호출 | 컨테이너는 `agent-task-cancelled`, 상태 span 텍스트는 "취소됨" | 회귀 | High |
| TC-02 | 적용 후 `isAgentTaskInProgress`가 false — 패널 카운트에서 빠진다 | TC-01과 동일 호출 후 `isAgentTaskInProgress(container)` 확인 | `false`, `renderLoopPanel` 호출됨 | 회귀 | High |
| TC-03 | 진행 중 카드가 없는 흔한 정상 종료 — 아무 것도 안 건드리고 예외 없음 | 모든 셀렉터가 빈 배열인 messageElement에 `cancelRunningTools(id)` 호출 | 예외 없음, `renderLoopPanel`은 호출됨 | 회귀 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- `cancelRunningTools`는 `messageElement.querySelectorAll(...)`로 **현재 턴의 메시지 버블 내부만**
  스캔한다 — 입력창 위 "잡 패널"(`axgentic-jobs.iife.js`, 백그라운드 잡 카드)은 완전히 다른
  클래스 네임스페이스(`job-card` 등)를 쓰는 별개 UI라 이번 변경이 잘못 건드릴 위험이 없다. 또한
  이 호출은 기존에 "취소 시"(`wasCancelled == true`) 경로에서 이미 매 턴 취소마다 일어나던
  것과 동일한 함수를 정상 종료 경로에도 추가로 거는 것뿐이라, 새로운 종류의 위험을 들여오는
  것이 아니라 기존에 검증된 동작의 적용 범위만 넓힌 것이다.
- `markStreamInterrupted` 전체(턴 전체에 "interrupted" 라벨 추가, 타이머 정지 등)는 호출하지
  않는다 — 정상 종료 턴에 그 라벨이 붙으면 더 눈에 띄는 새 버그가 된다. `cancelRunningTools`만
  분리 호출해 서브태스크 상태만 정리한다.
- 테스트 파일의 함수 추출 정규식은 이 리포가 Windows(`core.autocrlf`)에서 `chatview.js`를
  CRLF로 체크아웃하는 환경 특성에 맞춰 `\r?\n`을 쓴다 — 기존 `.test.cjs` 파일들(`injected-split.test.cjs`
  등)은 LF 전용 정규식이라 이 머신에서는 이미 깨져 있었다(이번 변경과 무관한 사전 존재 문제,
  범위 밖으로 둔다).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `cancel-running-tools-normal-end.test.cjs` — `cancelRunningTools 는 agent-task-running 카드를 agent-task-cancelled 로 바꾼다` |
| TC-02 | 같은 파일 — `cancelRunningTools 적용 후 isAgentTaskInProgress 는 false` |
| TC-03 | 같은 파일 — `진행 중인 카드가 없으면 cancelRunningTools 는 아무 것도 건드리지 않는다` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~03 | ✅ Pass | `node --test tests/cancel-running-tools-normal-end.test.cjs` 3건 모두 통과. `ChatContentView.java` 변경은 `mvnw -pl davis-code-ide-plugin compile`로 컴파일 확인(SWT 의존으로 인스턴스화 유닛 테스트 불가) |
