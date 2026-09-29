# DC-1523 인증 실패 시 팝업·설정 창 무한 재오픈 루프 수정

| 항목 | 내용 |
|---|---|
| Jira | DC-1523 |
| 작성자 | yoomisun |
| 관련 PR | #347 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

인증 실패 이벤트마다 팝업(MessageDialog)+설정 창 자동 오픈 핸들러가 SWT 이벤트 큐(invokeOnDisplayThread)에 쌓여, 사용자가 설정 창을 닫는 순간 대기 중이던 다음 핸들러가 실행돼 팝업→설정 창을 다시 여는 루프를 검증한다. 기존 "이미 열려 있음" 검사(isPreferenceDialogAlreadyOpen)는 닫는 순간의 재오픈을 막지 못해 올바른 키 입력 전까지 탈출이 불가능했다. 수정: 인증 실패 에피소드(실패 시작 ~ 인증 성공/폴러 핀 해제)당 모달+설정 자동 오픈을 1회로 제한하는 edge-trigger 게이트(AuthFailureDialogGate)를 도입 — 판정·마킹은 display thread에서 모달 open 직전에 수행해 큐에 누적된 핸들러가 스킵된다. 에피소드 중 반복 실패는 상태 표시(AUTH_FAILED + settings 버튼)에 위임한다.

## 2. 사전 조건

- Eclipse 플러그인 실행 환경 (Runtime 설치·기동 가능).
- 인증 실패를 유도할 수 있는 잘못된 라이선스 키, 그리고 유효한 키.
- 재시도·재연결 실패가 이어지도록 잘못된 키 상태를 일정 시간 유지할 수 있어야 한다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 잘못된 키 — 팝업+설정 1회만 | 1. 잘못된 라이선스 키 설정 후 연결<br>2. 인증 실패 팝업 확인 → 설정 창 닫기<br>3. 재시도·재연결 실패가 이어지는 동안 대기 | 팝업+설정 창은 최초 1회만 열리고, 닫은 뒤 재오픈되지 않는다. 상태 표시는 AUTH_FAILED + settings 버튼으로 유지된다 | 정상 | High |
| TC-02 | 키 교정 → 인증 성공 | TC-01 상태에서 설정에 유효한 키 입력 → 재연결/재인증 | 인증 성공, 상태 정상화(RUNNING), 팝업 없음 | 정상 | High |
| TC-03 | 새 에피소드 — 다시 잘못된 키 | TC-02 성공 후 다시 잘못된 키로 교체 → 재인증 실패 유도 | 새 에피소드로 간주되어 팝업+설정 창이 다시 1회 열린다 (그 후 재오픈 없음) | 정상 | High |
| TC-04 | 에피소드 중 런타임 사망 — 핀 해제 흐름과 간섭 없음 | TC-01 상태(팝업 1회 소진)에서 런타임 유휴 타임아웃 자체 종료 대기 | 상태가 "중지됨(STOPPED)"으로 전환(핀 해제)되고 팝업·설정 창은 열리지 않는다. 이후 재시작→재실패 시 새 에피소드로 팝업 1회 허용 | 회귀 | High |
| TC-05 | 키 미설정 경로 | 라이선스 키를 비운 상태에서 연결 → AUTH_REQUIRED 자동 재인증 경로 진입 | "라이선스 키가 설정되지 않았습니다" 팝업+설정 창이 1회만 열리고, 반복 이벤트에도 재오픈 없음 | 정상 | High |
| TC-06 | 서버 주소 오류 경로(Runtime 설정 창) | Admin Backend URL을 잘못 설정해 AUTH_SERVER_UNAVAILABLE 유도 | Runtime 설정 창 오픈도 동일 게이트로 에피소드당 1회만 열린다 | 경계 | Mid |

## 4. 엣지 케이스 · 회귀 포인트

- 게이트 판정·마킹은 반드시 display thread 콜백 내부(모달 open 직전)에서 수행 — 백그라운드에서 미리 판정하면 이미 큐에 쌓인 핸들러를 못 막는다.
- 두 오픈 경로(라이선스 키 설정 창 / Runtime 서버 설정 창)가 게이트 하나를 공유 — 한 에피소드에 두 종류가 번갈아 와도 총 1회만 열린다.
- 재인증 뒤 한 번 다시 보내려고 보류한 거부 요청은 인증 실패 시 게이트와 무관하게 매번 버리고, 보내지 못했다는 안내와 함께 채팅 입력을 입력창에 되돌린다 (`AuthRejectionResendGate.abandon`).
- 게이트 reset 지점 누락 주의: 인증 성공 2곳(auth_state VALID / auth_request VALID)과 폴러 핀 해제(런타임 부재로 authFailed=false) 중 하나라도 빠지면 다음 에피소드에서 팝업이 안 뜬다.
- 기존 isPreferenceDialogAlreadyOpen() 검사는 유지 — 사용자가 직접 설정 창을 연 상태에서의 이중 오픈 방지는 게이트와 별개로 여전히 유효.
- 상태 표시(AUTH_FAILED + settings 버튼)는 게이트와 무관하게 매 실패마다 갱신되어야 한다 (updateRuntimeStatusUI 경로는 게이트 앞단에서 그대로 유지).

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01, TC-03 (게이트 판정) | `davis-code-ide-plugin/src/test/java/com/skax/davis/runtime/status/AuthFailureDialogGateTest.java` — 첫 호출 true / 연속 호출 false / reset 후 true / reset idempotent |
| TC-02, TC-04~TC-06 | SWT Browser·다이얼로그 기반 UI 수동 검증 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| 게이트 단위 테스트 | ✅ Pass | AuthFailureDialogGateTest 4건 — mvn 플러그인 모듈 테스트 통과 |
| TC-01~TC-06 (UI) | 미완료 | Eclipse 플러그인 수동 검증 필요 (반복 실패·재연결 재현 포함) |
