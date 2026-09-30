# DC-2371 대화 턴 한도 임박·도달 안내 표시

| 항목 | 내용 |
|---|---|
| Jira | [DC-2371](https://sk-ai-act.atlassian.net/browse/DC-2371) |
| 작성자 | skcc-20073960 |
| 관련 PR | [#503](https://github.com/skccmygit/davis-code-ide-eclipse/pull/503) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

런타임이 매 턴 끝 `stream_end.data.turnUsage { turnCount, maxTurns }` 를 보낸다(DC-1150). 이 값으로 한도 임박·도달을
판정해 헤더 아래 안내 줄에 배너를 띄운다. 버튼·입력은 막지 않는다. 규칙은 VSCode 정본과 같다.

- `MessageFactory.extractTurnUsage` 가 `tokenUsage` 와 독립적으로 `turnUsage` 를 `ChatResponse` 에 싣는다.
- 판정은 `ChatContentView` 의 STREAM_END 종단(`terminal=true`) 경로에서 `TurnLimitNoticePolicy` 가 한다.
  `turnCount ≥ maxTurns` 면 도달, 아니면 `turnCount / maxTurns ≥ 0.9` 면 임박.
- 임박은 채팅당 한 번 띄우고 다음 종단 `stream_end` 에서 내린다. 도달은 새 채팅 전까지 유지한다.
- 한도 상향으로 풀리면 안내를 내리고 임박 플래그를 되돌린다. `turnUsage` 가 없으면(무제한·구버전) 안내가 없다.
- 표시는 기존 컨텍스트 경고 배너 영역 아래의 전용 영역(`#turn-limit-notice-area`)이다. 배너 스타일
  (`.context-danger-banner-content`, 다크·라이트)을 그대로 쓰되 닫기 버튼과 타이머가 없다. 컨텍스트 경고의 래치와 상태를
  공유하지 않는다.
- 초기화는 새 채팅(`startNewChatSession`)·이력 열기(`loadChatSessionLocalHistory`)·라이선스 변경 리셋에서 Java 쪽 플래그를
  되돌리고, JS `clearChat()` 이 배너 노드를 지운다.

## 2. 사전 조건

- Runtime 이 DC-1150(#1182) 이후 버전이고, 프로젝트 설정 `conversation_max_turns` 를 바꿀 수 있다(DC-2370). 수동 확인은
  10 으로 두면 9번째 턴에 임박, 10번째에 도달이 뜬다.
- 자동화(PowerShell): `.\mvnw.cmd -B -pl davis-code-ide-plugin test "-Dtest=TurnLimitNoticePolicyTest,ProtocolForwardCompatTest" "-Dsurefire.failIfNoSpecifiedTests=false"`

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 한도에서 멂 | `apply(3, 50)` | 안내 없음 | 정상 | High |
| TC-02 | `turnUsage` 없음·한도 0 | `apply(null, null)` / `(49, 0)` / `(49, null)` | 안내 없음 | 정상 | High |
| TC-03 | 임박 1회 | 44 → 45 → 46 → 49 (한도 50) | 45 에서만 "이 대화의 턴이 45/50 입니다. 곧 새 채팅이 필요합니다." | 정상 | High |
| TC-04 | 도달 유지 | 49 → 50 → 50 | "이 대화는 턴 한도(50)에 도달했습니다. 새 채팅을 시작해주세요." 가 유지 | 정상 | High |
| TC-05 | 한도 상향으로 도달 해제 | 도달 뒤 (51,100) → (90,100) | 안내 내림 → 임박 다시 1회 | 경계 | High |
| TC-06 | 도달 → 바로 임박 구간 | 임박·도달 뒤 (51,55) | 임박 다시 표시 | 경계 | Mid |
| TC-07 | 도달 뒤 무제한 | 도달 뒤 `apply(null, null)` | 안내 내림 | 경계 | Mid |
| TC-08 | reset | 임박 뒤 `reset()` → (45,50) | 임박 다시 1회 | 정상 | High |
| TC-09 | DTO 관대 파싱 | `{"turnCount":45,"maxTurns":50,"futureField":1}` | 두 값 유지, `TurnUsage` 가 ignoreUnknown 목록에 있음 | 회귀 | High |
| TC-10 | 픽스처 계약 | `chat.stream_end.s2c.json` 라우팅 | 기존 계약 테스트 통과(turnUsage 는 추가 필드) | 회귀 | Mid |
| TC-11 | 수동 E2E | 한도 10, 10턴 진행 | 9턴째 임박, 10턴째 도달이 헤더 아래 배너로 뜨고 입력창과 겹치지 않음, 11번째 요청은 기존 오류 문구 | 정상 | High |
| TC-12 | 수동 E2E — 세그먼트·새 채팅 | 도구 승인이 끼는 턴 / 새 채팅 버튼 | 승인 대기 중엔 안 뜨고 턴 종료 후 판정, 새 채팅에서 사라짐 | 경계 | Mid |
| TC-13 | 수동 E2E — 라이트 테마 | 라이트 테마에서 도달 | 라이트 배너 색으로 표시 | 정상 | Low |

## 4. 엣지 케이스 · 회귀 포인트

- **이력 재열기.** 에이전트 경로가 이력에 남기는 `stream_end` 기록에는 아직 `turnUsage` 가 없다(런타임 별건). 도달한 대화를 다시
  열면 지금은 안내가 뜨지 않고, 다음 턴의 `stream_end` 또는 요청 거부 오류에서 드러난다. 기록에 값이 실리면 재생된
  `stream_end` 가 같은 STREAM_END 경로를 타서 자동으로 뜬다.
- 외부 lane(foreign stream)의 `stream_end` 는 앞선 분기에서 `break` 하므로 판정하지 않는다. 사용자 턴의 종단에서만 판정한다.
- 컨텍스트 경고 배너의 소멸·래치 결함과 그 배너를 같은 줄로 옮기는 것은 DC-2382 다. 이 배너는 그 상태를 빌리지 않아 영향이
  없다. 두 배너가 같이 떠도 각자 영역이라 겹치지 않는다.
- `ChatContentView` 는 SWT 의존이라 판정 로직을 `TurnLimitNoticePolicy` 로 분리해 단위 시험한다. 뷰 쪽은 배너 JS 호출 한 줄이다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~08 | `src/test/java/com/skax/davis/ui/chat/view/TurnLimitNoticePolicyTest.java` |
| TC-09 | `src/test/java/com/skax/davis/ui/chat/protocol/ProtocolForwardCompatTest.java` — `turnUsage_unknownField_parse`, `allDataModels_declareIgnoreUnknown` |
| TC-10 | `src/test/java/com/skax/davis/runtime/protocol/ProtocolFixtureContractTest*.java` (기존) |
| TC-11~13 | 수동 |
