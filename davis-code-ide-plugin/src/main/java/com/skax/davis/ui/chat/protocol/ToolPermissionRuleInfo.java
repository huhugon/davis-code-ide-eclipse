package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 도구 허용 룰 1건 (DC-1502). local_allow(영속, project 범위)와 session_allow(비영속,
 * chat_id 범위) 두 저장소를 {@link #source}("local"|"session")로 구분해 하나의 표현으로
 * 통일해 노출한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ToolPermissionRuleInfo {

  @JsonProperty("rule_id")
  public String ruleId;

  @JsonProperty("tool_name")
  public String toolName;

  @JsonProperty("permission")
  public String permission;

  @JsonProperty("args_pattern")
  public String argsPattern;

  @JsonProperty("source")
  public String source;

  @JsonProperty("created_at")
  public String createdAt;

  public ToolPermissionRuleInfo() {}

  public boolean isLocal() {
    return "local".equals(source);
  }
}
