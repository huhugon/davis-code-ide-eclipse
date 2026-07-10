package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Personal credential schema entry for one MCP server (DC-1225).
 *
 * <p>Declares a key name the IDE should collect from the user — never contains the
 * actual secret value itself.
 */
public class McpCredentialSchemaEntry {

  @JsonProperty("key")
  public String key;

  @JsonProperty("required")
  public boolean required = true;

  public McpCredentialSchemaEntry() {}

  public McpCredentialSchemaEntry(String key, boolean required) {
    this.key = key;
    this.required = required;
  }
}
