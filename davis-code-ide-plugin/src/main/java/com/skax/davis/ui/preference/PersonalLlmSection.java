package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 사용자 지정 LLM 설정 섹션 (DC-895).
 *
 * <p>단독 preference 페이지(PersonalLlmPreferencePage)였던 UI를 메인
 * {@link DavisPreferencePage}에 임베드 가능한 섹션으로 추출했다.
 * VSCode(FullSettings)·IntelliJ(메인 Configurable 내 섹션)와 동일한 UX:
 * "사용자 지정 LLM 사용" 체크 시에만 상세 필드가 expand 된다.
 *
 * <p>동작 계약은 기존 페이지와 동일:
 * - 정책 게이트: policy off면 상세 대신 관리자 미허용 안내 표시
 * - 연결 테스트: llm_config_test 발송 + ack/error 매칭 (20s 시간초과)
 * - 저장(performOk): secure storage 저장 + llm_config_set 핫 리로드
 * - llm_config_status 수신 시 정책 실시간 반영 (섹션 재구성)
 */
public class PersonalLlmSection {

  private static final Logger logger = LoggerFactory.getLogger(PersonalLlmSection.class);

  private final IPreferenceStore preferenceStore;

  private Composite sectionRoot;
  private Button enableCheckbox;
  private Composite detailsComposite;

  private Combo providerCombo;
  private Text modelText;
  private Text baseUrlText;
  private Text apiKeyText;
  private Button testButton;
  private Label testResultLabel;

  private Label policyDisabledLabel;

  private PersonalLlmConfig currentConfig;
  private LlmConfigPolicy currentPolicy;
  private boolean hasApiKey;

  private ChatWebSocketManagerRegistry wsRegistry;

  /** 연결 테스트 응답 대기 중 여부 (ack/error 매칭용) */
  private volatile boolean testPending = false;

  /** llm_config 응답 수신 리스너 (dispose 시 해제) */
  private ChatWebSocketManager.LlmConfigListener llmConfigListener;

  public PersonalLlmSection(IPreferenceStore preferenceStore) {
    this.preferenceStore = preferenceStore;
  }

