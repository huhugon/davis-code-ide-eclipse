package com.skax.davis.ui.chat.view;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.compare.CompareUI;
import org.eclipse.compare.ITypedElement;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.util.LocalSelectionTransfer;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.DropTargetAdapter;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.TraverseEvent;
import org.eclipse.swt.events.TraverseListener;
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
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.part.ResourceTransfer;
import org.eclipse.ui.texteditor.ITextEditor;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.markdown.FlexmarkParser;
import com.skax.davis.ui.chat.message.NotifyMessage;
import com.skax.davis.ui.chat.message.ToolMessage;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.protocol.ChatResponse;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository.ChatTargetResourceRepositoryListener;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.view.function.BrowserFunctionRegistry;
import com.skax.davis.ui.chat.view.function.FileInfo;
import com.skax.davis.ui.debug.ViewDebug;
import com.skax.davis.ui.diff.editor.CodeCompareEditorInput;
import com.skax.davis.ui.diff.model.CompareEditorTask;
import com.skax.davis.ui.diff.model.CompareItem;
import com.skax.davis.ui.diff.model.EditableCompareItem;
import com.skax.davis.ui.diff.model.FileBasedEditableCompareItem;
import com.skax.davis.ui.listener.ChatEventListener;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.selection.ResourceSelectionManager;
import com.skax.davis.ui.util.SwtUtils;
import com.skax.davis.ui.wizard.CustomNewClassWizard;
import com.skax.davis.ui.wizard.CustomNewFileWizard;
import com.skax.davis.util.DevelopmentMode;
import com.skax.davis.util.JsonUtil;
import com.skax.davis.util.StringEscapeUtil;


/**
 * ChatContentView represents a single chat tab content.
 * This class was refactored from the original ChatView to support tabbed interface.
 * It contains all the chat functionality but is no longer a ViewPart itself.
 */
public class ChatContentView implements ChatEventListener, ResourceSelectionManager.ResourceSelectionListener, ChatTargetResourceRepositoryListener {

	private static final Logger logger = LoggerFactory.getLogger(ChatContentView.class);

	// Parent container reference
	private ChatView parentView;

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
	private String currentReqId = null;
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

	// Message input history is now managed globally by ChatView
	// (removed local messageHistory field)

	// Chat session history
	private static final int MAX_SESSION_HISTORY_SIZE = 10;
	private java.util.List<ChatSession> chatSessions = new java.util.ArrayList<>();

	// Tool message tracking
	private java.util.Map<String, String> toolMessageIds = new java.util.HashMap<>();

	// Code diff tracking
	private java.util.Map<String, String> codeDiffMessageIds = new java.util.HashMap<>();

	private IPartListener partListener;

	// Track current active editor and its selection listener
	private ITextEditor currentActiveEditor;
	private org.eclipse.jface.viewers.ISelectionChangedListener currentSelectionListener;

	// Resource selection manager for tracking current selection
	private ResourceSelectionManager resourceSelectionManager;

	// Chat target resource repository (per-tab instance)
	private ChatTargetResourceRepository resourceRepository;

	private String chatSessionId = UUID.randomUUID().toString();

	/**
	 * Constructor for ChatContentView
	 * @param parent the parent Composite
	 * @param parentView the parent ChatView container
	 */
	public ChatContentView(Composite parent, ChatView parentView) {
		this.parentView = parentView;
		this.composite = parent;
		this.resourceRepository = new ChatTargetResourceRepository();
		logger.debug("ChatContentView constructor called");
	}

	/**
	 * Get the resource repository for this tab
	 * @return the ChatTargetResourceRepository instance
	 */
	public ChatTargetResourceRepository getResourceRepository() {
		return resourceRepository;
	}

	// Composite to hold all UI components
	private Composite composite;

	/**
	 * Restore state from memento
	 * @param memento the memento to restore from
	 */
	public void restoreState(IMemento memento) {
		logger.debug("ChatContentView restoreState from memento..");

		// Message history is now managed globally by ChatView
		// (removed local messageHistory restoration)

		if (memento != null) {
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

	/**
	 * Save state to memento
	 * @param memento the memento to save to
	 */
	public void saveState(IMemento memento) {
		logger.debug("ChatContentView saveState to memento..");

		// Message history is now managed globally by ChatView
		// (removed local messageHistory saving)

		// Save chat session history to memento
		for (int i = 0; i < chatSessions.size() && i < MAX_SESSION_HISTORY_SIZE; i++) {
			ChatSession session = chatSessions.get(i);
			memento.putString("sessionId_" + i, session.getId());
			memento.putString("sessionTitle_" + i, session.getTitle());
			memento.putString("sessionTimestamp_" + i, String.valueOf(session.getTimestamp()));
		}
		logger.debug("Saved {} chat session items", chatSessions.size());
	}

	/**
	 * Create the UI control for this chat content view
	 * This replaces the ViewPart's createPartControl method
	 */
	public void createControl() {
		logger.debug("ChatContentView createControl for session: {}", chatSessionId);

		// Initialize service managers
		// Get or create a WebSocket manager for this specific chat session
		this.websocketManager = DavisCodeUI.getPlugin()
			.getWebsocketManagerRegistry()
			.getOrCreate(this.chatSessionId);

		this.resourceSelectionManager = DavisCodeUI.getPlugin().getResourceSelectionManager();

		// Set layout for the composite
		this.composite.setLayout(new FillLayout());

		// Create SashForm for browser and controls
		this.sashForm = new SashForm(this.composite, SWT.VERTICAL);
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
			this.websocketManager.addListener( this);
			this.websocketManager.connect();
		}

		// Setup resource repository listener
		resourceRepository.addListener(this);

		// Setup resource selection listener
		// ResourceSelectionManager는 StartUp.earlyStartup()에서 이미 시작됨
		if (this.resourceSelectionManager != null) {
			this.resourceSelectionManager.addListener(this);
		}

		// Setup part listener for active editor tracking
		setupPartListener();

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
					logger.debug("partActivated: {} (class: {})",
						part.getTitle(), part.getClass().getSimpleName());
					updateLastSelectedFileFromEditor(part);
				}

				@Override
				public void partOpened(IWorkbenchPart part) {
					logger.debug("partOpened: {} (class: {})",
						part.getTitle(), part.getClass().getSimpleName());
					updateLastSelectedFileFromEditor(part);
				}

				@Override
				public void partBroughtToTop(IWorkbenchPart part) {
					logger.debug("partBroughtToTop: {} (class: {})",
						part.getTitle(), part.getClass().getSimpleName());
					updateLastSelectedFileFromEditor(part);
				}

				@Override
				public void partClosed(IWorkbenchPart part) {
					// When an editor is closed, check if there's still an active editor
					if (part instanceof ITextEditor) {
						// Update display based on current active editor
						try {
							IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
							if (page != null) {
								IEditorPart activeEditor = page.getActiveEditor();
								if (activeEditor instanceof ITextEditor) {
									// Another editor is active, update to it
									updateLastSelectedFileFromEditor(activeEditor);
								} else {
									// No text editor is active, clear display
									clearActiveEditorDisplay();
									logger.debug("Cleared active editor display as no text editor is active");
								}
							}
						} catch (Exception e) {
							logger.error("Failed to update display after editor closed", e);
						}
					}
				}

				@Override
				public void partDeactivated(IWorkbenchPart part) {
					// No action needed
				}
			};

