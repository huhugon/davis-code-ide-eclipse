package com.skax.davis.ui.preference;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.skax.davis.ui.chat.protocol.McpConfigMessage;
import com.skax.davis.ui.chat.protocol.McpCredentialSchemaEntry;
import com.skax.davis.ui.chat.protocol.McpServerStatus;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 개인 MCP 자격 설정 섹션 (DC-1225).
 *
 * <p>{@link PersonalLlmSection}(DC-873/895)과 동일한 임베드형 섹션 패턴을 따르되,
 * "서버 하나 = 다수 키"인 MCP 자격의 특성상 서버 목록 자체가 Runtime 응답
 * (mcp_config_status)에 따라 동적으로 구성된다는 점이 다르다:
 * - 정책 게이트: policy off면 상세 대신 관리자 미허용 안내 표시
 * - Runtime 응답으로 받은 personal-eligible 서버 목록 + credential_schema 기반으로
 *   서버별 입력 폼을 동적으로 그린다 (상태 갱신마다 전체 재구성)
 * - 저장/테스트/삭제는 서버 행 단위 버튼으로 즉시 반영 (페이지 저장 버튼과 무관)
 * - llm_config와 달리 응답에 server_name이 없어 reqId(replyTo) 기준으로 매칭한다
 */
public class PersonalMcpSection {

  private static final Logger logger = LoggerFactory.getLogger(PersonalMcpSection.class);
  private static final int TEST_TIMEOUT_MS = 20000;
  private static final String PREF_POLICY_ENABLED = "mcp.policy.enabled";

  // DC-1227: mcp_oauth_start는 Runtime의 브라우저 콜백 대기(최대 5분,
  // app/mcp/oauth/flow.py의 _CALLBACK_TIMEOUT_SEC)보다 여유 있게 잡아야 한다 — set/test의
  // 20초 타임아웃을 재사용하면 실제 완료 응답이 오기 전에 pending 엔트리가 지워진다.
  private static final int OAUTH_TIMEOUT_MS = 310000;

  private final IPreferenceStore preferenceStore;

  private Composite sectionRoot;
  private Composite bodyComposite;

  private boolean policyEnabled;
  private List<McpServerStatus> servers = new ArrayList<>();

  private final Map<String, ServerRow> serverRows = new LinkedHashMap<>();
  private final Map<String, PendingRequest> pendingRequests = new ConcurrentHashMap<>();

  private ChatWebSocketManagerRegistry wsRegistry;

  /** mcp_config 응답 수신 리스너 (dispose 시 해제) */
  private ChatWebSocketManager.McpConfigListener mcpConfigListener;

  private static final class ServerRow {
    final Map<String, Text> fieldTexts = new LinkedHashMap<>();
    Label testResultLabel;
    // DC-1227: OAuth 서버 행에서만 쓰임
    Label oauthStatusLabel;
    Button oauthActionButton;
  }

  private static final class PendingRequest {
    final String serverName;
    final String type; // "set" | "test" | "oauthStart" (세션 복구는 PersonalMcpOAuthRestoreService 가 추적)

    PendingRequest(String serverName, String type) {
      this.serverName = serverName;
      this.type = type;
    }
  }

  public PersonalMcpSection(IPreferenceStore preferenceStore) {
    this.preferenceStore = preferenceStore;
  }

  /**
   * 섹션 UI 생성. 반환된 Control의 GridData(span 등)는 호출자가 설정한다.
   */
  public Control create(Composite parent) {
    policyEnabled = preferenceStore.getBoolean(PREF_POLICY_ENABLED);

    Group group = new Group(parent, SWT.NONE);
    group.setText("개인 MCP 자격");
    group.setLayout(new GridLayout(1, false));
    sectionRoot = group;

    Label description = new Label(group, SWT.WRAP);
    description.setText("로컬 MCP 서버(stdio)에 사용할 개인 자격을 입력합니다. "
        + "값은 이 PC에만 저장되며 서버로 전송되지 않습니다.");
    description.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

    bodyComposite = new Composite(group, SWT.NONE);
    bodyComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
    bodyComposite.setLayout(new GridLayout(1, false));

    rebuildBody();

    // mcp_config 응답 수신 → 서버 목록/정책 실시간 반영 (dispose에서 해제)
    registerMcpConfigListener();

    // Runtime에 서버 목록/정책 조회 발송 (async)
    wsRegistry = ChatWebSocketManagerRegistry.getInstance();
    if (wsRegistry != null && wsRegistry.hasActiveConnection()) {
      requestStatus();
      // 저장된 OAuth 세션 복구는 여기서 하지 않는다 — 인증 완료 후 연결당 1회
      // PersonalMcpOAuthRestoreService 가 보내고, 응답·토큰 저장도 그쪽이 화면과 무관하게 처리한다.
      // 이 화면은 mcp_config_status 재조회로 복구 결과를 표시만 한다.
    }

    return group;
  }