  /**
   * 섹션 UI 생성. 반환된 Control의 GridData(span 등)는 호출자가 설정한다.
   */
  public Control create(Composite parent) {
    loadConfig();
    loadPolicy();

    Group group = new Group(parent, SWT.NONE);
    group.setText("사용자 지정 LLM");
    group.setLayout(new GridLayout(1, false));
    sectionRoot = group;

    Label description = new Label(group, SWT.WRAP);
    description.setText("커스텀 LLM 설정을 통해 자신의 LLM 서비스를 이용할 수 있습니다");
    description.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));

    createEnableSection(group);

    detailsComposite = new Composite(group, SWT.NONE);
    GridData detailsGd = new GridData(SWT.FILL, SWT.FILL, true, false);
    detailsComposite.setLayoutData(detailsGd);
    detailsComposite.setLayout(new GridLayout(2, false));

    if (currentPolicy.enabled()) {
      createDetailsControls(detailsComposite);
    } else {
      createPolicyDisabledMessage(detailsComposite);
    }
    updateDetailsVisibility();

    // llm_config 응답 수신 → 정책/테스트 결과 실시간 반영 (dispose에서 해제)
    registerLlmConfigListener();

    // Runtime에 정책/상태 조회 발송 (async)
    wsRegistry = ChatWebSocketManagerRegistry.getInstance();
    if (wsRegistry != null && wsRegistry.hasActiveConnection()) {
      broadcastLlmConfigStatus();
    }

    return group;
  }

  private void registerLlmConfigListener() {
    llmConfigListener = (action, msg) -> Display.getDefault().asyncExec(() -> {
      if (enableCheckbox == null || enableCheckbox.isDisposed()) {
        return;
      }
      if ("llm_config_status".equals(action)) {
        // 매니저가 preference store 캐시를 이미 갱신함 — 다시 읽어 UI 반영
        loadPolicy();
        applyPolicyToUi();
      } else if ("ack".equals(action) && testPending) {
        testPending = false;
        updateTestResult(msg != null && msg.message != null ? msg.message : "연결 성공", false);
      } else if ("error".equals(action)) {
        String errMsg = (msg != null && msg.message != null) ? msg.message : "알 수 없는 오류";
        if (testPending) {
          testPending = false;
          updateTestResult(errMsg, true);
        } else {
          // set 거부(정책 위반 등)는 silent 무시 금지 — 명시 표시
          org.eclipse.jface.dialogs.MessageDialog.openError(
              getShell(), "사용자 지정 LLM", errMsg);
        }
      }
    });
    ChatWebSocketManager.addLlmConfigListener(llmConfigListener);
  }

  /** 정책 변경을 UI에 반영 — 열린 뒤 정책이 바뀐 경우 상세 섹션을 재구성한다. */
  private void applyPolicyToUi() {
    if (detailsComposite == null || detailsComposite.isDisposed()) {
      return;
    }
    boolean policyAllows = currentPolicy.enabled();
    boolean detailsBuilt = providerCombo != null && !providerCombo.isDisposed();

    if (policyAllows && !detailsBuilt) {
      for (Control child : detailsComposite.getChildren()) {
        child.dispose();
      }
      policyDisabledLabel = null;
      createDetailsControls(detailsComposite);
    } else if (!policyAllows && detailsBuilt) {
      for (Control child : detailsComposite.getChildren()) {
        child.dispose();
      }
      providerCombo = null;
      modelText = null;
      baseUrlText = null;
      apiKeyText = null;
      testButton = null;
      testResultLabel = null;
      createPolicyDisabledMessage(detailsComposite);
    }
    updateDetailsVisibility();
    updateScrolledCompositeMinSize();
  }

  /**
   * llm_config_status는 페이지가 이미 열린 뒤 비동기로 도착해 상세 필드 유무를 바꾸므로,
   * 페이지를 감싼 {@link ScrolledComposite}(있다면)의 스크롤 범위를 다시 계산해줘야
   * 늘어난 내용이 창 밖으로 잘리지 않고 스크롤로 닿을 수 있다 (DC-1225에서 함께 발견/수정).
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

  /** 리스너 해제 — 호출 누락 시 disposed 위젯 접근 위험 (페이지 dispose에서 반드시 호출) */
  public void dispose() {
    if (llmConfigListener != null) {
      ChatWebSocketManager.removeLlmConfigListener(llmConfigListener);
      llmConfigListener = null;
    }
  }

  private void createEnableSection(Composite parent) {
    enableCheckbox = new Button(parent, SWT.CHECK);
    enableCheckbox.setText("사용자 지정 LLM 사용");
    enableCheckbox.setSelection(currentConfig.enabled());
    enableCheckbox.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e) {
        updateDetailsVisibility();
      }
    });
    enableCheckbox.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
  }

  private void createDetailsControls(Composite parent) {
    // Provider Combo
    Label providerLabel = new Label(parent, SWT.NONE);
    providerLabel.setText("LLM 제공자:");
    providerCombo = new Combo(parent, SWT.READ_ONLY | SWT.DROP_DOWN);
    providerCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    java.util.List<String> providers = PersonalLlmUiHelper.getAvailableProviders(currentPolicy);
    for (String provider : providers) {
      providerCombo.add(provider);
    }
    if (!currentConfig.providerType().isEmpty() && providerCombo.indexOf(currentConfig.providerType()) >= 0) {
      providerCombo.select(providerCombo.indexOf(currentConfig.providerType()));
    } else if (providerCombo.getItemCount() > 0) {
      providerCombo.select(0);
    }

    // Model Text
    Label modelLabel = new Label(parent, SWT.NONE);
    modelLabel.setText("모델명:");
    modelText = new Text(parent, SWT.BORDER | SWT.SINGLE);
    modelText.setText(currentConfig.model());
    modelText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    // Base URL Text
    Label baseUrlLabel = new Label(parent, SWT.NONE);
    baseUrlLabel.setText("Base URL:");
    baseUrlText = new Text(parent, SWT.BORDER | SWT.SINGLE);
    baseUrlText.setText(currentConfig.baseUrl());
    baseUrlText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    // API Key Text
    Label apiKeyLabel = new Label(parent, SWT.NONE);
    apiKeyLabel.setText("API 키:");
    Composite apiKeyRow = new Composite(parent, SWT.NONE);
    apiKeyRow.setLayout(new GridLayout(2, false));
    apiKeyRow.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    apiKeyText = new Text(apiKeyRow, SWT.BORDER | SWT.SINGLE | SWT.PASSWORD);
    apiKeyText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    Label apiKeyIndicator = new Label(apiKeyRow, SWT.NONE);
    if (hasApiKey) {
      apiKeyIndicator.setText(PersonalLlmUiHelper.getApiKeySavedMessage());
      apiKeyIndicator.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    // Test Connection Button
    Composite testRow = new Composite(parent, SWT.NONE);
    GridData testRowGd = new GridData(SWT.FILL, SWT.TOP, true, false);
    testRowGd.horizontalSpan = 2;
    testRow.setLayoutData(testRowGd);
    testRow.setLayout(new GridLayout(2, false));

    testButton = new Button(testRow, SWT.PUSH);
    testButton.setText("연결 테스트");
    testButton.addSelectionListener(new SelectionAdapter() {
      @Override
      public void widgetSelected(SelectionEvent e) {
        handleTestConnection();
      }
    });

    testResultLabel = new Label(testRow, SWT.NONE);
    testResultLabel.setText("");
    testResultLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
  }

  private void createPolicyDisabledMessage(Composite parent) {
    policyDisabledLabel = new Label(parent, SWT.WRAP);
    policyDisabledLabel.setText(PersonalLlmUiHelper.getPolicyDisabledMessage());
    GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
    gd.horizontalSpan = 2;
    policyDisabledLabel.setLayoutData(gd);
  }

  /**
   * 체크박스·정책 상태에 따른 상세 영역 expand/collapse.
   *
   * <p>단독 페이지 시절에는 setEnabled로 회색 처리만 했지만, 메인 페이지 섹션에서는
   * 미사용 시 공간을 차지하지 않도록 GridData.exclude로 실제 collapse 한다 (DC-895).
   * 정책 미허용 안내(policyDisabledLabel)는 collapse 하지 않고 항상 노출한다.
   */
  private void updateDetailsVisibility() {
    if (detailsComposite == null || detailsComposite.isDisposed()) {
      return;
    }
    boolean isEnabled = enableCheckbox.getSelection();
    boolean policyAllows = currentPolicy.enabled();
    boolean detailsBuilt = providerCombo != null && !providerCombo.isDisposed();

    // DC-896: 정책 미허용 시 체크박스도 비활성화 — 켤 수 없는데 토글만 되던 버그.
    // 저장된 enabled 상태는 그대로 보여 사용자 의도는 유지하되 회색 처리로 조작 차단.
    // (IntelliJ는 enableCheckBox.setEnabled(false)로 이미 동일하게 동작)
    enableCheckbox.setEnabled(policyAllows);

    // 정책 미허용 안내가 표시 중이면 항상 노출, 상세 컨트롤이면 체크 시에만 expand
    boolean showDetails = !policyAllows || (detailsBuilt && isEnabled);

    GridData gd = (GridData) detailsComposite.getLayoutData();
    gd.exclude = !showDetails;
    detailsComposite.setVisible(showDetails);

    if (detailsBuilt) {
      providerCombo.setEnabled(isEnabled && policyAllows);
      modelText.setEnabled(isEnabled && policyAllows);
      baseUrlText.setEnabled(isEnabled && policyAllows);
      apiKeyText.setEnabled(isEnabled && policyAllows);
      testButton.setEnabled(isEnabled && policyAllows);
    }
    if (policyDisabledLabel != null && !policyDisabledLabel.isDisposed()) {
      policyDisabledLabel.setVisible(!policyAllows);
    }

    if (sectionRoot != null && !sectionRoot.isDisposed()) {
      sectionRoot.requestLayout();
    }
  }

  private void loadConfig() {
    currentConfig = PersonalLlmManager.loadConfig();
    hasApiKey = PersonalLlmManager.hasApiKey();
  }

  /** 정책 로드 (ChatWebSocketManager.handleLlmConfigMessage가 갱신하는 preference store 캐시) */
  private void loadPolicy() {
    boolean policyEnabled = preferenceStore.getBoolean("llm.policy.enabled");
    String allowedProviders = preferenceStore.getString("llm.policy.allowed_providers");
    currentPolicy = new LlmConfigPolicy(policyEnabled, allowedProviders);
  }

  /** providerCombo의 현재 선택값 — 비활성/빈 선택이면 null (SWT 인덱스 예외 방지, DC-878 codex CRITICAL) */
  private String selectedProvider() {
    if (providerCombo == null || providerCombo.isDisposed()) {
      return null;
    }
    int idx = providerCombo.getSelectionIndex();
    if (idx < 0 || idx >= providerCombo.getItemCount()) {
      return null;
    }
    return providerCombo.getItem(idx);
  }

  private void handleTestConnection() {
    if (wsRegistry == null) {
      wsRegistry = ChatWebSocketManagerRegistry.getInstance();
    }

    if (wsRegistry == null || !wsRegistry.hasActiveConnection()) {
      updateTestResult("Runtime 미연결", true);
      return;
    }

    clearTestResult();

    String provider = selectedProvider();
    if (provider == null) {
      updateTestResult("사용 가능한 provider가 없습니다", true);
      return;
    }
    String model = modelText.getText().trim();
    String baseUrl = baseUrlText.getText().trim();
    String apiKey = apiKeyText.getText().trim();

    PersonalLlmConfig config = new PersonalLlmConfig(true, provider, model, baseUrl);
    broadcastLlmConfigTest(config, apiKey);

    // 20s 내 응답 없으면 시간 초과 표시
    Display.getDefault().timerExec(20000, () -> {
      if (testPending) {
        testPending = false;
        updateTestResult("시간 초과", true);
      }
    });
  }

  private void updateTestResult(String message, boolean isError) {
    // dispose 재확인은 asyncExec runnable 내부에서 — 큐잉 후 페이지가 닫히면
    // 이전 가드를 통과한 runnable이 disposed Label에 접근해 SWTException 발생 (DC-878 codex CRITICAL)
    Display.getDefault().asyncExec(() -> {
      if (testResultLabel == null || testResultLabel.isDisposed()) {
        return;
      }
      testResultLabel.setText(message);
      if (isError) {
        testResultLabel.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_RED));
      } else {
        testResultLabel.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_DARK_GREEN));
      }
      testResultLabel.redraw();
    });
  }

  private void clearTestResult() {
    if (testResultLabel != null && !testResultLabel.isDisposed()) {
      testResultLabel.setText("");
      testResultLabel.redraw();
    }
  }

  /** 연결된 매니저로 정책/상태 조회 발송 (설정 화면 오픈 시) */
  private void broadcastLlmConfigStatus() {
    try {
      ChatWebSocketManager manager = connectedManager();
      if (manager != null) {
        manager.sendLlmConfigStatus();
      }
    } catch (Exception e) {
      logger.debug("Failed to send llm_config_status: {}", e.getMessage());
    }
  }

  /** 연결된 매니저로 일회성 연결 테스트 발송 */
  private void broadcastLlmConfigTest(PersonalLlmConfig config, String apiKey) {
    try {
      ChatWebSocketManager manager = connectedManager();
      if (manager != null) {
        testPending = true;
        manager.sendLlmConfigTest(config, apiKey);
      } else {
        updateTestResult("Runtime 미연결", true);
      }
    } catch (Exception e) {
      testPending = false;
      updateTestResult("전송 실패: " + e.getMessage(), true);
    }
  }

  /** 연결된 매니저로 설정 적용 발송 (저장 시 핫 리로드) */
  private void broadcastLlmConfigSet(PersonalLlmConfig config, String apiKey) {
    try {
      ChatWebSocketManager manager = connectedManager();
      if (manager != null) {
        manager.sendLlmConfigSet(config, apiKey);
      }
    } catch (Exception e) {
      logger.debug("Failed to send llm_config_set: {}", e.getMessage());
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
   * 저장 — 메인 페이지 performOk에서 호출. 실패(검증 오류) 시 false를 반환해
   * 페이지가 닫히지 않게 한다.
   */
  public boolean performOk() {
    try {
      boolean enabled = enableCheckbox != null && !enableCheckbox.isDisposed()
          && enableCheckbox.getSelection();

      // 정책 비활성(상세 위젯 미생성) 또는 미활성 시 — 저장할 상세 설정 없음.
      // enabled=false 설정만 저장(해제) 후 종료.
      if (!enabled || providerCombo == null || providerCombo.isDisposed()) {
        PersonalLlmManager.saveConfig(new PersonalLlmConfig(false, "", "", ""), "");
        if (wsRegistry == null) {
          wsRegistry = ChatWebSocketManagerRegistry.getInstance();
        }
        if (wsRegistry != null && wsRegistry.hasActiveConnection()) {
          broadcastLlmConfigSet(new PersonalLlmConfig(false, "", "", ""), "");
        }
        return true;
      }

      String provider = selectedProvider();
      if (provider == null) {
        org.eclipse.jface.dialogs.MessageDialog.openError(
            getShell(), "유효하지 않은 설정", "사용 가능한 provider가 없습니다");
        return false;
      }
      String model = modelText.getText().trim();
      String baseUrl = baseUrlText.getText().trim();
      String apiKey = apiKeyText.getText().trim();

      PersonalLlmConfig config = new PersonalLlmConfig(enabled, provider, model, baseUrl);

      if (!config.isValid()) {
        org.eclipse.jface.dialogs.MessageDialog.openError(
            getShell(), "유효하지 않은 설정", "모든 필드를 입력해주세요");
        return false;
      }

      PersonalLlmManager.saveConfig(config, apiKey);

      if (wsRegistry == null) {
        wsRegistry = ChatWebSocketManagerRegistry.getInstance();
      }
      if (wsRegistry != null && wsRegistry.hasActiveConnection()) {
        String savedApiKey = PersonalLlmManager.getApiKey();
        broadcastLlmConfigSet(config, savedApiKey);
      }

      logger.debug("Personal LLM preference saved: enabled={}", enabled);
      return true;
    } catch (Exception e) {
      logger.error("Failed to save personal LLM preference: {}", e.getMessage());
      org.eclipse.jface.dialogs.MessageDialog.openError(
          getShell(), "저장 실패", "설정을 저장할 수 없습니다: " + e.getMessage());
      return false;
    }
  }

  /** Restore Defaults — 메인 페이지 performDefaults에서 호출 */
  public void performDefaults() {
    PersonalLlmManager.clearAll();
    loadConfig();
    if (enableCheckbox != null && !enableCheckbox.isDisposed()) {
      enableCheckbox.setSelection(false);
    }
    if (providerCombo != null && !providerCombo.isDisposed() && providerCombo.getItemCount() > 0) {
      providerCombo.select(0);
    }
    if (modelText != null && !modelText.isDisposed()) {
      modelText.setText("");
    }
    if (baseUrlText != null && !baseUrlText.isDisposed()) {
      baseUrlText.setText("");
    }
    if (apiKeyText != null && !apiKeyText.isDisposed()) {
      apiKeyText.setText("");
    }
    updateDetailsVisibility();
    clearTestResult();
  }
}
