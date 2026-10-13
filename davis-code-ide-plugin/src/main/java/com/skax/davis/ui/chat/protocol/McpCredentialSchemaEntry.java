package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Personal credential schema entry for one MCP server (DC-1225).
 *
 * <p>Declares a key name the IDE should collect from the user — never contains the
 * actual secret value itself.
 *
 * <p>ignoreUnknown: {@link McpConfigMessage}와 같은 이유 — 스키마 항목에 필드가 추가돼도
 * 서버 목록 전체가 드롭되지 않아야 한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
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
