package com.skax.davis.ui.preference;

import java.util.Collections;
import java.util.List;

/**
 * Local (IDE-side) status of one server's personal MCP credentials — never exposes values.
 *
 * <p>Immutable value type.
 */
public final class PersonalMcpStatus {
  private final boolean enabled;
  private final List<String> credentialKeys;

  public PersonalMcpStatus(boolean enabled, List<String> credentialKeys) {
    this.enabled = enabled;
    this.credentialKeys = credentialKeys != null ? credentialKeys : Collections.emptyList();
  }

  public static PersonalMcpStatus notConfigured() {
    return new PersonalMcpStatus(false, Collections.emptyList());
  }

  public boolean enabled() {
    return enabled;
  }

  public List<String> credentialKeys() {
    return credentialKeys;
  }
}
