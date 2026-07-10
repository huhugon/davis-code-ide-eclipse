package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Arrays;
import java.util.Collections;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("PersonalMcpStatus tests")
class PersonalMcpStatusTest {

  @Test
  @DisplayName("notConfigured() returns disabled status with no credential keys")
  void testNotConfigured() {
    PersonalMcpStatus status = PersonalMcpStatus.notConfigured();
    assertFalse(status.enabled());
    assertTrue(status.credentialKeys().isEmpty());
  }

  @Test
  @DisplayName("constructor preserves enabled flag and credential keys")
  void testConstructor() {
    PersonalMcpStatus status = new PersonalMcpStatus(true, Arrays.asList("TOKEN", "ORG"));
    assertTrue(status.enabled());
    assertEquals(Arrays.asList("TOKEN", "ORG"), status.credentialKeys());
  }

  @Test
  @DisplayName("null credentialKeys is normalized to empty list")
  void testNullCredentialKeys() {
    PersonalMcpStatus status = new PersonalMcpStatus(true, null);
    assertNotNull(status.credentialKeys());
    assertEquals(Collections.emptyList(), status.credentialKeys());
  }
}
