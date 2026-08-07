# DC-1516 개인 LLM fallback UI 갱신

| 항목 | 내용 |
|---|---|
| Jira | [DC-1516](https://sk-ai-act.atlassian.net/browse/DC-1516) |
| 작성자 | 김다은 |
| 관련 PR | 생성 예정 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Runtime이 개인 LLM 정책 거부 시 push하는 `llm_config_status`를 Eclipse 채팅 UI가 즉시 반영하는지 검증한다. 개인 모델 선택을 프로젝트 기본값으로 초기화하고 프로젝트 모델 목록과 전환 알림을 올바르게 표시해야 한다.

## 2. 사전 조건

- Eclipse 플러그인이 Runtime WebSocket에 연결되어 있다.
- 채팅 UI의 현재 LLM source가 `personal`이고 개인 모델이 선택되어 있다.
- Runtime이 `source=project`, 프로젝트 기본 모델 및 `allowed_models`가 포함된 status를 push한다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 개인→프로젝트 상태 전환 | `personal` 상태에서 `source=project` status를 수신한다. | 개인 모델 선택값을 지워 다음 채팅부터 프로젝트 기본 모델을 사용한다. | 정상 | High |
| TC-02 | 프로젝트 모델 목록 표시 | status에 `allowed_models`를 포함한다. | 허용된 프로젝트 모델만 선택 목록으로 표시한다. | 정상 | High |
| TC-03 | 선택 가능 모델 없음 | `allowed_models`가 비어 있는 project status를 수신한다. | 프로젝트 모델 선택 UI를 제공하지 않고 기본 모델을 사용한다. | 경계 | Mid |
| TC-04 | LLM 전환 알림 | `source=llm` notification을 수신한다. | 기존 알림 채널로 전환 메시지를 표시하고 발신원을 `LLM`으로 표시한다. | 정상 | High |

## 4. 엣지 케이스 · 회귀 포인트

- 개인 모델명과 프로젝트 허용 모델명이 같아도 source 경계가 바뀌면 기존 override를 해제해야 한다.
- 구버전 Runtime의 status pull 응답 처리와 notification의 기존 발신원 라벨이 유지되어야 한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-04 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/notification/NotificationPayloadTest.java::llmSourceHasDisplayLabel` |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-01~TC-04 | ⚠️ 실행 차단 | `mvnw.cmd -pl davis-code-ide-plugin test`를 3회 시도했으나 외부 프로세스가 `p2-artifacts.properties.tycholock`을 점유해 테스트 시작 전 종료됨 |
| TC-01~TC-04 | 검토 완료 | `git diff --check` 통과, Java/JavaScript 변경 경로 정적 검토 |