			// Register the listener
			page.addPartListener(partListener);

			// Initialize with current active editor if available
			// Use getActiveEditor() instead of getActivePart() to avoid getting the ChatView itself
			IEditorPart activeEditor = page.getActiveEditor();
			if (activeEditor instanceof ITextEditor) {
				updateLastSelectedFileFromEditor(activeEditor);
				logger.debug("Initialized with active editor: {}", activeEditor.getTitle());
			} else {
				logger.debug("No text editor active during initialization");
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
		// Only update if part is a text editor
		if (part instanceof ITextEditor) {
			ITextEditor textEditor = (ITextEditor) part;
			if (textEditor.getEditorInput() instanceof FileEditorInput) {
				FileEditorInput fileInput = (FileEditorInput) textEditor.getEditorInput();
				IFile file = fileInput.getFile();

				// Register selection listener for this editor if it's a new editor
				registerSelectionListener(textEditor, file);

				// Update JavaScript display
				updateActiveEditorDisplay(file, textEditor);

				logger.debug("Active editor changed to: {}", file.getName());
			}
		} else {
			logger.debug("Part is not ITextEditor ({}), ignoring", part.getClass().getSimpleName());
		}
		// If not a text editor (e.g., ChatView, other views), do nothing
		// Clear only happens when editor is explicitly closed (in partClosed)
	}

	/**
	 * Register selection listener for the given editor
	 */
	private void registerSelectionListener(ITextEditor textEditor, IFile file) {
		// If same editor, no need to re-register
		if (currentActiveEditor == textEditor) {
			return;
		}

		// Remove listener from previous editor
		removeSelectionListener();

		// Register listener for new editor
		try {
			org.eclipse.jface.viewers.ISelectionProvider selectionProvider = textEditor.getSelectionProvider();
			if (selectionProvider != null) {
				currentSelectionListener = new org.eclipse.jface.viewers.ISelectionChangedListener() {
					@Override
					public void selectionChanged(org.eclipse.jface.viewers.SelectionChangedEvent event) {
						// Update display when selection changes
						updateActiveEditorDisplay(file, textEditor);
						logger.debug("Selection changed in: {}", file.getName());
					}
				};
				selectionProvider.addSelectionChangedListener(currentSelectionListener);
				currentActiveEditor = textEditor;
				logger.debug("Registered selection listener for: {}", file.getName());
			}
		} catch (Exception e) {
			logger.error("Failed to register selection listener", e);
		}
	}

	/**
	 * Remove selection listener from current active editor
	 */
	private void removeSelectionListener() {
		if (currentActiveEditor != null && currentSelectionListener != null) {
			try {
				org.eclipse.jface.viewers.ISelectionProvider selectionProvider =
					currentActiveEditor.getSelectionProvider();
				if (selectionProvider != null) {
					selectionProvider.removeSelectionChangedListener(currentSelectionListener);
					logger.debug("Removed selection listener from previous editor");
				}
			} catch (Exception e) {
				logger.debug("Failed to remove selection listener (editor may be disposed): {}", e.getMessage());
			}
			currentActiveEditor = null;
			currentSelectionListener = null;
		}
	}

	private void updateActiveEditorDisplay(IFile file, ITextEditor textEditor) {
		// Only update if this is the active tab
		if (!isActiveTab()) {
			return;
		}

		if (browser != null && !browser.isDisposed()) {
			Display.getDefault().asyncExec(() -> {
				if (browser != null && !browser.isDisposed()) {
					try {
						String fileName = file.getName();
						String filePath = file.getFullPath().toString();

						// Try to get selection info
						org.eclipse.jface.text.ITextSelection selection = null;
						try {
							org.eclipse.jface.viewers.ISelection sel = textEditor.getSelectionProvider().getSelection();
							if (sel instanceof org.eclipse.jface.text.ITextSelection) {
								selection = (org.eclipse.jface.text.ITextSelection) sel;
							}
						} catch (Exception e) {
							// Selection not available
						}

						String jsCall;
						if (selection != null && selection.getLength() > 0) {
							int start = selection.getOffset();
							int end = start + selection.getLength();
							jsCall = String.format("updateSelectedResource('%s', '%s', %d, %d);",
								StringEscapeUtil.escapeJavaScript(fileName),
								StringEscapeUtil.escapeJavaScript(filePath),
								start, end);
						} else {
							jsCall = String.format("updateSelectedResource('%s', '%s', null, null);",
								StringEscapeUtil.escapeJavaScript(fileName),
								StringEscapeUtil.escapeJavaScript(filePath));
						}

						browser.execute(jsCall);
					} catch (Exception e) {
						logger.error("Failed to update active editor display", e);
					}
				}
			});
		}
	}

	private void clearActiveEditorDisplay() {
		// Only update if this is the active tab
		if (!isActiveTab()) {
			logger.debug("Not active tab, skip clear");
			return;
		}

		logger.debug("Clearing active editor display");
		if (browser != null && !browser.isDisposed()) {
			Display.getDefault().asyncExec(() -> {
				if (browser != null && !browser.isDisposed()) {
					try {
						browser.execute("clearSelectedResource();");
					} catch (Exception e) {
						logger.error("Failed to clear active editor display", e);
					}
				}
			});
		}
	}

