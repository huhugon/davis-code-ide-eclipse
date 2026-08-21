package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PersonalLlmConfig tests")
class PersonalLlmConfigTest {

  @Test
  @DisplayName("disabled() returns disabled config")
  void testDisabled() {
    PersonalLlmConfig config = PersonalLlmConfig.disabled();
    assertFalse(config.enabled());
    assertEquals("", config.providerType());
    assertEquals("", config.model());
    assertEquals("", config.baseUrl());
  }

  @Test
  @DisplayName("isValid() returns true when enabled and all fields present")
  void testIsValidWithAllFields() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "vllm", "qwen-35b", "http://localhost:8000");
    assertTrue(config.isValid());
  }

  @Test
  @DisplayName("isValid() returns false when disabled")
  void testIsValidWhenDisabled() {
    PersonalLlmConfig config = new PersonalLlmConfig(false, "vllm", "qwen-35b", "http://localhost:8000");
    assertFalse(config.isValid());
  }

  @Test
  @DisplayName("isValid() returns false when provider is empty")
  void testIsValidWithEmptyProvider() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "", "qwen-35b", "http://localhost:8000");
    assertFalse(config.isValid());
  }

  @Test
  @DisplayName("isValid() returns false when model is empty")
  void testIsValidWithEmptyModel() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "vllm", "", "http://localhost:8000");
    assertFalse(config.isValid());
  }

  @Test
  @DisplayName("isValid() returns false when base_url is empty")
  void testIsValidWithEmptyBaseUrl() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "vllm", "qwen-35b", "");
    assertFalse(config.isValid());
  }

  @Test
  @DisplayName("withEnabled() returns new config with enabled flag changed")
  void testWithEnabled() {
    PersonalLlmConfig config = new PersonalLlmConfig(false, "vllm", "model", "url");
    PersonalLlmConfig updated = config.withEnabled(true);
    assertTrue(updated.enabled());
    assertEquals("vllm", updated.providerType());
  }

  @Test
  @DisplayName("withProviderType() returns new config with provider changed")
  void testWithProviderType() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "vllm", "model", "url");
    PersonalLlmConfig updated = config.withProviderType("openai");
    assertEquals("openai", updated.providerType());
    assertTrue(updated.enabled());
  }

  @Test
  @DisplayName("withModel() returns new config with model changed")
  void testWithModel() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "vllm", "qwen-35b", "url");
    PersonalLlmConfig updated = config.withModel("gpt-4");
    assertEquals("gpt-4", updated.model());
    assertEquals("vllm", updated.providerType());
  }

  @Test
  @DisplayName("withBaseUrl() returns new config with baseUrl changed")
  void testWithBaseUrl() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "vllm", "model", "http://old");
    PersonalLlmConfig updated = config.withBaseUrl("http://new");
    assertEquals("http://new", updated.baseUrl());
    assertEquals("model", updated.model());
  }

  @Test
  @DisplayName("toString() returns proper string representation")
  void testToString() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "vllm", "qwen-35b", "http://localhost:8000");
    String str = config.toString();
    assertNotNull(str);
    assertTrue(str.contains("enabled=true"));
    assertTrue(str.contains("vllm"));
    assertTrue(str.contains("qwen-35b"));
    assertTrue(str.contains("http://localhost:8000"));
  }

  @Test
  @DisplayName("constructor with null values defaults to empty strings")
  void testConstructorWithNullValues() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, null, null, null);
    assertEquals("", config.providerType());
    assertEquals("", config.model());
    assertEquals("", config.baseUrl());
  }

  @Test
  @DisplayName("isValid() with whitespace-only fields returns false")
  void testIsValidWithWhitespaceFields() {
    PersonalLlmConfig config = new PersonalLlmConfig(true, "  ", "  ", "  ");
    assertFalse(config.isValid());
  }
}
