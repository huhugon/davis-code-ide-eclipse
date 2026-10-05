# 프로토콜 모델·픽스처 — 함정

이 레포 AGENTS.md 의 함정 항목 중 프로토콜 필드명, 픽스처, data 모델 파싱, static 로거 초기화에 관한 것이다. 이 영역을 고치거나 리뷰하기 전에 읽는다.

#### 4. 프로토콜 필드명 오타
- **증상**: s2c 메시지 파싱 실패. JSON 필드명과 Java 필드명 불일치.
- **원인**: wire format은 camelCase (reqId, chatId) 이지만 Java 필드는 snake_case 주석처리 누락.
- **대응**: Jackson @JsonProperty 또는 @JsonAlias로 명시적 매핑.

#### 6. 프로토콜 fixture 수정의 유혹
- **증상**: 테스트 실패 시 fixture JSON을 고쳐서 통과시키려는 유혹.
- **대응**: **절대 금지**. 픽스처는 Runtime 정본. 대신:
  1. IDE 코드를 fixture에 맞춘다 (직렬화/파싱 로직 수정).
  2. 또는 Runtime 정본을 먼저 수정하고 sync PR을 기다린다.

#### 11. OSGi 의존 static 필드가 단위 테스트 클래스 init을 깨뜨림
- **증상**: 순수 로직 테스트인데 `ExceptionInInitializerError` → `NoClassDefFoundError: Could not initialize class ...`로 해당 클래스의 모든 테스트가 ERROR.
- **원인**: 대상 클래스 — 또는 **호출 체인의 어느 클래스든** — 에 `LoggerFactory.getLogger(...)` 같은 Eclipse Platform 의존 static 필드가 있으면 Tycho-surefire 환경에서 클래스 init이 실패한다. 예: `PluginUniqueId.createReqId()`를 부르는 메서드는 `PluginUniqueId`의 static logger 때문에 순수 유닛 테스트 대상이 될 수 없다.
- **대응**: 순수 로직을 의존성 없는 클래스로 추출하고 테스트는 추출 클래스를 대상으로 한다 (선례: `VersionChecker` → `runtime/update/VersionComparator` 위임). `mvn test-compile` 통과 ≠ 테스트 통과 — static init 실패는 런타임이므로 `mvn verify`로 확인. `ExceptionInInitializerError`는 `Error`라 `catch (Exception)`으로 못 잡는다.

#### 13. data 모델 strict 파싱 (모르는 필드에 깨짐)
- **증상**: 런타임이 config류 응답(mcp_config, llm_config 등)에 새 필드를 추가하면 해당 설정 UI가 빈 목록·무응답이 된다 (채팅 정상, 크래시 없음).
- **원인**: 핸들러는 매 호출 기본 `new ObjectMapper()`(FAIL_ON_UNKNOWN_PROPERTIES=true)로 `convertValue(data, X.class)`를 호출한다. 모델이 모르는 필드를 허용하지 않으면 예외가 나고 try/catch가 응답을 버려 리스너가 통지받지 못한다. 런타임은 배포 매니페스트 기준으로 플러그인과 독립 갱신되므로 버전 스큐는 상시 발생한다.
- **대응**: `data`로 역직렬화되는 모델에는 **반드시 `@JsonIgnoreProperties(ignoreUnknown=true)`를 붙인다**. 런타임 프로토콜은 필드 추가(additive)를 하위호환으로 전제하며, Eclipse도 모르는 필드를 무시해야 그 전제가 성립한다 (VSCode·IntelliJ는 이미 관대). 현재 대상 모델(WebSocketMessage, LlmConfigMessage, McpConfigMessage, McpServerStatus, McpCredentialSchemaEntry, ToolPermissionMessage, ToolPermissionRuleInfo, TokenUsage, ContextBreakdown)은 전부 선언돼 있고, `ProtocolForwardCompatTest`가 이를 리플렉션으로 강제한다 — **새 data 모델을 추가하면 그 목록에도 넣을 것**. 채팅 경로(`ChatResponse`)는 `MessageFactory`의 수동 Map 추출이라 이 함정과 무관하다.
- **함께 볼 것**: 파싱 실패 경고를 새로 추가할 때 `MessageFactory` 같은 프로토콜 클래스에 static 로거 필드를 두지 말 것 — 함정 11에 걸린다. 실패 경로에서 지연 생성한다.
