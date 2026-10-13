package com.skax.davis.ui.preference;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Personal MCP server credential manager (DC-1225).
 *
 * <p>Stores:
 * - Credential values (server-name → key → value) → Equinox Secure Storage (encrypted),
 *   one child node per server under {@link #SECURE_NODE_PATH}.
 * - Per-server enabled flag (non-secret) → IPreferenceStore, key {@code personalMcp.enabled.<serverName>}.
 *
 * <p>Extends {@link PersonalLlmManager}'s DC-873 pattern to the one-server-has-many-keys
 * shape of MCP credentials (a single LLM api_key vs. N credential_schema keys per server).
 *
 * <p>Credential values are never exposed via load(). Use getCredentials() only internally
 * for WebSocket transmission (mcp_config_set/test).
 */
public final class PersonalMcpManager {

  private static final Logger logger = LoggerFactory.getLogger(PersonalMcpManager.class);

  /** Secure storage root node path — credential nodes live at SECURE_NODE_PATH/{serverName}. */
  private static final String SECURE_NODE_PATH = "com/skax/davis/personalMcp";

  /** Preference store key prefix for per-server enabled flags. */
  private static final String PREF_ENABLED_PREFIX = "personalMcp.enabled.";

  private PersonalMcpManager() {}

  /**
   * Save a server's personal credentials + enabled flag.
   * Empty string values are treated as "keep existing value" (same contract as
   * PersonalLlmManager's api_key field) — only non-empty entries overwrite the stored key.
   *
   * @param serverName MCP server name
   * @param credentials key→value map (empty values are skipped, not stored)
   * @param enabled whether this server's personal credentials should be applied
   */
  public static void save(String serverName, java.util.Map<String, String> credentials, boolean enabled) {
    try {
      ISecurePreferences node = getServerNode(serverName);
      if (node != null && credentials != null) {
        for (java.util.Map.Entry<String, String> entry : credentials.entrySet()) {
          String value = entry.getValue();
          if (value != null && !value.trim().isEmpty()) {
            node.put(entry.getKey(), value.trim(), true /* encrypt */);
          }
        }
        try {
          node.flush();
        } catch (java.io.IOException e) {
          logger.warn("Failed to flush secure storage for server {}: {}", serverName, e.getMessage());
        }
      }

      IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
      store.setValue(PREF_ENABLED_PREFIX + serverName, enabled);

      logger.debug("Personal MCP credentials saved: server={}", serverName);
    } catch (Exception e) {
      logger.error("Failed to save personal MCP credentials for server {}: {}", serverName, e.getMessage());
    }
  }

  /**
   * Load a server's status without exposing credential values — only whether it's enabled
   * and which keys are currently set.
   */
  public static PersonalMcpStatus load(String serverName) {
    try {
      IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
      boolean enabled = store.getBoolean(PREF_ENABLED_PREFIX + serverName);
      List<String> keys = credentialKeyNames(serverName);
      return new PersonalMcpStatus(enabled, keys);
    } catch (Exception e) {
      logger.warn("Failed to load personal MCP status for server {}: {}", serverName, e.getMessage());
      return PersonalMcpStatus.notConfigured();
    }
  }

  /**
   * Retrieve a server's stored credential values. Only used internally right before sending
   * mcp_config_set/test over WebSocket — never surfaced to the UI.
   */
  public static java.util.Map<String, String> getCredentials(String serverName) {
    java.util.Map<String, String> result = new java.util.LinkedHashMap<>();
    ISecurePreferences node = getServerNode(serverName);
    if (node == null) {
      return result;
    }
    try {
      for (String key : node.keys()) {
        String value = node.get(key, "");
        if (value != null && !value.isEmpty()) {
          result.put(key, value);
        }
      }
    } catch (StorageException e) {
      logger.warn("Failed to retrieve MCP credentials for server {} (fail-open): {}", serverName, e.getMessage());
    }
    return result;
  }

  /** Clear a single server's personal credentials + enabled flag. */
  public static void clear(String serverName) {
    try {
      ISecurePreferences node = getServerNode(serverName);
      if (node != null) {
        for (String key : node.keys()) {
          node.remove(key);
        }
        node.flush();
      }
      IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
      store.setToDefault(PREF_ENABLED_PREFIX + serverName);
      logger.debug("Personal MCP credentials cleared: server={}", serverName);
    } catch (Exception e) {
      logger.warn("Failed to clear personal MCP credentials for server {}: {}", serverName, e.getMessage());
    }
  }

  /** List server names that currently have at least one stored credential. */
  public static List<String> listConfiguredServerNames() {
    List<String> result = new ArrayList<>();
    ISecurePreferences root = getRootNode();
    if (root == null) {
      return result;
    }
    for (String serverName : root.childrenNames()) {
      if (!credentialKeyNames(serverName).isEmpty()) {
        result.add(serverName);
      }
    }
    java.util.Collections.sort(result);
    return result;
  }

  private static List<String> credentialKeyNames(String serverName) {
    ISecurePreferences node = getServerNode(serverName);
    if (node == null) {
      return java.util.Collections.emptyList();
    }
    List<String> keys = new ArrayList<>(Arrays.asList(node.keys()));
    java.util.Collections.sort(keys);
    return keys;
  }

  private static ISecurePreferences getRootNode() {
    // DC-1628: 워크스페이스 전용 보안 저장소 파일을 우선 쓰고, 해석 불가(headless 등)일 때만
    // 계정 공유 기본 저장소로 폴백한다 — PersonalMcpOAuthManager와 동일한 이유.
    ISecurePreferences root = DavisSecureStorageUtil.workspaceStorageRoot();
    if (root == null) {
      root = SecurePreferencesFactory.getDefault();
    }
    return root != null ? root.node(SECURE_NODE_PATH) : null;
  }

  private static ISecurePreferences getServerNode(String serverName) {
    ISecurePreferences root = getRootNode();
    return root != null ? root.node(serverName) : null;
  }
}
