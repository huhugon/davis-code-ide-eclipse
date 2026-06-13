package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("LlmConfigPolicy tests")
class LlmConfigPolicyTest {

  @Test
  @DisplayName("disabled() returns disabled policy")
  void testDisabled() {
    LlmConfigPolicy policy = LlmConfigPolicy.disabled();
    assertFalse(policy.enabled());
    assertEquals("", policy.allowedProviders());
  }

  @Test
  @DisplayName("isProviderAllowed() returns false when policy disabled")
  void testIsProviderAllowedWhenDisabled() {
    LlmConfigPolicy policy = new LlmConfigPolicy(false, "vllm,openai");
    assertFalse(policy.isProviderAllowed("vllm"));
  }

  @Test
  @DisplayName("isProviderAllowed() returns true when enabled and provider in list")
  void testIsProviderAllowedInList() {
    LlmConfigPolicy policy = new LlmConfigPolicy(true, "vllm,openai");
    assertTrue(policy.isProviderAllowed("vllm"));
    assertTrue(policy.isProviderAllowed("openai"));
  }

  @Test
  @DisplayName("isProviderAllowed() returns false when enabled but provider not in list")
  void testIsProviderAllowedNotInList() {
    LlmConfigPolicy policy = new LlmConfigPolicy(true, "vllm,openai");
    assertFalse(policy.isProviderAllowed("anthropic"));
  }

  @Test
  @DisplayName("isProviderAllowed() returns true when enabled and list empty (all allowed)")
  void testIsProviderAllowedEmptyList() {
    LlmConfigPolicy policy = new LlmConfigPolicy(true, "");
    assertTrue(policy.isProviderAllowed("vllm"));
    assertTrue(policy.isProviderAllowed("openai"));
    assertTrue(policy.isProviderAllowed("any"));
  }

  @Test
  @DisplayName("isProviderAllowed() handles whitespace in provider list")
  void testIsProviderAllowedWithWhitespace() {
    LlmConfigPolicy policy = new LlmConfigPolicy(true, "vllm, openai , anthropic");
    assertTrue(policy.isProviderAllowed("vllm"));
    assertTrue(policy.isProviderAllowed("openai"));
    assertTrue(policy.isProviderAllowed("anthropic"));
  }

  @Test
  @DisplayName("isProviderAllowed() returns false for null provider")
  void testIsProviderAllowedNullProvider() {
    LlmConfigPolicy policy = new LlmConfigPolicy(true, "vllm");
    assertFalse(policy.isProviderAllowed(null));
  }
}
