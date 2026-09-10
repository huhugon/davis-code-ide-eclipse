# DC-1339 런타임 업데이트 후에도 MCP·LLM 설정 화면이 동작하게

| 항목          | 내용                                                      |
| ------------- | --------------------------------------------------------- |
| Jira          | [DC-1339](https://sk-ai-act.atlassian.net/browse/DC-1339) |
| 작성자        | skcc-20073960                                             |
| 관련 PR       | (PR 생성 후 업데이트)                                     |
| 대상 컴포넌트 | eclipse                                                   |

## 1. 개요

Eclipse의 WebSocket 수신은 봉투(`WebSocketMessage`)와 data 본문 모델 2단으로 파싱된다. 봉투에는 `@JsonIgnoreProperties(ignoreUnknown=true)`가 있어 봉투 필드 추가는 안전했지만, data 본문 모델 일부에는 없었다. 핸들러가 매 호출 기본 `ObjectMapper`(`FAIL_ON_UNKNOWN_PROPERTIES=true`)로 `convertValue(data, X.class)`를 호출하므로, 런타임이 응답에 새 필드를 추가하면 예외가 나고 `catch`가 응답을 버려 리스너가 통지받지 못했다.

증상은 개인 MCP 설정 화면의 서버 목록이 빈 채로 남고, 자격 저장·테스트가 20초 뒤 "시간 초과"로 끝나는 것이다. 채팅에는 영향이 없고 크래시도 없어 원인을 확인하기 어렵다. 토큰 사용량(`tokenUsage`) 경로는 `catch` 본문이 비어 있어 로그조차 남지 않은 채 컨텍스트 사용량 표시만 사라졌다.

런타임은 배포 매니페스트에서 플러그인과 독립적으로 갱신되므로 버전 스큐는 상시 발생한다. 런타임 모델은 새 필드마다 "구 IDE 무시, 하위호환"을 전제로 선언하고 있어, Eclipse가 모르는 필드를 무시해야 그 전제가 성립한다.

적용 범위: 미적용 모델 5개(`McpConfigMessage`, `McpServerStatus`, `McpCredentialSchemaEntry`, `TokenUsage`, `ContextBreakdown`)에 어노테이션을 부여했다. 공용 관대 ObjectMapper 대신 모델별 어노테이션을 택한 이유는, 핸들러가 각자 `new ObjectMapper()`를 만드는 구조라 앞으로 추가될 핸들러가 다시 기본 매퍼를 써도 어노테이션은 그대로 작동하기 때문이다.

## 2. 사전 조건

- `mvn -pl davis-code-ide-plugin test`로 실행 (Tycho surefire).
- 수동 검증 시 런타임 응답에 임의 필드를 추가한 상태에서 설정 화면을 연다.

## 3. 테스트 케이스

| ID    | 시나리오                          | 입력 / 절차                                                                             | 기대 결과                                              | 유형 | 우선순위 |
| ----- | --------------------------------- | --------------------------------------------------------------------------------------- | ------------------------------------------------------ | ---- | -------- |
| TC-01 | mcp_config_status 미지 필드 내성  | 봉투·서버 항목·자격 스키마 각 단계에 미지 필드를 넣은 status 응답을 `readValue`         | 예외 없이 파싱, 알려진 값 전부 보존                    | 정상 | High     |
| TC-02 | 핸들러와 동일한 convertValue 경로 | Map 형태 data에 미지 필드를 넣고 `convertValue(data, McpConfigMessage.class)`           | 예외 없이 파싱, 서버 목록 유지                         | 정상 | High     |
| TC-03 | tokenUsage 미지 지표·카테고리     | 새 지표와 새 컨텍스트 카테고리를 포함한 tokenUsage를 `readValue`                        | 예외 없이 파싱, 기존 지표·분해값 보존                  | 정상 | High     |
| TC-04 | data 모델 선언 가드               | data로 역직렬화되는 모델 9종의 `@JsonIgnoreProperties(ignoreUnknown)` 선언을 리플렉션 확인 | 전부 선언돼 있음                                       | 회귀 | Mid      |
| TC-05 | 프로토콜 골든 픽스처 회귀 없음    | 기존 계약 테스트 실행                                                                   | 직렬화 출력 불변 (ignoreUnknown은 역직렬화에만 작용)   | 회귀 | High     |

## 4. 엣지 케이스 · 회귀 포인트

- `ignoreUnknown`은 역직렬화에만 작용해 wire 출력이 바뀌지 않는다 — 골든 픽스처 계약 테스트에 영향 없음.
- `MessageFactory`의 `tokenUsage` 파싱 실패 경고는 **지연 생성 로거**로 넣었다. `DavisLogger` 생성자가 Eclipse Platform 로그와 preference에 접근하므로 static 필드로 두면 Tycho-surefire에서 클래스 init이 깨져 `MessageFactory`를 쓰는 모든 테스트가 ERROR가 된다 (AGENTS.md 함정 11).
- 설정 응답 핸들러 3종(`mcp_config`, `llm_config`, `tool_permission`)의 `catch` 경고에 action과 예외 타입을 추가했다 — 파싱 실패 시 로그만으로 원인을 확인할 수 있게.
- `ChatResponse`·`PersonalMcpStatus`는 Jackson 역직렬화 경로가 없어 대상이 아니다 (각각 Map 수동 추출, preference 기반 생성).

## 5. 자동화 테스트 매핑

| TC ID              | 테스트 코드 경로                                                              |
| ------------------ | ----------------------------------------------------------------------------- |
| TC-01 ~ TC-04      | `davis-code-ide-plugin/src/test/java/com/skax/davis/ui/chat/protocol/ProtocolForwardCompatTest.java` |
| TC-05              | `.../protocol/ProtocolFixtureContractTest.java` (기존)                        |

수정 전 코드에서 TC-01·TC-02·TC-03이 `UnrecognizedPropertyException`으로, TC-04가 단언 실패로 RED임을 stash 비교로 확인했다.

## 6. 검증 결과

| 검증                                              | 결과 | 비고                                    |
| ------------------------------------------------- | ---- | --------------------------------------- |
| `mvn -pl davis-code-ide-plugin test -Dtest=ProtocolForwardCompatTest` | Pass | 4건, 수정 전 RED(실패 1·오류 3) 확인    |
| `mvn -pl davis-code-ide-plugin test` (전체)       | Pass | 804건, 실패·오류 0                      |
