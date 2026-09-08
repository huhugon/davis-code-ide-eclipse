package com.skax.davis.ui.preference;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.equinox.security.storage.ISecurePreferences;
import org.eclipse.equinox.security.storage.SecurePreferencesFactory;
import org.eclipse.equinox.security.storage.StorageException;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Personal remote MCP OAuth token manager (DC-1227).
 *
 * <p>Unlike {@link PersonalMcpManager} (which stores user-typed secret values), the values
 * here are issued by the remote authorization server — Runtime performs the OAuth 2.1 flow
 * and hands back refresh_token/client_id/token_endpoint via mcp_oauth_complete for this class
 * to persist. access_token itself is never stored here; it lives only in Runtime process
 * memory and is re-derived from the refresh_token on demand (mcp_oauth_restore) or via silent
 * refresh.
 *
 * <p>Storage: one Equinox Secure Storage child node per server under {@link #SECURE_NODE_PATH},
 * holding refresh_token (encrypted), client_id, token_endpoint.
 */
public final class PersonalMcpOAuthManager {

  private static final Logger logger = LoggerFactory.getLogger(PersonalMcpOAuthManager.class);

  /** Secure storage root node path — token nodes live at SECURE_NODE_PATH/{serverName}. */
  private static final String SECURE_NODE_PATH = "com/skax/davis/personalMcpOAuth";

  private static final String KEY_REFRESH_TOKEN = "refreshToken";
  private static final String KEY_CLIENT_ID = "clientId";
  private static final String KEY_TOKEN_ENDPOINT = "tokenEndpoint";

  private PersonalMcpOAuthManager() {}

  /** Persist a server's tokens after a successful mcp_oauth_complete. */
  public static void save(String serverName, String refreshToken, String clientId, String tokenEndpoint) {
    try {
      ISecurePreferences node = getServerNode(serverName);
      if (node == null) {
        return;
      }
      node.put(KEY_REFRESH_TOKEN, refreshToken, true /* encrypt */);
      node.put(KEY_CLIENT_ID, clientId, false);
      node.put(KEY_TOKEN_ENDPOINT, tokenEndpoint, false);
      node.flush();
      logger.debug("Personal MCP OAuth tokens saved: server={}", serverName);
    } catch (Exception e) {
      logger.error("Failed to save personal MCP OAuth tokens for server {}: {}", serverName, e.getMessage());
    }
  }

  /** Retrieve a server's stored tokens for mcp_oauth_restore. Null if never logged in. */
  public static OAuthTokenRecord get(String serverName) {
    ISecurePreferences node = getServerNode(serverName);
    if (node == null) {
      return null;
    }
    try {
      String refreshToken = node.get(KEY_REFRESH_TOKEN, null);
      if (refreshToken == null || refreshToken.isEmpty()) {
        return null;
      }
      String clientId = node.get(KEY_CLIENT_ID, null);
      String tokenEndpoint = node.get(KEY_TOKEN_ENDPOINT, null);
      return new OAuthTokenRecord(refreshToken, clientId, tokenEndpoint);
    } catch (StorageException e) {
      logger.warn("Failed to retrieve MCP OAuth tokens for server {} (fail-open): {}", serverName, e.getMessage());
      return null;
    }
  }

  /** List server names with a stored refresh token — restored on session start. */
  public static List<String> listServerNames() {
    List<String> result = new ArrayList<>();
    ISecurePreferences root = getRootNode();
    if (root == null) {
      return result;
    }
    for (String serverName : root.childrenNames()) {
      if (get(serverName) != null) {
        result.add(serverName);
      }
    }
    java.util.Collections.sort(result);
    return result;
  }

  /** Clear a single server's tokens (logout, or restore/refresh failure requiring re-login). */
  public static void clear(String serverName) {
    try {
      ISecurePreferences node = getServerNode(serverName);
      if (node != null) {
        for (String key : node.keys()) {
          node.remove(key);
        }
        node.flush();
      }
      logger.debug("Personal MCP OAuth tokens cleared: server={}", serverName);
    } catch (Exception e) {
      logger.warn("Failed to clear personal MCP OAuth tokens for server {}: {}", serverName, e.getMessage());
    }
  }

  private static ISecurePreferences getRootNode() {
    // DC-1628: 워크스페이스 전용 보안 저장소 파일을 우선 쓰고, 해석 불가(headless 등)일 때만
    // 계정 공유 기본 저장소로 폴백한다 — 워크스페이스 두 개를 동시에 띄운 채 개인 MCP 자격증명을
    // 저장하면 계정 공유 파일에서 "다른 프로그램이 수정했다" 충돌이 났던 문제(실기기 검증 중 발견).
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

  /** Immutable value type for a server's stored OAuth tokens. */
  public static final class OAuthTokenRecord {
    public final String refreshToken;
    public final String clientId;
    public final String tokenEndpoint;

    public OAuthTokenRecord(String refreshToken, String clientId, String tokenEndpoint) {
      this.refreshToken = refreshToken;
      this.clientId = clientId;
      this.tokenEndpoint = tokenEndpoint;
    }
  }
}
