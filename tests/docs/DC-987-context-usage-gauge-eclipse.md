# DC-987 Eclipse 컨텍스트 사용량 도넛 게이지

| 항목 | 내용 |
|---|---|
| Jira | DC-987 |
| 작성자 | skcc-daeun |
| 관련 PR | TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Eclipse는 DC-987을 "입력창 위 고정 바"(`updateSessionContextUsage`, #313으로 이미 머지) 방식으로 먼저 구현했으나, VSCode 쪽에서 이후 "입력창 툴바 안 도넛 게이지" 방식으로 재설계되어 이를 그대로 이식한다. 턴별 하단 토큰 요약(`updateMessageTokenUsage`)과 입력창 위 고정 바를 모두 제거하고, 입력창 툴바 안의 도넛 게이지 하나(`updateContextUsageGauge`)로 통합한다.

## 2. 사전 조건

- Java 17 이상으로 Eclipse 플러그인을 실행할 수 있어야 한다.
- Runtime WebSocket 연결이 정상이어야 하고, STREAM_END 응답에 `tokenUsage.contextBreakdown`/`usageWarningLevel`/`effectiveWorkingWindow`가 포함되어야 한다.
- 이 레포는 JS 유닛 테스트·빌드 스텝이 없다(webview는 raw JS/HTML/CSS로 서빙) — 검증은 Eclipse를 직접 실행한 육안 확인이 유일한 방법이다.
- 다크/라이트 테마 둘 다 확인한다(`chatview.css`/`chatview.light.css` 전체 재선언 구조라 한쪽만 고치면 다른 쪽에 구 스타일이 남을 수 있음).

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 게이지 렌더 위치 | 채팅 입력창을 연다. | `#image-btn`(이미지 첨부) 다음, `#runtime-status`(런타임 상태 점) 앞에 도넛 게이지가 보인다. 그 사이에 열린 파일 칩은 없다. | 정상 | High |
| TC-02 | hover 툴팁 | 게이지에 마우스를 올린다. | "{percent}% context used" 툴팁이 뜬다. | 정상 | High |
| TC-03 | click 팝오버 | 게이지를 클릭한다. | 토큰 분해(시스템 프롬프트/에이전트/메모리/스킬/대화/도구 결과) 팝오버가 게이지 위로 열리고, 다시 클릭하면 닫힌다. | 정상 | High |
| TC-04 | 색상 — 80% 미만 | `percent < 80`. | 링 색이 `var(--accent-blue)`(다크 `#58a6ff`/라이트 `#0969da`, 전송 버튼과 동일)로 표시된다. | 정상 | Mid |
| TC-05 | 색상 — 80~100% | `80 <= percent <= 100`. | 링 색이 `#d97706`(주황)으로 바뀐다. | 경계 | High |
| TC-06 | 색상 — 100% 초과 | `percent > 100`. | 링 색이 `#d63838`(빨강)으로 바뀌고 링은 100%로 꽉 찬 채 유지되며, 툴팁/숫자는 실제 값(예: 126%)을 그대로 보여준다. | 경계 | High |
| TC-07 | 위험 토스트 자동 소멸 | `usageWarningLevel`이 `'danger'`로 전환된다. | `#context-danger-banner-area`에 경고 배너가 뜨고, 5초 후 자동으로 사라진다(수동 × 버튼으로도 즉시 닫힘). | 정상 | High |
| TC-08 | `contextLength` 미설정 시 렌더 안 함 | `contextLength <= 0`으로 `updateContextUsageGauge` 호출. | `#context-usage-gauge-area`가 비워지고 아무 것도 안 보인다. | 예외 | Mid |
| TC-09 | 새 채팅 시 초기화 | 새 채팅(+) 버튼 클릭. | 이전 세션의 게이지가 사라진다(`resetContextUsageGauge` 호출 확인). | 정상 | Mid |
| TC-10 | 턴별 하단 토큰 요약 제거 회귀 | 응답 턴이 종료된다. | 메시지 아래에 "컨텍스트/입력 누적/출력" 요약과 피드백 아이콘 버튼이 더 이상 나타나지 않는다. | 회귀 | High |
| TC-11 | 입력창 위 고정 바 제거 회귀 | 채팅 화면을 연다. | `#session-context-usage-area` 자리에 있던 구 고정 바가 더 이상 렌더되지 않는다(요소 자체가 HTML에서 삭제됨). | 회귀 | High |
| TC-12 | 피드백 진입점 유지 회귀 | 헤더 메뉴(피드백 보내기), 에러 배너의 피드백 버튼을 각각 연다. | token-icon 진입점만 없어졌을 뿐, 나머지 두 진입점은 정상 동작한다. | 회귀 | High |
| TC-13 | 도구 활동 영역(taz-area) 간격 회귀 | 도구 호출이 있는 턴을 실행한다. | 채팅 버블과 taz-area 사이 8px 간격이 유지된다(과거 `.msg-token-usage + .taz-area` 규칙을 `.chat-bubble.you + .taz-area` 직접 인접 규칙으로 교체했음을 확인). | 회귀 | Mid |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **재발 방지 대상**: `updateMessageTokenUsage` 함수 안에 있던 `showContextDangerBanner()` 호출(위험 토스트 트리거)을 `updateContextUsageGauge`로 이전하지 않으면, 그 함수를 삭제하는 순간 위험 토스트가 영영 뜨지 않게 된다 — TC-07이 이 회귀를 직접 커버한다.
- `findTokenUsageForMessage`/`placeTokenUsageAfterBubble`(chatview.js)은 의도적으로 손대지 않았다 — 다른 호출부(메시지 재렌더링, 히스토리 마이그레이션)가 이미 `if (tokenRow) {...}` 가드로 null을 안전하게 처리하므로, 토큰 행이 더 이상 생성되지 않아도 자연히 no-op이 된다. 만약 이 부분에서 예외가 나면 별개 회귀다.
- `_contextDangerBannerShown`(위험 배너를 세션당 1회만 표시하는 플래그)는 새 채팅으로도 리셋되지 않는 기존 동작을 그대로 유지했다 — 이번 포팅에서 고친 범위가 아니므로 "새 채팅 후에도 위험 배너가 다시 안 뜬다"는 건 버그가 아니라 기존 동작이다.
- 색상 임계값(80%/100%)은 프론트에서 `percent = round(inputTokens/contextLength*100)`로 직접 계산한 값 기준이며, 백엔드 `usageWarningLevel`(caution/danger)의 임계값과는 별개 체계다.
- 라이트 테마 `#send-btn`이 하드코딩된 `#0969da`에서 `var(--accent-blue)`로 바뀌었다 — 라이트 `:root`에 `--accent-blue: #0969da;`를 새로 추가했으니, 전송 버튼 색이 라이트 테마에서 시각적으로 달라지지 않았는지 함께 확인.
- **실측 발견·수정된 버그**: 최초 구현에서는 hover 툴팁·click 팝오버가 `position: absolute`였는데, 부모 `#input-toolbar-left`에 `overflow: hidden`(툴바 말줄임 표시용, 기존부터 있던 규칙)이 걸려 있어서 위로 뜨는 툴팁·팝오버가 그 안에 잘려 아예 안 보이는 문제가 있었다. `position: fixed` + JS `getBoundingClientRect()`로 뷰포트 기준 좌표를 직접 계산해(`positionAboveTrigger()`) 이 클리핑을 피하도록 수정했다 — TC-02/TC-03이 이 회귀를 커버한다. 윈도우 리사이즈 등으로 트리거 위치가 바뀌어도 자동으로 재계산되지는 않는다(다음 렌더 또는 팝오버를 다시 열 때만 재계산) — 알려진 한계.

## 5. 자동화 테스트 매핑

이 레포에 JS 유닛 테스트가 없고(빌드 스텝도 없음), 토큰/컨텍스트 관련 Java 테스트는 `ProtocolFixtureContractTest`(JSON 파싱 계약, `chat.stream_end.s2c.json` 픽스처)뿐이라 표시 로직 변경에는 영향받지 않는다 — 전 항목 수동 확인 대상.

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~TC-13 | Not run | Eclipse 플러그인 실행 환경에서 직접 확인 필요(다크·라이트 테마 각각) |
