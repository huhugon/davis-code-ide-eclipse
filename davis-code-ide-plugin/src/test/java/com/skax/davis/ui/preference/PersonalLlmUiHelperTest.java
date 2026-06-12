package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PersonalLlmUiHelper tests")
class PersonalLlmUiHelperTest {

  @Test
  @DisplayName("getAvailableProviders returns empty list when policy disabled")
  void testGetAvailableProvidersWhenDisabled() {
    LlmConfigPolicy policy = LlmConfigPolicy.disabled();
    assertTrue(PersonalLlmUiHelper.getAvailableProviders(policy).isEmpty());
  }

  @Test
  @DisplayName("getAvailableProviders returns empty list when policy is null")
  void testGetAvailableProvidersWhenNull() {
    assertTrue(PersonalLlmUiHelper.getAvailableProviders(null).isEmpty());
  }

  @Test
  @DisplayName("getAvailableProviders returns default list when policy enabled with empty allowed")
  void testGetAvailableProvidersDefaultList() {
    LlmConfigPolicy policy = new LlmConfigPolicy(true, "");
    var providers = PersonalLlmUiHelper.getAvailableProviders(policy);
    assertFalse(providers.isEmpty());
    assertTrue(providers.contains("vllm"));
    assertTrue(providers.contains("ollama"));
    assertTrue(providers.contains("openai"));
    assertTrue(providers.contains("openrouter"));
  }

  @Test
  @DisplayName("getAvailableProviders filters by allowed_providers csv")
  void testGetAvailableProvidersFiltered() {
    LlmConfigPolicy policy = new LlmConfigPolicy(true, "vllm,openai");
    var providers = PersonalLlmUiHelper.getAvailableProviders(policy);
    assertEquals(2, providers.size());
    assertTrue(providers.contains("vllm"));
    assertTrue(providers.contains("openai"));
    assertFalse(providers.contains("ollama"));
  }

  @Test
  @DisplayName("getAvailableProviders handles whitespace in csv")
  void testGetAvailableProvidersWhitespace() {
    LlmConfigPolicy policy = new LlmConfigPolicy(true, " vllm , openai ");
    var providers = PersonalLlmUiHelper.getAvailableProviders(policy);
    assertEquals(2, providers.size());
    assertTrue(providers.contains("vllm"));
    assertTrue(providers.contains("openai"));
  }

  @Test
  @DisplayName("getPolicyDisabledMessage returns korean message")
  void testGetPolicyDisabledMessage() {
    String msg = PersonalLlmUiHelper.getPolicyDisabledMessage();
    assertNotNull(msg);
    assertTrue(msg.contains("관리자"));
  }

  @Test
  @DisplayName("getApiKeySavedMessage returns korean message")
  void testGetApiKeySavedMessage() {
    String msg = PersonalLlmUiHelper.getApiKeySavedMessage();
    assertNotNull(msg);
    assertTrue(msg.contains("저장됨"));
  }
}
