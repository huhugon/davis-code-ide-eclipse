# DC-1030 AI 추론 과정 접이식으로 표시 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1030](https://sk-ai-act.atlassian.net/browse/DC-1030) |
| 작성자 | skcc-20073960 |
| 관련 PR | - |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Runtime 이 보내는 `stream_chunk` / `messageType:"thinking"` 프레임(델타)을 수신해, 최종 답변과 분리된 **접이식 추론 블록**으로 렌더한다. 보장해야 하는 핵심 동작: ① 추론 델타 누적·버블 분리(답변에 흡수 금지), ② 도구(taz)와 동일한 타임라인 rail 정렬, ③ 라이트·다크 테마 패리티, ④ thinking 이 있어도 기존 턴 접힘/펼침·step 집계·도구 그룹 묶음이 깨지지 않는 것.

같은 티켓의 VSCode 구현(`davis-code-ide-vscode` `tests/docs/DC-1030-thinking-block-ui.md`)과 표시가 일치해야 한다 — 기본 접힘, 스트리밍 중 `Thinking...`, 종료 후 `Thought`.

## 2. 사전 조건

- Eclipse 플러그인 빌드·설치: `mvn clean verify -B` 후 대상 Eclipse 에 기동
- Runtime thinking 활성: `.env` `ENABLE_THINKING=true` + 추론 지원 모델(예: OpenRouter `deepseek/deepseek-r1-0528`)
- Runtime 연결 → 인증 → workspace 등록 완료 상태에서 채팅
- 테마 전환 확인은 Eclipse 테마를 라이트/다크로 각각 두고 채팅 뷰 재로드

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 추론 블록 표시 | 추론 유발 질문 전송 | 답변 버블과 분리된 추론 블록 생성. 기본 접힘, 헤더 클릭으로 펼침/접힘 | 정상 | High |
| TC-02 | 델타 누적 | 같은 스트림의 연속 thinking 청크 | 하나의 추론 블록에 이어붙음 (블록 난립 없음) | 정상 | High |
| TC-03 | 추론→답변 경계 분리 | thinking 청크 후 text 청크 도착 | text 는 새 답변 segment — 추론 블록에 흡수되지 않고, 추론 블록이 그 시점에 닫힘 | 정상 | High |
| TC-04 | 추론→도구 경계 | thinking 청크 후 tool_call 도착 | 도구 그룹이 추론 블록 **뒤에** 새로 열림. 추론 잔여 델타가 도구 뒤 새 블록으로 새지 않음 | 정상 | High |
| TC-05 | 진행 라벨 전환 | 추론 스트리밍 중 → 종료 후 | 스트리밍 중 `Thinking...` + 펄스 도트, 다음 노드가 붙거나 턴이 확정되는 순간 `Thought` 로 전환 (펄스 제거) | 정상 | Mid |
| TC-06 | 타임라인 정렬 | 도구 호출 + 추론이 같은 턴에 표시 | 추론 마커가 도구 도트와 같은 rail 축, 라벨은 도구 이름과 같은 열에서 시작. 펼침 내용은 도구 IN/OUT 과 같은 박스 | 정상 | Mid |
| TC-07 | 답변 없이 추론만 | 추론만 오고 STREAM_END | 턴 확정 시 추론 블록이 `Thought` 로 닫히고 마지막 델타까지 포함 | 경계 | Mid |
| TC-08 | 턴 접힘/펼침 공존 | thinking 포함 턴 종료 후 턴 헤더 토글 | 자동 접힘 + 토글 동작. thinking 은 step 노드로 접힌 body 안, 최종 답변은 reply 로 밖 | 회귀 | High |
| TC-09 | step 집계 | thinking + 도구 1개 턴 | 턴 헤더 step 수에 thinking 이 1건으로 집계 | 정상 | Low |
| TC-10 | 테마 패리티 | 라이트/다크 각각에서 TC-01 반복 | 양 테마에서 마커·라벨·본문 대비가 도구 행과 동일 수준. 색 누락(투명/검정 글씨) 없음 | 정상 | High |
| TC-11 | 취소 후 지연 프레임 | 스트림 취소 직후 늦게 도착한 thinking 청크 | 드롭 — 취소된 버블에 추론 블록이 새로 생기지 않음 | 예외 | Mid |
| TC-12 | thinking 미사용 무회귀 | thinking off(또는 미지원 모델)로 일반 대화 + 도구 실행 | 기존 렌더링·도구 그룹 묶음·턴 토글 동작 완전 동일 | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **추론 블록은 `taz-area` 좌표계를 공유한다** — rail 정렬을 위해 도구 그룹과 같은 클래스를 쓰되 `.taz-area--thinking` 으로 구분한다. 이 구분이 빠지면 추론 블록이 "열린 도구 그룹"으로 잡혀 **뒤따르는 도구가 추론 블록 안에 들어간다** (`isTazToolGroup` 가드, TC-04·TC-12 로 고정).
- **추론 델타는 버퍼링 후 100ms 단위로 flush 한다** — 실측 1~4자 청크가 한 턴에 수백 건 도착해 청크마다 `browser.execute` 를 쏘면 SWT UI 스레드가 잠기고, DC-499 와 같은 경로로 ping 수신이 밀려 Runtime pong timeout(15s) 에 걸린다.
- **추론이 아닌 프레임이 오면 무조건 flush** (`onMessageReceived` 진입부). 텍스트뿐 아니라 도구·서브에이전트 프레임도 턴 노드를 만들어 추론 블록을 닫으므로, 텍스트에서만 flush 하면 도구 앞에서 잔여 델타가 새 블록으로 새어 나간다 (TC-04).
- **테마 스타일은 `chatview.base.css` 에 단일 정의** — `chatview.css` 는 다크 전용이라 라이트 테마에 로드되지 않는다. 추론 블록 색은 전부 `--dc-text-muted` / `--dc-text` 토큰이라 공유 파일에 두면 양 테마가 동시에 성립한다. 테마 파일에 두면 한쪽만 스타일이 빠진다 (TC-10).
- **레거시 `<think>` 태그 스크레이핑 경로 제거** — 기존 Eclipse 는 `<think>`/`<thinking>` 텍스트 청크를 감지해 상태를 토글하고 본문에서 태그를 정규식으로 걷어냈다. ADR-030 이 거절한 방식이고 확정 프로토콜과 무관하므로 `MessageFactory` 에서 제거했다. `THINKING_START`/`THINKING_END` 상수도 함께 제거 — 확정 계약에 해당 프레임이 없다.
- **서브 lane 추론은 드롭한다** — 서브에이전트 인라인 타임라인은 자체 노드 집합을 쓰므로 메인 버블에 붙이면 순서가 뒤엉킨다. VSCode 도 메인 lane 만 렌더한다.

## 5. 자동화 테스트 매핑

프로토콜 골든 픽스처 `chat.thinking_chunk.s2c.json` 은 Runtime dev 머지 시 `sync-protocol-fixtures.yml` 이 IDE 3종에 자동 동기화한다. 동기화 PR 이 도착하면 `ProtocolFixtureContractTest` 가 `messageType:"thinking"` 파싱을 자동 커버한다 (본 PR 시점에는 미도착).

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-02·03·04 | (수동 — SWT Browser 렌더 경로라 단위 테스트 대상 아님) |
| TC-12 | `mvn -pl davis-code-ide-plugin test` 기존 스위트 전체 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~12 | ⬜ 미검증 | 실기동 검증 필요 (추론 지원 모델 연결 후) |
