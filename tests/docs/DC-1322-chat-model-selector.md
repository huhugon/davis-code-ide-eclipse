# DC-1322 Eclipse 채팅 모델 선택 및 전환 표시

| 항목 | 내용 |
|---|---|
| Jira | DC-1322 |
| 작성자 | skcc-daeun |
| 관련 PR | 미생성 |
| 대상 컴포넌트 | eclipse |

## 1. 개요

Eclipse 채팅 입력창에서 현재 적용 모델을 확인하고 메시지별로 다른 모델을 선택할 수 있는지 검증한다.
모델이 바뀐 사용자 턴에는 전환 안내선이 정확히 표시되고, 개인 LLM 재연결과 설정 화면 확장에서도 기존 동작이 유지되는지 확인한다.

## 2. 사전 조건

- Java 17 이상으로 Eclipse 플러그인을 실행할 수 있어야 한다.
- Runtime WebSocket 연결이 정상이어야 한다.
- 프로젝트 LLM 검증 시 `allowed_models`에 2개 이상의 모델을 설정한다.
- 개인 LLM 검증 시 provider, model, base URL 및 API key를 저장한다.
- 다크 테마와 라이트 테마에서 각각 채팅 WebView를 확인한다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | 현재 모델 표시 | Runtime 연결 후 채팅 입력창의 모델 선택 버튼을 확인한다. | 아이콘이나 안내 문구 대신 현재 실제 모델명이 표시된다. | 정상 | High |
| TC-02 | 모델 목록 표시 | 모델 선택 버튼 또는 `/model` 자동완성을 연다. | 현재 모델이 실제 모델명으로 첫 항목에 표시되고 체크 표시가 붙으며, 선택 가능한 모델이 중복 없이 노출된다. | 정상 | High |
| TC-03 | 메시지별 모델 선택 | 기본 모델과 다른 모델을 선택하고 메시지를 전송한다. | 해당 요청의 `chat_request.data.model`에 선택 모델이 포함되며 이후 버튼 라벨도 선택 모델을 표시한다. | 정상 | High |
| TC-04 | 최초 사용자 턴 | 새 채팅에서 첫 메시지를 전송한다. | 비교할 이전 모델이 없으므로 모델 변경 안내선이 표시되지 않는다. | 경계 | High |
| TC-05 | 동일 모델 연속 사용 | 같은 모델로 사용자 메시지를 연속 전송한다. | 사용자 턴 사이에 모델 변경 안내선이 표시되지 않는다. | 경계 | High |
| TC-06 | 모델 변경 턴 | `qwen3.5-122b` 사용 후 `qwen3.6-35b`를 선택해 다음 메시지를 전송한다. | 새 사용자 버블 앞에 `Model changed from qwen3.5-122b to qwen3.6-35b` 안내선이 표시된다. | 정상 | High |
| TC-07 | 모델 변경 표시 스타일 | TC-06을 다크·라이트 테마에서 확인한다. | 안내 양옆 점선이 충분한 대비와 밀도로 표시되고, 안내선 아래 사용자 턴과 28px 간격이 유지된다. | 회귀 | Mid |
| TC-08 | 히스토리 복원 | 서로 다른 모델로 작성된 턴이 있는 채팅을 저장한 뒤 다시 연다. | 저장된 요청 모델을 기준으로 변경된 턴 앞에만 안내선이 복원된다. | 정상 | High |
| TC-09 | 개인 LLM 재연결 | 유효한 개인 LLM 설정을 저장하고 Runtime을 재연결한다. | 설정 화면에서 Apply를 다시 누르지 않아도 개인 LLM 설정이 Runtime에 동기화되고 모델 선택기가 활성화된다. | 회귀 | High |
| TC-10 | 구버전 Runtime 호환 | `allowed_models`가 없는 `llm_config_status`를 수신한다. | 역직렬화 오류 없이 상태가 처리되고 모델 선택기는 fail-closed로 동작한다. | 예외 | High |
| TC-11 | 사용자 지정 LLM 설정 확장 | Eclipse 설정에서 `사용자 지정 LLM 사용`을 선택해 상세 필드를 펼친다. | 설정 페이지 내부에 두 번째 스크롤바가 생기지 않고 Eclipse 설정 창의 바깥쪽 스크롤만 표시된다. | 회귀 | Mid |

## 4. 회귀 케이스 · 장애 시나리오

- 개인 LLM 정책이 비활성화됐거나 프로젝트 `allowed_models`가 비어 있으면 모델 선택기를 노출하지 않는다.
- 모델 목록 비동기 조회 중 기존 선택 모델이 사라지면 기본 모델로 안전하게 복귀한다.
- 모델명에 JavaScript 특수문자가 포함돼도 `StringEscapeUtil.escapeJavaScript()`를 거쳐 안내선 스크립트가 깨지지 않아야 한다.
- 새 채팅 또는 다른 히스토리로 전환할 때 직전 세션의 모델 비교 기준이 남아 잘못된 안내선을 만들지 않아야 한다.
- 사용자 지정 LLM 상세 영역을 접고 펼쳐도 설정 필드가 잘리거나 중첩 스크롤이 생기지 않아야 한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-03, TC-10 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/LlmConfigMessageTest.java` |
| TC-03 | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ProtocolFixtureContractTest.java` |
| TC-01, TC-02, TC-04~TC-09, TC-11 | SWT Browser 기반 UI 수동 검증 |

## 6. 검증 결과

| TC ID | 결과 | 비고 |
|---|---|---|
| TC-03, TC-10 | 실행 실패 | `./mvnw.cmd -pl davis-code-ide-plugin test -Dtest=LlmConfigMessageTest` 실행 시 공용 Maven 저장소의 `p2-artifacts.properties.tycholock` 획득 시간 초과로 테스트 시작 전 종료 |
| TC-01, TC-02, TC-04~TC-09, TC-11 | 미완료 | Eclipse 플러그인 수동 검증 필요 |
