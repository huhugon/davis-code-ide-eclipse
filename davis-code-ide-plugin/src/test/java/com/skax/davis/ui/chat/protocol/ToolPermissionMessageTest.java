package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Jackson wire-format round-trip tests for tool_permission DTOs (DC-1502).
 *
 * <p>Guards against the field-name-typo gotcha called out in AGENTS.md #4 — wire format is
 * snake_case (rule_id, args_pattern, session_rules_included) but Java fields are camelCase,
 * mapped via @JsonProperty.
 */
@DisplayName("ToolPermissionMessage protocol DTO tests")
class ToolPermissionMessageTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  @DisplayName("forRevokeRequest() populates rule_id/source for serialization")
  void testForRevokeRequestSerialization() throws Exception {
    ToolPermissionMessage msg = ToolPermissionMessage.forRevokeRequest("rule-abc", "local");

    String json = mapper.writeValueAsString(msg);

    assertTrue(json.contains("\"rule_id\":\"rule-abc\""));
    assertTrue(json.contains("\"source\":\"local\""));
  }

  @Test
  @DisplayName("forStatusOrResetRequest() has null rule_id/source (query/reset all)")
  void testForStatusOrResetRequest() {
    ToolPermissionMessage msg = ToolPermissionMessage.forStatusOrResetRequest();
    assertNull(msg.ruleId);
    assertNull(msg.source);
  }

  @Test
  @DisplayName("s2c status payload deserializes rules[] (local+session mixed) correctly")
  void testStatusResponseDeserialization() throws Exception {
    String json = "{"
        + "\"message\":\"\","
        + "\"session_rules_included\":true,"
        + "\"rules\":[{"
        + "  \"rule_id\":\"rule-fixture-local-0001\","
        + "  \"tool_name\":\"run_command\","
        + "  \"permission\":\"allow\","
        + "  \"args_pattern\":\"git\","
        + "  \"source\":\"local\","
        + "  \"created_at\":\"2026-01-01T00:00:00Z\""
        + "},{"
        + "  \"rule_id\":\"rule-fixture-session-0001\","
        + "  \"tool_name\":\"save_memory\","
        + "  \"permission\":\"allow\","
        + "  \"args_pattern\":null,"
        + "  \"source\":\"session\","
        + "  \"created_at\":\"2026-01-01T00:00:00Z\""
        + "}]"
        + "}";

    ToolPermissionMessage msg = mapper.readValue(json, ToolPermissionMessage.class);

    assertTrue(msg.sessionRulesIncluded);
    assertEquals(2, msg.rules.size());

    ToolPermissionRuleInfo local = msg.rules.get(0);
    assertEquals("run_command", local.toolName);
    assertEquals("git", local.argsPattern);
    assertTrue(local.isLocal());

    ToolPermissionRuleInfo session = msg.rules.get(1);
    assertEquals("save_memory", session.toolName);
    assertNull(session.argsPattern);
    assertFalse(session.isLocal());
  }

  @Test
  @DisplayName("s2c reset payload with empty rules[] after clearing all")
  void testResetResponseEmptyRules() throws Exception {
    String json = "{"
        + "\"message\":\"도구 허용 설정을 초기화했습니다. (local 1건)\","
        + "\"session_rules_included\":true,"
        + "\"rules\":[]"
        + "}";

    ToolPermissionMessage msg = mapper.readValue(json, ToolPermissionMessage.class);

    assertTrue(msg.rules.isEmpty());
    assertTrue(msg.message.contains("초기화"));
  }

  @Test
  @DisplayName("unknown fields in response are ignored (forward-compat, AGENTS.md #13)")
  void testUnknownFieldsIgnored() throws Exception {
    String json = "{"
        + "\"message\":\"\","
        + "\"session_rules_included\":false,"
        + "\"rules\":[],"
        + "\"future_field\":\"unexpected\""
        + "}";

    assertDoesNotThrow(() -> mapper.readValue(json, ToolPermissionMessage.class));
  }
}
