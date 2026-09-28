package com.skax.davis.ui.preference;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.skax.davis.ui.chat.protocol.McpConfigMessage;

/**
 * 개인 원격 MCP OAuth 세션 복구의 순수 로직 — 복구 요청 발송 추적과 응답에 따른 토큰 저장 판단.
 *
 * <p>플랫폼 의존성이 없다(보안 저장소·WebSocket 은 인터페이스로 주입). Eclipse Platform 에
 * 의존하는 static 필드가 있으면 Tycho-surefire 에서 클래스 init 이 깨지므로(AGENTS.md 함정 11)
 * 여기에는 로거도 두지 않는다. 실제 배선은 {@link PersonalMcpOAuthRestoreService} 가 한다.</p>
 *
 * <p>규칙:</p>
 * <ul>
 *   <li>{@code mcp_oauth_complete} 성공 → 갱신된 refresh token 을 저장한다 (복구·로그인 공통).</li>
 *   <li>{@code mcp_oauth_complete} 실패 → 재발급 불가이므로 저장된 토큰을 지운다. 다음엔 브라우저
 *       로그인부터 다시 해야 하고, 남겨두면 UI 가 "로그인됨" 으로 잘못 표시한다.</li>
 *   <li>복구 요청에 대한 {@code error} 응답(정책·인증 미완료 거부) → 토큰을 지우지 않는다. 일시적 거부까지
 *       재로그인 대상으로 만들기 때문이다. 결과는 백그라운드로 표시해 호출자가 팝업을 띄우지 않게 한다.</li>
 * </ul>
 */
public final class PersonalMcpOAuthRestoreCoordinator {

  /** 복구 응답 대기 상한. Runtime 의 브라우저 콜백 대기(최대 5분)보다 여유 있게 잡는다. */
  static final long PENDING_TTL_MS = 310_000L;

  /** 저장된 OAuth 토큰 접근. 실제 구현은 보안 저장소({@link PersonalMcpOAuthManager}). */
  public interface TokenStore {
    List<String> listServerNames();

    PersonalMcpOAuthManager.OAuthTokenRecord get(String serverName);

    void save(String serverName, String refreshToken, String clientId, String tokenEndpoint);

    void clear(String serverName);
  }

  /** {@code mcp_oauth_restore} 발송. 보낸 요청의 reqId 를 돌려주고, 실패하면 null. */
  public interface RestoreSender {
    String send(String serverName, String refreshToken, String clientId, String tokenEndpoint);
  }

  /** 응답 처리 결과. UI 갱신용이며 저장은 이미 끝난 상태다. */
  public static final class Outcome {
    public final String serverName;
    public final boolean success;
    /** 세션 시작 시 자동으로 보낸 복구 요청의 결과인가 — 참이면 사용자 팝업을 만들지 않는다. */
    public final boolean background;
    public final String error;

    Outcome(String serverName, boolean success, boolean background, String error) {
      this.serverName = serverName;
      this.success = success;
      this.background = background;
      this.error = error;
    }
  }

  private static final class PendingRestore {
    final String serverName;
    final long sentAtMillis;

    PendingRestore(String serverName, long sentAtMillis) {
      this.serverName = serverName;
      this.sentAtMillis = sentAtMillis;
    }
  }

  private final TokenStore store;
  private final Map<String, PendingRestore> pending = new ConcurrentHashMap<>();

  public PersonalMcpOAuthRestoreCoordinator(TokenStore store) {
    this.store = store;
  }

  /**
   * 저장된 refresh token 이 있는 서버 전부에 복구 요청을 보낸다.
   *
   * @return 요청을 보낸 서버 이름 목록 (저장된 서버가 없거나 발송에 실패하면 비어 있음)
   */
  public List<String> restoreAll(RestoreSender sender) {
    List<String> sent = new ArrayList<>();
    long now = System.currentTimeMillis();
    pruneExpired(now);
    for (String serverName : store.listServerNames()) {
      PersonalMcpOAuthManager.OAuthTokenRecord record = store.get(serverName);
      if (record == null) {
        continue;
      }
      String reqId = sender.send(serverName, record.refreshToken, record.clientId, record.tokenEndpoint);
      if (reqId != null) {
        pending.put(reqId, new PendingRestore(serverName, now));
        sent.add(serverName);
      }
    }
    return sent;
  }

  /** replyTo 가 아직 응답을 기다리는 복구 요청인가. */
  public boolean isPendingRestore(String replyTo) {
    return replyTo != null && pending.containsKey(replyTo);
  }

  /**
   * {@code mcp_config} 응답 한 건을 처리한다. 토큰 저장·정리는 여기서 끝난다.
   *
   * @return OAuth 결과가 아니면 null
   */
  public Outcome handle(String action, String replyTo, McpConfigMessage msg) {
    PendingRestore restore = replyTo != null ? pending.remove(replyTo) : null;

    if ("mcp_oauth_complete".equals(action)) {
      String serverName = msg != null ? msg.oauthServerName : null;
      if (serverName == null) {
        return null;
      }
      boolean success = msg.oauthSuccess != null && msg.oauthSuccess;
      if (success) {
        if (msg.refreshToken != null && msg.clientId != null && msg.tokenEndpoint != null) {
          store.save(serverName, msg.refreshToken, msg.clientId, msg.tokenEndpoint);
        }
        return new Outcome(serverName, true, restore != null, null);
      }
      store.clear(serverName);
      String error = msg.oauthError != null ? msg.oauthError : "알 수 없는 오류";
      return new Outcome(serverName, false, restore != null, error);
    }

    if ("error".equals(action) && restore != null) {
      String error = (msg != null && msg.message != null) ? msg.message : "알 수 없는 오류";
      return new Outcome(restore.serverName, false, true, error);
    }

    return null;
  }

  private void pruneExpired(long now) {
    Iterator<Map.Entry<String, PendingRestore>> it = pending.entrySet().iterator();
    while (it.hasNext()) {
      if (now - it.next().getValue().sentAtMillis > PENDING_TTL_MS) {
        it.remove();
      }
    }
  }
}
