package com.skax.davis.ui.preference;

import org.eclipse.core.runtime.preferences.IEclipsePreferences;
import org.eclipse.core.runtime.preferences.InstanceScope;
import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;
import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Personal LLM configuration manager.
 *
 * <p>Stores:
 * - Config (enabled, provider_type, model, base_url) → IPreferenceStore (plaintext)
 * - API key → Equinox Secure Storage (encrypted)
 *
 * <p>API key field is never exposed via load(). Use getApiKey() only internally for Runtime env
 * injection or WebSocket transmission.
 */
public final class PersonalLlmManager {

  private static final Logger logger = LoggerFactory.getLogger(PersonalLlmManager.class);

  /** Secure storage node path */
  private static final String SECURE_NODE_PATH = "com/skax/davis";

  /** Secure storage entry name for API key */
  private static final String API_KEY_ENTRY = "personalLlm.api_key";

  /** Preference store keys */
  private static final String PREF_ENABLED = "personalLlm.enabled";
  private static final String PREF_PROVIDER = "personalLlm.provider_type";
  private static final String PREF_MODEL = "personalLlm.model";
  private static final String PREF_BASE_URL = "personalLlm.base_url";

  private PersonalLlmManager() {}

  /**
   * Load personal LLM configuration from preferences.
   *
   * @return PersonalLlmConfig with non-secret fields; API key is not included.
   */
  public static PersonalLlmConfig loadConfig() {
    try {
      IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
      boolean enabled = store.getBoolean(PREF_ENABLED);
      String providerType = store.getString(PREF_PROVIDER);
      String model = store.getString(PREF_MODEL);
      String baseUrl = store.getString(PREF_BASE_URL);

      if (providerType == null) providerType = "";
      if (model == null) model = "";
      if (baseUrl == null) baseUrl = "";

      return new PersonalLlmConfig(enabled, providerType, model, baseUrl);
    } catch (Exception e) {
      logger.warn("Failed to load personal LLM config: {}", e.getMessage());
      return PersonalLlmConfig.disabled();
    }
  }

  /**
   * Save personal LLM configuration.
   * Empty apiKey = keep existing key.
   *
   * @param config The configuration to save (enabled, provider_type, model, base_url)
   * @param apiKey API key to store (empty string = keep existing)
   */
  public static void saveConfig(PersonalLlmConfig config, String apiKey) {
    try {
      IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
      store.setValue(PREF_ENABLED, config.enabled());
      store.setValue(PREF_PROVIDER, config.providerType());
      store.setValue(PREF_MODEL, config.model());
      store.setValue(PREF_BASE_URL, config.baseUrl());

      // Store API key in secure storage if provided
      if (apiKey != null && !apiKey.trim().isEmpty()) {
        storeApiKey(apiKey.trim());
      }

      logger.debug("Personal LLM config saved");
    } catch (Exception e) {
      logger.error("Failed to save personal LLM config: {}", e.getMessage());
    }
  }

  /**
   * Check if an API key is stored.
   *
   * @return true if API key exists in secure storage
   */
  public static boolean hasApiKey() {
    try {
      String key = getApiKey();
      return key != null && !key.isEmpty();
    } catch (Exception e) {
      logger.warn("Failed to check API key existence: {}", e.getMessage());
      return false;
    }
  }

  /**
   * Get stored API key from secure storage.
   * Only for internal use (Runtime env injection, WebSocket transmission).
   *
   * @return API key or empty string if not found
   */
  public static String getApiKey() {
    ISecurePreferences node = getSecureNode();
    if (node == null) {
      return "";
    }
    try {
      String key = node.get(API_KEY_ENTRY, "");
      return key != null ? key : "";
    } catch (StorageException e) {
      logger.warn("Failed to retrieve API key from secure storage (fail-open): {}", e.getMessage());
      return "";
    }
  }

  /**
   * Clear all personal LLM settings (config + API key).
   */
  public static void clearAll() {
    try {
      // Clear config from preference store
      IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
      store.setToDefault(PREF_ENABLED);
      store.setToDefault(PREF_PROVIDER);
      store.setToDefault(PREF_MODEL);
      store.setToDefault(PREF_BASE_URL);

      // Also clear via InstanceScope for immediate .prefs file update
      IEclipsePreferences node = InstanceScope.INSTANCE.getNode(DavisCodeUI.PLUGIN_ID);
      node.remove(PREF_ENABLED);
      node.remove(PREF_PROVIDER);
      node.remove(PREF_MODEL);
      node.remove(PREF_BASE_URL);
      node.flush();

      // Clear API key from secure storage
      ISecurePreferences secureNode = getSecureNode();
      if (secureNode != null) {
        try {
          secureNode.remove(API_KEY_ENTRY);
          secureNode.flush();
        } catch (Exception e) {
          logger.warn("Failed to clear API key from secure storage: {}", e.getMessage());
        }
      }

      logger.debug("Personal LLM settings cleared");
    } catch (Exception e) {
      logger.error("Failed to clear personal LLM settings: {}", e.getMessage());
    }
  }

  /**
   * Store API key in secure storage.
   */
  private static void storeApiKey(String apiKey) throws StorageException {
    ISecurePreferences node = getSecureNode();
    if (node == null) {
      logger.warn("Secure storage unavailable; API key not persisted");
      return;
    }
    node.put(API_KEY_ENTRY, apiKey, true /* encrypt */);
    try {
      node.flush();
    } catch (java.io.IOException e) {
      logger.warn("Failed to flush secure storage: {}", e.getMessage());
    }
  }

  /**
   * Get secure preferences node.
   *
   * @return ISecurePreferences node or null if unavailable
   */
  private static ISecurePreferences getSecureNode() {
    // DC-1628: 워크스페이스 전용 보안 저장소 파일을 우선 쓰고, 해석 불가(headless 등)일 때만
    // 계정 공유 기본 저장소로 폴백한다 — PersonalMcpOAuthManager와 동일한 이유.
    ISecurePreferences root = DavisSecureStorageUtil.workspaceStorageRoot();
    if (root == null) {
      root = SecurePreferencesFactory.getDefault();
    }
    if (root == null) {
      return null;
    }
    return root.node(SECURE_NODE_PATH);
  }
}
