package com.skax.davis.ui.preference;

import java.util.List;

import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 개인 원격 MCP OAuth 세션 복구 — 플러그인 수명 동안 살아 있는 배선.
 *
 * <p>Runtime 은 access token 을 프로세스 메모리에만 두고 refresh token 은 IDE 보안 저장소에 있다.
 * Runtime 이 재기동되면 IDE 가 {@code mcp_oauth_restore} 를 다시 보내야 로그인 상태가 돌아온다.</p>
 *
 * <ul>
 *   <li>발송: {@link #restoreAfterAuth} — 채팅 뷰가 인증 완료 후 연결당 1회 호출한다. 연결 직후(인증 전)에
 *       보내면 세션에 project_id 가 없어 정책 검증에서 거부되므로 인증 완료 지점에서만 보낸다.</li>
 *   <li>수신: {@link #ensureSubscribed} — {@code mcp_config} 응답을 설정 화면과 무관하게 항상 구독해,
 *       화면이 닫혀 있어도 갱신된 refresh token 을 저장한다. 설정 화면은 같은 응답을 받아 표시만 갱신한다.</li>
 * </ul>
 */
public final class PersonalMcpOAuthRestoreService {

  private static final Logger logger = LoggerFactory.getLogger(PersonalMcpOAuthRestoreService.class);

  private static final PersonalMcpOAuthRestoreCoordinator coordinator =
      new PersonalMcpOAuthRestoreCoordinator(new SecureStorageTokenStore());

  private static volatile boolean subscribed;

  private PersonalMcpOAuthRestoreService() {}

  /** {@code mcp_config} 응답 구독을 1회 등록한다. 플러그인 시작 시 호출하고, 발송 경로에서도 안전하게 재호출한다. */
  public static synchronized void ensureSubscribed() {
    if (subscribed) {
      return;
    }
    ChatWebSocketManager.addMcpConfigListener((action, replyTo, msg) -> {
      PersonalMcpOAuthRestoreCoordinator.Outcome outcome = coordinator.handle(action, replyTo, msg);
      if (outcome == null) {
        return;
      }
      if (outcome.success) {
        logger.info("개인 MCP OAuth 세션 {}: server={}", outcome.background ? "복구" : "로그인", outcome.serverName);
      } else {
        // 백그라운드 복구 실패는 팝업 없이 로그와 설정 화면 상태 표시로만 알린다.
        logger.warn("개인 MCP OAuth 세션 {} 실패: server={} {}",
            outcome.background ? "복구" : "로그인", outcome.serverName, outcome.error);
      }
    });
    subscribed = true;
  }

  /** 인증 완료 후 연결당 1회 — 저장된 refresh token 이 있는 서버 전부를 브라우저 없이 재인증한다. */
  public static void restoreAfterAuth(ChatWebSocketManager manager) {
    ensureSubscribed();
    if (manager == null || !manager.isConnected()) {
      return;
    }
    List<String> sent = coordinator.restoreAll(manager::sendMcpOAuthRestore);
    if (!sent.isEmpty()) {
      logger.debug("mcp_oauth_restore 발송: servers={}", sent);
    }
  }

  /** 응답의 replyTo 가 이 서비스가 보낸 복구 요청인가 — 설정 화면이 팝업 여부를 가릴 때 쓴다. */
  public static boolean isPendingRestore(String replyTo) {
    return coordinator.isPendingRestore(replyTo);
  }

  private static final class SecureStorageTokenStore implements PersonalMcpOAuthRestoreCoordinator.TokenStore {
    @Override
    public List<String> listServerNames() {
      return PersonalMcpOAuthManager.listServerNames();
    }

    @Override
    public PersonalMcpOAuthManager.OAuthTokenRecord get(String serverName) {
      return PersonalMcpOAuthManager.get(serverName);
    }

    @Override
    public void save(String serverName, String refreshToken, String clientId, String tokenEndpoint) {
      PersonalMcpOAuthManager.save(serverName, refreshToken, clientId, tokenEndpoint);
    }

    @Override
    public void clear(String serverName) {
      PersonalMcpOAuthManager.clear(serverName);
    }
  }
}
