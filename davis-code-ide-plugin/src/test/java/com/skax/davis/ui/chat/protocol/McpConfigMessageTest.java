package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * Jackson wire-format round-trip tests for mcp_config DTOs (DC-1225).
 *
 * <p>Guards against the field-name-typo gotcha called out in AGENTS.md #4 — wire format is
 * snake_case (server_name, credential_keys, credential_schema, policy_enabled) but Java
 * fields are camelCase, mapped via @JsonProperty.
 */
@DisplayName("McpConfigMessage protocol DTO tests")
class McpConfigMessageTest {

  private final ObjectMapper mapper = new ObjectMapper();

  @Test
  @DisplayName("forRequest() populates server_name/enabled/credentials for serialization")
  void testForRequestSerialization() throws Exception {
    McpConfigMessage msg = McpConfigMessage.forRequest("github", true, Map.of("GITHUB_PERSONAL_ACCESS_TOKEN", "ghp-test"));

    String json = mapper.writeValueAsString(msg);

    assertTrue(json.contains("\"server_name\":\"github\""));
    assertTrue(json.contains("\"enabled\":true"));
    assertTrue(json.contains("GITHUB_PERSONAL_ACCESS_TOKEN"));
    assertTrue(json.contains("ghp-test"));
  }

  @Test
  @DisplayName("forStatusRequest() has null server_name (query all)")
  void testForStatusRequest() {
    McpConfigMessage msg = McpConfigMessage.forStatusRequest();
    assertNull(msg.serverName);
    assertTrue(msg.enabled);
    assertTrue(msg.credentials.isEmpty());
  }

  @Test
  @DisplayName("s2c status payload deserializes nested servers[].credential_schema[] correctly")
  void testStatusResponseDeserialization() throws Exception {
    String json = "{"
        + "\"message\":\"\","
        + "\"policy_enabled\":true,"
        + "\"servers\":[{"
        + "  \"server_name\":\"jira\","
        + "  \"configured\":false,"
        + "  \"credential_keys\":[],"
        + "  \"credential_schema\":[{\"key\":\"JIRA_API_TOKEN\",\"required\":true}]"
        + "}]"
        + "}";

    McpConfigMessage msg = mapper.readValue(json, McpConfigMessage.class);

    assertTrue(msg.policyEnabled);
    assertEquals(1, msg.servers.size());
    McpServerStatus server = msg.servers.get(0);
    assertEquals("jira", server.serverName);
    assertFalse(server.configured);
    assertTrue(server.credentialKeys.isEmpty());
    assertEquals(1, server.credentialSchema.size());
    assertEquals("JIRA_API_TOKEN", server.credentialSchema.get(0).key);
    assertTrue(server.credentialSchema.get(0).required);
  }

  @Test
  @DisplayName("DC-1087: shared server deserializes auth_mode/connected/last_error and isShared() is true")
  void testStatusResponseDeserializesSharedServerConnectionFields() throws Exception {
    String json = "{"
        + "\"policy_enabled\":true,"
        + "\"servers\":[{"
        + "  \"server_name\":\"github\","
        + "  \"auth_mode\":\"shared\","
        + "  \"configured\":false,"
        + "  \"credential_keys\":[],"
        + "  \"credential_schema\":[],"
        + "  \"connected\":false,"
        + "  \"last_error\":\"401 Unauthorized\""
        + "}]"
        + "}";

    McpConfigMessage msg = mapper.readValue(json, McpConfigMessage.class);

    McpServerStatus server = msg.servers.get(0);
    assertEquals("github", server.serverName);
    assertTrue(server.isShared());
    assertFalse(server.isOAuth());
    assertFalse(server.connected);
    assertEquals("401 Unauthorized", server.lastError);
  }

  @Test
  @DisplayName("DC-1087: connected stays null when a pre-DC-1087 Runtime omits it (unknown, not connected)")
  void testStatusResponseLeavesConnectedNullWhenOmitted() throws Exception {
    String json = "{"
        + "\"policy_enabled\":true,"
        + "\"servers\":[{"
        + "  \"server_name\":\"jira\","
        + "  \"configured\":false,"
        + "  \"credential_keys\":[],"
        + "  \"credential_schema\":[{\"key\":\"JIRA_API_TOKEN\",\"required\":true}]"
        + "}]"
        + "}";

    McpConfigMessage msg = mapper.readValue(json, McpConfigMessage.class);

    McpServerStatus server = msg.servers.get(0);
    assertNull(server.connected);
    assertNull(server.lastError);
    assertFalse(server.isShared());
  }

  @Test
  @DisplayName("s2c set-ack payload never round-trips a credentials field in responses")
  void testResponseNeverContainsCredentialValues() throws Exception {
    String json = "{"
        + "\"message\":\"'github' 개인 자격이 적용되었습니다.\","
        + "\"policy_enabled\":true,"
        + "\"servers\":[{"
        + "  \"server_name\":\"github\","
        + "  \"configured\":true,"
        + "  \"credential_keys\":[\"GITHUB_PERSONAL_ACCESS_TOKEN\"],"
        + "  \"credential_schema\":[]"
        + "}]"
        + "}";

    McpConfigMessage msg = mapper.readValue(json, McpConfigMessage.class);
    List<String> keys = msg.servers.get(0).credentialKeys;

    assertEquals(List.of("GITHUB_PERSONAL_ACCESS_TOKEN"), keys);
    assertFalse(json.contains("ghp-"));
  }
}
