package com.skax.davis.ui.preference;

import java.util.ArrayList;
import java.util.List;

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

import com.skax.davis.ui.chat.protocol.ToolPermissionRuleInfo;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 이 PC에 저장된 도구 허용 설정(local_allow) 조회·해제 섹션 (DC-1502).
 *
 * <p>{@link PersonalMcpSection}과 동일한 임베드형 섹션 패턴을 따른다. 설정 페이지가 열리는
 * 시점에는 활성 chatId를 알 수 없어(mcp_config·llm_config 섹션과 동일한 제약) session_allow
 * 룰은 조회하지 않고 local_allow(현재 프로젝트)만 조회·표시한다 — VSCode DC-1502 UX와 동일
 * 이유로 별도 설명 문단은 두지 않는다(로컬 검증 중 사용자 피드백 반영).
 */
public class PersonalToolPermissionSection {

  private static final Logger logger = LoggerFactory.getLogger(PersonalToolPermissionSection.class);

  private Composite sectionRoot;
  private Composite bodyComposite;

  private List<ToolPermissionRuleInfo> rules = new ArrayList<>();

  private ChatWebSocketManagerRegistry wsRegistry;

  /** tool_permission 응답 수신 리스너 (dispose 시 해제) */
  private ChatWebSocketManager.ToolPermissionListener toolPermissionListener;

  /**
   * 섹션 UI 생성. 반환된 Control의 GridData(span 등)는 호출자가 설정한다.
   */
  public Control create(Composite parent) {
    Group group = new Group(parent, SWT.NONE);
    // 목록에는 PC 범위만이 아니라 세션·대화 범위 허용도 함께 온다. 제목이 "이 PC에서 항상" 이면
    // 연결이 끊기면 사라지는 허용까지 영구인 것처럼 읽힌다 — 범위는 행마다 적는다.
    group.setText("허용한 도구·경로");
    group.setLayout(new GridLayout(1, false));
    sectionRoot = group;

    bodyComposite = new Composite(group, SWT.NONE);
    bodyComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
    bodyComposite.setLayout(new GridLayout(1, false));

    rebuildBody();

    // tool_permission 응답 수신 → 목록 실시간 반영 (dispose에서 해제)
    registerToolPermissionListener();

    // Runtime에 local 허용 목록 조회 발송 (async)
    wsRegistry = ChatWebSocketManagerRegistry.getInstance();
    if (wsRegistry != null && wsRegistry.hasActiveConnection()) {
      requestStatus();
    }

    return group;
  }

  private void registerToolPermissionListener() {
    toolPermissionListener = (action, msg) -> Display.getDefault().asyncExec(() -> {
      if (sectionRoot == null || sectionRoot.isDisposed()) {
        return;
      }
      if ("error".equals(action)) {
        // 조회/해제 실패는 팝업으로 막지 않는다 — 목록이 비어 보이는 정도의 known gap
        // (VSCode DC-1502 문서와 동일한 트레이드오프). 로그로만 남긴다.
        logger.warn("Tool permission {} 실패: {}", action, msg != null ? msg.message : null);
        return;
      }
      rules = msg != null && msg.rules != null ? msg.rules : new ArrayList<>();
      rebuildBody();
    });
    ChatWebSocketManager.addToolPermissionListener(toolPermissionListener);
  }

  /** 리스너 해제 — 호출 누락 시 disposed 위젯 접근 위험 (페이지 dispose에서 반드시 호출) */
  public void dispose() {
    if (toolPermissionListener != null) {
      ChatWebSocketManager.removeToolPermissionListener(toolPermissionListener);
      toolPermissionListener = null;
    }
  }

  private void rebuildBody() {
    if (bodyComposite == null || bodyComposite.isDisposed()) {
      return;
    }
    for (Control child : bodyComposite.getChildren()) {
      child.dispose();
    }

    if (rules.isEmpty()) {
      Label label = new Label(bodyComposite, SWT.NONE);
      label.setText("저장된 도구 허용 설정이 없습니다.");
      label.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
    } else {
      for (ToolPermissionRuleInfo rule : rules) {
        createRuleRow(bodyComposite, rule);
      }

      // VSCode DC-1502(FullSettings marginTop/marginBottom)와 동일하게 "전체 초기화" 버튼
      // 위아래에 여백을 둬 목록·다음 섹션과 붙지 않게 한다.
      Button resetAllButton = new Button(bodyComposite, SWT.PUSH);
      resetAllButton.setText("전체 초기화");
      GridData resetBtnGd = new GridData(SWT.LEFT, SWT.TOP, false, false);
      resetBtnGd.verticalIndent = 8;
      resetAllButton.setLayoutData(resetBtnGd);
      resetAllButton.addSelectionListener(new SelectionAdapter() {
        @Override
        public void widgetSelected(SelectionEvent e) {
          handleResetAll();
        }
      });

      Label spacer = new Label(bodyComposite, SWT.NONE);
      GridData spacerGd = new GridData();
      spacerGd.heightHint = 16;
      spacer.setLayoutData(spacerGd);
    }

    if (sectionRoot != null && !sectionRoot.isDisposed()) {
      sectionRoot.requestLayout();
    }
    updateScrolledCompositeMinSize();
  }