  private void registerMcpConfigListener() {
    mcpConfigListener = (action, replyTo, msg) -> Display.getDefault().asyncExec(() -> {
      if (sectionRoot == null || sectionRoot.isDisposed()) {
        return;
      }
      if ("mcp_config_status".equals(action)) {
        policyEnabled = msg.policyEnabled;
        servers = msg.servers != null ? msg.servers : new ArrayList<>();
        try {
          preferenceStore.setValue(PREF_POLICY_ENABLED, policyEnabled);
        } catch (Exception e) {
          logger.warn("Failed to cache MCP policy: {}", e.getMessage());
        }
        rebuildBody();

        PendingRequest pending = replyTo != null ? pendingRequests.remove(replyTo) : null;
        if (pending != null && "set".equals(pending.type) && msg.message != null && !msg.message.isEmpty()) {
          MessageDialog.openInformation(getShell(), "개인 MCP 자격", msg.message);
        }
      } else if ("ack".equals(action)) {
        PendingRequest pending = replyTo != null ? pendingRequests.remove(replyTo) : null;
        if (pending != null && "test".equals(pending.type)) {
          updateTestResult(pending.serverName, msg != null && msg.message != null ? msg.message : "연결 성공", false);
        }
      } else if ("error".equals(action)) {
        PendingRequest pending = replyTo != null ? pendingRequests.remove(replyTo) : null;
        String errMsg = (msg != null && msg.message != null) ? msg.message : "알 수 없는 오류";
        if (pending != null && "test".equals(pending.type)) {
          updateTestResult(pending.serverName, errMsg, true);
        } else if (pending != null) {
          // 사용자가 직접 실행한 저장·해제·로그인의 거부(정책 위반 등)는 silent 무시 금지 — 명시 표시
          MessageDialog.openError(getShell(), "개인 MCP 자격", errMsg);
        } else {
          // 이 화면이 보내지 않은 요청(세션 시작 시 자동 복구 등)의 거부 — 사용자가 시작한 작업이
          // 아니므로 팝업하지 않는다. 원인은 서비스 로그에 남고 상태는 mcp_config_status 로 표시된다.
          logger.debug("mcp_config error (이 화면의 요청 아님, replyTo={}): {}", replyTo, errMsg);
        }
      } else if ("mcp_oauth_complete".equals(action)) {
        // DC-1227: mcp_oauth_start의 비동기 후속 push 또는 mcp_oauth_restore의 직접 응답
        handleOAuthComplete(replyTo, msg);
      }
    });
    ChatWebSocketManager.addMcpConfigListener(mcpConfigListener);
  }

  /** 리스너 해제 — 호출 누락 시 disposed 위젯 접근 위험 (페이지 dispose에서 반드시 호출) */
  public void dispose() {
    if (mcpConfigListener != null) {
      ChatWebSocketManager.removeMcpConfigListener(mcpConfigListener);
      mcpConfigListener = null;
    }
  }

  private void rebuildBody() {
    if (bodyComposite == null || bodyComposite.isDisposed()) {
      return;
    }
    for (Control child : bodyComposite.getChildren()) {
      child.dispose();
    }
    serverRows.clear();

    // DC-1087: "shared"(공용, 개인 자격 불필요) 서버는 개인 MCP 자격 정책과 무관하므로
    // policyEnabled 게이팅 밖에서 항상 보여준다 — 그 정책이 꺼져 있어도 연결 상태 확인은
    // 가능해야 "설정 화면에서 모든 MCP 연결 상태 확인"이라는 요구를 충족한다.
    for (McpServerStatus server : servers) {
      if (server.isShared()) {
        createSharedServerRow(bodyComposite, server);
      }
    }

    long personalEligibleCount = servers.stream().filter(s -> !s.isShared()).count();

    if (!policyEnabled) {
      Label label = new Label(bodyComposite, SWT.WRAP);
      label.setText("관리자가 개인 MCP 자격 사용을 허용하지 않았습니다.");
      label.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
    } else if (personalEligibleCount == 0) {
      Label label = new Label(bodyComposite, SWT.NONE);
      label.setText("개인 자격이 필요한 MCP 서버가 없습니다.");
      label.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
    } else {
      for (McpServerStatus server : servers) {
        if (!server.isShared()) {
          createServerRow(bodyComposite, server);
        }
      }
    }

    if (sectionRoot != null && !sectionRoot.isDisposed()) {
      sectionRoot.requestLayout();
    }
    updateScrolledCompositeMinSize();
  }

