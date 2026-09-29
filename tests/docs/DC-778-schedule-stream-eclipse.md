# DC-778 예약 작업 발화 스트림 표시 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | DC-778 |
| 작성자 | 김현수 |
| 관련 PR | eclipse (본 PR). Runtime 엔진·프로토콜(DC-778, `stream_start.origin`)이 선행 — 픽스처는 본 트랙에서 선동기화 |
| 대상 컴포넌트 | eclipse plugin (`ChatContentView` · `MessageFactory` · `NotificationPayload`) |

## 1. 개요

Runtime 예약 작업(DC-778)이 사람 없는 시각에 여는 턴을 Eclipse 가 **입력 잠금 없이 정상 버블로 렌더**하게 한다. 프로토콜 추가는 `stream_start.data.origin` 1필드(생략 시 사용자 턴 — 구버전 무시).

문제는 이랬다. `ChatContentView` 의 stream_start 분기는 "사용자 미요청 스트림"을 stray 로 보고 `setInputEnabled(false)` 로 입력을 잠갔고, 그 예외는 `isLoopStreamAllowed()` 하나뿐이었다. 예약 턴은 루프가 아니고 **자기 전용 대화에서 돌아서** 루프 레지스트리와 이어지지 않는다.

이 기능이 보장할 것:

- 예약이 연 대화를 **보고 있는 동안** 발화하면 입력·헤더 잠금 없이 렌더된다.
- 예약이 연 대화가 **지금 보는 대화가 아니면** 렌더하지 않는다.
- 실행 결과 알림이 `예약 작업` 라벨로 표시된다.

## 2. 사전 조건

- Eclipse + 플러그인 설치, DC-778 반영 Runtime 과 연결
- 자동화: `mvn -pl davis-code-ide-plugin test` (JUnit 5)
- 예약 등록: 채팅으로 "10분 뒤 …해줘" 또는 짧은 간격 cron
- 발화 관찰에는 IDE 가 열려 있어야 한다 — 연결이 없으면 Runtime 자체가 종료된다(ADR-044)

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | origin 보존 (변환) | `chat/stream_start` + `data.origin='schedule'` 수신 | `MessageFactory` 결과의 `getData().get("origin")` 이 `schedule` | 정상 | High |
| TC-02 | 골든 픽스처 | `chat.stream_start.s2c.json` 계약 | Runtime 정본과 동일 형태(`origin` 포함, `messageType=null`) | 회귀 | High |
| TC-15~17 | `ScheduleChatOpenerTest` (판정·detail 보존 4건) · `ProtocolFixtureContractTest`(126종, 예약 알림 픽스처 포함) — 뷰 전환·토스트 링크는 수동 확인 |
| TC-03 | 알림 라벨 | `source='schedule'` NotificationPayload | `getSourceLabel()` == `예약 작업`, `isProactive()` true | 정상 | High |
| TC-04 | 미지 source 보존 | `source='scheduler'`(오타 등) | 원문 그대로 노출 — 구버전이 신규 발신원을 만나도 표시는 된다 | 회귀 | Mid |
| TC-05 | 예약 턴 렌더 | 예약이 연 대화를 열어둔 채 발화 | 어시스턴트 버블 정상 렌더, **입력·헤더 잠금 없음** (`isLoopTurn` 경로) | 정상 | High |
| TC-06 | 다른 대화 보는 중 발화 | 대화 X 를 보는데 예약이 대화 Y 에 발화 | 화면에 렌더 안 됨 + 입력 잠금도 걸리지 않음. 알림만 표시 | 경계 | High |
| TC-07 | 알림 → 전용 대화 열기 | TC-06 후 히스토리에서 대화 Y 열기 | 히스토리 재생으로 발화 내용 확인 | 정상 | High |
| TC-08 | 턴 경계 마킹 | 예약 턴 시작 | `davisMarkLoopTurnBoundary()` 로 보이지 않는 경계 삽입 — 직전 턴 버블에 병합되지 않는다 | 경계 | High |
| TC-09 | 예약 턴 중 사용자 입력 | 예약 턴이 도는 중 채팅 전송 | 턴 뮤텍스 순번 대기 후 정상 응답, 입력 상태 정합 유지 | 예외 | Mid |
| TC-10 | 구버전 Runtime 호환 | `origin` 필드 없는 stream_start | 종전대로 stray 처리 — 필드 부재가 오동작을 만들지 않는다 | 회귀 | High |
| TC-11 | 히스토리 재생 중 | `isHistoryLoading` 상태에서 origin 있는 stream_start | 재생 경로 우선 — 예약 판정이 재생 동작을 바꾸지 않는다 | 회귀 | Mid |

### `/schedule` 슬래시 커맨드 (프로토콜 불필요)

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-12 | `/schedule` 자동완성 | 입력창에 `/` 입력 | 카테고리 레벨(agent/skill/mcp/command)과 **나란히** `schedule` 노출 — `/command` 하위 아님 | 정상 | High |
| TC-13 | `/schedule` 제출 | `/schedule 0 9 * * 1-5 정리` 전송 | 일반 chat 텍스트로 전송(인터셉트 없음) → Runtime 이 파싱해 `cron_create` 합성, 결과 요약 버블 | 정상 | High |
| TC-14 | 사용법 안내 | `/schedule` 만 전송 | Runtime 이 사용법 버블 회신 (LLM 호출 없음) | 정상 | Mid |


