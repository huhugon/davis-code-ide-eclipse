# DC-3064 텍스트 철회(text_retract) 처리 선언 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-3064](https://sk-ai-act.atlassian.net/browse/DC-3064) |
| 작성자 | 김현수 |
| 관련 PR | 이 PR (DC-3038 위에 쌓음). 런타임 짝 문서: davis-code-runtime `tests/docs/DC-3064-verification-nudge.md` |
| 대상 컴포넌트 | eclipse |

## 1. 개요

런타임은 편집 턴 검증 촉구가 걸린 턴이 끝날 때, 촉구 직전 답과 촉구 응답을 철회(`text_retract`)하고 둘을 합친 답 하나로 다시 보낸다
(촉구 응답이 최종 답변 자리를 차지해 실제 답이 접히던 문제). 철회를 모르는 클라이언트에는 같은 답이 두 번 보이므로, 런타임은 연결 시
`client_capabilities` 에 `text_retract` 를 선언한 세션에만 이 병합을 한다. Eclipse 는 DC-3038 에서 철회 처리(`retractCurrentSegment`)를
갖췄으므로 `auth_request` 에 `text_retract` 를 선언한다.

## 2. 사전 조건

- `mvnw.cmd -o -B -q -pl davis-code-ide-plugin test -Dtest=MessageFactoryInterruptExpiredTest,TextRetractTest`
- 수동 확인: DC-3064 런타임 + 이 브랜치 플러그인

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 기능 선언 | `MessageFactory.authRequestData` | `client_capabilities` = `["interrupt_expired", "text_retract"]` | 정상 | High |
| TC-02 | 철회 처리 회귀 | DC-3038 `TextRetractTest` | 그대로 통과 | 회귀 | High |
| TC-03 | 수동 — 편집 턴 촉구 | 파일을 고치게 하되 검증할 수 없는 환경 | 최종 답변 하나: 작업 보고 + 그 아래 "검증하지 못했습니다: …" | 정상 | High |

## 4. 엣지 케이스 · 회귀 포인트

- 선언만 추가했다 — 철회 처리 자체는 DC-3038 그대로다
- 구버전 런타임은 이 선언을 모른다 — 무시하므로 동작 변화 없음
- 턴 끝 합친 답이 변경 사항 카드(말풍선 안 `appendChild`)보다 먼저 그려지는 것은 런타임이 합친 답 직후 보내는 `"\n\n"` 청크가 스로틀을 건너뛰고 즉시 렌더를 일으키는 데 기댄다 — 런타임이 이 청크를 빼거나 순서를 바꾸면 `TYPE_REVISION` 처리에서 대기 텍스트를 먼저 확정해야 한다(IntelliJ 는 이미 그렇게 한다)

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/MessageFactoryInterruptExpiredTest.java::authRequest_declaresInterruptExpired` |
| TC-02 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/view/TextRetractTest.java` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01 · TC-02 | ✅ Pass | MessageFactoryInterruptExpiredTest 3건, TextRetractTest 14건 통과 |
| TC-03 | 미확인 | 화면 확인 필요 |