  /**
   * mcp_config_status는 페이지가 이미 열린 뒤 비동기로 도착해 서버 행을 새로 추가하므로,
   * 페이지를 감싼 {@link ScrolledComposite}(있다면)의 스크롤 범위를 다시 계산해줘야
   * 늘어난 내용이 창 밖으로 잘리지 않고 스크롤로 닿을 수 있다.
   */
  private void updateScrolledCompositeMinSize() {
    Control control = sectionRoot;
    while (control != null && !(control instanceof ScrolledComposite)) {
      control = control.getParent();
    }
    if (control instanceof ScrolledComposite) {
      ScrolledComposite scrolled = (ScrolledComposite) control;
      Control content = scrolled.getContent();
      if (content instanceof Composite && !content.isDisposed()) {
        // 같은 내용의 status가 다시 도착해 전체 크기가 변하지 않으면(OAuth 세션 복구 후
        // 재조회 등) requestLayout()만으로는 리사이즈가 연쇄되지 않아, dispose 후 새로 만든
        // 서버 행 위젯들이 배치되지 못하고 0×0으로 남는다 — 크기 변화와 무관하게 강제 재귀
        // 레이아웃으로 배치를 보장한다 (PersonalLlmSection과 동일 패턴).
        ((Composite) content).layout(true, true);
        scrolled.setMinSize(content.computeSize(SWT.DEFAULT, SWT.DEFAULT));
      }
    }
  }

