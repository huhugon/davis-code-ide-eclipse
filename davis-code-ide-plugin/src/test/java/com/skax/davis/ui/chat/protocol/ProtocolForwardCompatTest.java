package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 런타임이 앞서 갱신됐을 때(배포 매니페스트 기준으로 런타임은 플러그인과 독립적으로 올라간다)
 * 구버전 플러그인이 새 응답 필드를 만나도 파싱이 성립하는지 확인한다.
 *
 * <p>매퍼는 실제 핸들러와 같은 기본 {@link ObjectMapper}(FAIL_ON_UNKNOWN_PROPERTIES=true)를
 * 쓴다 — 관대함의 근거는 매퍼 설정이 아니라 모델의 어노테이션이어야 하기 때문이다.
 */
@DisplayName("프로토콜 data 모델 — 미지 필드 내성")
class ProtocolForwardCompatTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  @DisplayName("mcp_config_status — 봉투·서버·스키마 각 단계의 미지 필드를 무시하고 알려진 값은 보존한다")
  void mcpConfigStatus_unknownFieldsAtEveryLevel_parse() throws Exception {
    String json = "{"
        + "\"message\":\"\","
        + "\"policy_enabled\":true,"
        + "\"future_top_level\":{\"any\":1},"
        + "\"servers\":[{"
        + "  \"server_name\":\"jira\","
        + "  \"auth_mode\":\"credential_schema\","
        + "  \"configured\":true,"
        + "  \"credential_keys\":[\"JIRA_API_TOKEN\"],"
        + "  \"credential_schema\":[{\"key\":\"JIRA_API_TOKEN\",\"required\":true,\"future_entry\":\"x\"}],"
        + "  \"future_server\":[1,2,3]"
        + "}]"
        + "}";

    McpConfigMessage msg = mapper.readValue(json, McpConfigMessage.class);

    assertTrue(msg.policyEnabled);
    assertEquals(1, msg.servers.size());
    McpServerStatus server = msg.servers.get(0);
    assertEquals("jira", server.serverName);
    assertTrue(server.configured);
    assertEquals("JIRA_API_TOKEN", server.credentialSchema.get(0).key);
    assertTrue(server.credentialSchema.get(0).required);
  }

  @Test
  @DisplayName("mcp_config — convertValue 경로(핸들러와 동일)도 미지 필드를 견딘다")
  void mcpConfig_convertValuePath_toleratesUnknownField() {
    Map<String, Object> data = Map.of(
        "message", "적용되었습니다.",
        "policy_enabled", false,
        "servers", List.of(Map.of("server_name", "github", "future_server", "x")),
        "future_top_level", "x");

    McpConfigMessage msg = mapper.convertValue(data, McpConfigMessage.class);

    assertEquals("적용되었습니다.", msg.message);
    assertEquals("github", msg.servers.get(0).serverName);
  }

  @Test
  @DisplayName("tokenUsage — 새 지표와 새 컨텍스트 카테고리가 있어도 사용량이 사라지지 않는다")
  void tokenUsage_unknownMetricAndCategory_parse() throws Exception {
    String json = "{"
        + "\"inputTokens\":100,"
        + "\"outputTokens\":20,"
        + "\"totalTokens\":120,"
        + "\"contextLength\":32000,"
        + "\"futureMetric\":7,"
        + "\"contextBreakdown\":{"
        + "  \"systemPrompt\":10,\"agent\":5,\"memory\":1,\"skills\":2,"
        + "  \"conversation\":30,\"toolResults\":40,\"futureCategory\":9"
        + "}"
        + "}";

    TokenUsage usage = mapper.readValue(json, TokenUsage.class);

    assertEquals(Integer.valueOf(100), usage.getInputTokens());
    assertEquals(Integer.valueOf(120), usage.getTotalTokens());
    assertNotNull(usage.getContextBreakdown());
    assertEquals(Integer.valueOf(40), usage.getContextBreakdown().getToolResults());
  }

  @Test
  @DisplayName("turnUsage — 새 필드가 있어도 턴 수와 한도가 사라지지 않는다")
  void turnUsage_unknownField_parse() throws Exception {
    String json = "{\"turnCount\":45,\"maxTurns\":50,\"futureField\":1}";

    TurnUsage usage = mapper.readValue(json, TurnUsage.class);

    assertEquals(Integer.valueOf(45), usage.getTurnCount());
    assertEquals(Integer.valueOf(50), usage.getMaxTurns());
  }

  @Test
  @DisplayName("data로 역직렬화되는 모델은 모두 미지 필드를 무시하도록 선언돼 있다")
  void allDataModels_declareIgnoreUnknown() {
    Class<?>[] models = {
        WebSocketMessage.class,
        LlmConfigMessage.class,
        McpConfigMessage.class,
        McpServerStatus.class,
        McpCredentialSchemaEntry.class,
        ToolPermissionMessage.class,
        ToolPermissionRuleInfo.class,
        TokenUsage.class,
        ContextBreakdown.class,
        TurnUsage.class,
    };

    for (Class<?> model : models) {
      JsonIgnoreProperties annotation = model.getAnnotation(JsonIgnoreProperties.class);
      assertNotNull(annotation, model.getSimpleName() + "에 @JsonIgnoreProperties가 없다");
      assertTrue(annotation.ignoreUnknown(), model.getSimpleName() + "의 ignoreUnknown이 false다");
    }
  }
}
