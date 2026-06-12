package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Personal LLM Settings preference page.
 *
 * <p>Provides UI for configuring custom LLM:
 * - Enable/disable checkbox
 * - Provider Combo (filtered by policy)
 * - Model Text field
 * - Base URL Text field
 * - API Key Text field (password)
 * - Test Connection Button
 * - Policy gate: if disabled, entire section is disabled with message
 *
 * <p>Uses ChatWebSocketManager to send llm_config_status/test/set to Runtime.
 */
public class PersonalLlmPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

  private static final Logger logger = LoggerFactory.getLogger(PersonalLlmPreferencePage.class);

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

  /** llm_config 응답 수신 리스너 (페이지 dispose 시 해제) */
  private com.skax.davis.ui.chat.service.ChatWebSocketManager.LlmConfigListener llmConfigListener;

  public PersonalLlmPreferencePage() {
    super();
    setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
    setTitle("사용자 지정 LLM");
    setDescription("커스텀 LLM 설정을 통해 자신의 LLM 서비스를 이용할 수 있습니다");
  }

  @Override
  public void init(IWorkbench workbench) {
    // Load policy immediately on init
    loadPolicy();
  }

  @Override
  protected Control createContents(Composite parent) {
    Composite root = new Composite(parent, SWT.NONE);
    root.setLayout(new GridLayout(1, false));

    // Load initial config and policy
    loadConfig();
    loadPolicy();

    // Create enable/disable section
    createEnableSection(root);

    // Create details section (collapsible by checkbox)
    detailsComposite = new Composite(root, SWT.NONE);
    GridData detailsGd = new GridData(SWT.FILL, SWT.FILL, true, true);
    detailsComposite.setLayoutData(detailsGd);
    detailsComposite.setLayout(new GridLayout(2, false));

    if (currentPolicy.enabled()) {
      createDetailsControls(detailsComposite);
      updateDetailsVisibility();
    } else {
      createPolicyDisabledMessage(detailsComposite);
    }

    // llm_config 응답 수신 → 정책/테스트 결과 실시간 반영 (dispose에서 해제)
    registerLlmConfigListener();

    // Request policy update from Runtime (async)
    wsRegistry = ChatWebSocketManagerRegistry.getInstance();
    if (wsRegistry != null && wsRegistry.hasActiveConnection()) {
      broadcastLlmConfigStatus();
    }

    return root;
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
    com.skax.davis.ui.chat.service.ChatWebSocketManager.addLlmConfigListener(llmConfigListener);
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
      detailsComposite.requestLayout();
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
      detailsComposite.requestLayout();
    }
    updateDetailsVisibility();
  }

  @Override
  public void dispose() {
    if (llmConfigListener != null) {
      com.skax.davis.ui.chat.service.ChatWebSocketManager.removeLlmConfigListener(llmConfigListener);
      llmConfigListener = null;
    }
    super.dispose();
  }

  /**
   * Create enable/disable checkbox section
   */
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

    GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
    enableCheckbox.setLayoutData(gd);
  }

  /**
   * Create detailed config controls
   */
  private void createDetailsControls(Composite parent) {
    // Provider Combo
    Label providerLabel = new Label(parent, SWT.NONE);
    providerLabel.setText("LLM 제공자:");
    providerCombo = new Combo(parent, SWT.READ_ONLY | SWT.DROP_DOWN);
    providerCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

    // Populate provider list from policy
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

    // API Key saved indicator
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

  /**
   * Create policy disabled message
   */
  private void createPolicyDisabledMessage(Composite parent) {
    policyDisabledLabel = new Label(parent, SWT.WRAP);
    policyDisabledLabel.setText(PersonalLlmUiHelper.getPolicyDisabledMessage());
    GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
    gd.horizontalSpan = 2;
    policyDisabledLabel.setLayoutData(gd);
  }

  /**
   * Update visibility of details controls based on enable checkbox and policy
   */
  private void updateDetailsVisibility() {
    boolean isEnabled = enableCheckbox.getSelection();
    boolean policyAllows = currentPolicy.enabled();

    if (providerCombo != null) {
      providerCombo.setEnabled(isEnabled && policyAllows);
    }
    if (modelText != null) {
      modelText.setEnabled(isEnabled && policyAllows);
    }
    if (baseUrlText != null) {
      baseUrlText.setEnabled(isEnabled && policyAllows);
    }
    if (apiKeyText != null) {
      apiKeyText.setEnabled(isEnabled && policyAllows);
    }
    if (testButton != null) {
      testButton.setEnabled(isEnabled && policyAllows);
    }
    if (policyDisabledLabel != null) {
      policyDisabledLabel.setVisible(!policyAllows);
    }
  }

  /**
   * Load current config from preferences
   */
  private void loadConfig() {
    currentConfig = PersonalLlmManager.loadConfig();
    hasApiKey = PersonalLlmManager.hasApiKey();
  }

  /**
   * Load policy from preferences (cached by handleLlmConfigMessage)
   */
  private void loadPolicy() {
    IPreferenceStore store = getPreferenceStore();
    boolean policyEnabled = store.getBoolean("llm.policy.enabled");
    String allowedProviders = store.getString("llm.policy.allowed_providers");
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

  /**
   * Handle test connection button click
   */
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

  /**
   * Update test result label
   */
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

  /**
   * Clear test result label
   */
  private void clearTestResult() {
    if (testResultLabel != null && !testResultLabel.isDisposed()) {
      testResultLabel.setText("");
      testResultLabel.redraw();
    }
  }

  /** 연결된 매니저로 정책/상태 조회 발송 (설정 화면 오픈 시) */
  private void broadcastLlmConfigStatus() {
    try {
      com.skax.davis.ui.chat.service.ChatWebSocketManager manager = connectedManager();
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
      com.skax.davis.ui.chat.service.ChatWebSocketManager manager = connectedManager();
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
      com.skax.davis.ui.chat.service.ChatWebSocketManager manager = connectedManager();
      if (manager != null) {
        manager.sendLlmConfigSet(config, apiKey);
      }
    } catch (Exception e) {
      logger.debug("Failed to send llm_config_set: {}", e.getMessage());
    }
  }

  private com.skax.davis.ui.chat.service.ChatWebSocketManager connectedManager() {
    if (wsRegistry == null) {
      wsRegistry = ChatWebSocketManagerRegistry.getInstance();
    }
    return wsRegistry != null ? wsRegistry.getFirstConnectedManager() : null;
  }

  @Override
  public boolean performOk() {
    try {
      boolean enabled = enableCheckbox != null && enableCheckbox.getSelection();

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

      // Build config from UI
      String provider = selectedProvider();
      if (provider == null) {
        org.eclipse.jface.dialogs.MessageDialog.openError(
            getShell(), "유효하지 않은 설정", "사용 가능한 provider가 없습니다");
        return false;
      }
      String model = modelText.getText().trim();
      String baseUrl = baseUrlText.getText().trim();
      String apiKey = apiKeyText.getText().trim();

      PersonalLlmConfig config =
          new PersonalLlmConfig(enabled, provider, model, baseUrl);

      // Validate if enabled
      if (enabled && !config.isValid()) {
        org.eclipse.jface.dialogs.MessageDialog.openError(
            getShell(),
            "유효하지 않은 설정",
            "모든 필드를 입력해주세요");
        return false;
      }

      // Save config
      PersonalLlmManager.saveConfig(config, apiKey);

      // Send to Runtime via WebSocket if connected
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
          getShell(),
          "저장 실패",
          "설정을 저장할 수 없습니다: " + e.getMessage());
      return false;
    }
  }

  @Override
  protected void performApply() {
    performOk();
  }

  @Override
  public boolean performCancel() {
    // No need to reload; discard changes
    return true;
  }

  @Override
  protected void performDefaults() {
    PersonalLlmManager.clearAll();
    loadConfig();
    enableCheckbox.setSelection(false);
    if (providerCombo != null) {
      if (providerCombo.getItemCount() > 0) {
        providerCombo.select(0);
      }
    }
    if (modelText != null) {
      modelText.setText("");
    }
    if (baseUrlText != null) {
      baseUrlText.setText("");
    }
    if (apiKeyText != null) {
      apiKeyText.setText("");
    }
    updateDetailsVisibility();
    clearTestResult();
  }
}
