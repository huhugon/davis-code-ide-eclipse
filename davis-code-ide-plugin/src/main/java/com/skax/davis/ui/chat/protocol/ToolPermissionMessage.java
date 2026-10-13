package com.skax.davis.ui.chat.protocol;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * WebSocket message payload for tool_permission requests/responses (DC-1502: 이 PC에 저장된
 * local_allow/session_allow 도구 허용 룰 조회·해제). {@link McpConfigMessage}의 "kind당
 * Data/Message 1개 공유" 관례를 그대로 따른다 — status/revoke/reset 세 액션이 모두 이
 * 하나의 모양을 쓴다.
 *
 * <p>Request (tool_permission_status / tool_permission_reset): {@code {rule_id: null, source: null}}
 * <p>Request (tool_permission_revoke): {@code {rule_id, source}}
 * <p>Response (세 액션 공통): {@code {message, rules: [ToolPermissionRuleInfo], session_rules_included}}
 * — rules는 처리 후 현재 상태 전체 목록이라 revoke/reset도 재조회 없이 화면을 바로 갱신할 수 있다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ToolPermissionMessage {

  // Request fields (revoke만 사용, status/reset은 null 그대로 전송)
  @JsonProperty("rule_id")
  public String ruleId;

  @JsonProperty("source")
  public String source;

  // Response fields only
  @JsonProperty("message")
  public String message;

  @JsonProperty("rules")
  public List<ToolPermissionRuleInfo> rules = new ArrayList<>();

  @JsonProperty("session_rules_included")
  public boolean sessionRulesIncluded;

  public ToolPermissionMessage() {}

  /** tool_permission_status / tool_permission_reset 요청 페이로드 생성. */
  public static ToolPermissionMessage forStatusOrResetRequest() {
    return new ToolPermissionMessage();
  }

  /** tool_permission_revoke 요청 페이로드 생성. */
  public static ToolPermissionMessage forRevokeRequest(String ruleId, String source) {
    ToolPermissionMessage msg = new ToolPermissionMessage();
    msg.ruleId = ruleId;
    msg.source = source;
    return msg;
  }
}