  private void createServerRow(Composite parent, McpServerStatus server) {
    if (server.isOAuth()) {
      createOAuthServerRow(parent, server);
      return;
    }

    Group serverGroup = new Group(parent, SWT.NONE);
    serverGroup.setText(server.serverName + (server.configured ? "  [설정됨]" : "  [미설정]"));
    serverGroup.setLayout(new GridLayout(2, false));
    serverGroup.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

    ServerRow row = new ServerRow();

    for (McpCredentialSchemaEntry entry : server.credentialSchema) {
      Label keyLabel = new Label(serverGroup, SWT.NONE);
      keyLabel.setText(entry.key + (entry.required ? " *" : "") + ":");

      Composite fieldRow = new Composite(serverGroup, SWT.NONE);
      fieldRow.setLayout(new GridLayout(2, false));
      fieldRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

      Text fieldText = new Text(fieldRow, SWT.BORDER | SWT.SINGLE | SWT.PASSWORD);
      fieldText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
      row.fieldTexts.put(entry.key, fieldText);

      if (server.credentialKeys != null && server.credentialKeys.contains(entry.key)) {
        Label savedLabel = new Label(fieldRow, SWT.NONE);
        savedLabel.setText("(저장됨 — 변경하려면 입력)");
      }
    }

    // DC-1087: 개인 자격 설정 여부(위 타이틀의 [설정됨]/[미설정])와 별개로 실제 연결 상태도
    // 보여준다. 단 자격이 아직 없는 서버는 연결을 시도해본 적이 없어 Runtime이 "최근 실패
    // 기록 없음"을 이유로 connected=true를 주므로, 그대로 달면 "[미설정] 연결됨"이라는 모순된
    // 표시가 된다 — 자격이 갖춰진 뒤에만 보여준다.
    if (server.configured) {
      createConnectionStatusLabel(serverGroup, server);
    }

    Composite buttonRow = new Composite(serverGroup, SWT.NONE);
    GridData buttonRowGd = new GridData(SWT.FILL, SWT.TOP, true, false);
    buttonRowGd.horizontalSpan = 2;
    buttonRow.setLayoutData(buttonRowGd);
    buttonRow.setLayout(new GridLayout(4, false));

    Button saveButton = new Button(buttonRow, SWT.PUSH);
    saveButton.setText("저장");
    saveButton.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e) {
        handleSave(server.serverName, row);
      }
    });

    Button testButton = new Button(buttonRow, SWT.PUSH);
    testButton.setText("연결 테스트");
    testButton.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e) {
        handleTest(server.serverName, row);
      }
    });

    if (server.configured) {
      Button clearButton = new Button(buttonRow, SWT.PUSH);
      clearButton.setText("삭제");
      clearButton.addSelectionListener(new SelectionAdapter() {
        @Override
        public void widgetSelected(SelectionEvent e) {
          handleClear(server.serverName);
        }
      });
    }

    row.testResultLabel = new Label(buttonRow, SWT.NONE);
    row.testResultLabel.setText("");
    row.testResultLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    serverRows.put(server.serverName, row);
  }

  /**
   * DC-1087: connected로부터 색상 있는 연결 상태 Label을 만들어 parent에 붙인다. lastError는
   * raw exception 텍스트라 일반 사용자 화면에는 노출하지 않는다(연결됨/연결 끊김만으로
   * 충분하다는 팀 판단).
   *
   * <p>이 필드를 아직 안 보내는 구버전 Runtime과 짝지어지면 connected가 null인데, 그때는 연결
   * 여부를 알 수 없는 것이므로 "연결됨"도 "연결 끊김"도 둘 다 거짓말이다 — 배지를 생략한다.
   */
  private void createConnectionStatusLabel(Composite parent, McpServerStatus server) {
    if (server.connected == null) {
      return;
    }
    Label label = new Label(parent, SWT.WRAP);
    label.setText(server.connected ? "연결됨" : "연결 끊김");
    label.setForeground(
        Display.getDefault().getSystemColor(server.connected ? SWT.COLOR_DARK_GREEN : SWT.COLOR_RED));
    GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
    gd.horizontalSpan = 2;
    label.setLayoutData(gd);
  }

  /** DC-1087: 공용(개인 자격 불필요) 서버 — 이름 + 연결 상태 배지만 있는 가장 단순한 카드. */
  private void createSharedServerRow(Composite parent, McpServerStatus server) {
    Group serverGroup = new Group(parent, SWT.NONE);
    serverGroup.setText(server.serverName);
    serverGroup.setLayout(new GridLayout(2, false));
    serverGroup.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

    ServerRow row = new ServerRow();
    createConnectionStatusLabel(serverGroup, server);

    serverRows.put(server.serverName, row);
  }

  // ── DC-1227: 개인 원격 MCP OAuth 2.1 로그인 ──

  /** credential_schema 텍스트 필드 대신 로그인 상태 + 로그인/로그아웃 버튼만 있는 행. */
  private void createOAuthServerRow(Composite parent, McpServerStatus server) {
    Group serverGroup = new Group(parent, SWT.NONE);
    serverGroup.setText(server.serverName + (server.oauthAuthenticated ? "  [로그인됨]" : "  [미로그인]"));
    serverGroup.setLayout(new GridLayout(2, false));
    serverGroup.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

    ServerRow row = new ServerRow();

    row.oauthStatusLabel = new Label(serverGroup, SWT.NONE);
    row.oauthStatusLabel.setText(oauthStatusText(server));
    GridData statusGd = new GridData(SWT.FILL, SWT.CENTER, true, false);
    statusGd.horizontalSpan = 2;
    row.oauthStatusLabel.setLayoutData(statusGd);

    // DC-1087: 로그인 여부와 별개로 실제 연결 상태도 보여준다. 미로그인 서버는 연결을 시도해본
    // 적이 없어 "[미로그인] 연결됨"이 되므로 로그인된 뒤에만 보여준다.
    if (server.oauthAuthenticated) {
      createConnectionStatusLabel(serverGroup, server);
    }

    row.oauthActionButton = new Button(serverGroup, SWT.PUSH);
    row.oauthActionButton.setText(server.oauthAuthenticated ? "로그아웃" : "OAuth로 로그인");
    row.oauthActionButton.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e) {
        if (server.oauthAuthenticated) {
          handleOAuthLogout(server.serverName);
        } else {
          handleOAuthLogin(server.serverName, row);
        }
      }
    });

    serverRows.put(server.serverName, row);
  }

  private String oauthStatusText(McpServerStatus server) {
    if (!server.oauthAuthenticated) {
      return "로그인이 필요합니다.";
    }
    if (server.oauthExpiresAt != null) {
      java.time.Instant expiresAt = java.time.Instant.ofEpochSecond(server.oauthExpiresAt.longValue());
      return "로그인됨 (만료: " + expiresAt + ")";
    }
    return "로그인됨";
  }

  private void handleOAuthLogin(String serverName, ServerRow row) {
    ChatWebSocketManager manager = connectedManager();
    if (manager == null) {
      updateOAuthStatus(serverName, "Runtime 미연결", true);
      return;
    }
    if (row.oauthActionButton != null && !row.oauthActionButton.isDisposed()) {
      row.oauthActionButton.setEnabled(false);
    }
    updateOAuthStatus(serverName, "브라우저에서 로그인을 진행해주세요...", false);
    String reqId = manager.sendMcpOAuthStart(serverName);
    if (reqId == null) {
      updateOAuthStatus(serverName, "전송 실패", true);
      if (row.oauthActionButton != null && !row.oauthActionButton.isDisposed()) {
        row.oauthActionButton.setEnabled(true);
      }
      return;
    }
    pendingRequests.put(reqId, new PendingRequest(serverName, "oauthStart"));

    Display.getDefault().timerExec(OAUTH_TIMEOUT_MS, () -> {
      PendingRequest pending = pendingRequests.remove(reqId);
      if (pending != null) {
        updateOAuthStatus(serverName, "로그인 대기 시간 초과", true);
      }
    });
  }

  private void handleOAuthLogout(String serverName) {
    PersonalMcpOAuthManager.clear(serverName);
    ChatWebSocketManager manager = connectedManager();
    if (manager != null) {
      manager.sendMcpOAuthLogout(serverName);
    }
    requestStatus();
  }

  /**
   * mcp_oauth_complete 의 화면 반영. 토큰 저장·정리는 PersonalMcpOAuthRestoreService 가 이 화면과
   * 무관하게 이미 끝냈으므로 여기서는 상태 표시와 사용자 트리거 로그인의 팝업만 담당한다.
   */
  private void handleOAuthComplete(String replyTo, McpConfigMessage msg) {
    String serverName = msg != null ? msg.oauthServerName : null;
    if (serverName == null) {
      return;
    }
    PendingRequest pending = replyTo != null ? pendingRequests.remove(replyTo) : null;

    boolean success = msg.oauthSuccess != null && msg.oauthSuccess;
    if (success) {
      updateOAuthStatus(serverName, "로그인 완료", false);
      if (pending != null && "oauthStart".equals(pending.type)) {
        MessageDialog.openInformation(getShell(), "개인 MCP 자격", "'" + serverName + "' MCP 서버 로그인이 완료되었습니다.");
      }
    } else {
      String errMsg = msg.oauthError != null ? msg.oauthError : "알 수 없는 오류";
      updateOAuthStatus(serverName, errMsg, true);
      if (pending != null && "oauthStart".equals(pending.type)) {
        // 사용자가 직접 트리거한 로그인 실패만 팝업 — 조용한 백그라운드 복구 실패는 상태 라벨로만 표시
        MessageDialog.openError(getShell(), "개인 MCP 자격", "'" + serverName + "' MCP 서버 로그인 실패: " + errMsg);
      }
    }
    // 정확한 oauth_expires_at 등은 상태 재조회로 받는다 — 서버 목록/버튼 라벨을 최신화한다.
    requestStatus();
  }

  private void updateOAuthStatus(String serverName, String message, boolean isError) {
    Display.getDefault().asyncExec(() -> {
      ServerRow row = serverRows.get(serverName);
      if (row == null || row.oauthStatusLabel == null || row.oauthStatusLabel.isDisposed()) {
        return;
      }
      row.oauthStatusLabel.setText(message);
      row.oauthStatusLabel.setForeground(
          Display.getDefault().getSystemColor(isError ? SWT.COLOR_RED : SWT.COLOR_DARK_GREEN));
      row.oauthStatusLabel.redraw();
      if (row.oauthActionButton != null && !row.oauthActionButton.isDisposed()) {
        row.oauthActionButton.setEnabled(true);
      }
    });
  }

  private Map<String, String> collectFieldValues(ServerRow row) {
    Map<String, String> result = new LinkedHashMap<>();
    for (Map.Entry<String, Text> entry : row.fieldTexts.entrySet()) {
      if (!entry.getValue().isDisposed()) {
        result.put(entry.getKey(), entry.getValue().getText());
      }
    }
    return result;
  }

  private void handleSave(String serverName, ServerRow row) {
    PersonalMcpManager.save(serverName, collectFieldValues(row), true);
    sendSet(serverName);
  }

  private void handleClear(String serverName) {
    PersonalMcpManager.clear(serverName);
    ChatWebSocketManager manager = connectedManager();
    if (manager != null) {
      String reqId = manager.sendMcpConfigSet(serverName, new LinkedHashMap<>(), false);
      if (reqId != null) {
        pendingRequests.put(reqId, new PendingRequest(serverName, "set"));
      }
    }
  }

  /** 저장된 개인 MCP 자격을 Runtime에 적용 (핫 리로드). handleSave에서 호출. */
  private void sendSet(String serverName) {
    ChatWebSocketManager manager = connectedManager();
    if (manager == null) {
      logger.debug("[sendSet] Runtime 미연결 — 다음 연결 시 재전송 필요");
      return;
    }
    PersonalMcpStatus status = PersonalMcpManager.load(serverName);
    Map<String, String> credentials = status.enabled() ? PersonalMcpManager.getCredentials(serverName) : new LinkedHashMap<>();
    String reqId = manager.sendMcpConfigSet(serverName, credentials, status.enabled());
    if (reqId != null) {
      pendingRequests.put(reqId, new PendingRequest(serverName, "set"));
    }
  }

  private void handleTest(String serverName, ServerRow row) {
    ChatWebSocketManager manager = connectedManager();
    if (manager == null) {
      updateTestResult(serverName, "Runtime 미연결", true);
      return;
    }

    // 빈 입력 필드는 "기존 값 유지" — 저장된 값과 새 입력을 병합해 테스트한다.
    Map<String, String> effective = new LinkedHashMap<>(PersonalMcpManager.getCredentials(serverName));
    for (Map.Entry<String, String> entry : collectFieldValues(row).entrySet()) {
      String value = entry.getValue();
      if (value != null && !value.trim().isEmpty()) {
        effective.put(entry.getKey(), value.trim());
      }
    }

    clearTestResult(row);
    String reqId = manager.sendMcpConfigTest(serverName, effective);
    if (reqId == null) {
      updateTestResult(serverName, "전송 실패", true);
      return;
    }
    pendingRequests.put(reqId, new PendingRequest(serverName, "test"));

    // 20s 내 응답 없으면 시간 초과 표시
    Display.getDefault().timerExec(TEST_TIMEOUT_MS, () -> {
      PendingRequest pending = pendingRequests.remove(reqId);
      if (pending != null) {
        updateTestResult(serverName, "시간 초과", true);
      }
    });
  }

  private void updateTestResult(String serverName, String message, boolean isError) {
    // dispose 재확인은 asyncExec runnable 내부에서 — 큐잉 후 페이지가 닫히거나 상태가
    // 갱신되어 행이 재구성되면 이전 가드를 통과한 runnable이 disposed Label에 접근해
    // SWTException 발생 가능 (DC-878 codex CRITICAL과 동일한 함정).
    Display.getDefault().asyncExec(() -> {
      ServerRow row = serverRows.get(serverName);
      if (row == null || row.testResultLabel == null || row.testResultLabel.isDisposed()) {
        return;
      }
      row.testResultLabel.setText(message);
      row.testResultLabel.setForeground(
          Display.getDefault().getSystemColor(isError ? SWT.COLOR_RED : SWT.COLOR_DARK_GREEN));
      row.testResultLabel.redraw();
    });
  }

  private void clearTestResult(ServerRow row) {
    if (row.testResultLabel != null && !row.testResultLabel.isDisposed()) {
      row.testResultLabel.setText("");
      row.testResultLabel.redraw();
    }
  }

  /** 연결된 매니저로 서버 목록/정책 조회 발송 (설정 화면 오픈 시) */
  private void requestStatus() {
    ChatWebSocketManager manager = connectedManager();
    if (manager != null) {
      manager.sendMcpConfigStatus();
    }
  }

  private ChatWebSocketManager connectedManager() {
    if (wsRegistry == null) {
      wsRegistry = ChatWebSocketManagerRegistry.getInstance();
    }
    return wsRegistry != null ? wsRegistry.getFirstConnectedManager() : null;
  }

  private Shell getShell() {
    return sectionRoot != null && !sectionRoot.isDisposed()
        ? sectionRoot.getShell()
        : Display.getDefault().getActiveShell();
  }

  /**
   * 메인 페이지 performOk에서 호출. 개인 MCP 자격은 서버 행 단위 "저장" 버튼으로
   * 즉시 반영되므로(페이지 Save와 무관), 여기서는 항상 성공을 반환한다.
   */
  public boolean performOk() {
    return true;
  }

  /** Restore Defaults — 메인 페이지 performDefaults에서 호출. 즉시 반영 UI라 별도 동작 없음. */
  public void performDefaults() {
    // no-op: 개인 MCP 자격은 서버 행 단위로 즉시 저장/삭제되며, 페이지 레벨 초기화 대상이 아니다.
  }
}
