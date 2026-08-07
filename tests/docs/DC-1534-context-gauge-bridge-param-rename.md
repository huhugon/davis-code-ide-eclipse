# DC-1534 Eclipse 웹뷰 브리지 파라미터명 개명 (inputTokens → lastInputTokens)

| 항목 | 내용 |
|---|---|
| Jira | DC-1534 |
| 작성자 | doeun2181 |
| 관련 PR | (생성 예정) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

`chatview.js`의 `updateContextUsageGauge(inputTokens, ...)` JS 함수는 파라미터 이름과 달리 실제로는 항상 직전 LLM 호출 하나의 input(`lastInputTokens`, `ChatContentView.java`의 `fLastInputTokens` 호출부에서 넘김)을 받는다. 이름이 "누적 inputTokens"처럼 보여 향후 이 함수를 수정하는 사람이 실수로 누적값을 넘기게 만들 위험이 있다 — VSCode `ContextUsageIndicator`가 실제로 이 혼동으로 누적값을 쓰던 버그(DC-1527)가 있었다.

이 변경은 **순수 로컬 파라미터 개명**이다: JS 함수 시그니처의 첫 인자명과 그 사용처(퍼센트 계산식) 두 곳을 갱신한다. Java 호출부(`ChatContentView.java`)는 포지셔널 인자로 값을 넘기고 관련 주석에 옛 시그니처 문자열을 인용하지 않으므로 변경 불필요하다. 프로토콜/wire format 변경도 없다.

## 2. 사전 조건

- 이 레포는 웹뷰가 SWT Browser에 인라인 JS/CSS로 로드되는 구조라 빌드 스텝이 없다 — 변경 검증은 정적 diff 확인과 실행 후 게이지 동작 확인으로 한다(AGENTS.md gotcha #3: UI 로직은 단위테스트 대상 아님).
- 게이지 자체의 계산 로직(퍼센트 = lastInputTokens / contextLength)은 이미 정확했으므로(DC-987 구현 시점부터), 이 변경으로 인한 동작 변화는 없다 — 순수 가독성 개선.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 개명 후 게이지 표시 동작 불변 | 도구 호출이 있는 턴을 실행해 게이지가 갱신되는 것을 확인. | 개명 전과 동일한 퍼센트·색상으로 표시된다(회귀 없음 — 값 자체는 그대로 `lastInputTokens`를 받으므로). | 회귀 | High |
| TC-02 | 함수 내부에 옛 이름 잔존 없음 | `chatview.js`에서 `inputTokens` 검색. | 검색 결과 없음(퍼센트 계산식·시그니처 모두 `lastInputTokens`로 교체됨). | 정상 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- 다른 파라미터(`contextLength`, `contextBreakdownJson`, `usageWarningLevel`, `effectiveWorkingWindow`)는 이번 개명 범위 밖 — 혼동 소지가 없는 이름이라 그대로 둔다.
- Java 호출부(`ChatContentView.java`)는 이미 `fLastInputTokens`라는 정확한 이름을 쓰고 있었다 — 바뀐 것은 JS 함수 시그니처뿐이다.
- IntelliJ 레포에도 동일한 패턴(`updateContextUsageGauge` 첫 파라미터명)이 있어 같은 티켓(DC-1534)에서 함께 개명한다 — 두 레포는 독립 PR이지만 동일 근거를 공유한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~02 | 자동화 테스트 없음(웹뷰 JS 로직, DC-987 당시부터 빌드 스텝 없는 정적 자산) — 정적 diff + 실행 확인 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-02 | Pass | 개명 후 `updateContextUsageGauge` 함수 범위 내 `inputTokens` 잔존 없음 확인(grep) |
| TC-01 | 코드 리뷰 기반 확인 | 값 자체는 변경 없음(파라미터명만 개명) — 실기 수동 확인은 리뷰 단계에서 권장 |