  /**
   * tool_permission_status 응답은 페이지가 이미 열린 뒤 비동기로 도착해 행을 새로 추가하므로,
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

  private void createRuleRow(Composite parent, ToolPermissionRuleInfo rule) {
    Composite row = new Composite(parent, SWT.NONE);
    row.setLayout(new GridLayout(2, false));
    row.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

    boolean write = "external_file_write".equals(rule.toolName);
    boolean folder = "external_write_access".equals(rule.toolName);
    StringBuilder text = new StringBuilder(ruleLabelFor(rule, write, folder));
    if (rule.argsPattern != null && !rule.argsPattern.isEmpty()) {
      text.append(" · ").append(rule.argsPattern);
    }
    text.append(" · ").append(scopeTextFor(rule, write, folder));

    Label ruleLabel = new Label(row, SWT.NONE);
    ruleLabel.setText(text.toString());
    ruleLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    Button revokeButton = new Button(row, SWT.PUSH);
    revokeButton.setText("해제");
    revokeButton.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e) {
        handleRevoke(rule);
      }
    });
  }

  /**
   * 행의 이름. 도구 이름을 날것으로 보이지 않는다 — 사용자는 Runtime 내부 식별자를 모른다.
   */
  private static String ruleLabelFor(ToolPermissionRuleInfo rule, boolean write, boolean folder) {
    if (write) {
      return "외부 파일 변경 · 승인 대기";
    }
    if (folder) {
      return "외부 폴더 쓰기 허용";
    }
    if ("external_read_access".equals(rule.toolName)) {
      return "외부 경로 읽기 허용";
    }
    return rule.toolName != null ? rule.toolName : "";
  }

  /**
   * 허용이 사는 범위. 문구가 실제 수명보다 길게 읽히면 안 된다 — 폴더 쓰기 허용은 대화 하나에
   * 묶여 있고 연결이 끊기거나 대화를 지우면 사라진다. Runtime 은 그 행의 source 를 "session"
   * 으로 보내지만(프로토콜에 대화 범위 값이 없다) 실제 소유 키는 대화까지 포함한다.
   *
   * <p>영구 허용도 같은 이유로 "이 PC" 라 적지 않는다. 도구 허용은
   * {@code projects/{project_id}/tool_permissions.local.json} 에, 읽기 허용은 project_id 와
   * 워크스페이스 경로까지 넣은 scope 키에 — 둘 다 프로젝트마다 따로 저장되어 같은 PC 라도 다른
   * 프로젝트를 열면 통하지 않는다. 읽기 승인창이 약속한 "이 프로젝트에서 계속 허용"과도 어긋난다.
   * 읽기의 임시 허용만 수명이 달라(24시간) 따로 적는다.
   */
  private static String scopeTextFor(ToolPermissionRuleInfo rule, boolean write, boolean folder) {
    if (write) {
      return "실행 전 철회 가능";
    }
    if (folder) {
      return "이 대화";
    }
    if (rule.isLocal()) {
      return "이 프로젝트";
    }
    if ("external_read_access".equals(rule.toolName)) {
      return "이번 작업만";
    }
    return "이 세션";
  }

  private void handleRevoke(ToolPermissionRuleInfo rule) {
    ChatWebSocketManager manager = connectedManager();
    if (manager == null) {
      logger.debug("[handleRevoke] Runtime 미연결");
      return;
    }
    // 목록에는 PC 범위 외에 외부 읽기·쓰기 허용도 온다. Runtime 은 rule_id 접두사로 저장소를
    // 가르므로(read-·wfolder- 등) source 를 그대로 넘기면 된다. chatId 는 대화 한정 도구 룰에만
    // 쓰이고, 이 섹션이 보여 주는 행들은 그 경로를 타지 않는다.
    manager.sendToolPermissionRevoke(rule.ruleId, rule.source, null);
  }

  private void handleResetAll() {
    ChatWebSocketManager manager = connectedManager();
    if (manager == null) {
      logger.debug("[handleResetAll] Runtime 미연결");
      return;
    }
    manager.sendToolPermissionReset(null);
  }

  /** 연결된 매니저로 local 허용 목록 조회 발송 (설정 화면 오픈 시) */
  private void requestStatus() {
    ChatWebSocketManager manager = connectedManager();
    if (manager != null) {
      manager.sendToolPermissionStatus(null);
    }
  }

  private ChatWebSocketManager connectedManager() {
    if (wsRegistry == null) {
      wsRegistry = ChatWebSocketManagerRegistry.getInstance();
    }
    return wsRegistry != null ? wsRegistry.getFirstConnectedManager() : null;
  }

  /**
   * 메인 페이지 performOk에서 호출. 조회·해제는 행/버튼 단위로 즉시 반영되므로(페이지 Save와
   * 무관), 여기서는 항상 성공을 반환한다.
   */
  public boolean performOk() {
    return true;
  }

  /** Restore Defaults — 메인 페이지 performDefaults에서 호출. 즉시 반영 UI라 별도 동작 없음. */
  public void performDefaults() {
    // no-op: 도구 허용 설정은 행/버튼 단위로 즉시 해제/초기화되며, 페이지 레벨 초기화 대상이 아니다.
  }
}
