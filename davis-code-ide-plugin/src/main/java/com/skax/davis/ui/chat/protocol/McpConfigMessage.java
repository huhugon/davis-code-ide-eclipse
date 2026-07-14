package com.skax.davis.ui.chat.protocol;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * WebSocket message payload for mcp_config requests/responses (DC-1225: personal MCP
 * server credentials, stdio only). Mirrors {@link LlmConfigMessage}'s DC-873 pattern,
 * extended to the one-server-has-many-keys shape of MCP credentials.
 *
 * <p>Request (mcp_config_set / mcp_config_test):
 * {@code {server_name, enabled, credentials}}
 *
 * <p>Request (mcp_config_status): {@code {server_name: null, enabled: true, credentials: {}}}
 *
 * <p>Response (mcp_config_status, ack, error):
 * {@code {message, servers: [McpServerStatus], policy_enabled}}
 *
 * <p>Credential values are never included in responses — only key names
 * ({@link McpServerStatus#credentialKeys}) and schema declarations.
 */
public class McpConfigMessage {

  // Request fields
  @JsonProperty("server_name")
  public String serverName;

  @JsonProperty("enabled")
  public boolean enabled = true;

  @JsonProperty("credentials")
  public Map<String, String> credentials = new HashMap<>();

  // Response fields only
  @JsonProperty("message")
  public String message;

  @JsonProperty("servers")
  public List<McpServerStatus> servers = new ArrayList<>();

  @JsonProperty("policy_enabled")
  public boolean policyEnabled;

  // DC-1227: mcp_oauth_complete push payload fields (Runtime → IDE only). Carries
  // refresh_token/client_id/token_endpoint on success so the IDE can persist them for
  // mcp_oauth_restore. Never present together with credential values above.
  @JsonProperty("oauth_server_name")
  public String oauthServerName;

  @JsonProperty("oauth_success")
  public Boolean oauthSuccess;

  @JsonProperty("refresh_token")
  public String refreshToken;

  @JsonProperty("client_id")
  public String clientId;

  @JsonProperty("token_endpoint")
  public String tokenEndpoint;

  @JsonProperty("oauth_error")
  public String oauthError;

  public McpConfigMessage() {}

  /**
   * Create request payload for mcp_config_set / mcp_config_test.
   */
  public static McpConfigMessage forRequest(String serverName, boolean enabled, Map<String, String> credentials) {
    McpConfigMessage msg = new McpConfigMessage();
    msg.serverName = serverName;
    msg.enabled = enabled;
    msg.credentials = credentials != null ? credentials : new HashMap<>();
    return msg;
  }

  /**
   * Create request payload for mcp_config_status (no target server — query all).
   */
  public static McpConfigMessage forStatusRequest() {
    McpConfigMessage msg = new McpConfigMessage();
    msg.serverName = null;
    msg.enabled = true;
    msg.credentials = new HashMap<>();
    return msg;
  }
}
