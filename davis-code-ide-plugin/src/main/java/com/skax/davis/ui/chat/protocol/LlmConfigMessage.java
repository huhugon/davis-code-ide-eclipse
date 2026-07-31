package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * WebSocket message payload for llm_config requests/responses.
 *
 * <p>Request (llm_config_set / llm_config_test):
 * {@code {enabled, provider_type, model, base_url, api_key}}
 *
 * <p>Response (llm_config_status, ack, error):
 * {@code {source, enabled, provider_type, model, base_url, message, policy_enabled, allowed_providers, allowed_models}}
 *
 * <p>API key is never included in responses.
 *
 * <p>ignoreUnknown: Runtime이 응답에 필드를 추가(예: error의 "code")해도 파싱이 깨지지
 * 않아야 한다. 없으면 ChatWebSocketManager.handleLlmConfigMessage의 convertValue가
 * UnrecognizedPropertyException을 던지고 catch에서 조용히 삼켜져 리스너가 아예 통지받지
 * 못한다 — 그 결과 실제 에러 메시지 대신 20초 타임아웃만 보이게 된다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class LlmConfigMessage {
  @JsonProperty("enabled")
  public boolean enabled;

  @JsonProperty("provider_type")
  public String providerType;

  @JsonProperty("model")
  public String model;

  @JsonProperty("base_url")
  public String baseUrl;

  @JsonProperty("api_key")
  public String apiKey;

  // Response fields only
  @JsonProperty("source")
  public String source; // "personal" | "project"

  @JsonProperty("message")
  public String message;

  @JsonProperty("policy_enabled")
  public boolean policyEnabled;

  @JsonProperty("personal_llm_disabled")
  public boolean personalLlmDisabled;

  @JsonProperty("allowed_providers")
  public String allowedProviders;

  /**
   * DC-1322: 프로젝트 LLM 모드(source=="project")일 때만 의미 있는, 채팅 요청별 모델
   * 오버라이드 허용 목록(csv). 개인 LLM 모드면 Runtime이 항상 빈 문자열로 내려준다.
   * 빈 문자열(또는 필드 누락) = 오버라이드 전부 불허(fail-closed).
   */
  @JsonProperty("allowed_models")
  public String allowedModels;

  /** DC-1319: llm_config_models 응답 전용 — endpoint가 서빙하는 모델 id 목록. */
  @JsonProperty("models")
  public java.util.List<String> models;

  public LlmConfigMessage() {}

  /**
   * Create request payload for llm_config_set / llm_config_test.
   */
  public static LlmConfigMessage forRequest(
      boolean enabled,
      String providerType,
      String model,
      String baseUrl,
      String apiKey
  ) {
    LlmConfigMessage msg = new LlmConfigMessage();
    msg.enabled = enabled;
    msg.providerType = providerType;
    msg.model = model;
    msg.baseUrl = baseUrl;
    msg.apiKey = apiKey;
    return msg;
  }

  /**
   * Create response payload for llm_config_status.
   */
  public static LlmConfigMessage forStatusResponse(
      String source,
      boolean enabled,
      String providerType,
      String model,
      String baseUrl,
      String message,
      boolean policyEnabled,
      String allowedProviders
  ) {
    LlmConfigMessage msg = new LlmConfigMessage();
    msg.source = source;
    msg.enabled = enabled;
    msg.providerType = providerType;
    msg.model = model;
    msg.baseUrl = baseUrl;
    msg.message = message;
    msg.policyEnabled = policyEnabled;
    msg.allowedProviders = allowedProviders;
    return msg;
  }
}
