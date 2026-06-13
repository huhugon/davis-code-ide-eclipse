package com.skax.davis.ui.preference;

import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Personal LLM policy from Runtime.
 * Represents policy_enabled flag and allowed_providers CSV list.
 *
 * <p>Immutable value type.
 */
public final class LlmConfigPolicy {
  private final boolean enabled;
  private final String allowedProviders;

  public LlmConfigPolicy(boolean enabled, String allowedProviders) {
    this.enabled = enabled;
    this.allowedProviders = allowedProviders != null ? allowedProviders : "";
  }

  /**
   * Default policy: disabled, no providers allowed.
   */
  public static LlmConfigPolicy disabled() {
    return new LlmConfigPolicy(false, "");
  }

  public boolean enabled() {
    return enabled;
  }

  public String allowedProviders() {
    return allowedProviders;
  }

  /**
   * Returns true if policy is enabled and provider is allowed (empty list = all allowed).
   */
  public boolean isProviderAllowed(String providerType) {
    if (!enabled || providerType == null || providerType.trim().isEmpty()) {
      return false;
    }
    if (allowedProviders == null || allowedProviders.trim().isEmpty()) {
      return true; // Empty list means all providers allowed
    }
    Set<String> allowed = Arrays.stream(allowedProviders.split(","))
        .map(String::trim)
        .filter(s -> !s.isEmpty())
        .collect(Collectors.toSet());
    return allowed.contains(providerType);
  }

  @Override
  public String toString() {
    return "LlmConfigPolicy{" +
        "enabled=" + enabled +
        ", allowedProviders='" + allowedProviders + '\'' +
        '}';
  }
}
