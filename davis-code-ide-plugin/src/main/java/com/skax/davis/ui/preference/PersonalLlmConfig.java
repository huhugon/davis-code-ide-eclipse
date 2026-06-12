package com.skax.davis.ui.preference;

/**
 * Personal LLM configuration.
 * Represents user-provided custom LLM settings (enabled, provider, model, base_url).
 * API key is managed separately in secure storage.
 *
 * <p>Immutable value type — all fields are final.
 */
public final class PersonalLlmConfig {
  private final boolean enabled;
  private final String providerType;
  private final String model;
  private final String baseUrl;

  public PersonalLlmConfig(boolean enabled, String providerType, String model, String baseUrl) {
    this.enabled = enabled;
    this.providerType = providerType != null ? providerType : "";
    this.model = model != null ? model : "";
    this.baseUrl = baseUrl != null ? baseUrl : "";
  }

  /**
   * Default configuration: disabled, no provider selected.
   */
  public static PersonalLlmConfig disabled() {
    return new PersonalLlmConfig(false, "", "", "");
  }

  public boolean enabled() {
    return enabled;
  }

  public String providerType() {
    return providerType;
  }

  public String model() {
    return model;
  }

  public String baseUrl() {
    return baseUrl;
  }

  /**
   * Returns a copy of this config with enabled flag changed.
   */
  public PersonalLlmConfig withEnabled(boolean enabled) {
    return new PersonalLlmConfig(enabled, providerType, model, baseUrl);
  }

  /**
   * Returns a copy with provider type changed.
   */
  public PersonalLlmConfig withProviderType(String providerType) {
    return new PersonalLlmConfig(enabled, providerType, model, baseUrl);
  }

  /**
   * Returns a copy with model changed.
   */
  public PersonalLlmConfig withModel(String model) {
    return new PersonalLlmConfig(enabled, providerType, model, baseUrl);
  }

  /**
   * Returns a copy with base URL changed.
   */
  public PersonalLlmConfig withBaseUrl(String baseUrl) {
    return new PersonalLlmConfig(enabled, providerType, model, baseUrl);
  }

  /**
   * Returns true if enabled and required fields are not empty.
   */
  public boolean isValid() {
    return enabled && providerType != null && !providerType.trim().isEmpty()
        && model != null && !model.trim().isEmpty()
        && baseUrl != null && !baseUrl.trim().isEmpty();
  }

  @Override
  public String toString() {
    return "PersonalLlmConfig{" +
        "enabled=" + enabled +
        ", providerType='" + providerType + '\'' +
        ", model='" + model + '\'' +
        ", baseUrl='" + baseUrl + '\'' +
        '}';
  }
}
