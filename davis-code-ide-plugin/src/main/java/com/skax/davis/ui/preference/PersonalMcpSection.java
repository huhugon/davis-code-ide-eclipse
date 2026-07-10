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
  }

  private static final class PendingRequest {
    final String serverName;
    final String type; // "set" | "test"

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
        } else {
          // set 거부(정책 위반 등)는 silent 무시 금지 — 명시 표시
          MessageDialog.openError(getShell(), "개인 MCP 자격", errMsg);
        }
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

    if (!policyEnabled) {
      Label label = new Label(bodyComposite, SWT.WRAP);
      label.setText("관리자가 개인 MCP 자격 사용을 허용하지 않았습니다.");
      label.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
    } else if (servers.isEmpty()) {
      Label label = new Label(bodyComposite, SWT.NONE);
      label.setText("개인 자격이 필요한 MCP 서버가 없습니다.");
      label.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
    } else {
      for (McpServerStatus server : servers) {
        createServerRow(bodyComposite, server);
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
      if (content != null && !content.isDisposed()) {
        scrolled.setMinSize(content.computeSize(SWT.DEFAULT, SWT.DEFAULT));
      }
    }
  }

  private void createServerRow(Composite parent, McpServerStatus server) {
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
