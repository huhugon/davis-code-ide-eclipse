# DC-1663 승인 카드 대기 정책·UX를 ask_user 와 통일 — 31초 안전망 제거 + 인라인 전환 (Eclipse 측)

| 항목 | 내용 |
|---|---|
| Jira | DC-1663 |
| 작성자 | yoomisun |
| 관련 PR | 본 PR (Runtime 동반: davis-code-runtime — 연결 생존 중 승인류 워치독 미만료 / VSCode 정본 선행) |
| 대상 컴포넌트 | eclipse (Java + webview) |

## 1. 개요

DC-1606 에서 `user_question` 은 인라인·무기한 대기로 바뀌었지만, 도구 승인(`tool_approval_request`)·계획 승인(`plan_approval`)은 **차단 모달 + 웹뷰 30초 카운트다운 + Java 31초 안전망**이었다. 팀 결정(2026-08-26)에 따라 승인류를 ask_user 와 같은 **인라인·비차단·무기한** 카드로 통일한다 (VSCode 정본 포팅).

- **Java 안전망 제거** (`InterruptManager`): `scheduleSafetyTimeout`/`schedulePlanSafetyTimeout` 을 user_question 과 같은 no-op 으로 — 타이머 스케줄러·pending 맵 제거, 중복 검사(active id 집합)·`hasActiveInterrupts()` 는 유지. `cancel*Timeout` 은 active 해제만 수행
- **웹뷰 인라인 전환** (`chatview.js`): `tool-approval-overlay`/`plan-approval-overlay` 오버레이 제거 — 승인·계획 위젯을 질문 카드와 같은 `.hil-question-widget` 클래스로 `#content` 에 직접 추가(도구/사유/작업 대상/원본 인자·후속 처리 라디오·계획 코멘트 유지, id `tool-approval-widget`/`plan-approval-widget` 유지). 카운트다운·`_takeHilModalFocus`(포커스 강탈) 제거 — 비차단이라 대기 중 타이핑·큐잉이 정상 동작. CSS 는 양 테마 파일에서 오버레이·카운트다운 룰 제거
- **kind 무관 한 번에 하나**: `_isAnyHilCardOpen()` 공통 게이트 + `_drainAnyHilQueue()`(질문 → 도구 승인 → 계획). plan 에도 FIFO 큐(`_planApprovalQueue`) 신설(기존엔 큐 없이 덮어씀). `_maybeHilLeave()` 가 카드·큐 전부 비었을 때만 진행 표시 해제
- **중단 = HIL 전부 정리**: `davisCancelPendingHilForStop()` — 질문은 취소(answer=null), 승인·계획은 거부(approved=false)를 큐 대기분까지 전송하고 카드를 닫는다. `CancelStreamFunction` 이 호출(구 이름 alias 유지). 기존엔 승인 대기 중 중단이 조기 반환 경로에서 아무 응답도 안 보내던 갭이 있었다
- **기존 갭 보수**: `isHilUiOpen()`/`clearChat`/`setHistoryLoading` 이 plan 카드를 누락하던 3곳에 plan 정리 추가(`dismissPlanApproval` 신설)
- 프로토콜 변경 없음 (기존 응답 필드 재사용 — 픽스처 계약 유지)

**동반 조건**: Runtime PR 과 함께 머지돼야 체감 변화가 있다. 스큐 기간엔 남은 쪽 타이머가 발동할 뿐 깨지지 않는다.

## 2. 사전 조건

