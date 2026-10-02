package com.skax.davis.ui.chat.protocol;

import java.util.ArrayList;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Personal-eligible MCP server status (DC-1225: Runtime → IDE, mcp_config_status).
 *
 * <p>Never contains credential values — only the server name, whether personal
 * credentials are currently applied, which key names are set, and the schema of
 * keys the server expects (for servers not yet configured too).
 *
 * <p>DC-1227: {@link #authMode} distinguishes two personal-credential UIs —
 * {@code "credential_schema"} (stdio, user types secret values) vs {@code "oauth"} (remote
 * SSE/streamable_http, user clicks a login button). {@link #oauthAuthenticated}/
 * {@link #oauthExpiresAt} are only meaningful when authMode is {@code "oauth"}.
 *
 * <p>DC-1087: mcp_config_status now covers every configured server, not just
 * personal-eligible ones. Servers needing no personal credential at all use
 * authMode {@code "shared"} — only {@link #connected}/{@link #lastError} are
 * meaningful for those. connected/lastError are a non-blocking peek (Runtime
 * doesn't wake idle servers just to answer this query) — absence of a recent
 * failure, not a live guarantee.
 *
 * <p>ignoreUnknown: {@link McpConfigMessage}와 같은 이유 — 서버 항목에 필드가 추가돼도
 * 목록 전체가 드롭되지 않아야 한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class McpServerStatus {

  @JsonProperty("server_name")
  public String serverName;

  @JsonProperty("auth_mode")
  public String authMode;

  @JsonProperty("configured")
  public boolean configured;

  @JsonProperty("credential_keys")
  public List<String> credentialKeys = new ArrayList<>();

  @JsonProperty("credential_schema")
  public List<McpCredentialSchemaEntry> credentialSchema = new ArrayList<>();

  @JsonProperty("oauth_authenticated")
  public boolean oauthAuthenticated;

  /** epoch seconds (fractional — Runtime's time.time()-based value), null if unknown or not applicable */
  @JsonProperty("oauth_expires_at")
  public Double oauthExpiresAt;

  /**
   * null when paired with a pre-DC-1087 Runtime that doesn't send this field at all — connection
   * state is then simply unknown, and the UI shows no badge rather than guessing either way.
   */
  @JsonProperty("connected")
  public Boolean connected;

  @JsonProperty("last_error")
  public String lastError;

  public McpServerStatus() {}

  /** true if this server uses the OAuth login flow instead of typed credential fields. */
  public boolean isOAuth() {
    return "oauth".equals(authMode);
  }

  /** true if this server needs no personal credential at all (DC-1087). */
  public boolean isShared() {
    return "shared".equals(authMode);
  }
}
