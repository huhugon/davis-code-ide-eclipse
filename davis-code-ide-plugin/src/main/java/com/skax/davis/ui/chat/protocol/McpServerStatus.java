package com.skax.davis.ui.chat.protocol;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Personal-eligible MCP server status (DC-1225: Runtime → IDE, mcp_config_status).
 *
 * <p>Never contains credential values — only the server name, whether personal
 * credentials are currently applied, which key names are set, and the schema of
 * keys the server expects (for servers not yet configured too).
 */
public class McpServerStatus {

  @JsonProperty("server_name")
  public String serverName;

  @JsonProperty("configured")
  public boolean configured;

  @JsonProperty("credential_keys")
  public List<String> credentialKeys = new ArrayList<>();

  @JsonProperty("credential_schema")
  public List<McpCredentialSchemaEntry> credentialSchema = new ArrayList<>();

  public McpServerStatus() {}
}
