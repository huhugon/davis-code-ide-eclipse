package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.skax.davis.runtime.LLMSettingsManager;
import com.skax.davis.runtime.LLMSettingsManager.LLMSettings;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Preference page for LLM settings.
 *
 * Settings are stored in ~/.davis-code/settings.json and read by the Runtime at startup.
 */
public class DavisLLMPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {

    private static final Logger logger = LoggerFactory.getLogger(DavisLLMPreferencePage.class);

    // Provider selection
    private Combo providerCombo;

    // Provider groups
    private Group openrouterGroup;
    private Group openaiGroup;
    private Group ollamaGroup;
    private Group vllmGroup;

    // OpenRouter fields
    private Text openrouterApiKeyText;
    private Text openrouterModelText;

    // OpenAI fields
    private Text openaiApiKeyText;
    private Text openaiModelText;
    private Text openaiBaseUrlText;

    // Ollama fields
    private Text ollamaBaseUrlText;
    private Text ollamaModelText;

    // vLLM fields
    private Text vllmBaseUrlText;
    private Text vllmApiKeyText;
    private Text vllmModelText;

    // Provider names and keys
    private static final String[] PROVIDER_NAMES = { "OpenRouter", "OpenAI", "Ollama", "vLLM" };
    private static final String[] PROVIDER_KEYS = { "openrouter", "openai", "ollama", "vllm" };

    public DavisLLMPreferencePage() {
        super();
        setDescription("LLM Provider 및 인증 설정");
    }

    @Override
    public void init(IWorkbench workbench) {
        // No workbench initialization needed
    }

    @Override
    protected Control createContents(Composite parent) {
        Composite container = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(2, false);
        layout.marginWidth = 0;
        layout.marginHeight = 0;
        container.setLayout(layout);

        // Provider selection
        createProviderSelection(container);

        // Provider-specific groups
        createOpenRouterGroup(container);
        createOpenAIGroup(container);
        createOllamaGroup(container);
        createVLLMGroup(container);

        // Warning label
        createWarningLabel(container);

        // Load current settings
        loadSettings();

        // Show the appropriate group based on selected provider
        updateProviderVisibility();

        return container;
    }

    private void createProviderSelection(Composite parent) {
        Label label = new Label(parent, SWT.NONE);
        label.setText("LLM Provider:");
        GridData labelData = new GridData(SWT.LEFT, SWT.CENTER, false, false);
        label.setLayoutData(labelData);

        providerCombo = new Combo(parent, SWT.DROP_DOWN | SWT.READ_ONLY);
        providerCombo.setItems(PROVIDER_NAMES);
        GridData comboData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        providerCombo.setLayoutData(comboData);

        providerCombo.addSelectionListener(new SelectionAdapter() {
            @Override
            public void widgetSelected(SelectionEvent e) {
                updateProviderVisibility();
            }
        });

        // Add spacing after provider selection
        addSpacing(parent, 15);
    }

    private void createOpenRouterGroup(Composite parent) {
        openrouterGroup = new Group(parent, SWT.NONE);
        openrouterGroup.setText("OpenRouter 설정");
        GridData groupData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        openrouterGroup.setLayoutData(groupData);

        GridLayout groupLayout = new GridLayout(2, false);
        groupLayout.marginWidth = 10;
        groupLayout.marginHeight = 10;
        openrouterGroup.setLayout(groupLayout);

        // API Key
        Label apiKeyLabel = new Label(openrouterGroup, SWT.NONE);
        apiKeyLabel.setText("API Key:");
        openrouterApiKeyText = new Text(openrouterGroup, SWT.BORDER | SWT.PASSWORD);
        openrouterApiKeyText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Model
        Label modelLabel = new Label(openrouterGroup, SWT.NONE);
        modelLabel.setText("Model (선택):");
        openrouterModelText = new Text(openrouterGroup, SWT.BORDER);
        openrouterModelText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        openrouterModelText.setMessage("예: openai/gpt-4o");
    }

