# DC-1587 개인 LLM provider 변경 시 모델명/URL/API키 초기화 (Eclipse)

| 항목 | 내용 |
|---|---|
| Jira | [DC-1587](https://sk-ai-act.atlassian.net/browse/DC-1587) |
| 작성자 | 김다은 |
| 관련 PR | (IDE 3종 동시 — vscode·intellij 동일 티켓) |
| 대상 컴포넌트 | eclipse |

## 1. 개요

VSCode에서 발견된 "개인 LLM provider 선택 화면/실제값 불일치" 버그(admin이 허용 목록에서 사용 중이던 provider를 지우면 화면과 실제 저장값이 어긋남)를 조사하는 과정에서, 3-IDE 일관성 점검 차원으로 Eclipse의 `PersonalLlmSection`을 확인했다. Eclipse는 `providerCombo`(SWT `Combo`)의 선택값을 위젯에서 직접 읽으므로 VSCode식 화면/실제값 불일치는 구조적으로 발생하지 않지만, provider를 바꿔도 이전 provider 기준의 모델명/Base URL/API 키가 그대로 남아있는 문제는 동일하게 있었다. 이번 변경은 `providerCombo`에 `SelectionListener`를 추가해, provider 선택이 바뀌면 `modelCombo`/`baseUrlText`/`apiKeyText`를 초기화한다.

변경 파일은 `davis-code-ide-plugin/src/main/java/com/skax/davis/ui/preference/PersonalLlmSection.java` 한 곳이다.

## 2. 사전 조건

- 개인 LLM(사용자 지정 LLM) 섹션이 포함된 Davis Preference Page가 열려 있어야 한다.
- 정책(`llm.policy.enabled`)이 켜져 있어 상세 위젯(provider/모델/URL/API키)이 렌더링된 상태여야 한다.
- Java 코드 변경이므로 `mvn test-compile`/`mvn verify`로 컴파일·기존 테스트 회귀를 확인한다.

## 3. 테스트 케이스

| ID | 시나리오 | 입력 / 절차 | 기대 결과 | 유형 | 우선순위 |
|---|---|---|---|---|---|
| TC-01 | provider 변경 시 필드 초기화 | provider=vllm, 모델명/Base URL/API 키를 입력해둔 상태에서 provider 드롭다운을 ollama로 변경 | 모델명·Base URL 입력칸이 비워지고, API 키 입력칸도 비워지며(저장된 키 유지 placeholder도 해제) 다시 입력해야 하는 상태가 된다 | 정상 | Mid |
| TC-02 | 동일 provider 재선택 시 회귀 | provider=vllm 상태에서 드롭다운을 열었다가 다시 vllm을 선택(값 변화 없음) | SWT `Combo`는 값이 실제로 바뀔 때만 `SWT.Selection`을 발생시키므로, 필드가 불필요하게 지워지지 않는다(값 변화가 없으므로 리스너 로직상 문제 없음) | 회귀 | Low |
| TC-03 | 저장 흐름 회귀 | TC-01 수행 후 새 모델명/URL/API 키를 입력하고 저장(performOk) | 새로 입력한 값 기준으로 정상 저장되며 이전 provider의 값이 섞여 들어가지 않는다 | 회귀 | High |

> 유형: 정상 / 경계 / 예외 / 회귀 · 우선순위: High / Mid / Low

## 4. 엣지 케이스 · 회귀 포인트

- **VSCode와의 구조적 차이**: Eclipse `Combo`는 `select()`/`getSelectionIndex()`가 곧 실제 렌더링 상태라 VSCode의 "화면엔 vllm처럼 보이지만 state는 openrouter" 같은 불일치는 애초에 발생하지 않는다. 이번 변경은 그 불일치 버그 자체의 수정이 아니라, "provider 변경 시 이전 값이 남는" 별개의 UX 정합성 문제를 3-IDE 공통으로 맞춘 것이다.
- **`apiKeyPlaceholderShown` 리셋 누락 주의**: API 키 필드를 그냥 비우기만 하고 `apiKeyPlaceholderShown`을 `false`로 안 돌리면, 포커스 아웃 시 `focusLost` 리스너가 "저장된 키 있음" placeholder를 다시 채워 넣어 방금 지운 게 무의미해진다. 이번 수정은 이 플래그도 함께 리셋한다.
- **정책이 꺼져 상세 위젯이 없는 경우**: `providerCombo`가 아직 생성되지 않았거나 disposed 상태일 수 있어, 리스너 내부에서도 null/disposed 체크 후 접근한다.

## 5. 자동화 테스트 매핑

| TC ID | 테스트 코드 경로 |
|---|---|
| TC-01~TC-03 | 자동화 없음 — SWT 위젯 조작이라 headless 단위 테스트 대상 아님(AGENTS.md §3 "UI 로직은 단위테스트 대상 아님", 선례: DC-1046 `PersonalLlmConfigSection`도 동일 사유로 수동 검증). 컴파일·기존 테스트 회귀는 `mvn test-compile`/`mvn verify`로 확인, 동작 검증은 Eclipse 실행 후 수동 |

## 6. 검증 결과

| 검증 | 결과 | 비고 |
|---|---|---|
| `mvnw test-compile` | ✅ Pass | BUILD SUCCESS |
| TC-01~TC-03 | Not run | Eclipse 실행 수동 확인 대상 |