### 3.x 예약 작업 알림 — [대화 열기] · 전문 보기 (2026-09-22)

예약 결과는 예약마다 하나인 전용 대화에 쌓이는데, 그 대화는 첫 실행 때 새로 생겨 미리 열어 둘 수 없다. 알림이 그 대화로 가는 길이다.

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-15 | 실행 시작·결과 토스트 | 다른 대화를 보는 중에 예약 실행 | 토스트 오른쪽 아래에 **대화 열기** 링크 — 누르면 채팅 뷰가 앞으로 오고 전용 대화를 불러온다(`handleSessionClick`, 대화 목록 클릭과 같은 경로) | 정상 | High |
| TC-16 | 알림 센터 | 예약 작업 알림 선택 | 상세 창에 본문 아래 **결과 전문(detail)** — 크기 조절·스크롤로 본다. **[대화 열기]** 버튼 활성 → 누르면 센터가 닫히고 그 대화로 이동 | 정상 | High |
| TC-17 | 다른 발신원 | 에이전트·루프 알림 선택 | [대화 열기] 비활성, 토스트에 링크 없음 | 회귀 | High |

## 4. 엣지 케이스 · 회귀 포인트

- **`/schedule` 은 IDE 가 파싱하지 않는다**: 자동완성 노출만 담당하고 텍스트는 그대로 전송된다. 파싱 정본은 Runtime 이다(`/loop` 과 동일 규약) — IDE 에서 인터셉트하면 두 곳의 문법이 어긋난다.

- **`chatId` 대조 누락 시 남의 대화가 섞인다**: 예약은 자기 전용 대화에서 돌기 때문에 `origin` 만 보고 렌더하면 지금 보는 대화에 **다른 대화의 내용**이 들어간다. `isScheduledStreamAllowed()` 는 `origin=='schedule'` 과 `chatId == this.chatSessionId` 를 **모두** 본다(TC-06).

- **`MessageFactory` 에서 data 를 떨어뜨리면 기능 전체가 죽는다**: `chat/stream_start` 는 원래 `new ChatResponse(...)` 만 하고 `data` 를 버렸다. `origin` 은 예약 스트림을 stray 로 보지 않을 **유일한 근거**라, 여기서 잃으면 판정이 항상 false 가 되어 예약 턴마다 입력이 잠긴다. `chat/stream_end` 의 `setData` 와 같은 이유(TC-01).

- **`isLoopTurn` 분기를 우회하면 입력이 잠긴다**: 이 분기가 `setInputEnabled(false)` 와 헤더 버튼 잠금을 건너뛰게 한다. 예약을 여기 합류시키지 않으면 예약이 도는 내내 입력이 막힌다(TC-05).

- **턴 경계 마킹은 예약에도 필요하다**: 예약 턴도 사용자 버블 없이 시작하므로, JS 의 같은 턴 버블 재사용(DC-1112)이 "새 user 메시지 없음 = 같은 턴"으로 오판해 직전 턴에 병합할 수 있다. `isLoopTurn` 에 합류시키면 기존 경계 마킹을 그대로 탄다(TC-08).

- **Eclipse 에는 30초 stale recovery 타이머가 없다**: VSCode 와 달리 강제 해제 경로가 없어 별도 예외 처리가 필요하지 않다(DC-1251 §4 참조). 대신 HIL idle 보류·재적용 경로가 대응물이므로, 예약 턴이 HIL 을 띄우는 경우는 그 경로를 함께 본다 — 다만 무인 턴은 승인 도구가 Runtime 에서 거부되므로 HIL 카드가 뜨지 않는 것이 정상이다.

- **기존 동작 영향**: 게이트에 OR 조건 하나만 추가했고 루프 경로(`isLoopStreamAllowed`)와 기존 stray 판정은 그대로다. `origin` 이 없거나 `'schedule'` 이 아니면 전부 종전 동작.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-02 | `src/test/resources/protocol_fixtures/chat.stream_start.s2c.json` 계약 테스트 |
| TC-03 | `NotificationPayloadTest$DefensiveTests::scheduleSourceHasDisplayLabel` |
| TC-04 | `NotificationPayloadTest$DefensiveTests::unknownSourceIsPreserved` |
| TC-01, TC-05~11 | 자동화 없음 — `ChatContentView` 는 SWT Browser 결합이라 실물 검증 (아래 6절) |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-02~04 | ✅ Pass | `mvn -pl davis-code-ide-plugin test` — 기준선 대비 신규 실패 0건 |
| TC-15~17 | ✅ Pass | `mvnw -o test` 173건 통과(픽스처 계약 126 포함). 뷰 전환은 수동 확인 필요 |
| TC-01, TC-05~11 | ⚠️ 미검증 | 수동 E2E 필요 — 실 IDE + Runtime 연결에서 예약 발화를 관찰해야 한다 |

> 전체 스위트의 기존 실패 28건(`HunkInfo.setStatus` NoSuchMethod, diff 모델 스테일 클래스)은 본 변경 이전부터 동일하다 — 변경 전후 대조로 확인했다.
>
> TC-05(예약 턴 렌더)와 TC-06(다른 대화 보는 중 발화)은 게이트 설계의 핵심이라 머지 전 확인을 권한다.