	private boolean isActiveEditorEnabled() {
		if (browser != null && !browser.isDisposed()) {
			try {
				Object result = browser.evaluate("return activeEditorEnabled;");
				logger.debug("JavaScript activeEditorEnabled value: {} (type: {})",
					result, result != null ? result.getClass().getSimpleName() : "null");
				if (result instanceof Boolean) {
					boolean enabled = (Boolean) result;
					logger.debug("Returning activeEditorEnabled: {}", enabled);
					return enabled;
				}
			} catch (Exception e) {
				logger.error("Failed to get activeEditorEnabled state", e);
			}
		}
		logger.debug("Defaulting to enabled (browser not available)");
		return true; // Default to enabled
	}

	/**
	 * Check if this ChatContentView is the currently active tab
	 */
	private boolean isActiveTab() {
		if (parentView == null) {
			return true; // If no parent, assume active
		}
		ChatContentView activeView = parentView.getActiveContentView();
		return activeView == this;
	}

	/**
	 * Called when this tab becomes active
	 * Updates the active editor display
	 */
	public void onTabActivated() {
		// Update active editor display when tab is activated
		try {
			IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
			if (window != null) {
				IWorkbenchPage page = window.getActivePage();
				if (page != null) {
					// Use getActiveEditor() instead of getActivePart() to avoid getting the ChatView itself
					IEditorPart activeEditor = page.getActiveEditor();
					if (activeEditor instanceof ITextEditor) {
						updateLastSelectedFileFromEditor(activeEditor);
						logger.debug("Tab activated, updated with active editor: {}", activeEditor.getTitle());
					} else {
						logger.debug("Tab activated, but no text editor active");
					}
				}
			}
		} catch (Exception e) {
			logger.error("Failed to update active editor on tab activation", e);
		}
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
		// Register all browser functions using the centralized registry
		BrowserFunctionRegistry.register(this.browser, this);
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
		this.inputArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		// Setup drag and drop support for input area
		setupInputDropTarget(this.inputArea);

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

				// Get global message history from ChatView
				List<String> history = (parentView != null) ? parentView.getMessageHistory() : new java.util.ArrayList<>();

				// Add message history items
				if (history.isEmpty()) {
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
					for (String message : history) {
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

	/**
	 * Setup drag and drop support for input text area
	 * @param inputText the input text widget
	 */
	private void setupInputDropTarget(Text inputText) {
		// Create drop target with COPY operation
		DropTarget dropTarget = new DropTarget(inputText, DND.DROP_COPY | DND.DROP_DEFAULT);

		// Define transfer types (what can be dropped)
		Transfer[] transfers = new Transfer[] {
			LocalSelectionTransfer.getTransfer(),  // Eclipse explorer selections
			ResourceTransfer.getInstance()          // Direct resource transfers
		};
		dropTarget.setTransfer(transfers);

		// Store original background color for visual feedback
		final org.eclipse.swt.graphics.Color originalBackground = inputText.getBackground();
		final org.eclipse.swt.graphics.Color dropHighlight = new org.eclipse.swt.graphics.Color(
			Display.getCurrent(), 45, 51, 59  // Slightly lighter background (#2d333b)
		);

		// Add drop listener
		dropTarget.addDropListener(new DropTargetAdapter() {
			@Override
			public void dragEnter(DropTargetEvent event) {
				// Set operation to COPY by default
				if (event.detail == DND.DROP_DEFAULT) {
					event.detail = DND.DROP_COPY;
				}

				// Validate drop data
				if (event.detail != DND.DROP_COPY) {
					event.detail = DND.DROP_NONE;
					return;
				}

				// Visual feedback: highlight input area
				inputText.setBackground(dropHighlight);
			}

			@Override
			public void dragOver(DropTargetEvent event) {
				// Continue showing COPY cursor
				event.feedback = DND.FEEDBACK_SELECT | DND.FEEDBACK_SCROLL;
			}

			@Override
			public void dragLeave(DropTargetEvent event) {
				// Restore original background
				inputText.setBackground(originalBackground);
			}

			@Override
			public void drop(DropTargetEvent event) {
				// Restore original background
				inputText.setBackground(originalBackground);

				// Process dropped data
				if (event.data == null) {
					event.detail = DND.DROP_NONE;
					return;
				}

				processDroppedData(event.data);
			}

			@Override
			public void dropAccept(DropTargetEvent event) {
				// Final validation before drop
			}
		});

		// Register color for disposal
		inputText.addDisposeListener(e -> {
			if (!dropHighlight.isDisposed()) {
				dropHighlight.dispose();
			}
		});
	}

	/**
	 * Process dropped data and add resources to chat
	 * @param data the dropped data
	 */
	private void processDroppedData(Object data) {
		int addedCount = 0;
		int skippedCount = 0;

		// Handle LocalSelectionTransfer (from Eclipse explorers)
		if (data instanceof IStructuredSelection) {
			IStructuredSelection selection = (IStructuredSelection) data;

			for (Object element : selection.toArray()) {
				IResource resource = extractResource(element);

				if (resource != null && isResourceSupported(resource)) {
					boolean added = addResourceToChat(resource);
					if (added) {
						addedCount++;
					} else {
						skippedCount++;
					}
				} else {
					skippedCount++;
				}
			}
		}
		// Handle ResourceTransfer (direct resource array)
		else if (data instanceof IResource[]) {
			IResource[] resources = (IResource[]) data;

			for (IResource resource : resources) {
				if (resource != null && isResourceSupported(resource)) {
					boolean added = addResourceToChat(resource);
					if (added) {
						addedCount++;
					} else {
						skippedCount++;
					}
				} else {
					skippedCount++;
				}
			}
		}

		// Log summary
		if (addedCount > 0 || skippedCount > 0) {
			logger.debug("Drag & Drop summary - Added: {}, Skipped: {}", addedCount, skippedCount);
		}
	}

	/**
	 * Extract IResource from various object types
	 * @param element the element to extract from
	 * @return IResource or null
	 */
	private IResource extractResource(Object element) {
		if (element == null) {
			return null;
		}

		// Direct IResource
		if (element instanceof IResource) {
			return (IResource) element;
		}

		// IAdaptable (most Eclipse objects)
		if (element instanceof IAdaptable) {
			IAdaptable adaptable = (IAdaptable) element;

			// Try to adapt to IResource
			IResource resource = adaptable.getAdapter(IResource.class);
			if (resource != null) {
				return resource;
			}

			// Try to adapt to IJavaElement, then get resource
			IJavaElement javaElement = adaptable.getAdapter(IJavaElement.class);
			if (javaElement != null) {
				try {
					return javaElement.getCorrespondingResource();
				} catch (Exception e) {
					logger.warn("Failed to get resource from IJavaElement", e);
				}
			}
		}

		return null;
	}

	/**
	 * Check if resource is supported (exclude projects)
	 * Reuses logic from ResourceSelectionPropertyValidator
	 * @param resource the resource to check
	 * @return true if supported
	 */
	private boolean isResourceSupported(IResource resource) {
		if (resource == null) {
			return false;
		}

		// Exclude projects
		if (resource instanceof IProject) {
			return false;
		}

		// Files and folders are supported
		return true;
	}

	/**
	 * Add resource to chat target repository
	 * Reuses logic from AddToChatResourceHandler
	 * @param resource the resource to add
	 * @return true if added, false if skipped
	 */
	private boolean addResourceToChat(IResource resource) {
		try {
			ChatTargetResourceItem item = createResourceItemFromResource(resource);
			if (item != null) {
				// Check if resource already exists
				if (resourceRepository.containsResource(item.getAbsolutePath())) {
					logger.debug("Resource already exists (drag & drop), skipping: {}", item.getDisplayName());
					return false;
				}

				resourceRepository.addResource(item);
				logger.debug("Added resource via drag & drop: {}", item.getDisplayName());
				return true;
			}
		} catch (Exception e) {
			logger.error("Error adding resource via drag & drop", e);
		}
		return false;
	}

	/**
	 * Create ChatTargetResourceItem from IResource
	 * Reuses logic from AddToChatResourceHandler
	 * @param resource the resource
	 * @return ChatTargetResourceItem or null
	 */
	private ChatTargetResourceItem createResourceItemFromResource(IResource resource) {
		if (resource == null) {
			return null;
		}

		// Skip projects
		if (resource instanceof IProject) {
			logger.debug("Skipping project resource: {}", resource.getName());
			return null;
		}

		String name = resource.getName();
		String relativePath = resource.getProjectRelativePath().toString();
		String absolutePath = resource.getLocation().toString();
		IProject project = resource.getProject();

		ChatTargetResourceItem.ResourceType type;
		if (resource instanceof IFile) {
			type = ChatTargetResourceItem.ResourceType.FILE;
		} else if (resource instanceof IFolder) {
			type = ChatTargetResourceItem.ResourceType.DIRECTORY;
		} else {
			// For unknown resource types
			logger.warn("Unknown resource type, treating as directory: {}", resource.getClass().getName());
			type = ChatTargetResourceItem.ResourceType.DIRECTORY;
		}

		return new ChatTargetResourceItem(name, relativePath, absolutePath, project, type);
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

	public void handleSendMessage(String message) {
		if (this.websocketManager != null) {
			// Add message to history
			addToMessageHistory(message);

			this.isProcessingMessage = true;  // 메시지 처리 시작

			// Clear input
			SwtUtils.invokeOnDisplayThreadAsync(() -> {
				this.inputArea.setText("");
				this.setInputEnabled(false);
			}, this.inputArea);

			// Check activeEditorEnabled from JavaScript
			boolean activeEditorEnabled = isActiveEditorEnabled();
			logger.debug("activeEditorEnabled state: {}", activeEditorEnabled);

			// Generate reqId first
			IResource currentResource = null;
			if (activeEditorEnabled && this.resourceSelectionManager != null) {
				currentResource = this.resourceSelectionManager.getCurrentSelectedResource();
				logger.debug("Using current resource: {}",
					currentResource != null ? currentResource.getName() : "null");
			} else {
				logger.debug("activeEditorEnabled is false, not using current resource");
			}

			// IMPORTANT: Add user message to chat BEFORE sending to websocket
			// This ensures user message appears before AI response even if response is very fast
			// Using a temporary reqId that will be used for the actual websocket message
			String tempReqId = java.util.UUID.randomUUID().toString();
			this.currentReqId = tempReqId;

			// Add user message immediately (synchronously) to ensure proper ordering
			appendUserMessageSync(tempReqId, message);

			// Send to websocket with the same reqId
			// Note: We override the reqId in the message to match our tempReqId
			String reqId = this.websocketManager.sendChatMessageWithCurrentResource(message, currentResource, activeEditorEnabled, resourceRepository);
			this.currentReqId = reqId;
		}
	}

	/**
	 * Add message to global history (delegated to ChatView)
	 */
	private void addToMessageHistory(String message) {
		if (parentView != null) {
			parentView.addToMessageHistory(message);
		}
	}

	/**
	 * Get message history for JavaScript (delegated to ChatView)
	 */
	private String getMessageHistoryAsJson() {
		if (parentView != null) {
			return parentView.getMessageHistoryAsJson();
		}
		return "[]";
	}

	/**
	 * Append user message synchronously to ensure proper ordering
	 * This must be called BEFORE sending websocket message to prevent race condition
	 */
	private void appendUserMessageSync(String messageId, String message) {
		// Parse markdown for user message (usually simple text, but might have inline code)
		String htmlContent = FlexmarkParser.getInstance().parseToHtml(message);

		// Use synchronous execution to ensure user message appears before AI response
		SwtUtils.invokeOnDisplayThread(() -> {
			// Hide welcome message when user sends first message
			this.browser.execute("hideWelcomeMessage();");
			this.browser.execute("appendMessage('" + messageId + "', 'user');");
			this.browser.execute("updateMessageContent('" + messageId + "', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
		}, this.browser);
	}

	private void appendUserMessage(String messageId, String message) {
		// Parse markdown for user message (usually simple text, but might have inline code)
		String htmlContent = FlexmarkParser.getInstance().parseToHtml(message);

		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			// Hide welcome message when user sends first message
			this.browser.execute("hideWelcomeMessage();");
			this.browser.execute("appendMessage('" + messageId + "', 'user');");
			this.browser.execute("updateMessageContent('" + messageId + "', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
		}, this.browser);
	}

	private void appendAiMessage(String messageId, String message) {
		// Parse markdown for AI message (can contain code blocks, formatting, etc.)
		String htmlContent = FlexmarkParser.getInstance().parseToHtml(message);

		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			this.browser.execute("appendMessage('" + messageId + "', 'assistant');");
			this.browser.execute("updateMessageContent('" + messageId + "', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
		}, this.browser);
	}

	private void setInputEnabled(boolean enabled) {
		this.isInputEnabled = enabled;

		// Enable/disable both SWT input area and HTML send button together
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.inputArea != null && !this.inputArea.isDisposed()) {
				this.inputArea.setEnabled(enabled);
			}

			// Set focus to input area when enabled
			if (enabled) {
				this.inputArea.setFocus();
				// logger.debug("Input area focused");
			}

		}, this.inputArea);

		// 두 번째 비동기 작업 - 전송 버튼 활성화
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("setSendButtonEnabled(" + enabled + ");");
				logger.debug("Send button enabled: " + enabled);
			}
		}, this.browser);
	}

	/**
	 * Dispose resources when this tab is closed
	 */
	public void dispose() {
		logger.debug("ChatContentView dispose for session: {}", chatSessionId);

		// Remove listener from websocket manager
		if (this.websocketManager != null) {
			this.websocketManager.removeListener(this);
		}

		// Remove and disconnect this chat session's WebSocket manager from registry
		try {
			DavisCodeUI.getPlugin()
				.getWebsocketManagerRegistry()
				.remove(this.chatSessionId);
			logger.debug("WebSocket manager removed from registry for session: {}", chatSessionId);
		} catch (Exception e) {
			logger.error("Failed to remove WebSocket manager from registry", e);
		}

		// Remove resource repository listener
		resourceRepository.removeListener(this);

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

		// Remove selection listener from current active editor
		removeSelectionListener();

		// Dispose composite and all children
		if (this.composite != null && !this.composite.isDisposed()) {
			this.composite.dispose();
		}
	}

	/**
	 * Set focus to input area
	 */
	public void setFocus() {
		if (this.inputArea != null && !this.inputArea.isDisposed()) {
			this.inputArea.setFocus();
		}
	}

	/**
	 * Force layout update for this content view
	 * This is needed when tab becomes visible after being hidden
	 */
	public void refreshLayout() {
		// Force immediate layout update from parent down
		if (this.composite != null && !this.composite.isDisposed()) {
			// Get parent's client area to calculate proper size
			org.eclipse.swt.graphics.Rectangle clientArea = this.composite.getClientArea();
			logger.debug("Composite client area: {}", clientArea);

			this.composite.layout(true, true);
			this.composite.redraw();
			this.composite.update();
		}

		if (this.sashForm != null && !this.sashForm.isDisposed()) {
			this.sashForm.layout(true, true);
			this.sashForm.redraw();
			this.sashForm.update();
		}

		// Force native browser window to recalculate size
		// Browser is a native component, so we need to force it to recognize the new size
		if (this.browser != null && !this.browser.isDisposed()) {
			// Get parent's size to set browser size explicitly
			if (this.browser.getParent() != null && !this.browser.getParent().isDisposed()) {
				org.eclipse.swt.graphics.Rectangle parentBounds = this.browser.getParent().getClientArea();
				logger.debug("Parent client area: {}, Current browser bounds: {}",
					parentBounds, this.browser.getBounds());

				// Force browser to fill parent area
				this.browser.setBounds(parentBounds);
			}

			// Force redraw
			this.browser.redraw();
			this.browser.update();

			logger.debug("Browser layout refreshed, new bounds: {}", this.browser.getBounds());
		}

		// Schedule a second layout update after a short delay
		// This ensures everything is properly sized after the first layout completes
		Display.getDefault().timerExec(100, () -> {
			if (this.composite != null && !this.composite.isDisposed()) {
				this.composite.layout(true, true);
			}
			if (this.sashForm != null && !this.sashForm.isDisposed()) {
				this.sashForm.layout(true, true);
			}
			if (this.browser != null && !this.browser.isDisposed()) {
				// Second attempt to fix browser size
				if (this.browser.getParent() != null && !this.browser.getParent().isDisposed()) {
					org.eclipse.swt.graphics.Rectangle parentBounds = this.browser.getParent().getClientArea();
					this.browser.setBounds(parentBounds);
				}
				this.browser.redraw();

				// Scroll to bottom after layout is stable
				this.browser.execute(
					"try {" +
					"  var content = document.getElementById('content');" +
					"  if (content) {" +
					"    content.scrollTop = content.scrollHeight;" +
					"    console.debug('Tab activated - scrolled to bottom');" +
					"  }" +
					"} catch(e) {" +
					"  console.error('Error in tab activation:', e);" +
					"}"
				);
			}
		});
	}

	/*
	@Override
	public void onAuthStatus(AuthStatus status) {
		handleAuthStatus(status);
	}
	*/
	
	/*
	@Override
	public void onMessageSend(String reqId, String message) {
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

		// Initialize active editor display with delay to ensure JavaScript is ready
		Display.getDefault().timerExec(200, () -> {
			if (browser != null && !browser.isDisposed()) {
				initializeActiveEditorDisplay();
			}
		});

		/***************************************************
		 * 메시지 테스트
		 ***************************************************/
		if(DevelopmentMode.getInstance().isInDevelopmentMode()) {
			hideWelcomeMessage();
			appendUserMessage("00000000-1111-0000-1111-000000000000", "테스트 메시지야...");
			new ViewDebug(this, websocketManager).checkView();
		}

	}

	private void initializeActiveEditorDisplay() {
		try {
			IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
			if (window != null) {
				IWorkbenchPage page = window.getActivePage();
				if (page != null) {
					// Use getActiveEditor() instead of getActivePart() to avoid getting the ChatView itself
					IEditorPart activeEditor = page.getActiveEditor();
					if (activeEditor instanceof ITextEditor) {
						updateLastSelectedFileFromEditor(activeEditor);
						logger.debug("Initialized display with active editor: {}", activeEditor.getTitle());
					} else {
						logger.debug("No text editor active during display initialization");
					}
				}
			}
		} catch (Exception e) {
			logger.error("Failed to initialize active editor display", e);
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
					// Enable auto-scroll when stream starts
					this.browser.execute("if (typeof autoScrollEnabled !== 'undefined') { autoScrollEnabled = true; console.debug('Auto-scroll enabled (stream start)'); }");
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
					this.currentReqId = streamReplyTo; // Store replyTo as currentReqId

					// Schedule cancel button to appear after 20 seconds
					scheduleCancelButton();
				}
				break;

			case ChatResponse.Type.CHAT_MESSAGE:
				// Append new chunk to AI message with optimized processing
				if (this.currentReqId != null && chatResponse.getMessage() != null) {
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
							String htmlContent = FlexmarkParser.getInstance().parseStreamingToHtml(fullMessage);
							this.browser.execute("updateMessageContent('" + this.currentReqId + "_ai', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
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
				if (this.currentReqId != null && this.currentAiMessage.length() > 0) {
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						String finalMessage = this.currentAiMessage.toString();
						// Final markdown parsing for complete message
						String htmlContent = FlexmarkParser.getInstance().parseToHtml(finalMessage);
						this.browser.execute("updateMessageContent('" + this.currentReqId + "_ai', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
					}, this.browser);
				} else {
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						this.browser.execute("debouncedScroll();");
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
						String additionalJson = StringEscapeUtil.escapeJavaScript(additionalErrorMessage);
						String escapedNotifyJson = StringEscapeUtil.escapeJavaScript(notifyJson);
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
				String targetReplyTo = null;
				if (replyTo != null) {
					targetReplyTo = replyTo;
					logger.debug("📍 Using replyTo as targetReplyTo: {}", targetReplyTo);
				}
				// Fallback to currentReqId if replyTo mapping not found
				if (targetReplyTo == null) {
					targetReplyTo = this.currentReqId;
					logger.debug("📍 Using fallback targetReplyTo: {}", targetReplyTo);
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
					final String finalTargetReplyTo = targetReplyTo;
					final String finalToolCallId = toolCallId;
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						String toolStartScript = String.format(
							"addInlineToolStart('%s', '%s', '%s', '%s');",
							finalTargetReplyTo + "_ai",
							StringEscapeUtil.escapeJavaScript(finalToolCallId),
							StringEscapeUtil.escapeJavaScript(toolName),
							StringEscapeUtil.escapeJavaScript(query)
						);
						logger.debug("🔧 Executing tool start script: {}", toolStartScript);
						this.browser.execute(toolStartScript);
					}, this.browser);

					// Store the tool call ID for later updates, including replyTo context
					String trackingKey = (replyTo != null ? replyTo + ":" : "") + toolCallId;
					toolMessageIds.put(trackingKey, displayToolId + ":" + targetReplyTo);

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
											finalTargetReplyTo + "_ai",
											StringEscapeUtil.escapeJavaScript(finalDisplayToolId),
											StringEscapeUtil.escapeJavaScript("작업 완료"),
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
						String storedReplyTO = parts.length > 1 ? parts[1] : targetReplyTo;

						final String finalResult = resultString;
						final boolean finalSuccess = isSuccess;

						SwtUtils.invokeOnDisplayThreadAsync(() -> {
							String toolEndScript = String.format(
								"updateInlineToolResult('%s', '%s', '%s', %b);",
								storedReplyTO + "_ai",
								StringEscapeUtil.escapeJavaScript(displayToolId),
								StringEscapeUtil.escapeJavaScript(finalResult),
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
								String storedReplyTo = parts.length > 1 ? parts[1] : targetReplyTo;

								final String finalResult = resultString;
								final boolean finalSuccess = isSuccess;

								SwtUtils.invokeOnDisplayThreadAsync(() -> {
									String toolEndScript = String.format(
										"updateInlineToolResult('%s', '%s', '%s', %b);",
										storedReplyTo + "_ai",
										StringEscapeUtil.escapeJavaScript(displayToolId),
										StringEscapeUtil.escapeJavaScript(finalResult),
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
				String taskTargetReplyTo = taskReplyTo != null ? taskReplyTo : this.currentReqId;

				// Insert placeholder marker in current message for agent task position
				// This will be converted to HTML comment after markdown parsing
				// Add newlines to ensure marker is on its own line for proper markdown parsing
				String taskMarker = "\n\nXMARKERXAGENT_TASK:" + taskId + "XENDX\n\n";
				if (this.currentAiMessage != null) {
					this.currentAiMessage.append(taskMarker);
					logger.debug("📌 Inserted agent task placeholder: {}", taskMarker);
				}

				// Convert taskParams to JSON string
				String taskParamsJson = taskParams != null ? JsonUtil.toJsonString(taskParams) : null;

				// Add agent task start as inline element
				final String finalTaskTargetReplyTo = taskTargetReplyTo;
				final String finalTaskId = taskId;
				final String finalAgentName = agentName;
				final String finalTaskStartMessage = taskStartMessage;
				final String finalTaskDescription = taskDescription;
				final String finalTaskParamsJson = taskParamsJson;
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					String taskStartScript = String.format(
						"addInlineAgentTask('%s', '%s', '%s', '%s', '%s', %s);",
						finalTaskTargetReplyTo + "_ai",
						StringEscapeUtil.escapeJavaScript(finalTaskId),
						StringEscapeUtil.escapeJavaScript(finalAgentName),
						StringEscapeUtil.escapeJavaScript(finalTaskStartMessage),
						StringEscapeUtil.escapeJavaScript(finalTaskDescription != null ? finalTaskDescription : ""),
						finalTaskParamsJson != null ? "'" + StringEscapeUtil.escapeJavaScript(finalTaskParamsJson) + "'" : "null"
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
				String taskEndTargetReplyTo = taskReplyToEnd != null ? taskReplyToEnd : this.currentReqId;

				// Convert result to JSON string
				String taskResultJson = taskResult != null ? JsonUtil.toJsonString(taskResult) : null;

				// Update agent task with completion message
				final String finalTaskEndTargetReplyTo = taskEndTargetReplyTo;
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
						finalTaskEndTargetReplyTo + "_ai",
						StringEscapeUtil.escapeJavaScript(finalTaskIdEnd),
						StringEscapeUtil.escapeJavaScript(finalAgentNameEnd),
						StringEscapeUtil.escapeJavaScript(finalTaskEndMessage),
						finalTaskResultJson != null ? "'" + StringEscapeUtil.escapeJavaScript(finalTaskResultJson) + "'" : "null",
						finalTaskSuccess,
						finalTaskError != null ? "'" + StringEscapeUtil.escapeJavaScript(finalTaskError) + "'" : "null",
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
				String codeDiffTargetReplyTo = codeDiffReplyTo != null ? codeDiffReplyTo : currentStreamId;

				logger.debug("🔍 Processing CODE_DIFF: filePath={}, modifiedCodeLength={}, replyTo={}",
					filePath, modifiedCode != null ? modifiedCode.length() : 0, codeDiffReplyTo);

				// 자동으로 DIFF_VIEW 실행 Flag. default:false;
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
				final String finalTargetReplyTO = codeDiffTargetReplyTo;
				final String finalCodeDiffId = codeDiffId;
				final String finalFilePath = filePath;
				final String finalModifiedCode = modifiedCode;
				SwtUtils.invokeOnDisplayThreadAsync(() -> {
					String codeDiffScript = String.format(
						"addInlineCodeDiff('%s', '%s', '%s', '%s');",
						finalTargetReplyTO + "_ai",
						StringEscapeUtil.escapeJavaScript(finalCodeDiffId),
						StringEscapeUtil.escapeJavaScript(finalModifiedCode != null ? finalModifiedCode : ""),
						StringEscapeUtil.escapeJavaScript(finalFilePath != null ? finalFilePath : "")
					);
					logger.debug("🔍 Executing code diff script: {}", codeDiffScript);
					this.browser.execute(codeDiffScript);
				}, this.browser);

				// Store the code diff ID for later reference
				String trackingKey = (codeDiffReplyTo != null ? codeDiffReplyTo + ":" : "") + codeDiffId;
				codeDiffMessageIds.put(trackingKey, finalCodeDiffId + ":" + codeDiffTargetReplyTo);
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
				this.browser.execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(failedMsg) + "');");
			} else {
				// Initial failure, show full overlay
				//failedMsg = "연결에 실패했습니다. (" + attemptCount + "번 시도)<br>Agent 상태를 확인하고 새 채팅을 시작해주세요.";
				failedMsg = "연결에 실패했습니다.<br>Agent 상태를 확인하고 새 채팅을 시작해주세요.";
				this.browser.execute("showConnectionFailedOverlay('" + StringEscapeUtil.escapeJavaScript(failedMsg) + "');");
			}
		}, this.browser);
	}

	// Methods for new message types
	public void appendNotifyMessage(NotifyMessage notifyMessage) {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			String json = notifyMessage.toJson();
			String escapedJson = StringEscapeUtil.escapeJavaScript(json);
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
				+ "\"label\":\"" + StringEscapeUtil.escapeJavaScript(label) + "\","
				+ "\"content\":\"" + StringEscapeUtil.escapeJavaScript(content.toString()) + "\","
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
	// FileInfo class is now in com.skax.davis.ui.chat.view.function package

	// ======== Public Accessor Methods for BrowserFunctions ========

	// WebSocket Management
	public ChatWebSocketManager getWebSocketManager() {
		return websocketManager;
	}

	public void disconnectWebSocket() {
		if (websocketManager != null) {
			websocketManager.disconnect();
		}
	}

	public void connectWebSocket() {
		if (websocketManager != null) {
			websocketManager.connect();
		}
	}

	public void connectWebSocketManually() {
		if (websocketManager != null) {
			websocketManager.connectManually();
		}
	}

	public void clearWebSocketSession() {
		if (websocketManager != null) {
			websocketManager.clearSession();
		}
	}

	public boolean isWebSocketConnected() {
		return websocketManager != null && websocketManager.isConnected();
	}

	public void resetWebSocketReconnectAttempts() {
		if (websocketManager != null) {
			websocketManager.resetReconnectAttempts();
		}
	}

	public void sendStreamCancel(String streamId) {
		if (websocketManager != null) {
			websocketManager.sendStreamCancel(streamId);
		}
	}

	// State Management
	public StringBuilder getCurrentAiMessage() {
		return currentAiMessage;
	}

	public void clearCurrentAiMessage() {
		currentAiMessage = new StringBuilder();
	}

	public String getCurrentReqId() {
		return currentReqId;
	}

	public void clearCurrentReqId() {
		currentReqId = null;
	}

	public String getCurrentStreamId() {
		return currentStreamId;
	}

	public void clearCurrentStreamId() {
		currentStreamId = null;
	}

	// Browser Management
	public Browser getBrowser() {
		return browser;
	}

	public void executeJavaScript(String script) {
		if (browser != null && !browser.isDisposed()) {
			browser.execute(script);
		}
	}

	// Input Management
	public Text getInputArea() {
		return inputArea;
	}

	public void clearInputArea() {
		if (inputArea != null && !inputArea.isDisposed()) {
			inputArea.setText("");
		}
	}

	public String getInputAreaText() {
		if (inputArea != null && !inputArea.isDisposed()) {
			return inputArea.getText();
		}
		return "";
	}

	public boolean isInputEnabled() {
		return isInputEnabled;
	}

	// Resource Management
	public String getResourceListAsJson() {
		List<ChatTargetResourceItem> resources = resourceRepository.getAllResources();
		StringBuilder json = new StringBuilder();
		json.append("[");
		for (int i = 0; i < resources.size(); i++) {
			if (i > 0) json.append(",");
			ChatTargetResourceItem item = resources.get(i);
			json.append("{");
			json.append("\"name\":\"").append(StringEscapeUtil.escapeJson(item.getName())).append("\",");
			json.append("\"path\":\"").append(StringEscapeUtil.escapeJson(item.getAbsolutePath())).append("\",");
			json.append("\"type\":\"").append(item.getType()).append("\"");
			json.append("}");
		}
		json.append("]");
		return json.toString();
	}

	public void removeResourceByPath(String resourcePath) {
		resourceRepository.removeResourceByPath(resourcePath);
	}

	public void clearAllResources() {
		resourceRepository.clearAllResources();
	}

	// File Wizard Support
	public boolean shouldUseNewClassWizard() {
		return USE_NEW_CLASS_WIZARD;
	}

	// Chat Session Management
	public List<ChatSession> getChatSessions() {
		return chatSessions;
	}

	public String getChatSessionsAsJson() {
		StringBuilder json = new StringBuilder();
		json.append("[");
		for (int i = 0; i < chatSessions.size(); i++) {
			ChatSession session = chatSessions.get(i);
			if (i > 0) json.append(",");
			json.append("{");
			json.append("\"id\":\"").append(StringEscapeUtil.escapeJson(session.getId())).append("\",");
			json.append("\"title\":\"").append(StringEscapeUtil.escapeJson(session.getTitle())).append("\",");
			json.append("\"timestamp\":").append(session.getTimestamp());
			json.append("}");
		}
		json.append("]");
		return json.toString();
	}


	public void loadChatSession(String sessionId) {
		// TODO: Implement chat session loading logic
		logger.info("Loading chat session: {}", sessionId);
		// This would typically:
		// 1. Clear current chat
		// 2. Load session data from storage
		// 3. Restore messages to UI
		// 4. Restore session state
	}

	// ======== End of Public Accessor Methods ========

	public FileInfo getFileForDiff() {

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


	// Queue for managing compare editor operations to prevent handler conflicts
	private static final java.util.Queue<CompareEditorTask> compareEditorQueue = new java.util.concurrent.ConcurrentLinkedQueue<>();
	private static volatile boolean isProcessingCompareQueue = false;
	private static final int COMPARE_EDITOR_DELAY_MS = 100; // 0.1 seconds between operations

	public void codeDiffExecute(String editType, boolean needActiveEdit, String codeBlock, FileInfo fileInfo, boolean createNewFileIfNotExists, String resourcePath) {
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


	
	

	/**
	 * Convert Windows absolute path to workspace resource and create FileInfo
	 */
	public FileInfo getFileInfoFromResourcePath(String resourcePath) {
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
	public IFile createFileForDiff(String resourcePath) {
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

	private String extractJsonValue(String json, String key) {
		String keyPattern = "\"" + key + "\":\"";
		int startIndex = json.indexOf(keyPattern);
		if (startIndex == -1) return "";

		startIndex += keyPattern.length();
		int endIndex = json.indexOf("\"", startIndex);
		if (endIndex == -1) return "";

		return json.substring(startIndex, endIndex);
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
	public void cancelButtonTimerCancel() {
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
	public void hideCancelButton() {
		SwtUtils.invokeOnDisplayThreadAsync(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("hideCancelButton();");
			}
		}, this.browser);
	}

	/**
	 * Browser function to handle cancel button click
	 */

	/**
	 * Browser function to handle New File creation wizard
	 */

	/**
	 * Show fallback dialog when automatic file content writing fails
	 */
	public void showFallbackDialog(String codeContent) {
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
	public void showNewClassWizard(String codeContent, String charset) {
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
				packageName,
				this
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
	public String getExtensionFromLanguage(String langType) {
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
	String extractPackageNameFromCode(String code) {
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
	IStructuredSelection getCurrentSelection() {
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
	 * Public method to show Custom New File Wizard
	 */
	public void showCustomNewFileWizard(String codeContent, String charset, String extension) {
		CustomNewFileWizard wizard = new CustomNewFileWizard(codeContent, charset, extension, this);
		wizard.init(PlatformUI.getWorkbench(), getCurrentSelection());
		WizardDialog dialog = new WizardDialog(PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(), wizard);
		dialog.open();
	}

	/**
	 * Get the best charset for a given file, with proper fallback hierarchy
	 */
	public String getCharsetForFile(IFile file) {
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
	public IFile getCurrentFile() {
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

	/**
	 * Browser function to load a specific chat session
	 */

	// ChatTargetResourceRepositoryListener implementation
	@Override
	public void onResourceAdded(ChatTargetResourceItem resource) {
		Display.getDefault().asyncExec(() -> {
			if (browser != null && !browser.isDisposed()) {
				try {
					browser.execute("if (typeof updateFileButtonStateFromBackend === 'function') { updateFileButtonStateFromBackend(); }");
					browser.execute("if (typeof refreshResourcePopupIfOpen === 'function') { refreshResourcePopupIfOpen(); }");
					logger.debug("Resource added notification sent to browser: {}", resource.getDisplayName());
				} catch (Exception e) {
					logger.error("Failed to notify browser of resource addition", e);
				}
			}
		});
	}

	@Override
	public void onResourceRemoved(ChatTargetResourceItem resource) {
		Display.getDefault().asyncExec(() -> {
			if (browser != null && !browser.isDisposed()) {
				try {
					browser.execute("if (typeof updateFileButtonStateFromBackend === 'function') { updateFileButtonStateFromBackend(); }");
					browser.execute("if (typeof refreshResourcePopupIfOpen === 'function') { refreshResourcePopupIfOpen(); }");
					logger.debug("Resource removed notification sent to browser: {}", resource.getDisplayName());
				} catch (Exception e) {
					logger.error("Failed to notify browser of resource removal", e);
				}
			}
		});
	}

	@Override
	public void onResourcesCleared() {
		Display.getDefault().asyncExec(() -> {
			if (browser != null && !browser.isDisposed()) {
				try {
					browser.execute("if (typeof updateFileButtonStateFromBackend === 'function') { updateFileButtonStateFromBackend(); }");
					browser.execute("if (typeof closeResourcePopup === 'function') { closeResourcePopup(); }");
					logger.debug("All resources cleared notification sent to browser and popup closed");
				} catch (Exception e) {
					logger.error("Failed to notify browser of resources cleared", e);
				}
			}
		});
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
