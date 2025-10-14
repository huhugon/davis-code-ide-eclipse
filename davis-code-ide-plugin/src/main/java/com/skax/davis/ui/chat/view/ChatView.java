package com.skax.davis.ui.chat.view;

import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.compare.CompareConfiguration;
import org.eclipse.compare.CompareEditorInput;
import org.eclipse.compare.CompareUI;
import org.eclipse.compare.IEditableContent;
import org.eclipse.compare.IStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.compare.structuremergeviewer.DiffNode;
import org.eclipse.compare.structuremergeviewer.Differencer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jdt.core.ICompilationUnit;
import org.eclipse.jdt.core.IJavaProject;
import org.eclipse.jdt.core.IPackageFragment;
import org.eclipse.jdt.core.IPackageFragmentRoot;
import org.eclipse.jdt.core.IType;
import org.eclipse.jdt.core.JavaCore;
import org.eclipse.jdt.core.JavaModelException;
import org.eclipse.jdt.ui.wizards.NewClassWizardPage;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.text.TextSelection;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.jface.wizard.Wizard;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.TraverseEvent;
import org.eclipse.swt.events.TraverseListener;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPartListener;
import org.eclipse.ui.ISelectionService;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.part.ViewPart;
import org.eclipse.ui.texteditor.ITextEditor;
import org.eclipse.ui.wizards.newresource.BasicNewFileResourceWizard;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.message.NotifyMessage;
import com.skax.davis.ui.chat.message.ToolMessage;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.protocol.ChatResponse;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository.ChatTargetResourceRepositoryListener;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.util.FlexmarkParser;
import com.skax.davis.ui.listener.ChatEventListener;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.selection.ResourceSelectionManager;
import com.skax.davis.ui.util.SwtUtils;
import com.skax.davis.util.DevelopmentMode;


public class ChatView extends ViewPart implements ChatEventListener, ChatTargetResourceRepositoryListener, ResourceSelectionManager.ResourceSelectionListener {

	public static final String ID = "com.skax.davis.ui.chat.view.ChatView";

	private static final boolean AUTO_DIFF_AI_ASSISTED_CODE = false;

	// Diff mode options
	private static final int DIFF_MODE_CREATE_FILE_FIRST = 1;  // 옵션 1: 파일 먼저 생성
	private static final int DIFF_MODE_CREATE_ON_SAVE = 2;     // 옵션 2: 저장 시 생성
	private static final int DIFF_MODE = DIFF_MODE_CREATE_ON_SAVE;  // 현재 모드 설정

	/**
	 * New File 생성 시 Java 파일에 대해 New Class Wizard 사용 여부
	 * - true: Java 파일은 New Class Wizard 사용 (CompilationUnit 생성)
	 * - false: Java 파일도 기존 New File Wizard 사용 (일반 텍스트 파일)
	 */
	private static final boolean USE_NEW_CLASS_WIZARD = true;

	// Browser-based components
	private Browser browser = null;
	private Text inputArea = null;
	// Send button is now in HTML status area, no longer a SWT Button
	private SashForm sashForm = null;

	// Service components (keep existing)
	private ChatWebSocketManager websocketManager = null;

	// State management
	private String turnId = null;
	private String currentStreamId = null;
	private Runnable cancelButtonTimer = null;
	private boolean cancelButtonTimerActive = false;
	private boolean isInputEnabled = true;
	private boolean isProcessingMessage = false;  // 메시지 처리 중 플래그
	private boolean isThinking = false;  // AI 생각 중 상태 플래그
	private StringBuilder currentAiMessage = new StringBuilder();
	private long lastUpdateTime = 0;
	private long streamStartTime = 0;
	private static final long STREAM_TIMEOUT = 30000; // 30초 타임아웃
	private static final long CANCEL_BUTTON_DELAY = 20000; // 20초 후 취소 버튼 표시

	// Message input history
	private static final int MAX_HISTORY_SIZE = 5;
	private java.util.List<String> messageHistory = new java.util.ArrayList<>();

	// Chat session history
	private static final int MAX_SESSION_HISTORY_SIZE = 10;
	private java.util.List<ChatSession> chatSessions = new java.util.ArrayList<>();

	// Tool message tracking
	private java.util.Map<String, String> toolMessageIds = new java.util.HashMap<>();

	// Code diff tracking
	private java.util.Map<String, String> codeDiffMessageIds = new java.util.HashMap<>();

	private IPartListener partListener;
	
	// Request ID to turnId mapping for replyTo handling
	private java.util.Map<String, String> requestToTurnMapping = new java.util.HashMap<>();

	// Resource selection manager for tracking current selection
	private ResourceSelectionManager resourceSelectionManager;

	private static final Logger logger = LoggerFactory.getLogger(ChatView.class);
	
	@Override
	public void init(IViewSite site, IMemento memento) throws PartInitException {
		super.init(site, memento);
		logger.debug("ChatView init with memento..");

		// Restore message history from memento
		if (memento != null) {
			for (int i = 0; i < MAX_HISTORY_SIZE; i++) {
				String message = memento.getString("messageHistory_" + i);
				if (message != null && !message.isEmpty()) {
					messageHistory.add(message);
				} else {
					break; // No more history items
				}
			}
			logger.debug("Restored {} message history items", messageHistory.size());

			// Restore chat session history from memento
			for (int i = 0; i < MAX_SESSION_HISTORY_SIZE; i++) {
				String sessionId = memento.getString("sessionId_" + i);
				String sessionTitle = memento.getString("sessionTitle_" + i);
				String sessionTimestamp = memento.getString("sessionTimestamp_" + i);

				if (sessionId != null && sessionTitle != null && sessionTimestamp != null) {
					try {
						chatSessions.add(new ChatSession(sessionId, sessionTitle, Long.parseLong(sessionTimestamp)));
					} catch (NumberFormatException e) {
						logger.warn("Failed to parse session timestamp: {}", sessionTimestamp);
					}
				} else {
					break; // No more session items
				}
			}
			logger.debug("Restored {} chat session items", chatSessions.size());
		}

		// Initialize test sessions if empty
		if (chatSessions.isEmpty()) {
			initializeTestChatSessions();
		}
	}

	@Override
	public void saveState(IMemento memento) {
		super.saveState(memento);
		logger.debug("ChatView saveState to memento..");

		// Save message history to memento
		for (int i = 0; i < messageHistory.size() && i < MAX_HISTORY_SIZE; i++) {
			memento.putString("messageHistory_" + i, messageHistory.get(i));
		}
		logger.debug("Saved {} message history items", messageHistory.size());

		// Save chat session history to memento
		for (int i = 0; i < chatSessions.size() && i < MAX_SESSION_HISTORY_SIZE; i++) {
			ChatSession session = chatSessions.get(i);
			memento.putString("sessionId_" + i, session.getId());
			memento.putString("sessionTitle_" + i, session.getTitle());
			memento.putString("sessionTimestamp_" + i, String.valueOf(session.getTimestamp()));
		}
		logger.debug("Saved {} chat session items", chatSessions.size());
	}

	@Override
	public void createPartControl(Composite parent) {
		logger.debug("ChatView createPartControl..");
		
		// Initialize service managers
		//this.chatServiceManager = DavisCodeUI.getPlugin().getChatServiceManager();
		this.websocketManager = DavisCodeUI.getPlugin().getWebsocketManager();
		this.resourceSelectionManager = DavisCodeUI.getPlugin().getResourceSelectionManager();

		// Create SashForm for browser and controls
		this.sashForm = new SashForm(parent, SWT.VERTICAL);
		this.sashForm.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		this.sashForm.setSashWidth(0); // Hide sash border

		// Create browser container
		Composite browserContainer = new Composite(this.sashForm, SWT.NONE);
		browserContainer.setLayout(new FillLayout());

		// Create browser with engine selection
		this.browser = createBrowser(browserContainer);

		// Disable right-click context menu and keyboard shortcuts
		setupBrowserRestrictions();
		setupBrowserInitJob();

		// Initialize browser content and functions
		initializeBrowser();
		initializeBrowserFunctions();

		// Create controls container
		Composite controlsContainer = new Composite(this.sashForm, SWT.NONE);
		controlsContainer.setBackground(new org.eclipse.swt.graphics.Color(Display.getDefault(), 45, 51, 59));
		GridLayout controlsLayout = new GridLayout(1, false);
		controlsLayout.marginWidth = 5;
		controlsLayout.marginHeight = 5;
		controlsContainer.setLayout(controlsLayout);

		// Create input area
		createInputArea(controlsContainer);

		// Set weights: 87% browser, 13% controls
		this.sashForm.setWeights(new int[] { 87, 13 });

		// Always show welcome message on initialization
		showWelcomeMessage();

		// Setup services if available
		if (this.websocketManager != null) {
			this.websocketManager.addListener(this);
			this.websocketManager.connect();
		}

		// Setup resource repository listener
		ChatTargetResourceRepository.getInstance().addListener(this);

		// Setup resource selection listener
		// ResourceSelectionManager는 StartUp.earlyStartup()에서 이미 시작됨
		if (this.resourceSelectionManager != null) {
			this.resourceSelectionManager.addListener(this);
		}


		// 기존 selection listener 로직은 ResourceSelectionManager가 담당

		// Note: We don't immediately handle auth status here to avoid overriding welcome message
		// Auth status changes will be handled through listener callbacks

		// Initialize test chat sessions if empty (in case init() is not called)
		if (chatSessions.isEmpty()) {
			initializeTestChatSessions();
		}
	}

	/*
	private void handleAuthStatus(AuthStatus status) {
		logger.debug("ChatView handleAuthStatus: " + status);

		switch (status) {
			case LOADING -> {
				// Keep welcome message during loading, don't show "로딩 중..."
				logger.debug("Loading status - keeping welcome message");
			}
			case NOT_SIGNED_IN -> showWelcomeMessage();
			case OK -> showChatInterface();
		}
	}
	*/

	private void setupPartListener() {
		try {
			IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();

			// Create part listener to track active editor changes
			partListener = new IPartListener() {
				@Override
				public void partActivated(IWorkbenchPart part) {
					updateLastSelectedFileFromEditor(part);
				}

				@Override
				public void partOpened(IWorkbenchPart part) {
					updateLastSelectedFileFromEditor(part);
				}

				@Override
				public void partBroughtToTop(IWorkbenchPart part) {
					updateLastSelectedFileFromEditor(part);
				}

				@Override
				public void partClosed(IWorkbenchPart part) {
					// If the closed part was the current lastSelectedFile, clear it
					/*
					if (part instanceof ITextEditor && lastSelectedFile != null) {
						ITextEditor textEditor = (ITextEditor) part;
						if (textEditor.getEditorInput() instanceof FileEditorInput) {
							FileEditorInput fileInput = (FileEditorInput) textEditor.getEditorInput();
							if (lastSelectedFile.equals(fileInput.getFile())) {
								lastSelectedFile = null;
								logger.debug("Cleared lastSelectedFile as editor was closed");
							}
						}
					}
					*/
				}

				@Override
				public void partDeactivated(IWorkbenchPart part) {
					// No action needed
				}
			};

			// Register the listener
			page.addPartListener(partListener);

			// Initialize with current active editor if available
			IWorkbenchPart activePart = page.getActivePart();
			if (activePart != null) {
				updateLastSelectedFileFromEditor(activePart);
			}

		} catch (Exception e) {
			logger.error("Failed to setup part listener", e);
		}
	}

	/**
	 * Create browser with optimal engine selection
	 * - Development mode: Always use IE11 (for consistency)
	 * - Production mode: Try Edge (Chromium) first, fallback to IE11
	 */
	private Browser createBrowser(Composite parent) {
		// Development mode: Force IE11 for consistency
		if (DevelopmentMode.getInstance().isInDevelopmentMode()) {
			logger.info("Development mode: Using IE11 browser engine (SWT.NONE)");
			return new Browser(parent, SWT.NONE);
		}

		// Production mode: Try Edge (Chromium) first
		try {
			Browser browser = new Browser(parent, SWT.EDGE);
			logger.info("Production mode: Using Chromium Edge browser engine (SWT.EDGE)");
			return browser;
		} catch (org.eclipse.swt.SWTError e) {
			logger.warn("Edge engine not available ({}), falling back to IE11", e.getMessage());
			return new Browser(parent, SWT.NONE);
		}
	}

	/**
	 * Setup browser restrictions to disable right-click and keyboard shortcuts
	 */
	private void setupBrowserRestrictions() {
		// Method 1: Add key listener to catch keyboard shortcuts
		browser.addKeyListener(new org.eclipse.swt.events.KeyListener() {
			@Override
			public void keyPressed(org.eclipse.swt.events.KeyEvent e) {
				// Block F5 (refresh), Ctrl+R (refresh), Ctrl+Shift+I (dev tools), etc.
				if (e.keyCode == SWT.F5 ||
					(e.stateMask == SWT.CTRL && e.keyCode == 'r') ||
					(e.stateMask == SWT.CTRL && e.keyCode == 'R') ||
					(e.stateMask == (SWT.CTRL | SWT.SHIFT) && e.keyCode == 'i') ||
					(e.stateMask == (SWT.CTRL | SWT.SHIFT) && e.keyCode == 'I') ||
					(e.stateMask == SWT.CTRL && e.keyCode == 'u') ||
					(e.stateMask == SWT.CTRL && e.keyCode == 'U') ||
					e.keyCode == SWT.F12) {

					logger.debug("Blocked keyboard shortcut: {} + {}", e.stateMask, e.keyCode);
					e.doit = false; // Cancel the event
				}
			}

			@Override
			public void keyReleased(org.eclipse.swt.events.KeyEvent e) {
				// Not needed for blocking
			}
		});

		// Method 2: Disable right-click through JavaScript (mouse listener doesn't support doit field)
		// Right-click blocking will be handled by JavaScript injection in Method 3

		// Method 3: Inject JavaScript to disable context menu and shortcuts
		browser.addProgressListener(new org.eclipse.swt.browser.ProgressAdapter() {
			@Override
			public void completed(org.eclipse.swt.browser.ProgressEvent event) {
				// Inject JavaScript to disable browser context menu and shortcuts

				try {
					browser.execute("if (typeof disableBrowserRestrictions === 'function') { disableBrowserRestrictions(); }");
					logger.debug("Browser restrictions JavaScript injected successfully");
					
				} catch (Exception ex) {
					logger.warn("Failed to inject browser restrictions JavaScript", ex);
				}
			}
		});

		logger.info("Browser restrictions setup completed - disabled right-click and keyboard shortcuts");
	}
	
	
	/**
	 * Setup browser init job
	 */
	private void setupBrowserInitJob() {
		
		browser.addProgressListener(new org.eclipse.swt.browser.ProgressAdapter() {
			@Override
			public void completed(org.eclipse.swt.browser.ProgressEvent event) {
				try {
					initViewAfterBrowserLoaded();
				} catch (Exception ex) {
					logger.warn("Failed to register browser init job.", ex);
				}
			}
		});

		logger.info("Browser init job registered.");
	}

	private void updateLastSelectedFileFromEditor(IWorkbenchPart part) {
		/*
		if (part instanceof ITextEditor) {
			ITextEditor textEditor = (ITextEditor) part;
			if (textEditor.getEditorInput() instanceof FileEditorInput) {
				FileEditorInput fileInput = (FileEditorInput) textEditor.getEditorInput();
				IFile file = fileInput.getFile();

				// Note: lastSelectedFile is now managed by ResourceSelectionManager
				// This method tracks active editor changes for ChatView-specific functionality
				logger.debug("Active editor changed to: " + file.getName());
			}
		}
		*/
	}

	/*
	private void updateSelectedResourceDisplay() {
		if (browser != null && !browser.isDisposed()) {
			SwtUtils.invokeOnDisplayThreadAsync(() -> {
				// Double-check browser is still valid before executing
				if (browser != null && !browser.isDisposed()) {
					if (currentSelectedResource != null) {
						String resourceName = currentSelectedResource.getName();
						String resourcePath = currentSelectedResource.getFullPath().toString();
						String jsCall = String.format("updateSelectedResource('%s', '%s');",
							resourceName.replace("'", "\\'"), resourcePath.replace("'", "\\'"));
						browser.execute(jsCall);
					} else {
						browser.execute("clearSelectedResource();");
					}
				}
			}, browser);
		}
	}
	*/
	
	private void initializeBrowser() {
		String htmlTemplate = getHtmlTemplate();
		this.browser.setText(htmlTemplate);
	}

	/**
	 * HTML 템플릿 가져오기
	 * - ChatViewHtmlLoader가 개발/운영 모드 판단 및 캐싱 처리
	 */
	private String getHtmlTemplate() {
		return ChatViewHtmlLoader.getHtmlTemplate();
	}

	private void initializeBrowserFunctions() {
		new CopyCodeFunction(this.browser, "davisCopyCode");
		new InsertCodeFunction(this.browser, "davisInsertCode");
		new DiffCodeFunction(this.browser, "davisDiffCode");
		new DiffCodeAutoSaveFunction(this.browser, "davisDiffCodeAutoSave");
		new ClearChatFunction(this.browser, "davisClearChat");
		new ClearChatKeepSessionFunction(this.browser, "davisClearChatKeepSession");
		new SendMessageFunction(this.browser, "davisSendMessage");
		new OpenSettingsFunction(this.browser, "davisOpenSettings");
		new AddResourceByPathFunction(this.browser, "addResourceByPath");
		new OpenFileInEditorFunction(this.browser, "openFileInEditor");
		new ShowNewFileWizardFunction(this.browser, "showNewFileWizard");
		new RetryConnectionFunction(this.browser, "davisRetryConnection");
		new OpenResourceManagementFunction(this.browser, "davisOpenResourceManagement");
		new GetResourceListFunction(this.browser, "getResourceList");
		new RemoveResourceFunction(this.browser, "removeResource");
		new ClearAllResourceListFunction(this.browser, "clearAllResourceList");
		new ConsoleLogFunction(this.browser, "eclipseConsoleLog");
		new CancelStreamFunction(this.browser, "davisCancelStream");
		new GetChatHistoryFunction(this.browser, "getChatHistory");
		new LoadChatSessionFunction(this.browser, "loadChatSession");
	}

