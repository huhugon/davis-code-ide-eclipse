package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.protocol.McpConfigMessage;

/**
 * 런타임 재시작 후 개인 MCP 로그인 자동 복구 — 설정 화면 없이도 복구 요청이 나가고 갱신된 토큰이 저장된다.
 *
 * 재현: 복구 응답 수신과 토큰 저장이 설정 화면 수명에 묶여 있어, 화면이 닫혀 있으면 갱신된
 * refresh token 이 저장되지 않았다. 기대: 화면과 무관한 조정자가 응답을 받아 저장한다.
 */
@DisplayName("PersonalMcpOAuthRestoreCoordinator")
class PersonalMcpOAuthRestoreCoordinatorTest {

  private static final class FakeStore implements PersonalMcpOAuthRestoreCoordinator.TokenStore {
    final Map<String, PersonalMcpOAuthManager.OAuthTokenRecord> records = new LinkedHashMap<>();
    final List<String> cleared = new ArrayList<>();

    @Override
    public List<String> listServerNames() {
      return new ArrayList<>(records.keySet());
    }

    @Override
    public PersonalMcpOAuthManager.OAuthTokenRecord get(String serverName) {
      return records.get(serverName);
    }

    @Override
    public void save(String serverName, String refreshToken, String clientId, String tokenEndpoint) {
      records.put(serverName, new PersonalMcpOAuthManager.OAuthTokenRecord(refreshToken, clientId, tokenEndpoint));
    }

    @Override
    public void clear(String serverName) {
      records.remove(serverName);
      cleared.add(serverName);
    }
  }

  private static final class FakeSender implements PersonalMcpOAuthRestoreCoordinator.RestoreSender {
    final List<String> sentServers = new ArrayList<>();
    int seq;

    @Override
    public String send(String serverName, String refreshToken, String clientId, String tokenEndpoint) {
      sentServers.add(serverName);
      return "req-" + (++seq);
    }
  }

  private FakeStore store;
  private FakeSender sender;
  private PersonalMcpOAuthRestoreCoordinator coordinator;

  @BeforeEach
  void setUp() {
    store = new FakeStore();
    store.records.put("github", new PersonalMcpOAuthManager.OAuthTokenRecord("rt-old", "cid", "https://auth/token"));
    sender = new FakeSender();
    coordinator = new PersonalMcpOAuthRestoreCoordinator(store);
  }

  private static McpConfigMessage oauthComplete(String server, boolean success, String refreshToken, String error) {
    McpConfigMessage msg = new McpConfigMessage();
    msg.oauthServerName = server;
    msg.oauthSuccess = success;
    msg.refreshToken = refreshToken;
    msg.clientId = "cid";
    msg.tokenEndpoint = "https://auth/token";
    msg.oauthError = error;
    return msg;
  }

  @Test
  @DisplayName("저장된 서버마다 복구 요청을 보내고 응답 대기로 기록한다")
  void restoreAllSendsOnePerStoredServer() {
    List<String> sent = coordinator.restoreAll(sender);

    assertEquals(List.of("github"), sent);
    assertEquals(List.of("github"), sender.sentServers);
    assertTrue(coordinator.isPendingRestore("req-1"));
  }

  @Test
  @DisplayName("복구 성공 응답이 오면 화면 없이도 갱신된 refresh token 을 저장한다")
  void restoreSuccessSavesRefreshedToken() {
    coordinator.restoreAll(sender);

    PersonalMcpOAuthRestoreCoordinator.Outcome outcome =
        coordinator.handle("mcp_oauth_complete", "req-1", oauthComplete("github", true, "rt-new", null));

    assertNotNull(outcome);
    assertTrue(outcome.success);
    assertTrue(outcome.background);
    assertEquals("rt-new", store.records.get("github").refreshToken);
    assertFalse(coordinator.isPendingRestore("req-1"));
  }

  @Test
  @DisplayName("재발급 실패 응답이면 저장된 토큰을 지운다")
  void reissueFailureClearsToken() {
    coordinator.restoreAll(sender);

    PersonalMcpOAuthRestoreCoordinator.Outcome outcome =
        coordinator.handle("mcp_oauth_complete", "req-1", oauthComplete("github", false, null, "invalid_grant"));

    assertNotNull(outcome);
    assertFalse(outcome.success);
    assertEquals("invalid_grant", outcome.error);
    assertEquals(List.of("github"), store.cleared);
  }

  @Test
  @DisplayName("복구 요청이 정책·인증 거부(error)되면 토큰을 지우지 않고 백그라운드 결과로 알린다")
  void rejectedRestoreKeepsToken() {
    coordinator.restoreAll(sender);
    McpConfigMessage err = new McpConfigMessage();
    err.message = "세션 인증이 완료되지 않았습니다(project_id 없음). 인증 완료 후 다시 시도하세요.";

    PersonalMcpOAuthRestoreCoordinator.Outcome outcome = coordinator.handle("error", "req-1", err);

    assertNotNull(outcome);
    assertFalse(outcome.success);
    assertTrue(outcome.background);
    assertEquals("github", outcome.serverName);
    assertTrue(store.cleared.isEmpty());
    assertEquals("rt-old", store.records.get("github").refreshToken);
  }

  @Test
  @DisplayName("복구와 무관한 error 응답은 처리하지 않는다")
  void unrelatedErrorIsIgnored() {
    McpConfigMessage err = new McpConfigMessage();
    err.message = "정책 위반";

    assertNull(coordinator.handle("error", "req-unknown", err));
    assertNull(coordinator.handle("mcp_config_status", "req-unknown", new McpConfigMessage()));
  }
}
