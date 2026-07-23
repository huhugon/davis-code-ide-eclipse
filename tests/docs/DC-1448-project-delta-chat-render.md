# DC-1448 workspace 프로젝트 변경 응답이 채팅 버블에 렌더링됨 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1448](https://sk-ai-act.atlassian.net/browse/DC-1448) |
| 작성자 | skcc-20073960 |
| 관련 PR | #322 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

채팅 턴 종료 후 프로젝트를 수정하면 직전 답변 버블 하단에 `[project_updated] 프로젝트가 수정되었습니다`가 붙는 버그 수정. Runtime의 s2c 프로젝트 델타 ack(`ProjectDeltaMessage`)는 정상이며, Eclipse `MessageFactory`의 메시지 타입 분기에 `workspace/project_added|project_updated|project_removed` 케이스가 없어 default 분기가 `"[action] message"` 포맷 CHAT_MESSAGE로 변환하던 것이 원인. `workspace/ack` 선례대로 do-nothing 케이스를 추가한다 (Runtime vs UI 책임 분리 — 렌더링 정책은 IDE 책임, Runtime 응답 무변경).

## 2. 사전 조건

- Eclipse 플러그인 빌드·설치, Runtime 연결 → 인증 → workspace 등록 완료
- 채팅 1턴 완료된 상태 (직전 응답 버블 존재)
- `ProjectChangeMonitor`가 감지하는 프로젝트 변경 수단 준비 (프로젝트 설정/Nature/이름 변경 등)

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | project_updated ack 미노출 | 채팅 1턴 완료 → 프로젝트 설정 변경 | 채팅 뷰에 `[project_updated] ...` 미표시. Runtime 로그에는 c2s/s2c 정상 왕복 | 정상 | High |
| TC-02 | project_added ack 미노출 | 워크스페이스에 프로젝트 추가 | 채팅 뷰 무변화 | 정상 | Mid |
| TC-03 | project_removed ack 미노출 | 워크스페이스에서 프로젝트 제거 | 채팅 뷰 무변화 | 정상 | Mid |
| TC-04 | workspace/error 유지 | 워크스페이스 오류 응답 수신 (예: 잘못된 projectPath sync) | 기존대로 채팅에 오류 안내 표시 | 회귀 | High |
| TC-05 | workspace_sync/state 유지 | 정상 연결 플로우 (sync → READY) | 워크스페이스 상태 처리 기존 동작 동일 | 회귀 | High |
| TC-06 | 델타 ack do-nothing 가드 | `MessageFactoryProjectDeltaAckTest` 실행 | 델타 3종 → ChatResponse null, workspace/error → ERROR 유지 | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **default 폴백은 유지된다** — 신규 workspace 액션이 추가되면 다시 `"[action] message"`로 채팅에 노출될 수 있다. s2c 골든 픽스처에 workspace 액션이 추가되면 do-nothing/렌더 여부를 명시적으로 분기에 반영할 것 (이번 3종은 `MessageFactoryProjectDeltaAckTest`가 고정).
- **수정 전 재현 확인**: 델타 3종 케이스 테스트가 수정 전 상태에서 FAILURE (RED — CHAT_MESSAGE로 변환됨) → 케이스 추가 후 PASS.
- `workspace/error`·`workspace_sync`·`workspace_state`·`permission_mode_changed`는 델타 케이스보다 앞 분기에서 처리되므로 영향 없음 (TC-04·05).
- **IntelliJ는 미발생 (정정)** — `davis-code-ide-intellij`의 `MessageFactory.java` default 분기 구조는 동일하나, IntelliJ는 c2s 프로젝트 델타를 전송하지 않아(Eclipse `ProjectChangeMonitor` 상당 경로 부재, `workspace_sync`는 연결 시 1회) s2c 델타 ack가 수신될 일이 없어 증상이 발생하지 않는다. 상세 근거는 DC-1452 코멘트 참조 (재현 불가로 닫음 처리). 향후 IntelliJ가 델타 전송을 도입하면 본 수정을 참고할 것.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-06 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/MessageFactoryProjectDeltaAckTest.java` |
| TC-01~05 | (수동 — 실기동 WebSocket 왕복 경로) |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-06 | ✅ Pass | 수정 전 RED(3건 FAILURE) → 수정 후 PASS, 모듈 전체 679건 통과 |
| TC-01~05 | ✅ Pass | 실기동 E2E 검증 완료 (2026-07-23) |