- 자동화 검증: `mvnw.cmd -pl davis-code-ide-plugin test` (전체 게이트: `mvn clean verify -B`)
- 수동 E2E: 로컬 Runtime(동일 티켓 수정분) + Eclipse 런타임 워크벤치

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 장시간 무응답 | 승인 카드 표시 후 10분 방치 | 거절 전송·카드 닫힘 없음(31초 안전망·30초 카운트다운 부재). 늦은 승인 정상 전달 | 정상 | High |
| TC-02 | 큐 두 번째 승인 | 승인 2개 큐잉, 장시간 경과 | 자동 거절 없음, 순차 표시 유지 + 세션 자동 승인 일괄(DC-660) 유지 | 정상 | High |
| TC-03 | plan_approval 무응답 | 계획 카드 10분 방치 | 거부 전송·카드 닫힘 없음 | 정상 | High |
| TC-04 | 인라인·비차단 | 승인 카드 표시 중 | 오버레이 없음, 채팅 흐름 안 카드, `30s` 없음, 입력창·중단 버튼 조작 가능 | 정상 | High |
| TC-05 | 질문 + 승인 동시 도착 | 병렬 interrupt 로 두 kind 동시 | 한 번에 하나만 표시 — 답하면 다음 kind 카드 | 정상 | High |
| TC-06 | 중단 = HIL 정리 | 승인(큐 포함) 대기 중 스트림 중단 | 질문 취소·승인/계획 거부 전송 + 카드 닫힘 + interrupted 라벨, 이후 새 요청 정상 표시 | 정상 | High |
| TC-07 | 후속 처리 옵션 유지 | "이 세션 동안"/"이 PC에서 항상" 선택 승인 | 기존 followUp 동작 + 큐 대기분 session 일괄 승인 유지 | 회귀 | High |
| TC-08 | 표시 불능 즉시 취소 유지 | 히스토리 재생 중 승인/계획 수신 | 카드 없이 즉시 거부 응답, 재생 진입 시 열려 있던 plan 카드도 정리(신규) | 회귀 | High |
| TC-09 | 계획 코멘트 | 계획 카드 코멘트 입력 후 거부 | `rejected: {코멘트}` 로 모델 전달 | 회귀 | Mid |
| TC-10 | 질문 카드 회귀 | user_question 표시·응답·취소·중단 | DC-1606/DC-1614 동작 그대로 | 회귀 | High |
| TC-11 | 진행 표시 유지 | 승인 카드 대기 중 | davis-progress 유지, 카드·큐 전부 정리 후 해제(`_maybeHilLeave`) | 정상 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- `_drainAnyHilQueue()` 호출 누락 주의 — 세 drain 이 전부 공통 게이트를 보므로, 응답(submit*)·dismiss 후 이 함수를 부르지 않으면 다른 kind 큐가 영영 안 열린다
- 중단 시 승인 거부는 `davisToolApprovalResponse(..., 'false', ...)` 경로라 Java `ToolApprovalResponseFunction` 의 고정 comment("사용자 거부")로 전송된다 — Runtime 은 comment 를 버리므로 무해. 거부 문구 정비는 후속 티켓
- 승인·계획 카드가 `#content` 에 들어간다 — 히스토리 재생 가드(`__davisHistoryLoading`)·`#content` 순회 경로 노출은 user_question 과 동일(수용된 선례)
- `InterruptManager` 의 active id 집합은 응답 시(`cancel*`)에만 해제 — 중단 정리도 응답 전송 경로를 타므로 함께 해제된다. 응답 없이 카드만 지우는 새 경로를 만들면 `hasActiveInterrupts()` 가 영구 true 로 남아 중단 조기 반환 경로를 오염시킨다
- 테마 CSS 는 파일 2개(`chatview.css`/`chatview.light.css`)가 완전 분리 — HIL 스타일 수정 시 반드시 양쪽 모두 (AGENTS.md 함정)
- `InterruptManager` 는 Eclipse Platform 정적 초기화(LoggerFactory) 의존으로 단위 테스트 불가(DC-1606 §5와 동일) — 검증은 `mvn verify` + E2E

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| 프로토콜 계약 | `ProtocolFixtureContractTest` 2종 + `protocol_fixtures/hil.*` (무수정 통과 — 응답 shape 불변) |
| TC-01~TC-11 | 전용 유닛 없음 (InterruptManager 하네스 불가) — `mvn test` 통과 + E2E 수동 확인 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 자동화 | Pass | 2026-08-28 `mvnw -pl davis-code-ide-plugin test` 767건 전부 통과(84 클래스, 프로토콜 픽스처 계약 포함), `node --check chatview.js` 통과 |
| TC-01~TC-11 (live) | Pass | 2026-08-31 로컬 Runtime(동일 티켓 수정분) + Eclipse 워크벤치 조합 E2E — 인라인·무기한 대기·단일 표시·중단 거부·후속 옵션·히스토리 재생 확인 |