	private void createInputArea(Composite parent) {
		// Create input container
		Composite inputContainer = new Composite(parent, SWT.NONE);
		inputContainer.setBackground(new org.eclipse.swt.graphics.Color(Display.getDefault(), 45, 51, 59));
		GridLayout inputLayout = new GridLayout(2, false);
		inputLayout.marginWidth = 0;
		inputLayout.marginHeight = 0;
		inputLayout.horizontalSpacing = 5;
		inputContainer.setLayout(inputLayout);
		inputContainer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		// Create input text area
		this.inputArea = new Text(inputContainer, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
		this.inputArea.setMessage("메시지를 입력하세요...");
		this.inputArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		// Add message history context menu
		createMessageHistoryMenu(this.inputArea);

		// Add key listener for Enter to send
		this.inputArea.addTraverseListener(new TraverseListener() {
			@Override
			public void keyTraversed(TraverseEvent e) {
				if (e.detail == SWT.TRAVERSE_RETURN && (e.stateMask & SWT.MODIFIER_MASK) == 0) {
					String text = inputArea.getText().trim();
					if (!text.isEmpty() && isInputEnabled) {
						handleSendMessage(text);
					}
				}
			}
		});

		// Send button is now in the status area (HTML), no longer needed here
	}

	/**
	 * Create message history context menu for input area
	 */
	private void createMessageHistoryMenu(Text inputText) {
		Menu contextMenu = new Menu(inputText);
		inputText.setMenu(contextMenu);

		// Add menu items when the menu is about to show
		contextMenu.addMenuListener(new org.eclipse.swt.events.MenuListener() {
			@Override
			public void menuShown(org.eclipse.swt.events.MenuEvent e) {
				// Clear existing items
				for (MenuItem item : contextMenu.getItems()) {
					item.dispose();
				}

				// Add message history items
				if (messageHistory.isEmpty()) {
					MenuItem noHistoryItem = new MenuItem(contextMenu, SWT.NONE);
					noHistoryItem.setText("히스토리 없음");
					noHistoryItem.setEnabled(false);
				} else {
					// Add header
					MenuItem headerItem = new MenuItem(contextMenu, SWT.NONE);
					headerItem.setText("최근 메시지");
					headerItem.setEnabled(false);

					new MenuItem(contextMenu, SWT.SEPARATOR);

					// Add history items
					for (String message : messageHistory) {
						MenuItem historyItem = new MenuItem(contextMenu, SWT.NONE);
						String displayText = message.length() > 50 ?
							message.substring(0, 47) + "..." : message;
						historyItem.setText(displayText);
						historyItem.setToolTipText(message);

						historyItem.addSelectionListener(new org.eclipse.swt.events.SelectionAdapter() {
							@Override
							public void widgetSelected(org.eclipse.swt.events.SelectionEvent e) {
								// Set the message in input area
								inputText.setText(message);
								inputText.setFocus();
								inputText.setSelection(message.length());
							}
						});
					}
				}
			}

			@Override
			public void menuHidden(org.eclipse.swt.events.MenuEvent e) {
				// No action needed
			}
		});
	}

	/*
	private void showLoadingMessage() {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			this.browser.execute("showStatus('로딩 중...');");
		}, this.browser);
	}
	*/
	
	private void showWelcomeMessage() {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			this.browser.execute("showWelcomeMessage();");
		}, this.browser);
	}
	
	
	private void hideWelcomeMessage() {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			this.browser.execute("hideWelcomeMessage();");
		}, this.browser);
	}

	/*
	private void showChatInterface() {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			this.browser.execute("showChatInterface();");
		}, this.browser);
	}
	*/

	// Removed: createHtmlTemplate(), loadResourceFile(), getCssContent(), getJsContent()
	// These methods are now handled by ChatViewHtmlLoader

	private void handleSendMessage(String message) {
		if (this.websocketManager != null) {
			// Add message to history
			addToMessageHistory(message);

			String turnId = UUID.randomUUID().toString();
			this.turnId = turnId;
			this.isProcessingMessage = true;  // 메시지 처리 시작

			// Clear input
			SwtUtils.invokeOnDisplayThreadAsync(() -> {
				this.inputArea.setText("");
				this.setInputEnabled(false);
			}, this.inputArea);

			// Add user message to chat
			appendUserMessage(turnId, message);

			// Send to websocket with current resource context and store reqId mapping
			IResource currentResource = this.resourceSelectionManager != null ?
				this.resourceSelectionManager.getCurrentSelectedResource() : null;
			String reqId = this.websocketManager.sendChatMessageWithCurrentResource(message, currentResource);
			if (reqId != null) {
				requestToTurnMapping.put(reqId, turnId);
			}
		}
	}

	/**
	 * Add message to history (keep only recent 5 messages)
	 */
	private void addToMessageHistory(String message) {
		if (message == null || message.trim().isEmpty()) {
			return;
		}

		// Remove if already exists to avoid duplicates
		messageHistory.remove(message);

		// Add to the beginning
		messageHistory.add(0, message);

		// Keep only the most recent MAX_HISTORY_SIZE messages
		if (messageHistory.size() > MAX_HISTORY_SIZE) {
			messageHistory.remove(messageHistory.size() - 1);
		}
	}

	/**
	 * Get message history for JavaScript
	 */
	private String getMessageHistoryAsJson() {
		StringBuilder json = new StringBuilder("[");
		for (int i = 0; i < messageHistory.size(); i++) {
			if (i > 0) {
				json.append(",");
			}
			json.append("\"").append(escapeForJavaScript(messageHistory.get(i))).append("\"");
		}
		json.append("]");
		return json.toString();
	}

	private void appendUserMessage(String messageId, String message) {
		// Parse markdown for user message (usually simple text, but might have inline code)
		FlexmarkParser parser = new FlexmarkParser();
		String htmlContent = parser.parseToHtml(message);

		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			// Hide welcome message when user sends first message
			this.browser.execute("hideWelcomeMessage();");
			this.browser.execute("appendMessage('" + messageId + "', 'user');");
			this.browser.execute("updateMessageContent('" + messageId + "', '" + escapeForJavaScript(htmlContent) + "');");
		}, this.browser);
	}

	private void appendAiMessage(String messageId, String message) {
		// Parse markdown for AI message (can contain code blocks, formatting, etc.)
		FlexmarkParser parser = new FlexmarkParser();
		String htmlContent = parser.parseToHtml(message);

		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			this.browser.execute("appendMessage('" + messageId + "', 'assistant');");
			this.browser.execute("updateMessageContent('" + messageId + "', '" + escapeForJavaScript(htmlContent) + "');");
		}, this.browser);
	}

	private String escapeForJavaScript(String text) {
		return text.replace("\\", "\\\\")
				   .replace("'", "\\'")
				   .replace("\"", "\\\"")
				   .replace("\n", "\\n")
				   .replace("\r", "\\r")
				   .replace("\t", "\\t");
	}

	/**
	 * Convert object to JSON string using Jackson ObjectMapper
	 */
	private String objectToJsonString(Object obj) {
		if (obj == null) {
			return null;
		}
		try {
			com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
			return mapper.writeValueAsString(obj);
		} catch (Exception e) {
			logger.warn("Failed to convert object to JSON string: {}", e.getMessage());
			return obj.toString();
		}
	}

	private void setInputEnabled(boolean enabled) {
		this.isInputEnabled = enabled;

		// Enable/disable SWT input area
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.inputArea != null && !this.inputArea.isDisposed()) {
				this.inputArea.setEnabled(enabled);
			}
		}, this.inputArea);

		// Enable/disable HTML send button separately
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("setSendButtonEnabled(" + enabled + ");");
				logger.debug("Send button enabled: " + enabled);
			}
		}, this.browser);
	}

	@Override
	public void dispose() {
		logger.debug("ChatView dispose..");

		/*
		if (this.chatServiceManager != null) {
			this.chatServiceManager.getAuthService().removeListener(this);
		}
		*/
		if (this.websocketManager != null) {
			this.websocketManager.removeListener(this);
			// Close websocket connection if connected
			if (this.websocketManager.isConnected()) {
				logger.debug("Closing websocket connection on view dispose");
				this.websocketManager.disconnect();
			}
		}

		// Remove resource repository listener
		ChatTargetResourceRepository.getInstance().removeListener(this);

		// Remove resource selection listener
		if (this.resourceSelectionManager != null) {
			this.resourceSelectionManager.removeListener(this);
		}

		// Remove part listener
		if (partListener != null) {
			try {
				IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
				page.removePartListener(partListener);
				partListener = null;
			} catch (Exception e) {
				logger.error("Failed to remove part listener", e);
			}
		}

		super.dispose();
	}

	@Override
	public void setFocus() {
		if (this.inputArea != null && !this.inputArea.isDisposed()) {
			this.inputArea.setFocus();
		}
	}

	/*
	@Override
	public void onAuthStatus(AuthStatus status) {
		handleAuthStatus(status);
	}
	*/
	
	/*
	@Override
	public void onMessageSend(String turnId, String message) {
		// This interface method is not used in browser-based implementation
		// Message sending is handled directly through handleSendMessage
	}

	@Override
	public void onMessageCancel() {
		setInputEnabled(true);
	}
	 */
	
	/*************************************************************************************
	 * 
	 * Chat Event - WebSocket
	 * 
	 ************************************************************************************/
	
	private void initCommAfterConnected() {
		
		/***************************************************
		 * 초기 전송 정보 (NEW SPEC)
		 ***************************************************/

		// Workspace sync
		String workspaceSyncReqId = this.websocketManager.sendWorkspaceSync();
		logger.info("Sent workspace sync with reqId: {}", workspaceSyncReqId);

		
	}
	
	
	private void viewConnectionStatus() {
		viewConnectionStatus(0); // 재시도 카운트 0부터 시작
	}

	private void viewConnectionStatus(int retryCount) {
		if (this.websocketManager != null) {
			boolean isConnected = this.websocketManager.isConnected();
			logger.debug("Connection status check (attempt {}): {}", retryCount + 1, isConnected);

			// Only update UI if not connected (to handle connection failure)
			// If already connected, skip to avoid duplicate initialization
			if (!isConnected) {
				if (retryCount < 5) {
					// 아직 재시도 횟수가 남아있으면 2초 후 다시 체크
					logger.info("Connection not established (attempt {}), will retry in 2 seconds...", retryCount + 1);

					// 연결 확인 중 메시지 표시
					String message = String.format("Agent 연결 확인 중... (%d/5)", retryCount + 1);
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						this.browser.execute(String.format("showConnectionCheckingMessage('%s');", message));
					}, this.browser);

					Display.getDefault().timerExec(2000, () -> {
						viewConnectionStatus(retryCount + 1);
					});
				} else {
					// 5번 시도 후에도 연결되지 않으면 실패 상태 표시
					logger.info("Connection not established after 5 attempts, showing failure state");

					// Update UI to reflect failed connection status
					onConnectionStatusChanged(false);

					// Show connection failed overlay
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						this.browser.execute("showConnectionFailedOverlay('Agent에 연결할 수 없습니다. Agent 상태를 확인해주세요.');");
					}, this.browser);
				}
			} else {
				logger.info("Connection established successfully on attempt {}", retryCount + 1);

				// 연결 성공 시 상태 업데이트
				onConnectionStatusChanged(true);

				// 연결 성공 시 확인 중 메시지 숨기기
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					this.browser.execute("hideConnectionCheckingMessage();");
				}, this.browser);
			}
		}
	}
	
	private void initViewAfterBrowserLoaded() {

		viewConnectionStatus();

		/***************************************************
		 * 자동 전달 메시지 테스트 (NEW SPEC)
		 ***************************************************/

		if(DevelopmentMode.getInstance().isInDevelopmentMode()) {
			testView();
		}

	}
	
	@Override
	public void onMessageReceived(ChatResponse chatResponse) {
		switch (chatResponse.getType()) {
			case ChatResponse.Type.STREAM_START:
				// Reset thinking state and hide thinking status
				isThinking = false;
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					this.browser.execute("hideThinkingStatus();");
				}, this.browser);

				// Start new AI message and reset message buffer
				String streamReplyTo = chatResponse.getReplyTo();
				if (streamReplyTo != null) {
					this.currentAiMessage.setLength(0); // Clear previous message
					appendAiMessage(streamReplyTo + "_ai", "");
					this.streamStartTime = System.currentTimeMillis(); // 스트리밍 시작 시간 기록
					this.lastUpdateTime = 0; // Reset update time for immediate first update

					// Store current streamId and replyTo for cancellation
					this.currentStreamId = chatResponse.getStreamId();
					this.turnId = streamReplyTo; // Store replyTo as turnId for compatibility

					// Schedule cancel button to appear after 20 seconds
					scheduleCancelButton();
				}
				break;

			case ChatResponse.Type.CHAT_MESSAGE:
				// Append new chunk to AI message with optimized processing
				if (this.turnId != null && chatResponse.getMessage() != null) {
					String newChunk = chatResponse.getMessage();

					// message가 <think>, <thinking>인 경우는 message처리를 수행하지 않고, "생각중..." 상태를 보여줌.
					// message가 </think>, </thinking>인 경우는 message처리를 수행하지 않고, "생각중..." 상태를 제거함.

					// Handle thinking tags - check for start/end tags
					if (newChunk.contains("<think>") || newChunk.contains("<thinking>")) {
						// Start thinking mode
						isThinking = true;
						SwtUtils.invokeOnDisplayThreadAsync(() -> {
							this.browser.execute("showThinkingStatus();");
						}, this.browser);
						return; // Skip processing this chunk
					}

					if (newChunk.contains("</think>") || newChunk.contains("</thinking>")) {
						// End thinking mode
						isThinking = false;
						SwtUtils.invokeOnDisplayThreadAsync(() -> {
							this.browser.execute("hideThinkingStatus();");
						}, this.browser);
						return; // Skip processing this chunk
					}

					// If we're in thinking mode, skip all message processing
					if (isThinking) {
						//logger.debug("Skipping message during thinking mode: {}", newChunk);
						return;
					}

					this.currentAiMessage.append(newChunk);

					// Optimized: Update immediately for first few chunks, then throttle
					long currentTime = System.currentTimeMillis();
					long timeSinceLastUpdate = currentTime - lastUpdateTime;

					// Update if:
					// 1. First update (lastUpdateTime == 0)
					// 2. Less than 3 updates in first second (for smooth start)
					// 3. 100ms has passed since last update
					// 4. Significant content changes (code blocks, paragraphs, long chunks)
					boolean shouldUpdate = lastUpdateTime == 0 ||
						(this.currentAiMessage.length() < 100 && timeSinceLastUpdate > 50) ||
						timeSinceLastUpdate > 100 ||
						newChunk.contains("```") || newChunk.contains("\n\n") || newChunk.length() > 50;

					if (shouldUpdate) {
						SwtUtils.invokeOnDisplayThreadAsync(() -> {
							String fullMessage = this.currentAiMessage.toString();
							// Parse markdown for the accumulated message with streaming support
							FlexmarkParser parser = new FlexmarkParser();
							String htmlContent = parser.parseStreamingToHtml(fullMessage);
							this.browser.execute("updateMessageContent('" + this.turnId + "_ai', '" + escapeForJavaScript(htmlContent) + "');");
						}, this.browser);

						lastUpdateTime = currentTime;
					}
				}
				break;

			case ChatResponse.Type.STREAM_END:
				// Reset thinking state and hide thinking status
				isThinking = false;
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					this.browser.execute("hideThinkingStatus();");
				}, this.browser);

				// Cancel timer, clear streamId and hide cancel button
				cancelButtonTimerCancel();
				this.currentStreamId = null;
				hideCancelButton();

				// Re-enable input and finalize message
				setInputEnabled(true);
				this.isProcessingMessage = false;  // 메시지 처리 완료

				// Final render to ensure code blocks are properly formatted
				if (this.turnId != null && this.currentAiMessage.length() > 0) {
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						String finalMessage = this.currentAiMessage.toString();
						// Final markdown parsing for complete message
						FlexmarkParser parser = new FlexmarkParser();
						String htmlContent = parser.parseToHtml(finalMessage);
						this.browser.execute("updateMessageContent('" + this.turnId + "_ai', '" + escapeForJavaScript(htmlContent) + "');");
					}, this.browser);
				}

				// Reset update time tracking
				lastUpdateTime = 0;
				break;

			case ChatResponse.Type.ERROR:
				// Reset thinking state and hide thinking status
				isThinking = false;
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					this.browser.execute("hideThinkingStatus();");
				}, this.browser);

				// Re-enable input and finalize message
				setInputEnabled(true);
				this.isProcessingMessage = false;  // 메시지 처리 완료

				// Show error notification
				String errorMessage = chatResponse.getMessage() != null ? chatResponse.getMessage() : "메시지 처리 중 오류가 발생했습니다";
				String additionalErrorMessage = chatResponse.getAdditionalErrorMessage();

				if (additionalErrorMessage != null && !additionalErrorMessage.trim().isEmpty()) {
					// Create error notification with additional details as accordion
					NotifyMessage.Builder notifyBuilder = NotifyMessage.builder()
						.type(NotifyMessage.Type.ERROR)
						.title("오류 발생")
						.message(errorMessage)
						.addAction("상세 보기", "toggle_details");

					NotifyMessage notifyMessage = notifyBuilder.build();

					// Add additional error message as a hidden section
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						String notifyJson = notifyMessage.toJson();
						String additionalJson = escapeForJavaScript(additionalErrorMessage);
						String escapedNotifyJson = escapeForJavaScript(notifyJson);
						String jsCall = "appendNotifyMessageWithDetails('" + escapedNotifyJson + "', '" + additionalJson + "');";

						//System.out.println("DEBUG: JavaScript call (with details): " + jsCall);
						//System.out.println("DEBUG: Original notifyJson: " + notifyJson);
						//System.out.println("DEBUG: additionalErrorMessage: " + additionalErrorMessage);

						this.browser.execute(jsCall);
					}, this.browser);
				} else {
					// Simple error notification without additional details
					appendNotifyMessage(NotifyMessage.Type.ERROR, "오류 발생", errorMessage);
				}

				// Reset update time tracking
				lastUpdateTime = 0;
				break;

			case ChatResponse.Type.TOOL_CALL:
				// In new protocol, tool messages are embedded within stream_chunk
				// They should be displayed as sub-bubbles within the main message
				String toolName = chatResponse.getToolName() != null ? chatResponse.getToolName() : "Unknown Tool";
				String status = chatResponse.getStatus() != null ? chatResponse.getStatus() : "running";
				String query = chatResponse.getQuery() != null ? chatResponse.getQuery() : "";
				String toolCallId = chatResponse.getToolCallId() != null ? chatResponse.getToolCallId() : "";
				String replyTo = chatResponse.getReplyTo();

				// Generate temporary ID if toolCallId is empty (until server fix)
				if (toolCallId.isEmpty()) {
					logger.warn("⚠️ Received tool_call with empty toolCallId for tool: {}", toolName);
					// Use temporary ID until server provides proper toolCallId
					toolCallId = "temp_" + System.currentTimeMillis() + "_" + toolName.hashCode();
					logger.debug("📝 Using temporary toolCallId: {}", toolCallId);
				}

				logger.debug("🔧 Processing TOOL_CALL: toolName={}, status={}, toolCallId={}, replyTo={}",
					toolName, status, toolCallId, replyTo);

				// Determine which message this tool belongs to based on replyTo
				String targetTurnId = null;
				if (replyTo != null) {
					targetTurnId = replyTo;
					logger.debug("📍 Using replyTo as targetTurnId: {}", targetTurnId);
				}
				// Fallback to current turnId if replyTo mapping not found
				if (targetTurnId == null) {
					targetTurnId = this.turnId;
					logger.debug("📍 Using fallback turnId: {}", targetTurnId);
				}

				if ("start".equalsIgnoreCase(status)) {
					// Insert placeholder marker in current message for tool position
					// This will be converted to HTML comment after markdown parsing
					// Add newlines to ensure marker is on its own line for proper markdown parsing
					String marker = "\n\nXMARKERXTOOL:" + toolCallId + "XENDX\n\n";
					if (this.currentAiMessage != null) {
						this.currentAiMessage.append(marker);
						logger.debug("📌 Inserted tool placeholder: {}", marker);
					}

					// Use the generated or existing toolCallId
					String displayToolId = toolCallId;

					// Add tool start as inline element in the target message
					final String finalTargetTurnId = targetTurnId;
					final String finalToolCallId = toolCallId;
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						String toolStartScript = String.format(
							"addInlineToolStart('%s', '%s', '%s', '%s');",
							finalTargetTurnId + "_ai",
							escapeForJavaScript(finalToolCallId),
							escapeForJavaScript(toolName),
							escapeForJavaScript(query)
						);
						logger.debug("🔧 Executing tool start script: {}", toolStartScript);
						this.browser.execute(toolStartScript);
					}, this.browser);

					// Store the tool call ID for later updates, including replyTo context
					String trackingKey = (replyTo != null ? replyTo + ":" : "") + toolCallId;
					toolMessageIds.put(trackingKey, displayToolId + ":" + targetTurnId);

					// Commented out auto-complete logic until server sends proper toolCallId
					// TODO: Re-enable this after server fix
					/*
					if (toolCallId.isEmpty()) {
						final String finalDisplayToolId = displayToolId;
						final String finalTrackingKey = trackingKey;
						new Thread(() -> {
							try {
								Thread.sleep(5000); // Wait 5 seconds
								if (toolMessageIds.containsKey(finalTrackingKey)) {
									// Tool still not completed, auto-complete it
									SwtUtils.invokeOnDisplayThreadAsync(() -> {
										String autoCompleteScript = String.format(
											"updateInlineToolResult('%s', '%s', '%s', %b);",
											finalTargetTurnId + "_ai",
											escapeForJavaScript(finalDisplayToolId),
											escapeForJavaScript("작업 완료"),
											true
										);
										this.browser.execute(autoCompleteScript);
									}, this.browser);
									toolMessageIds.remove(finalTrackingKey);
								}
							} catch (InterruptedException e) {
								Thread.currentThread().interrupt();
							}
						}).start();
					}
					*/

				} else if ("end".equalsIgnoreCase(status)) {
					// Update tool with result
					Object resultContent = chatResponse.getResult() != null ? chatResponse.getResult() :
						(chatResponse.getMessage() != null ? chatResponse.getMessage() : "");

					String resultString = null;
					if(resultContent instanceof String) {
						resultString = (String)resultContent;
					} else {
						resultString = String.valueOf(resultContent);
					}

					// Determine if tool was successful
					boolean isSuccess = true;
					if (chatResponse.getSuccess() != null) {
						isSuccess = Boolean.TRUE.equals(chatResponse.getSuccess());
					}
					if (chatResponse.getError() != null) {
						isSuccess = false;
						if (resultString == null || resultString.isEmpty()) {
							resultString = String.valueOf(chatResponse.getError());
						}
					}

					// Find the display tool ID using tracking key with replyTo context
					String trackingKey = (replyTo != null ? replyTo + ":" : "") + toolCallId;
					String storedValue = toolMessageIds.get(trackingKey);

					logger.debug("🔍 Looking up tool result: trackingKey={}, storedValue={}, toolMessageIds={}",
						trackingKey, storedValue, toolMessageIds);

					if (storedValue != null) {
						String[] parts = storedValue.split(":");
						String displayToolId = parts[0];
						String storedTurnId = parts.length > 1 ? parts[1] : targetTurnId;

						final String finalResult = resultString;
						final boolean finalSuccess = isSuccess;

						SwtUtils.invokeOnDisplayThreadAsync(() -> {
							String toolEndScript = String.format(
								"updateInlineToolResult('%s', '%s', '%s', %b);",
								storedTurnId + "_ai",
								escapeForJavaScript(displayToolId),
								escapeForJavaScript(finalResult),
								finalSuccess
							);
							logger.debug("🔄 Executing tool end script: {}", toolEndScript);
							this.browser.execute(toolEndScript);
						}, this.browser);

						// Remove from tracking map
						toolMessageIds.remove(trackingKey);
					} else {
						logger.warn("⚠️ Tool result received but no matching tool call found: toolCallId={}, replyTo={}",
							toolCallId, replyTo);

						// Try to find by toolCallId only (without replyTo)
						boolean found = false;
						for (Map.Entry<String, String> entry : toolMessageIds.entrySet()) {
							if (entry.getKey().endsWith(":" + toolCallId) || entry.getKey().equals(toolCallId)) {
								logger.debug("🔎 Found tool by ID only: key={}, value={}", entry.getKey(), entry.getValue());

								String[] parts = entry.getValue().split(":");
								String displayToolId = parts[0];
								String storedTurnId = parts.length > 1 ? parts[1] : targetTurnId;

								final String finalResult = resultString;
								final boolean finalSuccess = isSuccess;

								SwtUtils.invokeOnDisplayThreadAsync(() -> {
									String toolEndScript = String.format(
										"updateInlineToolResult('%s', '%s', '%s', %b);",
										storedTurnId + "_ai",
										escapeForJavaScript(displayToolId),
										escapeForJavaScript(finalResult),
										finalSuccess
									);
									logger.debug("🔄 Executing tool end script (fallback): {}", toolEndScript);
									this.browser.execute(toolEndScript);
								}, this.browser);

								// Remove from tracking map
								toolMessageIds.remove(entry.getKey());
								found = true;
								break;
							}
						}

					}
				}
				break;

			case ChatResponse.Type.AGENT_TASK_START:
				// Handle agent_task_start message type
				String agentName = chatResponse.getAgentName() != null ? chatResponse.getAgentName() : "Agent";
				String taskStartMessage = chatResponse.getMessage() != null ? chatResponse.getMessage() : "작업을 시작합니다...";
				String taskId = chatResponse.getTaskId();
				String taskReplyTo = chatResponse.getReplyTo();
				String taskDescription = chatResponse.getTaskDescription();
				Object taskParams = chatResponse.getTaskParams();

				logger.debug("🤖 Processing AGENT_TASK_START: taskId={}, agentName={}, message={}, replyTo={}",
					taskId, agentName, taskStartMessage, taskReplyTo);

				if (taskId == null || taskId.isEmpty()) {
					logger.warn("⚠️ Received agent_task_start with empty taskId, generating UUID");
					taskId = UUID.randomUUID().toString();
				}

				// Determine target message
				String taskTargetTurnId = taskReplyTo != null ? taskReplyTo : this.turnId;

				// Insert placeholder marker in current message for agent task position
				// This will be converted to HTML comment after markdown parsing
				// Add newlines to ensure marker is on its own line for proper markdown parsing
				String taskMarker = "\n\nXMARKERXAGENT_TASK:" + taskId + "XENDX\n\n";
				if (this.currentAiMessage != null) {
					this.currentAiMessage.append(taskMarker);
					logger.debug("📌 Inserted agent task placeholder: {}", taskMarker);
				}

				// Convert taskParams to JSON string
				String taskParamsJson = taskParams != null ? objectToJsonString(taskParams) : null;

				// Add agent task start as inline element
				final String finalTaskTargetTurnId = taskTargetTurnId;
				final String finalTaskId = taskId;
				final String finalAgentName = agentName;
				final String finalTaskStartMessage = taskStartMessage;
				final String finalTaskDescription = taskDescription;
				final String finalTaskParamsJson = taskParamsJson;
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					String taskStartScript = String.format(
						"addInlineAgentTask('%s', '%s', '%s', '%s', '%s', %s);",
						finalTaskTargetTurnId + "_ai",
						escapeForJavaScript(finalTaskId),
						escapeForJavaScript(finalAgentName),
						escapeForJavaScript(finalTaskStartMessage),
						escapeForJavaScript(finalTaskDescription != null ? finalTaskDescription : ""),
						finalTaskParamsJson != null ? "'" + escapeForJavaScript(finalTaskParamsJson) + "'" : "null"
					);
					logger.debug("🤖 Executing agent task start script: {}", taskStartScript);
					this.browser.execute(taskStartScript);
				}, this.browser);
				break;

			case ChatResponse.Type.AGENT_TASK_END:
				// Handle agent_task_end message type
				String agentNameEnd = chatResponse.getAgentName() != null ? chatResponse.getAgentName() : "Agent";
				String taskEndMessage = chatResponse.getMessage() != null ? chatResponse.getMessage() : "작업이 완료되었습니다.";
				String taskIdEnd = chatResponse.getTaskId();
				String taskReplyToEnd = chatResponse.getReplyTo();
				Object taskResult = chatResponse.getTaskResult();
				Boolean taskSuccess = chatResponse.getTaskSuccess();
				String taskError = chatResponse.getTaskError();
				Double duration = chatResponse.getDuration();

				logger.debug("✅ Processing AGENT_TASK_END: taskId={}, agentName={}, message={}, replyTo={}, success={}",
					taskIdEnd, agentNameEnd, taskEndMessage, taskReplyToEnd, taskSuccess);

				if (taskIdEnd == null || taskIdEnd.isEmpty()) {
					logger.warn("⚠️ Received agent_task_end with empty taskId, skipping");
					break;
				}

				// Determine target message
				String taskEndTargetTurnId = taskReplyToEnd != null ? taskReplyToEnd : this.turnId;

				// Convert result to JSON string
				String taskResultJson = taskResult != null ? objectToJsonString(taskResult) : null;

				// Update agent task with completion message
				final String finalTaskEndTargetTurnId = taskEndTargetTurnId;
				final String finalTaskIdEnd = taskIdEnd;
				final String finalAgentNameEnd = agentNameEnd;
				final String finalTaskEndMessage = taskEndMessage;
				final String finalTaskResultJson = taskResultJson;
				final Boolean finalTaskSuccess = taskSuccess != null ? taskSuccess : true;
				final String finalTaskError = taskError;
				final Double finalDuration = duration;
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					String taskEndScript = String.format(
						"updateInlineAgentTask('%s', '%s', '%s', '%s', %s, %b, %s, %s);",
						finalTaskEndTargetTurnId + "_ai",
						escapeForJavaScript(finalTaskIdEnd),
						escapeForJavaScript(finalAgentNameEnd),
						escapeForJavaScript(finalTaskEndMessage),
						finalTaskResultJson != null ? "'" + escapeForJavaScript(finalTaskResultJson) + "'" : "null",
						finalTaskSuccess,
						finalTaskError != null ? "'" + escapeForJavaScript(finalTaskError) + "'" : "null",
						finalDuration != null ? finalDuration.toString() : "null"
					);
					logger.debug("✅ Executing agent task end script: {}", taskEndScript);
					this.browser.execute(taskEndScript);
				}, this.browser);
				break;

			case ChatResponse.Type.CODE_DIFF:
				// CODE_DIFF는 스트림 중간에 발생하므로 thinking 상태 유지
				// isThinking, isProcessingMessage 상태 변경 안 함

				// Get code diff data (new field names)
				String filePath = chatResponse.getFilePath();
				String modifiedCode = chatResponse.getModifiedCode();
				String originalCode = chatResponse.getOriginalCode();
				String diff = chatResponse.getDiff();
				String codeDiffReplyTo = chatResponse.getReplyTo();
				String codeDiffTargetTurnId = codeDiffReplyTo != null ? codeDiffReplyTo : currentStreamId;

				logger.debug("🔍 Processing CODE_DIFF: filePath={}, modifiedCodeLength={}, replyTo={}",
					filePath, modifiedCode != null ? modifiedCode.length() : 0, codeDiffReplyTo);

				// 자동으로 DIFF_VIEW 실행.
				if(AUTO_DIFF_AI_ASSISTED_CODE && filePath != null && modifiedCode != null) {
					FileInfo fileInfo = getFileInfoFromResourcePath(filePath);
					codeDiffExecute("editor", false, modifiedCode, fileInfo, true, filePath);
				}

				// Generate unique code diff ID
				String codeDiffId = UUID.randomUUID().toString();

				// Insert placeholder marker in current message for code diff position
				// This will be converted to HTML comment after markdown parsing
				// Add newlines to ensure marker is on its own line for proper markdown parsing
				String marker = "\n\nXMARKERXCODE_DIFF:" + codeDiffId + "XENDX\n\n";
				if (this.currentAiMessage != null) {
					this.currentAiMessage.append(marker);
					logger.debug("📌 Inserted code diff placeholder: {}", marker);
				}

				// Add inline code diff in the target message
				final String finalTargetTurnId = codeDiffTargetTurnId;
				final String finalCodeDiffId = codeDiffId;
				final String finalFilePath = filePath;
				final String finalModifiedCode = modifiedCode;
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					String codeDiffScript = String.format(
						"addInlineCodeDiff('%s', '%s', '%s', '%s');",
						finalTargetTurnId + "_ai",
						escapeForJavaScript(finalCodeDiffId),
						escapeForJavaScript(finalModifiedCode != null ? finalModifiedCode : ""),
						escapeForJavaScript(finalFilePath != null ? finalFilePath : "")
					);
					logger.debug("🔍 Executing code diff script: {}", codeDiffScript);
					this.browser.execute(codeDiffScript);
				}, this.browser);

				// Store the code diff ID for later reference
				String trackingKey = (codeDiffReplyTo != null ? codeDiffReplyTo + ":" : "") + codeDiffId;
				codeDiffMessageIds.put(trackingKey, finalCodeDiffId + ":" + codeDiffTargetTurnId);
				logger.debug("💾 Stored code diff tracking: {} -> {}", trackingKey, codeDiffMessageIds.get(trackingKey));

				break;
			
		}
	}

	/**
	 * Reset UI state when reconnection is successful
	 */
	private void resetUIStateForReconnection() {
		logger.debug("Resetting UI state for successful reconnection");

		// Reset message processing state
		this.isProcessingMessage = false;
		this.isThinking = false;

		// Clear current stream state
		this.currentStreamId = null;
		this.currentAiMessage.setLength(0);

		// Enable input
		setInputEnabled(true);

		// Hide any thinking status
		this.browser.execute("hideThinkingStatus();");

		// Hide cancel button if visible
		hideCancelButton();

		// Cancel any pending timers
		cancelButtonTimerCancel();

		// Reset timing variables
		this.lastUpdateTime = 0;
		this.streamStartTime = 0;

		logger.debug("UI state reset completed for reconnection");
	}
	
	
	@Override
	public void onInitAfterConnected() {
		// SwtUtils.invokeOnDisplayThreadAsync(() -> {
		Display.getDefault().asyncExec(() -> {
			try {
				logger.debug("asyncExec ::: initCommAfterConnected() execute...");
				initCommAfterConnected();
				logger.debug("asyncExec ::: initCommAfterConnected() executed...");

			} catch (Exception e) {
				logger.error("asyncExec ::: initCommAfterConnected()", e);
			}
		});
	}
	
	@Override
	public void onConnectionStatusChanged(boolean isConnected) {
		
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			String status = isConnected ? "● 연결됨" : "● 연결 끊김";
			String color = isConnected ? "#3fb950" : "#f85149";
			this.browser.execute("document.getElementById('connection-status').textContent = '" + status + "';");
			this.browser.execute("document.getElementById('connection-status').style.color = '" + color + "';");

			// If reconnected successfully, hide temporary status messages and failure overlay
			if (isConnected) {
				this.browser.execute("hideTemporaryStatus();"); // Hide temporary reconnection messages
				this.browser.execute("hideConnectionFailedOverlay();"); // Hide failure overlay if visible

				// Reset UI state for reconnection
				resetUIStateForReconnection();
			}
		}, this.browser);
		
		// Enable/disable input based on connection status
		// 단, 메시지 처리 중이면 연결 상태와 관계없이 입력창 상태를 유지
		if (!isProcessingMessage) {
			setInputEnabled(isConnected);
			logger.debug("Input enabled: {} due to connection status change", isConnected);
		} else {
			logger.debug("Skipping input status change during message processing. Connected: {}", isConnected);
		}
	}

	@Override
	public void onConnectionError(Exception ex) {
		logger.error("Connection error", ex);
		onConnectionStatusChanged(false);
	}

	@Override
	public void onReconnectFailed(int attemptCount) {
		logger.error("All reconnection attempts failed after {} tries", attemptCount);
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			// Check if overlay already exists (manual retry case)
			String jsCheck = "document.querySelector('.connection-failed-overlay') ? 'exists' : 'none'";

			// Show different message for manual retry vs initial failure
			String failedMsg;
			if ("exists".equals(this.browser.evaluate(jsCheck))) {
				// Overlay exists, this is a manual retry failure
				failedMsg = "재연결에 실패했습니다.<br>Agent 상태를 확인하고 다시 시도해주세요.";
				this.browser.execute("updateOverlayMessage('" + escapeForJavaScript(failedMsg) + "');");
			} else {
				// Initial failure, show full overlay
				//failedMsg = "연결에 실패했습니다. (" + attemptCount + "번 시도)<br>Agent 상태를 확인하고 새 채팅을 시작해주세요.";
				failedMsg = "연결에 실패했습니다.<br>Agent 상태를 확인하고 새 채팅을 시작해주세요.";
				this.browser.execute("showConnectionFailedOverlay('" + escapeForJavaScript(failedMsg) + "');");
			}
		}, this.browser);
	}

	// Methods for new message types
	public void appendNotifyMessage(NotifyMessage notifyMessage) {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			String json = notifyMessage.toJson();
			String escapedJson = escapeForJavaScript(json);
			String jsCall = "appendNotifyMessage('" + escapedJson + "');";

			//System.out.println("DEBUG: JavaScript call: " + jsCall);
			//System.out.println("DEBUG: Original JSON: " + json);
			//System.out.println("DEBUG: Escaped JSON: " + escapedJson);

			this.browser.execute(jsCall);
		}, this.browser);
	}

	public void appendNotifyMessage(String message) {
		NotifyMessage notify = new NotifyMessage(message);
		appendNotifyMessage(notify);
	}

	public void appendNotifyMessage(NotifyMessage.Type type, String title, String message) {
		NotifyMessage notify = NotifyMessage.builder()
			.type(type)
			.title(title)
			.message(message)
			.build();
		appendNotifyMessage(notify);
	}

	public void appendToolMessage(ToolMessage toolMessage) {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			String json = toolMessage.toJson();
			this.browser.execute("appendToolMessage(" + json + ");");
		}, this.browser);
	}

	public void updateToolStatus(String toolId, ToolMessage.Status status) {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			this.browser.execute("updateToolStatus('" + toolId + "', '" + status.getValue() + "');");
		}, this.browser);
	}

	public void addToolSection(String toolId, String label, Object content, ToolMessage.SectionType type) {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			String sectionJson = "{"
				+ "\"label\":\"" + escapeForJavaScript(label) + "\","
				+ "\"content\":\"" + escapeForJavaScript(content.toString()) + "\","
				+ "\"type\":\"" + type.getValue() + "\""
				+ "}";
			this.browser.execute("addToolSection('" + toolId + "', " + sectionJson + ");");
		}, this.browser);
	}
	
	/*************************************************************************************
	 *
	 * Browser Plugin Function
	 *
	 ************************************************************************************/
	
	// Helper method to get file for diff operations
	private static class FileInfo {
		public final IFile file;
		public final String content;
		public final ITextEditor editor;

		public FileInfo(IFile file, String content, ITextEditor editor) {
			this.file = file;
			this.content = content;
			this.editor = editor;
		}
	}

	private FileInfo getFileForDiff() {

		// 1. Try to get active editor first
		Optional<ITextEditor> activeEditor = Optional.ofNullable(PlatformUI.getWorkbench())
			.map(workbench -> workbench.getActiveWorkbenchWindow())
			.map(window -> window.getActivePage())
			.map(page -> page.getActiveEditor())
			.flatMap(editor -> Optional.ofNullable(editor.getAdapter(ITextEditor.class)));

		if (activeEditor.isPresent()) {
			ITextEditor textEditor = activeEditor.get();
			if (textEditor.getEditorInput() instanceof FileEditorInput) {
				FileEditorInput fileInput = (FileEditorInput) textEditor.getEditorInput();
				org.eclipse.jface.text.IDocument document = textEditor.getDocumentProvider().getDocument(textEditor.getEditorInput());
				if (document != null) {
					String content = document.get();
					return new FileInfo(fileInput.getFile(), content, textEditor);
				}
			}
		}
		
		/*
		// 2. Try to use last selected file (stored before browser gained focus)
		if (lastSelectedFile != null) {
			try {
				// Read file content
				try (InputStream inputStream = lastSelectedFile.getContents()) {
					// Use file's charset or project default
					String charset = lastSelectedFile.getCharset();
					String content = new String(inputStream.readAllBytes(), Charset.forName(charset));
					return new FileInfo(lastSelectedFile, content, null);
				}
			} catch (Exception e) {
				logger.error("Failed to read last selected file content: " + lastSelectedFile.getName(), e);
			}
		}
		*/

		return null;
	}

	// BrowserFunction classes for code actions
	private class CopyCodeFunction extends BrowserFunction {
		public CopyCodeFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length > 0 && arguments[0] instanceof String) {
				String codeBlock = (String) arguments[0];
				logger.debug("codeBlock: {}", codeBlock);
				// Copy to clipboard
				Display.getDefault().asyncExec(() -> {
					try {
						Clipboard clipboard = new Clipboard(Display.getDefault());
						TextTransfer textTransfer = TextTransfer.getInstance();
						clipboard.setContents(new Object[] { codeBlock }, new Transfer[] { textTransfer });
						clipboard.dispose();
						logger.debug("Code copied to clipboard");
					} catch (Exception e) {
						logger.error("Error copying code to clipboard", e);
					}
				});
			}
			return null;
		}
	}

	private class InsertCodeFunction extends BrowserFunction {
		public InsertCodeFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length > 0 && arguments[0] instanceof String) {
				String codeBlock = (String) arguments[0];

				Display.getDefault().asyncExec(() -> {
					try {
						Optional.ofNullable(PlatformUI.getWorkbench())
							.map(workbench -> workbench.getActiveWorkbenchWindow())
							.map(window -> window.getActivePage())
							.map(page -> page.getActiveEditor())
							.flatMap(editor -> Optional.ofNullable(editor.getAdapter(ITextEditor.class)))
							.ifPresent(textEditor -> {
								org.eclipse.jface.viewers.ISelectionProvider selectionProvider = textEditor.getSelectionProvider();
								org.eclipse.jface.text.IDocument document = textEditor.getDocumentProvider()
										.getDocument(textEditor.getEditorInput());

								if (selectionProvider != null && document != null) {
									ITextSelection selection = (ITextSelection) selectionProvider.getSelection();
									try {
										int insertOffset;
										// Replace selection or insert at cursor position
										if (selection.getLength() > 0) {
											// Replace selected text
											document.replace(selection.getOffset(), selection.getLength(), codeBlock);
											insertOffset = selection.getOffset() + codeBlock.length();
										} else {
											// Insert at cursor position
											document.replace(selection.getOffset(), 0, codeBlock);
											insertOffset = selection.getOffset() + codeBlock.length();
										}

										// Move cursor to end of inserted text
										selectionProvider.setSelection(new TextSelection(insertOffset, 0));

										logger.debug("Code inserted into editor");
									} catch (BadLocationException e) {
										logger.error("Error inserting code at location", e);
									}
								} else {
									logger.error("Selection provider or document is null");
								}
							});
					} catch (Exception e) {
						logger.error("Error inserting code", e);
					}
				});
			}
			return null;
		}
	}

	// Queue for managing compare editor operations to prevent handler conflicts
	private static final java.util.Queue<CompareEditorTask> compareEditorQueue = new java.util.concurrent.ConcurrentLinkedQueue<>();
	private static volatile boolean isProcessingCompareQueue = false;
	private static final int COMPARE_EDITOR_DELAY_MS = 100; // 0.1 seconds between operations

	// Inner class to hold compare editor task information
	private static class CompareEditorTask {
		final CodeCompareEditorInput compareInput;
		final String fileName;
		final String editType;

		CompareEditorTask(CodeCompareEditorInput compareInput, String fileName, String editType) {
			this.compareInput = compareInput;
			this.fileName = fileName;
			this.editType = editType;
		}
	}

	private void codeDiffExecute(String editType, boolean needActiveEdit, String codeBlock, FileInfo fileInfo, boolean createNewFileIfNotExists, String resourcePath) {
		if (fileInfo == null) {
			
			if(createNewFileIfNotExists && resourcePath != null && resourcePath.trim().length() > 0) {
				if (DIFF_MODE == DIFF_MODE_CREATE_FILE_FIRST) {
					// 옵션 1: Create actual file before diff
					IFile newFile = createFileForDiff(resourcePath);
					if (newFile == null) {
						// Show error if file cannot be created at the specified path
						MessageDialog.openError(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							"파일 생성 실패",
							"지정된 경로에 파일을 생성할 수 없습니다: " + resourcePath + "\n" +
							"경로가 올바른지 확인해주세요."
						);
						return;
					}
					// Create FileInfo for the new file
					fileInfo = new FileInfo(newFile, "", null);
				} else if(DIFF_MODE == DIFF_MODE_CREATE_ON_SAVE) {
					// 옵션 2: Create virtual file reference (file will be created on save)
					IFile virtualFile = getVirtualFileReference(resourcePath);
					if (virtualFile == null) {
						MessageDialog.openError(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							"경로 오류",
							"유효하지 않은 파일 경로입니다: " + resourcePath
						);
						return;
					}
					// Create FileInfo with virtual file (not yet created)
					fileInfo = new FileInfo(virtualFile, "", null);
				}
				
			} else {
				
				if(needActiveEdit) {
					MessageDialog.openInformation(
						PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
						"파일 선택 필요",
						"비교할 파일을 에디터에 오픈하여 주세요."
					);
				} else {
					// Show message dialog when no file available
					MessageDialog.openInformation(
						PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
						"파일 선택 필요",
						//"비교할 파일을 에디터에 열거나 탐색기에서 파일을 선택해 주세요."
						"비교할 파일이 존재하지 않습니다."
					);
				}
				
				return;
			}
		}

		String fileName = fileInfo.file != null ? fileInfo.file.getName() : "new_file.txt";
		String displayPath = fileInfo.file != null ? getDisplayPath(fileInfo.file) : resourcePath;

		// Create compare items - make current file editable
		// displayPath already includes [새파일] tag if file doesn't exist (from getDisplayPath)
		// Only add "Current: " prefix for existing files
		boolean isNewFile = (fileInfo.file == null || !fileInfo.file.exists());
		String fileLabel = isNewFile ? displayPath : "Current: " + displayPath;

		ITypedElement currentFile;
		if (fileInfo.editor != null) {
			// If we have an active editor, use EditableCompareItem
			currentFile = new EditableCompareItem(fileLabel, fileInfo.content, fileInfo.editor);
		} else {
			// If no editor (selected from explorer), create a pseudo-editable item
			currentFile = new FileBasedEditableCompareItem(fileLabel, fileInfo.content, fileInfo.file);
		}

		// Use the file's charset if available, otherwise fallback to project charset
		String charset = getCharsetForFile(fileInfo.file);

		if("dialog".equals(editType)) {
			openSingleCompareDialog(currentFile, codeBlock, charset, displayPath);
		//} else if("multi-dialog".equals(editType)) {
			// Use custom multi-file diff dialog
			//openCustomMultiDiffDialog(fileInfo, codeBlock, charset, displayPath);
		} else if("editor".equals(editType)) {
			// Keep editor mode using Eclipse Compare (for now)
			CompareItem newCode = new CompareItem("AI Code", codeBlock, false, charset);
			CodeCompareEditorInput compareInput = new CodeCompareEditorInput("AI 코드 비교 - " + displayPath, currentFile, newCode);
			// Add to queue for sequential processing
			CompareEditorTask task = new CompareEditorTask(compareInput, displayPath, editType);
			compareEditorQueue.offer(task);
			logger.info("Added compare editor task to queue for file: " + displayPath + " (Queue size: " + compareEditorQueue.size() + ")");

			// Process the queue
			processCompareEditorQueue();
		}
	}

	/**
	 * Open multi-file compare editor using Eclipse standard framework
	 */
	private void openCustomMultiDiffDialog(FileInfo fileInfo, String codeBlock, String charset, String displayPath) {
		try {
			logger.info("[COMPARE] Starting multi-file compare for: " + displayPath);

			// Create DiffItem for actual file
			com.skax.davis.ui.diff.model.DiffItem diffItem1 = new com.skax.davis.ui.diff.model.DiffItem(
				displayPath,
				fileInfo.file,
				fileInfo.content != null ? fileInfo.content : "",
				codeBlock,
				charset
			);
			logger.debug("[COMPARE] Created DiffItem 1: " + displayPath);

			// TODO: TEMPORARY TEST - Create additional test items
			com.skax.davis.ui.diff.model.DiffItem diffItem2 = new com.skax.davis.ui.diff.model.DiffItem(
				"test/file2.txt",
				null, // No actual file
				"Original content of file 2\nLine 2\nLine 3",
				"Modified content of file 2\nNew Line 2\nNew Line 3",
				charset
			);
			logger.debug("[COMPARE] Created test DiffItem 2: test/file2.txt");

			com.skax.davis.ui.diff.model.DiffItem diffItem3 = new com.skax.davis.ui.diff.model.DiffItem(
				"test/file3.txt",
				null, // No actual file
				"Original file 3",
				"Modified file 3 with changes",
				charset
			);
			logger.debug("[COMPARE] Created test DiffItem 3: test/file3.txt");

			// Create list with multiple items for testing
			java.util.List<com.skax.davis.ui.diff.model.DiffItem> diffItems = new java.util.ArrayList<>();
			diffItems.add(diffItem1);
			diffItems.add(diffItem2);
			diffItems.add(diffItem3);

			logger.info("[COMPARE] Total diff items: " + diffItems.size());

			// Create compare configuration
			org.eclipse.compare.CompareConfiguration config = new org.eclipse.compare.CompareConfiguration();
			config.setLeftEditable(true);
			config.setRightEditable(false);
			config.setLeftLabel("Current");
			config.setRightLabel("AI Generated");
			logger.debug("[COMPARE] CompareConfiguration created");

			// Create and open compare dialog
			com.skax.davis.ui.diff.editor.MultiFileCompareEditorInput input =
				new com.skax.davis.ui.diff.editor.MultiFileCompareEditorInput(config, diffItems);
			logger.info("[COMPARE] MultiFileCompareEditorInput created, opening compare dialog...");

			// Always use dialog (works for both single and multi-file)
			org.eclipse.compare.CompareUI.openCompareDialog(input);
			logger.info("[COMPARE] Compare dialog opened successfully for " + diffItems.size() + " file(s)");
		} catch (Exception e) {
			logger.error("[COMPARE] Failed to open compare editor", e);
			MessageDialog.openError(
					PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
					"Diff Dialog Error",
					e.getMessage()
			);
			return;
		}
	}

	/**
	 * Fallback to Eclipse Compare dialog
	 */
	private void openSingleCompareDialog(ITypedElement currentFile, String codeBlock, String charset, String displayPath) {
		try {
			CompareItem newCode = new CompareItem("AI Code", codeBlock, false, charset);
			CodeCompareEditorInput compareInput = new CodeCompareEditorInput("AI 코드 비교 - " + displayPath, currentFile, newCode);

			CompareUI.openCompareDialog(compareInput);
			logger.info("Fallback: Eclipse compare dialog opened for file: " + displayPath);
		} catch (Exception e) {
			logger.error("Failed to open fallback compare dialog", e);
		}
	}

	// Process the compare editor queue sequentially with delays
	private void processCompareEditorQueue() {
		// If already processing, return
		if (isProcessingCompareQueue) {
			logger.debug("Compare editor queue is already being processed");
			return;
		}

		// Check if queue has items
		if (compareEditorQueue.isEmpty()) {
			logger.debug("Compare editor queue is empty");
			return;
		}

		isProcessingCompareQueue = true;

		Display.getDefault().asyncExec(() -> {
			CompareEditorTask task = compareEditorQueue.poll();
			if (task == null) {
				isProcessingCompareQueue = false;
				return;
			}

			logger.info("Processing compare editor task for file: " + task.fileName);

			try {
				IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();

				// Don't close existing editors - just open sequentially with delay
				// This allows multiple compare editors to coexist

				Display.getDefault().timerExec(100, () -> {
					try {
						// Use MATCH_NONE to force creation of new editor instance
						// This prevents reusing existing compare editors
						page.openEditor(task.compareInput, "org.eclipse.compare.CompareEditor",
								true, IWorkbenchPage.MATCH_NONE);
						logger.info("Successfully opened NEW compare editor for: " + task.fileName);
					} catch (Exception ex) {
						logger.error("Failed to open compare editor for: " + task.fileName, ex);
						// Fallback to dialog
						Display.getDefault().asyncExec(() -> {
							CompareUI.openCompareDialog(task.compareInput);
							logger.info("Opened compare dialog as fallback for: " + task.fileName);
						});
					} finally {
						// Schedule next item processing after delay
						Display.getDefault().timerExec(COMPARE_EDITOR_DELAY_MS, () -> {
							isProcessingCompareQueue = false;
							// Process next item in queue
							if (!compareEditorQueue.isEmpty()) {
								logger.debug("Processing next item in queue (remaining: " + compareEditorQueue.size() + ")");
								processCompareEditorQueue();
							}
						});
					}
				});

			} catch (Exception e) {
				logger.error("Error processing compare editor task for: " + task.fileName, e);
				// Try dialog as fallback
				CompareUI.openCompareDialog(task.compareInput);

				// Continue processing queue after delay
				Display.getDefault().timerExec(COMPARE_EDITOR_DELAY_MS, () -> {
					isProcessingCompareQueue = false;
					processCompareEditorQueue();
				});
			}
		});
	}


	private class DiffCodeFunction extends BrowserFunction {
		public DiffCodeFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length >= 2 && arguments[0] instanceof String && arguments[1] instanceof String) {
				String editType = (String) arguments[0];
				String codeBlock = (String) arguments[1];
				String resourcePath = arguments.length >= 3 && arguments[2] instanceof String ? (String) arguments[2] : null;

				Display.getDefault().asyncExec(() -> {
					try {

						FileInfo fileInfo;
						boolean needActiveEdit = false;
						// If resourcePath is provided, use it to find the file
						if (resourcePath != null && !resourcePath.trim().isEmpty()) {
							fileInfo = getFileInfoFromResourcePath(resourcePath);
						} else {
							// Fallback to existing logic
							fileInfo = getFileForDiff();
							needActiveEdit = true;
						}

						codeDiffExecute(editType, needActiveEdit, codeBlock, fileInfo, true, resourcePath);
						
					} catch (Exception e) {
						logger.error("Error generating diff for code", e);
					}
				});
			}
			return null;
		}
	}
	
	private class DiffCodeAutoSaveFunction extends BrowserFunction {
		public DiffCodeAutoSaveFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length >= 2 && arguments[0] instanceof String && arguments[1] instanceof String) {
				String editType = (String) arguments[0];
				String codeBlock = (String) arguments[1];
				String resourcePath = arguments.length >= 3 && arguments[2] instanceof String ? (String) arguments[2] : null;

				Display.getDefault().asyncExec(() -> {
					try {

						FileInfo fileInfo;
						if (resourcePath == null || resourcePath.trim().isEmpty()) {
							MessageDialog.openError(
									PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
									"자동 저장 오류",
									"저장 경로가 지정되지 않았습니다."
							);
							return;
						}

						// Check if file already exists
						fileInfo = getFileInfoFromResourcePath(resourcePath);

						if(fileInfo == null || fileInfo.file == null || !fileInfo.file.exists()) {
							// File doesn't exist - create new file and save directly
							IFile newFile = createFileForDiff(resourcePath);
							if (newFile == null) {
								// Show error if file cannot be created at the specified path
								MessageDialog.openError(
									PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
									"파일 생성 실패",
									"지정된 경로에 파일을 생성할 수 없습니다: " + resourcePath + "\n" +
									"경로가 올바른지 확인해주세요."
								);
								return;
							}

							// Save codeBlock to new file
							try {
								InputStream inputStream = new ByteArrayInputStream(codeBlock.getBytes(StandardCharsets.UTF_8));
								newFile.setContents(inputStream, true, true, null);
								logger.debug("Saved code to new file: {}", newFile.getFullPath());

								// Open file in editor
								try {
									IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
									IDE.openEditor(page, newFile);
								} catch (Exception e) {
									logger.warn("Could not open file in editor: {}", e.getMessage());
								}
							} catch (CoreException e) {
								logger.error("Failed to save code to file: {}", e.getMessage(), e);
								MessageDialog.openError(
									PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
									"파일 저장 실패",
									"파일 저장 중 오류가 발생했습니다: " + e.getMessage()
								);
								return;
							}

						} else {
							// File exists - show compare dialog (risky to auto-save)
							codeDiffExecute(editType, false, codeBlock, fileInfo, true, resourcePath);
						}
						
					} catch (Exception e) {
						logger.error("Error generating diff for code", e);
					}
				});
			}
			return null;
		}
	}
	
	private class ClearChatFunction extends BrowserFunction {
		public ClearChatFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			Display.getDefault().asyncExec(() -> {
				try {
					// Clear chat state immediately
					currentAiMessage = new StringBuilder();
					turnId = null;

					// Clear input field
					if (inputArea != null && !inputArea.isDisposed()) {
						inputArea.setText("");
					}

					// Clear browser chat content immediately
					browser.execute("clearChat();");
					browser.execute("showWelcomeMessage();");

					// Disconnect existing WebSocket and clear session
					if (websocketManager != null) {
						websocketManager.disconnect();
						websocketManager.clearSession(); // Clear session for new conversation
						logger.info("WebSocket disconnected and session cleared for chat clear");
					}

					// Reset connection status
					onConnectionStatusChanged(false);

					// Wait for disconnect to complete before reconnecting
					Display.getDefault().timerExec(500, () -> {
						if (websocketManager != null) {
							websocketManager.connect();
							logger.info("WebSocket reconnecting after chat clear");
						}
					});

					logger.info("Chat cleared and WebSocket reconnection scheduled");
				} catch (Exception e) {
					logger.error("Error clearing chat", e);
				}
			});
			return null;
		}
	}

	/**
	 * Convert Windows absolute path to workspace resource and create FileInfo
	 */
	private FileInfo getFileInfoFromResourcePath(String resourcePath) {
		try {
			logger.debug("Attempting to find resource from path: {}", resourcePath);

			// Convert Windows path to workspace resource
			IFile file = findFileFromAbsolutePath(resourcePath);

			
			/******************
			
			/////////////////////////////////////////////////////////
			// resourcePath가 상대경로 (project하위의 상대경로의 케이스)
			/////////////////////////////////////////////////////////
			
			if (file == null || !file.exists()) {
				// 절대경로로 찾지 못한 경우, 상대경로로 시도
				IProject currentProject = resourceSelectionManager.getCurrentSelectedProject();

				if (currentProject == null) {
					logger.warn("No current project selected and file not found: {}", resourcePath);
					return null;
				}

				// 현재 project의 상대경로로 인식
				file = currentProject.getFile(resourcePath);
				//if (file == null || !file.exists()) {
				//	logger.warn("File not found in current project {}: {}", currentProject.getName(), resourcePath);
				//	return null;
				//}

				logger.debug("Found file in current project {} using relative path: {}", currentProject.getName(), resourcePath);
			}

			 *******************/
			
			/////////////////////////////////////////////////////////
			// resourcePath가 상대경로 (project를 포함한 상대경로의 케이스)
			/////////////////////////////////////////////////////////
			
			if (file == null || !file.exists()) {
				
				IWorkspaceRoot workspaceRoot = ResourcesPlugin.getWorkspace().getRoot();
				//String workspaceAbsolutePath = workspaceRoot.getLocation().toOSString();
				String workspaceAbsolutePath = workspaceRoot.getLocation().toString();
				
				file = findFileFromAbsolutePath(workspaceAbsolutePath + "/" + resourcePath);
			}
			
			/////////////////////////////////////////////////////////
			// If still not found, create virtual IFile reference for new file
			/////////////////////////////////////////////////////////
			if (file == null || !file.exists()) {
				logger.debug("File does not exist, creating virtual IFile reference: {}", resourcePath);
				file = getVirtualFileReference(resourcePath);
			}

			/////////////////////////////////////////////////////////
			// case end.
			/////////////////////////////////////////////////////////

			// Read file content
			String content = readFileContentFromFile(file);

			// Check if file is open in a text editor
			ITextEditor textEditor = null;
			try {
				IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
				IEditorReference[] editorRefs = page.getEditorReferences();

				for (IEditorReference editorRef : editorRefs) {
					IEditorPart editorPart = editorRef.getEditor(false);
					if (editorPart != null) {
						IEditorInput editorInput = editorPart.getEditorInput();
						if (editorInput instanceof org.eclipse.ui.part.FileEditorInput) {
							org.eclipse.ui.part.FileEditorInput fileInput = (org.eclipse.ui.part.FileEditorInput) editorInput;
							if (file != null && file.equals(fileInput.getFile())) {
								// Try to get ITextEditor adapter
								textEditor = editorPart.getAdapter(ITextEditor.class);
								break;
							}
						}
					}
				}
			} catch (Exception e) {
				logger.debug("Could not find open text editor for file", e);
			}

			return new FileInfo(file, content, textEditor);

		} catch (Exception e) {
			logger.error("Error getting file info from resource path: " + resourcePath, e);
			return null;
		}
	}

	/**
	 * Find IFile from Windows absolute path
	 */
	private IFile findFileFromAbsolutePath(String absolutePath) {
		try {
			// Normalize the path (handle different separators)
			String normalizedPath = absolutePath.replace('\\', '/');

			// Get all projects in workspace
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IProject[] projects = root.getProjects();

			for (org.eclipse.core.resources.IProject project : projects) {
				if (!project.isOpen()) {
					continue;
				}

				try {
					// Get project location
					String projectLocation = project.getLocation().toString().replace('\\', '/');

					// Check if the absolute path is within this project
					if (normalizedPath.startsWith(projectLocation)) {
						// Calculate relative path within project
						String relativePath = normalizedPath.substring(projectLocation.length());
						if (relativePath.startsWith("/")) {
							relativePath = relativePath.substring(1);
						}

						// Get the file within project
						IFile file = project.getFile(relativePath);
						if (file.exists()) {
							logger.debug("Found file in project {}: {}", project.getName(), relativePath);
							return file;
						}
					}
				} catch (Exception e) {
					logger.warn("Error checking project {}: {}", project.getName(), e.getMessage());
				}
			}

			logger.warn("No matching file found in workspace for path: {}", absolutePath);
			return null;

		} catch (Exception e) {
			logger.error("Error finding file from absolute path: " + absolutePath, e);
			return null;
		}
	}

	/**
	 * Create a new file for diff comparison
	 * The file will be created with empty content initially, and the diff editor will show the AI-generated code
	 */
	private IFile createFileForDiff(String resourcePath) {
		try {
			logger.info("Attempting to create new file for diff: {}", resourcePath);

			// Normalize the path (handle different separators)
			String normalizedPath = resourcePath.replace('\\', '/');

			// Get workspace root
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IFile file = null;

			// Check if it's an absolute path (Windows or Unix style)
			if (normalizedPath.contains(":") || normalizedPath.startsWith("/")) {
				// It's an absolute path, need to convert to workspace-relative path

				// Get all projects and try to find which project this path belongs to
				IProject[] projects = root.getProjects();
				for (IProject project : projects) {
					if (!project.isOpen()) continue;

					String projectLocation = project.getLocation().toString().replace('\\', '/');
					logger.debug("Checking project: {} at location: {}", project.getName(), projectLocation);

					// Check if the absolute path is within this project
					if (normalizedPath.startsWith(projectLocation)) {
						// Calculate relative path within project
						String relativePath = normalizedPath.substring(projectLocation.length());
						if (relativePath.startsWith("/")) {
							relativePath = relativePath.substring(1);
						}

						logger.debug("Found matching project: {}, relative path: {}", project.getName(), relativePath);

						// Get the file within project
						file = project.getFile(relativePath);
						break;
					}
				}

				// If no matching project found, try workspace location
				if (file == null) {
					String workspaceLocation = root.getLocation().toString().replace('\\', '/');
					logger.debug("Workspace location: {}", workspaceLocation);

					if (normalizedPath.startsWith(workspaceLocation)) {
						// Remove workspace location from path
						String workspaceRelativePath = normalizedPath.substring(workspaceLocation.length());
						if (workspaceRelativePath.startsWith("/")) {
							workspaceRelativePath = workspaceRelativePath.substring(1);
						}

						// First segment should be project name
						String[] segments = workspaceRelativePath.split("/");
						if (segments.length > 1) {
							IProject project = root.getProject(segments[0]);
							if (project.exists() && project.isOpen()) {
								// Build path within project (skip first segment which is project name)
								StringBuilder projectRelativePath = new StringBuilder();
								for (int i = 1; i < segments.length; i++) {
									if (projectRelativePath.length() > 0) {
										projectRelativePath.append("/");
									}
									projectRelativePath.append(segments[i]);
								}
								file = project.getFile(projectRelativePath.toString());
								logger.debug("Created file reference in project: {} with path: {}",
									project.getName(), projectRelativePath.toString());
							}
						}
					}
				}
			} else {
				// It's already a workspace-relative path
				// Parse as workspace-relative path
				String[] segments = normalizedPath.split("/");
				if (segments.length > 1) {
					IProject project = root.getProject(segments[0]);
					if (project.exists() && project.isOpen()) {
						// Build path within project
						StringBuilder projectRelativePath = new StringBuilder();
						for (int i = 1; i < segments.length; i++) {
							if (projectRelativePath.length() > 0) {
								projectRelativePath.append("/");
							}
							projectRelativePath.append(segments[i]);
						}
						file = project.getFile(projectRelativePath.toString());
					}
				}
			}

			// Create the file if we found a valid location
			if (file != null) {
				// Create parent folders if they don't exist
				IResource parent = file.getParent();
				if (parent instanceof IFolder) {
					createParentFolders((IFolder) parent);
				}

				// Create the file with empty content (will be compared with AI-generated code)
				if (!file.exists()) {
					// Create empty file - the AI code will be shown in diff as additions
					file.create(new java.io.ByteArrayInputStream("".getBytes()), true, null);
					logger.debug("Created new empty file for diff: {}", file.getFullPath());
				} else {
					logger.debug("File already exists, will use for diff: {}", file.getFullPath());
				}

				return file;
			}

			logger.warn("Could not create file at path: {}", resourcePath);
			return null;

		} catch (Exception e) {
			logger.error("Error creating file for diff: " + resourcePath, e);
			return null;
		}
	}

	/**
	 * Get display path for file (project-relative or workspace-relative)
	 */
	private String getDisplayPath(IFile file) {
		if (file == null) {
			return "Unknown";
		}

		try {
			String basePath;

			// Try to get project-relative path first
			IProject project = file.getProject();
			if (project != null && project.exists()) {
				// Get project-relative path
				String projectRelativePath = file.getProjectRelativePath().toString();
				// Include project name for clarity
				basePath = project.getName() + "/" + projectRelativePath;
			} else {
				// Fall back to workspace-relative path
				String workspacePath = file.getFullPath().toString();
				if (workspacePath.startsWith("/")) {
					workspacePath = workspacePath.substring(1);
				}
				basePath = workspacePath;
			}

			// Check if file exists and add [새파일] tag if it doesn't
			if (!file.exists()) {
				basePath += " [새파일]";
			}

			return basePath;

		} catch (Exception e) {
			// If all else fails, return absolute path
			try {
				String absolutePath = file.getLocation().toString();
				// Check if file exists at absolute path
				java.io.File physicalFile = new java.io.File(absolutePath);
				if (!physicalFile.exists()) {
					absolutePath += " [새파일]";
				}
				return absolutePath;
			} catch (Exception e2) {
				return file.getName() + " [새파일]";
			}
		}
	}

	/**
	 * Get virtual file reference without creating actual file (for Option 2)
	 * Similar to createFileForDiff but doesn't create the actual file
	 */
	private IFile getVirtualFileReference(String resourcePath) {
		try {
			logger.debug("Getting virtual file reference for: {}", resourcePath);

			// Normalize the path (handle different separators)
			String normalizedPath = resourcePath.replace('\\', '/');

			// Get workspace root
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IFile file = null;

			// Check if it's an absolute path (Windows or Unix style)
			if (normalizedPath.contains(":") || normalizedPath.startsWith("/")) {
				// Similar logic to createFileForDiff but without file.create()
				IProject[] projects = root.getProjects();
				for (IProject project : projects) {
					if (!project.isOpen()) continue;

					String projectLocation = project.getLocation().toString().replace('\\', '/');
					if (normalizedPath.startsWith(projectLocation)) {
						String relativePath = normalizedPath.substring(projectLocation.length());
						if (relativePath.startsWith("/")) {
							relativePath = relativePath.substring(1);
						}
						file = project.getFile(relativePath);
						break;
					}
				}

				// If no matching project found, try workspace location
				if (file == null) {
					String workspaceLocation = root.getLocation().toString().replace('\\', '/');
					if (normalizedPath.startsWith(workspaceLocation)) {
						String workspaceRelativePath = normalizedPath.substring(workspaceLocation.length());
						if (workspaceRelativePath.startsWith("/")) {
							workspaceRelativePath = workspaceRelativePath.substring(1);
						}

						String[] segments = workspaceRelativePath.split("/");
						if (segments.length > 1) {
							IProject project = root.getProject(segments[0]);
							if (project.exists() && project.isOpen()) {
								StringBuilder projectRelativePath = new StringBuilder();
								for (int i = 1; i < segments.length; i++) {
									if (projectRelativePath.length() > 0) {
										projectRelativePath.append("/");
									}
									projectRelativePath.append(segments[i]);
								}
								file = project.getFile(projectRelativePath.toString());
							}
						}
					}
				}
			} else {
				// Workspace-relative path
				String[] segments = normalizedPath.split("/");
				if (segments.length > 1) {
					IProject project = root.getProject(segments[0]);
					if (project.exists() && project.isOpen()) {
						StringBuilder projectRelativePath = new StringBuilder();
						for (int i = 1; i < segments.length; i++) {
							if (projectRelativePath.length() > 0) {
								projectRelativePath.append("/");
							}
							projectRelativePath.append(segments[i]);
						}
						file = project.getFile(projectRelativePath.toString());
					}
				}
			}

			// Return file reference without creating it
			return file;

		} catch (Exception e) {
			logger.error("Error getting virtual file reference: " + resourcePath, e);
			return null;
		}
	}

	/**
	 * Recursively create parent folders if they don't exist
	 */
	private void createParentFolders(org.eclipse.core.resources.IFolder folder) throws CoreException {
		if (!folder.exists()) {
			IResource parent = folder.getParent();
			if (parent instanceof org.eclipse.core.resources.IFolder) {
				createParentFolders((org.eclipse.core.resources.IFolder) parent);
			}
			folder.create(true, true, null);
			logger.debug("Created folder: {}", folder.getFullPath());
		}
	}

	/**
	 * Read content from IFile
	 */
	private String readFileContentFromFile(IFile file) throws Exception {
		if (file == null) {
			logger.warn("readFileContentFromFile called with null file");
			return "";
		}

		if (!file.exists()) {
			logger.warn("readFileContentFromFile: file does not exist: " + file.getFullPath());
			return "";
		}

		StringBuilder content = new StringBuilder();
		try (InputStream is = file.getContents();
			 BufferedReader reader = new BufferedReader(new InputStreamReader(is, file.getCharset()))) {
			String line;
			while ((line = reader.readLine()) != null) {
				content.append(line).append("\n");
			}
		}
		return content.toString();
	}

	// Helper classes for Eclipse Compare API
	private static class CompareItem implements IStreamContentAccessor, ITypedElement, IEditableContent {
		private String content;
		private String name;
		private boolean editable;
		private String charset;

		public CompareItem(String name, String content, boolean editable, String charset) {
			this.name = name != null ? name : "Unknown";
			this.content = content != null ? content : "";
			this.editable = editable;
			this.charset = charset != null ? charset : StandardCharsets.UTF_8.name();
		}

		@Override
		public java.io.InputStream getContents() throws CoreException {
			try {
				// Defensive code for null or missing content
				String safeContent = content != null ? content : "";
				return new java.io.ByteArrayInputStream(safeContent.getBytes(Charset.forName(charset)));
			} catch (Exception e) {
				// Fallback to empty content if anything goes wrong
				return new java.io.ByteArrayInputStream("Content unavailable".getBytes(Charset.forName(charset)));
			}
		}

		@Override
		public String getName() {
			return name;
		}

		@Override
		public Image getImage() {
			return null;
		}

		@Override
		public String getType() {
			return ITypedElement.TEXT_TYPE;
		}

		@Override
		public boolean isEditable() {
			return editable;
		}

		@Override
		public void setContent(byte[] newContent) {
			this.content = new String(newContent);
		}

		@Override
		public ITypedElement replace(ITypedElement dest, ITypedElement src) {
			return null;
		}
	}

	private static class EditableCompareItem implements IStreamContentAccessor, ITypedElement, IEditableContent {
		private String content;
		private String name;
		private ITextEditor textEditor;

		public EditableCompareItem(String name, String content, ITextEditor textEditor) {
			this.name = name;
			this.content = content;
			this.textEditor = textEditor;
		}

		@Override
		public java.io.InputStream getContents() throws CoreException {
			return new java.io.ByteArrayInputStream(content.getBytes());
		}

		@Override
		public String getName() {
			return name;
		}

		@Override
		public Image getImage() {
			return null;
		}

		@Override
		public String getType() {
			return ITypedElement.TEXT_TYPE;
		}

		@Override
		public boolean isEditable() {
			return true;
		}

		@Override
		public void setContent(byte[] newContent) {
			this.content = new String(newContent);

			// Save changes back to the actual editor
			if (textEditor != null) {
				Display.getDefault().asyncExec(() -> {
					try {
						org.eclipse.jface.text.IDocument document = textEditor.getDocumentProvider()
						.getDocument(textEditor.getEditorInput());
						if (document != null) {
							document.replace(0, document.getLength(), this.content);
							textEditor.doSave(null);
						}
					} catch (BadLocationException e) {
						// Log error but don't fail
						logger.warn("Failed to update editor content: " + e.getMessage());
					}
				});
			}
		}

		@Override
		public ITypedElement replace(ITypedElement dest, ITypedElement src) {
			return null;
		}
	}

	/**
	 * Static version of createParentFolders for use in inner classes
	 */
	private static void createParentFoldersStatic(IFolder folder) throws CoreException {
		if (!folder.exists()) {
			IResource parent = folder.getParent();
			if (parent instanceof IFolder) {
				createParentFoldersStatic((IFolder) parent);
			}
			folder.create(true, true, null);
			logger.debug("Created folder: {}", folder.getFullPath());
		}
	}

	private static class FileBasedEditableCompareItem implements IStreamContentAccessor, ITypedElement, IEditableContent {
		private String content;
		private String name;
		private IFile file;

		public FileBasedEditableCompareItem(String name, String content, IFile file) {
			this.name = name;
			this.content = content;
			this.file = file;
		}

		@Override
		public java.io.InputStream getContents() throws CoreException {
			return new java.io.ByteArrayInputStream(content.getBytes());
		}

		@Override
		public String getName() {
			return name;
		}

		@Override
		public Image getImage() {
			return null;
		}

		@Override
		public String getType() {
			return ITypedElement.TEXT_TYPE;
		}

		@Override
		public boolean isEditable() {
			return true;
		}

		@Override
		public void setContent(byte[] newContent) {
			this.content = new String(newContent);

			// Save changes back to the file
			if (file != null) {
				Display.getDefault().asyncExec(() -> {
					try {
						// Use file's charset or fallback to UTF-8
						String charset = StandardCharsets.UTF_8.name();
						try {
							charset = file.getCharset();
						} catch (CoreException e) {
							// Use UTF-8 as fallback
							charset = StandardCharsets.UTF_8.name();
						}
						java.io.ByteArrayInputStream inputStream = new java.io.ByteArrayInputStream(this.content.getBytes(Charset.forName(charset)));

						if (DIFF_MODE == DIFF_MODE_CREATE_ON_SAVE && !file.exists()) {
							// 옵션 2: Create parent folders and file on first save
							IResource parent = file.getParent();
							if (parent instanceof IFolder && !parent.exists()) {
								// Recursively create parent folders
								createParentFoldersStatic((IFolder) parent);
							}
							file.create(inputStream, true, null);
							logger.debug("Created new file on save: {}", file.getFullPath());

							// Set the file's charset to match what we used for encoding
							try {
								file.setCharset(charset, null);
								logger.debug("Set charset {} for newly created file: {}", charset, file.getFullPath());
							} catch (CoreException e2) {
								logger.debug("Could not set charset for file, will use project default: {}", e2.getMessage());
							}
						} else {
							// 옵션 1 또는 파일이 이미 존재: Update existing file
							file.setContents(inputStream, true, true, null);
						}

						// Try to open the file in editor if not already open
						try {
							IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
							IDE.openEditor(page, file);
						} catch (Exception e) {
							// Don't fail if we can't open editor
							logger.warn("Could not open editor for file: " + e.getMessage());
						}
					} catch (Exception e) {
						logger.warn("Failed to update file content: " + e.getMessage());
					}
				});
			}
		}

		@Override
		public ITypedElement replace(ITypedElement dest, ITypedElement src) {
			return null;
		}
	}

	private static class CodeCompareEditorInput extends CompareEditorInput {
		private ITypedElement left;
		private ITypedElement right;
		private String title;
		private final String uniqueId = UUID.randomUUID().toString(); // Unique ID for each instance

		private static CompareConfiguration createUniqueConfiguration() {
			CompareConfiguration config = new CompareConfiguration();
			// Set unique properties to avoid handler conflicts
			config.setProperty(CompareConfiguration.USE_OUTLINE_VIEW, Boolean.FALSE);
			return config;
		}

		public CodeCompareEditorInput(String title, ITypedElement left, ITypedElement right) {
			super(createUniqueConfiguration());
			this.title = title != null ? title : "Code Comparison";

			// Defensive code for Eclipse restart scenario
			try {
				String defaultCharset = StandardCharsets.UTF_8.name();
				this.left = left != null ? left : new CompareItem("Empty", "", false, defaultCharset);
				this.right = right != null ? right : new CompareItem("Empty", "", false, defaultCharset);

				// Configure the comparison
				CompareConfiguration config = getCompareConfiguration();
				config.setLeftLabel(this.left.getName());
				config.setRightLabel(this.right.getName());

				// Set editability based on the actual type
				config.setLeftEditable(this.left instanceof IEditableContent && ((IEditableContent) this.left).isEditable());
				config.setRightEditable(this.right instanceof IEditableContent && ((IEditableContent) this.right).isEditable());

				logger.debug("CodeCompareEditorInput created successfully: {}", this.title);
			} catch (Exception e) {
				logger.error("Error creating CodeCompareEditorInput, using fallback empty items", e);
				String defaultCharset = StandardCharsets.UTF_8.name();
				this.left = new CompareItem("Error", "Failed to load content on restart", false, defaultCharset);
				this.right = new CompareItem("Error", "Failed to load content on restart", false, defaultCharset);
			}
		}

		@Override
		protected Object prepareInput(IProgressMonitor monitor) throws InterruptedException {
			try {
				// Defensive check for null elements
				if (left == null || right == null) {
					logger.warn("Null elements detected in prepareInput, creating fallback content");
					String defaultCharset = StandardCharsets.UTF_8.name();
					ITypedElement safeLeft = left != null ? left : new CompareItem("Empty", "", false, defaultCharset);
					ITypedElement safeRight = right != null ? right : new CompareItem("Empty", "", false, defaultCharset);
					return new DiffNode(Differencer.CHANGE, null, safeLeft, safeRight);
				}

				return new DiffNode(Differencer.CHANGE, null, left, right);
			} catch (Exception e) {
				logger.error("Error in prepareInput, returning empty diff", e);
				// Return a safe fallback diff node
				String defaultCharset = StandardCharsets.UTF_8.name();
				ITypedElement fallbackLeft = new CompareItem("Error", "Content unavailable after restart", false, defaultCharset);
				ITypedElement fallbackRight = new CompareItem("Error", "Content unavailable after restart", false, defaultCharset);
				return new DiffNode(Differencer.CHANGE, null, fallbackLeft, fallbackRight);
			}
		}

		@Override
		public String getTitle() {
			return title;
		}

		@Override
		public String getOKButtonLabel() {
			return "저장";
		}

		@Override
		public Composite createContents(Composite parent) {
			try {
				// Add error handling for createContents to prevent handler conflicts
				logger.debug("Creating compare editor contents for: {}", title);
				return (Composite) super.createContents(parent);
			} catch (Exception e) {
				logger.error("Error creating compare editor contents", e);
				// Return a simple composite as fallback
				Composite fallback = new Composite(parent, SWT.NONE);
				fallback.setLayout(new GridLayout());
				org.eclipse.swt.widgets.Label errorLabel = new org.eclipse.swt.widgets.Label(fallback, SWT.NONE);
				errorLabel.setText("Error displaying comparison: " + e.getMessage());
				return fallback;
			}
			
			/***************************			
			
			// Simple approach: only add toolbar in dialog mode
			boolean isEditorMode = isInEditorMode();

			if (isEditorMode) {
				// Editor mode: return default content to avoid layout issues
				return (Composite) super.createContents(parent);
			}

			// Dialog mode: check if resources exist and add table viewer if needed
			ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();
			List<ChatTargetResourceItem> resources = repository.getAllResources();

			Composite mainComposite = new Composite(parent, SWT.NONE);
			GridLayout layout = new GridLayout(1, false);
			layout.marginWidth = 0;
			layout.marginHeight = 0;
			layout.verticalSpacing = 2;
			layout.horizontalSpacing = 0;
			mainComposite.setLayout(layout);

			// Only create table viewer if resources exist
			if (!resources.isEmpty()) {
				// Create table viewer container
				Composite tableContainer = new Composite(mainComposite, SWT.NONE);
				tableContainer.setLayout(new GridLayout(1, false));
				GridData tableContainerData = new GridData(SWT.FILL, SWT.CENTER, true, false);
				tableContainerData.heightHint = 120; // Fixed height for table
				tableContainer.setLayoutData(tableContainerData);

				// Create table viewer
				TableViewer tableViewer = new TableViewer(tableContainer, SWT.BORDER | SWT.FULL_SELECTION);
				Table table = tableViewer.getTable();
				table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
				table.setHeaderVisible(true);
				table.setLinesVisible(true);

				// Create columns
				TableColumn nameColumn = new TableColumn(table, SWT.NONE);
				nameColumn.setText("이름");
				nameColumn.setWidth(150);

				TableColumn typeColumn = new TableColumn(table, SWT.NONE);
				typeColumn.setText("타입");
				typeColumn.setWidth(80);

				TableColumn pathColumn = new TableColumn(table, SWT.NONE);
				pathColumn.setText("경로");
				pathColumn.setWidth(250);

				// Set content and label providers
				tableViewer.setContentProvider(ArrayContentProvider.getInstance());
				tableViewer.setLabelProvider(new ITableLabelProvider() {
					@Override
					public Image getColumnImage(Object element, int columnIndex) {
						return null;
					}

					@Override
					public String getColumnText(Object element, int columnIndex) {
						if (element instanceof ChatTargetResourceItem) {
							ChatTargetResourceItem item = (ChatTargetResourceItem) element;
							switch (columnIndex) {
								case 0: return item.getName();
								case 1: return item.getType() == ChatTargetResourceItem.ResourceType.FILE ? "파일" : "폴더";
								case 2: return item.getRelativePath();
							}
						}
						return "";
					}

					@Override
					public void addListener(org.eclipse.jface.viewers.ILabelProviderListener listener) {}

					@Override
					public void dispose() {}

					@Override
					public boolean isLabelProperty(Object element, String property) {
						return false;
					}

					@Override
					public void removeListener(org.eclipse.jface.viewers.ILabelProviderListener listener) {}
				});

				// Set resource data
				tableViewer.setInput(resources.toArray());

				// Add selection listener for diff comparison
				tableViewer.addSelectionChangedListener(event -> {
					IStructuredSelection selection = (IStructuredSelection) event.getSelection();
					if (!selection.isEmpty()) {
						ChatTargetResourceItem selectedResource = (ChatTargetResourceItem) selection.getFirstElement();
						// Only handle file resources
						if (selectedResource.getType() == ChatTargetResourceItem.ResourceType.FILE) {
							updateComparisonWithResource(selectedResource);
						}
					}
				});
			}

			// Add default compare content
			Composite compareContent = (Composite) super.createContents(mainComposite);
			compareContent.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

			return mainComposite;
			
			********************/
		}

		private void updateComparisonWithResource(ChatTargetResourceItem selectedResource) {
			try {
				// Read the selected resource content
				IFile file = selectedResource.getProject().getFile(selectedResource.getRelativePath());
				if (file.exists()) {
					String content = readFileContent(file);

					// Handle selection range if specified
					if (selectedResource.getSelectionStart() != null && selectedResource.getSelectionEnd() != null) {
						int start = selectedResource.getSelectionStart();
						int end = selectedResource.getSelectionEnd();
						if (start >= 0 && end <= content.length() && start < end) {
							content = content.substring(start, end);
						}
					}

					// Update the left side of comparison
					String fileName = selectedResource.getName();
					if (selectedResource.getSelectionStart() != null && selectedResource.getSelectionEnd() != null) {
						fileName += " (선택영역: " + selectedResource.getSelectionStart() + "-" + selectedResource.getSelectionEnd() + ")";
					}

					// Update the comparison using the new method
					updateLeftContent(fileName, content);
				}
			} catch (Exception e) {
				logger.error("Error updating comparison with resource: " + selectedResource.getName(), e);
			}
		}

		private String readFileContent(IFile file) throws Exception {
			StringBuilder content = new StringBuilder();
			try (InputStream is = file.getContents();
				 BufferedReader reader = new BufferedReader(new InputStreamReader(is, file.getCharset()))) {
				String line;
				while ((line = reader.readLine()) != null) {
					content.append(line).append("\n");
				}
			}
			return content.toString();
		}

		public void updateLeftContent(String fileName, String content) {
			// Update the left side content
			String defaultCharset = StandardCharsets.UTF_8.name();
			left = new CompareItem(fileName, content, true, defaultCharset);

			// Update compare configuration labels
			CompareConfiguration config = getCompareConfiguration();
			config.setLeftLabel(left.getName());

			// Open new comparison dialog with updated content
			PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
				try {
					// Defensive checks before creating comparison
					if (left == null || right == null) {
						logger.warn("Cannot create comparison - null elements detected");
						return;
					}

					// Create new comparison input with error handling
					CodeCompareEditorInput newInput = new CodeCompareEditorInput(getTitle(), left, right);

					// Try to open the comparison dialog
					CompareUI.openCompareDialog(newInput);
					logger.debug("Opened new comparison dialog with: {}", fileName);
				} catch (Exception ex) {
					logger.error("Error opening new comparison dialog", ex);

					// Show error message to user
					PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
						try {
							MessageDialog.openError(
								PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
								"Comparison Error",
								"Failed to open comparison dialog. The content may not be available after Eclipse restart."
							);
						} catch (Exception msgEx) {
							logger.error("Failed to show error dialog", msgEx);
						}
					});
				}
			});

			logger.debug("Updated comparison left side to: {}", fileName);
		}

		private boolean isInEditorMode() {
			try {
				return getContainer() != null &&
					   getContainer().getClass().getSimpleName().toLowerCase().contains("editor");
			} catch (Exception e) {
				return false;
			}
		}

		@Override
		public boolean equals(Object obj) {
			if (this == obj) return true;
			if (obj == null || getClass() != obj.getClass()) return false;
			CodeCompareEditorInput that = (CodeCompareEditorInput) obj;
			return uniqueId.equals(that.uniqueId);
		}

		@Override
		public int hashCode() {
			return uniqueId.hashCode();
		}

		@Override
		public String getName() {
			// Return unique name for each instance to prevent caching issues
			return title + " [" + uniqueId.substring(0, 8) + "]";
		}
	}

	private class AddResourceByPathFunction extends BrowserFunction {
		public AddResourceByPathFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length > 0 && arguments[0] instanceof String) {
				String resourcePath = (String) arguments[0];

				Display.getDefault().asyncExec(() -> {
					try {
						// Find the resource by path
						IWorkspaceRoot root = org.eclipse.core.resources.ResourcesPlugin.getWorkspace().getRoot();
						IResource resource = root.findMember(resourcePath);

						if (resource != null) {
							// Skip projects
							if (resource instanceof org.eclipse.core.resources.IProject) {
								logger.debug("Cannot add project to resource list: " + resourcePath);
								return;
							}

							if (resource instanceof IFile) {
								IFile file = (IFile) resource;

								// Create ChatTargetResourceItem for file
								ChatTargetResourceItem resourceItem = new ChatTargetResourceItem(
									file.getName(),
									file.getProjectRelativePath().toString(),
									file.getLocation().toString(),
									file.getProject(),
									ChatTargetResourceItem.ResourceType.FILE,
									null, // No selection start
									null  // No selection end
								);

								// Add to repository
								ChatTargetResourceRepository.getInstance().addResource(resourceItem);
								logger.debug("Added file resource from path: " + resourcePath);

							} else if (resource instanceof org.eclipse.core.resources.IFolder) {
								org.eclipse.core.resources.IFolder folder = (org.eclipse.core.resources.IFolder) resource;

								// Create ChatTargetResourceItem for folder
								ChatTargetResourceItem resourceItem = new ChatTargetResourceItem(
									folder.getName(),
									folder.getProjectRelativePath().toString(),
									folder.getLocation().toString(),
									folder.getProject(),
									ChatTargetResourceItem.ResourceType.DIRECTORY,
									null, // No selection start
									null  // No selection end
								);

								// Add to repository
								ChatTargetResourceRepository.getInstance().addResource(resourceItem);
								logger.debug("Added folder resource from path: " + resourcePath);
							} else {
								logger.warn("Resource type not supported: " + resourcePath);
							}
						} else {
							logger.warn("Resource not found: " + resourcePath);
						}
					} catch (Exception e) {
						logger.error("Error adding resource by path: " + resourcePath, e);
					}
				});
			}
			return null;
		}
	}

	private class OpenFileInEditorFunction extends BrowserFunction {
		public OpenFileInEditorFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length > 0 && arguments[0] instanceof String) {
				String resourcePath = (String) arguments[0];

				Display.getDefault().asyncExec(() -> {
					try {
						// Find the resource by path
						IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
						IResource resource = root.findMember(resourcePath);

						if (resource != null) {
							// Skip projects
							if (resource instanceof org.eclipse.core.resources.IProject) {
								logger.debug("Cannot open project in editor: " + resourcePath);
								return;
							}

							if (resource instanceof IFile) {
								IFile file = (IFile) resource;

								// Open file in editor
								IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
								IDE.openEditor(page, file);

								logger.debug("Opened file in editor: " + resourcePath);
							} else if (resource instanceof org.eclipse.core.resources.IFolder) {
								logger.debug("Cannot open folder in editor, skipping: " + resourcePath);
							} else {
								logger.warn("Resource type not supported for editing: " + resourcePath);
							}
						} else {
							logger.warn("Resource not found: " + resourcePath);
						}
					} catch (Exception e) {
						logger.error("Error opening file in editor: " + resourcePath, e);
					}
				});
			}
			return null;
		}
	}

	private class ClearChatKeepSessionFunction extends BrowserFunction {
		public ClearChatKeepSessionFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			Display.getDefault().asyncExec(() -> {
				try {
					// Clear chat state but keep session ID
					currentAiMessage = new StringBuilder();
					turnId = null;

					// Clear input field
					if (inputArea != null && !inputArea.isDisposed()) {
						inputArea.setText("");
					}

					// Clear browser chat content immediately
					browser.execute("clearChat();");
					browser.execute("showWelcomeMessage();");

					// Reset connection status
					onConnectionStatusChanged(false);

					// Disconnect and wait before reconnecting with existing session
					if (websocketManager != null) {
						websocketManager.disconnect();
						// Note: No clearSession() call - keep existing session ID
						logger.info("WebSocket disconnected, will reconnect with existing session");
					}

					// Wait for disconnect to complete before reconnecting
					Display.getDefault().timerExec(500, () -> {
						if (websocketManager != null) {
							websocketManager.connect();
							logger.info("WebSocket reconnecting with existing session after chat clear");
						}
					});

					logger.info("Chat cleared with existing session, reconnection scheduled");
				} catch (Exception e) {
					logger.error("Error clearing chat with keep session", e);
				}
			});
			return null;
		}
	}

	private class SendMessageFunction extends BrowserFunction {
		public SendMessageFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			Display.getDefault().asyncExec(() -> {
				try {
					// Get message from SWT input area
					String message = inputArea.getText().trim();
					
					if (!message.isEmpty() && isInputEnabled) {
						// Clear SWT input area
						inputArea.setText("");

						// Handle the message
						handleSendMessage(message);
						logger.debug("Message sent from status area button: " + message);
					}
				} catch (Exception e) {
					logger.error("Error sending message from status area button", e);
				}
			});
			return null;
		}
	}

	private class OpenSettingsFunction extends BrowserFunction {
		public OpenSettingsFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			Display.getDefault().asyncExec(() -> {
				try {
					// Open DAVIS preference page
					PreferencesUtil.createPreferenceDialogOn(
						PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
						"com.skax.davis.ui.preference.DavisPreferencePage",
						null,
						null
					).open();
					logger.debug("Settings dialog opened");
				} catch (Exception e) {
					logger.error("Error opening settings dialog", e);
				}
			});
			return null;
		}
	}

	private class RetryConnectionFunction extends BrowserFunction {
		public RetryConnectionFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			Display.getDefault().asyncExec(() -> {
				try {
					if (websocketManager != null) {
						// Reset reconnection attempts to allow retry
						websocketManager.resetReconnectAttempts();

						// Attempt connection
						if (!websocketManager.isConnected()) {
							websocketManager.connectManually();
							logger.info("Manual reconnection attempt initiated from overlay");
						} else {
							// Already connected, hide overlay
							this.getBrowser().execute("hideConnectionFailedOverlay();");
							logger.info("Connection already established, hiding overlay");
						}
					}
				} catch (Exception e) {
					logger.error("Error during manual reconnection attempt", e);
					// Show error in overlay
					String errorMsg = "재연결에 실패했습니다. Agent 상태를 확인해주세요.";
					this.getBrowser().execute("updateOverlayMessage('" + escapeForJavaScript(errorMsg) + "');");
				}
			});
			return null;
		}
	}

	private class OpenResourceManagementFunction extends BrowserFunction {
		public OpenResourceManagementFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			Display.getDefault().asyncExec(() -> {
				try {
					// 웹 기반 리소스 관리 팝업을 브라우저에서 직접 열기
					browser.execute("showResourcePopup();");
				} catch (Exception e) {
					logger.error("Error opening resource management popup", e);
				}
			});
			return null;
		}
	}

	private class GetResourceListFunction extends BrowserFunction {
		public GetResourceListFunction(Browser browser, String name) {
			super(browser, name);
		}
		@Override
		public Object function(Object[] arguments) {
			try {
				// JSON 형태로 리소스 목록 반환
				ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();
				List<ChatTargetResourceItem> resources = repository.getAllResources();

				StringBuilder jsonBuilder = new StringBuilder();
				jsonBuilder.append("[");

				for (int i = 0; i < resources.size(); i++) {
					ChatTargetResourceItem item = resources.get(i);
					if (i > 0) jsonBuilder.append(",");

					jsonBuilder.append("{");
					jsonBuilder.append("\"name\":\"").append(escapeJson(item.getName())).append("\",");
					jsonBuilder.append("\"type\":\"").append(item.getType().toString()).append("\",");
					jsonBuilder.append("\"relativePath\":\"").append(escapeJson(item.getRelativePath())).append("\",");
					jsonBuilder.append("\"absolutePath\":\"").append(escapeJson(item.getAbsolutePath())).append("\",");
					jsonBuilder.append("\"projectName\":\"").append(item.getProject() != null ? escapeJson(item.getProject().getName()) : "").append("\",");
					jsonBuilder.append("\"selectionStart\":").append(item.getSelectionStart() != null ? item.getSelectionStart() : "null").append(",");
					jsonBuilder.append("\"selectionEnd\":").append(item.getSelectionEnd() != null ? item.getSelectionEnd() : "null");
					jsonBuilder.append("}");
				}

				jsonBuilder.append("]");
				return jsonBuilder.toString();
			} catch (Exception e) {
				logger.error("Error getting resource list", e);
				return "[]";
			}
		}
	}

	private class RemoveResourceFunction extends BrowserFunction {
		public RemoveResourceFunction(Browser browser, String name) {
			super(browser, name);
		}
		@Override
		public Object function(Object[] arguments) {
			try {
				if (arguments.length > 0 && arguments[0] instanceof String) {
					String resourceJson = (String) arguments[0];
					// 간단한 JSON 파싱 대신 absolutePath로 리소스 찾기
					ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();
					List<ChatTargetResourceItem> resources = repository.getAllResources();

					// JSON에서 absolutePath 추출
					String absolutePath = extractJsonValue(resourceJson, "absolutePath");

					for (ChatTargetResourceItem item : resources) {
						if (item.getAbsolutePath().equals(absolutePath)) {
							repository.removeResource(item);
							logger.debug("Removed resource: {}", absolutePath);
							return true;
						}
					}
				}
				return false;
			} catch (Exception e) {
				logger.error("Error removing resource", e);
				return false;
			}
		}
	}

	private class ClearAllResourceListFunction extends BrowserFunction {
		public ClearAllResourceListFunction(Browser browser, String name) {
			super(browser, name);
		}
		@Override
		public Object function(Object[] arguments) {
			try {
				ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();
				repository.clearAllResources();
				logger.debug("Cleared all resources");
				return true;
			} catch (Exception e) {
				logger.error("Error clearing all resources", e);
				return false;
			}
		}
	}

	private String escapeJson(String text) {
		if (text == null) return "";
		return text.replace("\\", "\\\\")
				   .replace("\"", "\\\"")
				   .replace("\n", "\\n")
				   .replace("\r", "\\r")
				   .replace("\t", "\\t");
	}

	private String extractJsonValue(String json, String key) {
		String keyPattern = "\"" + key + "\":\"";
		int startIndex = json.indexOf(keyPattern);
		if (startIndex == -1) return "";

		startIndex += keyPattern.length();
		int endIndex = json.indexOf("\"", startIndex);
		if (endIndex == -1) return "";

		return json.substring(startIndex, endIndex);
	}

	private class ConsoleLogFunction extends BrowserFunction {
		public ConsoleLogFunction(Browser browser, String name) {
			super(browser, name);
		}
		@Override
		public Object function(Object[] arguments) {
			try {
				if (arguments.length > 0) {
					String level = "INFO";
					String message = "";

					if (arguments.length >= 2) {
						level = arguments[0] != null ? arguments[0].toString() : "INFO";
						message = arguments[1] != null ? arguments[1].toString() : "";
					} else {
						message = arguments[0] != null ? arguments[0].toString() : "";
					}

					// Eclipse 로거를 통해 출력
					switch (level.toUpperCase()) {
						case "ERROR":
							logger.error("[Browser] {}", message);
							break;
						case "WARN":
						case "WARNING":
							logger.warn("[Browser] {}", message);
							break;
						case "DEBUG":
							logger.debug("[Browser] {}", message);
							break;
						default:
							logger.info("[Browser] {}", message);
							break;
					}
				}
				return null;
			} catch (Exception e) {
				logger.error("Error in console log function", e);
				return null;
			}
		}
	}


	/*************************************************************************************
	 *
	 * Resource Repository Event Listeners
	 *
	 ************************************************************************************/

	@Override
	public void onResourceAdded(ChatTargetResourceItem resource) {
		logger.debug("Resource added: {}", resource.getName());
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				// 파일 버튼 상태 업데이트
				this.browser.execute("updateFileButtonStateFromBackend();");
				// 리소스 팝업이 열려있다면 목록 새로고침
				this.browser.execute("refreshResourcePopupIfOpen();");
			}
		}, this.browser);
	}

	@Override
	public void onResourceRemoved(ChatTargetResourceItem resource) {
		logger.debug("Resource removed: {}", resource.getName());
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				// 파일 버튼 상태 업데이트
				this.browser.execute("updateFileButtonStateFromBackend();");
				// 리소스 팝업이 열려있다면 목록 새로고침
				this.browser.execute("refreshResourcePopupIfOpen();");
			}
		}, this.browser);
	}

	@Override
	public void onResourcesCleared() {
		logger.debug("All resources cleared");
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				// 파일 버튼 상태 업데이트
				this.browser.execute("updateFileButtonStateFromBackend();");
				// 리소스 팝업이 열려있다면 목록 새로고침
				this.browser.execute("refreshResourcePopupIfOpen();");
			}
		}, this.browser);
	}

	/**
	 * Schedule cancel button to appear after delay
	 */
	private void scheduleCancelButton() {
		if (this.currentStreamId == null) {
			return;
		}

		// Cancel any existing timer first
		cancelButtonTimerCancel();

		final String streamIdAtSchedule = this.currentStreamId;

		// Create new timer task
		this.cancelButtonTimer = () -> {
			// Mark timer as no longer active
			this.cancelButtonTimerActive = false;

			// Only show if still the same stream and not finished
			if (streamIdAtSchedule != null && streamIdAtSchedule.equals(this.currentStreamId)) {
				showCancelButton();
			}
			// Clear timer reference after execution
			this.cancelButtonTimer = null;
		};

		// Mark timer as active
		this.cancelButtonTimerActive = true;

		// Schedule to show cancel button after CANCEL_BUTTON_DELAY (20 seconds)
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			// Double-check timer is still active before scheduling
			if (this.cancelButtonTimerActive && this.cancelButtonTimer != null) {
				Display.getDefault().timerExec((int) CANCEL_BUTTON_DELAY, this.cancelButtonTimer);
			}
		}, this.browser);
	}

	/**
	 * Cancel the scheduled cancel button timer
	 */
	private void cancelButtonTimerCancel() {
		// Mark timer as inactive first
		this.cancelButtonTimerActive = false;

		// Only attempt to cancel if timer reference exists
		if (this.cancelButtonTimer != null) {
			final Runnable timerToCancel = this.cancelButtonTimer;
			this.cancelButtonTimer = null;

			// Cancel the timer by removing it from the display queue
			// This is safe even if the timer already executed
			SwtUtils.invokeOnDisplayThreadAsync(() -> {
				try {
					Display.getDefault().timerExec(-1, timerToCancel);
				} catch (Exception e) {
					// Ignore - timer might have already executed
					logger.debug("Timer cancellation ignored (likely already executed): {}", e.getMessage());
				}
			}, this.browser);
		}
	}

	/**
	 * Show cancel button in status area
	 */
	private void showCancelButton() {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("showCancelButton();");
			}
		}, this.browser);
	}

	/**
	 * Hide cancel button from status area
	 */
	private void hideCancelButton() {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("hideCancelButton();");
			}
		}, this.browser);
	}

	/**
	 * Browser function to handle cancel button click
	 */
	private class CancelStreamFunction extends BrowserFunction {
		public CancelStreamFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			Display.getDefault().asyncExec(() -> {
				try {
					if (websocketManager != null && currentStreamId != null) {
						logger.info("Cancelling stream: " + currentStreamId);
						websocketManager.sendStreamCancel(currentStreamId);

						// Cancel timer, hide cancel button immediately
						cancelButtonTimerCancel();
						hideCancelButton();

						// Clear current stream
						currentStreamId = null;
					}
				} catch (Exception e) {
					logger.error("Error cancelling stream", e);
				}
			});
			return null;
		}
	}

	/**
	 * Browser function to handle New File creation wizard
	 */
	private class ShowNewFileWizardFunction extends BrowserFunction {
		public ShowNewFileWizardFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length > 0 && arguments[0] instanceof String) {
				String codeContent = (String) arguments[0];
				String language = null;

				// Check if language parameter is provided
				if (arguments.length > 1 && arguments[1] instanceof String) {
					language = (String) arguments[1];
				}
				final String langType = language;
				Display.getDefault().asyncExec(() -> {
					try {
						// Get charset from current file if available, otherwise project charset
						IFile currentFile = getCurrentFile();
						String charset = getCharsetForFile(currentFile);

						// Determine file extension from language or use .source as fallback
						String extension = getExtensionFromLanguage(langType);

						// 🆕 Java 파일이고 USE_NEW_CLASS_WIZARD가 true이면 New Class Wizard 사용
						if (USE_NEW_CLASS_WIZARD && ".java".equals(extension)) {
							showNewClassWizard(codeContent, charset);
							return;
						}

						// 기존 방식: New File Wizard 사용
						// Create a custom new file wizard that can access the created file
						CustomNewFileWizard customWizard = new CustomNewFileWizard(codeContent, charset, extension);
						customWizard.init(PlatformUI.getWorkbench(), new StructuredSelection());

						WizardDialog dialog = new WizardDialog(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							customWizard
						);

						// Open the wizard dialog
						if (dialog.open() == Window.OK) {
							// Wait a moment for file creation to complete
							try {
								Thread.sleep(100);  // Short delay to ensure file creation
							} catch (InterruptedException e) {
								Thread.currentThread().interrupt();
							}

							IFile createdFile = customWizard.getCreatedFile();
							logger.debug("Created file from wizard: {}", createdFile != null ? createdFile.getFullPath() : "null");

							if (createdFile != null) {
								// Refresh the file to ensure it exists
								try {
									createdFile.refreshLocal(IResource.DEPTH_ZERO, null);
								} catch (CoreException e) {
									logger.debug("Could not refresh file: {}", e.getMessage());
								}

								if (createdFile.exists()) {
									// File was created and content was written successfully
									logger.info("Successfully created new file with content: {}", createdFile.getFullPath());

									// Open the file in editor (no success dialog, just open the file)
									try {
										IDE.openEditor(
											PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage(),
											createdFile
										);
									} catch (Exception e) {
										logger.warn("Could not open created file in editor: {}", e.getMessage());
									}
								} else {
									logger.warn("File was created by wizard but does not exist: {}", createdFile.getFullPath());
									showFallbackDialog(codeContent);
								}
							} else {
								logger.warn("CustomNewFileWizard did not return a created file");
								showFallbackDialog(codeContent);
							}
						}
					} catch (Exception e) {
						logger.error("Error showing new file wizard", e);
						MessageDialog.openError(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							"New File Wizard Error",
							"Failed to open new file wizard: " + e.getMessage()
						);
					}
				});
			}
			return null;
		}
	}

	/**
	 * Show fallback dialog when automatic file content writing fails
	 */
	private void showFallbackDialog(String codeContent) {
		// Fallback: copy to clipboard
		Display display = Display.getCurrent();
		if (display == null) display = Display.getDefault();

		Clipboard clipboard = new Clipboard(display);
		clipboard.setContents(
			new Object[] { codeContent },
			new Transfer[] { TextTransfer.getInstance() }
		);
		clipboard.dispose();

		MessageDialog.openInformation(
			PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
			"새 파일 생성",
			"새 파일이 생성되었으나. 내용이 자동으로 저장되지 못했습니다.\n" +
			"클립보드로 자동 복사해 두었으니, 붙여넣기(Ctrl+V)로 새파일에 내용을 저장하세요."
		);
	}

	/**
	 * Show New Class Wizard for Java files
	 * (Used when USE_NEW_CLASS_WIZARD is true)
	 */
	private void showNewClassWizard(String codeContent, String charset) {
		logger.info("Opening New Class Wizard for Java file (USE_NEW_CLASS_WIZARD=true)");

		try {
			// AI 생성 코드에서 클래스명과 패키지명 추출
			String className = extractClassNameFromCode(codeContent);
			if (className == null || className.isEmpty()) {
				className = "NewClass";
			}
			logger.debug("Extracted class name: {}", className);

			String packageName = extractPackageNameFromCode(codeContent);
			logger.debug("Extracted package name: {}", packageName);

			// 현재 선택된 컨텍스트 가져오기
			IStructuredSelection selection = getCurrentSelection();

			// CustomNewClassWizard 생성
			CustomNewClassWizard classWizard = new CustomNewClassWizard(
				codeContent,
				charset,
				className,
				packageName
			);
			classWizard.init(PlatformUI.getWorkbench(), selection);

			// Wizard Dialog 열기
			WizardDialog dialog = new WizardDialog(
				PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
				classWizard
			);

			if (dialog.open() == Window.OK) {
				// 생성된 파일 가져오기
				IFile createdFile = classWizard.getCreatedFile();
				if (createdFile != null && createdFile.exists()) {
					logger.info("Successfully created Java class: {}", createdFile.getFullPath());

					// 에디터에서 열기
					try {
						IDE.openEditor(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage(),
							createdFile
						);
					} catch (Exception e) {
						logger.warn("Could not open created file in editor: {}", e.getMessage());
					}
				} else {
					logger.warn("Java class wizard completed but file not found");
					showFallbackDialog(codeContent);
				}
			}

		} catch (Exception e) {
			logger.error("Error showing new class wizard", e);
			MessageDialog.openError(
				PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
				"New Class Wizard Error",
				"Failed to open new class wizard: " + e.getMessage()
			);
		}
	}

	/**
	 * Get file extension from language tag (simple mapping + .source fallback)
	 */
	private String getExtensionFromLanguage(String langType) {
		if (langType == null || langType.trim().isEmpty()) {
			logger.debug("No langType provided, using .source extension");
			return ".source";
		}

		String normalizedLanguage = langType.toLowerCase().trim();

		// Simple language to extension mapping
		switch (normalizedLanguage) {
			case "java": return ".java";
			case "python":
			case "py": return ".py";
			case "javascript":
			case "js": return ".js";
			case "typescript":
			case "ts": return ".ts";
			case "html": return ".html";
			case "css": return ".css";
			case "json": return ".json";
			case "xml": return ".xml";
			case "sql": return ".sql";
			case "shell":
			case "bash": return ".sh";
			case "yaml":
			case "yml": return ".yml";
			case "c": return ".c";
			case "cpp":
			case "c++": return ".cpp";
			case "go": return ".go";
			case "rust": return ".rs";
			case "php": return ".php";
			default:
				logger.debug("Unknown langType '{}', using .source extension", langType);
				return ".source";
		}
	}

	/**
	 * Infer file extension from code content (deprecated - keeping for backward compatibility)
	 */
	private String inferFileExtension(String codeContent) {
		if (codeContent == null || codeContent.trim().isEmpty()) {
			return ".txt";
		}

		String content = codeContent.trim().toLowerCase();

		// Java
		if (content.contains("public class ") || content.contains("package ") ||
			content.contains("import java.") || content.contains("@override")) {
			return ".java";
		}

		// Python
		if (content.contains("def ") || content.contains("import ") ||
			content.contains("from ") || content.contains("__init__")) {
			return ".py";
		}

		// JavaScript/TypeScript
		if (content.contains("function ") || content.contains("const ") ||
			content.contains("let ") || content.contains("var ") ||
			content.contains("=>") || content.contains("console.log")) {
			if (content.contains("interface ") || content.contains("type ") ||
				content.contains(": string") || content.contains(": number")) {
				return ".ts";
			}
			return ".js";
		}

		// HTML
		if (content.contains("<html") || content.contains("<!doctype") ||
			content.contains("<div") || content.contains("<head")) {
			return ".html";
		}

		// CSS
		if (content.contains("{") && content.contains("}") &&
			(content.contains("color:") || content.contains("margin:") ||
			 content.contains("padding:") || content.contains("#") || content.contains("."))) {
			return ".css";
		}

		// JSON
		if (content.startsWith("{") && content.endsWith("}") ||
			content.startsWith("[") && content.endsWith("]")) {
			return ".json";
		}

		// XML
		if (content.contains("<?xml") || (content.contains("<") && content.contains("/>"))) {
			return ".xml";
		}

		// SQL
		if (content.contains("select ") || content.contains("insert ") ||
			content.contains("update ") || content.contains("create table")) {
			return ".sql";
		}

		// Shell script
		if (content.startsWith("#!/bin/bash") || content.startsWith("#!/bin/sh") ||
			content.contains("echo ") || content.contains("grep ")) {
			return ".sh";
		}

		// Default to .txt if no pattern matches
		return ".txt";
	}

	/**
	 * Extract class name from AI-generated Java code
	 */
	private String extractClassNameFromCode(String code) {
		if (code == null || code.trim().isEmpty()) {
			return null;
		}

		// Regex: public class ClassName
		// Also handles: abstract class, final class, or just class
		Pattern pattern = Pattern.compile(
			"(?:public\\s+)?(?:abstract\\s+)?(?:final\\s+)?(?:class|interface|enum)\\s+(\\w+)"
		);
		Matcher matcher = pattern.matcher(code);
		if (matcher.find()) {
			String className = matcher.group(1);
			logger.debug("Extracted class name from code: {}", className);
			return className;
		}

		logger.debug("Could not extract class name from code");
		return null;
	}

	/**
	 * Extract package name from AI-generated Java code
	 */
	private String extractPackageNameFromCode(String code) {
		if (code == null || code.trim().isEmpty()) {
			return null;
		}

		// Regex: package com.example.foo;
		Pattern pattern = Pattern.compile("package\\s+([\\w.]+)\\s*;");
		Matcher matcher = pattern.matcher(code);
		if (matcher.find()) {
			String packageName = matcher.group(1);
			logger.debug("Extracted package name from code: {}", packageName);
			return packageName;
		}

		logger.debug("Could not extract package name from code");
		return null;
	}

	/**
	 * Get current selection in workspace
	 */
	private IStructuredSelection getCurrentSelection() {
		try {
			IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
			if (window != null) {
				ISelectionService service = window.getSelectionService();
				ISelection selection = service.getSelection();
				if (selection instanceof IStructuredSelection) {
					return (IStructuredSelection) selection;
				}
			}
		} catch (Exception e) {
			logger.debug("Could not get current selection: {}", e.getMessage());
		}
		return new StructuredSelection();
	}

	/**
	 * Custom New Class Wizard for creating Java classes with AI-generated content
	 */
	private class CustomNewClassWizard extends Wizard {
		private final String codeContent;
		private final String charset;
		private final String initialClassName;
		private final String initialPackageName;

		private NewClassWizardPage page;
		private IStructuredSelection selection;
		private IFile createdFile;

		public CustomNewClassWizard(String codeContent, String charset,
		                            String className, String packageName) {
			this.codeContent = codeContent;
			this.charset = charset;
			this.initialClassName = className;
			this.initialPackageName = packageName;

			setWindowTitle("New Java Class");
			setNeedsProgressMonitor(true);
		}

		public void init(IWorkbench workbench, IStructuredSelection selection) {
			this.selection = selection;
		}

		@Override
		public void addPages() {
			page = new NewClassWizardPage();
			page.init(selection);

			// 초기 클래스명 설정
			if (initialClassName != null && !initialClassName.isEmpty()) {
				page.setTypeName(initialClassName, true);
			}

			// Package 설정 (가능한 경우)
			if (initialPackageName != null && !initialPackageName.isEmpty()) {
				try {
					// Selection에서 Java project 찾기
					IJavaProject javaProject = getJavaProjectFromSelection();
					if (javaProject != null && javaProject.exists()) {
						// Source folder 찾기
						IPackageFragmentRoot sourceRoot = getSourceFolderFromSelection(javaProject);
						if (sourceRoot != null) {
							page.setPackageFragmentRoot(sourceRoot, true);

							// Package fragment 설정
							IPackageFragment pkg = sourceRoot.getPackageFragment(initialPackageName);
							page.setPackageFragment(pkg, true);
						}
					}
				} catch (Exception e) {
					logger.debug("Could not set initial package: {}", e.getMessage());
				}
			}

			addPage(page);
		}

		@Override
		public boolean performFinish() {
			try {
				// CompilationUnit 생성
				page.createType(new NullProgressMonitor());

				// 생성된 Type 가져오기
				IType createdType = page.getCreatedType();

				if (createdType != null) {
					ICompilationUnit cu = createdType.getCompilationUnit();

					// AI 생성 코드로 내용 교체
					replaceGeneratedContent(cu);

					// IFile 가져오기
					createdFile = (IFile) cu.getResource();
					if (createdFile != null) {
						createdFile.refreshLocal(IResource.DEPTH_ZERO, new NullProgressMonitor());
					}

					logger.info("Java class created: {}", createdFile != null ? createdFile.getFullPath() : "null");
					return true;
				}

			} catch (CoreException e) {
				logger.error("Failed to create Java class", e);
				MessageDialog.openError(
					getShell(),
					"Create Class Failed",
					"Could not create Java class: " + e.getMessage()
				);
			} catch (InterruptedException e) {
				logger.error("Java class creation was interrupted", e);
				Thread.currentThread().interrupt();
			}

			return false;
		}

		/**
		 * Replace generated stub with AI-generated code
		 */
		private void replaceGeneratedContent(ICompilationUnit cu) {
			try {
				// AI 생성 코드로 전체 교체
				cu.getBuffer().setContents(codeContent);

				// Save
				cu.save(new NullProgressMonitor(), false);

				logger.debug("Replaced compilation unit content with AI-generated code");

			} catch (JavaModelException e) {
				logger.error("Failed to replace content", e);
			}
		}

		public IFile getCreatedFile() {
			return createdFile;
		}

		/**
		 * Get Java project from selection
		 */
		private IJavaProject getJavaProjectFromSelection() {
			if (selection == null || selection.isEmpty()) {
				return null;
			}

			Object firstElement = selection.getFirstElement();

			// IResource에서 project 추출
			if (firstElement instanceof IResource) {
				IProject project = ((IResource) firstElement).getProject();
				return JavaCore.create(project);
			}

			// IJavaProject 직접 반환
			if (firstElement instanceof IJavaProject) {
				return (IJavaProject) firstElement;
			}

			return null;
		}

		/**
		 * Get source folder from selection or project
		 */
		private IPackageFragmentRoot getSourceFolderFromSelection(IJavaProject javaProject) {
			try {
				// Selection에서 먼저 찾기
				if (selection != null && !selection.isEmpty()) {
					Object firstElement = selection.getFirstElement();
					if (firstElement instanceof IPackageFragmentRoot) {
						IPackageFragmentRoot root = (IPackageFragmentRoot) firstElement;
						if (root.getKind() == IPackageFragmentRoot.K_SOURCE) {
							return root;
						}
					}
				}

				// 프로젝트의 첫 번째 source folder 반환
				IPackageFragmentRoot[] roots = javaProject.getPackageFragmentRoots();
				for (IPackageFragmentRoot root : roots) {
					if (root.getKind() == IPackageFragmentRoot.K_SOURCE) {
						return root;
					}
				}
			} catch (JavaModelException e) {
				logger.debug("Could not get source folder: {}", e.getMessage());
			}

			return null;
		}
	}

	/**
	 * Custom New File Wizard that automatically writes content to the created file
	 */
	private class CustomNewFileWizard extends BasicNewFileResourceWizard {
		private final String codeContent;
		private final String charset;
		private final String extension;
		private IFile createdFile;

		public CustomNewFileWizard(String codeContent, String charset, String extension) {
			this.codeContent = codeContent;
			this.charset = charset;
			this.extension = extension;
		}

		@Override
		public void addPages() {
			super.addPages();

			// Set default filename with appropriate extension based on code content
			try {
				java.lang.reflect.Field mainPageField = BasicNewFileResourceWizard.class.getDeclaredField("mainPage");
				mainPageField.setAccessible(true);
				Object mainPage = mainPageField.get(this);

				if (mainPage != null) {
					// Use extension determined from language tag (or .source fallback)
					String defaultFileName = "NewFile" + this.extension;

					// Set the default filename
					java.lang.reflect.Method setFileNameMethod = mainPage.getClass().getMethod("setFileName", String.class);
					setFileNameMethod.invoke(mainPage, defaultFileName);

					logger.debug("Set default filename with extension from language: {}", defaultFileName);

					// Schedule text selection after the page is shown
					Display.getDefault().asyncExec(() -> {
						try {
							selectFileNameText(mainPage, "NewFile");
						} catch (Exception e) {
							logger.debug("Could not select filename text: {}", e.getMessage());
						}
					});
				}
			} catch (Exception e) {
				logger.debug("Could not set default filename: {}", e.getMessage());
			}
		}

		/**
		 * Select the filename part (without extension) in the text field
		 */
		private void selectFileNameText(Object mainPage, String baseFileName) throws Exception {
			// Access the filename text widget
			java.lang.reflect.Field resourceGroupField = mainPage.getClass().getDeclaredField("resourceGroup");
			resourceGroupField.setAccessible(true);
			Object resourceGroup = resourceGroupField.get(mainPage);

			if (resourceGroup != null) {
				// Get the text widget from resource group
				java.lang.reflect.Method getTextMethod = resourceGroup.getClass().getMethod("getText");
				Object textWidget = getTextMethod.invoke(resourceGroup);

				if (textWidget instanceof org.eclipse.swt.widgets.Text) {
					org.eclipse.swt.widgets.Text text = (org.eclipse.swt.widgets.Text) textWidget;

					// Select only the filename part (excluding extension)
					text.setSelection(0, baseFileName.length());
					text.setFocus();

					logger.debug("Selected filename text: {}", baseFileName);
				}
			}
		}

		@Override
		public boolean performFinish() {
			boolean result = super.performFinish();
			if (result) {
				// Try to get the created file and write content to it
				try {
					// Access the main page to get the created file
					java.lang.reflect.Field mainPageField = BasicNewFileResourceWizard.class.getDeclaredField("mainPage");
					mainPageField.setAccessible(true);
					Object mainPage = mainPageField.get(this);

					if (mainPage != null && mainPage instanceof org.eclipse.ui.dialogs.WizardNewFileCreationPage) {
						org.eclipse.ui.dialogs.WizardNewFileCreationPage page = (org.eclipse.ui.dialogs.WizardNewFileCreationPage) mainPage;

						// Try multiple methods to get the created file
						createdFile = tryGetCreatedFile(page);

						if (createdFile != null) {
							// Write content to the file
							if (codeContent != null && !codeContent.trim().isEmpty()) {
								ByteArrayInputStream inputStream = new ByteArrayInputStream(
									codeContent.getBytes(Charset.forName(charset))
								);

								if (createdFile.exists()) {
									createdFile.setContents(inputStream, true, true, null);
								} else {
									createdFile.create(inputStream, true, null);
								}

								// Set the file's charset to match what we used for encoding
								try {
									createdFile.setCharset(charset, null);
									logger.debug("Set charset {} for newly created file: {}", charset, createdFile.getFullPath());
								} catch (CoreException e) {
									logger.debug("Could not set charset for file, will use project default: {}", e.getMessage());
								}
							}
						}
					}
				} catch (Exception e) {
					// If reflection fails, try alternative method or just continue
					Logger logger = LoggerFactory.getLogger(CustomNewFileWizard.class);
					logger.debug("Could not write content to file via reflection: {}", e.getMessage());
				}
			}
			return result;
		}

		/**
		 * Try multiple methods to get the created file from WizardNewFileCreationPage
		 */
		private IFile tryGetCreatedFile(org.eclipse.ui.dialogs.WizardNewFileCreationPage page) {
			// Method 1: Try to construct file path manually (most reliable)
			try {
				// Get container path and filename from the page
				org.eclipse.core.runtime.IPath containerPath = page.getContainerFullPath();
				String fileName = page.getFileName();

				if (containerPath != null && fileName != null) {
					IPath filePath = containerPath.append(fileName);
					IFile file = ResourcesPlugin.getWorkspace().getRoot().getFile(filePath);

					if (file != null) {
						logger.debug("Constructed file path: {}", file.getFullPath());
						return file;
					}
				}
			} catch (Exception e) {
				logger.debug("Could not construct file path: {}", e.getMessage());
			}

			// Method 2: Try to access internal file handle field
			try {
				java.lang.reflect.Field fileField = org.eclipse.ui.dialogs.WizardNewFileCreationPage.class.getDeclaredField("newFileHandle");
				fileField.setAccessible(true);
				Object fileHandle = fileField.get(page);

				if (fileHandle instanceof IFile) {
					logger.debug("Got file via newFileHandle field: {}", ((IFile) fileHandle).getFullPath());
					return (IFile) fileHandle;
				}
			} catch (Exception e) {
				logger.debug("Could not access newFileHandle field: {}", e.getMessage());
			}

			logger.warn("Could not get created file from WizardNewFileCreationPage using any method");
			return null;
		}

		public IFile getCreatedFile() {
			return createdFile;
		}
	}

	/**
	 * Get the best charset for a given file, with proper fallback hierarchy
	 */
	private String getCharsetForFile(IFile file) {
		if (file != null) {
			try {
				// 1st priority: file's own charset
				return file.getCharset();
			} catch (CoreException e) {
				logger.debug("Could not get file charset, trying project: {}", e.getMessage());

				try {
					// 2nd priority: file's project charset
					return file.getProject().getDefaultCharset();
				} catch (CoreException e2) {
					logger.debug("Could not get project charset, using workspace: {}", e2.getMessage());
				}
			}
		}

		// 3rd priority: current project charset
		return getProjectCharset();
	}

	/**
	 * Get the charset of the current project or workspace default
	 */
	private String getProjectCharset() {
		try {
			// Try to get charset from current active editor's project
			IWorkbenchPage activePage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			if (activePage != null) {
				IEditorPart activeEditor = activePage.getActiveEditor();
				if (activeEditor != null) {
					IEditorInput editorInput = activeEditor.getEditorInput();
					if (editorInput instanceof FileEditorInput) {
						FileEditorInput fileInput = (FileEditorInput) editorInput;
						IFile file = fileInput.getFile();
						IProject project = file.getProject();
						if (project != null && project.exists()) {
							return project.getDefaultCharset();
						}
					}
				}
			}

			// Fallback to workspace default charset
			return ResourcesPlugin.getWorkspace().getRoot().getDefaultCharset();
		} catch (CoreException e) {
			logger.debug("Failed to get project charset, using UTF-8: {}", e.getMessage());
			return StandardCharsets.UTF_8.name();
		}
	}

	/**
	 * Get the current file from active editor
	 */
	private IFile getCurrentFile() {
		try {
			IWorkbenchPage activePage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			if (activePage != null) {
				IEditorPart activeEditor = activePage.getActiveEditor();
				if (activeEditor != null) {
					IEditorInput editorInput = activeEditor.getEditorInput();
					if (editorInput instanceof FileEditorInput) {
						FileEditorInput fileInput = (FileEditorInput) editorInput;
						return fileInput.getFile();
					}
				}
			}
		} catch (Exception e) {
			logger.debug("Failed to get current file: {}", e.getMessage());
		}
		return null;
	}

	/**
	 * Get the current project from active editor
	 */
	/*
	private IProject getCurrentProject() {
		try {
			IWorkbenchPage activePage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			if (activePage != null) {
				IEditorPart activeEditor = activePage.getActiveEditor();
				if (activeEditor != null) {
					IEditorInput editorInput = activeEditor.getEditorInput();
					if (editorInput instanceof FileEditorInput) {
						FileEditorInput fileInput = (FileEditorInput) editorInput;
						IFile file = fileInput.getFile();
						return file.getProject();
					}
				}
			}
		} catch (Exception e) {
			logger.debug("Failed to get current project: {}", e.getMessage());
		}
		return null;
	}
	*/
	
	// ResourceSelectionListener 구현
	@Override
	public void onResourceSelectionChanged(IResource resource, IFile file) {
		// UI 업데이트
		//updateSelectedResourceDisplay(resource);

		// 로그 출력
		if (resource != null) {
			logger.debug("Resource selection changed to: " + resource.getName());
		} else {
			logger.debug("Resource selection cleared");
		}
	}
	
	private void testView() {

		hideWelcomeMessage();
		
		/***************************************************
		 * 자동 전달 메시지 테스트 (NEW SPEC)
		 ***************************************************/

		// stream_start test
		String streamStartMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_start\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.962724+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"message\": \"stream started\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamStartMessage);

		try {
			Thread.sleep(500);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}

		// stream_chunk test 1
		String streamChunkMessage1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n# planner agent started\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage1);

		
		String toolCallMsg = "{\"kind\":\"chat\",\"action\":\"stream_chunk\",\"replyTo\":\"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\"data\":{\"messageType\":\"tool_call\",\"message\":\"file_search 실행 중...\",\"toolName\":\"file_search\",\"toolArgs\":{\"query\":\"BubbleSort.java\",\"max_results\":5},\"toolCallId\":\"ba9d849a-0a71-4dfa-ae6a-f3aa1cff4985\"},\"streamId\":\"3010c5d7841c462996691990c86d7128\",\"timestamp\":\"2025-10-01T02:02:29.049032+00:00\"}";
		this.websocketManager.testMessage(toolCallMsg);
		
		
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}
		
		
		String toolResultMsg = "{\"kind\":\"chat\",\"action\":\"stream_chunk\",\"replyTo\":\"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\"data\":{\"messageType\":\"tool_result\",\"message\":\"file_search completed\",\"toolName\":\"file_search\",\"result\":{\"content\":[\"검색 결과가 없습니다.\"]},\"toolCallId\":\"ba9d849a-0a71-4dfa-ae6a-f3aa1cff4985\",\"success\":true,\"error\":null},\"streamId\":\"3010c5d7841c462996691990c86d7128\",\"timestamp\":\"2025-10-01T02:02:29.051824+00:00\"}";
		this.websocketManager.testMessage(toolResultMsg);
		
		
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}
		
		
		// stream_chunk test msg1
		String streamChunkMessage_msg0 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n일단 하나 보시고,\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_msg0);
		
		
		// stream_chunk test codeblock1
		String streamChunkMessage_codeblock1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n```java\\npublic class TestCode {\\n private final int GO = 1; \\n}\\n ```\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_codeblock1);
		
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}
		
		// stream_chunk test code1
		String streamChunkMessage_code1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n코드 가이드 1\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_code1);

		
		
		
		// agent_task_start test
		String agentTaskStartMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\n" +
		"  \"timestamp\": \"2025-09-22T10:00:16.706540+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"agent_task_start\",\n" +
		"    \"message\": \"코드 분석 작업을 시작합니다...\",\n" +
		"    \"agentName\": \"code_analyzer\",\n" +
		"    \"taskDescription\": \"Java 소스코드 구조 분석 및 의존성 파악\",\n" +
		"    \"taskId\": \"task-3f9b9ea26ae5437a93ce61457cab654b\",\n" +
		"    \"taskParams\": {\n" +
		"      \"target_path\": \"src/main/java/nexbank/xyz\",\n" +
		"      \"analysis_depth\": \"deep\"\n" +
		"    }\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(agentTaskStartMessage);

		
		try {
			Thread.sleep(1000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}
		
		// agent_task_end test
		String agentTaskEndMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\n" +
		"  \"timestamp\": \"2025-09-22T10:00:18.450320+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"agent_task_end\",\n" +
		"    \"message\": \"코드 분석 작업이 완료되었습니다.\",\n" +
		"    \"agentName\": \"code_analyzer\",\n" +
		"    \"taskId\": \"task-3f9b9ea26ae5437a93ce61457cab654b\",\n" +
		"    \"result\": {\n" +
		"      \"analyzed_files\": 15,\n" +
		"      \"dependencies_found\": 8,\n" +
		"      \"issues_detected\": 2\n" +
		"    },\n" +
		"    \"success\": true,\n" +
		"    \"error\": \"\",\n" +
		"    \"duration\": 1.743\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(agentTaskEndMessage);

		//code_diff type test (new spec)
		String newCodeDiffMessage1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\n" +
		"  \"timestamp\": \"2025-09-22T10:00:19.120450+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"code_diff\",\n" +
		"    \"message\": \"소스코드가 수정되었습니다.\",\n" +
		"    \"filePath\": \"test/src/main/java/nexbank/xyz/xyzac/FUBranchManager.java\",\n" +
		"    \"modifiedCode\": \"public class FUBranchManager {\\n    private String branchCode;\\n    private Logger logger;\\n    \\n    public void process() {\\n        logger.info(\\\"Processing branch: \\\" + branchCode);\\n        // new implementation\\n    }\\n}\",\n" +
		"    \"originalCode\": \"public class FUBranchManager {\\n    private String branchCode;\\n    \\n    public void process() {\\n        // old implementation\\n    }\\n}\",\n" +
		"    \"diff\": \"@@ -1,6 +1,8 @@\\n public class FUBranchManager {\\n     private String branchCode;\\n+    private Logger logger;\\n     \\n     public void process() {\\n-        // old implementation\\n+        logger.info(\\\\\\\"Processing branch: \\\\\\\" + branchCode);\\n+        // new implementation\\n     }\\n }\"\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(newCodeDiffMessage1);

		
		// stream_chunk test code2
		String streamChunkMessage_code2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n코드 가이드 2\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_code2);
		
		//code_diff type test 2 (new spec)
		String newCodeDiffMessage2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\",\n" +
		"  \"timestamp\": \"2025-01-27T12:01:00Z\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"code_diff\",\n" +
		"    \"message\": \"CSS 파일이 수정되었습니다.\",\n" +
		"    \"filePath\": \"test\\\\css\\\\dark2.min.css\",\n" +
		"    \"modifiedCode\": \".dark-theme { background: #1e1e1e; color: #ffffff; }\"\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(newCodeDiffMessage2);
		
		
		// stream_chunk test msg1
		String streamChunkMessage_msg1 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n코드를 리뷰하세요...\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_msg1);
		
		
		// stream_chunk test codeblock2
		String streamChunkMessage_codeblock2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n```java\\nimport java.util.HashMap;\\n\\npublic class SuggestCode extends HashMap {\\n public final boolean FLAG = true;\\n }\\n ```\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_codeblock2);
		
		
		// stream_chunk test msg2
		String streamChunkMessage_msg2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:12.975043+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"\\n이제 끝납니다....\\n\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage_msg2);
		
		
		// stream_chunk test 2
		String streamChunkMessage2 = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_chunk\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:15.453027+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"messageType\": \"text\",\n" +
		"    \"message\": \"🤖 워크플로우 실행 완료\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamChunkMessage2);

		try {
			Thread.sleep(500);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}

		// stream_end test
		String streamEndMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"stream_end\",\n" +
		"  \"streamId\": \"3010c5d7841c462996691990c86d7128\",\n" +
		"  \"timestamp\": \"2025-09-30T06:22:15.453696+00:00\",\n" +
		"  \"data\": {\n" +
		"    \"message\": \"done\"\n" +
		"  },\n" +
		"  \"replyTo\": \"c87095f9-4bdd-43a9-a5a0-279d9e496450\"\n" +
		"}";
		this.websocketManager.testMessage(streamEndMessage);

		/************
		
		try {
			Thread.sleep(2000);
		} catch (InterruptedException e) {
			e.printStackTrace();
		}

		// error type test (NEW SPEC)
		String errorMessage = "{\n" +
		"  \"kind\": \"chat\",\n" +
		"  \"action\": \"error\",\n" +
		"  \"data\": {\n" +
		"    \"code\": \"BAD_REQUEST\",\n" +
		"    \"message\": \"테스트 에러가 발생했습니다. 요청을 다시 확인해주세요.\",\n" +
		"    \"details\": {\n" +
		"      \"errorType\": \"TEST_ERROR\",\n" +
		"      \"stackTrace\": \"Test error for demonstration\",\n" +
		"      \"timestamp\": \"2025-09-22T09:58:41.913617+00:00\"\n" +
		"    }\n" +
		"  }\n" +
		"}";
		this.websocketManager.testMessage(errorMessage);

		**************/

	}

	/**
	 * Initialize test chat sessions (temporary hardcoded data for testing)
	 */
	private void initializeTestChatSessions() {
		if (chatSessions.isEmpty()) {
			long now = System.currentTimeMillis();
			chatSessions.add(new ChatSession("session-001", "안녕하세요 인사하기", now - 3600000)); // 1 hour ago
			chatSessions.add(new ChatSession("session-002", "New Chat", now - 7200000)); // 2 hours ago
			chatSessions.add(new ChatSession("session-003", "New Chat", now - 86400000)); // 1 day ago
			chatSessions.add(new ChatSession("session-004", "코드 리뷰나 최적화", now - 172800000)); // 2 days ago
			logger.info("★★★ Initialized {} test chat sessions", chatSessions.size());
		} else {
			logger.info("★★★ Chat sessions already exist: {} items", chatSessions.size());
		}
	}

	/**
	 * Browser function to get chat history
	 */
	private class GetChatHistoryFunction extends BrowserFunction {
		public GetChatHistoryFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			logger.info("★★★ GetChatHistoryFunction called, chatSessions.size() = {}", chatSessions.size());

			try {
				// Build JSON array of chat sessions
				StringBuilder json = new StringBuilder("[");
				for (int i = 0; i < chatSessions.size(); i++) {
					ChatSession session = chatSessions.get(i);
					if (i > 0) {
						json.append(",");
					}
					json.append("{");
					json.append("\"id\":\"").append(escapeJson(session.getId())).append("\",");
					json.append("\"title\":\"").append(escapeJson(session.getTitle())).append("\",");
					json.append("\"timestamp\":").append(session.getTimestamp());
					json.append("}");
				}
				json.append("]");

				logger.info("★★★ Returning chat history JSON: {}", json.toString());
				return json.toString();

			} catch (Exception e) {
				logger.error("★★★ Error getting chat history", e);
				return "[]";
			}
		}

		private String escapeJson(String str) {
			if (str == null) {
				return "";
			}
			return str.replace("\\", "\\\\")
					  .replace("\"", "\\\"")
					  .replace("\n", "\\n")
					  .replace("\r", "\\r")
					  .replace("\t", "\\t");
		}
	}

	/**
	 * Browser function to load a specific chat session
	 */
	private class LoadChatSessionFunction extends BrowserFunction {
		public LoadChatSessionFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length > 0 && arguments[0] instanceof String) {
				String sessionId = (String) arguments[0];
				logger.debug("LoadChatSessionFunction called with sessionId: {}", sessionId);

				// Find the session
				ChatSession foundSession = null;
				for (ChatSession session : chatSessions) {
					if (session.getId().equals(sessionId)) {
						foundSession = session;
						break;
					}
				}

				if (foundSession != null) {
					logger.info("Loading chat session: {} ({})", foundSession.getTitle(), sessionId);
					// TODO: Implement actual session loading logic here
					// For now, just return success
					return "Session loaded: " + foundSession.getTitle();
				} else {
					logger.warn("Chat session not found: {}", sessionId);
					return "Session not found";
				}
			}

			logger.warn("Invalid arguments for LoadChatSessionFunction");
			return "Invalid session ID";
		}
	}

	/**
	 * Chat session data structure
	 */
	private static class ChatSession {
		private String id;
		private String title;
		private long timestamp;

		public ChatSession(String id, String title, long timestamp) {
			this.id = id;
			this.title = title;
			this.timestamp = timestamp;
		}

		public String getId() {
			return id;
		}

		public String getTitle() {
			return title;
		}

		public long getTimestamp() {
			return timestamp;
		}
	}
}
