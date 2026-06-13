package com.skax.davis.ui.preference;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Helper for Personal LLM UI logic (policy filtering, provider restrictions).
 * Decoupled from OSGi to allow pure unit testing.
 */
public final class PersonalLlmUiHelper {

  private static final List<String> DEFAULT_PROVIDERS =
      Arrays.asList("vllm", "ollama", "openai", "openrouter");

  private PersonalLlmUiHelper() {}

  /**
   * Get available providers based on policy.
   * If policy is disabled or allowed_providers is empty, returns default list.
   * Otherwise returns intersection of default and allowed.
   */
  public static List<String> getAvailableProviders(LlmConfigPolicy policy) {
    if (policy == null || !policy.enabled()) {
      return Collections.emptyList();
    }

    String allowed = policy.allowedProviders();
    if (allowed == null || allowed.trim().isEmpty()) {
      return DEFAULT_PROVIDERS;
    }

    Set<String> allowedSet = Arrays.stream(allowed.split(","))
        .map(String::trim)
        .filter(s -> !s.isEmpty())
        .collect(Collectors.toSet());

    return DEFAULT_PROVIDERS.stream()
        .filter(allowedSet::contains)
        .collect(Collectors.toList());
  }

  /**
   * Get message to display when policy is disabled.
   */
  public static String getPolicyDisabledMessage() {
    return "관리자가 사용자 지정 LLM을 허용하지 않았습니다";
  }

  /**
   * Get message when API key is stored.
   */
  public static String getApiKeySavedMessage() {
    return "(저장됨 — 변경하려면 입력)";
  }
}