    private void createOpenAIGroup(Composite parent) {
        openaiGroup = new Group(parent, SWT.NONE);
        openaiGroup.setText("OpenAI 설정");
        GridData groupData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        openaiGroup.setLayoutData(groupData);

        GridLayout groupLayout = new GridLayout(2, false);
        groupLayout.marginWidth = 10;
        groupLayout.marginHeight = 10;
        openaiGroup.setLayout(groupLayout);

        // API Key
        Label apiKeyLabel = new Label(openaiGroup, SWT.NONE);
        apiKeyLabel.setText("API Key:");
        openaiApiKeyText = new Text(openaiGroup, SWT.BORDER | SWT.PASSWORD);
        openaiApiKeyText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Model
        Label modelLabel = new Label(openaiGroup, SWT.NONE);
        modelLabel.setText("Model (선택):");
        openaiModelText = new Text(openaiGroup, SWT.BORDER);
        openaiModelText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        openaiModelText.setMessage("예: gpt-4o");

        // Base URL
        Label baseUrlLabel = new Label(openaiGroup, SWT.NONE);
        baseUrlLabel.setText("Base URL (선택):");
        openaiBaseUrlText = new Text(openaiGroup, SWT.BORDER);
        openaiBaseUrlText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    private void createOllamaGroup(Composite parent) {
        ollamaGroup = new Group(parent, SWT.NONE);
        ollamaGroup.setText("Ollama 설정");
        GridData groupData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        ollamaGroup.setLayoutData(groupData);

        GridLayout groupLayout = new GridLayout(2, false);
        groupLayout.marginWidth = 10;
        groupLayout.marginHeight = 10;
        ollamaGroup.setLayout(groupLayout);

        // Base URL
        Label baseUrlLabel = new Label(ollamaGroup, SWT.NONE);
        baseUrlLabel.setText("Base URL:");
        ollamaBaseUrlText = new Text(ollamaGroup, SWT.BORDER);
        ollamaBaseUrlText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Model
        Label modelLabel = new Label(ollamaGroup, SWT.NONE);
        modelLabel.setText("Model (선택):");
        ollamaModelText = new Text(ollamaGroup, SWT.BORDER);
        ollamaModelText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        ollamaModelText.setMessage("예: llama2");
    }

    private void createVLLMGroup(Composite parent) {
        vllmGroup = new Group(parent, SWT.NONE);
        vllmGroup.setText("vLLM 설정");
        GridData groupData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        vllmGroup.setLayoutData(groupData);

        GridLayout groupLayout = new GridLayout(2, false);
        groupLayout.marginWidth = 10;
        groupLayout.marginHeight = 10;
        vllmGroup.setLayout(groupLayout);

        // Base URL
        Label baseUrlLabel = new Label(vllmGroup, SWT.NONE);
        baseUrlLabel.setText("Base URL:");
        vllmBaseUrlText = new Text(vllmGroup, SWT.BORDER);
        vllmBaseUrlText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // API Key
        Label apiKeyLabel = new Label(vllmGroup, SWT.NONE);
        apiKeyLabel.setText("API Key (선택):");
        vllmApiKeyText = new Text(vllmGroup, SWT.BORDER | SWT.PASSWORD);
        vllmApiKeyText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        // Model
        Label modelLabel = new Label(vllmGroup, SWT.NONE);
        modelLabel.setText("Model (선택):");
        vllmModelText = new Text(vllmGroup, SWT.BORDER);
        vllmModelText.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    private void createWarningLabel(Composite parent) {
        addSpacing(parent, 15);

        Label warningLabel = new Label(parent, SWT.WRAP);
        warningLabel.setText("* 설정 변경 후 Runtime 재시작이 필요합니다");
        warningLabel.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
        GridData warningData = new GridData(SWT.LEFT, SWT.CENTER, true, false, 2, 1);
        warningLabel.setLayoutData(warningData);
    }

    private void addSpacing(Composite parent, int height) {
        Label spacer = new Label(parent, SWT.NONE);
        GridData gd = new GridData();
        gd.horizontalSpan = 2;
        gd.heightHint = height;
        spacer.setLayoutData(gd);
    }

    private void updateProviderVisibility() {
        int selectedIndex = providerCombo.getSelectionIndex();
        if (selectedIndex < 0) {
            selectedIndex = 0;
        }

        String selectedProvider = PROVIDER_KEYS[selectedIndex];

        // Hide all groups
        setGroupVisible(openrouterGroup, false);
        setGroupVisible(openaiGroup, false);
        setGroupVisible(ollamaGroup, false);
        setGroupVisible(vllmGroup, false);

        // Show only the selected group
        switch (selectedProvider) {
            case "openrouter":
                setGroupVisible(openrouterGroup, true);
                break;
            case "openai":
                setGroupVisible(openaiGroup, true);
                break;
            case "ollama":
                setGroupVisible(ollamaGroup, true);
                break;
            case "vllm":
                setGroupVisible(vllmGroup, true);
                break;
        }

        // Request layout update
        if (openrouterGroup.getParent() != null) {
            openrouterGroup.getParent().layout(true, true);
        }
    }

    private void setGroupVisible(Group group, boolean visible) {
        group.setVisible(visible);
        GridData gd = (GridData) group.getLayoutData();
        gd.exclude = !visible;
    }

    private void loadSettings() {
        try {
            LLMSettingsManager manager = LLMSettingsManager.getInstance();
            LLMSettings settings = manager.loadSettings();

            // Set provider selection
            String provider = settings.getProvider();
            int providerIndex = findProviderIndex(provider);
            providerCombo.select(providerIndex);

            // OpenRouter
            openrouterApiKeyText.setText(settings.getOpenrouterApiKey());
            openrouterModelText.setText(settings.getOpenrouterModel());

            // OpenAI
            openaiApiKeyText.setText(settings.getOpenaiApiKey());
            openaiModelText.setText(settings.getOpenaiModel());
            openaiBaseUrlText.setText(settings.getOpenaiBaseUrl());

            // Ollama
            ollamaBaseUrlText.setText(settings.getOllamaBaseUrl());
            ollamaModelText.setText(settings.getOllamaModel());

            // vLLM
            vllmBaseUrlText.setText(settings.getVllmBaseUrl());
            vllmApiKeyText.setText(settings.getVllmApiKey());
            vllmModelText.setText(settings.getVllmModel());

            logger.debug("Loaded LLM settings, provider: {}", provider);
        } catch (Exception e) {
            logger.error("Failed to load LLM settings", e);
        }
    }

    private int findProviderIndex(String providerKey) {
        for (int i = 0; i < PROVIDER_KEYS.length; i++) {
            if (PROVIDER_KEYS[i].equals(providerKey)) {
                return i;
            }
        }
        return 0; // Default to OpenRouter
    }

    @Override
    public boolean performOk() {
        saveSettings();
        return super.performOk();
    }

    @Override
    protected void performApply() {
        saveSettings();
        super.performApply();
    }

    private void saveSettings() {
        try {
            LLMSettingsManager manager = LLMSettingsManager.getInstance();
            LLMSettings settings = new LLMSettings();

            // Provider
            int selectedIndex = providerCombo.getSelectionIndex();
            if (selectedIndex >= 0 && selectedIndex < PROVIDER_KEYS.length) {
                settings.setProvider(PROVIDER_KEYS[selectedIndex]);
            }

            // OpenRouter
            settings.setOpenrouterApiKey(openrouterApiKeyText.getText().trim());
            settings.setOpenrouterModel(openrouterModelText.getText().trim());

            // OpenAI
            settings.setOpenaiApiKey(openaiApiKeyText.getText().trim());
            settings.setOpenaiModel(openaiModelText.getText().trim());
            settings.setOpenaiBaseUrl(openaiBaseUrlText.getText().trim());

            // Ollama
            settings.setOllamaBaseUrl(ollamaBaseUrlText.getText().trim());
            settings.setOllamaModel(ollamaModelText.getText().trim());

            // vLLM
            settings.setVllmBaseUrl(vllmBaseUrlText.getText().trim());
            settings.setVllmApiKey(vllmApiKeyText.getText().trim());
            settings.setVllmModel(vllmModelText.getText().trim());

            manager.saveSettings(settings);
            logger.debug("Saved LLM settings, provider: {}", settings.getProvider());
        } catch (Exception e) {
            logger.error("Failed to save LLM settings", e);
            setErrorMessage("설정 저장에 실패했습니다: " + e.getMessage());
        }
    }

    @Override
    protected void performDefaults() {
        // Reset to defaults
        providerCombo.select(0); // OpenRouter

        openrouterApiKeyText.setText("");
        openrouterModelText.setText("");

        openaiApiKeyText.setText("");
        openaiModelText.setText("");
        openaiBaseUrlText.setText("");

        ollamaBaseUrlText.setText("http://localhost:11434");
        ollamaModelText.setText("");

        vllmBaseUrlText.setText("http://localhost:8000/v1");
        vllmApiKeyText.setText("");
        vllmModelText.setText("");

        updateProviderVisibility();
        super.performDefaults();
    }
}
