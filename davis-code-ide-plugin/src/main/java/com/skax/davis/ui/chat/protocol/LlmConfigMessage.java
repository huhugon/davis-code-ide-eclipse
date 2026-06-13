package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * WebSocket message payload for llm_config requests/responses.
 *
 * <p>Request (llm_config_set / llm_config_test):
 * {@code {enabled, provider_type, model, base_url, api_key}}
 *
 * <p>Response (llm_config_status, ack, error):
 * {@code {source, enabled, provider_type, model, base_url, message, policy_enabled, allowed_providers}}
 *
 * <p>API key is never included in responses.
 */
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

  @JsonProperty("allowed_providers")
  public String allowedProviders;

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
