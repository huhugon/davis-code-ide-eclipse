# DC-1602 escapeJson 제어문자 미이스케이프 — 최근 메시지 JSON 파싱 실패 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1602](https://sk-ai-act.atlassian.net/browse/DC-1602) |
| 작성자 | 김태한 |
| 관련 PR | #TBD |
| 대상 컴포넌트 | eclipse |

## 1. 개요

`StringEscapeUtil.escapeJson()`이 `\` `"` `\n` `\r` `\t` 다섯 개만 escape하여, RFC 8259가 금지하는
U+0000~U+001F 제어문자(U+0001, U+0008, U+000B, U+000C, U+001F 등)가 raw로 JSON에 출력됐다.
`ChatView.getRecentRequestMessageAsJson()`이 이 함수로 최근 메시지 JSON 배열을 조립해 webview로
넘기므로, 제어문자가 섞인 입력을 보낸 **같은 세션 안에서 즉시** `JSON.parse`가 실패해 최근 메시지
목록 UI가 깨졌다. DC-1600의 memento 가드(`saveState()` 시점)로는 해소되지 않는 별개 경로다.

수정: 자체 escaper를 보완하는 대신 **번들된 Jackson의 `JsonStringEncoder.quoteAsString()`으로 위임**
— 직접 만든 escaper는 같은 종류의 누락을 반복하기 쉽다(티켓 조치 방향). 출력 계약(따옴표 없는
escaped 내용, null → 빈 문자열)은 유지되어 호출처 4곳(ChatView·ChatContentView·GetResourceListFunction)
수정이 필요 없다.

## 2. 사전 조건

- 순수 JUnit — Platform/SWT 비의존, `mvn -pl davis-code-ide-plugin test -Dtest=StringEscapeUtilTest`로 단독 실행 가능
- 판정은 문자열 비교가 아니라 **실제 JSON 파서(Jackson `ObjectMapper`)로 파싱** — escape 방식(`\b` 단축형이든 ``이든)에 중립

## 3. 테스트 케이스

`StringEscapeUtilTest.java` — DC-1602 섹션 3케이스 (기존 파일에 추가).

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 제어문자 개별 escape | 티켓 실측 재현표의 5문자(U+0001/0008/000B/000C/001F)를 각각 `"a{c}b"`로 escapeJson → `"…"`로 감싸 Jackson 파싱 | 5건 모두 파싱 성공 (`escapeJson_controlChars_produceParseableJson`) | 정상 | High |
| TC-02 | 제어문자 혼합 round-trip | 5문자를 한 문자열에 섞어 escape → 파싱 → 원문 비교 | 파싱 성공 + 원문 완전 복원 (`escapeJson_controlChars_roundTrip`) | 정상 | High |
| TC-03 | 기존 5종 회귀 | `\` `"` `\n` `\r` `\t` 혼합 입력 round-trip | 기존 동작 유지 (`escapeJson_existingEscapes_stillWork`) | 회귀 | High |
| TC-04 | 기존 테스트 전체 | `escapeJson_null`·`escapeJson_specialChars` 등 기존 12케이스 | 전부 통과 — 출력 포맷 하위호환 (Jackson도 `\n` 등은 단축형 사용) | 회귀 | High |

## 4. 엣지 케이스 · 회귀 포인트

- **호출처 계약**: 호출처는 전부 `"…"` 사이에 escapeJson 결과를 끼워 넣는 수동 조립 —
  `quoteAsString`(따옴표 미포함)이 정확히 이 계약이다. `quoteAsString`은 char[] 반환이라 `new String(...)` 래핑.
- **U+2028/U+2029**: JSON에선 escape 불요(파싱 정상, 티켓 실측). JS 리터럴 삽입 경로는 `escapeJavaScript()` 담당으로 분리 유지.
- **UpdateScheduler.escapeJson**: 같은 이름의 **사본 escaper가 별도 존재** (`runtime/update/UpdateScheduler.java`).
  버전 문자열만 다뤄 실위험은 낮지만 같은 결함을 갖고 있다 — 본 건 범위 밖, 별도 정리 후보.
- 테스트 소스 주의 2건: 제어문자를 소스에 raw로 넣지 말 것(`(char) 0x01` 연결 사용), 주석의 `\uXXXX`도
  자바 렉서가 유니코드 escape로 해석해 컴파일 에러 — `\\uXXXX`로 표기.

## 5. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01·TC-02 (RED) | ✅ 재현 | 수정 전 FAILED — `JsonParseException: Illegal unquoted character (CTRL-CHAR, code 1)`, 티켓 실측표와 일치 |
| TC-01~TC-04 (GREEN) | ✅ Pass | Jackson 위임 후 `StringEscapeUtilTest` 15/15 통과 |
| 전체 회귀 | ✅ Pass | `mvn -pl davis-code-ide-plugin test` 767/767 통과 (2026-08-25) |
