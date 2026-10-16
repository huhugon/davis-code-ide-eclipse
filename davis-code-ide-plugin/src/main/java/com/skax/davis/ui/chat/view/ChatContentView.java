package com.skax.davis.ui.chat.view;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.text.ITextSelection;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.ISelectionChangedListener;
import org.eclipse.jface.viewers.ISelectionProvider;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.SelectionChangedEvent;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.window.Window;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.LocationAdapter;
import org.eclipse.swt.browser.LocationEvent;
import org.eclipse.swt.browser.ProgressAdapter;
import org.eclipse.swt.browser.ProgressEvent;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DropTarget;
import org.eclipse.swt.dnd.DropTargetAdapter;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.events.ControlAdapter;
import org.eclipse.swt.events.ControlEvent;
import org.eclipse.swt.events.KeyEvent;
import org.eclipse.swt.events.KeyListener;
import org.eclipse.swt.events.MenuEvent;
import org.eclipse.swt.events.MenuListener;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPartListener;
import org.eclipse.ui.ISelectionService;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPart;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.eclipse.ui.texteditor.ITextEditor;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.runtime.update.VersionLabels;
import com.skax.davis.commands.ActiveProjectInfo;
import com.skax.davis.commands.ActiveProjectResolver;
import com.skax.davis.commands.CommandApprovalText;
import com.skax.davis.commands.CommandValidationDecision;
import com.skax.davis.commands.CommandValidator;
import com.skax.davis.commands.EclipseCommandExecutor;
import com.skax.davis.commands.RunAndSendTracker;
import com.skax.davis.ui.chat.dnd.DropResult;
import com.skax.davis.ui.chat.dnd.TransferHandlerFactory;
import com.skax.davis.ui.chat.facade.ChatBrowserOperations;
import com.skax.davis.ui.chat.facade.ChatResourceOperations;
import com.skax.davis.ui.chat.facade.ChatUIOperations;
import com.skax.davis.ui.chat.facade.ChatViewFacade;
import com.skax.davis.ui.chat.facade.WebSocketFacade;
import com.skax.davis.ui.chat.markdown.FlexmarkParser;
import com.skax.davis.ui.chat.message.NotifyMessage;
import com.skax.davis.ui.chat.message.ToolMessage;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.model.ImageAttachmentItem;
import com.skax.davis.ui.chat.protocol.AuthRejectedRequest;
import com.skax.davis.ui.chat.protocol.AuthRejectionResendGate;
import com.skax.davis.ui.chat.interrupt.ExpiredInterruptPolicy;
import com.skax.davis.ui.chat.interrupt.ReplayedInterruptPolicy;
import com.skax.davis.ui.chat.protocol.ChatResponse;
import com.skax.davis.ui.chat.protocol.MidTurnInputPolicy;
import com.skax.davis.ui.chat.protocol.TurnUsage;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository.ChatTargetResourceRepositoryListener;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.service.ImageSupportMemory;
import com.skax.davis.ui.chat.service.ImageSupportRegistry;
import com.skax.davis.ui.chat.service.DiffController;
import com.skax.davis.ui.chat.state.ChatStateManager;
import com.skax.davis.ui.chat.view.function.BrowserFunctionRegistry;
import com.skax.davis.ui.listener.ChatEventListener;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.status.AdoptedRuntimeDownSyncPolicy;
import com.skax.davis.runtime.status.AuthFailedStatusGate;
import com.skax.davis.runtime.status.AuthServerRetry;
import com.skax.davis.runtime.status.AuthFailureDialogGate;
import com.skax.davis.runtime.status.RuntimeHealthSnapshot;
import com.skax.davis.runtime.status.RuntimeStatusEvaluator;
import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceConstants;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.ui.preference.PersonalMcpOAuthRestoreService;
import com.skax.davis.ui.selection.ResourceSelectionManager;
import com.skax.davis.ui.util.SwtUtils;
import com.skax.davis.ui.wizard.CustomNewClassWizard;
import com.skax.davis.ui.wizard.CustomNewFileWizard;
import com.skax.davis.ui.chat.workspace.WorkspaceMessageBuilder;
import com.skax.davis.util.CodeFileUtil;
import com.skax.davis.util.DevelopmentMode;
import com.skax.davis.util.JsonUtil;
import com.skax.davis.util.PluginUniqueId;
import com.skax.davis.util.ResourceUtil;
import com.skax.davis.util.StringEscapeUtil;


/**
 * ChatContentView represents a single chat tab content.
 * This class was refactored from the original ChatView to support tabbed interface.
 * It contains all the chat functionality but is no longer a ViewPart itself.
 *
 * <p>Refactoring Note (v2.0.0): This class now implements ChatUIOperations and
 * ChatBrowserOperations interfaces to support the Facade pattern, improving
 * testability and reducing coupling with BrowserFunction classes.</p>
 */
public class ChatContentView implements
		ChatEventListener,
		ResourceSelectionManager.ResourceSelectionListener,
		ChatTargetResourceRepositoryListener,
		ChatUIOperations,
		ChatBrowserOperations,
		ChatResourceOperations {

	private static final Logger logger = LoggerFactory.getLogger(ChatContentView.class);

	/**
	 * bypass 전환이 거부될 때 Runtime 이 오류 응답에 싣는 {@code reason}.
	 * 문구로 분기하지 않는다 — 문구는 바뀌고, 이 거부만 다른 처리가 필요하다.
	 * 정본은 Runtime 의 {@code policy/boundaries.py} 다.
	 */
	private static final String BYPASS_NOT_ALLOWED_REASON = "bypass_not_allowed";

	/**
	 * Runtime 이 마지막으로 알린 bypass 허용 여부. 받은 적이 없으면 {@code null}.
	 *
	 * <p>웹뷰 준비 전에 온 값은 JS 함수가 없어 사라지고, 웹뷰를 다시 열면 JS 상태가 초기값으로
	 * 돌아간다. 둘 다 "허용인데 선택지가 없는" 상태를 만들므로 값을 들고 있다가 다시 보낸다.
	 */
	private volatile Boolean lastBypassAllowed = null;
	/** 검증 왕복 중 같은 명령을 다시 클릭했을 때. IntelliJ {@code CommandActionCoordinator.DUPLICATE_MESSAGE} 와 동일 문구. */
	private static final String COMMAND_DUPLICATE_MESSAGE = "이미 검증 중인 명령입니다.";

	/** 검증 결과를 신뢰할 수 없어 실행하지 않을 때. {@code CommandValidator} 의 deny 폴백과 같은 문구. */
	private static final String COMMAND_VALIDATION_FAILURE_MESSAGE =
		"명령을 검증할 수 없어 실행하지 않았습니다. Runtime 연결을 확인해주세요.";

	/** 판정까지는 받았으나 {@code tool_invoke} 가 나가지 못했을 때 — 검증 실패와 원인이 다르다. */
	private static final String COMMAND_SEND_FAILURE_MESSAGE =
		"명령을 Runtime에 전달하지 못했습니다. Runtime 연결을 확인해주세요.";

	/** 결과를 기다리던 중 채팅이 바뀌어 경로 B 요청을 버렸을 때. */
	private static final String RUN_AND_SEND_CHAT_SWITCHED_MESSAGE =
		"채팅이 전환되어 실행 결과를 표시할 수 없습니다.";

	private final CommandValidator commandValidator = new CommandValidator();
	private final ActiveProjectResolver activeProjectResolver = new ActiveProjectResolver();
	private final EclipseCommandExecutor commandExecutor = new EclipseCommandExecutor();
	/** 경로 B({@code tool_invoke}) 요청 수명 관리 — 중복 억제 + 30초 상한. */
	private final java.util.concurrent.ScheduledExecutorService runAndSendScheduler =
		RunAndSendTracker.newDaemonExecutor("davis-run-and-send-timeout");
	private final RunAndSendTracker runAndSendTracker = new RunAndSendTracker(
		RunAndSendTracker.daemonScheduler(runAndSendScheduler), this::onRunAndSendTimeout);
	/** 관리 서버 연결 실패 뒤 인증 재요청 — 예약 스레드는 경로 B 상한 타이머와 같이 쓴다. */
	private final AuthServerRetry authServerRetry = new AuthServerRetry(
		RunAndSendTracker.daemonScheduler(runAndSendScheduler), this::sendScheduledAuthRetry);

	// Parent container reference
	private ChatView parentView;

	// Edit mode: "ask" (default), "auto", "plan"
	private volatile String editMode = "ask";

	// DC-1322: 채팅 요청별 모델 오버라이드. null = 오버라이드 없음(설정된 모델 사용).
	// 사용자가 다시 바꾸거나 새 채팅을 시작하기 전까지 매 handleSendMessage 호출마다 그대로 유지된다.
	private volatile String selectedModel = null;

	/** DC-1322: 채팅 모델 스위처 — 지금 개인/프로젝트 LLM 중 어느 쪽인지. llm_config_status 응답으로 갱신. */
	private volatile String llmSource = null;

	/** DC-1322: 지금 설정된 실제 모델명(오버라이드 없을 때 적용되는 모델). llm_config_status 응답으로 갱신. */
	private volatile String llmCurrentModel = null;

	// 이미지 미지원 모델 학습 — llm_config_status 로 받은 현재 LLM (모델 키 = provider, model, base_url)
	private volatile String llmProviderForImage = "";
	private volatile String llmBaseUrlForImage = "";
	/** 사용자 턴이 시작될 때(STREAM_START)의 모델 키 — 실패한 요청이 쓴 모델을 기억한다. */
	private volatile String turnImageModelKey = null;
	/** 이 뷰의 연결이 마지막으로 인증된 프로젝트 ID — 학습은 프로젝트(라이선스)별로 나뉜다. */
	private volatile Integer authProjectIdForImage = null;

	/** DC-1322: 모델 변경 안내선 비교 기준 — 직전에 렌더된 사용자 턴이 실제로 사용한 모델. */
	private volatile String lastRenderedUserModel = null;

	/** DC-1322: llm_config 응답 수신 리스너 (dispose 시 해제). */
	private ChatWebSocketManager.LlmConfigListener llmConfigListener;

	/** DC-2432: 자동 개인 LLM set 발신의 in-flight 상태 — 응답·거부·타임아웃 settle과 통지 1회 가드. */
	private final PersonalLlmSyncGate personalLlmSyncGate = new PersonalLlmSyncGate();

	/** DC-2432: 모델 스위처 상태 조회를 자동 set 이 in-flight라 보류한 상태. 게이트가 닫히면 보낸다. */
	private volatile boolean llmStatusQueryDeferred = false;

	/** DC-1322: 이 뷰가 자체적으로 보낸 llm_config_models(모델 스위처용) 응답 대기 중 여부. */
	private volatile boolean modelSwitcherModelsPending = false;

	/**
	 * Incremental rendering mode feature flag
	 *
	 * - true: 단락 단위 독립 DOM 구조, 컨테이너 즉시 생성 (마커 없음)
	 * - false: Legacy 모드 - 전체 innerHTML 업데이트, 마커 방식
	 *
	 * Default: false (하위 호환성)
	 */
	private static final boolean USE_INCREMENTAL_RENDERING = true;

	/**
	 * New File 생성 시 Java 파일에 대해 New Class Wizard 사용 여부
	 * - true: Java 파일은 New Class Wizard 사용 (CompilationUnit 생성)
	 * - false: Java 파일도 기존 New File Wizard 사용 (일반 텍스트 파일)
	 */
	private static final boolean USE_NEW_CLASS_WIZARD = true;

	// Browser-based components
	private Browser browser = null;
	private volatile boolean webView2Unavailable = false;
	private Text inputArea = null;
	// DC-821: HTML 입력창 우클릭 시 띄울 "최근 메시지" SWT 컨텍스트 메뉴 (재사용)
	private Menu recentRequestMenu = null;
	// Send button is now in HTML status area, no longer a SWT Button
	private SashForm sashForm = null;

	// Debounced timerExec tasks. Holding the Runnable reference lets us
	// cancel a pending invocation before scheduling a new one — required
	// because SWT timerExec(-1, r) only cancels by reference equality.
	// Without this, each refreshLayout() call queues a NEW lambda, so N
	// repeated layout refreshes fire N scroll-JS executions after 100ms,
	// monotonically increasing UI-thread load and eventually hanging.
	private Runnable refreshLayoutDeferredTask;

	// Service components (keep existing)
	private ChatWebSocketManager websocketManager = null;

	// Diff Engine controller
	private DiffController diffController;

	// Facade components (v2.0.0 refactoring)
	private ChatStateManager stateManager = null;
	private WebSocketFacade webSocketFacade = null;
	private ChatViewFacade chatViewFacade = null;

	// State management is now handled by ChatStateManager (v2.0.0)
	private Runnable cancelButtonTimer = null;
	private boolean cancelButtonTimerActive = false;
	private boolean isProcessingMessage = false;  // 메시지 처리 중 플래그
	private volatile boolean streamCancelled = false;  // 스트림 취소 플래그 (CHUNK 렌더링 스킵용)
	private long lastUpdateTime = 0;

	// Incremental rendering: 마지막 확정된 텍스트 위치 추적
	private int lastConfirmedPosition = 0;
	/** DC-822: 현재 스트리밍 중인 main-lane text segment id. STREAM_END flush 시 segment 래퍼 타겟용. */
	private Integer currentSegmentId = null;

	/** 현재 턴에 DOM에 렌더된 AI 메시지 id (예: req-xxx_ai). HIL resume STREAM_START 판별용. */
	private String lastRenderedAiMessageId = null;

	// DC-714: 첫 TEXT 청크 추적 (Runtime 신호용)
	private volatile boolean firstTextChunk = true;

	/**
	 * 추론(reasoning) 델타 버퍼. 추론 청크는 실측 1~4자짜리가 한 턴에 수백 건 도착하므로
	 * 청크마다 browser.execute 를 쏘면 UI 스레드가 잠긴다. 텍스트 청크와 같은 방식으로
	 * 모아 두었다가 THINKING_FLUSH_INTERVAL 마다 한 번에 넘긴다.
	 * 버퍼에 남은 내용은 답변 텍스트가 도착하거나 스트림이 끝날 때 flush 한다 —
	 * 그래야 추론 블록이 닫히기 전에 마지막 조각까지 들어간다.
	 */
	private final StringBuilder pendingThinking = new StringBuilder();
	private long lastThinkingFlushTime = 0;
	/** 버퍼의 마지막 추론 델타 도착 시각 — 웹뷰가 소요 시간('Thought · 12s')을 재는 기준. */
	private long lastThinkingArrivalTime = 0;
	private static final long THINKING_FLUSH_INTERVAL = 100;

	private static final long CANCEL_BUTTON_DELAY = 0; // 스트림 시작 즉시 취소 버튼 표시

	// Message input history is now managed globally by ChatView
	// (removed local messageHistory field)

	// Tool message tracking
	private java.util.Map<String, String> toolMessageIds = new java.util.HashMap<>();

	/** 파일을 디스크에 쓰는 도구 — 결과 도착 시 해당 파일을 즉시 에디터에 반영한다. */
	private static final java.util.Set<String> FILE_WRITING_TOOLS =
		java.util.Set.of("edit_file", "create_file", "delete_file");

	/**
	 * 편집 도구의 {@code toolCallId} → 대상 파일 경로. tool_call(start) 에서 채우고
	 * tool_result(end) 에서 꺼내 쓴다. 도구 결과는 WS 수신 스레드에서 오므로 동시성 맵.
	 */
	private final java.util.Map<String, String> editedFileByToolCallId =
		new java.util.concurrent.ConcurrentHashMap<>();

	// Autocomplete manager for @ mentions and / commands
	private com.skax.davis.ui.chat.autocomplete.AutocompleteManager autocompleteManager = null;

	// DC-980: RUNNING+WebSocket 연결 시 1회만 슬래시 레지스트리를 강제 재동기화하기 위한 가드.
	private boolean slashRegistrySynced = false;

	// DC-952: ESC handling. 단일 ESC=스트림 취소(스트리밍 중에만), 500ms 내 더블 ESC=입력창 비우기.
	// keyPressed 는 항상 Display 스레드라 단일 스레드지만 기존 필드 컨벤션(volatile)을 따른다.
	private static final long DOUBLE_ESC_DELAY = 500L;
	private volatile long lastEscTime = 0L;

	// Current chat mode (quick/edit/agent)
	private volatile String currentMode = "quick";

	// Code diff tracking

	// DC-836: 서브 atask stream chunk — taskId demux → TAZ #task-content-{taskId}
	private final java.util.Set<String> activeSubTaskIds =
		java.util.Collections.synchronizedSet(new java.util.HashSet<>());
	// DC-2486: WS 리더 스레드(청크 수신)와 Display 스레드(clearChatKeepSession 등의
	// clearSubTaskStreamState 호출)가 동시에 건드릴 수 있어 activeSubTaskIds 와 같이 동기화한다.
	private final java.util.Map<String, StringBuilder> subTaskTextBuffers =
		java.util.Collections.synchronizedMap(new java.util.HashMap<>());
	/** 도구 호출 이후 현재 타임라인 TEXT 세그먼트 시작 오프셋 (버퍼 내). */
	private final java.util.Map<String, Integer> subTaskTextSegmentStart =
		java.util.Collections.synchronizedMap(new java.util.HashMap<>());
	private final java.util.Map<String, Integer> subTaskRenderedLength =
		java.util.Collections.synchronizedMap(new java.util.HashMap<>());
	/** DC-836: VS Code parity — 동시 활성 streamId (HIL S1→S2, Stop fan-out) */
	private final java.util.Set<String> activeStreamIds =
		java.util.Collections.synchronizedSet(new java.util.HashSet<>());
	private final java.util.Set<String> cancelledStreamIds =
		java.util.Collections.synchronizedSet(new java.util.HashSet<>());

	private IPartListener partListener;

	// Track current active editor and its selection listener
	// volatile for thread-safe access from multiple threads (UI thread, dispose, etc.)
	private volatile ITextEditor currentActiveEditor;
	private volatile IFile currentActiveFile;  // Track file associated with currentActiveEditor
	private volatile ISelectionChangedListener currentSelectionListener;

	// Resource selection manager for tracking current selection
	private ResourceSelectionManager resourceSelectionManager;

	// Chat target resource repository (per-tab instance)
	private ChatTargetResourceRepository resourceRepository;

	// Pending image attachments for next chat message
	/** UI 스레드와 WebSocket 리더 스레드(대기열 자동 전송·복원)가 함께 바꾼다 — 접근은 PendingImageList 가 락으로 보호한다. */
	private final PendingImageList pendingImages = new PendingImageList();

	// ===== 응답 중 입력 큐잉 =====
	// 동작 스펙: vscode 레포 docs/convention-guides/chat-input-queueing/README.md.
	// 응답 처리 중(isProcessingMessage) 전송 시도는 즉시 전송 대신 이 큐에 스냅샷으로 쌓이고,
	// 정상 turn 완료(terminal STREAM_END, 취소 아님)에서만 FIFO 로 자동 전송(flush)된다.
	// 취소/에러로 턴이 끝나면 자동 전송하지 않고 입력창으로 복원한다 (오발사 방지).
	private final List<QueuedChatMessage> queuedMessages = new ArrayList<>();
	/**
	 * 자동 전송 중인 대기열 항목. JS 슬래시 판정(davisDispatchQueuedWire)을 거쳐 같은 id 로 전송이 돌아오면
	 * 이 항목의 이미지로 보낸다 — 입력창 첨부 목록(pendingImages)은 다음 입력용이라 건드리지 않는다(DC-2388).
	 */
	private final AtomicReference<QueuedChatMessage> flushingQueued = new AtomicReference<>();
	/** 일반 전송(대기열 자동 전송이 아님)의 대기열 항목 id. */
	public static final int NO_QUEUED_ID = QueuedChatMessage.NO_QUEUED_ID;
	private int queuedMessageIdSeq = 0;

	// DC-607: 탭(ChatContentView)마다 unique csid 발급해 다중 창 환경에서 채팅 세션 분리.
	// 기존엔 PluginUniqueId.getInstance().getId()가 JVM 전역 singleton이라 모든 탭/창이 같은 csid를
	// 공유했고, 한 창에서 보낸 메시지가 다른 창에 동일하게 표시되는 동작이었음. IntelliJ는 ChatPanel
	// (Project window)별로 독립 WebSocket을 가지는 패턴. Eclipse도 동일하게 ChatContentView마다
	// unique csid를 가져 ChatWebSocketManagerRegistry가 각 탭에 별개 manager(=별개 WebSocket)를
	// 발급하도록 한다. Runtime 인스턴스(=프로세스)는 여전히 1개 공유.
	private String csid = PluginUniqueId.createReqId();

	/**
	 * 외부 IDE 플러그인 통합용 — 본 ChatContentView 의 안정적 식별자.
	 * spec ChatResult.tabId 에 매핑된다 (DC-665 codex review HIGH-5).
	 */
	public String getCsid() {
		return csid;
	}
	private String chatSessionId = "";
	private final com.skax.davis.ui.chat.protocol.ChatSessionGuard chatSessionGuard =
		new com.skax.davis.ui.chat.protocol.ChatSessionGuard();

	// ── 세션 루프 상태 (ADR-039) — LoopStatusBroker push 로 갱신 ──
	private volatile java.util.List<java.util.Map<String, Object>> sessionLoops = java.util.Collections.emptyList();
	// 루프가 마지막으로 활성이었던 시각 — 종료 직후 Runtime 이 주입하는 "종료 요약 턴"의
	// 스트림은 패널이 이미 비활성으로 바뀐 뒤 도착한다. 짧은 유예 동안은 루프 턴과 동일하게
	// 입력 잠금 없이 렌더한다 (없으면 stray 스트림으로 취급되어 입력이 잠긴다).
	private volatile long lastLoopActiveAtMs = 0L;
	private static final long LOOP_END_STREAM_GRACE_MS = 60_000L;
	private com.skax.davis.loop.LoopStatusBroker.Listener loopListener;
	private com.skax.davis.loop.LoopStatusBroker.RejectionListener loopRejectionListener;
	// ── 백그라운드 잡 (ADR-051 결정 7) — JobEventBroker envelope 를 webview 리듀서로 전달 ──
	private com.skax.davis.job.JobEventBroker.Listener jobListener;
	private com.skax.davis.job.JobEventBroker.RejectionListener jobRejectionListener;

	// ── 인터리브 스트림(외부 lane) — current 스트림이 열려 있는 동안 도착한 다른
	// reqId 의 스트림 (세션 루프 합성 턴). current 상태를 건드리지 않고 자기 버블에
	// 수집·마감한다. 판별은 StreamLaneUtil.isForeignStream* 참조.
	private final java.util.Map<String, String> foreignStreamReqIds = new java.util.concurrent.ConcurrentHashMap<>(); // streamId → replyTo
	private final java.util.Map<String, StringBuilder> foreignTextBuffers = new java.util.concurrent.ConcurrentHashMap<>(); // replyTo → 미렌더 텍스트
	// lane 텍스트의 segment 메타 (마지막 non-null 값) — 렌더 시 segment 래퍼를 만들어야
	// 타임라인 레일 노드가 생긴다 (bare block 은 레일 CSS 대상이 아님, DC-822/823 구조)
	private final java.util.Map<String, Integer> foreignSegmentIds = new java.util.concurrent.ConcurrentHashMap<>(); // replyTo → segmentId
	private final java.util.Map<String, String> foreignSemanticTypes = new java.util.concurrent.ConcurrentHashMap<>(); // replyTo → semanticType
	private boolean isChatSessionReady = false;
	private boolean isChatSessionRequestPending = false;
	private boolean connectionAttempted = false;  // Tracks if connection attempt was initiated
	// RUNNING 상태에서 WebSocket이 끊겼을 때 자동 재연결 시도 스로틀
	private static final long WS_AUTO_RECONNECT_INTERVAL_MS = 5000;
	private volatile long lastWsAutoReconnectAttemptMs = 0L;
	/** DC-1206: isChatSessionRequestPending 타임아웃 (ms) — 응답 유실 시 복구 */
	private static final long CHAT_SESSION_REQUEST_TIMEOUT_MS = 5000;
	private volatile long chatSessionRequestStartTimeMs = 0L;
	/** DC-1206: SWT Display 타이머로 자동 해제 (응답 없을 때도 복구) */
	private Runnable chatSessionRequestTimeoutCallback = null;
	private volatile boolean chatSessionRequestTimeoutTimerActive = false;
	/** DC-1206: 타이머를 등록한 Display — 취소 시 동일 Display로 timerExec(-1) 해야 취소가 유효 */
	private org.eclipse.swt.widgets.Display chatSessionRequestTimeoutDisplay = null;
	/** DC-1206: 재요청 횟수 제한 — 응답 영구 유실 시 무한 재요청 방지 */
	private static final int MAX_CHAT_SESSION_RETRIES = 3;
	private int chatSessionRetryCount = 0;
	private org.eclipse.jface.util.IPropertyChangeListener externalModeListener;  // 외부 모드 변경 감지
	/** Guard: only send workspace_sync once per connection after auth (VS Code parity; avoids duplicate on repeated auth_state/auth_request valid). */
	private boolean workspaceSyncSentAfterAuth = false;
	/** auth_required 자동 재인증 시도 카운터 (최대 3회, 신기능 2번) */
	private AtomicInteger authRequiredRetryCount = new AtomicInteger(0);
	/** 인증 거부된 요청을 재인증 뒤 한 번만 다시 보내도록 관리 */
	private final AuthRejectionResendGate authResendGate = new AuthRejectionResendGate();
	/** 인증 실패 플래그 — true이면 RuntimeStatusPoller가 상태를 덮어쓰지 않음 */
	private volatile boolean authFailed = false;
	/** 인증 실패 에피소드당 팝업+설정 자동 오픈 1회 제한 게이트 (큐 누적 재오픈 방지) */
	private final AuthFailureDialogGate authFailureDialogGate = new AuthFailureDialogGate();
	private static final int MAX_AUTH_REQUIRED_RETRIES = 3;
	private volatile boolean isHistoryLoading = false;
	private Runnable historyReplayFallbackTimer = null;
	private boolean historyReplayFallbackTimerActive = false;
	/**
	 * 구 runtime(chat_history_load_complete 미지원) 대비 fallback — VSCode ChatContext 10s와 동일.
	 * DC-2648: 재생 시작이 아니라 마지막 수신 프레임부터 잰다(lastHistoryReplayFrameAt).
	 */
	private static final int HISTORY_REPLAY_IDLE_MS = 10_000;
	/** 히스토리 재생 중 마지막으로 프레임을 받은 시각(ms) — 재생 완료 판정 기준 */
	private volatile long lastHistoryReplayFrameAt = 0L;
	/**
	 * Runtime 이 interrupt_expired 로 끝났다고 알린 확인 요청 id — 같은 id 의 INTERRUPT_NOT_PENDING 이
	 * 오면 재개 스트림이 이어진다는 뜻이라 턴을 유지한다. 그 오류가 오면 꺼내 지운다.
	 * ponytail: 오류가 오지 않은 id 는 세션 동안 남는다(만료 1건당 문자열 하나), 늘면 대화 전환 때 비운다.
	 */
	private final java.util.Set<String> runtimeExpiredInterruptIds = java.util.concurrent.ConcurrentHashMap.newKeySet();

	/** DC-822 G: 재생 중 STREAM_START는 있으나 STREAM_END 없는 스트림 추적 (interrupted 복원용) */
	private final java.util.Map<String, String> historyReplayOpenStreams = new java.util.LinkedHashMap<>();

	// LLM configuration status tracking
	private boolean isLlmConfigured = true;
	private String llmErrorMessage = null;

	// Runtime status poller
	private RuntimeStatusPoller runtimeStatusPoller = null;
	private final RuntimeStatusEvaluator runtimeStatusEvaluator = new RuntimeStatusEvaluator();
	/** ProgressAdapter.completed 미발화(뷰 재오픈·캐시 setText) 시 init 중복 방지 */
	private volatile boolean browserInitCompleted = false;
	/** WebView2 controller-ready 후 초기화 시퀀스를 1회만 실행하도록 가드 */
	private volatile boolean browserInitSequenceStarted = false;
	/** warm-up completed 누락 대비 강제 진행 폴백 지연(ms) */
	private static final int BROWSER_WARMUP_READY_FALLBACK_MS = 5_000;
	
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
		if (memento != null) {

		
		}
	}

	/**
	 * Save state to memento
	 * @param memento the memento to save to
	 */
	public void saveState(IMemento memento) {
		logger.debug("ChatContentView saveState to memento..");
	}

	/**
	 * Gets the ChatViewFacade for high-level operations.
	 *
	 * @return the chat view facade
	 * @since 2.0.0
	 */
	public ChatViewFacade getChatViewFacade() {
		return chatViewFacade;
	}

	/**
	 * Initialize Facade components for improved architecture.
	 * This method sets up the State Manager, WebSocket Facade, and View Facade.
	 *
	 * @since 2.0.0
	 */
	private void initializeFacades() {
		// Initialize State Manager
		this.stateManager = new ChatStateManager();
		logger.debug("ChatStateManager initialized");

		// Initialize WebSocket Facade
		this.webSocketFacade = new WebSocketFacade(this.websocketManager);
		logger.debug("WebSocketFacade initialized");

		// Initialize View Facade
		this.chatViewFacade = new ChatViewFacade(
			this.stateManager,
			this.webSocketFacade,
			this, // ChatUIOperations
			this  // ChatBrowserOperations
		);
		logger.debug("ChatViewFacade initialized");
		logger.debug("Facade initialization complete");
	}

	/**
	 * Create the UI control for this chat content view
	 * This replaces the ViewPart's createPartControl method
	 */
	public void createControl() {
		logger.debug("ChatContentView createControl");

		// Initialize service managers
		// Get or create a WebSocket manager for this specific chat session
		this.websocketManager = DavisCodeUI.getPlugin()
			.getWebsocketManagerRegistry()
			.getOrCreate(this.csid);

		// Initialize Facade components (v2.0.0 refactoring)
		initializeFacades();

		// 세션 루프 패널 wiring — broker 목록 push → webview 렌더, 패널 액션은
		// LoopCancelFunction(BrowserFunction) → ChatWebSocketManager 전송.
		// 생성은 wiring 대상이 아니다: /loop 는 일반 chat 텍스트로 Runtime 이 파싱한다.
		this.loopListener = this::onSessionLoopsChanged;
		this.loopRejectionListener = this::showLoopRejectionToast;
		com.skax.davis.loop.LoopStatusBroker.getInstance().addListener(this.loopListener);
		com.skax.davis.loop.LoopStatusBroker.getInstance().addRejectionListener(this.loopRejectionListener);

		// 백그라운드 잡 패널 wiring — broker envelope → webview 리듀서(AxgenticJobs), 패널 액션은
		// JobCancelFunction(BrowserFunction) → ChatWebSocketManager 전송.
		// 생성은 wiring 대상이 아니다: run_command(background=true) 도구 호출이 유일한 생성 경로.
		this.jobListener = this::onJobEnvelope;
		this.jobRejectionListener = this::showJobRejectionToast;
		com.skax.davis.job.JobEventBroker.getInstance().addListener(this.jobListener);
		com.skax.davis.job.JobEventBroker.getInstance().addRejectionListener(this.jobRejectionListener);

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

		// Add ControlListener to browserContainer for real-time resize synchronization.
		// Guards:
		//   (a) Reentrancy flag — browser.setBounds() can trigger native resize
		//       notifications that fire controlResized again, risking a busy
		//       loop (observed as Widget.windowSendEvent / callWindowProc busy
		//       loop on both macOS and Windows).
		//   (b) No-op skip when bounds are unchanged, to avoid needless native
		//       round-trips and spurious resize events.
		browserContainer.addControlListener(new ControlAdapter() {
			private boolean resizing = false;
			@Override
			public void controlResized(ControlEvent e) {
				if (resizing) return;
				if (browser == null || browser.isDisposed()) return;
				if (browserContainer.isDisposed()) return;
				Rectangle newBounds = browserContainer.getClientArea();
				if (newBounds.equals(browser.getBounds())) return;
				try {
					resizing = true;
					browser.setBounds(newBounds);
					browser.redraw();
				} finally {
					resizing = false;
				}
			}
		});

		// Disable right-click context menu and keyboard shortcuts
		setupBrowserRestrictions();
		setupExternalLinkHandler();

		// WebView2(SWT.EDGE) controller 콜드스타트 레이스 회피 (2단계 초기화).
		// new Browser 직후 controller 는 async 초기화 중이라, 지금 BrowserFunction 을 만들면
		// SWT 내부 getWebView() 가 준비를 최대 5초 동기 대기하다 타임아웃나 뷰 생성이 실패한다.
		// 반대로 실 페이지 completed 로 등록을 미루면 재오픈 캐시 로드 시 completed 가 먼저 터져
		// davis* 브릿지가 안 붙는 원래 버그가 재발한다. 두 요구를 모두 만족시키기 위해 warm-up
		// 빈 페이지의 completed(= controller ready) 이후, 실 HTML setText 전에 등록한다.
		startBrowserInitAfterControllerReady();

		// DC-726 후속: tool_approval_request 모달이 SWT dialog로 떠 있는 동안
		// webview의 davis-progress가 STREAM_END로 사라지지 않도록 lifecycle hook
		// 등록. user_question은 webview JS에서 직접 처리하므로 별도 wire 불필요.
		com.skax.davis.ui.chat.interrupt.InterruptManager.setHilLifecycleHooks(
			() -> Display.getDefault().asyncExec(() -> {
				if (browser != null && !browser.isDisposed()) {
					browser.execute("if (typeof window.davisHilEnter === 'function') window.davisHilEnter();");
				}
			}),
			() -> Display.getDefault().asyncExec(() -> {
				if (browser != null && !browser.isDisposed()) {
					browser.execute("if (typeof window.davisHilLeave === 'function') window.davisHilLeave();");
				}
			})
		);

		// Hidden controls container (input moved to HTML, SWT Text kept for Java compat)
		Composite controlsContainer = new Composite(this.sashForm, SWT.NONE);
		controlsContainer.setBackground(new Color(Display.getDefault(), 0, 0, 0));
		GridLayout controlsLayout = new GridLayout(1, false);
		controlsLayout.marginWidth = 0;
		controlsLayout.marginHeight = 0;
		controlsContainer.setLayout(controlsLayout);

		// Create hidden input area (used internally for Java keylistener/autocomplete compat)
		createInputArea(controlsContainer);

		// Browser takes 100%, SWT input hidden (1px to keep alive)
		this.sashForm.setWeights(new int[] { 100, 0 });

		// Check for WebView2 unavailability and show one-time notification
		if (webView2Unavailable && isWindows()) {
			showWebView2UnavailableNotification();
		}

		// Always show welcome message on initialization
		showWelcomeMessage();

		// Setup services if available
		if (this.websocketManager != null) {
			this.websocketManager.addListener(this);
			this.connectionAttempted = false;
		}

		// DC-1322: 채팅 모델 스위처가 소스(개인/프로젝트)·허용 모델 목록을 판단하려면
		// llm_config_status 가 필요 — dispose에서 해제. 실제 조회 요청은 연결 성공 시점
		// (initCommAfterConnected/proceedAfterAuth)에 트리거된다.
		registerLlmConfigListener();

		// Auto-connect to runtime on view open (initial connection).
		// ensureOwnRuntimeBeforeConnect() inside connect() prevents connecting to a foreign runtime.
		Job connectJob = new Job("AXGentic Agent 연결") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				monitor.beginTask("Agent 연결 중...", IProgressMonitor.UNKNOWN);
				try {
					if (websocketManager != null) {
						connectionAttempted = true;
						websocketManager.connect();
					}
				} catch (Exception e) {
					logger.error("Failed to connect via Job", e);
				}
				// RuntimeStatusPoller가 상태를 폴링하므로 별도 체크 불필요
				monitor.done();
				return Status.OK_STATUS;
			}
		};
		connectJob.setUser(false);
		connectJob.schedule(1000);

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
					// When an editor is closed, check if it's the current tracked editor
					if (part instanceof ITextEditor) {
						// If the closed editor is the one we're tracking, remove its listener
						if (part == currentActiveEditor) {
							removeSelectionListener();
							logger.debug("Removed selection listener from closed editor: {}", part.getTitle());
						}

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
	 * Create browser with Edge WebView2 preference on Windows
	 * Edge WebView2 provides better CSS compatibility (gap, backdrop-filter, etc.)
	 * Falls back to default browser if Edge is not available
	 */
	private Browser createBrowser(Composite parent) {
		int style = SWT.NONE;

		// Try to use Edge WebView2 on Windows for better CSS compatibility
		// SWT.EDGE was added in SWT 4.16 (Eclipse 2020-06)
		if (isWindows()) {
			try {
				// Use reflection to check if SWT.EDGE is available
				java.lang.reflect.Field edgeField = SWT.class.getField("EDGE");
				int edgeStyle = edgeField.getInt(null);
				// Try creating with Edge first
				try {
					Browser edgeBrowser = new Browser(parent, edgeStyle);
					logger.debug("Using Edge WebView2 browser");
					return edgeBrowser;
				} catch (Throwable e) {
					// Edge WebView2 runtime not installed (SWTError for missing runtime, Exception for other issues)
					// Fall back to default browser
					logger.debug("Edge WebView2 not available, falling back to default browser: " + e.getMessage());
					webView2Unavailable = true;
				}
			} catch (NoSuchFieldException e) {
				// SWT.EDGE not available in this SWT version
				logger.debug("SWT.EDGE not available in this Eclipse version");
			} catch (Throwable e) {
				logger.debug("Failed to check for Edge support: " + e.getMessage());
			}
		}

		try {
			// Fall back to default browser (SWT.NONE)
			return new Browser(parent, style);
		} catch (Throwable e) {
			// Even default browser creation failed - create placeholder composite and log error
			logger.error("Failed to create browser even with fallback, creating placeholder: " + e.getMessage(), e);
			webView2Unavailable = true;

			// Create placeholder composite with error message
			Composite placeholder = new Composite(parent, SWT.NONE);
			placeholder.setLayout(new GridLayout(1, false));

			// Title label
			org.eclipse.swt.widgets.Label titleLabel = new org.eclipse.swt.widgets.Label(placeholder, SWT.WRAP);
			titleLabel.setText("WebView 부재");
			titleLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

			// Message label
			org.eclipse.swt.widgets.Label msgLabel = new org.eclipse.swt.widgets.Label(placeholder, SWT.WRAP);
			msgLabel.setText("채팅 기능을 사용하려면 WebView2 런타임이 필요합니다.\n아래 링크에서 설치하세요.");
			msgLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

			// This is a fallback and should not happen in practice
			// Return a new Browser anyway to prevent null reference crashes
			return new Browser(parent, style);
		}
	}

	/**
	 * Check if running on Windows
	 */
	private boolean isWindows() {
		String osName = System.getProperty("os.name");
		return osName != null && osName.toLowerCase().contains("win");
	}

	/**
	 * Setup browser restrictions to disable right-click and keyboard shortcuts
	 */
	private void setupBrowserRestrictions() {
		// Method 1: Add key listener to catch keyboard shortcuts
		browser.addKeyListener(new KeyListener() {
			@Override
			public void keyPressed(KeyEvent e) {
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

				// DC-952: ESC 처리. DC-821 이후 입력창이 HTML(<textarea id="chat-input">)로 이전되면서
				// SWT Browser 가 ESC keydown 을 HTML JS 로 넘기지 않아 기존 JS ESC 취소 경로가 단절됐다.
				// F5/Ctrl+L 차단과 동일하게 browser KeyListener 에서 ESC 를 받아 처리한다.
				if (e.keyCode == SWT.ESC) {
					handleEscapeKey();
				}
			}

			@Override
			public void keyReleased(KeyEvent e) {
				// Not needed for blocking
			}
		});

		// Method 2: Disable right-click through JavaScript (mouse listener doesn't support doit field)
		// Right-click blocking will be handled by JavaScript injection in Method 3

		// Method 3: Inject JavaScript to disable context menu and shortcuts
		browser.addProgressListener(new ProgressAdapter() {
			@Override
			public void completed(ProgressEvent event) {
				// Inject JavaScript to disable browser context menu and shortcuts

				try {
					executeJavaScript("if (typeof disableBrowserRestrictions === 'function') { disableBrowserRestrictions(); }");
					logger.debug("Browser restrictions JavaScript injected successfully");

				} catch (Exception ex) {
					logger.warn("Failed to inject browser restrictions JavaScript", ex);
				}
			}
		});

		logger.debug("Browser restrictions setup completed - disabled right-click and keyboard shortcuts");
	}

	/**
	 * DC-952: ESC 키 처리.
	 * <ul>
	 *   <li><b>자동완성 팝업 가드(H2)</b>: 팝업이 떠 있으면 cancel/clear 를 건너뛰고 팝업 닫기에 양보한다.
	 *       (기존 JS ESC 핸들러의 {@code !isAutocompleteVisible()} 가드와 동일한 동작 보존.)</li>
	 *   <li><b>더블 ESC(추가 요건)</b>: {@link #DOUBLE_ESC_DELAY}ms 내 연속 2회 → 입력창을 비운다
	 *       (스트리밍 여부와 무관).</li>
	 *   <li><b>단일 ESC + 스트리밍 가드(M1)</b>: 스트리밍 중(currentStreamId != null)일 때만 스트림을 취소한다.</li>
	 * </ul>
	 */
	private void handleEscapeKey() {
		// H2: 자동완성/슬래시 팝업이 떠 있으면 ESC 를 팝업 닫기에 양보 (cancel/clear 선점 금지).
		if (autocompleteManager != null && autocompleteManager.isPopupVisible()) {
			return;
		}

		// IME 조합(취소) ESC 가드 — 조합 중/직후의 ESC 는 글자 조합 취소이지 스트림 취소·입력 비우기
		// 의도가 아니다. 조합 상태는 HTML textarea(JS)만 알므로 evaluate 로 동기 질의한다.
		// (Windows 한글 IME 는 compositionend 가 ESC 처리보다 먼저 올 수 있어 JS 쪽은
		//  수동 추적 플래그 + 종료 직후 유예창으로 판정 — davisIsImeComposingRecently)
		try {
			if (browser != null && !browser.isDisposed()) {
				Object composing = browser.evaluate(
					"return (typeof davisIsImeComposingRecently === 'function') && davisIsImeComposingRecently();");
				if (Boolean.TRUE.equals(composing)) {
					return;
				}
			}
		} catch (Exception ex) {
			logger.debug("IME composition state query failed - treating as non-composing", ex);
		}

		long now = System.currentTimeMillis();
		if (now - lastEscTime <= DOUBLE_ESC_DELAY) {
			// 더블 ESC: 입력창 비우기 (스트리밍 무관). 표준 3단계 비우기는 JS clearChatInput() 에 위임.
			lastEscTime = 0L;
			SwtUtils.invokeOnDisplayThread(() -> {
				if (browser != null && !browser.isDisposed()) {
					browser.execute("clearChatInput();");
				}
			}, browser);
			return;
		}

		// 단일 ESC: lastEscTime 기록 후, 스트리밍 중일 때만 취소 (M1).
		lastEscTime = now;
		if (stateManager != null && stateManager.getCurrentStreamId() != null) {
			// 취소 제스처를 더블-ESC 입력 비우기와 분리한다. 취소가 발화되면 lastEscTime 을 리셋해,
			// 취소하려고 ESC 를 빠르게 두 번 누른 경우 둘째 ESC 가 clearChatInput() 으로 번져
			// 입력창이 비워지는 것을 막는다(입력 보호). idle 상태의 더블-ESC 비우기는 영향 없음.
			lastEscTime = 0L;
			SwtUtils.invokeOnDisplayThread(() -> {
				if (browser != null && !browser.isDisposed()) {
					browser.execute("davisCancelStream();");
				}
			}, browser);
		}
	}


	/**
	 * Setup browser init job
	 */
	private void setupBrowserInitJob() {
		
		browser.addProgressListener(new ProgressAdapter() {
			@Override
			public void completed(ProgressEvent event) {
				try {
					initViewAfterBrowserLoaded();
				} catch (Exception ex) {
					logger.warn("Failed to register browser init job.", ex);
				}
			}
		});

		logger.debug("Browser init job registered.");
	}

	/**
	 * Setup external link handler to open links in external browser and file paths in Eclipse editor.
	 * Prevents internal browser navigation for http/https links and file paths.
	 */
	private void setupExternalLinkHandler() {
		browser.addLocationListener(new LocationAdapter() {
			@Override
			public void changing(LocationEvent event) {
				String url = event.location;

				// Check if the URL is an external link (http or https)
				if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
					// Prevent internal navigation
					event.doit = false;

					// Open in external browser
					try {
						Program.launch(url);
						logger.debug("Opening external link in browser: {}", url);
					} catch (Exception e) {
						logger.error("Failed to open external link: {}", url, e);
						// Fallback: show error message to user
						Display.getDefault().asyncExec(() -> {
							MessageDialog.openError(
								browser.getShell(),
								"Link Open Error",
								"Failed to open link in external browser: " + url
							);
						});
					}
					return;
				}

				// Check if the URL is a file path (file:// URI, absolute path, or workspace path)
				if (url != null && isFilePath(url)) {
					// Prevent internal navigation
					event.doit = false;

					// Extract file path from URL
					String filePath = extractFilePath(url);

					// Try to open in Eclipse editor
					Display.getDefault().asyncExec(() -> {
						try {
							openFileInEditor(filePath);
						} catch (Exception e) {
							logger.error("Failed to open file in editor: {}", filePath, e);
							MessageDialog.openError(
								browser.getShell(),
								"File Open Error",
								"Failed to open file in editor: " + filePath
							);
						}
					});
					return;
				}

				// Allow internal navigation for other URLs (about:blank, etc.)
			}
		});

		logger.debug("External link and file path handler setup completed");
	}

	/**
	 * Check if the URL is a file path.
	 *
	 * @param url the URL to check
	 * @return true if it's a file path pattern
	 */
	private boolean isFilePath(String url) {
		if (url == null || url.isEmpty()) {
			return false;
		}

		// file:// URI
		if (url.startsWith("file://") || url.startsWith("file:///")) {
			return true;
		}

		// Windows absolute path (C:\..., D:\...)
		if (url.matches("^[A-Za-z]:[\\\\/].*")) {
			return true;
		}

		// Unix absolute path starting with /
		// Exclude internal URLs like about:blank
		if (url.startsWith("/") && !url.contains(":")) {
			return true;
		}

		return false;
	}

	/**
	 * Extract file path from URL or path string.
	 * Handles file:// URIs and various path formats.
	 *
	 * @param url the URL or path string
	 * @return the extracted file path
	 */
	private String extractFilePath(String url) {
		if (url == null) {
			return "";
		}

		// Handle file:// URI
		if (url.startsWith("file:///")) {
			url = url.substring(8); // Remove "file:///"
			// On Windows, file:///C:/path becomes C:/path
			// On Unix, file:///path becomes /path (which is correct)
		} else if (url.startsWith("file://")) {
			url = url.substring(7); // Remove "file://"
		}

		// Decode URL encoding (e.g., %20 -> space)
		try {
			url = java.net.URLDecoder.decode(url, "UTF-8");
		} catch (Exception e) {
			logger.warn("Failed to decode URL: {}", url);
		}

		// Normalize path separators
		url = url.replace('\\', '/');

		return url;
	}

	/**
	 * Open a file in Eclipse editor.
	 * Handles both absolute paths and workspace-relative paths.
	 *
	 * @param filePath the file path (absolute or workspace-relative)
	 * @throws Exception if file cannot be opened
	 */
	private void openFileInEditor(String filePath) throws Exception {
		if (filePath == null || filePath.isEmpty()) {
			logger.warn("Empty file path provided");
			return;
		}

		logger.debug("Attempting to open file in editor: {}", filePath);

		IFile file = null;
		IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();

		// Try to find file from absolute path
		file = com.skax.davis.util.EclipseFileUtil.findFileFromAbsolutePath(filePath);

		// If not found, try as workspace-relative path
		if (file == null) {
			IResource resource = root.findMember(filePath);
			if (resource instanceof IFile) {
				file = (IFile) resource;
			}
		}

		// Open file in editor if found
		if (file != null && file.exists()) {
			IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			IDE.openEditor(page, file);
			logger.debug("Successfully opened file in editor: {}", file.getFullPath());
		} else {
			logger.warn("File not found in workspace: {}", filePath);
			throw new Exception("File not found in workspace: " + filePath);
		}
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
	 * Synchronized to prevent concurrent access during editor switching and disposal
	 */
	private synchronized void registerSelectionListener(ITextEditor textEditor, IFile file) {
		// If same editor, no need to re-register
		if (currentActiveEditor == textEditor) {
			return;
		}

		// Remove listener from previous editor
		removeSelectionListener();

		// Register listener for new editor
		try {
			ISelectionProvider selectionProvider = textEditor.getSelectionProvider();
			if (selectionProvider != null) {
				currentSelectionListener = new ISelectionChangedListener() {
					@Override
					public void selectionChanged(SelectionChangedEvent event) {
						// Update display when selection changes
						updateActiveEditorDisplay(file, textEditor);
						logger.debug("Selection changed in: {}", file.getName());
					}
				};
				selectionProvider.addSelectionChangedListener(currentSelectionListener);
				currentActiveEditor = textEditor;
				currentActiveFile = file;  // Track file for later use when ChatView is activated
				logger.debug("Registered selection listener for: {}", file.getName());
			}
		} catch (Exception e) {
			logger.error("Failed to register selection listener", e);
		}
	}

	/**
	 * Remove selection listener from current active editor
	 * Synchronized to prevent concurrent access during editor switching and disposal
	 */
	private synchronized void removeSelectionListener() {
		if (currentActiveEditor != null && currentSelectionListener != null) {
			try {
				ISelectionProvider selectionProvider =
					currentActiveEditor.getSelectionProvider();
				if (selectionProvider != null) {
					selectionProvider.removeSelectionChangedListener(currentSelectionListener);
					logger.debug("Removed selection listener from previous editor");
				}
			} catch (Exception e) {
				logger.debug("Failed to remove selection listener (editor may be disposed): {}", e.getMessage());
			}
			currentActiveEditor = null;
			currentActiveFile = null;
			currentSelectionListener = null;
		}
	}

	/**
	 * Call js function to handle selected-resource display
	 * 
	 * @param file
	 * @param textEditor
	 */
	private void updateActiveEditorDisplay(IFile file, ITextEditor textEditor) {
		// Only update if this is the active tab
		if (!isActiveTab()) {
			return;
		}

		if (browser != null && !browser.isDisposed()) {
			Display.getDefault().syncExec(() -> {
				if (browser != null && !browser.isDisposed()) {
					try {
						String fileName = file.getName();
						String filePath = file.getFullPath().toString();

						// Try to get selection info
						ITextSelection selection = null;
						try {
							ISelection sel = textEditor.getSelectionProvider().getSelection();
							if (sel instanceof ITextSelection) {
								selection = (ITextSelection) sel;
							}
						} catch (Exception e) {
							// Selection not available
						}

						String jsCall;
						if (selection != null && selection.getLength() > 0) {
							//int start = selection.getOffset();
							//int end = start + selection.getLength();
							int start = selection.getStartLine()+1;
							int end = selection.getEndLine()+1;
							jsCall = String.format("updateSelectedResource('%s', '%s', %d, %d);",
								StringEscapeUtil.escapeJavaScript(fileName),
								StringEscapeUtil.escapeJavaScript(filePath),
								start, end);
						} else {
							jsCall = String.format("updateSelectedResource('%s', '%s', null, null);",
								StringEscapeUtil.escapeJavaScript(fileName),
								StringEscapeUtil.escapeJavaScript(filePath));
						}

						executeJavaScript(jsCall);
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
			Display.getDefault().syncExec(() -> {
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
						// No text editor currently active (e.g., ChatView is active)
						// Use the last tracked editor if available and still valid
						if (currentActiveEditor != null && currentActiveFile != null
								&& currentActiveEditor.getSite() != null
								&& currentActiveEditor.getSite().getShell() != null
								&& !currentActiveEditor.getSite().getShell().isDisposed()) {
							updateActiveEditorDisplay(currentActiveFile, currentActiveEditor);
							logger.debug("Tab activated, restored last tracked editor: {}", currentActiveFile.getName());
						} else {
							logger.debug("Tab activated, but no text editor active and no tracked editor available");
						}
					}
				}
			}
		} catch (Exception e) {
			logger.error("Failed to update active editor on tab activation", e);
		}
	}
	
	/**
	 * WebView2 controller 준비 이후에 BrowserFunction 등록 + 실 HTML 로드를 진행한다.
	 * <p>{@code new Browser(SWT.EDGE)} 직후엔 WebView2 controller 초기화가 async 로 진행 중이라,
	 * 이 시점의 BrowserFunction 생성(내부적으로 execute → getWebView 동기 대기)이 controller
	 * 미준비 시 최대 5초 뒤 "waiting for Edge operation to terminate timed out" 으로 실패한다.
	 * warm-up 빈 페이지 로드의 completed(= controller ready)를 신호로 삼아 그 뒤에 등록·로드한다.
	 * ({@code setText}/navigate 는 async 라 warm-up 트리거 자체는 blocking 하지 않는다.)</p>
	 */
	private void startBrowserInitAfterControllerReady() {
		final ProgressAdapter warmupListener = new ProgressAdapter() {
			@Override
			public void completed(ProgressEvent event) {
				if (browser != null && !browser.isDisposed()) {
					browser.removeProgressListener(this);
				}
				runBrowserInitSequence();
			}
		};
		browser.addProgressListener(warmupListener);

		// warm-up 트리거: 캐시 대상이 아닌 최소 문서로 controller 초기화를 강제하고 completed 를 발화시킨다.
		browser.setText("<!DOCTYPE html><html><head></head><body></body></html>");

		// completed 가 끝내 오지 않는 극단 케이스(이벤트 누락) 대비 강제 진행 폴백.
		Display.getDefault().timerExec(BROWSER_WARMUP_READY_FALLBACK_MS, () -> {
			if (browser != null && !browser.isDisposed() && !browserInitSequenceStarted) {
				browser.removeProgressListener(warmupListener);
				runBrowserInitSequence();
			}
		});
	}

	/**
	 * controller-ready 확정 후 1회만 실행되는 실제 초기화 시퀀스.
	 * 등록은 실 HTML setText "전" 이라 재오픈 캐시 로드 시에도 davis* 브릿지 바인딩이 보존된다.
	 */
	private void runBrowserInitSequence() {
		if (browserInitSequenceStarted) {
			return;
		}
		browserInitSequenceStarted = true;
		if (browser == null || browser.isDisposed()) {
			return;
		}

		// 실 페이지 로드 completed → initViewAfterBrowserLoaded 리스너
		setupBrowserInitJob();

		// BrowserFunction 등록. warm-up 후라 controller ready 이나, 잔여 콜드스타트는 graceful degrade.
		try {
			initializeBrowserFunctions();
		} catch (org.eclipse.swt.SWTException e) {
			logger.error("BrowserFunction 등록 실패 — 채팅창이 제한 동작할 수 있음", e);
		}

		// 실 HTML 로드 (→ 실 completed → 브릿지·폴러 기동)
		initializeBrowser();

		// completed 누락 대비 브릿지·폴러 기동 폴백
		scheduleBrowserInitFallback();
	}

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

		// 웹뷰가 새로 로드되는 시점마다 push 중복 제거 키를 리셋해 현재 상태를 한 번 push 한다.
		this.lastPushedReasoningEffortJson = null;

		// 생각 강도 선택 — JS 가 고른 공식 값을 보내면 현재 대화로 기억한다.
		// 기억 상태의 주인은 Java 이므로 push 로 되돌려 주고 JS 는 그 값만 렌더한다.
		new org.eclipse.swt.browser.BrowserFunction(this.browser, "davisSelectReasoningEffort") {
			@Override
			public Object function(Object[] arguments) {
				final String value = (arguments.length > 0 && arguments[0] instanceof String)
						? (String) arguments[0] : null;
				Display.getDefault().asyncExec(() -> {
					if (websocketManager != null) {
						websocketManager.getReasoningEffortState().select(ChatContentView.this.chatSessionId, value);
						pushReasoningEffortStateToBrowser();
					}
				});
				return null;
			}
		};

		// 모델 선택 — 웹뷰가 고른 모델(해제는 null)을 알려 주면 Java 가 생각 강도 노출 여부를
		// 다시 판정해 push 한다. 모델 선택은 웹뷰 상태이고 Java 는 전송 직전에도 받으므로 같은 경로를 쓴다.
		new org.eclipse.swt.browser.BrowserFunction(this.browser, "davisSelectModelOverride") {
			@Override
			public Object function(Object[] arguments) {
				final String model = (arguments.length > 0 && arguments[0] instanceof String)
						? (String) arguments[0] : null;
				Display.getDefault().asyncExec(() -> setSelectedModel(model));
				return null;
			}
		};

		// DOMContentLoaded → Java: ProgressAdapter.completed 미발화(뷰 재오픈) 폴백
		new org.eclipse.swt.browser.BrowserFunction(this.browser, "davisNotifyBrowserReady") {
			@Override
			public Object function(Object[] arguments) {
				Display.getDefault().asyncExec(() -> initViewAfterBrowserLoaded());
				return null;
			}
		};

		// Register runtime action browser function
		new RuntimeActionBrowserFunction(this.browser, "davisRuntimeAction");

		// Setup announcement listener (DC-487: runtime push)
		com.skax.davis.ui.announcement.AnnouncementManager.getInstance().addListener(json -> {
			if (!com.skax.davis.ui.preference.DavisPreferenceUtil.isAnnouncementPushEnabled()) return;
			SwtUtils.invokeOnDisplayThread(() -> {
				if (this.browser != null && !this.browser.isDisposed()) {
					String escaped = com.skax.davis.util.StringEscapeUtil.escapeJavaScript(json);
					this.browser.execute("showPushAnnouncement('" + escaped + "');");
				}
			}, this.browser);
		});

		// [20260319] settings.json 읽기/쓰기 비활성화 — LoadSettings/SaveSettings BrowserFunction 제거

		// Register runtime preferences browser functions
		// (Runtime 설정은 메인 설정 페이지에 통합 — 두 JS 진입점 모두 같은 페이지를 연다)
		new RuntimePreferencesBrowserFunction(this.browser, "davisGetRuntimePreferences");
		new OpenPreferencesBrowserFunction(this.browser, "davisOpenRuntimePreferences");
		new OpenPreferencesBrowserFunction(this.browser, "davisOpenPreferences");

		// DC-821: HTML 입력창 우클릭 → "최근 메시지" SWT 메뉴 표시
		new RecentMessagesMenuBrowserFunction(this.browser, "davisShowRecentMessages");

		// DC-980: JS 가 '/' 오픈 시 레지스트리를 재요청 → builtin+runtime 병합 push.
		// 프로젝트 agent/skill 은 세션 인증·컨텍스트 로드가 끝난 뒤에야 런타임 캐시에 채워지므로(§6),
		// 최초 fetch 가 인증 전이면 agent 0개로 굳는다. 명시적 요청 시 캐시를 무효화·재로딩해 최신 목록을 가져온다(강제 refresh).
		new org.eclipse.swt.browser.BrowserFunction(this.browser, "davisRequestSlashRegistry") {
			@Override
			public Object function(Object[] arguments) {
				if (autocompleteManager != null) {
					autocompleteManager.refreshAndPushRegistry();
				}
				return null;
			}
		};

		// RuntimeStatusPoller is created here but started in initViewAfterBrowserLoaded()
		// to ensure Browser HTML (including updateRuntimeStatus JS function) is fully loaded.
		this.runtimeStatusPoller = new RuntimeStatusPoller();
	}

	/**
	 * BrowserFunction for handling runtime action button clicks
	 */
	private class RuntimeActionBrowserFunction extends org.eclipse.swt.browser.BrowserFunction {
		public RuntimeActionBrowserFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			if (arguments.length < 1) return null;

			String action = String.valueOf(arguments[0]);
			logger.info("Runtime action requested from browser: {}", action);

			// Execute action in background
			Display.getDefault().asyncExec(() -> {
				executeRuntimeAction(action);
			});

			return null;
		}
	}

	/**
	 * DC-821: BrowserFunction — HTML 입력창 우클릭 시 "최근 메시지" 컨텍스트 메뉴 표시
	 */
	private class RecentMessagesMenuBrowserFunction extends org.eclipse.swt.browser.BrowserFunction {
		public RecentMessagesMenuBrowserFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			showRecentRequestMessageMenu();
			return null;
		}
	}

	// [20260319] settings.json 읽기/쓰기 비활성화 — LoadSettings/SaveSettings BrowserFunction 클래스 제거

	/**
	 * BrowserFunction for getting Runtime preferences from Eclipse Preferences
	 * Returns JSON with stable_only, auto_update_check settings
	 */
	private class RuntimePreferencesBrowserFunction extends org.eclipse.swt.browser.BrowserFunction {
		public RuntimePreferencesBrowserFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			try {
				boolean stableOnly = DavisPreferenceUtil.isRuntimeStableOnly();
				boolean autoUpdateCheck = DavisPreferenceUtil.isRuntimeAutoUpdateCheck();

				// JSON 형태로 반환
				StringBuilder json = new StringBuilder();
				json.append("{");
				json.append("\"stable_only\":").append(stableOnly).append(",");
				json.append("\"auto_update_check\":").append(autoUpdateCheck);
				json.append("}");

				logger.debug("Runtime preferences: {}", json.toString());
				return json.toString();
			} catch (Exception e) {
				logger.error("Failed to get runtime preferences", e);
				return "{\"stable_only\":true,\"auto_update_check\":true}";
			}
		}
	}

	/**
	 * BrowserFunction for opening Eclipse DAVIS Code main Preferences page
	 */
	private class OpenPreferencesBrowserFunction extends org.eclipse.swt.browser.BrowserFunction {
		private static final String DAVIS_PREFERENCE_PAGE_ID = "com.skax.davis.ui.preference.DavisPreferencePage";

		public OpenPreferencesBrowserFunction(Browser browser, String name) {
			super(browser, name);
		}

		@Override
		public Object function(Object[] arguments) {
			logger.debug("Opening DAVIS Code preferences page from JavaScript");
			Display.getDefault().asyncExec(() -> {
				org.eclipse.swt.widgets.Shell shell = Display.getDefault().getActiveShell();
				org.eclipse.jface.preference.PreferenceDialog dialog = new org.eclipse.jface.preference.PreferenceDialog(
					shell, PlatformUI.getWorkbench().getPreferenceManager());
				dialog.setSelectedNode(DAVIS_PREFERENCE_PAGE_ID);
				dialog.open();
			});
			return null;
		}
	}

	/**
	 * Execute runtime action based on button click
	 */
	private void executeRuntimeAction(String action) {
		// install/update 액션은 Admin Backend URL이 필요
		if ("install".equals(action) || "update".equals(action)) {
			String adminUrl = DavisPreferenceUtil.getAdminBackendUrl();
			if (adminUrl == null || adminUrl.isEmpty()) {
				// Eclipse Preferences 페이지 열기 (서버 주소 입력 필요)
				SwtUtils.invokeOnDisplayThread(() -> {
					MessageDialog.openInformation(
						Display.getDefault().getActiveShell(),
						"서버 주소 필요",
						"Runtime 설치를 위해 서버 주소를 먼저 설정해주세요.");
					org.eclipse.jface.preference.PreferenceDialog dialog = new org.eclipse.jface.preference.PreferenceDialog(
						Display.getDefault().getActiveShell(),
						PlatformUI.getWorkbench().getPreferenceManager());
					dialog.setSelectedNode("com.skax.davis.ui.preference.DavisPreferencePage");
					dialog.open();
				}, this.browser);
				return;
			}
		}

		final RuntimeManager runtimeMgr = RuntimeManager.getInstance();

		Job job = new Job("AXGentic Runtime " + action) {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					switch (action) {
						case "install":
							monitor.setTaskName("Runtime 설치 중...");
							runtimeMgr.downloadOnly(monitor);
							runtimeMgr.start();
							break;
						case "start":
							monitor.setTaskName("Runtime 시작 중...");
							runtimeMgr.start();
							break;
						case "restart":
							// 다른 클라이언트 연결·진행 중인 작업이 있으면 먼저 묻는다 — 락 밖에서 (ADR-063)
							if (!runtimeMgr.confirmStopIfShared()) {
								logger.info("Runtime restart cancelled by user: runtime is in use");
								return Status.CANCEL_STATUS;
							}
							monitor.setTaskName("Runtime 리로드 중...");
							runtimeMgr.restart();
							break;
						case "update":
							monitor.setTaskName(VersionLabels.UPDATING_TASK + "...");
							// 자기 런타임은 다른 IDE 런타임 종료 동의 뒤에 downloadOnly 안에서 멈춘다 —
							// 여기서 먼저 멈추면 거절해도 이미 꺼진 뒤다
							runtimeMgr.downloadOnly(monitor);
							runtimeMgr.start();
							break;
						default:
							logger.warn("Unknown runtime action: {}", action);
							return Status.CANCEL_STATUS;
					}

					// Force status update after action completes
					if (runtimeStatusPoller != null) {
						runtimeStatusPoller.forceUpdate();
					}

					// Connect WebSocket after runtime start/restart (user-initiated action).
					// Uses connectManually() so ensureOwnRuntimeBeforeConnect() verifies ownership.
					if ("start".equals(action) || "restart".equals(action)
							|| "install".equals(action) || "update".equals(action)) {
						Display.getDefault().asyncExec(() -> {
							if (chatViewFacade != null) {
								chatViewFacade.retryConnection();
							}
						});
					}

					return Status.OK_STATUS;
				} catch (com.skax.davis.runtime.ForeignRuntimeShutdownDeclined e) {
					// 다른 IDE 런타임 종료에 동의하지 않은 것은 실패가 아니라 취소다
					logger.info("Runtime {} cancelled: {}", action, e.getMessage());
					if (runtimeStatusPoller != null) {
						runtimeStatusPoller.forceUpdate();
					}
					return Status.CANCEL_STATUS;
				} catch (Exception e) {
					logger.error("Failed to execute runtime action: {}", action, e);
					return new Status(IStatus.ERROR, DavisCodeUI.PLUGIN_ID,
						"Runtime " + action + " 실패: " + e.getMessage(), e);
				}
			}
		};

		job.setUser(true);
		job.schedule();
	}

	private void createInputArea(Composite parent) {
		// Create input container
		Composite inputContainer = new Composite(parent, SWT.NONE);
		if (DavisPreferenceUtil.isDarkTheme()) {
			inputContainer.setBackground(new Color(Display.getDefault(), 45, 51, 59));  // #2d333b (dark)
		} else {
			inputContainer.setBackground(new Color(Display.getDefault(), 246, 248, 250));  // #f6f8fa (light)
		}
		GridLayout inputLayout = new GridLayout(2, false);
		inputLayout.marginWidth = 0;
		inputLayout.marginHeight = 0;
		inputLayout.horizontalSpacing = 5;
		inputContainer.setLayout(inputLayout);
		inputContainer.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

		// Create input text area
		this.inputArea = new Text(inputContainer, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL);
		this.inputArea.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		// Hidden SWT Text - used internally for Java compat only (UI is HTML textarea)
		// Input starts enabled - HTML textarea handles visual enable/disable
		this.inputArea.setEnabled(true);

		// Setup drag and drop support for input area
		setupInputDropTarget(this.inputArea);

		// Add recent req msg context menu
		createRecentRequestMessageMenu(this.inputArea);

		// Setup autocomplete manager for @ mentions and / commands
		this.autocompleteManager = new com.skax.davis.ui.chat.autocomplete.AutocompleteManager(this.inputArea, this.browser);
		this.autocompleteManager.setOnItemSelected((item, triggerIndex) -> {
			// When @ file is selected, auto-register it as a resource
			if (item.getType() == com.skax.davis.ui.chat.autocomplete.AutocompleteItem.ItemType.FILE
				|| item.getType() == com.skax.davis.ui.chat.autocomplete.AutocompleteItem.ItemType.DIRECTORY) {
				if (item.getAbsolutePath() != null) {
					org.eclipse.core.resources.IResource resource = com.skax.davis.util.ResourceUtil.findResourceByAbsolutePath(item.getAbsolutePath());
					if (resource != null) {
						addResourceToChat(resource);
					}
				}
			}
		});

		// Add ModifyListener for autocomplete trigger detection
		// Use asyncExec to ensure caret position is updated after the modify event
		this.inputArea.addModifyListener(e -> {
			if (autocompleteManager != null) {
				Display.getDefault().asyncExec(() -> {
					if (inputArea != null && !inputArea.isDisposed() && autocompleteManager != null) {
						autocompleteManager.handleTextModified();
					}
				});
			}
		});

		// Add KeyListener to handle Enter key
		// - Plain Enter: send message
		// - Shift+Enter, Ctrl+Enter: allow newline for multiline input
		this.inputArea.addKeyListener(new KeyListener() {
			@Override
			public void keyPressed(KeyEvent e) {
				// Let autocomplete consume key events first (↑↓/Enter/Esc/Tab)
				if (autocompleteManager != null && autocompleteManager.handleKeyPressed(e)) {
					e.doit = false;
					return;
				}

				// Check if Enter key is pressed
				if (e.keyCode == SWT.CR || e.keyCode == SWT.LF || e.keyCode == SWT.KEYPAD_CR) {
					// Allow newline if any modifier key is pressed
					if ((e.stateMask & (SWT.SHIFT | SWT.CTRL | SWT.ALT)) != 0) {
						// Shift+Enter, Ctrl+Enter, Alt+Enter: allow newline (do nothing)
						return;
					}

					// Plain Enter: prevent default behavior and send message
					e.doit = false;

					String text = inputArea.getText().trim();
					if (!text.isEmpty() && ChatContentView.this.stateManager.isInputEnabled()) {
						// Clear input and send message
						inputArea.setText("");
						handleSendMessage(text);
					}
				}

				// Ctrl+L: Clear chat
				if (e.keyCode == 'l' && (e.stateMask & SWT.CTRL) != 0) {
					e.doit = false;
					SwtUtils.invokeOnDisplayThread(() -> {
						if (browser != null && !browser.isDisposed()) {
							browser.execute("davisClearChatKeepSession();");
						}
					}, browser);
				}

				// DC-952: 기존 ESC 취소 핸들러 제거. DC-821 이후 입력창이 HTML <textarea> 로 이전되어
				// 이 (hidden SWT Text) 리스너는 ESC keydown 을 받지 못하는 죽은 코드였다.
				// ESC 처리는 browser KeyListener 의 handleEscapeKey() 로 일원화한다.
			}

			@Override
			public void keyReleased(KeyEvent e) {
				// Not used
			}
		});

		// Send button is now in the status area (HTML), no longer needed here
	}

	/**
	 * Create recent req msg context menu for input area
	 */
	private void createRecentRequestMessageMenu(Text inputText) {
		Menu contextMenu = new Menu(inputText);
		inputText.setMenu(contextMenu);
		// DC-821: HTML 입력창 우클릭에서 프로그램적으로 띄우기 위해 보관
		this.recentRequestMenu = contextMenu;

		// Add menu items when the menu is about to show
		contextMenu.addMenuListener(new MenuListener() {
			@Override
			public void menuShown(MenuEvent e) {
				// Clear existing items
				for (MenuItem item : contextMenu.getItems()) {
					item.dispose();
				}

				// Get global recent msg from ChatView
				List<String> recentReqMsg = (parentView != null) ? parentView.getRecentRequestMessage() : new java.util.ArrayList<>();
					// DC-821: 최근 5개만 표시
					if (recentReqMsg.size() > 5) recentReqMsg = new java.util.ArrayList<>(recentReqMsg.subList(0, 5));

				// Add message history items
				if (recentReqMsg.isEmpty()) {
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
					for (String message : recentReqMsg) {
						MenuItem historyItem = new MenuItem(contextMenu, SWT.NONE);
						String displayText = message.length() > 50 ?
							message.substring(0, 47) + "..." : message;
						historyItem.setText(displayText);
						historyItem.setToolTipText(message);

						historyItem.addSelectionListener(new SelectionAdapter() {
							@Override
							public void widgetSelected(SelectionEvent e) {
								// DC-821: 입력창이 HTML로 이전됨 - 선택 메시지를 HTML #chat-input에 채운다.
								setHtmlInputText(message);
							}
						});
					}
				}
			}

			@Override
			public void menuHidden(MenuEvent e) {
				// No action needed
			}
		});
	}

	/**
	 * DC-821: HTML #chat-input에 텍스트를 채워넣는다 (최근 메시지 선택 시).
	 */
	private void setHtmlInputText(String message) {
		if (browser == null || browser.isDisposed() || message == null) return;
		String esc = message
			.replace("\\", "\\\\")
			.replace("'", "\\'")
			.replace("\r", "")
			.replace("\n", "\\n");
		browser.execute("(function(){var i=document.getElementById('chat-input');"
			+ " if(i){ i.value='" + esc + "'; i.focus();"
			+ " try{ i.dispatchEvent(new Event('input',{bubbles:true})); }catch(e){}"
			+ " var L=i.value.length; try{ i.setSelectionRange(L,L); }catch(e){} } })();");
	}

	/**
	 * DC-821: HTML 입력창 우클릭 시 "최근 메시지" SWT 컨텍스트 메뉴를 마우스 위치에 띄운다.
	 */
	private void showRecentRequestMessageMenu() {
		SwtUtils.invokeOnDisplayThread(() -> {
			if (recentRequestMenu != null && !recentRequestMenu.isDisposed()) {
				recentRequestMenu.setLocation(Display.getDefault().getCursorLocation());
				recentRequestMenu.setVisible(true);
			}
		}, browser);
	}

	/**
	 * Setup drag and drop support for input text area using Strategy Pattern.
	 *
	 * <p>This method creates a {@link TransferHandlerFactory} which manages
	 * different transfer handlers for different types of dropped data.</p>
	 *
	 * <p>Refactored in v2.1.0 to use Strategy Pattern for better extensibility
	 * and testability.</p>
	 *
	 * @param inputText the input text widget
	 */
	private void setupInputDropTarget(Text inputText) {
		// Create transfer handler factory with this view as resource operations provider
		TransferHandlerFactory handlerFactory = new TransferHandlerFactory(this);

		// Create drop target with COPY operation
		DropTarget dropTarget = new DropTarget(inputText, DND.DROP_COPY | DND.DROP_DEFAULT);

		// Set supported transfer types from factory
		dropTarget.setTransfer(handlerFactory.getSupportedTransfers());

		// Store original background color for visual feedback
		final Color originalBackground = inputText.getBackground();
		final Color dropHighlight;
		if (DavisPreferenceUtil.isDarkTheme()) {
			dropHighlight = new Color(Display.getCurrent(), 45, 51, 59);  // #2d333b (dark)
		} else {
			dropHighlight = new Color(Display.getCurrent(), 231, 234, 237);  // #e7eaed (light)
		}

		// Add drop listener with strategy pattern delegation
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

				// Validate dropped data
				if (event.data == null) {
					event.detail = DND.DROP_NONE;
					logger.warn("Drop event received with null data");
					return;
				}

				// Delegate to appropriate handler using Strategy Pattern
				handlerFactory.getHandler(event.currentDataType)
					.ifPresentOrElse(
						handler -> {
							DropResult result = handler.handleTransfer(event.data);
							if (result.hasProcessed()) {
								logger.debug("Drop processed - Added: {}, Skipped: {}",
									result.addedCount(), result.skippedCount());
							}
						},
						() -> {
							logger.warn("No handler found for transfer type: {}",
								event.currentDataType.type);
							event.detail = DND.DROP_NONE;
						}
					);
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
	 * Add resource to chat target repository.
	 *
	 * <p>Reuses logic from AddToChatResourceHandler.</p>
	 *
	 * @param resource the resource to add
	 * @return true if added, false if skipped (duplicate or error)
	 */
	@Override
	public boolean addResourceToChat(IResource resource) {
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
		SwtUtils.invokeOnDisplayThread(() -> {
			this.browser.execute("showStatus('로딩 중...');");
		}, this.browser);
	}
	*/
	
	private void showWelcomeMessage() {
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript("showWelcomeMessage();");
		}, this.browser);
	}
	
	
	private void hideWelcomeMessage() {
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript("hideWelcomeMessage();");
		}, this.browser);
	}

	/**
	 * Show one-time WebView2 unavailability notification.
	 * Uses preference store to ensure the notification is shown only once per workspace.
	 */
	private void showWebView2UnavailableNotification() {
		final String WEBVIEW2_NOTIFIED_KEY = "webview2_unavailable_notified";
		org.eclipse.jface.preference.IPreferenceStore preferenceStore = DavisCodeUI.getPlugin().getPreferenceStore();

		// Check if we've already shown this notification
		if (preferenceStore.getBoolean(WEBVIEW2_NOTIFIED_KEY)) {
			return;
		}

		// Mark notification as shown
		preferenceStore.setValue(WEBVIEW2_NOTIFIED_KEY, true);

		// Show one-time dialog
		SwtUtils.invokeOnDisplayThread(() -> {
			MessageDialog.openWarning(
				null,
				"WebView2 Runtime Not Found",
				"WebView2 runtime is not installed on this system.\n\n" +
				"For optimal chat experience, please install Microsoft Edge WebView2 Runtime:\n" +
				"https://developer.microsoft.com/en-us/microsoft-edge/webview2/\n\n" +
				"The chat may work with limited functionality, but installation is recommended."
			);
		}, this.browser);
	}

	/*
	private void showChatInterface() {
		SwtUtils.invokeOnDisplayThread(() -> {
			this.browser.execute("showChatInterface();");
		}, this.browser);
	}
	*/

	// Removed: createHtmlTemplate(), loadResourceFile(), getCssContent(), getJsContent()
	// These methods are now handled by ChatViewHtmlLoader

	/**
	 * 외부 IDE 호출 가드용 — 직전 채팅 응답이 아직 stream 종료되지 않았는지 반환.
	 *
	 * <p>spec §6.2 busy 가드 정책. SendToChatHandler 가 autoSubmit=true 분기에서
	 * 본 값이 true 면 `chat_busy` 로 abort 한다.</p>
	 *
	 * <p>UI thread 에서 호출해야 한다 (handleSendMessage 본문이 동일 thread 에서
	 * isProcessingMessage 를 true/false 토글하므로).</p>
	 *
	 * @return 채팅 응답 진행 중이면 true
	 */
	public boolean isChatBusy() {
		return this.isProcessingMessage;
	}

	/**
	 * 외부 IDE 호출 가드용 — 사용자가 입력란에 prompt 를 작성 중인지 반환.
	 *
	 * <p>spec §6.2 busy 가드 정책. SendToChatHandler 가 autoSubmit=true 분기에서
	 * 본 값이 true 면 `prompt_input_busy` 로 abort 한다 — 외부 IDE 호출로
	 * 사용자가 작성 중인 텍스트를 덮어쓰지 않게 한다.</p>
	 *
	 * <p>UI thread 에서만 호출 가능 (SWT widget access).</p>
	 *
	 * @return 입력란에 비어있지 않은 텍스트가 있으면 true. inputArea 가 dispose 됐거나 null 이면 false.
	 */
	public boolean isPromptInputBusy() {
		if (this.inputArea == null || this.inputArea.isDisposed()) {
			return false;
		}
		String text = this.inputArea.getText();
		return text != null && !text.trim().isEmpty();
	}

	/**
	 * Backward-compat 진입점 — 기존 SendMessageFunction 등 void 시그니처 호출자를 위해
	 * void overload 를 보존한다 (DC-665 codex review HIGH-8). 새 code 는
	 * {@link #handleSendMessage(String)} String 반환 버전을 사용한다.
	 */
	public void handleSendMessageVoid(String message) {
		handleSendMessage(message);
	}

	public String handleSendMessage(String message) {
		return handleSendMessage(message, NO_QUEUED_ID);
	}

	/**
	 * @param queuedId 대기열 자동 전송이면 그 항목 id, 일반 전송이면 {@link #NO_QUEUED_ID}.
	 *                 자동 전송은 항목의 이미지만 보내고 입력창 첨부 이미지는 남긴다.
	 */
	public String handleSendMessage(String message, int queuedId) {
		final QueuedChatMessage flushed = QueuedChatMessage.claimFlushed(this.flushingQueued, queuedId);

		if(message.trim().isEmpty()) return null;
		if (!hasValidChatSession()) {
			logger.warn("Chat send blocked: no valid chat session (ready={}, pending={}, chatId={})",
				this.isChatSessionReady, this.isChatSessionRequestPending, this.chatSessionId);
			setInputEnabled(false);
			requeueBlockedFlush(flushed);
			return null;
		}
		if (authServerRetry.isWaiting()) {
			// 보내도 런타임이 미인증으로 반려한다 — 입력은 지우지 않고 알린다
			logger.warn("Chat send blocked: waiting for authentication");
			showCommandWarning(AuthServerRetry.NOT_SENT_NOTICE);
			requeueBlockedFlush(flushed);
			return null;
		}

		// 응답 진행 중 전송 시도 → 즉시 전송 대신 큐잉 (입력 시점 이미지 스냅샷 포함).
		// flush 는 정상 turn 완료(STREAM_END terminal) 경로의 maybeFlushQueuedMessage 가 수행.
		// HIL 카드 대기도 포함 — 루프 턴 HIL 은 isProcessingMessage 를 세우지 않으므로(입력
		// 비잠금) 이게 없으면 카드 대기 중 입력이 즉시 전송돼 턴 뮤텍스에 매달린다.
		if (this.isProcessingMessage
				|| (this.websocketManager != null && this.websocketManager.hasActiveInterrupts())) {
			QueuedChatMessage queued = enqueueQueuedMessage(message.trim(), flushed);
			// 턴 도중 입력(ADR-071): 기능이 있으면 대기열에 둔 채 즉시 전송한다. 없으면(구버전
			// Runtime·슬래시 명령) 종전대로 로컬 대기열에서 턴 종료 뒤 전송.
			if (MidTurnInputPolicy.shouldSendImmediately(
					this.websocketManager != null && this.websocketManager.isMidTurnInputSupported(), queued.wire)) {
				sendMidTurnInput(queued);
			}
			return null;
		}

		// diff 세션 초기화 (어떤 경로로 전송하든 공통 처리)
		if (getDiffController() != null) {
			getDiffController().discardPendingDiffs();
		}

		if (this.websocketManager != null) {
			// Add message to recent area
			addToRecentRequestMessage(message);

			this.isProcessingMessage = true;  // 메시지 처리 시작
			this.isHistoryLoading = false;
			clearStreamLaneTracking();

			// Clear input — 입력창은 잠그지 않는다(응답 중 큐잉 입력 허용).
			// 전송 버튼만 비활성(취소 버튼이 대체), SWT/HTML textarea 는 enabled 유지.
			SwtUtils.invokeOnDisplayThread(() -> {
				this.inputArea.setText("");
				this.setProcessingInputState();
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
			String tempReqId = PluginUniqueId.createReqId();
			// 루프 턴은 입력 비잠금이라 스트리밍 도중에도 전송이 가능하다. current 를 새 사용자
			// 요청으로 전환하기 전에, 진행 중이던 스트림을 외부 lane 으로 강등해 잔여 청크·종료가
			// current(=새 사용자 턴) 상태를 오염시키지 않게 한다.
			demoteActiveCurrentStreamToForeignLane();
			this.stateManager.setCurrentReqId(tempReqId);
			this.lastRenderedAiMessageId = null;

			// DC-1322: 직전 사용자 턴과 실제 적용 모델이 다르면 새 버블 앞에 전환 안내선 삽입.
			maybeInsertModelChangeDivider(resolveEffectiveModel(this.selectedModel));

			// Add user message immediately (synchronously) to ensure proper ordering
			appendUserMessageSync(tempReqId, message);

			// 보낼 이미지 — 일반 전송은 첨부 목록을 꺼내 비우고, 자동 전송은 대기열 항목의 이미지만 쓴다.
			List<ImageAttachmentItem> imagesToSend = QueuedChatMessage.imagesToSend(flushed, pendingImages);
			if (imagesToSend.isEmpty()) {
				imagesToSend = null;
			} else {
				// DC-949: 전송 버블에 첨부 이미지 썸네일 렌더
				appendUserMessageImagesFromItems(tempReqId, imagesToSend);
				if (flushed == null) {
					// 첨부 목록을 비웠으니 미리보기도 비운다 (자동 전송은 첨부 목록을 그대로 둔다)
					SwtUtils.invokeOnDisplayThread(() -> {
						executeJavaScript("clearImagePreviews();");
					}, this.browser);
				}
				logger.debug("Sending message with {} attached images", imagesToSend.size());
			}

			// Set mode on WebSocket manager before sending
			this.websocketManager.setChatMode(this.currentMode);
			this.websocketManager.setEditMode(this.editMode);
			// DC-1322: 요청별 모델 오버라이드 — 선택돼 있으면 이 메시지에도 그대로 실린다.
			this.websocketManager.setSelectedModel(this.selectedModel);

			// Send to websocket with the same reqId
			// Note: We override the reqId in the message to match our tempReqId
			String reqId = this.websocketManager.sendChatMessageWithCurrentResource(message, currentResource, activeEditorEnabled, resourceRepository, imagesToSend);
			this.stateManager.setCurrentReqId(reqId);
			return reqId;
		}
		requeueBlockedFlush(flushed);
		return null;
	}

	/**
	 * 자동 전송이 전송 직전에 막힌 항목을 대기열 맨 앞에 되돌리고 칩을 다시 그린 뒤 한 줄로 알린다 (DC-2388).
	 * 일반 전송(항목 없음)이면 아무것도 하지 않는다.
	 */
	private void requeueBlockedFlush(QueuedChatMessage blocked) {
		if (blocked == null) {
			return;
		}
		QueuedChatMessage.requeueFront(this.queuedMessages, blocked);
		renderQueuedChipsInBrowser();
		final String js = "if (typeof showToast === 'function') showToast('"
			+ StringEscapeUtil.escapeJavaScript(QueuedChatMessage.BLOCKED_NOTICE) + "', 3000);";
		SwtUtils.invokeOnDisplayThread(() -> executeJavaScript(js), this.browser);
	}

	/**
	 * 외부 IDE 플러그인이 SendToChat command 로 호출할 때 사용하는 진입점.
	 * 일반 chat 흐름과 동일하지만 internalReqId 가 발급되는 즉시
	 * {@link com.skax.davis.ui.chat.bridge.ExternalChatBridge} 에 매핑을 등록해
	 * lifecycle/response 이벤트를 외부에 전달할 수 있게 한다.
	 *
	 * <p>spec §3, §4.1 — autoSubmit / autoApplyCodeDiff / reviewMode 의 의미는
	 * 호출자(SendToChatHandler) 가 사전 처리한 뒤 본 메서드는 단순 송신만 담당한다.</p>
	 *
	 * <p>DC-614.f: autoApplyCodeDiff=true 인 경우 ChatWebSocketManager 에 단발 플래그를 set 하여
	 * 직후 chat_request 페이로드에 autoApplyCodeDiff=true 가 포함되도록 한다. Runtime 측에서는
	 * stream end 시점에 PENDING_DECISION 발행 없이 자동 finalize 한다.</p>
	 *
	 * @param message 사용자 prompt
	 * @param externalRequestId ExternalChatBridge.registerRequest 가 발급한 requestId
	 * @return websocket 측 internalReqId, 송신 실패 시 null
	 */
	public String handleSendMessageFromExternal(String message, String externalRequestId) {
		return handleSendMessageFromExternal(message, externalRequestId, false, null);
	}

	/**
	 * DC-614.f: autoApplyCodeDiff 인자를 받는 오버로드. 하위 호환을 위해 유지하며 내부는 4-인자 풀세트로 위임.
	 * @deprecated DC-614.c reviewMode 인자 포함 오버로드 사용 권장.
	 */
	@Deprecated
	public String handleSendMessageFromExternal(String message, String externalRequestId, boolean autoApplyCodeDiff) {
		return handleSendMessageFromExternal(message, externalRequestId, autoApplyCodeDiff, null);
	}

	/**
	 * DC-614.c: reviewMode 인자도 받는 풀세트 오버로드. 외부 IDE 플러그인이 자체 diff/after-source view 를
	 * 제공하는 경우 reviewMode='external' 로 호출하면 davis-code Eclipse ChatView 의 inline diff render 가
	 * 생략되고 외부 IDE 에 ProposedDiff 가 발행된다.
	 */
	public String handleSendMessageFromExternal(String message, String externalRequestId,
			boolean autoApplyCodeDiff, String reviewMode) {
		if (this.websocketManager != null) {
			if (autoApplyCodeDiff) {
				this.websocketManager.setNextAutoApplyCodeDiff(true);
			}
			if (reviewMode != null) {
				this.websocketManager.setNextReviewMode(reviewMode);
			}
		}
		String internalReqId = handleSendMessage(message);
		if (internalReqId != null) {
			// DC-614.b/c: DiffController 가 onTurnChanges 시점에 외부 IDE bound 라는 사실을
			// 빠르게 인지하도록 internalReqId 를 setter 로 전달한다.
			if (this.diffController != null) {
				this.diffController.setCurrentExternalBinding(internalReqId);
			}
			if (externalRequestId != null) {
				com.skax.davis.ui.chat.bridge.ExternalChatBridge.getInstance()
					.bindInternalReqId(externalRequestId, internalReqId);
			}
		}
		return internalReqId;
	}


	// ===== Image Attachment Management =====

	/**
	 * Adds an image to the pending images list and updates the browser preview.
	 */
	public void addPendingImage(ImageAttachmentItem image) {
		pendingImages.add(image);
		updateImagePreviewInBrowser();
	}

	/**
	 * Removes a pending image by index and updates the browser preview.
	 */
	public void removePendingImage(int index) {
		if (pendingImages.removeAt(index)) {
			updateImagePreviewInBrowser();
		}
	}

	/**
	 * Returns a copy of the current pending images.
	 */
	public List<ImageAttachmentItem> getPendingImages() {
		return pendingImages.snapshot();
	}

	/**
	 * Updates the image preview area in the browser.
	 */
	private void updateImagePreviewInBrowser() {
		SwtUtils.invokeOnDisplayThread(() -> {
			List<ImageAttachmentItem> images = pendingImages.snapshot();
			if (images.isEmpty()) {
				executeJavaScript("clearImagePreviews();");
			} else {
				StringBuilder jsArray = new StringBuilder("[");
				for (int i = 0; i < images.size(); i++) {
					if (i > 0) jsArray.append(",");
					ImageAttachmentItem img = images.get(i);
					jsArray.append("{")
						.append("'name':'").append(StringEscapeUtil.escapeJavaScript(img.getDisplayName())).append("',")
						.append("'dataUri':'").append(img.toDataUri()).append("'")
						.append("}");
				}
				jsArray.append("]");
				executeJavaScript("updateImagePreviews(" + jsArray.toString() + ");");
			}
		}, this.browser);
	}

	// ===== 응답 중 입력 큐잉 — 큐 관리 =====

	/**
	 * 응답 처리 중 전송 시도를 큐에 쌓는다. 입력 시점 상태(wire 텍스트 + 첨부 이미지)를
	 * 스냅샷으로 보존하고, 입력창·이미지 프리뷰는 일반 전송과 동일하게 비운다.
	 * 자동 전송 항목({@code flushed})이 다시 대기열로 가면 그 항목의 이미지를 쓰고 입력창은 건드리지 않는다.
	 */
	private QueuedChatMessage enqueueQueuedMessage(String wire, QueuedChatMessage flushed) {
		List<ImageAttachmentItem> imagesSnapshot = QueuedChatMessage.imagesToSend(flushed, pendingImages);
		QueuedChatMessage queued = new QueuedChatMessage(++queuedMessageIdSeq, wire, imagesSnapshot);
		int queueSize;
		synchronized (queuedMessages) {
			queuedMessages.add(queued);
			queueSize = queuedMessages.size();
		}
		logger.debug("Chat message queued while processing (queue size={})", queueSize);
		renderQueuedChipsInBrowser();
		if (flushed != null) {
			return queued;
		}
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript("clearImagePreviews();");
			if (this.inputArea != null && !this.inputArea.isDisposed()) {
				this.inputArea.setText("");
			}
		}, this.inputArea);
		return queued;
	}

	/**
	 * 대기열 항목을 진행 중인 턴에 즉시 전송한다 (chat_request.data.midTurnInject=true).
	 * 항목은 대기열에 남는다 — ack(queued:true)가 오면 "전달됨" 표시, user_message_injected 로
	 * 반영되면 제거, 종단 turn 종료까지 미반영이면 maybeFlushQueuedMessage 가 플래그 없이 재전송한다.
	 * 전송~요청 id 기록을 대기열 락으로 묶어, 빠른 ack 가 id 기록 전에 처리되는 경합을 막는다.
	 */
	private void sendMidTurnInput(QueuedChatMessage queued) {
		boolean activeEditorEnabled = isActiveEditorEnabled();
		IResource currentResource = activeEditorEnabled && this.resourceSelectionManager != null
			? this.resourceSelectionManager.getCurrentSelectedResource() : null;
		List<ImageAttachmentItem> images = queued.images.isEmpty() ? null : new ArrayList<>(queued.images);
		this.websocketManager.setChatMode(this.currentMode);
		this.websocketManager.setEditMode(this.editMode);
		this.websocketManager.setSelectedModel(this.selectedModel);
		synchronized (queuedMessages) {
			String reqId = this.websocketManager.sendChatMessageWithCurrentResource(
				queued.wire, currentResource, activeEditorEnabled, resourceRepository, images, true);
			int index = indexOfQueued(queued.id);
			if (reqId != null && index >= 0) {
				queuedMessages.set(index, queuedMessages.get(index).withMidTurnReqId(reqId));
			}
		}
	}

	/** 대기열에서 id 로 항목 위치 조회. 없으면 -1. 호출자가 queuedMessages 락을 잡는다. */
	private int indexOfQueued(int id) {
		for (int i = 0; i < queuedMessages.size(); i++) {
			if (queuedMessages.get(i).id == id) {
				return i;
			}
		}
		return -1;
	}

	/** ack(queued:true/false) 처리 — 요청 id(replyTo)로 항목을 찾아 전달됨 표시, 거부면 로컬 대기로 되돌리고 안내. */
	private void handleMidTurnQueueAck(ChatResponse ack) {
		Map<String, Object> data = ack.getData();
		boolean queued = data != null && Boolean.TRUE.equals(data.get("queued"));
		synchronized (queuedMessages) {
			QueuedChatMessage.applyMidTurnAck(queuedMessages, ack.getReplyTo(), queued);
		}
		renderQueuedChipsInBrowser();
		if (queued) {
			return;
		}
		// 거부: 항목은 로컬 대기로 돌아갔다(✕ 다시 표시) — 턴 종료 뒤 일반 요청으로 재전송한다.
		String notice = MidTurnInputPolicy.rejectionNotice(data != null ? (String) data.get("reason") : null);
		if (notice != null) {
			final String js = "if (typeof showToast === 'function') showToast('"
				+ StringEscapeUtil.escapeJavaScript(notice) + "', 3000);";
			SwtUtils.invokeOnDisplayThread(() -> executeJavaScript(js), this.browser);
		}
	}

	/** 확정 커서 이후의 미확정 답변 텍스트를 현재 답변 버블에 확정 렌더한다 (세그먼트 종료·반영 통지 공용). */
	private void confirmPendingAiText() {
		final String segReqId = this.stateManager.getCurrentReqId();
		if (segReqId == null || this.stateManager.getCurrentAiMessage().length() <= this.lastConfirmedPosition) {
			return;
		}
		final String segMsg = this.stateManager.getCurrentAiMessage().toString();
		// 꼬리 시작 위치·segment 는 lastConfirmedPosition 갱신 전에 캡처.
		final int segTailStart = Math.min(this.lastConfirmedPosition, segMsg.length());
		final Integer segSegId = this.currentSegmentId;
		SwtUtils.invokeOnDisplayThread(() -> {
			if (USE_INCREMENTAL_RENDERING) {
				// 꼬리를 풀 마크다운으로 확정 렌더 후 마감 (DC-822 중복 방지 finalizeLastSegment — stream_end 꼬리와 동일 경로).
				String segTail = segMsg.substring(segTailStart);
				if (!segTail.isEmpty()) {
					String segTailHtml = FlexmarkParser.getInstance().parseToHtml(segTail);
					this.browser.execute("finalizeLastSegment('" + segReqId + "_ai', " + (segSegId != null ? segSegId.toString() : "null") + ", '" + StringEscapeUtil.escapeJavaScript(segTailHtml) + "');");
				} else {
					this.browser.execute("completeParagraph('" + segReqId + "_ai');");
				}
			} else {
				String htmlContent = FlexmarkParser.getInstance().parseToHtml(segMsg);
				this.browser.execute("updateMessageContent('" + segReqId + "_ai', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
			}
		}, this.browser);
		this.lastConfirmedPosition = segMsg.length();
	}

	/** 반영 통지 처리 — 대기열 항목을 빼고 대화에 사용자 메시지로 그린다. */
	private void handleUserMessageInjected(ChatResponse injected) {
		if (shouldDropStreamChunk(injected)) {
			return;
		}
		Object requestId = injected.getData() != null ? injected.getData().get("requestId") : null;
		QueuedChatMessage removed = null;
		synchronized (queuedMessages) {
			for (int i = 0; i < queuedMessages.size(); i++) {
				QueuedChatMessage q = queuedMessages.get(i);
				if (q.midTurnReqId != null && q.midTurnReqId.equals(requestId)) {
					removed = queuedMessages.remove(i);
					break;
				}
			}
		}
		renderQueuedChipsInBrowser();
		final String messageId = requestId != null ? String.valueOf(requestId) : PluginUniqueId.createReqId();
		final String text = injected.getMessage() != null ? injected.getMessage() : "";
		final String html = escapeAndConvertUserMessage(text);
		final List<ImageAttachmentItem> images = removed != null ? removed.images : null;
		// 진행 중 답변을 그 자리에서 확정한 뒤 사용자 버블을 넣고, 이후 답변은 새 버블로 이어 쓴다.
		confirmPendingAiText();
		final String curReqId = this.stateManager.getCurrentReqId();
		final String aiMessageId = curReqId != null ? curReqId + "_ai" : "";
		SwtUtils.invokeOnDisplayThread(() -> {
			this.browser.execute("davisInsertInjectedUserMessage('" + StringEscapeUtil.escapeJavaScript(messageId) + "', '"
				+ StringEscapeUtil.escapeJavaScript(aiMessageId) + "');");
			this.browser.execute("updateMessageContent('" + StringEscapeUtil.escapeJavaScript(messageId) + "', '"
				+ StringEscapeUtil.escapeJavaScript(html) + "');");
		}, this.browser);
		appendUserMessageImagesFromItems(messageId, images);
	}

	/** 큐 칩 UI 갱신 — JS renderQueuedChips([{id, text}]) 호출. */
	// ===== 세션 루프 패널 (ADR-039) =====

	/** broker 목록 갱신 콜백 — 활성 시각 갱신 + webview 패널 push. (WebSocket 스레드에서 호출) */
	private void onSessionLoopsChanged(java.util.List<java.util.Map<String, Object>> loops) {
		this.sessionLoops = loops != null ? loops : java.util.Collections.emptyList();
		if (hasActiveLoopForCurrentChat()) {
			this.lastLoopActiveAtMs = System.currentTimeMillis();
		}
		pushLoopStateToBrowser();
	}

	/** 현재 대화에 활성(running/waiting) 루프가 있는지 — 스트림 게이트 판정용. */
	private boolean hasActiveLoopForCurrentChat() {
		String chatId = this.chatSessionId;
		if (chatId == null || chatId.isEmpty()) {
			return false;
		}
		for (java.util.Map<String, Object> loop : this.sessionLoops) {
			if (chatId.equals(loop.get("chatId"))
					&& com.skax.davis.loop.LoopStatusBroker.isActive(loop)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * 루프 턴 스트림 허용 판정 — 활성 루프 또는 종료 직후 유예(종료 요약 턴).
	 * 사용자 미요청 stream_start 를 입력 잠금 없이 정상 버블로 렌더할지 결정한다.
	 */
	private boolean isLoopStreamAllowed() {
		return hasActiveLoopForCurrentChat()
				|| (System.currentTimeMillis() - lastLoopActiveAtMs < LOOP_END_STREAM_GRACE_MS);
	}

	/**
	 * 예약 작업 발화 스트림 허용 판정.
	 *
	 * 루프와 판정 재료가 다르다 — 루프는 "이 대화에 활성 루프가 있는가"(레지스트리 상태)로
	 * 가리지만, 예약은 발화마다 <b>새 대화를 열어서</b> 어떤 레지스트리도 현재 대화와
	 * 이어지지 않는다. 그래서 스트림 자신이 들고 온 origin 을 근거로 쓴다.
	 *
	 * chatId 대조가 필수다: 예약이 연 대화가 지금 보고 있는 대화가 아니면 렌더하면 안 된다
	 * (남의 대화 내용이 현재 화면에 섞인다). 그 경우는 알림으로만 알리고, 사용자가 그
	 * 대화를 열면 히스토리 재생으로 본다.
	 */
	private boolean isScheduledStreamAllowed(ChatResponse chatResponse) {
		if (chatResponse == null || chatResponse.getData() == null) {
			return false;
		}
		if (!"schedule".equals(chatResponse.getData().get("origin"))) {
			return false;
		}
		String streamChatId = chatResponse.getChatId();
		String currentChatId = this.chatSessionId != null ? this.chatSessionId : "";
		return currentChatId.equals(streamChatId != null ? streamChatId : "");
	}

	/** 세션 루프 목록을 webview 패널로 push — {chatId, loops}. 대화 전환 시에도 호출한다. */
	private void pushLoopStateToBrowser() {
		try {
			java.util.Map<String, Object> payload = new java.util.LinkedHashMap<>();
			payload.put("chatId", this.chatSessionId != null ? this.chatSessionId : "");
			payload.put("loops", this.sessionLoops);
			String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(payload);
			String escaped = com.skax.davis.util.StringEscapeUtil.escapeJavaScript(json);
			String chatIdForJobs = com.skax.davis.util.StringEscapeUtil.escapeJavaScript(
				this.chatSessionId != null ? this.chatSessionId : "");
			SwtUtils.invokeOnDisplayThread(() -> {
				executeJavaScript("if (typeof davisUpdateLoopPanel === 'function') davisUpdateLoopPanel('" + escaped + "');");
				// 잡 패널은 같은 영역을 쓰므로 현재 대화 기준도 함께 맞춘다 (대화 전환마다 호출됨)
				executeJavaScript("if (typeof davisSetJobPanelChat === 'function') davisSetJobPanelChat('" + chatIdForJobs + "');");
			}, this.browser);
		} catch (Exception e) {
			logger.warn("Failed to push loop state to browser: {}", e.getMessage());
		}
	}

	// ===== 백그라운드 잡 패널 (ADR-051 결정 7) =====

	/**
	 * broker envelope 콜백 — kind=job 원문을 webview 로 push. 목록 계산은 webview 의
	 * 공통 모듈(AxgenticJobs.applyJobEnvelope)이 한다. WS 스레드에서 오므로 Display 스레드로 디스패치.
	 * 이스케이프는 StringEscapeUtil.escapeJavaScript(U+2028/2029 포함) — browser.execute 문자열 리터럴 안전.
	 */
	private void onJobEnvelope(java.util.Map<String, Object> envelope) {
		if (envelope == null) {
			return;
		}
		try {
			String json = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(envelope);
			String escaped = com.skax.davis.util.StringEscapeUtil.escapeJavaScript(json);
			SwtUtils.invokeOnDisplayThread(() -> {
				executeJavaScript("if (typeof davisHandleJobMessage === 'function') davisHandleJobMessage('" + escaped + "');");
			}, this.browser);
		} catch (Exception e) {
			logger.warn("Failed to push job message to browser: {}", e.getMessage());
		}
	}

	/** 잡 패널 [중지] 클릭 (JobCancelFunction 진입점) — job_cancel 발신. */
	public void cancelJobById(String jobId) {
		if (jobId == null || jobId.trim().isEmpty() || this.websocketManager == null) {
			logger.warn("[job] cancel skipped: jobId={} wsManager={}",
				jobId, this.websocketManager != null ? "ok" : "null");
			return;
		}
		logger.info("[job] cancel requested: jobId={} connected={}",
			jobId.trim(), this.websocketManager.isConnected());
		this.websocketManager.sendJobCancel(jobId.trim());
	}

	/** kind=job 거부(ok=false — 미존재·스코프 밖·kill 실패) — Runtime message 를 토스트로 표면화. */
	private void showJobRejectionToast(String message) {
		Display.getDefault().asyncExec(() -> {
			try {
				java.util.Map<String, Object> wire = new java.util.HashMap<>();
				wire.put("source", "job");
				wire.put("status", "normal");
				wire.put("message", message != null && !message.isEmpty() ? message : "잡 요청이 거부되었습니다.");
				com.skax.davis.ui.notification.NotificationPayload payload =
					com.skax.davis.ui.notification.NotificationPayload.fromWire(wire);
				if (payload != null) {
					com.skax.davis.ui.notification.NotificationToast.show(payload);
				}
			} catch (Exception e) {
				logger.warn("Failed to show job rejection toast: {}", e.getMessage());
			}
		});
	}

	/** 루프 패널 [중지] 클릭 (LoopCancelFunction 진입점) — loop_cancel 발신. */
	public void cancelLoopById(String loopId) {
		if (loopId == null || loopId.trim().isEmpty() || this.websocketManager == null) {
			logger.warn("[loop] cancel skipped: loopId={} wsManager={}",
				loopId, this.websocketManager != null ? "ok" : "null");
			return;
		}
		logger.info("[loop] cancel requested: loopId={} connected={}",
			loopId.trim(), this.websocketManager.isConnected());
		this.websocketManager.sendLoopCancel(loopId.trim());
	}

	/**
	 * DC-1804 — 도구/서브에이전트 블록을 본문에 끼워 넣기 직전, 스로틀로 아직 렌더되지 않은
	 * 텍스트 꼬리를 현재 버블에 확정한다.
	 *
	 * <p>스트리밍 텍스트는 100ms(긴 단락 200ms) 스로틀로 간헐 렌더되므로 버퍼에는 항상 미렌더
	 * 꼬리가 남는다. 이 상태에서 렌더 없이 lastConfirmedPosition 만 버퍼 끝으로 전진시키면 그
	 * 꼬리는 "이미 확정된 구간"이 되어 영원히 화면에 나타나지 않는다 — 문장 끝 몇 글자가
	 * 잘려 보이는 원인.
	 *
	 * <p>꼬리가 없으면 아무것도 하지 않는다. updateLastParagraph 는 블록·세그먼트 래퍼가 없으면
	 * 새로 만들기 때문에, 빈 렌더를 흘리면 텍스트 없이 이어지는 도구 호출 사이에 빈 텍스트 블록과
	 * 래퍼가 생겨 도구 그룹과 레일 마커가 어긋난다.
	 *
	 * <p>finalizeLastSegment 가 아니라 updateLastParagraph + completeParagraph 를 쓰는 이유는
	 * lane 강등 경로와 같다 — finalizeLastSegment 는 대상 블록이 없으면 no-op 라, 첫 렌더 전에
	 * 도구가 도착한 짧은 텍스트가 통째로 사라진다.
	 *
	 * @param targetReplyTo 도구 블록이 붙을 버블. 현재 스트림 버블이 아닐 때는 건드리지 않는다.
	 */
	private void confirmPendingStreamTail(String targetReplyTo) {
		if (!USE_INCREMENTAL_RENDERING) {
			return;
		}
		String curReq = this.stateManager.getCurrentReqId();
		if (curReq == null || targetReplyTo == null || !curReq.equals(targetReplyTo)) {
			return;
		}
		StringBuilder buffer = this.stateManager.getCurrentAiMessage();
		if (buffer == null) {
			return;
		}
		String buf = buffer.toString();
		int tailStart = Math.min(this.lastConfirmedPosition, buf.length());
		String tail = buf.substring(tailStart);
		if (tail.isEmpty()) {
			return;
		}
		final String msgId = curReq + "_ai";
		final Integer segId = this.currentSegmentId;
		final String tailHtml = FlexmarkParser.getInstance().parseToHtml(tail);
		SwtUtils.invokeOnDisplayThread(() -> {
			this.browser.execute("updateLastParagraph('" + msgId + "', '"
				+ StringEscapeUtil.escapeJavaScript(tailHtml) + "', "
				+ (segId != null ? segId.toString() : "null") + ", null);");
			this.browser.execute("completeParagraph('" + msgId + "');");
		}, this.browser);
		this.lastConfirmedPosition = buf.length();
	}

	/**
	 * current→외부 lane 강등 — 루프 턴이 current 로 스트리밍 중일 때 사용자가 전송하면
	 * current 기계(누적 버퍼·확정 커서)는 새 사용자 요청 몫이 된다. 진행 중이던 스트림의
	 * 미확정 꼬리를 자기 버블에 확정 렌더한 뒤 외부 lane 으로 등록해, 이후 청크는 lane
	 * 버퍼로·종료는 lane 마감으로 처리되게 한다 (foreign→current 인계의 역방향).
	 * 이게 없으면 전환 후 꼬리 텍스트가 유실되고 terminal 종료가 current 경로로 빠져
	 * 새 사용자 턴의 상태(입력 잠금 해제·큐 flush)를 오염시킨다.
	 */
	private void demoteActiveCurrentStreamToForeignLane() {
		String curSid = this.stateManager.getCurrentStreamId();
		String curReq = this.stateManager.getCurrentReqId();
		if (curSid == null || curSid.isEmpty() || curReq == null
				|| !activeStreamIds.contains(curSid)) {
			return;
		}
		// 미확정 꼬리 확정 렌더 — 외부 lane 종료 렌더와 동일하게 updateLastParagraph 로
		// 마지막(미확정) 블록을 풀 마크다운으로 치환 후 마감한다 (finalizeLastSegment 는
		// 블록이 없으면 no-op 라 도구 행만 있던 버블에서 텍스트가 유실될 수 있다).
		String buf = this.stateManager.getCurrentAiMessage().toString();
		String tail = buf.substring(Math.min(this.lastConfirmedPosition, buf.length()));
		final String dMsgId = curReq + "_ai";
		final Integer dSegId = this.currentSegmentId;
		if (tail.trim().length() > 0) {
			final String dHtml = FlexmarkParser.getInstance().parseToHtml(tail);
			SwtUtils.invokeOnDisplayThread(() -> {
				this.browser.execute("updateLastParagraph('" + dMsgId + "', '"
					+ StringEscapeUtil.escapeJavaScript(dHtml) + "', "
					+ (dSegId != null ? dSegId.toString() : "null") + ", null);");
				this.browser.execute("completeParagraph('" + dMsgId + "');");
			}, this.browser);
		} else {
			SwtUtils.invokeOnDisplayThread(() -> {
				this.browser.execute("completeParagraph('" + dMsgId + "');");
			}, this.browser);
		}
		// lane 등록 — 이후 이 스트림의 청크·종료는 외부 lane 경로가 처리한다.
		foreignStreamReqIds.put(curSid, curReq);
		foreignTextBuffers.computeIfAbsent(curReq, k -> new StringBuilder());
		if (dSegId != null) {
			foreignSegmentIds.put(curReq, dSegId);
		}
		this.stateManager.clearCurrentStreamId();
		logger.info("[loop] current→foreign 강등 — 사용자 전송으로 current 전환: replyTo={} sid={}", curReq, curSid);
	}

	/** kind=loop 거부(ok=false — 미존재·상한 초과 등) — Runtime message 를 토스트로 표면화. */
	private void showLoopRejectionToast(String message) {
		Display.getDefault().asyncExec(() -> {
			try {
				java.util.Map<String, Object> wire = new java.util.HashMap<>();
				wire.put("source", "loop");
				wire.put("status", "normal");
				wire.put("message", message != null && !message.isEmpty() ? message : "루프 요청이 거부되었습니다.");
				com.skax.davis.ui.notification.NotificationPayload payload =
					com.skax.davis.ui.notification.NotificationPayload.fromWire(wire);
				if (payload != null) {
					com.skax.davis.ui.notification.NotificationToast.show(payload);
				}
			} catch (Exception e) {
				logger.warn("Failed to show loop rejection toast: {}", e.getMessage());
			}
		});
	}

	private void renderQueuedChipsInBrowser() {
		StringBuilder jsArray = new StringBuilder("[");
		// DC-2376: WebSocket 리더 스레드(handleMidTurnQueueAck/handleUserMessageInjected)가
		// synchronized(queuedMessages) 로 리스트를 바꾸는 동안 이 순회가 락 없이 끼어들면
		// size()/get(i) 사이에 리스트가 줄어들어 IndexOutOfBoundsException 이 난다.
		synchronized (queuedMessages) {
			for (int i = 0; i < queuedMessages.size(); i++) {
				if (i > 0) jsArray.append(",");
				QueuedChatMessage q = queuedMessages.get(i);
				jsArray.append("{'id':").append(q.id)
					.append(",'text':'").append(StringEscapeUtil.escapeJavaScript(q.wire)).append("'")
					.append(",'delivered':").append(q.delivered)
					.append(",'sent':").append(q.isSentMidTurn()).append("}");
			}
		}
		jsArray.append("]");
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript("if (typeof renderQueuedChips === 'function') renderQueuedChips(" + jsArray + ");");
		}, this.browser);
	}

	/** 큐 칩 ✕ 클릭 — 해당 항목만 제거 (RemoveQueuedMessageFunction 진입점). */
	public void removeQueuedMessageById(int id) {
		boolean removed;
		synchronized (queuedMessages) {
			// 즉시 전송한 항목은 서버 큐에서 뺄 수 없다 — 로컬에서만 지우면 나중에 반영돼 지운 입력이 나타난다.
			removed = queuedMessages.removeIf(q -> q.id == id && !q.isSentMidTurn());
		}
		if (removed) {
			renderQueuedChipsInBrowser();
		}
	}

	/**
	 * 정상 turn 완료 시 큐 선두를 자동 전송한다 (FIFO).
	 *
	 * <p>호출 지점은 STREAM_END(terminal=true) 처리 끝 — 이 경로 자체가 "정상 완료 신호"다.
	 * 취소로 끝난 턴(streamCancelled)은 늦은 STREAM_END 가 와도 flush 하지 않고 복원한다.
	 * 세그먼트 종료(terminal=false)·HIL 대기는 이 지점에 도달하지 않으므로 턴 중간
	 * 새치기가 없다. 슬래시 인터셉트(/clear·/rename·/model)는 JS davisDispatchQueuedWire 가
	 * flush 시점에 판정한다 (FlushQueuedNextFunction 과 연동).</p>
	 */
	public void maybeFlushQueuedMessage() {
		// 대기열이 비었는지는 아래 복원·꺼내기가 락 안에서 확인한다 — 여기서 락 없이 먼저 보면 확인과
		// 꺼내기 사이에 UI 스레드의 칩 ✕ 가 마지막 항목을 지워 remove(0) 이 실패할 수 있다(DC-2383).
		if (this.isProcessingMessage) {
			return;
		}
		// HIL 카드 응답 대기 중 flush 금지 — 루프 턴 HIL 은 isProcessingMessage 없이 카드만
		// 뜬다(입력 비잠금). 카드 응답 후 그 턴이 terminal 로 끝나면 STREAM_END 경로가 다시
		// 호출해 방출한다 (사용자 턴 HIL 과 동작 일치).
		if (this.websocketManager != null && this.websocketManager.hasActiveInterrupts()) {
			return;
		}
		if (this.streamCancelled) {
			restoreQueuedMessagesToInput();
			return;
		}
		final QueuedChatMessage next = QueuedChatMessage.pollForFlush(queuedMessages);
		if (next == null) {
			return;
		}
		renderQueuedChipsInBrowser();
		// 항목의 이미지는 입력창 첨부 목록(pendingImages)을 거치지 않는다 — 첨부 목록은 사용자가 다음 입력용으로
		// 둔 것이다. JS 슬래시 판정 뒤 같은 id 로 전송이 돌아오면 handleSendMessage 가 이 항목의 이미지를 싣는다.
		this.flushingQueued.set(next);
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript("if (typeof davisDispatchQueuedWire === 'function') davisDispatchQueuedWire('"
				+ StringEscapeUtil.escapeJavaScript(next.wire) + "', " + next.id + ");");
		}, this.browser);
	}

	/**
	 * 취소/에러로 턴이 끝났을 때 큐 전체를 입력창으로 복원한다 (자동 전송 금지).
	 * 텍스트는 큐 순서대로 줄바꿈 join 해 기존 입력 앞에, 이미지는 pendingImages 로 병합.
	 */
	private void restoreQueuedMessagesToInput() {
		StringBuilder joined = new StringBuilder();
		List<ImageAttachmentItem> restoredImages = new ArrayList<>();
		// DC-2376: 읽기(순회)와 clear() 를 한 락 안에서 원자적으로 처리한다 — 따로 하면
		// (1) 순회 중 리더 스레드가 리스트를 바꿔 예외가 나거나, (2) 순회 뒤·clear 전에 항목이
		// 추가돼 joined 에 못 실린 채로 지워질 수 있다.
		synchronized (queuedMessages) {
			if (queuedMessages.isEmpty()) {
				return;
			}
			for (QueuedChatMessage q : queuedMessages) {
				if (joined.length() > 0) joined.append("\n");
				joined.append(q.wire);
				restoredImages.addAll(q.images);
			}
			queuedMessages.clear();
		}
		renderQueuedChipsInBrowser();
		if (!restoredImages.isEmpty()) {
			pendingImages.addAll(restoredImages);
			updateImagePreviewInBrowser();
		}
		restoreTextToInput(joined.toString());
	}

	/** 텍스트를 입력창(HTML·SWT 모두) 앞에 되돌린다. 기존 입력은 줄을 바꿔 뒤에 남긴다. */
	private void restoreTextToInput(String text) {
		if (text == null || text.isEmpty()) {
			return;
		}
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript("if (typeof restoreQueuedTextToInput === 'function') restoreQueuedTextToInput('"
				+ StringEscapeUtil.escapeJavaScript(text) + "');");
			if (this.inputArea != null && !this.inputArea.isDisposed()) {
				String existing = this.inputArea.getText();
				this.inputArea.setText(existing == null || existing.trim().isEmpty()
					? text : text + "\n" + existing);
			}
		}, this.inputArea);
	}

	/** 새 채팅 전환·히스토리 로드 시 큐 폐기 — 이전 세션 맥락이 새 세션으로 새지 않게. */
	public void clearQueuedMessages() {
		synchronized (queuedMessages) {
			if (queuedMessages.isEmpty()) {
				return;
			}
			queuedMessages.clear();
		}
		renderQueuedChipsInBrowser();
	}

	/**
	 * 응답 처리 중 입력 상태 — 입력창(SWT + HTML)은 enabled 유지(큐잉 입력 허용),
	 * 전송 버튼만 비활성(취소 버튼이 대체). stateManager 는 기존 시맨틱(처리 중 = 입력잠금)을
	 * 유지해 상태 폴러의 자동 복구 가드가 종전대로 동작하게 한다.
	 */
	private void setProcessingInputState() {
		if (stateManager != null) {
			stateManager.setInputEnabled(false);
		}
		SwtUtils.invokeOnDisplayThread(() -> {
			if (this.inputArea != null && !this.inputArea.isDisposed()) {
				this.inputArea.setEnabled(true);
			}
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("setSendButtonEnabled(false);");
				this.browser.execute("setHtmlTextareaEnabled(true);");
				boolean midTurn = this.websocketManager != null && this.websocketManager.isMidTurnInputSupported();
				this.browser.execute("if (typeof davisSetProcessing === 'function') davisSetProcessing(true, " + midTurn + ");");
				this.browser.execute("document.getElementById('chat-input') && document.getElementById('chat-input').focus();");
			}
		}, this.inputArea);
	}

	/**
	 * 채팅 대화 Markdown 내보내기 — Runtime(chat_history_export)이 만든 .md 경로를 받아
	 * 파일 저장(mode="save") 또는 클립보드 복사(mode="clipboard")를 수행한다.
	 * Markdown 본문은 WS payload 에 실리지 않는다 (경로의 파일에서 읽음).
	 */
	public void exportChatSession(String mode, String title) {
		if (chatSessionId == null || chatSessionId.isEmpty() || websocketManager == null) {
			SwtUtils.invokeOnDisplayThread(() -> MessageDialog.openWarning(
				PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
				"채팅 내보내기", "내보낼 대화가 없습니다. 먼저 대화를 시작해 주세요."), this.browser);
			return;
		}
		final String chatId = chatSessionId;
		websocketManager.exportChatHistory(chatId).whenComplete((data, ex) -> {
			if (ex != null) {
				String reason = ex.getMessage() != null ? ex.getMessage() : ex.toString();
				SwtUtils.invokeOnDisplayThread(() -> MessageDialog.openError(
					PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
					"채팅 내보내기", "채팅 내보내기 실패: " + reason), this.browser);
				return;
			}
			final String content;
			try {
				// 응답에는 경로만 실린다 — 본문은 여기(백그라운드)서 파일로 읽는다
				content = java.nio.file.Files.readString(
					java.nio.file.Path.of(String.valueOf(data.get("path"))),
					java.nio.charset.StandardCharsets.UTF_8);
			} catch (Exception ioEx) {
				logger.error("Failed to read exported markdown", ioEx);
				SwtUtils.invokeOnDisplayThread(() -> MessageDialog.openError(
					PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
					"채팅 내보내기", "채팅 내보내기 실패: " + ioEx.getMessage()), this.browser);
				return;
			}
			if ("clipboard".equals(mode)) {
				SwtUtils.copyToClipboard(this.browser, content);
				logger.info("Chat exported to clipboard: chatId={}", chatId);
				return;
			}
			SwtUtils.invokeOnDisplayThread(
				() -> saveExportedMarkdown(content, exportFileBaseName(title, chatId)), this.browser);
		});
	}

	/** 저장 기본 파일명 — 세션 제목을 파일명 안전 문자로 정리(60자 제한), 비면 chat_id (3-IDE 동일 규칙). */
	static String exportFileBaseName(String title, String chatId) {
		String base = title == null ? "" : title
			.replaceAll("[\\\\/:*?\"<>|\\r\\n]+", " ")
			.replaceAll("\\s+", " ")
			.trim();
		if (base.length() > 60) {
			base = base.substring(0, 60).trim();
		}
		return base.isEmpty() ? chatId : base;
	}

	/** FileDialog(SWT.SAVE) 로 .md 저장 — UI 스레드에서만 호출. */
	private void saveExportedMarkdown(String content, String baseName) {
		org.eclipse.swt.widgets.FileDialog dialog = new org.eclipse.swt.widgets.FileDialog(
			PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(), SWT.SAVE);
		dialog.setText("채팅 내보내기");
		dialog.setFileName(baseName + ".md");
		dialog.setFilterExtensions(new String[] { "*.md", "*.*" });
		dialog.setFilterNames(new String[] { "Markdown 파일 (*.md)", "모든 파일" });
		dialog.setOverwrite(true);
		String filePath = dialog.open();
		if (filePath == null) {
			return; // 사용자 취소
		}
		try {
			java.nio.file.Files.writeString(java.nio.file.Path.of(filePath), content,
				java.nio.charset.StandardCharsets.UTF_8);
			logger.info("Chat exported to file: {}", filePath);
		} catch (Exception e) {
			logger.error("Failed to save exported markdown: {}", filePath, e);
			MessageDialog.openError(
				PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
				"채팅 내보내기", "파일 저장 실패: " + e.getMessage());
		}
	}

	/**
	 * Opens a file dialog to select an image file and adds it to pending images.
	 */
	public void openImageFileDialog() {
		Display.getDefault().asyncExec(() -> {
			org.eclipse.swt.widgets.FileDialog dialog = new org.eclipse.swt.widgets.FileDialog(
				PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(), SWT.OPEN);
			dialog.setText("이미지 선택");
			dialog.setFilterExtensions(new String[] { "*.png;*.jpg;*.jpeg;*.gif;*.webp", "*.*" });
			dialog.setFilterNames(new String[] { "이미지 파일 (PNG, JPEG, GIF, WebP)", "모든 파일" });
			String filePath = dialog.open();
			if (filePath != null) {
				try {
					File file = new File(filePath);
					ImageAttachmentItem item = ImageAttachmentItem.fromFile(file);
					addPendingImage(item);
					logger.debug("Image file attached: {}", filePath);
				} catch (Exception e) {
					logger.error("Failed to attach image file: {}", filePath, e);
				}
			}
		});
	}

	/**
	 * Get the DiffController for this chat content view.
	 */
	public DiffController getDiffController() {
		return this.diffController;
	}

	/**
	 * JS turn-level 결정 버튼 콜백. action: accept / reject
	 * (DC-1694 로 재결정 액션 accept_current / mark_resolved 는 폐기)
	 */
	public void onDiffTurnDecide(String turnId, String action) {
		if (diffController != null) {
			diffController.handleTurnDecide(turnId, action);
		}
	}

	/**
	 * ADR-0002: checkpoint rollback icon callback.
	 * Unlike davisDiffTurnDecide, this can target an already-acked historical turn.
	 */
	public void onDiffRewindToTurn(String turnId) {
		if (diffController != null) {
			diffController.rewindCheckpointTurn(turnId);
		}
	}

	/**
	 * DC-976 — 파일 단위 undo (turn/reject with filePaths).
	 * TurnReviewPanel의 파일 행 [되돌리기] 버튼 콜백.
	 */
	public void onDiffRejectTurnFile(String turnId, String filePath) {
		if (diffController != null) {
			diffController.rejectTurnFile(turnId, filePath);
		}
	}

	/**
	 * Diff Engine V2 (DC-603): TurnReviewPanel 파일 경로 클릭 시 reload/refresh 후 editor 오픈.
	 */
	public void onTurnReviewOpenFile(String turnId, String absolutePath) {
		if (diffController != null) {
			diffController.openTurnReviewFile(turnId, absolutePath);
		}
	}

	/**
	 * Add message to global recent msg area (delegated to ChatView)
	 */
	private void addToRecentRequestMessage(String message) {
		if (parentView != null) {
			parentView.addToRecentRequestMessage(message);
		}
	}

	/**
	 * Append user message synchronously to ensure proper ordering
	 * This must be called BEFORE sending websocket message to prevent race condition
	 */
	private void appendUserMessageSync(String messageId, String message) {
		// Parse markdown for user message (usually simple text, but might have inline code)
		String htmlContent = escapeAndConvertUserMessage(message);	//FlexmarkParser.getInstance().parseToHtml(message);

		// Use synchronous execution to ensure user message appears before AI response
		SwtUtils.invokeOnDisplayThread(() -> {
			// Hide welcome message when user sends first message
			this.browser.execute("hideWelcomeMessage();");
			this.browser.execute("appendMessage('" + messageId + "', 'user');");
			this.browser.execute("updateMessageContent('" + messageId + "', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
		}, this.browser);
	}

	/**
	 * DC-949: 전송 직후 첨부 이미지(ImageAttachmentItem)를 user 버블 안에 썸네일로 렌더한다.
	 * images 가 비어 있으면 아무 것도 하지 않아 텍스트-only 경로를 보존한다.
	 */
	private void appendUserMessageImagesFromItems(String messageId, List<ImageAttachmentItem> images) {
		if (images == null || images.isEmpty()) {
			return;
		}
		StringBuilder jsArray = new StringBuilder("[");
		for (int i = 0; i < images.size(); i++) {
			if (i > 0) jsArray.append(",");
			ImageAttachmentItem img = images.get(i);
			jsArray.append("{")
				.append("'name':'").append(StringEscapeUtil.escapeJavaScript(img.getDisplayName())).append("',")
				.append("'dataUri':'").append(StringEscapeUtil.escapeJavaScript(img.toDataUri())).append("'")
				.append("}");
		}
		jsArray.append("]");
		final String finalArray = jsArray.toString();
		SwtUtils.invokeOnDisplayThread(() -> {
			this.browser.execute("appendUserMessageImages('" + messageId + "', " + finalArray + ");");
		}, this.browser);
	}

	/**
	 * DC-949: 히스토리 복원 시 chat_request.data.images([{data, mediaType}])를 user 버블 안에
	 * 썸네일로 렌더한다. images 가 비어 있으면 아무 것도 하지 않아 텍스트-only 경로를 보존한다.
	 */
	private void appendUserMessageImagesFromData(String messageId, List<Map<String, Object>> images) {
		if (images == null || images.isEmpty()) {
			return;
		}
		StringBuilder jsArray = new StringBuilder("[");
		boolean first = true;
		for (Map<String, Object> img : images) {
			Object data = img.get("data");
			// Runtime history 재생은 snake_case(media_type)로 보냄 → 키 변형 모두 수용
			Object mediaType = img.get("mediaType");
			if (mediaType == null) mediaType = img.get("media_type");
			if (mediaType == null) mediaType = img.get("mime_type");
			if (data == null) {
				continue;
			}
			String dataStr = String.valueOf(data);
			String mediaTypeStr = mediaType != null ? String.valueOf(mediaType) : "image/png";
			Object name = img.get("name");
			String nameStr = name != null ? String.valueOf(name) : "image";
			String dataUri = "data:" + mediaTypeStr + ";base64," + dataStr;
			if (!first) jsArray.append(",");
			first = false;
			jsArray.append("{")
				.append("'name':'").append(StringEscapeUtil.escapeJavaScript(nameStr)).append("',")
				.append("'dataUri':'").append(StringEscapeUtil.escapeJavaScript(dataUri)).append("'")
				.append("}");
		}
		jsArray.append("]");
		if (first) {
			// 유효한 이미지 항목이 하나도 없으면 호출 생략
			return;
		}
		final String finalArray = jsArray.toString();
		SwtUtils.invokeOnDisplayThread(() -> {
			this.browser.execute("appendUserMessageImages('" + messageId + "', " + finalArray + ");");
		}, this.browser);
	}

	private void appendUserMessage(String messageId, String message) {
		// Parse markdown for user message (usually simple text, but might have inline code)
		String htmlContent = FlexmarkParser.getInstance().parseToHtml(message);

		SwtUtils.invokeOnDisplayThread(() -> {
			// Hide welcome message when user sends first message
			this.browser.execute("hideWelcomeMessage();");
			this.browser.execute("appendMessage('" + messageId + "', 'user');");
			this.browser.execute("updateMessageContent('" + messageId + "', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
		}, this.browser);
	}

	private void appendAiMessage(String messageId, String message) {
		appendAiMessage(messageId, message, null);
	}

	private void appendAiMessage(String messageId, String message, String streamId) {
		// Parse markdown for AI message (can contain code blocks, formatting, etc.)
		String htmlContent = FlexmarkParser.getInstance().parseToHtml(message);

		SwtUtils.invokeOnDisplayThread(() -> {
			String escapedStreamId = streamId != null ? StringEscapeUtil.escapeJavaScript(streamId) : "";
			this.browser.execute("appendMessage('" + messageId + "', 'assistant', '" + escapedStreamId + "');");
			if (streamId != null && !streamId.isEmpty()) {
				this.browser.execute("if (typeof window.davisOnStreamStart === 'function') window.davisOnStreamStart('" + messageId + "');");
			}
			this.browser.execute("updateMessageContent('" + messageId + "', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
		}, this.browser);
	}

	/** 툴 완료 시 progress hint 제거 + 인라인 툴 UI 갱신 (단일 JS 호출로 race 방지). */
	private void executeToolEndInBrowser(String replyTo, String displayToolId, String result, boolean success) {
		if (replyTo == null || displayToolId == null) {
			return;
		}
		String msgId = replyTo + "_ai";
		String toolEndScript = String.format(
			"window.davisSetMode('responding'); window.davisSetHint(null); updateInlineToolResult('%s', '%s', '%s', %b);",
			msgId,
			StringEscapeUtil.escapeJavaScript(displayToolId),
			StringEscapeUtil.escapeJavaScript(result != null ? result : ""),
			success
		);
		logger.debug("🔄 Executing tool end script: {}", toolEndScript);
		this.browser.execute(toolEndScript);
	}

	private void setInputEnabled(boolean enabled) {
		// A chat_request without a server-issued chatId creates a new Runtime
		// conversation on every turn. Keep input disabled until the session is valid.
		if (enabled && !hasValidChatSession()) {
			logger.debug("Input enable deferred: chat session is not ready (ready={}, chatId={})",
				this.isChatSessionReady, this.chatSessionId);
			enabled = false;
		}
		final boolean effectiveEnabled = enabled;

		// Update state manager
		if (stateManager != null) {
			stateManager.setInputEnabled(effectiveEnabled);
		}

		// 단일 asyncExec로 SWT inputArea와 Browser JS 상태를 원자적으로 동기화
		// Race condition 방지를 위해 모든 UI 상태 변경을 한 번에 처리
		SwtUtils.invokeOnDisplayThread(() -> {
			// 1. SWT inputArea 활성화/비활성화
			if (this.inputArea != null && !this.inputArea.isDisposed()) {
				this.inputArea.setEnabled(effectiveEnabled);
			}

			// 2. Browser JS 버튼 + HTML textarea 활성화/비활성화
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("setSendButtonEnabled(" + effectiveEnabled + ");");
				this.browser.execute("setHtmlTextareaEnabled(" + effectiveEnabled + ");");
				// 어느 방향이든 "처리 중 큐잉 모드"는 해제 — 큐잉 모드 진입은 setProcessingInputState 전용.
				this.browser.execute("if (typeof davisSetProcessing === 'function') davisSetProcessing(false);");
			}

			// 3. 활성화 시 HTML textarea에 포커스 설정
			if (effectiveEnabled && this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("document.getElementById('chat-input') && document.getElementById('chat-input').focus();");
			}

			logger.debug("Input enabled: {}", effectiveEnabled);
		}, this.inputArea);
	}

	private boolean hasValidChatSession() {
		return this.isChatSessionReady
			&& this.chatSessionId != null
			&& !this.chatSessionId.trim().isEmpty();
	}

	/**
	 * 사용자 취소(Cancel) 후 입력 상태를 즉시 복구한다.
	 *
	 * <p>{@code CancelStreamFunction}이 호출하는 진입점. 정상 완료(STREAM_END) 경로는
	 * 서버 응답 도착 시 {@code setInputEnabled(true)} + {@code isProcessingMessage=false}를
	 * 함께 수행하지만, 취소 경로는 서버 ACK를 기다리지 않고 클라이언트가 선제적으로 입력을
	 * 되돌려야 한다. 이 메서드는 다음을 수행한다:</p>
	 * <ul>
	 *   <li>{@code isProcessingMessage}를 false로 리셋 — runtime 상태 폴러의 자동 복구 가드 해제</li>
	 *   <li>{@code setInputEnabled(true)} — SWT inputArea와 Browser HTML chat-input/send 버튼 활성화</li>
	 * </ul>
	 *
	 * <p>{@code streamCancelled} 플래그는 여기서 리셋하지 않는다. cancel 직후에도 WebSocket 리더
	 * 스레드가 이미 큐잉한 CHUNK들이 Display 큐에 남아 있을 수 있고, 이 가드가 풀리면 그 CHUNK들이
	 * 렌더링되어 취소가 무효화된 것처럼 보인다. 플래그는 다음 STREAM_START(line 2419)에서 새 스트림
	 * 시작 시 안전하게 false로 리셋된다.</p>
	 *
	 * <p>서버에서 늦게 STREAM_END가 도착해도 동일 로직을 idempotent하게 다시 호출하므로 부작용 없음.</p>
	 */
	public void onStreamCancelledFinalize() {
		this.isProcessingMessage = false;
		setInputEnabled(true);
		// 사용자 취소 — 큐잉 메시지는 자동 전송하지 않고 입력창으로 복원 (Claude Code 패턴)
		restoreQueuedMessagesToInput();
	}

	/**
	 * 채팅 뷰 브라우저에서 피드백 오버레이를 'menu' 진입점으로 엽니다.
	 */
	public void openFeedbackOverlay() {
		SwtUtils.invokeOnDisplayThread(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("openFeedbackOverlay('menu');");
			}
		}, this.browser);
	}

	/**
	 * Dispose resources when this tab is closed
	 */
	public void dispose() {
		logger.debug("ChatContentView dispose for session: {}", this.csid);

		this.browserInitCompleted = false;
		if (this.externalModeListener != null) {
			DavisCodeUI.getDefault().getPreferenceStore().removePropertyChangeListener(this.externalModeListener);
			this.externalModeListener = null;
		}

		// 경로 B 상한 타이머 스레드 정리 — 예약이 남으면 뷰가 닫힌 뒤 알림이 뜬다
		this.runAndSendTracker.clear();
		clearAuthServerRetry();
		this.runAndSendScheduler.shutdownNow();

		// Dispose Diff Engine controller
		if (this.diffController != null) {
			this.diffController.dispose();
			this.diffController = null;
		}

		// Dispose autocomplete manager
		if (this.autocompleteManager != null) {
			this.autocompleteManager.dispose();
			this.autocompleteManager = null;
		}

		// Stop runtime status poller
		if (this.runtimeStatusPoller != null) {
			this.runtimeStatusPoller.stop();
			this.runtimeStatusPoller = null;
		}

		// Remove listener from websocket manager
		if (this.websocketManager != null) {
			this.websocketManager.removeListener(this);
		}

		// Unregister session loop broker listeners (broker 는 workbench 전역 singleton)
		if (this.loopListener != null) {
			com.skax.davis.loop.LoopStatusBroker.getInstance().removeListener(this.loopListener);
			this.loopListener = null;
		}
		if (this.loopRejectionListener != null) {
			com.skax.davis.loop.LoopStatusBroker.getInstance().removeRejectionListener(this.loopRejectionListener);
			this.loopRejectionListener = null;
		}
		if (this.jobListener != null) {
			com.skax.davis.job.JobEventBroker.getInstance().removeListener(this.jobListener);
			this.jobListener = null;
		}
		if (this.jobRejectionListener != null) {
			com.skax.davis.job.JobEventBroker.getInstance().removeRejectionListener(this.jobRejectionListener);
			this.jobRejectionListener = null;
		}

		// DC-1322
		if (this.llmConfigListener != null) {
			ChatWebSocketManager.removeLlmConfigListener(this.llmConfigListener);
			this.llmConfigListener = null;
		}

		// Remove and disconnect this chat session's WebSocket manager from registry
		try {
			DavisCodeUI.getPlugin()
				.getWebsocketManagerRegistry()
				.remove(this.csid);
			logger.debug("WebSocket manager removed from registry for session: {}", this.csid);
		} catch (Exception e) {
			logger.error("Failed to remove WebSocket manager from registry", e);
		}

		// Remove resource repository listener
		resourceRepository.removeListener(this);

		// Remove resource selection listener
		if (this.resourceSelectionManager != null) {
			this.resourceSelectionManager.removeListener(this);
		}

		// Remove selection listener from current active editor (BEFORE removing part listener)
		removeSelectionListener();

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

		// Cancel any pending refreshLayout timer so it doesn't fire after
		// dispose and touch freed widgets.
		if (this.refreshLayoutDeferredTask != null) {
			Display.getDefault().timerExec(-1, this.refreshLayoutDeferredTask);
			this.refreshLayoutDeferredTask = null;
		}

		// Dispose composite and all children
		if (this.composite != null && !this.composite.isDisposed()) {
			this.composite.dispose();
		}
	}

	/**
	 * Set focus to input area
	 *
	 * <p>SWT {@code inputArea}는 sashForm weight 0으로 접혀 있는 hidden 위젯이고,
	 * 사용자가 실제로 보고 타이핑하는 곳은 Browser 내부 HTML {@code <textarea id="chat-input">}이다.
	 * 따라서 SWT 포커스만 잡으면 캐럿이 보이지 않는 hidden Text로 들어가 입력이 끊긴 것처럼 보인다.
	 * Browser에도 JS focus를 라우팅한다. macOS Cocoa의 makeFirstResponder busy loop 회피를 위해
	 * 다음 dispatch tick으로 defer (CTabFolder.layout 직후 같은 tick에 실행하면 hang 관측).</p>
	 */
	public void setFocus() {
		if (this.inputArea != null && !this.inputArea.isDisposed()) {
			this.inputArea.setFocus();
		}
		if (this.browser != null && !this.browser.isDisposed()) {
			final Browser b = this.browser;
			Display.getDefault().asyncExec(() -> {
				if (!b.isDisposed()) {
					b.execute(
						"var el = document.getElementById('chat-input');"
						+ "if (el && !el.disabled) el.focus();");
				}
			});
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
			Rectangle clientArea = this.composite.getClientArea();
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
				Rectangle parentBounds = this.browser.getParent().getClientArea();
				logger.debug("Parent client area: {}, Current browser bounds: {}",
					parentBounds, this.browser.getBounds());

				// Skip setBounds when bounds are unchanged. Repeated setBounds
				// with identical rectangles can trigger native resize event
				// storms (observed as windowSendEvent busy loop).
				if (!parentBounds.equals(this.browser.getBounds())) {
					this.browser.setBounds(parentBounds);
				}
			}

			// Force redraw
			this.browser.redraw();
			this.browser.update();

			logger.debug("Browser layout refreshed, new bounds: {}", this.browser.getBounds());
		}

		// Schedule a second layout update after a short delay.
		// This ensures everything is properly sized after the first layout
		// completes. Debounced: if refreshLayout() is called repeatedly
		// (e.g. rapid tab/history switching), only the latest pending task
		// survives — prevents timer-backlog that used to pile up browser
		// JS executions and back the UI thread into a hang.
		if (this.refreshLayoutDeferredTask != null) {
			Display.getDefault().timerExec(-1, this.refreshLayoutDeferredTask);
		}
		this.refreshLayoutDeferredTask = () -> {
			this.refreshLayoutDeferredTask = null;
			if (this.composite != null && !this.composite.isDisposed()) {
				this.composite.layout(true, true);
			}
			if (this.sashForm != null && !this.sashForm.isDisposed()) {
				this.sashForm.layout(true, true);
			}
			if (this.browser != null && !this.browser.isDisposed()) {
				// Second attempt to fix browser size — skip if already matching
				if (this.browser.getParent() != null && !this.browser.getParent().isDisposed()) {
					Rectangle parentBounds = this.browser.getParent().getClientArea();
					if (!parentBounds.equals(this.browser.getBounds())) {
						this.browser.setBounds(parentBounds);
					}
				}
				this.browser.redraw();

				// Scroll to bottom after layout is stable. Dropped the
				// console.debug call — it forwarded to ConsoleLogFunction
				// and amplified log churn during repeated layout refreshes.
				this.browser.execute(
					"try {" +
					"  var content = document.getElementById('content');" +
					"  if (content) { content.scrollTop = content.scrollHeight; }" +
					"} catch(e) {" +
					"  console.error('Error in tab activation:', e);" +
					"}"
				);
			}
		};
		Display.getDefault().timerExec(100, this.refreshLayoutDeferredTask);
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

		// Diff Engine controller 초기화
		initDiffController();

		/***************************************************
		 * 초기 전송 정보 (NEW SPEC)
		 ***************************************************/

		// server workspace-sync, history-add 후에 input activate
		if(DavisPreferenceUtil.isUseServerSession()) {
			setInputEnabled(false);

			// 서버 세션을 사용할 때는 history 버튼 보이기
			SwtUtils.invokeOnDisplayThread(() -> {
				if (this.browser != null && !this.browser.isDisposed()) {
					this.browser.execute("setHistoryButtonVisible(true);");
					// 현재 연결 상태에 맞게 enabled 설정
					boolean isConnected = websocketManager != null && websocketManager.isConnected();
					this.browser.execute("setSendButtonEnabled(" + isConnected + ");");
				}
			}, this.browser);
		}

		if(DavisPreferenceUtil.isTmpUseApiKey()) {
			// 인증 흐름 시작
			String authStateReqId = this.websocketManager.sendAuthState();
			logger.debug("Sent auth_state request, reqId: {}", authStateReqId);
			return; // workspace_sync는 인증 후 진행
		} else {
			// DC-1322: 비인증(오프라인/스탠드얼론) 경로는 인증이 없으므로 연결 시점에 즉시
			// 로컬에 저장된 개인 LLM 설정을 Runtime에 동기화한다. 인증 경로(online)는
			// 미인증 세션의 set 을 Runtime이 거부하므로(신규 계약) proceedAfterAuth 가
			// 인증 완료 후에 담당한다 (DC-2432).
			syncPersonalLlmConfigOnConnect();
			String workspaceSyncReqId = this.websocketManager.sendWorkspaceSync();
			logger.debug("Sent workspace sync with reqId: {}", workspaceSyncReqId);
			// DC-777: 연결 시 현재 worktree 상태 동기화 (상태바)
			this.websocketManager.sendWorktreeStatus();
			// 세션 루프 목록 동기화 (비인증 경로 — 인증 경로는 proceedAfterAuth 가 담당)
			this.websocketManager.sendLoopList();
			// 백그라운드 잡 목록 동기화 — 같은 경로 (뷰 재오픈 복원도 이 요청이 담당)
			this.websocketManager.sendJobList();
		}

		// DC-1322: 연결(재연결 포함)될 때마다 채팅 모델 스위처 소스(개인/프로젝트)·허용 목록 최신화.
		requestLlmConfigStatusForModelSwitcher();
	}

	private void initDiffController() {
		if (this.websocketManager != null && this.browser != null) {
			this.diffController = new DiffController(this.websocketManager, this.browser);
			this.websocketManager.setDiffController(this.diffController);
			logger.debug("DiffController initialized for session: {}", this.csid);
		}
	}

	private void initViewAfterBrowserLoaded() {
		if (this.browser == null || this.browser.isDisposed()) {
			return;
		}
		if (this.browserInitCompleted) {
			return;
		}
		
		this.browserInitCompleted = true;
		logger.debug("Browser init completed (csid={})", this.csid);

		// 웹뷰 준비 전에 온 bypass 허용 값을 지금 보낸다 — 선택지 노출이 그 값으로 정해진다.
		pushBypassAllowedToBrowser();

		// 웹뷰(재)로드 — JS 가 새로 뜨므로, 선택 기억이 살아 있어도 push 가 없으면
		// 버튼만 숨겨진 채(요청은 계속 기억값을 싣는 상태)로 남는다. 현재 상태를
		// 한 번 더 push 한다(중복 제거 키는 로드마다 리셋되므로 이번엔 실제로 나간다).
		// 웹뷰의 모델 선택은 새 JS 에서 비어 시작하므로, 재사용된 매니저가 이전 모델 오버라이드를
		// 들고 있어 선택 UI 가 숨겨진 채 시작하는 일이 없게 먼저 맞춘다.
		if (this.websocketManager != null) {
			this.websocketManager.setSelectedModel(this.selectedModel);
		}
		pushReasoningEffortStateToBrowser();

		// External Runtime 모드 상태를 JS에 전달
		boolean isExternal = DavisPreferenceUtil.isRuntimeExternal();
		browser.execute("setExternalMode(" + isExternal + ");");

		// DC-993: 공지 게시판 가용 여부는 davisOpenBoard(Java)가 클릭 시점에 판정한다(반환 boolean).
		// 뷰 init 이후 adminBackendUrl 이 설정돼도 stale 없이 반영되도록 캐시 플래그를 두지 않는다.

		// 외부 모드 변경 시 실시간 반영
		externalModeListener = new org.eclipse.jface.util.IPropertyChangeListener() {
			@Override
			public void propertyChange(org.eclipse.jface.util.PropertyChangeEvent event) {
				if (DavisPreferenceConstants.RUNTIME_EXTERNAL.equals(event.getProperty())) {
					boolean ext = DavisPreferenceUtil.isRuntimeExternal();
					SwtUtils.invokeOnDisplayThread(new Runnable() {
						@Override
						public void run() {
							browser.execute("setExternalMode(" + ext + ");");
						}
					}, browser);
				}
			}
		};
		DavisCodeUI.getDefault().getPreferenceStore().addPropertyChangeListener(externalModeListener);

		// Start runtime status polling now that Browser HTML is fully loaded
		if (this.runtimeStatusPoller != null) {
			this.runtimeStatusPoller.start();
		}

		// If connection was not attempted (e.g., API key missing),
		// set disconnected status now that browser is ready
		if (!this.connectionAttempted) {
			logger.debug("Browser loaded but connection was not attempted - setting disconnected status");
			onConnectionStatusChanged(false);
			return;
		}

		// RuntimeStatusPoller가 상태를 폴링하므로 별도 체크 불필요

		// DC-1509: 웹소켓 연결(initCommAfterConnected)이 webview 준비보다 먼저 끝나면
		// 그때 보낸 llm_config_status 응답을 JS 브릿지가 아직 없어 못 받는다. webview 준비가
		// 끝난 이 시점에 이미 연결돼 있다면 다시 조회해 모델 스위처 상태를 채운다.
		if (this.websocketManager != null && this.websocketManager.isConnected()) {
			requestLlmConfigStatusForModelSwitcher();
		}

		// Initialize active editor display with delay to ensure JavaScript is ready
		Display.getDefault().timerExec(200, () -> {
			if (browser != null && !browser.isDisposed()) {
				initializeActiveEditorDisplay();
			}
		});

		// DC-980: webview 준비 후 슬래시 2단계 레지스트리 prewarm push(§6). JS 브릿지 정의 보장을 위해 약간 지연.
		Display.getDefault().timerExec(300, () -> {
			if (autocompleteManager != null && browser != null && !browser.isDisposed()) {
				autocompleteManager.pushRegistry();
			}
		});


		/***************************************************
		 * 메시지 테스트
		 ***************************************************/
		if(DevelopmentMode.getInstance().isInDevelopmentMode()) {
			//hideWelcomeMessage();
			//appendUserMessage("00000000-1111-0000-1111-000000000000", "테스트 메시지야...");
			//new ViewDebug(this, websocketManager).checkView();
			
		}
	}

	/**
	 * 뷰 재오픈 시 setText 가 동기 완료되면 ProgressAdapter.completed 가 생략될 수 있다.
	 * JS 브릿지 주입 여부를 폴링해 {@link #initViewAfterBrowserLoaded()} 를 보장한다.
	 */
	private void scheduleBrowserInitFallback() {
		final Runnable attempt = () -> {
			if (this.browserInitCompleted || this.browser == null || this.browser.isDisposed()) {
				return;
			}
			try {
				Object ready = this.browser.evaluate("return typeof davisHtmlSendMessage === 'function';");
				if (Boolean.TRUE.equals(ready)) {
					initViewAfterBrowserLoaded();
				}
			} catch (Exception e) {
				logger.debug("Browser init fallback not ready yet: {}", e.getMessage());
			}
		};
		
		Display.getDefault().asyncExec(attempt);
		Display.getDefault().timerExec(50, attempt);
		Display.getDefault().timerExec(200, attempt);
		Display.getDefault().timerExec(500, attempt);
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
		// DC-2648: 재생이 이어지는 동안은 완료 판정을 미룬다 — 마지막 프레임부터 다시 잰다.
		if (this.isHistoryLoading) {
			this.lastHistoryReplayFrameAt = System.currentTimeMillis();
		}
		if (!this.isHistoryLoading
			&& !chatResponse.getType().startsWith("chat_history_")
			&& !chatSessionGuard.acceptsTurn(this.chatSessionId, chatResponse.getChatId())) {
			return;
		}
        if (ChatResponse.Type.RETRY_STATUS.equals(chatResponse.getType())) {
            handleRetryStatus(chatResponse);
            return;
        }

		// DC-1206: 활성 응답에서 envelope chatId 회수 (chatSessionId 유실 복구)
		attemptChatIdRecoveryFromActiveResponse(chatResponse);

		// 추론 블록은 "다음 턴 노드가 붙는 순간" 닫힌다. 그 노드를 만드는 프레임이
		// 텍스트인지 도구인지 서브에이전트인지 가리지 않으므로, 추론이 아닌 프레임이
		// 오면 여기서 일괄로 남은 델타를 내보낸다. 안 그러면 마지막 조각이 블록이 닫힌
		// 뒤에 도착해 새 추론 블록으로 새어 나간다.
		if (!ChatResponse.Type.THINKING_CHUNK.equals(chatResponse.getType())) {
			flushPendingThinking();
		}

		switch (chatResponse.getType()) {
			case ChatResponse.Type.CHAT_REQUEST:	// history load 시에만 전달
				// Runtime 발신 합성 요청(세션 루프 재주입·종료 알림 턴, isMeta) — 사용자 버블은
				// 렌더하지 않되 "보이지 않는 턴 경계"는 심는다. 완전 무시하면 JS 의 같은 턴
				// 버블 재사용(DC-1112)이 사용자 버블 부재를 "같은 턴 진행 중"으로 오판해
				// 루프 턴들을 한 버블로 병합한다. 근거는 구조화 필드(isMeta/is_meta)만 —
				// 마커 문자열 파싱 아님(오탐 없음). 저장·모델 컨텍스트 불변, 표시 계층 처리.
				if (StreamLaneUtil.isMetaChatRequest(chatResponse.getData())) {
					SwtUtils.invokeOnDisplayThread(() -> {
						this.browser.execute("if (typeof davisMarkLoopTurnBoundary === 'function') davisMarkLoopTurnBoundary();");
					}, this.browser);
					break;
				}
				setInputEnabled(false);
				
			String sessionReqChatId = chatResponse.getChatId();
			if(sessionReqChatId != null && sessionReqChatId.length() > 0) {
				// 히스토리로 옛 대화를 여는 복원 프레임 — 끝나지 않은 새 대화가 가진 임시
				// 선택을 이 대화로 넘겨주지 않는다(폐기).
				if (this.websocketManager != null) {
					this.websocketManager.getReasoningEffortState().clearPendingSelection();
				}
				applyChatSessionId(sessionReqChatId);
				this.websocketManager.setChatSessionId(sessionReqChatId);
				this.isChatSessionReady = true;					// 대화 확정 — 루프 패널의 "현재 대화" 필터 기준이 바뀌었으므로 재push
					pushLoopStateToBrowser();
				}
				
				// 취소 타이머 비활성화 (history load)
				
				// 사용자 메시지 복원 (히스토리 복원 시)
				String userMessage = chatResponse.getMessage();
				if (userMessage != null) {
					String messageId = PluginUniqueId.createReqId();	// TODO : 받은 걸로 써야 하나????/
					// DC-1322: 저장된 요청의 model 오버라이드(chat_request.data.model)로 안내선 복원.
					Object savedModel = chatResponse.getData() != null ? chatResponse.getData().get("model") : null;
					maybeInsertModelChangeDivider(
						resolveEffectiveModel(savedModel != null ? String.valueOf(savedModel) : null));
					appendUserMessageSync(messageId, userMessage);
					// DC-949: 첨부 이미지 복원 — 텍스트 버블 아래 썸네일 렌더
					appendUserMessageImagesFromData(messageId, chatResponse.getImages());
				}
				break;

			case ChatResponse.Type.STREAM_START: {
				// 인터리브 스트림(외부 lane) — current 스트림이 아직 열려 있는데 다른 reqId 의
				// 스트림이 시작되는 경우 (세션 루프 합성 턴이 사용자 턴 마지막 세그먼트보다
				// 먼저 도착 등). current 상태(버퍼·확정 커서·segment)를 클로버하면 텍스트가
				// 남의 버블로 새고 조기 finalize·커서 역전이 생기므로, current 는 유지하고
				// 이 스트림은 자기 버블(외부 lane)에 분리 수집한다.
				String foreignReplyTo = chatResponse.getReplyTo();
				String foreignSid = chatResponse.getStreamId();
				String curSidAtStart = this.stateManager.getCurrentStreamId();
				if (StreamLaneUtil.isForeignStreamStart(foreignReplyTo, foreignSid,
						curSidAtStart,
						curSidAtStart != null && activeStreamIds.contains(curSidAtStart),
						this.stateManager.getCurrentReqId())) {
					foreignStreamReqIds.put(foreignSid, foreignReplyTo);
					foreignTextBuffers.computeIfAbsent(foreignReplyTo, k -> new StringBuilder());
					activeStreamIds.add(foreignSid);
					if (this.isHistoryLoading) {
						historyReplayOpenStreams.put(foreignSid, foreignReplyTo + "_ai");
					}
					final String fMsgId = foreignReplyTo + "_ai";
					final String fSidJs = StringEscapeUtil.escapeJavaScript(foreignSid);
					SwtUtils.invokeOnDisplayThread(() -> {
						this.browser.execute("if (typeof davisAppendForeignTurnBubble === 'function') davisAppendForeignTurnBubble('" + fMsgId + "', '" + fSidJs + "');");
					}, this.browser);
					logger.info("[loop] foreign stream start — 외부 lane 수집: replyTo={} sid={} (current={})",
						foreignReplyTo, foreignSid, this.stateManager.getCurrentReqId());
					break;
				}
				// 외부 lane → current 인계(handoff): lane 으로 수집되던 reqId 가 current 경로로
				// 이어받는 경우(HIL 재개 세그먼트가 current 빈 시점에 도착 등), lane 버퍼에
				// 남은 카드 이전 텍스트를 먼저 자기 버블에 확정 렌더한다 — 안 하면 그 텍스트가
				// 고아가 되어 유실된다 (current 종료 flush 는 current 버퍼만 본다).
				if (foreignReplyTo != null && foreignTextBuffers.containsKey(foreignReplyTo)) {
					StringBuilder handoff = foreignTextBuffers.remove(foreignReplyTo);
					final Integer hSeg = foreignSegmentIds.remove(foreignReplyTo);
					final String hType = foreignSemanticTypes.remove(foreignReplyTo);
					if (handoff != null && handoff.toString().trim().length() > 0) {
						final String hMsgId = foreignReplyTo + "_ai";
						final String hHtml = FlexmarkParser.getInstance().parseToHtml(handoff.toString());
						SwtUtils.invokeOnDisplayThread(() -> {
							this.browser.execute("updateLastParagraph('" + hMsgId + "', '"
								+ StringEscapeUtil.escapeJavaScript(hHtml) + "', "
								+ (hSeg != null ? hSeg.toString() : "null") + ", "
								+ (hType != null ? "'" + StringEscapeUtil.escapeJavaScript(hType) + "'" : "null") + ");");
							this.browser.execute("completeParagraph('" + hMsgId + "');");
						}, this.browser);
						logger.info("[loop] foreign→current 인계 — lane 버퍼 확정 렌더: replyTo={}", foreignReplyTo);
					}
				}
			}
				firstTextChunk = true;    // DC-714: 첫 TEXT 청크 플래그 리셋
				// 취소 플래그는 새 스트림 시작에서 리셋한다 — HIL 답변으로 재개된 스트림이
				// 이전 중단의 플래그에 막혀 통째로 드롭되지 않게 한다 (VSCode/IntelliJ 패리티).
				// 취소된 옛 스트림의 늦은 청크는 cancelledStreamIds(스트림별 격리)가 계속 막는다.
				streamCancelled = false;
				// 새 스트림에 이전 턴의 추론 잔여가 섞이지 않게 버퍼를 비운다.
				this.pendingThinking.setLength(0);
				this.lastThinkingFlushTime = 0;
				String streamReplyToForStart = chatResponse.getReplyTo();
				String aiMessageIdForStart = streamReplyToForStart != null ? streamReplyToForStart + "_ai" : null;
				boolean isTurnStreamResume = aiMessageIdForStart != null
					&& aiMessageIdForStart.equals(this.lastRenderedAiMessageId);
				if (!isTurnStreamResume) {
					clearSubTaskStreamState();
				}
				if (chatResponse.getStreamId() != null && !chatResponse.getStreamId().isEmpty()) {
					activeStreamIds.add(chatResponse.getStreamId());
					// DC-822 G: 재생 중 open stream 추적 (STREAM_END 없으면 interrupted로 복원)
					if (this.isHistoryLoading && aiMessageIdForStart != null) {
						historyReplayOpenStreams.put(chatResponse.getStreamId(), aiMessageIdForStart);
					}
				}
				// 라이브 턴의 스트림 시작은 큐잉 입력 상태 유지(입력창 enabled + 전송 버튼만 비활성).
				// 히스토리 replay·비진행 stray 스트림은 종전대로 입력을 잠근다 — replay 중
				// setProcessingInputState 를 타면 재생 도중 입력이 열려버린다.
				// 세션 루프 턴(종료 직후 유예 포함 — 종료 요약 턴)은 예외 — 런타임이 주입한
				// 합성 턴의 스트림이라 사용자 요청이 아니다. 입력 잠금·전송 버튼 비활성 없이
				// 정상 버블로만 렌더한다 (잠그면 루프가 도는 내내 입력이 잠긴다).
				// 예약 발화 턴도 같은 처리를 받는다 — 런타임이 주입한 합성 턴이라
				// 사용자 요청이 아니고, 잠그면 예약이 도는 동안 입력이 막힌다.
				boolean isLoopTurn = !this.isHistoryLoading && !this.isProcessingMessage
					&& (isLoopStreamAllowed() || isScheduledStreamAllowed(chatResponse));
				if (!this.isHistoryLoading && this.isProcessingMessage) {
					setProcessingInputState();
					// 사용자 턴이 쓴 모델 — 이미지 미지원으로 실패하면 이 모델을 기억한다
					this.turnImageModelKey = currentImageModelKey();
				} else if (!isLoopTurn) {
					setInputEnabled(false);
				}
				if (isLoopTurn && !isTurnStreamResume) {
					// 루프 합성 턴은 사용자 버블 없이 시작한다 — JS 의 같은 턴 버블 재사용
					// (DC-1112)이 "새 user 메시지 없음 = 같은 턴"으로 오판해 루프 턴들을 한
					// 버블로 병합하지 않도록, 보이지 않는 턴 경계를 먼저 심는다.
					// (재생은 isMeta chat_request 가 CHAT_REQUEST 분기에서 같은 경계를 심는다)
					SwtUtils.invokeOnDisplayThread(() -> {
						this.browser.execute("if (typeof davisMarkLoopTurnBoundary === 'function') davisMarkLoopTurnBoundary();");
					}, this.browser);
				}

				// 응답 중 새 채팅(+) 버튼 비활성화 (루프 턴은 헤더 잠금 없음 — 입력 비잠금과 동일 원칙)
				final boolean isLoopTurnForHeader = isLoopTurn;
				SwtUtils.invokeOnDisplayThread(() -> {
					if (!isLoopTurnForHeader) {
						this.browser.execute("setNewChatEnabled(false);");
					}
					// DC-714: Runtime 신호 호출 — 요청 시작
					this.browser.execute("window.davisSetMode('requesting');");
				}, this.browser);

				SwtUtils.invokeOnDisplayThread(() -> {
					// Enable auto-scroll when stream starts
					this.browser.execute("if (typeof autoScrollEnabled !== 'undefined') { autoScrollEnabled = true; console.debug('Auto-scroll enabled (stream start)'); }");
				}, this.browser);

				// Start new AI message and reset message buffer
				String streamReplyTo = streamReplyToForStart;
				if (streamReplyTo != null) {
					String aiMessageId = aiMessageIdForStart;
					// turn resume: DOM의 complete 블록은 유지되므로 버퍼·확정 커서도 유지
					if (!isTurnStreamResume) {
						this.stateManager.clearCurrentAiMessage();
						this.lastConfirmedPosition = 0;
					}
					appendAiMessage(aiMessageId, "", chatResponse.getStreamId());
					this.lastRenderedAiMessageId = aiMessageId;
					this.lastUpdateTime = 0;

					// Store current streamId and replyTo for cancellation
					this.stateManager.setCurrentStreamId(chatResponse.getStreamId());
					this.stateManager.setCurrentReqId(streamReplyTo); // Store replyTo as currentReqId

					// External plugin lifecycle (spec §3.3 phase=streaming) — bridge에 매핑이 없으면 silent skip
					com.skax.davis.ui.chat.bridge.ExternalChatBridge.getInstance()
						.notifyStreamStart(streamReplyTo);

					// ✅ Schedule cancel button to appear after 3 seconds (skip during history loading)
					if (!this.isHistoryLoading) {
				    	scheduleCancelButton();
					}
					
				}
				break;

			case ChatResponse.Type.THINKING_CHUNK: {
				if (shouldDropStreamChunk(chatResponse)) {
					break;
				}
				// 서브 lane 추론은 메인 타임라인에 섞지 않는다 — 서브에이전트 인라인 타임라인은
				// 자체 노드 집합을 쓰므로 메인 버블에 붙이면 순서가 뒤엉킨다.
				if (StreamLaneUtil.isSubStreamLane(chatResponse)) {
					break;
				}
				// 인터리브 스트림(외부 lane)의 추론은 버린다 — pendingThinking 은 current
				// 스트림 전용 버퍼라 섞이면 남의 버블에 붙는다 (추론은 표시 보조 정보).
				if (StreamLaneUtil.isForeignChunk(chatResponse.getReplyTo(), this.stateManager.getCurrentReqId())) {
					break;
				}
				String thinkingContent = chatResponse.getMessage();
				if (thinkingContent != null && !thinkingContent.isEmpty()) {
					this.pendingThinking.append(thinkingContent);
					long now = System.currentTimeMillis();
					this.lastThinkingArrivalTime = now;
					if (this.lastThinkingFlushTime == 0
							|| now - this.lastThinkingFlushTime > THINKING_FLUSH_INTERVAL) {
						flushPendingThinking();
					}
				}
				break;
			}

			case ChatResponse.Type.CHAT_MESSAGE:
				if (shouldDropStreamChunk(chatResponse)) {
					break;
				}
				// 히스토리 재생 시 런타임의 취소 안내 문구는 숨긴다 — interrupted 라벨이 동일 정보를 표시
				if (this.isHistoryLoading && chatResponse.getMessage() != null
						&& "스트리밍이 취소되었습니다.".equals(chatResponse.getMessage().trim())) {
					break;
				}
				// DC-836: 서브 lane — 메인 AI 버퍼 제외 (taskId·streamRole=sub)
				if (StreamLaneUtil.isSubStreamLane(chatResponse)) {
					handleSubTaskChatMessage(chatResponse);
					break;
				}
				// 인터리브 스트림(외부 lane)의 TEXT — current 버퍼에 섞지 않고 자기 lane
				// 버퍼에 수집한다 (그 스트림의 stream_end 가 자기 버블로 일괄 렌더).
				// 사용자 전송이 current 를 전환한 뒤 남은 이전 스트림 꼬리도 lazy 로 흡수.
				if (StreamLaneUtil.isForeignChunk(chatResponse.getReplyTo(), this.stateManager.getCurrentReqId())
						&& chatResponse.getMessage() != null) {
					foreignTextBuffers
						.computeIfAbsent(chatResponse.getReplyTo(), k -> new StringBuilder())
						.append(chatResponse.getMessage());
					// segment 메타 보존 — 렌더 시 래퍼 생성(타임라인 레일 노드) 근거
					if (chatResponse.getSegmentId() != null) {
						foreignSegmentIds.put(chatResponse.getReplyTo(), chatResponse.getSegmentId());
					}
					if (chatResponse.getSemanticType() != null) {
						foreignSemanticTypes.put(chatResponse.getReplyTo(), chatResponse.getSemanticType());
					}
					break;
				}
				// DC-714: 첫 TEXT 청크 시 응답 모드 전환
				if (firstTextChunk) {
					firstTextChunk = false;
					SwtUtils.invokeOnDisplayThread(() -> {
						this.browser.execute("window.davisSetMode('responding'); window.davisSetHint(null); window.davisNoteActivity();");
					}, this.browser);
				}
				// Append new chunk to AI message with optimized processing
				// Note: Thinking mode chunks are already filtered out by MessageFactory
				if (this.stateManager.getCurrentReqId() != null && chatResponse.getMessage() != null) {
					String newChunk = chatResponse.getMessage();
						// DC-822: 현재 segment 추적 (STREAM_END flush 가 올바른 segment 래퍼를 타겟하도록)
						if (chatResponse.getSegmentId() != null) {
							this.currentSegmentId = chatResponse.getSegmentId();
						}
					if (USE_INCREMENTAL_RENDERING && this.lastConfirmedPosition > 0) {
						String buf = this.stateManager.getCurrentAiMessage().toString();
						int confirmedEnd = Math.min(this.lastConfirmedPosition, buf.length());
						if (confirmedEnd > 0) {
							String confirmed = buf.substring(0, confirmedEnd);
							// DC-822: 누적(cumulative) 재전송만 prefix를 떼어낸다. 과거의 prefix-skip 분기는
							// 제거 — delta 스트림에서 개행(줄바꿈)처럼 짧은 청크가 pretext 맨 앞 글자와
							// prefix-일치하면 통째로 버려져(run_command resume 세그먼트 줄바꿈 전멸 →
							// 헤딩/리스트/테이블이 raw 마크다운으로 표시) 데이터가 유실됐다.
							if (newChunk.startsWith(confirmed)) {
								newChunk = newChunk.substring(confirmed.length());
								if (newChunk.isEmpty()) {
									break;
								}
							}
						}
					}

					this.stateManager.getCurrentAiMessage().append(newChunk);

					// Optimized: Update immediately for first few chunks, then throttle
					long currentTime = System.currentTimeMillis();
					long timeSinceLastUpdate = currentTime - lastUpdateTime;

					// Update if:
					// 1. First update (lastUpdateTime == 0)
					// 2. Less than 3 updates in first second (for smooth start)
					// 3. Interval has passed since last update
					// 4. Significant content changes (code blocks, paragraphs, long chunks)
					// 5. Incremental mode: adaptive interval for long paragraphs
					long currentParagraphLength = this.stateManager.getCurrentAiMessage().length() - lastConfirmedPosition;
					long updateInterval = USE_INCREMENTAL_RENDERING && currentParagraphLength > 1000
						? 200  // 긴 단락은 200ms 간격으로 느리게
						: 100; // 일반적으로 100ms

					// DC-822 fix: newChunk.length() > 50 조건 제거 — 큰 청크가 와도 스로틀 무시하지 않음.
				// 큰 청크 즉시 렌더가 "타닥타닥" 느낌의 주원인. 구조 변경(``` / 빈줄)만 즉시 렌더.
				boolean shouldUpdate = this.isHistoryLoading || lastUpdateTime == 0 ||
						(this.stateManager.getCurrentAiMessage().length() < 100 && timeSinceLastUpdate > 50) ||
						timeSinceLastUpdate > updateInterval ||
						newChunk.contains("```") || newChunk.contains("\n\n");

					if (shouldUpdate) {
						// DC-499: 고빈도 스트림 청크는 asyncExec로 전환. syncExec을 쓰면 java-websocket
						// 리더 스레드가 UI 스레드 완료까지 대기해 뒤따라 오는 system/ping 수신이 밀려
						// runtime의 15초 pong timeout을 넘기고 disconnect된다.
						// 히스토리 재생은 syncExec — 서브 tool의 completeParagraph와 async 렌더 race 방지.
						// async 전환 시 race 방지를 위해 런어블이 필요한 값은 reader 스레드에서
						// 미리 캡처한다. 특히 getCurrentAiMessage()는 StringBuilder 참조를
						// 돌려주는데 STREAM_START가 clearCurrentAiMessage()로 빌더를 교체하면
						// 런어블이 실행될 때 비어 있는 버퍼를 읽어 잘못된 내용을 렌더한다.
						final String capturedReqId = this.stateManager.getCurrentReqId();
						final String msgSnapshot = this.stateManager.getCurrentAiMessage().toString();
						final int capturedConfirmedPos = this.lastConfirmedPosition;
						// DC-822: segmentId 가 null 인 청크(resume 경계의 개행 마커 등)는 버블 직속 맨몸 블록을
						// 만들어 같은 답변이 segment 래퍼와 중복 렌더된다(도트없음/도트 두 벌). 마지막 non-null
						// segment(currentSegmentId)로 라우팅해 현재 래퍼에 합친다. 레거시 런타임은 계속 null이라
						// 기존(버블 직속) 동작 유지.
						final Integer capturedSegId = this.currentSegmentId;
						if (capturedReqId != null) {
							Runnable renderUpdate = () -> {
								if (USE_INCREMENTAL_RENDERING) {
									String newText = msgSnapshot.substring(
										Math.min(capturedConfirmedPos, msgSnapshot.length()));
									String htmlContent = FlexmarkParser.getInstance().parseStreamingToHtml(newText);
									this.browser.execute("updateLastParagraph('" + capturedReqId + "_ai', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "', " + (capturedSegId != null ? capturedSegId.toString() : "null") + ", " + (chatResponse.getSemanticType() != null ? "'" + StringEscapeUtil.escapeJavaScript(chatResponse.getSemanticType()) + "'" : "null") + ");");
								} else {
									String htmlContent = FlexmarkParser.getInstance().parseStreamingToHtml(msgSnapshot);
									this.browser.execute("updateMessageContent('" + capturedReqId + "_ai', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
								}
							};
							if (this.isHistoryLoading) {
								SwtUtils.invokeOnDisplayThread(renderUpdate, this.browser);
							} else {
								SwtUtils.invokeOnDisplayThreadAsync(renderUpdate, this.browser);
							}
						}

						lastUpdateTime = currentTime;
					}
				}
				break;

			case ChatResponse.Type.TYPE_REVISION: {
				// DC-822: 기존 text segment 래퍼의 semanticType 사후 정정 — 클래스만 swap(내용/DOM 유지).
				// async 렌더는 FIFO 라 직전 텍스트 렌더 이후에 실행되어 대상 래퍼가 이미 존재한다.
				// 인터리브 스트림(외부 lane)의 정정 — DOM 은 아직 없으니(stream_end 일괄 렌더)
				// lane 메타에 반영한다. 버리면 tool_summary→reply 정정이 유실되어 렌더된
				// 세그먼트에 reply 도트(●)가 안 생긴다 (레일 마커는 semanticType CSS).
				// 서브에이전트는 segmentId 를 따로 매기므로 서브 lane 정정을 메인 버블에 적용하면
				// 같은 번호의 메인 답변 세그먼트 표시가 바뀐다. 서브 타임라인에는 정정 대상이 없다.
				if (StreamLaneUtil.isSubStreamLane(chatResponse)) {
					break;
				}
				if (StreamLaneUtil.isForeignChunk(chatResponse.getReplyTo(), this.stateManager.getCurrentReqId())) {
					if (chatResponse.getSemanticType() != null) {
						foreignSemanticTypes.put(chatResponse.getReplyTo(), chatResponse.getSemanticType());
						if (chatResponse.getSegmentId() != null) {
							foreignSegmentIds.put(chatResponse.getReplyTo(), chatResponse.getSegmentId());
						}
					}
					break;
				}
				final String revReqId = this.stateManager.getCurrentReqId();
				if (revReqId != null && chatResponse.getSegmentId() != null && chatResponse.getSemanticType() != null) {
					final String revSeg = chatResponse.getSegmentId().toString();
					final String revType = StringEscapeUtil.escapeJavaScript(chatResponse.getSemanticType());
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						this.browser.execute("reviseSegmentType('" + revReqId + "_ai', " + revSeg + ", '" + revType + "');");
					}, this.browser);
				}
				break;
			}

			case ChatResponse.Type.MIDTURN_QUEUE_ACK:
				handleMidTurnQueueAck(chatResponse);
				break;

			case ChatResponse.Type.USER_MESSAGE_INJECTED:
				handleUserMessageInjected(chatResponse);
				break;

			case ChatResponse.Type.TURN_START: {
				// DC-823: 턴 시작 경계 — 현재 reqId 버블에 turn 메타 부착 + 헤더/티커 시작.
				// 취소 후 늦게 도착한 프레임은 드롭(streamCancelled).
				if (shouldDropStreamChunk(chatResponse)) {
					break;
				}
				// 턴 경계는 자신의 replyTo 를 따른다 — 인터리브 스트림(외부 lane)의 턴 경계가
				// current 버블의 step 수·fold 를 오염시키지 않게 (current 폴백은 구 Runtime 호환).
				final String tsReqId = chatResponse.getReplyTo() != null
					? chatResponse.getReplyTo() : this.stateManager.getCurrentReqId();
				if (tsReqId != null && chatResponse.getTurnId() != null) {
					final String tsTurnId = StringEscapeUtil.escapeJavaScript(chatResponse.getTurnId());
					final long tsStartedAt = chatResponse.getStartedAt() != null
						? chatResponse.getStartedAt() : System.currentTimeMillis();
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						this.browser.execute("onTurnStart('" + tsReqId + "_ai', '" + tsTurnId + "', " + tsStartedAt + ");");
					}, this.browser);
				}
				break;
			}

			case ChatResponse.Type.TURN_END: {
				// DC-823: 턴 종료 경계 — turn 메타(durationMs/terminal) 저장. terminal=false 는 HIL 멈춤(컨테이너 유지).
				// 실제 finalize(헤더 step수·fold·reply 분리)는 STREAM_END 최종 렌더 뒤에 수행한다(아래 STREAM_END 참고).
				if (shouldDropStreamChunk(chatResponse)) {
					break;
				}
				// 턴 경계는 자신의 replyTo 를 따른다 (TURN_START 와 동일 원칙)
				final String teReqId = chatResponse.getReplyTo() != null
					? chatResponse.getReplyTo() : this.stateManager.getCurrentReqId();
				if (teReqId != null && chatResponse.getTurnId() != null) {
					final String teTurnId = StringEscapeUtil.escapeJavaScript(chatResponse.getTurnId());
					final String teDuration = chatResponse.getDurationMs() != null
						? chatResponse.getDurationMs().toString() : "null";
					final boolean teTerminal = Boolean.TRUE.equals(chatResponse.getTerminal());
					SwtUtils.invokeOnDisplayThreadAsync(() -> {
						this.browser.execute("onTurnEnd('" + teReqId + "_ai', '" + teTurnId + "', " + teDuration + ", " + teTerminal + ");");
					}, this.browser);
				}
				break;
			}

			case ChatResponse.Type.STREAM_END: {
				// 인터리브 스트림(외부 lane) 종료 — current 상태(버퍼 flush/clear·입력 해제·
				// finalizeTurn)를 건드리면 남의 스트림을 조기 마감하고 확정 커서가 역전된다.
				// 자기 lane 버퍼만 자기 버블로 렌더하고 자기 턴만 확정한다.
				{
					String endSid0 = chatResponse.getStreamId();
					String endRto0 = chatResponse.getReplyTo();
					if (StreamLaneUtil.isForeignStreamEnd(
							endSid0 != null && foreignStreamReqIds.containsKey(endSid0),
							endRto0, endSid0,
							this.stateManager.getCurrentStreamId(),
							this.stateManager.getCurrentReqId())) {
						String fReq = endSid0 != null ? foreignStreamReqIds.remove(endSid0) : null;
						if (fReq == null) {
							fReq = endRto0;
						}
						if (endSid0 != null && !endSid0.isEmpty()) {
							activeStreamIds.remove(endSid0);
							historyReplayOpenStreams.remove(endSid0);
						}
						boolean fTerminal = true;
						if (chatResponse.getData() != null) {
							Object t = chatResponse.getData().get("terminal");
							if (t instanceof Boolean) {
								fTerminal = (Boolean) t;
							}
						}
						StringBuilder fBuf = fReq != null && fTerminal ? foreignTextBuffers.remove(fReq) : null;
						if (fReq != null) {
							final String fMsgId = fReq + "_ai";
							// 공백뿐인 버퍼(재개 세그먼트의 개행 마커 등)는 빈 블록을 만들지 않는다
							final String fHtml = fBuf != null && fBuf.toString().trim().length() > 0
								? FlexmarkParser.getInstance().parseToHtml(fBuf.toString()) : null;
							final Integer fSegId = fTerminal ? foreignSegmentIds.remove(fReq) : foreignSegmentIds.get(fReq);
							final String fSemType = fTerminal ? foreignSemanticTypes.remove(fReq) : foreignSemanticTypes.get(fReq);
							final boolean fTerm = fTerminal;
							SwtUtils.invokeOnDisplayThread(() -> {
								if (fHtml != null) {
									// finalizeLastSegment 는 기존 블록 갱신 전용(없으면 no-op)이라
									// 도구 행만 있던 lane 버블에서는 텍스트가 통째로 유실된다 —
									// 블록을 생성하는 updateLastParagraph 로 렌더 후 마감한다.
									// segmentId 를 전달해 segment 래퍼를 만들어야 타임라인 레일
									// 노드가 생긴다 (bare block 은 레일 CSS 대상이 아님).
									this.browser.execute("updateLastParagraph('" + fMsgId + "', '"
										+ StringEscapeUtil.escapeJavaScript(fHtml) + "', "
										+ (fSegId != null ? fSegId.toString() : "null") + ", "
										+ (fSemType != null ? "'" + StringEscapeUtil.escapeJavaScript(fSemType) + "'" : "null") + ");");
									this.browser.execute("completeParagraph('" + fMsgId + "');");
								}
								if (fTerm) {
									// 전역 idle 은 current 스트림이 없을 때만 — 사용자 스트림 진행 중에
									// lane 종료가 스피너/모드를 끄면 안 된다 (davisOnForeignStreamEnd 가 판정)
									this.browser.execute("if (typeof window.davisOnForeignStreamEnd === 'function') window.davisOnForeignStreamEnd('" + fMsgId + "');");
									this.browser.execute("finalizeTurn('" + fMsgId + "');");
								}
							}, this.browser);
						}
						logger.info("[loop] foreign stream end — 외부 lane 마감: replyTo={} sid={} terminal={}",
							fReq, endSid0, fTerminal);
						break;
					}
				}
				// DC-865: terminal 플래그를 먼저 판정한다. terminal=false 는 run_command/HIL 승인 등으로
				// generator 가 끝난 "세그먼트 종료"이지 턴 종료가 아니다(곧 같은 reply_to 로 다음
				// STREAM_START 가 와서 스트림 재개). 이 경우 아래 턴 종료 정리(취소버튼·입력잠금 해제·
				// isProcessingMessage=false·메시지별 토큰 라인·davisOnStreamEnd→davis-progress idle)를
				// 그대로 실행하면 턴 도중에 인디케이터가 꺼지고 토큰 라인이 떠버린다. 따라서 세그먼트
				// 종료면 대기 중 텍스트만 확정 렌더해 버블 깨짐만 막고, 상태는 전부 유지한 채 빠져나간다.
				// 필드 부재 시(구 Runtime) true 로 간주(하위 호환).
				boolean streamTerminal = true;
				if (chatResponse.getData() != null) {
					Object terminalVal = chatResponse.getData().get("terminal");
					if (terminalVal instanceof Boolean) {
						streamTerminal = (Boolean) terminalVal;
					}
				}
				// 이미지 미지원 — 채팅 모델 실패(errorCode)와 콘텐츠 필터 OCR 의 이미지 strip(imageStripReason).
				// OCR strip 은 승인 대기로 끊긴 세그먼트에 실릴 수 있어 terminal 과 무관하게 본다.
				// 히스토리 재생은 과거 기록이라 학습하지 않는다.
				if (!this.isHistoryLoading && ImageSupportRegistry.isImageUnsupportedStreamEnd(
						chatResponse.getErrorCode(), chatResponse.getData())) {
					learnImageUnsupported();
				}
				if (!streamTerminal) {
					if (this.stateManager.getCurrentReqId() != null
							&& this.stateManager.getCurrentAiMessage().length() > this.lastConfirmedPosition) {
						final String segReqId = this.stateManager.getCurrentReqId();
						final String segMsg = this.stateManager.getCurrentAiMessage().toString();
						// 꼬리 시작 위치·segment 는 lastConfirmedPosition 갱신 전에 캡처(아래 동기 렌더용).
						final int segTailStart = Math.min(this.lastConfirmedPosition, segMsg.length());
						final Integer segSegId = this.currentSegmentId;
						SwtUtils.invokeOnDisplayThread(() -> {
							if (USE_INCREMENTAL_RENDERING) {
								// 세그먼트 종료: 꼬리를 풀 마크다운으로 확정 렌더 후 마감(중복 방지 finalizeLastSegment).
								String segTail = segMsg.substring(segTailStart);
								if (!segTail.isEmpty()) {
									String segTailHtml = FlexmarkParser.getInstance().parseToHtml(segTail);
									this.browser.execute("finalizeLastSegment('" + segReqId + "_ai', " + (segSegId != null ? segSegId.toString() : "null") + ", '" + StringEscapeUtil.escapeJavaScript(segTailHtml) + "');");
								} else {
									this.browser.execute("completeParagraph('" + segReqId + "_ai');");
								}
							} else {
								String htmlContent = FlexmarkParser.getInstance().parseToHtml(segMsg);
								this.browser.execute("updateMessageContent('" + segReqId + "_ai', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
							}
						}, this.browser);
						this.lastConfirmedPosition = segMsg.length();
					}
					// 다음 세그먼트의 첫 TEXT 청크에서 다시 'responding' 으로 전환되도록 플래그만 리셋.
					firstTextChunk = true;
					// terminal=false 세그먼트도 정상 종료이므로 interrupted 복원 대상에서 제거.
					// activeStreamIds 도 함께 정리한다(VSCode/IntelliJ 패리티) — 남겨두면 HIL
					// 대기 중 "취소할 활성 스트림 없음" 판정이 불가능해 stop no-op 가드가 불발한다.
					if (chatResponse.getStreamId() != null && !chatResponse.getStreamId().isEmpty()) {
						historyReplayOpenStreams.remove(chatResponse.getStreamId());
						activeStreamIds.remove(chatResponse.getStreamId());
					}
					break;
				}

				if (chatResponse.getStreamId() != null && !chatResponse.getStreamId().isEmpty()) {
					activeStreamIds.remove(chatResponse.getStreamId());
					// DC-822 G: 정상 종료된 스트림은 interrupted 복원 대상에서 제거
					historyReplayOpenStreams.remove(chatResponse.getStreamId());
				}

				// Extract token usage data from STREAM_END response
				Object promptTokens = null;
				Object completionTokens = null;
				Object totalTokens = null;
				Object cost = null;
				Object tokenModel = null;
				Object tokenDuration = null;
				// DC-747: 현재 컨텍스트 크기 표시용
				Object lastInputTokens = null;
				Object contextLength = null;
				Object contextUsageRatio = null;
				// DC-1019: context breakdown, warning level, effective window
				Map<String, Object> contextBreakdown = null;
				Object usageWarningLevel = null;
				Object effectiveWorkingWindow = null;
				if (chatResponse.getData() != null) {
					Map<String, Object> data = chatResponse.getData();
					promptTokens = data.get("prompt_tokens");
					completionTokens = data.get("completion_tokens");
					totalTokens = data.get("total_tokens");
					cost = data.get("cost");
					tokenModel = data.get("model");
					tokenDuration = data.get("duration");

					// DC-426: tokenUsage 필드 추가 파싱
					// DC-747: lastInputTokens / contextLength / contextUsageRatio 함께 파싱
					// DC-1019: contextBreakdown / usageWarningLevel / effectiveWorkingWindow 파싱
					Object tokenUsageObj = data.get("tokenUsage");
					if (tokenUsageObj instanceof Map) {
						@SuppressWarnings("unchecked")
						Map<String, Object> tokenUsage = (Map<String, Object>) tokenUsageObj;
						Object inputTokensVal = tokenUsage.get("inputTokens");
						Object outputTokensVal = tokenUsage.get("outputTokens");
						Object totalTokensVal = tokenUsage.get("totalTokens");

						// tokenUsage에서 세션 토큰 값 보충 (top-level 필드가 없을 때)
						if (promptTokens == null && inputTokensVal != null) {
							promptTokens = inputTokensVal;
						}
						if (completionTokens == null && outputTokensVal != null) {
							completionTokens = outputTokensVal;
						}
						if (totalTokens == null && totalTokensVal != null) {
							totalTokens = totalTokensVal;
						}
						lastInputTokens = tokenUsage.get("lastInputTokens");
						contextLength = tokenUsage.get("contextLength");
						contextUsageRatio = tokenUsage.get("contextUsageRatio");

						// DC-1019: Extract context breakdown (systemPrompt, agent, memory, skills, conversation, toolResults)
						Object breakdownObj = tokenUsage.get("contextBreakdown");
						if (breakdownObj instanceof Map) {
							@SuppressWarnings("unchecked")
							Map<String, Object> breakdown = (Map<String, Object>) breakdownObj;
							contextBreakdown = new java.util.HashMap<>(breakdown);
						}
						usageWarningLevel = tokenUsage.get("usageWarningLevel");
						effectiveWorkingWindow = tokenUsage.get("effectiveWorkingWindow");
					}
				}

				// 세그먼트 종료(terminal=false) — HIL 승인 대기 등. 턴·서브에이전트·
				// 취소버튼·입력 잠금을 유지하고 pending text 만 확정한다 (VS Code parity).
				if (!streamTerminal) {
					confirmPendingAiText();
					// 세그먼트 토큰은 턴 종료 전 per-message 라인을 띄우지 않는다.
					firstTextChunk = true;
					lastUpdateTime = 0;
					break;
				}

				clearSubTaskStreamState();

				// 대화 턴 한도 안내 — tokenUsage 와 독립이며 종단 stream_end 에서만 판정한다.
				applyTurnLimitNotice(chatResponse.getTurnUsage());

				// Cancel timer, clear streamId and hide cancel button
				cancelButtonTimerCancel();
				this.stateManager.clearCurrentStreamId();
				hideCancelButton();

				// 응답 완료 후 새 채팅(+) 버튼 활성화
				SwtUtils.invokeOnDisplayThread(() -> {
					this.browser.execute("setNewChatEnabled(true);");
				}, this.browser);

				// Re-enable input and finalize message
				setInputEnabled(true);
				this.isProcessingMessage = false;  // 메시지 처리 완료

				// 정상 turn 완료 — 큐잉된 다음 메시지 자동 전송 (취소로 끝난 턴은 내부에서 복원 처리)
				maybeFlushQueuedMessage();

				// Final render to ensure code blocks are properly formatted
				// DC-987: 컨텍스트 사용량 게이지는 최종 렌더 뒤에 갱신(DOM 안정화 후)
				final Object fTotalTokens = totalTokens;
				final Object fLastInputTokens = lastInputTokens;
				final Object fContextLength = contextLength;
				// DC-1019: context breakdown and warning levels
				final Map<String, Object> fContextBreakdown = contextBreakdown;
				final Object fUsageWarningLevel = usageWarningLevel;
				final Object fEffectiveWorkingWindow = effectiveWorkingWindow;
				// DC-822 E: 취소 여부를 람다 밖에서 캡처 (streamCancelled는 다음 STREAM_START에서 리셋)
				final boolean wasCancelled = this.streamCancelled;
				final String cancelledReqId = this.stateManager.getCurrentReqId();

				if (this.stateManager.getCurrentReqId() != null && this.stateManager.getCurrentAiMessage().length() > 0) {
						SwtUtils.invokeOnDisplayThread(() -> {
							String finalMessage = this.stateManager.getCurrentAiMessage().toString();

							if (USE_INCREMENTAL_RENDERING) {
								// Incremental 모드: 마지막 확정 위치 이후의 텍스트만 파싱 후 확정
								// throttle 로 누락된 마지막 청크 flush + 스트리밍 파서가 남긴 미완성 마크다운(### 헤딩 등) 마감.
								// 스트림 완료 시점이라 미완성 코드펜스가 없으므로 parseStreamingToHtml 대신 풀 parseToHtml 사용.
								// 중복 버블 방지: 새 래퍼를 만드는 updateLastParagraph 대신, 기존 블록만 in-place 갱신하는
								// finalizeLastSegment 사용(과거 도트없음/도트 두 벌 회귀 차단).
								int tailStart = Math.min(this.lastConfirmedPosition, finalMessage.length());
								String tail = finalMessage.substring(tailStart);
								if (!tail.isEmpty()) {
									String tailHtml = FlexmarkParser.getInstance().parseToHtml(tail);
									this.browser.execute("finalizeLastSegment('" + this.stateManager.getCurrentReqId() + "_ai', " + (this.currentSegmentId != null ? this.currentSegmentId.toString() : "null") + ", '" + StringEscapeUtil.escapeJavaScript(tailHtml) + "');");
								} else {
									this.browser.execute("completeParagraph('" + this.stateManager.getCurrentReqId() + "_ai');");
								}
								this.browser.execute("if (typeof window.davisOnStreamEnd === 'function') window.davisOnStreamEnd('" + this.stateManager.getCurrentReqId() + "_ai'); else onResponseComplete('" + this.stateManager.getCurrentReqId() + "_ai');");
								this.lastConfirmedPosition = finalMessage.length(); // 전체 확정
							} else {
								// Legacy 모드: 전체 최종 렌더링
								String htmlContent = FlexmarkParser.getInstance().parseToHtml(finalMessage);
								this.browser.execute("updateMessageContent('" + this.stateManager.getCurrentReqId() + "_ai', '" + StringEscapeUtil.escapeJavaScript(htmlContent) + "');");
								this.browser.execute("if (typeof window.davisOnStreamEnd === 'function') window.davisOnStreamEnd('" + this.stateManager.getCurrentReqId() + "_ai'); else onResponseComplete('" + this.stateManager.getCurrentReqId() + "_ai');");
							}

							// Per-message token usage (after final render so DOM is stable)
							if (fTotalTokens != null) {
								// DC-1019: serialize context breakdown to JSON string
								String contextBreakdownJson = "null";
								if (fContextBreakdown != null && !fContextBreakdown.isEmpty()) {
									try {
										com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
										String json = mapper.writeValueAsString(fContextBreakdown);
										contextBreakdownJson = "'" + StringEscapeUtil.escapeJavaScript(json) + "'";
									} catch (Exception e) {
										// Silently fallback to null on serialization error
									}
								}
								String warningLevelStr = fUsageWarningLevel != null ? "'" + StringEscapeUtil.escapeJavaScript(String.valueOf(fUsageWarningLevel)) + "'" : "null";

								// DC-987: 턴별 하단 토큰 요약(updateMessageTokenUsage)은 VSCode 파리티로 삭제 —
								// 입력창 툴바 도넛 게이지(updateContextUsageGauge)로 통합.
								this.browser.execute("updateContextUsageGauge(" +
									(fLastInputTokens != null ? fLastInputTokens : 0) + "," +
									(fContextLength != null ? fContextLength : 0) + "," +
									contextBreakdownJson + "," +
									warningLevelStr + "," +
									(fEffectiveWorkingWindow != null ? fEffectiveWorkingWindow : 0) + ");");
							}
							// DC-822 E: 취소 시 턴 말미 interrupted 라벨
							if (wasCancelled && cancelledReqId != null) {
								this.browser.execute("markStreamInterrupted('" + cancelledReqId + "_ai');");
							} else if (cancelledReqId != null) {
								// DC-2502: 정상 종료인데 서브에이전트 하위 작업의 종료 신호만 누락된 경우,
								// 안 끝난 카드가 "진행 중"으로 영구히 남는다(cancelRunningTools 만이 그 상태를
								// 턴 말미에 정리한다). interrupted 라벨은 붙이지 않는다 — 실제로 취소된 턴이
								// 아니므로 cancelRunningTools 만 호출해 서브에이전트 상태만 정리한다.
								this.browser.execute("cancelRunningTools('" + cancelledReqId + "_ai');");
								// DC-823: 정상 종료 턴 — 최종 렌더 뒤 턴 컨테이너 확정(헤더 step수·fold·reply 분리).
								this.browser.execute("finalizeTurn('" + cancelledReqId + "_ai');");
							}
						}, this.browser);
					} else {
						SwtUtils.invokeOnDisplayThread(() -> {
							// tool-only 등 AI 본문이 없어도 progress/툴 UI 정리
							if (this.stateManager.getCurrentReqId() != null) {
								String msgId = this.stateManager.getCurrentReqId() + "_ai";
								this.browser.execute("if (typeof window.davisOnStreamEnd === 'function') window.davisOnStreamEnd('" + msgId + "'); else onResponseComplete('" + msgId + "');");
							}
							// Per-message token usage (even when no AI message content, e.g. tool-only responses)
							if (fTotalTokens != null && this.stateManager.getCurrentReqId() != null) {
								// DC-1019: serialize context breakdown to JSON string
								String contextBreakdownJson = "null";
								if (fContextBreakdown != null && !fContextBreakdown.isEmpty()) {
									try {
										com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
										String json = mapper.writeValueAsString(fContextBreakdown);
										contextBreakdownJson = "'" + StringEscapeUtil.escapeJavaScript(json) + "'";
									} catch (Exception e) {
										// Silently fallback to null on serialization error
									}
								}
								String warningLevelStr = fUsageWarningLevel != null ? "'" + StringEscapeUtil.escapeJavaScript(String.valueOf(fUsageWarningLevel)) + "'" : "null";

								// DC-987: 턴별 하단 토큰 요약(updateMessageTokenUsage)은 VSCode 파리티로 삭제 —
								// 입력창 툴바 도넛 게이지(updateContextUsageGauge)로 통합.
								this.browser.execute("updateContextUsageGauge(" +
									(fLastInputTokens != null ? fLastInputTokens : 0) + "," +
									(fContextLength != null ? fContextLength : 0) + "," +
									contextBreakdownJson + "," +
									warningLevelStr + "," +
									(fEffectiveWorkingWindow != null ? fEffectiveWorkingWindow : 0) + ");");
							}
							// DC-822 E: 취소 시 턴 말미 interrupted 라벨 (tool-only 경로)
							if (wasCancelled && cancelledReqId != null) {
								this.browser.execute("markStreamInterrupted('" + cancelledReqId + "_ai');");
							} else if (cancelledReqId != null) {
								// DC-2502: 정상 종료(tool-only 경로)에서도 서브에이전트 종료 신호 누락으로
								// 안 끝난 카드가 남을 수 있어 정리한다 — interrupted 라벨은 붙이지 않는다.
								this.browser.execute("cancelRunningTools('" + cancelledReqId + "_ai');");
								// DC-823: 정상 종료 턴 (tool-only 등 본문 없는 경로) — 턴 컨테이너 확정.
								this.browser.execute("finalizeTurn('" + cancelledReqId + "_ai');");
							}
							this.browser.execute("debouncedScroll();");
						}, this.browser);
					}

				// Reset update time tracking
				lastUpdateTime = 0;

				// External plugin response (spec §3.2, §6.1) — bridge에 매핑이 없으면 silent skip.
				// stateManager.clearCurrentStreamId() 가 위에서 호출됐어도 currentReqId 는 다음
				// 요청 전까지 유지된다.
				// DC-856: terminal=false(HIL 승인 대기 세그먼트 종료)면 외부 결과/Phase.DONE 발행을
				// 보류한다. 조기 completeRequest로 외부 요청이 teardown되는 것을 막는다. 승인 후
				// resume의 최종 stream_end(terminal=true)에서 정상 발행된다.
				if (streamTerminal && this.stateManager.getCurrentReqId() != null) {
					String finalContent = this.stateManager.getCurrentAiMessage().toString();
					com.skax.davis.ui.chat.bridge.ExternalChatBridge.getInstance()
						.notifyStreamEnd(this.stateManager.getCurrentReqId(), finalContent);
				}

				break;
			}

			case ChatResponse.Type.ERROR: {
				// bypass 전환 거부는 일반 오류와 다루는 방식이 다르다 — 선택지를 감추고 이전 모드로
				// 되돌린다. 문구가 아니라 Runtime 이 함께 싣는 reason 으로 가른다(문구는 바뀐다).
				if (BYPASS_NOT_ALLOWED_REASON.equals(chatResponse.getBypassRejectReason())) {
					handlePermissionModeRejected(BYPASS_NOT_ALLOWED_REASON, chatResponse.getMessage());
					break;
				}
				// 경로 B 요청에 대한 에러면 추적을 푼다. 이게 없으면 tool_result 만 기다리다가
				// 30초 상한까지 키가 잠긴 채로 남고, 그 사이 같은 명령을 재실행할 수 없다.
				RunAndSendTracker.Completion failedRunAndSend = completeRunAndSend(chatResponse.getReplyTo());
				if (failedRunAndSend != null) {
					logger.warn("[RunAndSend] tool_invoke 에러 응답 — 추적 해제: command={}, message={}",
						failedRunAndSend.getCommand(), chatResponse.getMessage());
				}

				// Extract error information
				String errorCode = chatResponse.getErrorCode();
				// 이미 끝난 확인 요청(INTERRUPT_NOT_PENDING)은 실패한 턴이 아니다. 그 요청의 카드가
				// 남아 있으면 닫고, 같은 대화에 진행 중인 스트림도 남은 확인 창도 없을 때만 턴을
				// 끝낸다 — 병렬 확인 중 하나만 만료됐으면 남은 창에 답해 턴이 이어진다.
				// 시간 초과 직후 답했으면 오류가 안내·재개 스트림보다 먼저 온다 — Runtime 이 그 요청의
				// 만료를 먼저 알렸으면(interrupt_expired) 재개 스트림이 이어지므로 턴을 유지한다.
				String notPendingId = ExpiredInterruptPolicy.notPendingInterruptId(errorCode, chatResponse.getData());
				boolean expiredByRuntime = notPendingId != null && runtimeExpiredInterruptIds.remove(notPendingId);
				if (notPendingId != null) {
					dismissExpiredInterrupts(java.util.Collections.singletonList(notPendingId), "");
				}
				final boolean errorEndsTurn = ExpiredInterruptPolicy.errorEndsTurn(errorCode,
					!activeStreamIds.isEmpty(),
					this.websocketManager != null && this.websocketManager.hasActiveInterrupts(),
					expiredByRuntime);

				if (errorEndsTurn) {
					// DC-714: 에러 발생 시 idle 모드로 복귀
					SwtUtils.invokeOnDisplayThread(() -> {
						this.browser.execute("window.davisSetMode('idle');");
					}, this.browser);

					// Re-enable input and finalize message
					setInputEnabled(true);
					this.isProcessingMessage = false;  // 메시지 처리 완료

					// 에러로 끝난 턴 — 큐잉 메시지는 자동 전송하지 않고 입력창으로 복원 (오발사 방지)
					restoreQueuedMessagesToInput();
				}
				String errorMessage = chatResponse.getMessage() != null ? chatResponse.getMessage() : "오류가 발생했습니다";
				String additionalErrorMessage = chatResponse.getAdditionalErrorMessage();

				// 사용자 친화적 에러 메시지 (error-messages.json)
				String friendlyTitle = getUserFriendlyErrorTitle(errorCode);
				String friendlyMessage = getUserFriendlyErrorMessage(errorCode);
				NotifyMessage.Type notifyType = getErrorSeverity(errorCode);

				// 기술 상세를 상세 보기에 표시
				StringBuilder technicalDetails = new StringBuilder();
				if (errorCode != null && !errorCode.isEmpty()) {
					technicalDetails.append("에러 코드: ").append(errorCode);
				}
				if (errorMessage != null && !errorMessage.isEmpty()) {
					if (technicalDetails.length() > 0) technicalDetails.append("\n");
					technicalDetails.append("원본 메시지: ").append(errorMessage);
				}
				if (additionalErrorMessage != null && !additionalErrorMessage.trim().isEmpty()) {
					technicalDetails.append("\n").append(additionalErrorMessage);
				}

				String detailsStr = technicalDetails.toString();
				// 오류 출처·재시도 가능 여부·미완료 응답 여부를 카드에 싣는다 — 웹뷰가 AI 모델 서버
				// 오류를 DAVIS 오류와 다른 카드로 그리고, 일시 오류에만 재시도 버튼을 둔다.
				// 스트리밍 도중 끊긴 경우(이미 흘러나온 본문이 있음)는 본문을 지우지 않고
				// "응답이 완전히 생성되지 못했습니다" 로 안내한다.
				String errorSource = ErrorMessageResolver.getSource(errorCode);
				boolean errorRetryable = ErrorMessageResolver.isRetryable(errorCode);
				// 턴을 유지하는 안내(이미 끝난 확인 요청)에는 부분 응답 문구를 붙이지 않는다.
				boolean partialResponse = errorEndsTurn && this.stateManager.getCurrentAiMessage() != null
					&& !this.stateManager.getCurrentAiMessage().toString().trim().isEmpty();
				NotifyMessage.Builder notifyBuilder = NotifyMessage.builder()
					.type(notifyType)
					.title(friendlyTitle)
					.message(friendlyMessage)
					.source(errorSource)
					.retryable(errorRetryable)
					.partialResponse(partialResponse);
				if (errorRetryable) {
					notifyBuilder.addAction("재시도", "retry_last_request");
				}
				notifyBuilder.addAction("상세 보기", "toggle_details");
				// DC-1046: personal_llm_forced 위반 시 설정 화면으로 바로 이동하는 액션 추가
				if ("PERSONAL_LLM_REQUIRED".equals(errorCode)) {
					notifyBuilder.addAction("설정하러 가기", "open_personal_llm_settings");
				}
				if (errorCode != null && !errorCode.isEmpty()) {
					notifyBuilder.errorCode(errorCode);
				}
				if (errorMessage != null && !errorMessage.isEmpty()) {
					notifyBuilder.rawMessage(errorMessage);
				}
				if (additionalErrorMessage != null && !additionalErrorMessage.trim().isEmpty()) {
					notifyBuilder.additionalErrorMessage(additionalErrorMessage);
				}

				NotifyMessage notifyMessage = notifyBuilder.build();

				SwtUtils.invokeOnDisplayThread(() -> {
					String notifyJson = notifyMessage.toJson();
					String escapedNotifyJson = StringEscapeUtil.escapeJavaScript(notifyJson);
					String escapedDetails = StringEscapeUtil.escapeJavaScript(detailsStr);
					this.browser.execute("appendNotifyMessageWithDetails('" + escapedNotifyJson + "', '" + escapedDetails + "');");
				}, this.browser);

				// auth error
				if("UNAUTHORIZED".equals(errorCode)) {
					showAuthFailureAndDisconnect(errorMessage);
				}

				// External plugin response (spec §3.2, §6.1) — error
				if (errorEndsTurn && this.stateManager.getCurrentReqId() != null) {
					String partial = this.stateManager.getCurrentAiMessage().toString();
					com.skax.davis.ui.chat.bridge.ExternalChatBridge.getInstance()
						.notifyError(this.stateManager.getCurrentReqId(), errorMessage, partial);
				}

				// Reset update time tracking
				lastUpdateTime = 0;
				break;
			}

			case ChatResponse.Type.TOOL_CALL:
				if (shouldDropStreamChunk(chatResponse)) {
					// 렌더는 건너뛰되 경로 B 추적은 반드시 푼다. 취소(streamCancelled)는 다음
					// STREAM_START 까지 유지되는데 Run & Send to AI 는 STREAM_START 를 만들지 않는다 —
					// 여기서 안 풀면 늦게 온 tool_result 가 통째로 버려지고 그 명령은 세션 내내
					// 재실행이 막힌다(30초 상한도 이미 취소돼 아무도 안 풀어준다).
					if ("end".equalsIgnoreCase(chatResponse.getStatus())) {
						RunAndSendTracker.Completion dropped = completeRunAndSend(chatResponse.getToolCallId());
						if (dropped != null) {
							logger.debug("[RunAndSend] 취소된 턴의 tool_result 드롭 — 추적만 해제: {}",
								dropped.getCommand());
						}
					}
					break;
				}
				// 서브 lane 분기보다 앞 — 서브에이전트가 수정한 파일도 같은 규칙으로 반영한다.
				trackAndRefreshEditedFile(chatResponse);
				// DC-836: 서브 lane — 타임라인 + TazArea (VS Code 이중 기록)
				if (StreamLaneUtil.isSubStreamLane(chatResponse)) {
					handleSubTaskToolCall(chatResponse);
					break;
				}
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
					targetReplyTo = this.stateManager.getCurrentReqId();
					logger.debug("📍 Using fallback targetReplyTo: {}", targetReplyTo);
				}

				if ("start".equalsIgnoreCase(status)) {
					// DC-714: TOOL_CALL 시작 시 tool-use 모드 + hint 설정
					String hint = StringEscapeUtil.escapeJavaScript(chatResponse.getMessage());
					if (hint == null || hint.isEmpty()) {
						hint = toolName + " 실행 중";
					}
					final String finalHint = hint;
					SwtUtils.invokeOnDisplayThread(() -> {
						this.browser.execute("window.davisSetMode('tool-use'); window.davisSetHint('" + finalHint + "');");
					}, this.browser);

					// Use the generated or existing toolCallId
					String displayToolId = toolCallId;

					// Add tool start as inline element in the target message
					final String finalTargetReplyTo = targetReplyTo;
					final String finalToolCallId = toolCallId;
					final String finalToolName = toolName;
					final String finalQuery = query;

					if (USE_INCREMENTAL_RENDERING) {
						// Incremental 모드: 현재 위치 확정 후 컨테이너 즉시 생성
						// DC-1804: 커서를 전진시키기 전에 미렌더 꼬리를 먼저 확정해야 한다.
						confirmPendingStreamTail(finalTargetReplyTo);
						this.lastConfirmedPosition = this.stateManager.getCurrentAiMessage().length();

						SwtUtils.invokeOnDisplayThread(() -> {
							// Complete current paragraph before adding tool
							this.browser.execute("completeParagraph('" + finalTargetReplyTo + "_ai');");

							String script = String.format(
								"appendToolStartIncremental('%s', '%s', '%s', '%s');",
								finalTargetReplyTo + "_ai",
								StringEscapeUtil.escapeJavaScript(finalToolCallId),
								StringEscapeUtil.escapeJavaScript(finalToolName),
								StringEscapeUtil.escapeJavaScript(finalQuery)
							);
							logger.debug("🔧 Executing tool incremental script: {}", script);
							this.browser.execute(script);
						}, this.browser);
					} else {
						// Legacy 모드: 마커 삽입
						// Insert placeholder marker in current message for tool position
						// This will be converted to HTML comment after markdown parsing
						// Add newlines to ensure marker is on its own line for proper markdown parsing
						String marker = "\n\nXMARKERXTOOL:" + toolCallId + "XENDX\n\n";
						if (this.stateManager.getCurrentAiMessage() != null) {
							this.stateManager.getCurrentAiMessage().append(marker);
							logger.debug("📌 Inserted tool placeholder: {}", marker);
						}

						SwtUtils.invokeOnDisplayThread(() -> {
							String toolStartScript = String.format(
								"addInlineToolStart('%s', '%s', '%s', '%s');",
								finalTargetReplyTo + "_ai",
								StringEscapeUtil.escapeJavaScript(finalToolCallId),
								StringEscapeUtil.escapeJavaScript(finalToolName),
								StringEscapeUtil.escapeJavaScript(finalQuery)
							);
							logger.debug("🔧 Executing tool start script: {}", toolStartScript);
							this.browser.execute(toolStartScript);
						}, this.browser);
					}

					// Store the tool call ID for later updates, including replyTo context
					String trackingKey = (replyTo != null ? replyTo + ":" : "") + toolCallId;
					toolMessageIds.put(trackingKey, displayToolId + ":" + targetReplyTo);

					// 입력바 위 thinking indicator는 채팅 버블 내 tool display와 중복되므로 생략.

				} else if ("end".equalsIgnoreCase(status)) {
					// 추적 중이던 경로 B 요청이면 부속 정보(부모 턴·명령)가 함께 돌아온다.
					RunAndSendTracker.Completion runAndSendDone = completeRunAndSend(toolCallId);
					boolean wasRunAndSend = runAndSendDone != null;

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

					if (wasRunAndSend) {
						String parentReqId = runAndSendDone.getContext();
						if (parentReqId == null || parentReqId.isEmpty()) {
							parentReqId = targetReplyTo;
						}
						String runCmd = runAndSendDone.getCommand();

						final String finalParentReqId = parentReqId != null ? parentReqId : targetReplyTo;
						final String finalTcId = toolCallId;
						final String finalCmd = runCmd;
						final String finalResult = resultString;
						final boolean finalSuccess = isSuccess;

						SwtUtils.invokeOnDisplayThread(() -> {
							// Retroactively create tool start element, then fill result
							browser.execute(String.format(
								"appendToolStartIncremental('%s', '%s', 'run_command', '%s');",
								StringEscapeUtil.escapeJavaScript(finalParentReqId + "_ai"),
								StringEscapeUtil.escapeJavaScript(finalTcId),
								StringEscapeUtil.escapeJavaScript(finalCmd)
							));
							executeToolEndInBrowser(finalParentReqId, finalTcId, finalResult, finalSuccess);
						}, this.browser);

						logger.debug("ℹ️ Run & Send to AI tool bubble displayed: toolCallId={}, parentReqId={}", toolCallId, finalParentReqId);
					} else {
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

							final String finalStoredReplyTo = storedReplyTO;
							final String finalDisplayToolId = displayToolId;
							SwtUtils.invokeOnDisplayThread(() -> {
								executeToolEndInBrowser(finalStoredReplyTo, finalDisplayToolId, finalResult, finalSuccess);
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
									final String finalStoredReplyTo = storedReplyTo;
									final String finalDisplayToolId = displayToolId;

									SwtUtils.invokeOnDisplayThread(() -> {
										executeToolEndInBrowser(finalStoredReplyTo, finalDisplayToolId, finalResult, finalSuccess);
									}, this.browser);

									// Remove from tracking map
									toolMessageIds.remove(entry.getKey());
									found = true;
									break;
								}
							}

							if (!found && targetReplyTo != null) {
								final String finalResult = resultString;
								final boolean finalSuccess = isSuccess;
								final String orphanReplyTo = targetReplyTo;
								final String orphanToolId = toolCallId;
								SwtUtils.invokeOnDisplayThread(() -> {
									executeToolEndInBrowser(orphanReplyTo, orphanToolId, finalResult, finalSuccess);
								}, this.browser);
							}
						}
					}
				} // end of "end" status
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

				// DC-714: AGENT_TASK_START 시 tool-use 모드 + hint 설정
				String taskHint = StringEscapeUtil.escapeJavaScript(agentName + " 실행 중");
				SwtUtils.invokeOnDisplayThread(() -> {
					this.browser.execute("window.davisSetMode('tool-use'); window.davisSetHint('" + taskHint + "');");
				}, this.browser);

				if (taskId == null || taskId.isEmpty()) {
					logger.warn("⚠️ Received agent_task_start with empty taskId, generating UUID");
					taskId = UUID.randomUUID().toString();
				}
				registerSubTask(taskId);

				// Determine target message
				String taskTargetReplyTo = taskReplyTo != null ? taskReplyTo : this.stateManager.getCurrentReqId();

				// Convert taskParams to JSON string
				String taskParamsJson = taskParams != null ? JsonUtil.toJsonString(taskParams) : null;

				// Add agent task start as inline element only when taskDescription is present (CHAT_DEBUG=true, VSCode parity)
				final String finalTaskTargetReplyTo = taskTargetReplyTo;
				final String finalTaskId = taskId;
				final String finalAgentName = agentName;
				final String finalTaskStartMessage = taskStartMessage;
				final String finalTaskDescription = taskDescription;
				final String finalTaskParamsJson = taskParamsJson;

				// DC-836: 본문 스트림 순서에 인라인 접힘 블록 (taz-area 하단 집계와 분리)
				if (USE_INCREMENTAL_RENDERING) {
					// DC-1804: 커서를 전진시키기 전에 미렌더 꼬리를 먼저 확정해야 한다.
					confirmPendingStreamTail(finalTaskTargetReplyTo);
					this.lastConfirmedPosition = this.stateManager.getCurrentAiMessage().length();
					SwtUtils.invokeOnDisplayThread(() -> {
						String script = String.format(
							"appendAgentTaskIncremental('%s', '%s', '%s', '%s', '%s', %s);",
							finalTaskTargetReplyTo + "_ai",
							StringEscapeUtil.escapeJavaScript(finalTaskId),
							StringEscapeUtil.escapeJavaScript(finalAgentName),
							StringEscapeUtil.escapeJavaScript(finalTaskStartMessage),
							StringEscapeUtil.escapeJavaScript(
								finalTaskDescription != null ? finalTaskDescription : ""),
							finalTaskParamsJson != null
								? "'" + StringEscapeUtil.escapeJavaScript(finalTaskParamsJson) + "'"
								: "null"
						);
						logger.debug("🤖 Executing agent task inline stream script: {}", script);
						this.browser.execute(script);
					}, this.browser);
				} else if (taskDescription != null && !taskDescription.isEmpty()) {
					String taskMarker = "\n\nXMARKERXAGENT_TASK:" + taskId + "XENDX\n\n";
					if (this.stateManager.getCurrentAiMessage() != null) {
						this.stateManager.getCurrentAiMessage().append(taskMarker);
					}
					SwtUtils.invokeOnDisplayThread(() -> {
						this.browser.execute(String.format(
							"addInlineAgentTask('%s', '%s', '%s', '%s', '%s', %s);",
							finalTaskTargetReplyTo + "_ai",
							StringEscapeUtil.escapeJavaScript(finalTaskId),
							StringEscapeUtil.escapeJavaScript(finalAgentName),
							StringEscapeUtil.escapeJavaScript(finalTaskStartMessage),
							StringEscapeUtil.escapeJavaScript(finalTaskDescription),
							finalTaskParamsJson != null
								? "'" + StringEscapeUtil.escapeJavaScript(finalTaskParamsJson) + "'"
								: "null"
						));
					}, this.browser);
				}

				break;

			case ChatResponse.Type.AGENT_TASK_END:
				// DC-714: AGENT_TASK_END 시 응답 모드로 복귀
				SwtUtils.invokeOnDisplayThread(() -> {
					this.browser.execute("window.davisSetMode('responding');");
				}, this.browser);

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
				unregisterSubTask(taskIdEnd);

				// Determine target message
				String taskEndTargetReplyTo = taskReplyToEnd != null ? taskReplyToEnd : this.stateManager.getCurrentReqId();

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
				SwtUtils.invokeOnDisplayThread(() -> {
					String taskEndScript;
					if (USE_INCREMENTAL_RENDERING) {
						taskEndScript = String.format(
							"updateAgentTaskIncremental('%s', '%s', '%s', '%s', %s, %b, %s, %s);",
							finalTaskEndTargetReplyTo + "_ai",
							StringEscapeUtil.escapeJavaScript(finalTaskIdEnd),
							StringEscapeUtil.escapeJavaScript(finalAgentNameEnd),
							StringEscapeUtil.escapeJavaScript(finalTaskEndMessage),
							finalTaskResultJson != null
								? "'" + StringEscapeUtil.escapeJavaScript(finalTaskResultJson) + "'"
								: "null",
							finalTaskSuccess,
							finalTaskError != null
								? "'" + StringEscapeUtil.escapeJavaScript(finalTaskError) + "'"
								: "null",
							finalDuration != null ? finalDuration.toString() : "null"
						);
					} else {
						taskEndScript = String.format(
							"updateInlineAgentTask('%s', '%s', '%s', '%s', %s, %b, %s, %s);",
							finalTaskEndTargetReplyTo + "_ai",
							StringEscapeUtil.escapeJavaScript(finalTaskIdEnd),
							StringEscapeUtil.escapeJavaScript(finalAgentNameEnd),
							StringEscapeUtil.escapeJavaScript(finalTaskEndMessage),
							finalTaskResultJson != null
								? "'" + StringEscapeUtil.escapeJavaScript(finalTaskResultJson) + "'"
								: "null",
							finalTaskSuccess,
							finalTaskError != null
								? "'" + StringEscapeUtil.escapeJavaScript(finalTaskError) + "'"
								: "null",
							finalDuration != null ? finalDuration.toString() : "null"
						);
					}
					logger.debug("✅ Executing agent task end script: {}", taskEndScript);
					this.browser.execute(taskEndScript);
				}, this.browser);
				break;

			case ChatResponse.Type.WORKSPACE_STATE:
			// 이 프로젝트에서 bypass 를 쓸 수 있는지는 workspace_sync 응답이 알린다.
			// 값을 싣지 않는(옛) Runtime 은 null 이라 선택지를 바꾸지 않는다.
			Boolean bypassAllowed = chatResponse.getBypassAllowed();
			if (bypassAllowed != null) {
				handleBypassAllowedChanged(bypassAllowed.booleanValue());
			}
			// 생각 강도 공식 값 통지는 workspace_state · workspace_sync 두 갈래로 온다 — 둘 다 반영한다.
			handleReasoningEffortNotification(chatResponse);
			String workspaceState = chatResponse.getState();				logger.debug("🔍 workspace sync state : {}", workspaceState);

				// 재인증 뒤 workspace 준비 완료 — 인증으로 거부됐던 요청을 한 번 다시 보낸다
				if ("ready".equals(workspaceState)) {
					resendHeldAuthRejectedRequest();
				}

				// chat_id는 isUseServerSession 여부와 무관하게 항상 서버에서 발급받아야 함.
				// 미발급 시 런타임이 턴마다 새 chat_id를 생성하여 대화 컨텍스트가 초기화된다.
				if(!this.isChatSessionReady && !this.isChatSessionRequestPending
						&& "ready".equals(workspaceState)) {
					this.isChatSessionRequestPending = true;
					this.chatSessionRequestStartTimeMs = System.currentTimeMillis();
					this.chatSessionRetryCount = 0;  // 새 요청 사이클 시작 — 재시도 카운터 리셋
					sendChatHistoryAdd();
					// DC-1206: 5초 타이머 등록 (응답 유실 시 자동 복구)
					registerChatSessionRequestTimeout();
				}
				break;

			case ChatResponse.Type.WORKSPACE_SYNC:
				// sync 응답 — ready·세션 요청 같은 워크플로 처리는 workspace_state 전용이므로
				// 여기서는 생각 강도 통지만 반영한다(공식 값 목록·기본값 갱신).
				handleReasoningEffortNotification(chatResponse);
				break;

			case ChatResponse.Type.CHAT_HISTORY_LIST:
				Map<String, Object> data = chatResponse.getData();
				logger.debug("🔍 list chat session : {}", data);
				logger.debug("🔍 Current chatSessionId for filtering: {}", this.chatSessionId);

				// Send chat history list to JavaScript
				if (data != null) {
					try {
						// Extract sessions array from data (check multiple possible keys)
						Object sessionsData = data.containsKey("chats") ? data.get("chats") :
						                      data.containsKey("sessions") ? data.get("sessions") :
						                      data.containsKey("histories") ? data.get("histories") : data;

						logger.debug("🔍 Sessions data type: {}, content: {}",
							sessionsData != null ? sessionsData.getClass().getName() : "null", sessionsData);

						// Filter out current session from the list
						Object filteredSessionsData = filterCurrentSession(sessionsData, this.chatSessionId);

						logger.debug("🔍 Filtered sessions count - Before: {}, After: {}",
							sessionsData instanceof java.util.List ? ((java.util.List<?>) sessionsData).size() : "unknown",
							filteredSessionsData instanceof java.util.List ? ((java.util.List<?>) filteredSessionsData).size() : "unknown");

						// Convert to JSON string
						String historyListJson = JsonUtil.toJsonString(filteredSessionsData);

						if (historyListJson != null) {
							// Escape JSON string for JavaScript string literal
							// JavaScript will receive it as a string and JSON.parse() it
							String jsCall = String.format(
								"loadChatHistoryReturn('%s');",
								StringEscapeUtil.escapeJavaScript(historyListJson)
							);

							SwtUtils.invokeOnDisplayThread(() -> {
								if (this.browser != null && !this.browser.isDisposed()) {
									this.browser.execute(jsCall);
									logger.debug("Chat history list sent to JavaScript: {} items",
										filteredSessionsData instanceof java.util.List ? ((java.util.List<?>) filteredSessionsData).size() : "unknown");
								}
							}, this.browser);
						} else {
							logger.warn("Failed to convert chat history data to JSON");
						}
					} catch (Exception e) {
						logger.error("Failed to send chat history list to JavaScript", e);
					}
				} else {
					logger.warn("Chat history data is null");
				}

				break;
		
			case ChatResponse.Type.CHAT_HISTORY_ADD:
				if (!chatSessionGuard.acceptsCreation(chatResponse.getReplyTo())) break;
				String chatId = chatResponse.getChatId();
				// 응답이 도착했으므로 pending·재시도·타이머를 일괄 정리 (유령 재요청 방지)
				resetChatSessionRequestState();
				if (chatId == null || chatId.trim().isEmpty()) {
					logger.error("chat_history_add response did not contain a valid chatId; data={}",
						chatResponse.getData());
					applyChatSessionId("");
					this.websocketManager.setChatSessionId("");
					this.isChatSessionReady = false;
					setInputEnabled(false);
					break;
				}
			chatId = chatId.trim();
			// 이 새 대화가 처음 받는 chatId — 확정 전 고른 선택(임시 키)은 여기에서만 이관한다.
			if (this.websocketManager != null) {
				this.websocketManager.getReasoningEffortState().adoptPendingForChat(chatId);
			}
			applyChatSessionId(chatId);
			this.websocketManager.setChatSessionId(chatSessionId);
			this.isChatSessionReady = true;				// 대화 확정 — 루프 패널의 "현재 대화" 필터 기준이 바뀌었으므로 재push
				pushLoopStateToBrowser();

				// RUNNING(health=healthy) 상태일 때만 입력 활성화
				if (runtimeStatusPoller != null && runtimeStatusPoller.currentStatus == RuntimeStatus.RUNNING) {
					setInputEnabled(true);
				}
				logger.debug("🔍 new chat session started (chat_history_add) : {}", chatId);

				// 이전 diff 세션 정리 (pending hunk 원본 복원 + 시각화 제거) — UI 스레드에서 실행
				if (diffController != null) {
					Display.getDefault().syncExec(new Runnable() {
						@Override
						public void run() {
							diffController.discardPendingDiffs();
						}
					});
				}

				// Reset subtitle to "새 채팅" when new chat session starts
				SwtUtils.invokeOnDisplayThread(() -> {
					if (this.browser != null && !this.browser.isDisposed()) {
						this.browser.execute("var subtitleElement = document.getElementById('subtitle'); if (subtitleElement) { subtitleElement.textContent = '새 채팅'; }");
						logger.debug("Subtitle reset to '새 채팅' for new chat session");
					}
				}, this.browser);

				//sendChatHistoryList();
				break;

			case ChatResponse.Type.CHAT_HISTORY_TITLE:
				String titleChatId = chatResponse.getChatId();
				String newTitle = chatResponse.getMessage();
				logger.debug("chat_history_title: chatId={}, title={}", titleChatId, newTitle);

				if (titleChatId != null && newTitle != null && !newTitle.isEmpty()) {
					final String finalTitleChatId = titleChatId;
					final String finalNewTitle = newTitle;

					SwtUtils.invokeOnDisplayThread(() -> {
						if (this.browser != null && !this.browser.isDisposed()) {
							
							// 채팅 창의 subtitle 변경
							if (finalTitleChatId.equals(this.chatSessionId)) {
								String esc = StringEscapeUtil.escapeJavaScript(finalNewTitle);
								this.browser.execute("var subtitleElement = document.getElementById('subtitle'); if (subtitleElement) { subtitleElement.textContent = '" + esc + "'; }");
								logger.debug("Subtitle reset to '{}' for new chat session", finalNewTitle);
							}
						}
					}, this.browser);
				}
				
				break;

			case ChatResponse.Type.CHAT_HISTORY_REMOVE:
				String chatRemoveId = chatResponse.getChatId();
				String chatRemoveState = chatResponse.getState();
				logger.debug("🔍 remove chat session: {} - {}", chatRemoveId, chatRemoveState);
				if("ready".equals(chatRemoveState)) {
					// TODO : remove popup chat list...  --> call할때 지우고 시작함.
				}
				break;

			case ChatResponse.Type.CHAT_HISTORY_LOAD_COMPLETE:
				handleHistoryLoadComplete(chatResponse);
				break;

			case ChatResponse.Type.AUTH_STATE:
				handleAuthState(chatResponse);
				break;

			case ChatResponse.Type.AUTH_REQUEST:
				handleAuthRequest(chatResponse);
				break;

			case ChatResponse.Type.USER_QUESTION:
				handleUserQuestion(chatResponse);
				break;

			case ChatResponse.Type.TOOL_APPROVAL_REQUEST:
				handleToolApprovalRequest(chatResponse);
				break;

			case ChatResponse.Type.PLAN_APPROVAL:
				handlePlanApproval(chatResponse);
				break;

			case ChatResponse.Type.INTERRUPT_EXPIRED:
				handleInterruptExpired(chatResponse);
				break;

			case ChatResponse.Type.PERMISSION_MODE_CHANGED:
				handlePermissionModeChanged(chatResponse);
				break;

			case ChatResponse.Type.CONFIG_RELOAD:
				handleConfigReload(chatResponse);
				break;

			case ChatResponse.Type.CONFIG_STATUS:
				handleConfigStatus(chatResponse);
				break;

		}
	}

	/** DC-1929: 설정 새로고침 결과 — message 문구를 헤더 알림으로 전달한다. */
	private void handleConfigReload(ChatResponse chatResponse) {
		Map<String, Object> data = chatResponse.getData();
		String message = data != null && data.get("message") != null
			? String.valueOf(data.get("message")) : chatResponse.getMessage();
		if (message == null) return;
		String escaped = StringEscapeUtil.escapeJavaScript(message);
		SwtUtils.invokeOnDisplayThread(() -> {
			if (browser != null && !browser.isDisposed()) {
				browser.execute("if (typeof window.davisOnConfigReloadResult === 'function') { window.davisOnConfigReloadResult('" + escaped + "'); }");
			}
		}, browser);
	}

	/** DC-1929: 반영 시점 조회 결과 — items 배열을 JSON으로 직렬화해 호버 툴팁에 전달한다. */
	private void handleConfigStatus(ChatResponse chatResponse) {
		Map<String, Object> data = chatResponse.getData();
		if (data == null) {
			logger.warn("config_status response has no data payload");
			return;
		}
		String json = JsonUtil.toJsonString(data);
		if (json == null) {
			logger.warn("Failed to convert config_status data to JSON");
			return;
		}
		String escaped = StringEscapeUtil.escapeJavaScript(json);
		SwtUtils.invokeOnDisplayThread(() -> {
			if (browser != null && !browser.isDisposed()) {
				browser.execute("if (typeof window.davisOnConfigStatus === 'function') { window.davisOnConfigStatus('" + escaped + "'); }");
			}
		}, browser);
	}

	private void handlePermissionModeChanged(ChatResponse chatResponse) {
		String mode = chatResponse.getMessage();
		if (mode == null) return;
		logger.info("Permission mode changed by runtime: {}", mode);
		String escapedMode = StringEscapeUtil.escapeJavaScript(mode);
		SwtUtils.invokeOnDisplayThread(() -> {
			if (browser != null && !browser.isDisposed()) {
				browser.execute("if (typeof window.davisOnPermissionModeChanged === 'function') { window.davisOnPermissionModeChanged('" + escapedMode + "'); }");
			}
		}, browser);
	}

	/**
	 * 이 프로젝트에서 bypass 모드를 쓸 수 있는지 웹뷰에 알린다 — 선택지 노출을 정한다.
	 *
	 * <p>관리자 설정이라 세션 도중에도 바뀔 수 있다. 꺼지면 Runtime 도 그 호출부터 기본 모드로
	 * 판정하고 permission_mode_changed 를 보내지만, 화면은 그보다 먼저 되돌린다.
	 */
	private void handleBypassAllowedChanged(boolean allowed) {
		// 웹뷰가 준비되기 전에 오면 JS 함수가 아직 없어 그대로 사라진다 — 마지막 값을 들고
		// 있다가 준비된 뒤 다시 보낸다(`pushBypassAllowedToBrowser`).
		this.lastBypassAllowed = Boolean.valueOf(allowed);
		pushBypassAllowedToBrowser();
	}

	/**
	 * 이 프로젝트에서 bypass 를 쓸 수 있는지(관리자 권한) — Runtime 이 알려 준 게이트.
	 * 아직 듣지 못하면 허용하지 않는다(fail-closed).
	 */
	public boolean isBypassAllowed() {
		Boolean allowed = this.lastBypassAllowed;
		return allowed != null && allowed.booleanValue();
	}

	/** 보관한 허용 값을 웹뷰에 보낸다. 값을 받은 적이 없으면 아무것도 하지 않는다. */
	private void pushBypassAllowedToBrowser() {
		Boolean allowed = this.lastBypassAllowed;
		if (allowed == null) {
			return;
		}
		SwtUtils.invokeOnDisplayThread(() -> {
			if (browser != null && !browser.isDisposed()) {
				browser.execute("if (typeof window.davisOnBypassAllowedChanged === 'function') { window.davisOnBypassAllowedChanged("
					+ (allowed.booleanValue() ? "true" : "false") + "); }");
			}
		}, browser);
	}

	/** 마지막으로 웹뷰에 push 한 생각 강도 상태(중복 제거 키) — 값이 바뀐 통지만 보낸다. */
	private volatile String lastPushedReasoningEffortJson = null;

	/**
	 * 생각 강도 상태(공식 값 목록, 기본값, 현재 대화의 선택)를 웹뷰에 push 한다.
	 *
	 * <p>클라이언트는 상태를 가졌지 않다 — 목록과 대화별 기억은 전부 Java 에 있고,
	 * 웹뷰는 push 된 값만 렌더한다. 기본값(default)은 표시용 정보일 뿐 선택으로
	 * 저장되지 않고 요청에도 싣지 않는다 — 고르지 않은 대화는 필드 자체가 없어야
	 * 요청이 지금과 동일하기 때문이다.
	 */
	private void pushReasoningEffortStateToBrowser() {
		if (this.websocketManager == null) {
			return;
		}
		com.skax.davis.ui.chat.service.ReasoningEffortState state = this.websocketManager.getReasoningEffortState();
		String json = JsonUtil.toJsonString(state.statePayload(this.chatSessionId));
		if (json == null) {
			return;
		}
		if (json.equals(this.lastPushedReasoningEffortJson)) {
			return;
		}
		this.lastPushedReasoningEffortJson = json;
		final String script = "if (typeof window.davisOnReasoningEffortState === 'function') { window.davisOnReasoningEffortState('"
				+ StringEscapeUtil.escapeJavaScript(json) + "'); }";
		SwtUtils.invokeOnDisplayThread(() -> {
			if (browser != null && !browser.isDisposed()) {
				browser.execute(script);
			}
		}, browser);
	}

	/**
	 * 런타임의 생각 강도 통지(workspace_state · workspace_sync 응답)를 상태에 반영한다.
	 *
	 * <p>{@code null} = 필드가 없는(옛) 런타임이라 상태에 손을 대지 않는다. 빈 목록 =
	 * 구분 단계 없음 — 기억을 지우고 UI 를 숨긴다. 새 목록에 없는 기억값도 여기서 지워진다
	 * (기본값으로 덮어쓰지 않는다). 값이 실제로 바뀌지 않으면 push 는 나가지 않는다.
	 */
	private void handleReasoningEffortNotification(ChatResponse chatResponse) {
		if (this.websocketManager == null) {
			return;
		}
		com.skax.davis.ui.chat.service.ReasoningEffortState state = this.websocketManager.getReasoningEffortState();
		if (state.updateFromNotification(chatResponse.getReasoningEfforts(),
				chatResponse.getDefaultReasoningEffort())) {
			pushReasoningEffortStateToBrowser();
		}
	}

	/**
	 * 권한 모드 전환이 거부됐음을 웹뷰에 알린다 — 사유를 보이고 이전 모드로 되돌린다.
	 *
	 * <p>Runtime 거부뿐 아니라 Java 측 게이트(SetPermissionModeFunction)의 거부
	 * (모드 화이트리스트·관리자 허용·진입 확인)에서도 사용된다.
	 */
	public void handlePermissionModeRejected(String reason, String message) {
		String escapedReason = StringEscapeUtil.escapeJavaScript(reason == null ? "" : reason);
		String escapedMessage = StringEscapeUtil.escapeJavaScript(message == null ? "" : message);
		SwtUtils.invokeOnDisplayThread(() -> {
			if (browser != null && !browser.isDisposed()) {
				browser.execute("if (typeof window.davisOnPermissionModeRejected === 'function') { window.davisOnPermissionModeRejected('"
					+ escapedReason + "','" + escapedMessage + "'); }");
			}
		}, browser);
	}

	private void handleHistoryLoadComplete(ChatResponse chatResponse) {
		if (!this.isHistoryLoading) {
			return;
		}
		String replyTo = chatResponse.getReplyTo();
		String pendingReqId = this.websocketManager != null
			? this.websocketManager.getPendingHistoryLoadReqId() : null;
		if (pendingReqId != null && replyTo != null && !pendingReqId.equals(replyTo)) {
			logger.debug("Ignoring chat_history_load_complete for unrelated reqId: {} vs {}", replyTo, pendingReqId);
			return;
		}
		logger.debug("History load complete: chatId={}", chatResponse.getChatId());
		finishHistoryReplay();
	}

	private void finishHistoryReplay() {
		cancelHistoryReplayFallback();
		restoreInterruptedHistoryTurns();
		if (this.websocketManager != null) {
			this.websocketManager.clearPendingHistoryLoadReqId();
		}
		if (this.isHistoryLoading) {
			setHistoryLoading(false);
		}
		// interrupted 세션은 기록에 STREAM_END가 없어 입력 재활성화(3284행) 경로를
		// 타지 못한다 — replay 종료 시점에 입력·버튼을 명시적으로 복구 (완료 세션엔 no-op)
		this.isProcessingMessage = false;
		hideCancelButton();
		setInputEnabled(true);
		// 히스토리 로드 — 이전 세션 맥락의 큐는 폐기
		clearQueuedMessages();
	}

	/**
	 * DC-822 G 마무리: replay 종료 시점까지 STREAM_END를 못 받은(=interrupted) 스트림들을
	 * historyReplayOpenStreams에서 꺼내 markStreamInterrupted를 호출해 화면을 정리한다.
	 * (VSCode/IntelliJ는 이 소비 단계가 있어 정상 동작하지만 Eclipse는 누락되어 있었다.)
	 */
	private void restoreInterruptedHistoryTurns() {
		if (this.historyReplayOpenStreams.isEmpty()) {
			return;
		}
		java.util.Set<String> aiMessageIds = new java.util.LinkedHashSet<>(this.historyReplayOpenStreams.values());
		this.historyReplayOpenStreams.clear();
		SwtUtils.invokeOnDisplayThread(() -> {
			for (String aiMessageId : aiMessageIds) {
				this.browser.execute("markStreamInterrupted('" + StringEscapeUtil.escapeJavaScript(aiMessageId) + "');");
			}
		}, this.browser);
	}

	private void scheduleHistoryReplayFallback() {
		cancelHistoryReplayFallback();
		this.lastHistoryReplayFrameAt = System.currentTimeMillis();
		SwtUtils.invokeOnDisplayThread(() -> {
			final Runnable[] timer = new Runnable[1];
			timer[0] = () -> {
				// 취소됐거나 새 재생이 다른 타이머를 걸었으면 이 타이머는 끝낸다
				if (!this.historyReplayFallbackTimerActive || this.historyReplayFallbackTimer != timer[0]) {
					return;
				}
				long remaining = ReplayedInterruptPolicy.idleRemainingMs(
					this.lastHistoryReplayFrameAt, System.currentTimeMillis(), HISTORY_REPLAY_IDLE_MS);
				if (remaining > 0) {
					Display.getDefault().timerExec((int) remaining, timer[0]);
					return;
				}
				this.historyReplayFallbackTimerActive = false;
				this.historyReplayFallbackTimer = null;
				if (this.isHistoryLoading) {
					logger.warn("History replay idle timeout — clearing isHistoryLoading");
					finishHistoryReplay();
				}
			};
			this.historyReplayFallbackTimer = timer[0];
			this.historyReplayFallbackTimerActive = true;
			Display.getDefault().timerExec(HISTORY_REPLAY_IDLE_MS, timer[0]);
		}, this.browser);
	}

	private void cancelHistoryReplayFallback() {
		this.historyReplayFallbackTimerActive = false;
		this.historyReplayFallbackTimer = null;
	}

	/**
	 * Reset UI state when reconnection is successful
	 */
	private void resetUIStateForReconnection() {
		logger.debug("Resetting UI state for successful reconnection");

		applyChatSessionId("");
		this.isChatSessionReady = false;
		this.isChatSessionRequestPending = false;
		
		// Reset message processing state
		this.isProcessingMessage = false;

		// 연결 끊김→재연결로 턴이 끝남 — 큐잉 메시지는 입력창으로 복원 (오발사 방지).
		// 새 채팅 흐름은 ClearChatFunction 이 먼저 큐를 폐기하므로 여기선 no-op 이 된다.
		restoreQueuedMessagesToInput();

		// Clear current stream state
		this.stateManager.clearCurrentStreamId();
		this.stateManager.clearCurrentAiMessage();

		// Enable input
		if(!DavisPreferenceUtil.isUseServerSession()) setInputEnabled(true);

		// Hide cancel button if visible
		hideCancelButton();

		// Cancel any pending timers
		cancelButtonTimerCancel();

		// Reset timing variables
		this.lastUpdateTime = 0;

		logger.debug("UI state reset completed for reconnection");
	}

	/**
	 * VS Code parity: clear chat session id and UI when license key changes so outbound
	 * requests do not use the previous chat_id and the webview does not show the old tenant's thread.
	 */
	private void resetChatSessionForLicenseChange() {
		chatSessionGuard.reset();
		logger.debug("Resetting chat session for license key change");
		applyChatSessionId("");
		if (this.websocketManager != null) {
			this.websocketManager.setChatSessionId("");
		}
		this.isChatSessionReady = false;
		this.isChatSessionRequestPending = false;
		this.workspaceSyncSentAfterAuth = false;
		this.isProcessingMessage = false;
		this.stateManager.clearCurrentStreamId();
		this.stateManager.clearCurrentAiMessage();
		if (DavisPreferenceUtil.isUseServerSession()) {
			setInputEnabled(false);
		} else {
			setInputEnabled(true);
		}
		hideCancelButton();
		cancelButtonTimerCancel();
		this.lastUpdateTime = 0;
		turnLimitNotice.reset();
		try {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("resetChatForLicenseChange();");
			}
		} catch (Exception e) {
			logger.warn("resetChatForLicenseChange UI step failed", e);
		}
	}

	@Override
	public void onLicenseKeyChangeBeforeReconnect() {
		// 라이선스가 바뀌면 프로젝트 모델 구성이 달라질 수 있다 — 이미지 미지원 학습을 잊는다
		ImageSupportMemory.getInstance().clear();
		pushImageSupportStateToJs();
		resetChatSessionForLicenseChange();
	}

	@Override
	public void onInitAfterConnected() {
		// SwtUtils.invokeOnDisplayThread(() -> {
		Display.getDefault().syncExec(() -> {
			try {
				logger.debug("syncExec ::: initCommAfterConnected() execute...");
				initCommAfterConnected();
				logger.debug("syncExec ::: initCommAfterConnected() executed...");

			} catch (Exception e) {
				logger.error("syncExec ::: initCommAfterConnected()", e);
			}
		});
	}
	
	@Override
	public void onConnectionStatusChanged(boolean isConnected) {
		logger.debug("Connection status changed: {}", isConnected);

		// RuntimeStatusPoller가 상태 표시를 담당하므로 즉시 갱신 트리거
		if (runtimeStatusPoller != null) {
			runtimeStatusPoller.forceUpdate();
		}

		if (!isConnected) {
			// 연결 끊김: workspace_sync 가드 리셋
			workspaceSyncSentAfterAuth = false;
			// 연결이 끊기면 인증 재요청도 멈춘다 — 재연결 뒤 인증은 처음부터 다시 진행된다
			clearAuthServerRetry();
			// DC-1206: 연결 끊김 이벤트에서도 세션 요청 상태·타이머를 정리 (리소스 누수 방지)
			resetChatSessionRequestState();
			// Run & Send to AI 상태 정리 — 단절 시 TOOL_RESULT가 도착하지 않으므로
			// key를 유지하면 동일 명령 재실행 불가 및 맵 누수 발생
			clearRunAndSendState();

			// 진행 중 턴이 끊김 — 턴 완료 신호(STREAM_END)가 더 이상 오지 않으므로
			// 큐잉 메시지를 입력창으로 복원한다 (오발사 방지). 재연결 성공 시점
			// (resetUIStateForReconnection)만으로는 프로세스가 죽은 채 재연결이 안 되는
			// 경우 복원이 영영 실행되지 않는다.
			restoreQueuedMessagesToInput();

			// 죽은 턴의 처리 상태 종결 — stale isProcessingMessage 가 남으면 큐 분기가
			// 이 플래그를 키로 쓰므로 재연결 후 모든 전송이 큐로 들어가 버린다
			// (끊김 전엔 이 플래그가 전송을 막지 않아 잠복해 있던 결함).
			if (this.isProcessingMessage) {
				// 화면 정리에 쓸 턴 식별자는 상태 종결 전에 확보한다.
				String interruptedReqId = this.stateManager.getCurrentReqId();
				this.isProcessingMessage = false;
				this.stateManager.clearCurrentStreamId();
				cancelButtonTimerCancel();
				hideCancelButton();

				// 죽은 턴의 화면 종결 — 상태 플래그만 정리하면 웹뷰는 스피너가 계속 돌고
				// 중단 표기도 없어 사용자가 멈춘 것을 알 수 없다. markStreamInterrupted는
				// idempotent(.cc-interrupted-label 중복 가드)라 늦은 STREAM_END에서 다시
				// 불려도 안전하다.
				if (interruptedReqId != null) {
					final String aiMessageId = StringEscapeUtil.escapeJavaScript(interruptedReqId) + "_ai";
					SwtUtils.invokeOnDisplayThread(() -> {
						if (this.browser != null && !this.browser.isDisposed()) {
							this.browser.execute("markStreamInterrupted('" + aiMessageId + "');");
						}
					}, this.browser);
				}
			}

			// 재인증 뒤 보내려던 요청은 버린다 — 새 연결에서 다시 보내지 않고 알린 뒤 입력을 되돌린다
			giveUpHeldAuthResend();

			// 입력 비활성화 + 세션 리셋 (TODO: 테스트용 - 연결 끊김 시에도 입력 유지)
			if (false && !isProcessingMessage) {
				setInputEnabled(false);
				if (DavisPreferenceUtil.isUseServerSession()) {
					this.isChatSessionReady = false;
				}
				logger.debug("Input disabled due to disconnection");
			}
		}
		// 연결 성공 시: 입력 활성화는 RuntimeStatusPoller에서 health=healthy 확인 후 처리
	}

	/**
	 * Check LLM configuration status from health endpoint.
	 * Updates isLlmConfigured and llmErrorMessage fields.
	 */
	private void checkLlmConfigurationStatus() {
		HttpURLConnection conn = null;
		try {
			RuntimeManager manager = RuntimeManager.getInstance();
			URL healthUrl = new URL(manager.getRuntimeUrl() + "/health");
			conn = (HttpURLConnection) healthUrl.openConnection();
			conn.setRequestMethod("GET");
			conn.setConnectTimeout(5000);
			conn.setReadTimeout(5000);

			int responseCode = conn.getResponseCode();
			if (responseCode == 200) {
				String response = readHealthResponse(conn);

				// Check if status is degraded
				if (response.contains("\"status\":\"degraded\"") ||
				    response.contains("\"status\": \"degraded\"")) {
					isLlmConfigured = false;
					// Extract error message
					llmErrorMessage = extractJsonValue(response, "error");
					logger.debug("LLM not configured: {}", llmErrorMessage);
				} else {
					isLlmConfigured = true;
					llmErrorMessage = null;
					logger.debug("LLM configured properly");
				}
			}
		} catch (Exception e) {
			logger.debug("Health check failed: {}", e.getMessage());
			// Assume configured on error (will fail on actual use)
			isLlmConfigured = true;
			llmErrorMessage = null;
		} finally {
			if (conn != null) {
				conn.disconnect();
			}
		}
	}

	private String readHealthResponse(HttpURLConnection conn) {
		try (BufferedReader reader = new BufferedReader(
				new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
			StringBuilder response = new StringBuilder();
			String line;
			while ((line = reader.readLine()) != null) {
				response.append(line);
			}
			return response.toString();
		} catch (Exception e) {
			return "";
		}
	}

	private String extractJsonValue(String json, String key) {
		try {
			String pattern = "\"" + key + "\"\\s*:\\s*\"([^\"]+)\"";
			java.util.regex.Pattern p = java.util.regex.Pattern.compile(pattern);
			java.util.regex.Matcher m = p.matcher(json);
			if (m.find()) {
				return m.group(1);
			}
		} catch (Exception e) {
			// Ignore
		}
		return null;
	}

	@Override
	public void onConnectionError(Exception ex) {
		logger.error("Connection error", ex);
		onConnectionStatusChanged(false);
	}

	@Override
	public void onReconnectFailed(int attemptCount) {
		logger.error("All reconnection attempts failed after {} tries", attemptCount);

		// 재연결 배너 숨기기
		SwtUtils.invokeOnDisplayThread(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("hideConnectionCheckingMessage();");
			}
		}, this.browser);

		// RuntimeStatusPoller가 상태 표시를 담당 - 오버레이 없이 상태와 액션 버튼으로 처리
		if (runtimeStatusPoller != null) {
			runtimeStatusPoller.forceUpdate();
		}
	}

	@Override
	public void onReconnectAttempt(int attemptNumber, int maxAttempts, int delaySeconds) {
		logger.debug("Reconnect attempt {} of {} scheduled in {} seconds", attemptNumber, maxAttempts, delaySeconds);
		SwtUtils.invokeOnDisplayThread(() -> {
			String message = String.format("Agent 재연결 중... (%d/%d)", attemptNumber, maxAttempts);
			this.browser.execute(String.format("showConnectionCheckingMessage('%s');", message));
		}, this.browser);
	}

	// Methods for new message types
	public void appendNotifyMessage(NotifyMessage notifyMessage) {
		SwtUtils.invokeOnDisplayThread(() -> {
			String json = notifyMessage.toJson();
			String escapedJson = StringEscapeUtil.escapeJavaScript(json);
			String jsCall = "appendNotifyMessage('" + escapedJson + "');";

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
		SwtUtils.invokeOnDisplayThread(() -> {
			String json = toolMessage.toJson();
			this.browser.execute("appendToolMessage(" + json + ");");
		}, this.browser);
	}

	public void updateToolStatus(String toolId, ToolMessage.Status status) {
		SwtUtils.invokeOnDisplayThread(() -> {
			this.browser.execute("updateToolStatus('" + toolId + "', '" + status.getValue() + "');");
		}, this.browser);
	}

	public void addToolSection(String toolId, String label, Object content, ToolMessage.SectionType type) {
		SwtUtils.invokeOnDisplayThread(() -> {
			String sectionJson = "{"
				+ "\"label\":\"" + StringEscapeUtil.escapeJavaScript(label) + "\","
				+ "\"content\":\"" + StringEscapeUtil.escapeJavaScript(content.toString()) + "\","
				+ "\"type\":\"" + type.getValue() + "\""
				+ "}";
			this.browser.execute("addToolSection('" + toolId + "', " + sectionJson + ");");
		}, this.browser);
	}

	public void handleCodeCommandAction(String command, String mode, String sourceMessageId) {
		String normalizedCommand = command != null ? command.trim() : "";
		if (normalizedCommand.isEmpty()) {
			showCommandWarning("실행할 명령이 없습니다.");
			return;
		}

		ActiveProjectInfo projectInfo = activeProjectResolver.resolve();
		if (projectInfo == null) {
			showCommandWarning("명령을 실행할 프로젝트를 찾을 수 없습니다.");
			return;
		}
		if (websocketManager == null || !websocketManager.isConnected()) {
			showCommandError(COMMAND_VALIDATION_FAILURE_MESSAGE);
			return;
		}

		String executionMode = "tool".equals(mode) ? "tool" : "terminal";
		// 판정은 이 세션의 정책·워크스페이스 roots 기준으로 계산된다. 아래에서 재확인하려고 잡아둔다.
		String requestSessionId = websocketManager.getRuntimeSessionId();
		CommandValidationDecision decision = commandValidator.validate(
			websocketManager.getRuntimeHttpUrl(),
			requestSessionId,
			normalizedCommand,
			executionMode,
			projectInfo.getName()
		);
		// 검증에 최대 3초가 걸리는 동안 뷰가 닫혔으면 여기서 끝낸다. dispose() 가
		// runAndSendTracker/스케줄러를 정리하는 것과 같은 방침이다 — 닫힌 뷰가 시작한 명령은
		// 결과를 내지 않는다. 이 가드가 없으면 사라진 뷰를 위해 승인 모달이 뜨거나
		// tool_invoke 가 나간다. (Job.cancel() 은 블로킹된 HTTP 를 못 끊으므로 여기서 막는다.)
		if (!isViewAlive()) {
			logger.debug("[RunCommand] 검증 중 뷰가 닫혀 실행을 중단한다: mode={}", executionMode);
			return;
		}

		if (decision == null) {
			// 같은 명령이 이미 검증 중 — 무표시로 끝내면 사용자는 클릭이 먹었는지 알 수 없다.
			// 억제 창의 길이는 /validate 응답 시간과 같아서, Runtime 이 느릴수록(=사용자가
			// 연타할 확률이 높을수록) 이 경로를 탄다. 모달은 연타 시 겹쳐 뜨므로 토스트를 쓴다.
			showCommandToast(COMMAND_DUPLICATE_MESSAGE);
			return;
		}

		// 여기부터는 실제로 왕복해 받은 판정이다. 그 3초 창에 재연결·재인증·워크스페이스 전환이
		// 끼면 판정을 계산한 세션이 더 이상 없다. 옛 세션의 정책과 roots 로 받은 allow 를 새
		// 세션에서 실행하면 정책 우회가 된다. VSCode CommandValidator 의
		// "session changed while validation was in flight" 가드와 동일한 처리.
		if (!websocketManager.isConnected()
				|| !java.util.Objects.equals(requestSessionId, websocketManager.getRuntimeSessionId())) {
			logger.warn("[RunCommand] 검증 중 Runtime 세션이 바뀌어 판정을 폐기한다: mode={}", executionMode);
			showCommandError(COMMAND_VALIDATION_FAILURE_MESSAGE);
			return;
		}

		if (decision.isDeny()) {
			showCommandError(com.skax.davis.commands.CommandDenyText.format(
					decision.getMessage(),
					decision.getReason() == null ? null : decision.getReason().getSafetyCheck(),
					"이 명령은 보안 정책상 실행할 수 없습니다."));
			return;
		}

		if ("tool".equals(executionMode)) {
			// VSCode: requiresRuntimeApproval = (decision === 'ask') — pass to Runtime
			runAndSend(normalizedCommand, projectInfo, decision.isAsk(), sourceMessageId);
			return;
		}

		// Terminal paste: isAsk() = potentially dangerous, require confirmation before pasting.
		if (decision.isAsk() && !confirmTerminalExecution(normalizedCommand, decision)) {
			return;
		}
		commandExecutor.runInTerminal(normalizedCommand, projectInfo);
	}

	private void runAndSend(String command, ActiveProjectInfo projectInfo, boolean requiresRuntimeApproval,
			String sourceMessageId) {
		if (authServerRetry.isWaiting()) {
			showCommandWarning(AuthServerRetry.NOT_SENT_NOTICE);
			return;
		}
		String key = projectInfo.getName() + ":" + command;
		if (!runAndSendTracker.tryBegin(key)) {
			showCommandWarning("이미 실행 중인 명령입니다.");
			return;
		}
		try {
			Map<String, Object> args = new HashMap<>();
			args.put("command", command);
			args.put("project", projectInfo.getName());
			String toolCallId = websocketManager.invokeTool(
				"run_command", args, websocketManager.getChatSessionId(), requiresRuntimeApproval);

			// null = 소켓이 닫혀 메시지가 나가지 않았다. 그냥 두면 bind 가 false 를 돌려주고
			// 조용히 끝나 사용자는 클릭이 먹었는지조차 모른다 — 원인이 단절임을 바로 알린다.
			if (toolCallId == null) {
				runAndSendTracker.abandon(key);
				showCommandError(COMMAND_SEND_FAILURE_MESSAGE);
				return;
			}

			// context = 결과 버블을 붙일 부모 턴. 클릭한 코드 블록 자신의 버블 reqId(sourceMessageId)를
			// 우선한다 — 전역 "현재" 턴은 TOOL_RESULT 도착 시점엔 이미 넘어가 있을 수 있다.
			String parentReqId = sourceMessageId != null && !sourceMessageId.trim().isEmpty()
				? sourceMessageId
				: this.stateManager.getCurrentReqId();

			// bind 가 false 면 tryBegin 과 전송 사이에 채팅 전환·단절이 끼어 이미 폐기된 요청이다.
			// 그대로 두면 아무도 취소하지 않는 타이머가 남는다.
			if (!runAndSendTracker.bind(toolCallId, key, parentReqId != null ? parentReqId : "")) {
				runAndSendTracker.abandon(key);
			}
		} catch (RuntimeException e) {
			runAndSendTracker.abandon(key);
			throw e;
		}
	}

	/**
	 * 경로 B 요청 종료 — 정상·에러·타임아웃 세 경로가 모두 이 하나를 지난다.
	 *
	 * @return 추적 중이던 요청이면 부속 정보(중복 억제 키·부모 턴), 아니면 null
	 */
	private RunAndSendTracker.Completion completeRunAndSend(String toolCallId) {
		return runAndSendTracker.complete(toolCallId);
	}

	/**
	 * 30초 상한 초과 — Runtime 이 결과도 에러도 보내지 않은 경우.
	 *
	 * <p>스케줄러 스레드에서 호출된다. 키는 tracker 가 이미 풀었으므로 여기서는 알리기만 한다.
	 * 알리지 않으면 사용자는 명령이 실행 중인지 유실됐는지 알 방법이 없다.
	 */
	private void onRunAndSendTimeout(String reqId, RunAndSendTracker.Completion completion) {
		String command = completion != null ? completion.getCommand() : "";
		logger.warn("[RunAndSend] tool_invoke 응답 없음 — 30초 상한 초과: reqId={}, command={}", reqId, command);
		showCommandWarning("명령 실행 결과를 받지 못했습니다(30초 초과).\n\n명령어: " + command
			+ "\n\nRuntime에서 계속 실행 중일 수 있습니다. 긴 명령은 '>_ Run'(터미널)이 적합합니다.");
	}

	/**
	 * 경로 A(터미널)에서 {@code ask} 판정 시 유일한 승인 지점.
	 *
	 * <p>사유(`message`)만이 아니라 <b>정책 출처</b>도 함께 보여준다. ADR-012 §결정 0 이 정책을 두
	 * Layer 로 나눠 놓았고 사용자가 취할 액션이 다르기 때문이다 — {@code rule}/{@code mode}/
	 * {@code default} 는 admin 에서 조정 가능한 Layer 1, {@code safetyCheck} 는 어떤 룰로도 못 푸는
	 * Layer 2 다. 출처를 감추면 사용자가 둘을 구분할 수 없다.
	 */
	private boolean confirmTerminalExecution(String command, CommandValidationDecision decision) {
		final boolean[] approved = { false };
		final String message = CommandApprovalText.plainMessage(command, decision);
		Display.getDefault().syncExec(() -> {
			// 호출부 가드와 이 디스패치 사이에 뷰가 닫힐 수 있다. 닫혔으면 승인을 묻지 않고
			// 미승인(false)으로 둔다 — 호출부가 붙여넣기를 건너뛴다.
			if (!isViewAlive()) {
				return;
			}
			approved[0] = MessageDialog.openQuestion(
				Display.getDefault().getActiveShell(),
				CommandApprovalText.TITLE,
				message
			);
		});
		return approved[0];
	}

	public void showCommandError(String message) {
		showCommandDialog("AXGentic Code", nonBlank(message, "명령 실행 중 오류가 발생했습니다."), true);
	}

	private void showCommandWarning(String message) {
		showCommandDialog("AXGentic Code", message, false);
	}

	private void showCommandDialog(String title, String message, boolean error) {
		Display.getDefault().asyncExec(() -> {
			// 명령 다이얼로그의 유일한 출구 — 여기서 막으면 호출부마다 가드를 흩뿌릴 필요가 없다.
			// 특히 RunCodeCommandFunction 의 catch 경로는 handleCodeCommandAction 의 가드를
			// 지나지 않으므로, 닫힌 뷰를 위한 에러 모달이 이 지점에서만 걸러진다.
			if (!isViewAlive()) {
				return;
			}
			if (error) {
				MessageDialog.openError(Display.getDefault().getActiveShell(), title, message);
			} else {
				MessageDialog.openWarning(Display.getDefault().getActiveShell(), title, message);
			}
		});
	}

	/**
	 * 뷰가 아직 살아 있는지 — 백그라운드 Job 이 결과를 적용해도 되는지 판단하는 기준.
	 *
	 * <p>{@code ChatContentView} 에는 별도 dispose 플래그가 없어 브라우저 위젯의 수명을 그대로
	 * 쓴다. 이 파일의 다른 지점들도 같은 방식으로 판단한다.
	 */
	private boolean isViewAlive() {
		return this.browser != null && !this.browser.isDisposed();
	}

	/**
	 * 웹뷰 토스트로 가벼운 안내를 띄운다 — 모달과 달리 흐름을 끊지 않는다.
	 *
	 * <p>ADR-012 §결정 2 는 이런 피드백에 "토스트/배너" 를 명시한다. 백그라운드 Job 에서
	 * 호출되므로 UI 스레드로 올린다. JS 인라인 삽입이라 {@code escapeJavaScript} 필수
	 * (AGENTS.md 함정 9 — U+2028/U+2029).
	 */
	private void showCommandToast(String message) {
		if (message == null || message.isEmpty()) {
			return;
		}
		SwtUtils.invokeOnDisplayThread(() -> {
			// SwtUtils 는 control 이 dispose 됐을 때 인자 없는 오버로드로 폴백해 runnable 을
			// 그대로 실행한다. 디스패치 사이에 뷰가 닫히면 여기까지 오므로 안에서 다시 확인한다.
			if (!isViewAlive()) {
				return;
			}
			String js = "if (typeof showToast === 'function') { showToast('"
				+ StringEscapeUtil.escapeJavaScript(message) + "'); }";
			this.browser.execute(js);
		}, this.browser);
	}

	private static String nonBlank(String value, String fallback) {
		return value != null && !value.trim().isEmpty() ? value : fallback;
	}

	/** WebSocket 단절 또는 세션 초기화 시 Run & Send to AI 진행 중 상태를 초기화한다.
	 *  TOOL_RESULT가 도착하지 않은 채 단절되면 두 맵이 영구 누수되고
	 *  재연결 후 동일 명령을 재실행할 수 없게 된다. */
	private void clearRunAndSendState() {
		runAndSendTracker.clear();
	}

	/**
	 * 뷰의 채팅 세션 id 를 바꾸고, <b>실제로 다른 세션으로 넘어갈 때만</b> 경로 B 의 진행 중
	 * 요청을 버린다. {@code this.chatSessionId} 대입은 전부 이 메서드를 지난다.
	 *
	 * <p>버려야 하는 이유는 결과를 붙일 자리가 사라지기 때문이다. {@code tool_invoke} 의 결과
	 * 버블은 도착 시점에 <b>부모 턴 밑으로 소급 생성</b>되는데(경로 B 는 시작 시점에 버블을 만들지
	 * 않는다), 그 부모 턴은 떠나온 채팅의 것이다. 그대로 두면 늦게 온 {@code tool_result} 가
	 * 새 채팅 화면에 붙거나 없는 DOM 을 찾아 조용히 사라지고, 30초 상한이 걸린 요청은 사용자가
	 * 이미 떠난 채팅의 실패 알림을 띄운다.
	 *
	 * <p>무엇이 전환인지는 {@link RunAndSendTracker#isDiscardingSwitch} 가 판정한다.
	 *
	 * <p>알림은 모달이 아니라 토스트다 — 채팅 전환은 사용자가 방금 한 행동이라 흐름을 끊을 일이
	 * 아니다(ADR-012 §결정 2).
	 */
	private void applyChatSessionId(String nextChatSessionId) {
		String previous = this.chatSessionId;
		this.chatSessionId = nextChatSessionId != null ? nextChatSessionId : "";
		// 대화별 기억 — 바뀐 대화의 선택 상태를 웹뷰에 다시 push 한다(값 변화 시에만 나간다).
		// 임시 키(chatId 확정 전 선택)의 이관·폐기는 호출부가 결정한다 — 새 대화가 처음
		// 받는 chatId(CHAT_HISTORY_ADD)일 때만 이관하고, 히스토리 복원·다른 대화 전환 시
		// 버려야 이 선택이 남의 대화로 넘어가는 일이 없다.
		pushReasoningEffortStateToBrowser();
		if (!RunAndSendTracker.isDiscardingSwitch(previous, this.chatSessionId)) {
			return;
		}
		// tryBegin 만 하고 아직 bind 전인 요청은 pendingCount 에 안 잡히지만 clear() 가 키를
		// 풀어 준다(이후 bind 는 false 를 돌려준다). 알림은 실제로 응답을 기다리던 건에만 띄운다.
		int discarded = runAndSendTracker.pendingCount();
		runAndSendTracker.clear();
		if (discarded > 0) {
			logger.warn("[RunAndSend] 채팅 전환으로 진행 중 요청 {}건 폐기: {} -> {}",
				discarded, previous, this.chatSessionId);
			showCommandToast(RUN_AND_SEND_CHAT_SWITCHED_MESSAGE);
		}
	}


	//////////////////////////////////////////////////////
	// WebSocket Management (delegated to WebSocketFacade since v2.0.0)
	//////////////////////////////////////////////////////

	public ChatWebSocketManager getWebSocketManager() {
		return websocketManager;
	}

	/**
	 * HIL 응답 대기 중(질문 카드 등 표시)이고 취소할 활성 스트림이 없으면 true —
	 * 중단(stop/ESC)을 no-op 처리해 카드·인디케이터·턴 상태를 유지한다. 취소할 스트림이
	 * 없고 턴은 사용자 응답 대기로 살아있다 — VSCode 정본 동작과 동일
	 * (D-progress-indicator.md §8-2: 가시성 = isStreaming || isAwaitingHil, 턴 내내 유지).
	 * 여기서 streamCancelled 를 켜면 이후 HIL 답변으로 재개된 스트림의 청크까지 드롭된다.
	 * 활성 스트림이 있으면(병렬 실행 등) false — 기존 취소 경로를 그대로 탄다.
	 */
	public boolean shouldIgnoreStreamCancelForHilWait() {
		return activeStreamIds.isEmpty() && websocketManager != null
				&& websocketManager.hasActiveInterrupts();
	}

	public void disconnectWebSocket() {
		if (webSocketFacade != null) {
			webSocketFacade.disconnect();
		} else if (websocketManager != null) {
			websocketManager.disconnect();
		}
	}

	/**
	 * Connects the WebSocket.
	 *
	 * @return true if connection attempt was initiated, false otherwise
	 */
	/*
	public boolean connectWebSocket() {
		if (webSocketFacade != null) {
			return webSocketFacade.connect();
		} else if (websocketManager != null) {
			return websocketManager.connect();
		}
		return false;
	}
	 */
	/**
	 * Manually initiates a WebSocket connection (used for retry after failure).
	 *
	 * @return true if connection attempt was initiated, false otherwise
	 */
	/*
	public boolean connectWebSocketManually() {
		if (webSocketFacade != null) {
			return webSocketFacade.connectManually();
		} else if (websocketManager != null) {
			return websocketManager.connectManually();
		}
		return false;
	}
 */
	public void clearWebSocketSession() {
		// DC-1206: 세션 요청 상태 일괄 초기화 (disconnect 시 — pending·재시도·타이머)
		resetChatSessionRequestState();
		if (webSocketFacade != null) {
			webSocketFacade.clearSession();
		} else if (websocketManager != null) {
			websocketManager.clearSession();
		}
	}
	
	public boolean isWebSocketConnected() {
		if (webSocketFacade != null) {
			return webSocketFacade.isConnected();
		}
		return websocketManager != null && websocketManager.isConnected();
	}

	public void resetWebSocketReconnectAttempts() {
		if (webSocketFacade != null) {
			webSocketFacade.resetReconnectAttempts();
		} else if (websocketManager != null) {
			websocketManager.resetReconnectAttempts();
		}
	}

	public void setStreamCancelled(boolean cancelled) {
		this.streamCancelled = cancelled;
	}

	public void setEditMode(String mode) {
		this.editMode = mode;
		logger.info("Edit mode set to: {}", mode);
	}

	public String getEditMode() {
		return this.editMode;
	}

	public void sendPermissionModeToRuntime(String mode) {
		logger.info("Sending permission mode to runtime: {}", mode);
		if (websocketManager != null) {
			websocketManager.sendWebSocketMessage(WorkspaceMessageBuilder.buildSetPermissionMode(mode));
		}
	}

	public void sendStreamCancel(String streamId) {
		if (webSocketFacade != null) {
			webSocketFacade.sendStreamCancel(streamId);
		} else if (websocketManager != null) {
			websocketManager.sendStreamCancel(streamId);
		}
	}

	/**
	 * Stop 버튼 — 관측된 모든 활성 streamId에 stream_cancel 전송 (VS Code ChatContext parity).
	 */
	@Override
	public void broadcastStreamCancel() {
		java.util.Set<String> sids = new java.util.HashSet<>(activeStreamIds);
		String cur = this.stateManager.getCurrentStreamId();
		if (cur != null && !cur.isEmpty()) {
			sids.add(cur);
		}
		if (shouldIgnoreStreamCancelForHilWait()) {
			logger.debug("stream cancel ignored — HIL 응답 대기 중 (턴 유지, 카드/인디케이터 보존)");
			return;
		}
		streamCancelled = true;
		for (String sid : sids) {
			if (sid != null && !sid.isEmpty()) {
				cancelledStreamIds.add(sid);
				sendStreamCancel(sid);
			}
		}
		activeStreamIds.clear();
		logger.debug("DC-836: broadcast stream_cancel to {} stream(s)", sids.size());
	}

	public void sendChatHistoryList() {
		if (webSocketFacade != null) {
			webSocketFacade.sendChatHistoryList();
		} else if (websocketManager != null) {
			websocketManager.sendChatHistoryList();
		}
	}

	/** DC-1929: 설정 새로고침 요청. */
	public void sendConfigReload() {
		if (webSocketFacade != null) {
			webSocketFacade.sendConfigReload();
		} else if (websocketManager != null) {
			websocketManager.sendConfigReload();
		}
	}

	/** DC-1929: 반영 시점 조회 요청(호버 툴팁용). */
	public void sendConfigStatus() {
		if (webSocketFacade != null) {
			webSocketFacade.sendConfigStatus();
		} else if (websocketManager != null) {
			websocketManager.sendConfigStatus();
		}
	}
	
	public void sendChatHistoryAdd() {
		if (webSocketFacade != null) {
			webSocketFacade.sendChatHistoryAdd(chatSessionGuard::requested);
		} else if (websocketManager != null) {
			websocketManager.sendChatHistoryAdd(chatSessionGuard::requested);
		}
	}

	/*
	public void sendChatHistoryRemove(String id) {
		if (webSocketFacade != null) {
			webSocketFacade.sendChatHistoryRemove(id);
		} else if (websocketManager != null) {
			websocketManager.sendChatHistoryRemove(id);
		}
	}
	
	
	public void sendChatHistoryLoad(String id) {
		getChatViewFacade().clearChatKeepSession(id);
	}
	*/

	// State Management (delegated to ChatStateManager since v2.0.0)
	public StringBuilder getCurrentAiMessage() {
		return stateManager.getCurrentAiMessage();
	}

	public void clearCurrentAiMessage() {
		stateManager.clearCurrentAiMessage();
	}

	public String getCurrentReqId() {
		return stateManager.getCurrentReqId();
	}

	public void clearCurrentReqId() {
		stateManager.clearCurrentReqId();
	}

	public String getCurrentStreamId() {
		return stateManager.getCurrentStreamId();
	}

	public void clearCurrentStreamId() {
		stateManager.clearCurrentStreamId();
	}

	// Browser Management
	public Browser getBrowser() {
		return browser;
	}

	@Override
	public void executeJavaScript(String script) {
		if (browser != null && !browser.isDisposed()) {
			browser.execute(script);
		}
	}

	/**
	 * 알림의 [대화 열기] — 대화 목록에서 항목을 누른 것과 같은 JS 경로
	 * ({@code handleSessionClick})로 대화를 불러온다. 목록 팝업이 닫혀 있어도 동작한다.
	 */
	public void openChatSession(String chatId) {
		if (chatId == null || chatId.isEmpty()) {
			return;
		}
		String safe = chatId.replace("\\", "\\\\").replace("'", "\\'");
		executeJavaScript("if (typeof handleSessionClick === 'function') { handleSessionClick('" + safe + "'); }");
	}

	// Input Management
	public Text getInputArea() {
		return inputArea;
	}

	public com.skax.davis.ui.chat.autocomplete.AutocompleteManager getAutocompleteManager() {
		return autocompleteManager;
	}

	public void setCurrentMode(String mode) {
		this.currentMode = mode;
	}

	public String getCurrentMode() {
		return currentMode;
	}

	/** DC-1322: 채팅 요청별 모델 오버라이드 설정 (HtmlSendMessageFunction 이 매 전송 직전 호출). */
	public void setSelectedModel(String model) {
		this.selectedModel = (model != null && !model.isBlank()) ? model : null;
		// 모델을 따로 고르면 생각 강도 선택 UI 를 숨기고, 해제하면 다시 보인다 — 매니저가 같은
		// 판정으로 요청에서도 뺀다. 상태가 바뀐 경우에만 push 가 나간다(중복 제거).
		if (this.websocketManager != null) {
			this.websocketManager.setSelectedModel(this.selectedModel);
			pushReasoningEffortStateToBrowser();
		}
	}

	public String getSelectedModel() {
		return this.selectedModel;
	}

	/**
	 * DC-1322/DC-2432: 로컬(secure storage)에 저장된 개인 LLM 설정을 Runtime에 반영
	 * (핫 리로드)한다. 유효한 설정이 없으면 아무 것도 하지 않는다 — Runtime은 기존처럼
	 * 프로젝트 공용 LLM 모드로 남는다.
	 *
	 * <p>호출 지점은 두 곳 — 비인증 경로(오프라인/스탠드얼론)는 연결 시, 인증 경로
	 * (online)는 {@link #proceedAfterAuth()} 의 인증 완료 시. online 에서 인증 전에
	 * 보내면 Runtime 의 online+미인증 거부에 걸린다 (DC-2432). 거부 응답은
	 * {@link #notifyPersonalLlmSyncRejected(String)} 로 한 번 통지한다.</p>
	 *
	 * <p>호출 스레드가 UI 스레드가 아닐 수 있다(proceedAfterAuth 는 WebSocket 수신
	 * 스레드) — SWT 타이머는 반드시 asyncExec 로 UI 스레드에 넘겨 등록한다.</p>
	 *
	 * @return true 이면 set 을 실제로 발신했다 (응답 대기 개시).
	 */
	private boolean syncPersonalLlmConfigOnConnect() {
		if (this.websocketManager == null) {
			return false;
		}
		com.skax.davis.ui.preference.PersonalLlmConfig config =
			com.skax.davis.ui.preference.PersonalLlmManager.loadConfig();
		if (!config.isValid()) {
			return false;
		}
		// 발신 전에 개시 — 전송 자체가 실패하면 아래에서 바로 정리(응답은 오지 않으므로).
		final int generation = personalLlmSyncGate.begin();
		try {
			this.websocketManager.sendLlmConfigSet(
				config, com.skax.davis.ui.preference.PersonalLlmManager.getApiKey());
		} catch (Exception e) {
			logger.debug("Failed to send personal LLM config: {}", e.getMessage());
			personalLlmSyncGate.settleIfCurrent(generation);
			return false;
		}
		// 응답(ack/error)이 오지 않으면(연결 끊김·Runtime 미응답) 20초 후 통지 없이 정리 —
		// fetchPersonalModelsForModelSwitcher 의 20초 폴백과 같은 규칙. 세대 번호로 이번
		// 발신의 타이머만 자신의 게이트를 정리하게 한다 (뒤이은 발신 건드리지 않음).
		Display.getDefault().asyncExec(() -> Display.getDefault().timerExec(20000, () -> {
			if (personalLlmSyncGate.settleIfCurrent(generation)) {
				logger.debug("personal LLM set 응답 없음(20초) — 게이트 정리, 통지 없음");
				maybeSendDeferredLlmStatusQuery();
			}
		}));
		return true;
	}

	/**
	 * DC-2432: 자동 개인 LLM set 이 Runtime에 거부됐을 때(online+미인증 등) 한 번 통지한다.
	 * 응답 없이 끝나면(settle 시 pending 아님) 통지하지 않는다.
	 */
	private void notifyPersonalLlmSyncRejected(String message) {
		if (!personalLlmSyncGate.settleIfPending()) {
			return;
		}
		logger.warn("자동 개인 LLM 설정 적용이 Runtime에 거부됨: {}", message);
		try {
			Map<String, Object> notification = new HashMap<>();
			notification.put("source", "llm");
			notification.put("status", "normal");
			notification.put("title", "개인 LLM 설정");
			notification.put("message", "개인 LLM 설정을 적용하지 못했습니다. "
				+ (message != null && !message.isBlank() ? message : "원인을 알 수 없습니다."));
			com.skax.davis.ui.notification.NotificationCenter.getInstance().handlePush(notification, null);
		} catch (Exception e) {
			logger.debug("personal LLM rejection notice failed: {}", e.getMessage());
		}
	}

	/** DC-1322: 이번 요청에 실제 적용되는 모델명 — 오버라이드가 있으면 그 값, 없으면 지금 설정된 모델. */
	private String resolveEffectiveModel(String requestModel) {
		if (requestModel != null && !requestModel.isBlank()) {
			return requestModel.trim();
		}
		return this.llmCurrentModel;
	}

	// ── 이미지 미지원 모델 학습 ──────────────────────────────────────────

	/** 지금 전송에 쓰이는 모델의 키 — selectedModel 은 전송 직전 웹뷰가 넘겨 준 값이다. */
	private String currentImageModelKey() {
		return ImageSupportRegistry.modelKey(
			this.llmProviderForImage, resolveEffectiveModel(this.selectedModel), this.llmBaseUrlForImage);
	}

	private String imageSupportScope() {
		return ImageSupportRegistry.scopeOf(this.authProjectIdForImage);
	}

	/** terminal stream_end 가 이미지 미지원 실패일 때 — 그 턴의 모델을 기억하고 웹뷰에 알린다. */
	private void learnImageUnsupported() {
		String key = this.turnImageModelKey != null ? this.turnImageModelKey : currentImageModelKey();
		if (key == null) {
			return;
		}
		ImageSupportMemory.getInstance().markUnsupported(imageSupportScope(), key);
		logger.info("이미지 미지원 모델 학습: {}", key.replace('\n', ' '));
		pushImageSupportStateToJs();
	}

	/**
	 * 지금 LLM(provider, base_url)에서 이미지 미지원으로 학습된 모델 → 만료 시각을 웹뷰에 보낸다.
	 * 모델 선택은 웹뷰 상태라 첨부 버튼 판정(선택 모델이 목록에 있는지)은 웹뷰가 한다.
	 */
	private void pushImageSupportStateToJs() {
		Map<String, Long> models = ImageSupportMemory.getInstance()
			.unsupportedModels(imageSupportScope(), this.llmProviderForImage, this.llmBaseUrlForImage);
		StringBuilder js = new StringBuilder("{");
		boolean first = true;
		for (Map.Entry<String, Long> e : models.entrySet()) {
			if (!first) {
				js.append(',');
			}
			first = false;
			js.append('\'').append(StringEscapeUtil.escapeJavaScript(e.getKey())).append("':").append(e.getValue());
		}
		js.append('}');
		final String script = "if (typeof window.davisSetImageUnsupportedModels === 'function') window.davisSetImageUnsupportedModels("
			+ js + ");";
		SwtUtils.invokeOnDisplayThread(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute(script);
			}
		}, this.browser);
	}

	/**
	 * DC-1322: 직전에 렌더된 사용자 턴과 이번 턴의 실제 적용 모델이 다르면, 새 user 버블 앞에
	 * "Model changed from A to B" 안내선을 삽입한다. 라이브 전송과 히스토리 복원 양쪽에서 호출된다.
	 */
	private void maybeInsertModelChangeDivider(String effectiveModel) {
		String previous = this.lastRenderedUserModel;
		if (effectiveModel != null && !effectiveModel.isBlank()
				&& previous != null && !previous.isBlank()
				&& !effectiveModel.equals(previous)) {
			String from = StringEscapeUtil.escapeJavaScript(previous);
			String to = StringEscapeUtil.escapeJavaScript(effectiveModel);
			SwtUtils.invokeOnDisplayThread(
				() -> this.browser.execute("appendModelChangeDivider('" + from + "', '" + to + "');"),
				this.browser);
		}
		if (effectiveModel != null && !effectiveModel.isBlank()) {
			this.lastRenderedUserModel = effectiveModel;
		}
	}

	// ── DC-1322: 채팅 모델 스위처 — llm_config 응답 수신 + JS 상태 push ──────────

	/** 뷰가 열릴 때(재방문 포함) Runtime에 개인/프로젝트 LLM 상태를 조회한다. */
	private void requestLlmConfigStatusForModelSwitcher() {
		if (this.websocketManager == null || !this.websocketManager.isConnected()) {
			return;
		}
		// DC-2432: 자동 개인 LLM set 이 in-flight 면 이 조회의 status 응답이 set 응답과
		// 구별되지 못해(set 응답도 llm_config_status 로 옴) set 의 거부 통지가 놓칠 수
		// 있다. 게이트가 닫히면 보류한 조회를 보낸다 (maybeSendDeferredLlmStatusQuery).
		if (personalLlmSyncGate.isPending()) {
			llmStatusQueryDeferred = true;
			return;
		}
		this.websocketManager.sendLlmConfigStatus();
	}

	/** DC-2432: 게이트(settled·timeout)가 닫힌 뒤 보류한 모델 스위처 상태 조회를 보낸다. */
	private void maybeSendDeferredLlmStatusQuery() {
		if (!llmStatusQueryDeferred) {
			return;
		}
		llmStatusQueryDeferred = false;
		if (this.websocketManager != null && this.websocketManager.isConnected()) {
			this.websocketManager.sendLlmConfigStatus();
		}
	}

	private void registerLlmConfigListener() {
		this.llmConfigListener = (action, msg) -> Display.getDefault().asyncExec(() -> {
			if (this.browser == null || this.browser.isDisposed()) {
				return;
			}
			if ("llm_config_status".equals(action)) {
				// DC-2432: 자동 set 의 성공 응답 — 게이트 조용히 정리 (통지 없음).
				personalLlmSyncGate.settleIfPending();
				handleLlmConfigStatusForModelSwitcher(msg);
				maybeSendDeferredLlmStatusQuery();
			} else if ("ack".equals(action) && this.modelSwitcherModelsPending) {
				this.modelSwitcherModelsPending = false;
				pushPersonalModelsToJs(msg != null ? msg.models : null);
			} else if ("error".equals(action)) {
				if (this.modelSwitcherModelsPending) {
					this.modelSwitcherModelsPending = false;
					pushPersonalModelsToJs(null);
				}
				// DC-2432: 자동 set 이 거부됐으면(online+미인증 등) 통지 — 로그에 묻히지 않게.
				// LlmConfigListener 가 reqId를 전달하지 못해, 자동 set 과 모델 목록 조회가
				// 동시에 pending인 드문 경우 모델 조회 거부가 set 거부로 읽힐 수 있다.
				if (personalLlmSyncGate.isPending()) {
					notifyPersonalLlmSyncRejected(msg != null ? msg.message : null);
				}
				maybeSendDeferredLlmStatusQuery();
			}
		});
		ChatWebSocketManager.addLlmConfigListener(this.llmConfigListener);
	}

	/**
	 * llm_config_status 응답 처리 — source(개인/프로젝트) 판단 + JS로 상태 push.
	 * source=="personal" 이면 제한이 없으므로 그 즉시 실제 모델 목록을 조회한다(DC-1319 패턴 재사용).
	 * source=="project" 면 allowed_models(csv)만 그대로 JS에 넘기고, 비어있으면 JS 쪽에서
	 * fail-closed 로 스위처 버튼 자체를 숨긴다.
	 */
	private void handleLlmConfigStatusForModelSwitcher(com.skax.davis.ui.chat.protocol.LlmConfigMessage msg) {
		if (msg == null) {
			return;
		}
		this.llmSource = msg.source;
		java.util.List<String> allowedModels = new ArrayList<>();
		if (msg.allowedModels != null && !msg.allowedModels.isBlank()) {
			for (String m : msg.allowedModels.split(",")) {
				String trimmed = m.trim();
				if (!trimmed.isEmpty()) {
					allowedModels.add(trimmed);
				}
			}
		}

		String currentModel = msg.model != null ? msg.model : "";
		this.llmCurrentModel = currentModel.isBlank() ? null : currentModel;
		// 이미지 미지원 학습의 모델 키 재료 — base_url 은 프로젝트 LLM 도 실제 호출 엔드포인트를 내린다(DC-1057)
		boolean llmKnown = "personal".equals(msg.source) || "project".equals(msg.source);
		this.llmProviderForImage = llmKnown && msg.providerType != null ? msg.providerType : "";
		this.llmBaseUrlForImage = llmKnown && msg.baseUrl != null ? msg.baseUrl : "";
		this.browser.execute(
			"if (typeof window.davisOnLlmConfigStatus === 'function') window.davisOnLlmConfigStatus('"
				+ StringEscapeUtil.escapeJavaScript(msg.source != null ? msg.source : "") + "', '"
				+ StringEscapeUtil.escapeJavaScript(currentModel) + "', "
				+ toJsStringArrayLiteral(allowedModels) + ");");
		pushImageSupportStateToJs();

		com.skax.davis.ui.preference.PersonalLlmConfig savedPersonal =
			com.skax.davis.ui.preference.PersonalLlmManager.loadConfig();
		if ("project".equals(msg.source) && !msg.enabled && !msg.policyEnabled && savedPersonal.enabled()) {
			com.skax.davis.ui.preference.PersonalLlmManager.saveConfig(
				savedPersonal.withEnabled(false), "");
			Map<String, Object> notification = new HashMap<>();
			notification.put("source", "llm");
			notification.put("status", "normal");
			notification.put("title", "LLM 전환");
			notification.put("message", msg.message != null && !msg.message.isBlank()
				? msg.message
				: "관리자 정책으로 개인 LLM 사용이 비활성화되어 프로젝트 LLM으로 전환되었습니다.");
			com.skax.davis.ui.notification.NotificationCenter.getInstance().handlePush(notification, null);
		}

		if ("personal".equals(msg.source)) {
			fetchPersonalModelsForModelSwitcher(msg.providerType, msg.baseUrl);
		}
	}

	/** DC-1319 PersonalLlmSection.handleFetchModels() 와 동일 패턴 — 저장된 API 키로 조회. */
	private void fetchPersonalModelsForModelSwitcher(String providerType, String baseUrl) {
		if (this.modelSwitcherModelsPending || this.websocketManager == null) {
			return;
		}
		this.modelSwitcherModelsPending = true;
		String apiKey = com.skax.davis.ui.preference.PersonalLlmManager.getApiKey();
		try {
			this.websocketManager.sendLlmConfigModels(providerType, baseUrl, apiKey);
		} catch (Exception e) {
			this.modelSwitcherModelsPending = false;
			pushPersonalModelsToJs(null);
			return;
		}
		Display.getDefault().timerExec(20000, () -> {
			if (this.modelSwitcherModelsPending) {
				this.modelSwitcherModelsPending = false;
				pushPersonalModelsToJs(null);
			}
		});
	}

	private void pushPersonalModelsToJs(java.util.List<String> models) {
		if (this.browser == null || this.browser.isDisposed()) {
			return;
		}
		this.browser.execute(
			"if (typeof window.davisOnPersonalLlmModels === 'function') window.davisOnPersonalLlmModels("
				+ toJsStringArrayLiteral(models) + ");");
	}

	private static String toJsStringArrayLiteral(java.util.List<String> values) {
		if (values == null || values.isEmpty()) {
			return "[]";
		}
		StringBuilder sb = new StringBuilder("[");
		for (int i = 0; i < values.size(); i++) {
			if (i > 0) {
				sb.append(",");
			}
			sb.append("'").append(StringEscapeUtil.escapeJavaScript(values.get(i))).append("'");
		}
		sb.append("]");
		return sb.toString();
	}

	@Override
	public void clearInputArea() {
		if (inputArea != null && !inputArea.isDisposed()) {
			inputArea.setText("");
		}
		// HTML chat-input 미러도 함께 비운다 — SWT 쪽만 비우면 두 미러가 어긋나
		// 새 채팅 후 이전 초안(ESC 복원 텍스트 포함)이 화면에 그대로 남고,
		// isPromptInputBusy(SWT 기준) 판정도 실제 화면과 어긋난다.
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript(
				"var ci=document.getElementById('chat-input');"
				+ "if(ci){ci.value='';ci.style.height='auto';}"
				+ "if(typeof updateChatInputHighlight==='function'){updateChatInputHighlight();}");
		}, this.browser);
	}

	/** 대화 턴 한도 안내 — 채팅 단위 상태라 새 채팅·이력 열기·라이선스 변경에서 되돌린다. */
	private final TurnLimitNoticePolicy turnLimitNotice = new TurnLimitNoticePolicy();

	/** 헤더 아래 안내 줄에 턴 한도 안내를 띄우거나 내린다. 컨텍스트 경고 배너와 같은 자리·모양이다. */
	private void applyTurnLimitNotice(TurnUsage usage) {
		TurnLimitNoticePolicy.Notice notice = turnLimitNotice.apply(
			usage != null ? usage.getTurnCount() : null,
			usage != null ? usage.getMaxTurns() : null);
		final String js = notice == null
			? "if (typeof clearTurnLimitNotice === 'function') clearTurnLimitNotice();"
			: "if (typeof showTurnLimitNotice === 'function') showTurnLimitNotice('" + notice.kindName() + "', '"
				+ StringEscapeUtil.escapeJavaScript(notice.text()) + "');";
		SwtUtils.invokeOnDisplayThread(() -> this.browser.execute(js), this.browser);
	}

	@Override
	public void startNewChatSession() {
		chatSessionGuard.reset();
		turnLimitNotice.reset();
		logger.debug("Starting new chat session: previous chatId={}", this.chatSessionId);

		applyChatSessionId("");
		this.isChatSessionReady = false;
		// DC-1322: 새 채팅은 별개 대화 — 이전 세션의 모델 변경 비교 기준을 들고 오지 않는다.
		this.lastRenderedUserModel = null;
		// DC-1206: 이전 세션 요청 상태(pending·재시도·타이머) 정리
		resetChatSessionRequestState();
		if (this.websocketManager != null) {
			this.websocketManager.clearSession();
		}
		setInputEnabled(false);

		if (this.websocketManager != null && this.websocketManager.isConnected()) {
			this.isChatSessionRequestPending = true;
			this.chatSessionRequestStartTimeMs = System.currentTimeMillis();
			this.chatSessionRetryCount = 0;
			sendChatHistoryAdd();
			// DC-1206: 응답 유실 시 자동 복구 타이머 등록 (workspace ready 경로와 동일)
			registerChatSessionRequestTimeout();
			logger.debug("New chat session requested on existing WebSocket connection");
		} else if (this.websocketManager != null) {
			boolean connectionAttempted = this.websocketManager.connect();
			logger.debug("WebSocket reconnect requested for new chat session: {}", connectionAttempted);
		}
	}

	@Override
	public String getInputAreaText() {
		if (inputArea != null && !inputArea.isDisposed()) {
			return inputArea.getText();
		}
		return "";
	}

	@Override
	public boolean isInputEnabled() {
		return stateManager.isInputEnabled();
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
	@Override
	public boolean shouldUseNewClassWizard() {
		return USE_NEW_CLASS_WIZARD;
	}

	/**
	 * 저장된 세션 히스토리 복원
	 *
	 * @param sessionId 복원할 세션 ID
	 */
	public void loadChatSessionLocalHistory(String sessionId) {
		logger.debug("Loading chat session: {}", sessionId);

		Display.getDefault().syncExec(() -> {
			try {
				setHistoryLoading(true);
				turnLimitNotice.reset();
				// 1. 화면 클리어
				executeJavaScript("clearChat()");

				// 2. 히스토리 복원 - ChatWebSocketManager를 통해 복원
				if (websocketManager != null) {
					websocketManager.replayHistory(sessionId);

					// 3. 히스토리 복원 완료 후 코드블럭 재처리 (하이라이팅 + 버튼 추가)
					executeJavaScript("renderCode()");
					setHistoryLoading(false);

					logger.debug("Chat session loaded successfully: {}", sessionId);
				} else {
					logger.error("WebSocket manager is null, cannot load session");
				}

			} catch (Exception e) {
				logger.error("Failed to load chat session: {}", sessionId, e);
				setHistoryLoading(false);
				executeJavaScript("showNotification('히스토리 복원 실패: " +
					StringEscapeUtil.escapeJavaScript(e.getMessage()) + "', 'error')");
			}
		});
	}

	

	/**
	 * Schedule cancel button to appear after delay
	 */
	private void scheduleCancelButton() {
		if (this.stateManager.getCurrentStreamId() == null) {
			return;
		}

		// Cancel any existing timer first
		cancelButtonTimerCancel();

		final String streamIdAtSchedule = this.stateManager.getCurrentStreamId();

		// Create new timer task
		this.cancelButtonTimer = () -> {
			// Mark timer as no longer active
			this.cancelButtonTimerActive = false;

			// Only show if still the same stream and not finished
			if (streamIdAtSchedule != null && streamIdAtSchedule.equals(this.stateManager.getCurrentStreamId())) {
				showCancelButton();
			}
			// Clear timer reference after execution
			this.cancelButtonTimer = null;
		};

		// Mark timer as active
		this.cancelButtonTimerActive = true;

		// Schedule to show cancel button after CANCEL_BUTTON_DELAY (3 seconds)
		SwtUtils.invokeOnDisplayThread(() -> {
			// Double-check timer is still active before scheduling
			if (this.cancelButtonTimerActive && this.cancelButtonTimer != null) {
				Display.getDefault().timerExec((int) CANCEL_BUTTON_DELAY, this.cancelButtonTimer);
			}
		}, this.browser);
	}

	/**
	 * Cancel the scheduled cancel button timer
	 */
	@Override
	public void cancelButtonTimerCancel() {
		// Mark timer as inactive first
		this.cancelButtonTimerActive = false;

		// Only attempt to cancel if timer reference exists
		if (this.cancelButtonTimer != null) {
			final Runnable timerToCancel = this.cancelButtonTimer;
			this.cancelButtonTimer = null;

			// Cancel the timer by removing it from the display queue
			// This is safe even if the timer already executed
			SwtUtils.invokeOnDisplayThread(() -> {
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
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript("showCancelButton();");
		}, this.browser);
	}

	/**
	 * Hide cancel button from status area
	 */
	@Override
	public void hideCancelButton() {
		SwtUtils.invokeOnDisplayThread(() -> {
			executeJavaScript("hideCancelButton();");
		}, this.browser);
	}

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
	@Override
	public void showNewClassWizard(String codeContent, String charset) {
		logger.debug("Opening New Class Wizard for Java file (USE_NEW_CLASS_WIZARD=true)");

		try {
			// AI 생성 코드에서 클래스명과 패키지명 추출
			String className = CodeFileUtil.extractClassNameFromCode(codeContent);
			if (className == null || className.isEmpty()) {
				className = "NewClass";
			}
			logger.debug("Extracted class name: {}", className);

			String packageName = CodeFileUtil.extractPackageNameFromCode(codeContent);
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
					logger.debug("Successfully created Java class: {}", createdFile.getFullPath());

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
	@Override
	public void showCustomNewFileWizard(String codeContent, String charset, String extension) {
		CustomNewFileWizard wizard = new CustomNewFileWizard(codeContent, charset, extension, this);
		wizard.init(PlatformUI.getWorkbench(), getCurrentSelection());
		WizardDialog dialog = new WizardDialog(PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(), wizard);
		dialog.open();
	}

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
	
	
	
	// ChatTargetResourceRepositoryListener implementation
	@Override
	public void onResourceAdded(ChatTargetResourceItem resource) {
		Display.getDefault().syncExec(() -> {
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
		Display.getDefault().syncExec(() -> {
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
		Display.getDefault().syncExec(() -> {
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

	/**
	 * Filters out the current session from the sessions list.
	 *
	 * @param sessionsData the original sessions data (List or other)
	 * @param currentSessionId the current session ID to filter out
	 * @return filtered sessions data with current session removed
	 */
	private Object filterCurrentSession(Object sessionsData, String currentSessionId) {
		// If current session ID is null or empty, return original data
		if (currentSessionId == null || currentSessionId.trim().isEmpty()) {
			logger.debug("🔍 filterCurrentSession: currentSessionId is null or empty, returning original data");
			return sessionsData;
		}

		// If sessionsData is not a List, return it as is
		if (!(sessionsData instanceof java.util.List)) {
			logger.debug("🔍 filterCurrentSession: sessionsData is not a List, returning as is");
			return sessionsData;
		}

		@SuppressWarnings("unchecked")
		java.util.List<Object> sessionsList = (java.util.List<Object>) sessionsData;

		logger.debug("🔍 filterCurrentSession: Processing {} sessions, currentSessionId: {}",
			sessionsList.size(), currentSessionId);

		// Filter out the current session
		java.util.List<Object> filteredList = new java.util.ArrayList<>();
		for (Object session : sessionsList) {
			if (session instanceof java.util.Map) {
				@SuppressWarnings("unchecked")
				java.util.Map<String, Object> sessionMap = (java.util.Map<String, Object>) session;

				// Check various possible ID field names
				String sessionId = getSessionId(sessionMap);

				logger.debug("🔍 filterCurrentSession: Found sessionId '{}' in map with keys: {}",
					sessionId, sessionMap.keySet());

				// Only add if it's not the current session
				if (sessionId == null || !sessionId.equals(currentSessionId)) {
					filteredList.add(session);
				} else {
					logger.debug("🔍 filterCurrentSession: ✅ Filtered out current session: {}", currentSessionId);
				}
			} else {
				// If not a Map, include it (shouldn't happen, but be safe)
				logger.warn("🔍 filterCurrentSession: Session is not a Map: {}", session.getClass());
				filteredList.add(session);
			}
		}

		return filteredList;
	}

	/**
	 * Extracts session ID from a session map by checking common field names.
	 *
	 * @param sessionMap the session data map
	 * @return the session ID, or null if not found
	 */
	private String getSessionId(java.util.Map<String, Object> sessionMap) {
		// Check common field names for session ID
		String[] possibleIdFields = {"id", "chatId", "sessionId", "chat_id", "session_id"};

		for (String field : possibleIdFields) {
			Object value = sessionMap.get(field);
			if (value != null) {
				return value.toString();
			}
		}

		return null;
	}

	/**
	 * Handle auth_state response from server.
	 * state "valid" -> workspace_sync; "invalid" | "expired" -> send AUTH_REQUEST (re-authentication).
	 * On expired (JWT refresh failed), IDE must resend AUTH_REQUEST with saved license key (protocol B-3).
	 *
	 * @param response auth_state response containing authentication status
	 */
	private void handleAuthState(ChatResponse response) {
		String state = response.getState();
		String serverMessage = response.getMessage();
		String errorCode = response.getAuthErrorCode();
		String replyTo = response.getReplyTo();
		logger.debug("🔐 Auth state received: {} {} (errorCode={}, replyTo={})", state, serverMessage != null ? serverMessage : "", errorCode, replyTo);

		// AUTH_REQUIRED: 미인증 세션에서 요청 시 Runtime이 반환 → 자동 재인증 (신기능 2번)
		if (ChatResponse.AuthErrorCode.AUTH_REQUIRED.equals(errorCode)) {
			handleAuthRequired(response);
			return;
		}

		if (ChatResponse.AuthState.VALID.equals(state)) {
			// 인증 성공: auth_required 재시도 카운터 리셋
			authRequiredRetryCount.set(0);
			authFailed = false;
			authFailureDialogGate.reset();  // 에피소드 종료 — 다음 실패 시 다이얼로그 1회 재허용
			clearAuthServerRetry();
			extractAndStoreProjectId(response.getData());
			// Only proceed once per connection; server may send auth_state VALID multiple times
			if (workspaceSyncSentAfterAuth) {
				return;
			}
			logger.debug("Authentication already valid, proceeding to workspace sync");
			proceedAfterAuth();
		} else {
			if (!authServerRetry.shouldReauthenticateOnRejection()) {
				// 관리 서버 연결 실패로 재요청을 예약해 둔 상태 — 여기서 또 보내면 예약한 요청과 겹친다
				abandonRejectedWhileAuthWaiting(replyTo);
				return;
			}
			// invalid: unauthenticated / auth failed -> send auth_request
			// expired: JWT expired -> resend auth_request (reauthentication, protocol B-3)
			handleAuthRejectedRequest(replyTo);
			if (ChatResponse.AuthState.EXPIRED.equals(state)) {
				logger.debug("Token expired, re-authenticating: {}", serverMessage != null ? serverMessage : "Session token expired.");
			} else {
				logger.debug("Auth required, sending auth_request: {}", serverMessage != null ? serverMessage : "Authentication required.");
			}
			String licenseKey = DavisPreferenceUtil.getLicenseKey();
			String authRequestReqId = this.websocketManager.sendAuthRequest(licenseKey);
			logger.debug("Sent auth_request, reqId: {}", authRequestReqId);
		}
	}

	/**
	 * 인증 거부된 요청을 처리한다. Runtime 은 인증 게이트에서 처리 전에 거부하므로, 채팅 요청·
	 * 셸 명령·파일 변경은 재인증 뒤 한 번 다시 보낸다(턴 유지). 다시 보낼 수 없으면(두 번째 거부,
	 * 에이전트 질문·승인 응답, 이미 다른 요청 보류 중) 보내지 못했다고 알리고 입력을 되돌린다.
	 *
	 * @param replyTo 인증 거부 응답의 replyTo (거부된 요청의 reqId)
	 */
	private void handleAuthRejectedRequest(String replyTo) {
		if (replyTo == null || replyTo.isEmpty()) {
			return;
		}
		String rawRequest = this.websocketManager.getOutboundRequest(replyTo);
		if (rawRequest == null) {
			return;
		}
		// 재인증 뒤 workspace_sync 부터 다시 진행해 세션 상태를 복구한다 (ready 에서 보류 요청 전송)
		workspaceSyncSentAfterAuth = false;
		AuthRejectedRequest rejected = AuthRejectedRequest.of(rawRequest);
		AuthRejectionResendGate.Outcome outcome = authResendGate.onRejected(replyTo, rawRequest, rejected);
		logger.warn("인증 거부된 요청: reqId={}, handling={}, outcome={}", replyTo, rejected.getHandling(), outcome);
		switch (outcome) {
			case NOT_SENT:
				finishNotSentRequest(replyTo, rejected);
				break;
			case RETURN_TO_QUEUE:
				// 대기열 항목을 로컬 대기로 되돌린다 — 응답 거부 ack 와 같은 처리
				synchronized (queuedMessages) {
					QueuedChatMessage.applyMidTurnAck(queuedMessages, replyTo, false);
				}
				renderQueuedChipsInBrowser();
				break;
			default:
				// RESEND_AFTER_REAUTH: 턴을 유지하고 workspace ready 를 기다린다. IGNORE: 할 일 없음
				break;
		}
	}

	/** 재인증 뒤 workspace ready 에서 호출 — 보류한 거부 요청을 한 번만 다시 보낸다. */
	private void resendHeldAuthRejectedRequest() {
		AuthRejectionResendGate.Held held = authResendGate.takeForResend();
		if (held == null) {
			return;
		}
		logger.info("재인증 완료 — 인증 거부된 요청을 한 번 다시 보냄: reqId={}", held.getReqId());
		if (!this.websocketManager.resendRawMessage(held.getRawMessage())) {
			finishNotSentRequest(held.getReqId(), held.getRequest());
		}
	}

	/** 재인증 실패·연결 끊김 — 보류한 거부 요청을 버리고 보내지 못했다고 알린다. */
	private void giveUpHeldAuthResend() {
		AuthRejectionResendGate.Held dropped = authResendGate.abandon();
		if (dropped != null) {
			logger.warn("재인증 전에 실패·연결 끊김 — 인증 거부된 요청을 보내지 않음: reqId={}", dropped.getReqId());
			finishNotSentRequest(dropped.getReqId(), dropped.getRequest());
		}
	}

	/** 보내지 못한 요청 마무리 — 채팅이면 턴을 끝내고 입력을 되돌리며, 모두 안내를 표시한다. */
	private void finishNotSentRequest(String reqId, AuthRejectedRequest request) {
		switch (request.getHandling()) {
			case CHAT_TURN:
				endChatTurnRejectedByAuth(reqId, request.getPromptText());
				break;
			case USER_ACTION:
				completeRunAndSend(reqId);
				break;
			case HIL_RESPONSE:
				break;
			default:
				return;
		}
		appendNotifyMessage(NotifyMessage.Type.WARNING, "요청을 보내지 못했습니다", AuthRejectedRequest.NOT_SENT_NOTICE);
	}

	/**
	 * 인증 거부로 시작되지 못한 채팅 턴을 끝낸다. 응답이 오지 않으므로 여기서 처리 중 상태·스피너를
	 * 정리하고, 대기열 입력과 보낸 입력 내용을 입력창에 되돌린다 (대기열 → 보낸 입력 순으로 앞에 붙어
	 * 최종 순서는 보낸 입력, 대기열 입력, 기존 입력).
	 *
	 * <p>처리 중인 턴이 곧 거부된 요청이다 — 처리 중 새 입력은 대기열·즉시 전송으로 가므로 일반
	 * 채팅 요청이 두 개 진행될 수 없다. reqId 로 대조하지 않는 이유는, 거부 응답이 전송 직후
	 * currentReqId 가 확정되기 전에 도착할 수 있어서다.</p>
	 */
	private void endChatTurnRejectedByAuth(String rejectedReqId, String promptText) {
		if (this.isProcessingMessage) {
			this.isProcessingMessage = false;
			this.stateManager.clearCurrentStreamId();
			cancelButtonTimerCancel();
			hideCancelButton();
			final String aiMessageId = StringEscapeUtil.escapeJavaScript(rejectedReqId) + "_ai";
			SwtUtils.invokeOnDisplayThread(() -> {
				if (this.browser != null && !this.browser.isDisposed()) {
					this.browser.execute("window.davisSetMode('idle');");
					this.browser.execute("markStreamInterrupted('" + aiMessageId + "');");
				}
			}, this.browser);
			setInputEnabled(true);
			restoreQueuedMessagesToInput();
		}
		restoreTextToInput(promptText);
	}

	/**
	 * Handle AUTH_REQUIRED response: 미인증 세션에서 요청 시 자동 재인증 (신기능 2번)
	 * 최대 3회 재시도, 초과 시 사용자에게 에러 표시
	 */
	private void handleAuthRequired(ChatResponse response) {
		if (!authServerRetry.shouldReauthenticateOnRejection()) {
			// 대기 전에 나간 요청의 반려 — 재요청은 예약해 둔 것이 맡고 시도 횟수에도 넣지 않는다
			abandonRejectedWhileAuthWaiting(response.getReplyTo());
			return;
		}
		handleAuthRejectedRequest(response.getReplyTo());
		if (authRequiredRetryCount.get() >= MAX_AUTH_REQUIRED_RETRIES) {
			logger.warn("AUTH_REQUIRED retry limit reached ({}), showing failure", MAX_AUTH_REQUIRED_RETRIES);
			authRequiredRetryCount.set(0);
			showAuthFailureAndOpenSettings("인증이 반복적으로 실패했습니다. 라이선스 키를 확인해주세요.");
			return;
		}
		authRequiredRetryCount.incrementAndGet();
		logger.debug("AUTH_REQUIRED received, auto re-authenticating (attempt {}/{})",
			authRequiredRetryCount.get(), MAX_AUTH_REQUIRED_RETRIES);

		// 백그라운드 재인증 (UI 표시 없음)
		String licenseKey = DavisPreferenceUtil.getLicenseKey();
		if (licenseKey != null && !licenseKey.trim().isEmpty()) {
			this.websocketManager.sendAuthRequest(licenseKey);
		} else {
			logger.warn("No license key available for auto re-authentication");
			authRequiredRetryCount.set(0);
			showAuthFailureAndOpenSettings("라이선스 키가 설정되지 않았습니다.");
		}
	}

	/**
	 * Handle auth_request response from server
	 *
	 * @param response auth_request response containing authentication result
	 */
	private void handleAuthRequest(ChatResponse response) {
		String state = response.getState();
		String message = response.getMessage();
		logger.debug("🔐 Auth request result: {}", state);

		if (ChatResponse.AuthState.VALID.equals(state)) {
			// 인증 성공: 플래그 리셋
			authRequiredRetryCount.set(0);
			authFailed = false;
			authFailureDialogGate.reset();  // 에피소드 종료 — 다음 실패 시 다이얼로그 1회 재허용
			clearAuthServerRetry();
			extractAndStoreProjectId(response.getData());
			// Only proceed once per connection; server may send auth_request VALID multiple times
			if (workspaceSyncSentAfterAuth) {
				return;
			}
			logger.debug("Authentication successful, proceeding to workspace sync");
			proceedAfterAuth();
		} else {
			// 인증 실패 -> 에러 코드별 처리
			String errorCode = response.getAuthErrorCode();
			logger.warn("Authentication failed: {} (errorCode={})", message, errorCode);
			handleAuthFailureByErrorCode(errorCode, message);
		}
	}

	/**
	 * chat/interrupt_expired — Runtime 이 응답 없이 끝낸 확인 요청(시간 초과 자동 거부, 새 입력이
	 * 대기를 대체)의 카드·대기열 항목·대기 id 를 그 id 만 응답 없이 닫는다. 다른 id 의 카드는 둔다.
	 * 히스토리 재생 중 프레임과 다른 대화의 프레임은 무시한다(다른 확인 요청 프레임과 같은 가드).
	 */
	private void handleInterruptExpired(ChatResponse response) {
		if (!ExpiredInterruptPolicy.applies(isHistoryLoading, this.chatSessionId, response.getChatId())) {
			return;
		}
		java.util.List<String> ids = ExpiredInterruptPolicy.interruptIds(response.getData());
		if (ids.isEmpty()) {
			return;
		}
		logger.info("interrupt_expired ids={} reason={} — 카드 응답 없이 닫음", ids,
			response.getData() != null ? response.getData().get("reason") : null);
		// 사용자가 이 알림 직전에 답했으면 Runtime 은 그 응답에 INTERRUPT_NOT_PENDING 을 보낸다 — 그때 턴을
		// 끝내지 않도록 기억한다(ERROR 분기가 꺼내 쓴다).
		runtimeExpiredInterruptIds.addAll(ids);
		dismissExpiredInterrupts(ids, response.getChatId() != null ? response.getChatId() : "");
	}

	/** 끝난 확인 요청 id 를 대기 목록에서 지우고 웹뷰의 같은 id 카드·대기열 항목을 응답 없이 닫는다. */
	private void dismissExpiredInterrupts(java.util.List<String> ids, String chatId) {
		if (this.websocketManager != null) {
			this.websocketManager.expireInterrupts(ids);
		}
		final String idsJson;
		try {
			idsJson = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(ids);
		} catch (Exception e) {
			logger.warn("interrupt_expired ids 직렬화 실패 — 카드 정리 건너뜀", e);
			return;
		}
		final String safeIdsJson = StringEscapeUtil.escapeJavaScript(idsJson);
		final String safeChatId = StringEscapeUtil.escapeJavaScript(chatId);
		SwtUtils.invokeOnDisplayThread(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("if (typeof window.davisDismissExpiredHil === 'function') window.davisDismissExpiredHil(JSON.parse('"
					+ safeIdsJson + "'), '" + safeChatId + "');");
			}
		}, this.browser);
	}

	/**
	 * HIL user_question — injects showUserQuestion() into the browser.
	 *
	 * data map fields: questionId (String), question (String), options (List, nullable)
	 * JS responds via davisUserAnswer(questionId, answer) → UserAnswerFunction.
	 */
	@SuppressWarnings("unchecked")
	private void handleUserQuestion(ChatResponse response) {
		// DC-2648: 재생된(끝난) 요청은 창을 띄우지도 응답하지도 않는다 — 대기 중인 요청은 Runtime 이 다시 보낸다
		if (ReplayedInterruptPolicy.isReplayed(isHistoryLoading, response.getData())) {
			logger.debug("DC-631 user_question: replayed — no card, no response");
			return;
		}

		java.util.Map<String, Object> data = response.getData();
		logger.info("DC-631 user_question received — data={}", data);

		if (data == null) {
			logger.warn("DC-631 user_question: data is null, ignoring");
			return;
		}

		// Runtime(Python)은 snake_case(question_id) 또는 camelCase(questionId)로 전송 가능
		Object qIdObj = data.get("questionId");
		if (qIdObj == null) qIdObj = data.get("question_id");
		String questionId = qIdObj != null ? qIdObj.toString() : null;

		// 질문 텍스트: ChatResponse.message 또는 data의 question/text 필드
		String question = response.getMessage();
		if (question == null || question.isEmpty()) {
			Object qObj = data.get("question");
			if (qObj == null) qObj = data.get("text");
			if (qObj != null) question = qObj.toString();
		}

		if (questionId == null || questionId.isEmpty()) {
			logger.warn("DC-631 user_question: questionId missing in data keys={}", data.keySet());
			return;
		}

		if (!getWebSocketManager().handleUserQuestionIncoming(questionId)) {
			return;
		}

		// Build options JSON array (null → JS null)
		String optionsJson = "null";
		Object optObj = data.get("options");
		if (optObj instanceof java.util.List) {
			try {
				optionsJson = new com.fasterxml.jackson.databind.ObjectMapper()
						.writeValueAsString(optObj);
			} catch (Exception e) {
				logger.warn("DC-631 user_question: failed to serialize options", e);
			}
		}

		logger.info("DC-631 user_question — id={} question={} options={}", questionId, question, optionsJson);

		String turnReqId = response.getReplyTo() != null ? response.getReplyTo() : "";
		final String safeId      = StringEscapeUtil.escapeJavaScript(questionId);
		final String safeQuestion = StringEscapeUtil.escapeJavaScript(question != null ? question : "");
		final String safeOptions  = optionsJson;
		final String safeChatId   = StringEscapeUtil.escapeJavaScript(
				response.getChatId() != null ? response.getChatId() : "");
		final String safeTurnReqId = StringEscapeUtil.escapeJavaScript(turnReqId);

		SwtUtils.invokeOnDisplayThread(() -> {
			if (isHistoryLoading) {
				return;
			}
			if (this.browser != null && !this.browser.isDisposed()) {
				String js = "showUserQuestion('" + safeId + "', '" + safeQuestion + "', " + safeOptions + ", '" + safeChatId + "', '" + safeTurnReqId + "');";
				logger.info("DC-631 executing JS: {}", js);
				this.browser.execute(js);
			}
		}, this.browser);
	}

	/**
	 * Tool approval — injects showToolApproval() into the browser.
	 * JS responds via davisToolApprovalResponse(requestId, approved, chatId) → ToolApprovalResponseFunction.
	 */
	private void handleToolApprovalRequest(ChatResponse response) {
		// DC-2648: 재생된(끝난) 요청은 창을 띄우지도 응답하지도 않는다 — 대기 중인 요청은 Runtime 이 다시 보낸다
		if (ReplayedInterruptPolicy.isReplayed(isHistoryLoading, response.getData())) {
			logger.debug("tool_approval_request: replayed — no card, no response");
			return;
		}

		java.util.Map<String, Object> data = response.getData();
		if (data == null) {
			logger.warn("tool_approval_request: data is null, ignoring");
			return;
		}

		String requestId = data.get("requestId") != null ? data.get("requestId").toString() : null;
		String toolName  = data.get("toolName")  != null ? data.get("toolName").toString()  : "unknown";
		String reason    = data.get("reason")    != null ? data.get("reason").toString()    : "";
		// ADR-026: 표시 메타 (Optional — 구 Runtime 은 미전송, 빈 문자열 → JS fallback)
		String displayName = data.get("displayName") != null ? data.get("displayName").toString() : "";
		String primaryText = data.get("primaryText") != null ? data.get("primaryText").toString() : "";
		String chatId    = response.getChatId()  != null ? response.getChatId()             : "";
		String turnReqId = response.getReplyTo() != null ? response.getReplyTo() : "";

		if (requestId == null || requestId.isEmpty()) {
			logger.warn("tool_approval_request: requestId missing");
			return;
		}

		if (!getWebSocketManager().handleToolApprovalIncoming(requestId, toolName, chatId, turnReqId)) {
			return;
		}

		// Run & Send to AI 도 일반 AI 도구 호출과 동일하게 HIL 모달(이번만/세션/항상)을 표시한다.
		// VSCode: tool mode ask → requiresRuntimeApproval:true → Runtime이 tool_approval_request 전송
		//         → HIL 모달 표시 (PreValidationApprover 팝업 없음, 단 HIL 모달은 있음)
		// 과거 자동 승인 블록은 삭제: 사용자가 "이 세션 동안" 선택 시 Runtime이 알아서 억제함

		String argsJson = "null";
		Object argsObj = data.get("args");
		if (argsObj != null) {
			try {
				argsJson = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(argsObj);
			} catch (Exception e) {
				argsJson = "{}";
			}
		}

		final String safeId       = StringEscapeUtil.escapeJavaScript(requestId);
		final String safeToolName = StringEscapeUtil.escapeJavaScript(toolName);
		final String safeReason   = StringEscapeUtil.escapeJavaScript(reason);
		final String safeArgs     = argsJson;
		final String safeChatId   = StringEscapeUtil.escapeJavaScript(chatId);
		final String safeTurnReqId = StringEscapeUtil.escapeJavaScript(turnReqId);
		final String safeDisplayName = StringEscapeUtil.escapeJavaScript(displayName);
		final String safePrimaryText = StringEscapeUtil.escapeJavaScript(primaryText);
        String writeAccessJson = "null";
        if (data.get("writeAccess") instanceof java.util.Map) {
            try {
                writeAccessJson = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(data.get("writeAccess"));
            } catch (Exception ignored) {
                getWebSocketManager().sendToolApprovalResponse(requestId, false, "변경 정보를 표시할 수 없습니다", chatId, turnReqId);
                return;
            }
        }
        final String safeWriteAccess = writeAccessJson;
        final boolean externalRead = data.get("readAccess") instanceof java.util.Map;
        final boolean persistRead = externalRead && Boolean.TRUE.equals(
                ((java.util.Map<?, ?>) data.get("readAccess")).get("allowPersistent"));

		logger.info("tool_approval_request — id={} toolName={}", requestId, toolName);

		SwtUtils.invokeOnDisplayThread(() -> {
			if (isHistoryLoading) {
				return;
			}
			if (this.browser != null && !this.browser.isDisposed()) {
				String js = "showToolApproval('" + safeId + "', '" + safeToolName + "', "
						+ safeArgs + ", '" + safeReason + "', '" + safeChatId + "', '" + safeTurnReqId + "', '"
						+ safeDisplayName + "', '" + safePrimaryText + "', " + externalRead + ", " + persistRead + ", " + safeWriteAccess + ");";
				this.browser.execute(js);
			}
		}, this.browser);
	}

	/**
	 * DC-776 Plan approval — injects showPlanApproval() into the browser.
	 * JS responds via dPlanApprovalResponse(planId, approved, comment, chatId) → PlanApprovalResponseFunction.
	 */
	private void handlePlanApproval(ChatResponse response) {
		// DC-2648: 재생된(끝난) 요청은 창을 띄우지도 응답하지도 않는다 — 대기 중인 요청은 Runtime 이 다시 보낸다
		if (ReplayedInterruptPolicy.isReplayed(isHistoryLoading, response.getData())) {
			logger.debug("plan_approval: replayed — no card, no response");
			return;
		}

		java.util.Map<String, Object> data = response.getData();
		if (data == null) {
			logger.warn("plan_approval: data is null, ignoring");
			return;
		}

		String planId    = data.get("planId")   != null ? data.get("planId").toString()   : null;
		String rawSummary = response.getMessage() != null ? response.getMessage()          : "";
		// flexmark으로 마크다운 → HTML 변환 (기존 채팅 메시지와 동일 렌더링 경로)
		String summaryHtml = com.skax.davis.ui.chat.markdown.FlexmarkParser.getInstance().parseToHtml(rawSummary);
		String chatId    = response.getChatId()  != null ? response.getChatId()            : "";
		String turnReqId = response.getReplyTo() != null ? response.getReplyTo()           : "";

		if (planId == null || planId.isEmpty()) {
			logger.warn("plan_approval: planId missing");
			return;
		}

		if (!getWebSocketManager().handlePlanApprovalIncoming(planId)) {
			return;
		}

		final String safePlanId      = StringEscapeUtil.escapeJavaScript(planId);
		final String safeSummaryHtml = StringEscapeUtil.escapeJavaScript(summaryHtml);
		final String safeChatId      = StringEscapeUtil.escapeJavaScript(chatId);
		final String safeTurnReqId   = StringEscapeUtil.escapeJavaScript(turnReqId);

		logger.info("plan_approval — id={}", planId);

		SwtUtils.invokeOnDisplayThread(() -> {
			if (isHistoryLoading) return;
			if (this.browser != null && !this.browser.isDisposed()) {
				String js = "showPlanApproval('" + safePlanId + "', '" + safeSummaryHtml
						+ "', '" + safeChatId + "', '" + safeTurnReqId + "');";
				this.browser.execute(js);
			}
		}, this.browser);
	}

	/**
	 * 인증 에러 코드별 분기 처리 (신기능 1번: Backend 에러 코드 분리)
	 */
	private void handleAuthFailureByErrorCode(String errorCode, String message) {
		// 재인증 실패 — 보류한 거부 요청은 보내지 않는다
		giveUpHeldAuthResend();

		if (ChatResponse.AuthErrorCode.AUTH_SERVER_UNAVAILABLE.equals(errorCode)) {
			// 관리 서버에 닿지 못한 일시 장애 — 연결을 유지한 채 인증을 다시 요청한다.
			// 팝업·설정 창은 띄우지 않고 상태 표시만 "인증 대기"로 바꾼다(AUTH_FAILED 핀도 걸지 않는다).
			long delayMs = authServerRetry.onServerUnavailable();
			if (this.websocketManager != null) {
				this.websocketManager.setAuthWaiting(true, raw -> showCommandWarning(AuthServerRetry.NOT_SENT_NOTICE));
			}
			logger.warn("관리 서버 연결 실패로 인증 안 됨 — {}초 뒤 인증 재요청", delayMs / 1000);
			refreshRuntimeStatus();
		} else {
			// 인증 실패 플래그 설정 → RuntimeStatusPoller가 상태를 덮어쓰지 않도록 함
			this.authFailed = true;
			clearAuthServerRetry();
			// AUTH_INVALID_KEY, AUTH_KEY_EXPIRED, AUTH_DEVICE_LIMIT — 설정 다이얼로그 자동 열기
			String displayMessage;
			if (ChatResponse.AuthErrorCode.AUTH_INVALID_KEY.equals(errorCode)) {
				displayMessage = "유효하지 않은 라이선스 키입니다.";
			} else if (ChatResponse.AuthErrorCode.AUTH_KEY_EXPIRED.equals(errorCode)) {
				displayMessage = "라이선스 키가 만료되었습니다.";
			} else if (ChatResponse.AuthErrorCode.AUTH_DEVICE_LIMIT.equals(errorCode)) {
				displayMessage = "등록 가능한 디바이스 수를 초과했습니다.";
			} else {
				displayMessage = message != null ? message : "인증에 실패했습니다.";
			}
			SwtUtils.invokeOnDisplayThread(() -> {
				if (this.browser != null && !this.browser.isDisposed()) {
					updateRuntimeStatusUI(RuntimeStatus.AUTH_FAILED, null, null, displayMessage);
				}
			}, this.browser);
			showAuthFailureAndOpenSettings(displayMessage);
		}
	}

	/** 예약 시각에 스케줄러 스레드에서 호출된다. 연결이 끊겼으면 보내지 않는다(끊김 처리가 예약을 정리한다). */
	private void sendScheduledAuthRetry() {
		if (this.websocketManager == null || !this.websocketManager.isConnected()) {
			return;
		}
		this.websocketManager.sendAuthRequest(DavisPreferenceUtil.getLicenseKey());
	}

	/** 인증 대기를 끝낸다. 대기 중이었으면 상태 표시를 다시 그린다. */
	private void clearAuthServerRetry() {
		boolean wasWaiting = authServerRetry.clear();
		if (this.websocketManager != null) {
			this.websocketManager.setAuthWaiting(false, null);
		}
		if (wasWaiting) {
			refreshRuntimeStatus();
		}
	}

	/** 대기 중 도착한 인증 반려 — 반려된 요청은 다시 보내지 않고 알린다(입력 복원). */
	private void abandonRejectedWhileAuthWaiting(String replyTo) {
		handleAuthRejectedRequest(replyTo);
		giveUpHeldAuthResend();
	}

	/** 상태 표시 갱신 — 폴러가 백그라운드에서 판정한 뒤 display thread 에서 그린다. */
	private void refreshRuntimeStatus() {
		if (runtimeStatusPoller != null) {
			runtimeStatusPoller.forceUpdate();
		}
	}

	/**
	 * Preference 다이얼로그가 이미 열려있는지 확인 (이중 오픈 방지용)
	 */
	private boolean isPreferenceDialogAlreadyOpen() {
		for (org.eclipse.swt.widgets.Shell s : Display.getDefault().getShells()) {
			if (s.getData() instanceof org.eclipse.jface.preference.PreferenceDialog) {
				return true;
			}
		}
		return false;
	}

	/**
	 * 인증 실패 메시지 표시 + 설정 다이얼로그 자동 열기.
	 * 에피소드(인증 실패 시작 ~ 성공/핀 해제)당 1회만 연다 — 반복 실패로 큐에 쌓인
	 * 핸들러가 설정 창을 닫는 순간 재오픈하는 루프 방지. 반복 실패 표시는
	 * 상태 UI(AUTH_FAILED + settings 버튼)에 위임한다.
	 */
	private void showAuthFailureAndOpenSettings(String message) {
		// 인증 최종 실패(재시도 한도·키 없음 포함) — 보류한 거부 요청은 보내지 않는다. 게이트와 무관하게 매번 수행.
		giveUpHeldAuthResend();
		SwtUtils.invokeOnDisplayThread(() -> {
			try {
				// 판정·마킹은 display thread 실행 시점(모달 open 직전)에 해야
				// 큐에 누적된 핸들러들이 스킵된다.
				if (!authFailureDialogGate.shouldShowDialog()) {
					return;
				}
				MessageDialog.openError(
					PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
					"인증 실패",
					message + "\n\n설정에서 라이선스 키를 확인해주세요.");

				if (isPreferenceDialogAlreadyOpen()) {
					return;
				}

				org.eclipse.jface.preference.PreferenceDialog prefDialog =
					new org.eclipse.jface.preference.PreferenceDialog(
						PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
						PlatformUI.getWorkbench().getPreferenceManager());
				prefDialog.setSelectedNode("com.skax.davis.ui.preference.DavisPreferencePage");
				prefDialog.open();
			} catch (Exception e) {
				logger.error("Failed to open settings dialog after auth failure", e);
			}
		}, this.browser);
	}

	@SuppressWarnings("unchecked")
	private void extractAndStoreProjectId(java.util.Map<String, Object> data) {
		try {
			if (data == null) return;
			Object authInfoObj = data.get("authInfo");
			if (authInfoObj instanceof java.util.Map) {
				Object pid = ((java.util.Map<String, Object>) authInfoObj).get("project_id");
				if (pid instanceof Number) {
					com.skax.davis.runtime.RuntimeManager.getInstance().setProjectId(((Number) pid).intValue());
					logger.debug("project_id 저장: {}", pid);
					this.authProjectIdForImage = ((Number) pid).intValue();
					pushImageSupportStateToJs();
				}
			}
		} catch (Exception e) {
			logger.debug("project_id extraction skipped: {}", e.getMessage());
		}
	}

	/**
	 * Proceed to workspace sync after successful authentication.
	 * Only sends once per connection (guard: workspaceSyncSentAfterAuth).
	 */
	private void proceedAfterAuth() {
		if (workspaceSyncSentAfterAuth) {
			return;
		}
		workspaceSyncSentAfterAuth = true;
		// 재인증 성공 — 이어지는 workspace ready 에서 보류한 거부 요청을 보낼 수 있다
		authResendGate.onReauthenticated();

		logger.debug("🔓 Authentication successful, proceeding to workspace sync");

		// History 버튼 보이기
		SwtUtils.invokeOnDisplayThread(() -> {
			if (this.browser != null && !this.browser.isDisposed()) {
				this.browser.execute("setHistoryButtonVisible(true);");
				logger.debug("History button set to visible after auth");
				// 이 연결의 Runtime 기준으로 버전 안내를 다시 계산한다 — 버전을 바꾼 뒤 옛 안내가 남지 않게
				this.browser.execute("if (typeof davisOnRuntimeReady === 'function') davisOnRuntimeReady();");
			}
		}, this.browser);

		// Workspace sync 진행
		String workspaceSyncReqId = this.websocketManager.sendWorkspaceSync();
		logger.debug("Sent workspace sync after auth, reqId: {}", workspaceSyncReqId);
		// DC-777: 인증 후 현재 worktree 상태 동기화 (상태바)
		this.websocketManager.sendWorktreeStatus();
		// 세션 루프 목록 동기화 — 재연결 후 활성 루프 패널 복원. 반드시 인증 완료 후여야
		// 한다: 연결 직후(인증 전) kind=loop 발신은 Runtime 인증 게이트의 AUTH_REQUIRED
		// 응답을 유발해 재인증 카운터가 누적되고 인증 실패 오탐 토스트가 뜬다.
		this.websocketManager.sendLoopList();
		// 백그라운드 잡 목록 동기화 — 같은 인증 게이트. Runtime 의 재접속 catch-up
		// (workspace ready 직후 replyTo 없는 job_list push)과 별개로 IDE 측에서도 1회 요청한다.
		// 뷰 재오픈(새 ChatContentView 가 기존 연결에 붙는 경우)의 패널 복원도 이 요청이 담당한다.
		this.websocketManager.sendJobList();
		// DC-1322/DC-2432: 인증 완료 후 로컬에 저장된 개인 LLM 설정을 Runtime에 1회 전송.
		// 연결 직후(인증 전)에 보내면 online+미인증 세션 거부에 걸려 개인 LLM이 적용되지
		// 않는다. workspaceSyncSentAfterAuth 게이트로 연결당 1회(재인증 재진입 차단).
		// 이 메서드는 WebSocket 수신 스레드에서 실행된다 — 여기에서 예외가 나가면 아래
		// 상태 조회·MCP 복구까지 멈추므로(채팅 "Agent 응답 처리 중 에러") 반드시 잡아 준다.
		try {
			syncPersonalLlmConfigOnConnect();
		} catch (Exception e) {
			logger.warn("personal LLM sync after auth failed: {}", e.getMessage(), e);
		}
		// DC-1322: 인증 후 채팅 모델 스위처 소스(개인/프로젝트)·허용 목록 최신화
		requestLlmConfigStatusForModelSwitcher();
		// 개인 원격 MCP OAuth 세션 복구 — 인증 완료 후 연결당 1회. 연결 직후(인증 전)에 보내면
		// 세션에 project_id 가 없어 정책 검증에서 거부된다. 응답 수신·토큰 저장은 설정 화면과
		// 무관하게 PersonalMcpOAuthRestoreService 가 플러그인 수명 동안 담당한다.
		PersonalMcpOAuthRestoreService.restoreAfterAuth(this.websocketManager);
	}

	/**
	 * Show authentication failure dialog and disconnect
	 *
	 * @param message failure message from server
	 */
	private void showAuthFailureAndDisconnect(String message) {
		Display.getDefault().asyncExec(() -> {
			org.eclipse.swt.graphics.Image dialogImage = null;
			try {
				String dialogMessage = message != null ? message : "API Key 인증에 실패했습니다.\n설정에서 올바른 API Key를 입력해주세요.";

				// Load DAVIS Code icon for dialog title
				ImageDescriptor imageDescriptor = AbstractUIPlugin.imageDescriptorFromPlugin(
						DavisCodeUI.PLUGIN_ID,
						"icons/chat/icon_logo_daviscode.png"
					);
				if (imageDescriptor != null) {
					dialogImage = imageDescriptor.createImage();
				}

				MessageDialog dialog = new MessageDialog(
					PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
					"Authentication Failed",
					dialogImage,
					dialogMessage,
					MessageDialog.ERROR,
					new String[] {"Open Settings", "Close"},
					0
				);

				int result = dialog.open();

				if (result == 0) { // Open Settings button clicked
					try {
						org.eclipse.jface.preference.PreferenceDialog prefDialog = new org.eclipse.jface.preference.PreferenceDialog(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							PlatformUI.getWorkbench().getPreferenceManager());
						prefDialog.setSelectedNode("com.skax.davis.ui.preference.DavisPreferencePage");
						prefDialog.open();
						logger.debug("Settings dialog opened from auth failure dialog");
					} catch (Exception e) {
						logger.error("Failed to open settings dialog from auth failure", e);
					}
				}

				logger.debug("Authentication failure dialog shown to user");
			} catch (Exception e) {
				logger.error("Failed to show authentication failure dialog", e);
			} finally {
				// Dispose image resource
				if (dialogImage != null && !dialogImage.isDisposed()) {
					dialogImage.dispose();
				}
			}
		});

		// 연결 종료
		logger.debug("Disconnecting due to authentication failure");
		this.websocketManager.disconnect();
	}
	
	
	public String escapeAndConvertUserMessage(String text) {
	      // 1. 먼저 HTML 특수문자 이스케이프
	      text = text.replace("&", "&amp;")
	                 .replace("<", "&lt;")
	                 .replace(">", "&gt;");

	      // 2. 그 다음 개행을 <br/>로 변환
	      text = text.replaceAll("\\r?\\n", "<br/>");

	      return text;
	  }
	
	public String getChatSessionsAsJson() {
		// TODO Auto-generated method stub
		return null;
	}

	@Override
	public void setHistoryLoading(boolean flag) {
		this.isHistoryLoading = flag;
		if (flag) {
			this.lastConfirmedPosition = 0;
			this.lastRenderedAiMessageId = null;
			this.lastUpdateTime = 0;
			// DC-1322: 다른 대화를 불러오는 시점 — 모델 변경 비교 기준을 이 대화의 재생분부터 새로 쌓는다.
			this.lastRenderedUserModel = null;
			// 직전 라이브 세션의 취소 상태(streamCancelled 등)가 남아 replay 메시지를
			// 드롭시키지 않도록 세션 전환 시점에 리셋 (미리셋 시 본문·턴 헤더 미표시, 입력 잠금 고착)
			clearStreamLaneTracking();
			clearSubTaskStreamState();
			// 이전 대화의 대기 기록을 응답 없이 지운다 — 남기면 이 대화로 돌아왔을 때 Runtime 이 다시 보낸
			// 같은 id 의 대기 요청을 중복으로 버려 창이 뜨지 않는다 (DC-2648).
			if (this.websocketManager != null) {
				this.websocketManager.forgetAllInterrupts();
			}
			scheduleHistoryReplayFallback();
		} else {
			cancelHistoryReplayFallback();
		}
		SwtUtils.invokeOnDisplayThread(() -> {
			if (this.browser == null || this.browser.isDisposed()) {
				return;
			}
			this.browser.execute(
				"if (typeof setHistoryLoading === 'function') setHistoryLoading(" + flag + ");");
			if (flag) {
				this.browser.execute("dismissUserQuestion();");
				this.browser.execute(
					"if (typeof dismissToolApproval === 'function') dismissToolApproval();");
				this.browser.execute(
					"if (typeof dismissPlanApproval === 'function') dismissPlanApproval();");
			}
		}, this.browser);
	}

	// ================================================================================
	// Runtime Status Poller
	// ================================================================================

	/**
	 * Polls runtime status and updates ChatView status display.
	 * Provides real-time runtime state information with action buttons.
	 *
	 * Polling strategy:
	 * - RUNNING: No polling, rely on WebSocket connection status
	 * - STARTING/STOPPING/RESTARTING: Poll every 1 second (fast state transitions)
	 * - STOPPED/UNKNOWN: Poll every 10 seconds (detect external changes)
	 */
	private class RuntimeStatusPoller {
		private static final int FAST_POLL_INTERVAL_MS = 1000;   // For transitional states
		private static final int SLOW_POLL_INTERVAL_MS = 10000;  // For stable states
		private volatile boolean disposed = false;
		private Runnable statusUpdateRunnable;

		// Current status info
		private RuntimeStatus currentStatus = RuntimeStatus.UNKNOWN;
		private String llmProvider = null;
		private String llmModel = null;
		private String llmError = null;

		// [이관국 임시] health ERROR 유예 카운터
		// 사유: Runtime Graph 컴파일 중(약 9초) /health 응답 불가 → IDE에 "오류" 표시됨
		// Runtime에서 project_context_ready 값을 /health에 제공하면 이 임시 로직 제거 예정
		private static final int HEALTH_ERROR_GRACE_COUNT = 40;
		private int healthErrorCount = 0;

		public void start() {
			logger.debug("RuntimeStatusPoller starting for session: {}", csid);

			// Initial update
			new Thread(this::updateStatus, "ChatView-RuntimeStatus-Init").start();

			// Schedule next poll
			scheduleNextPoll();
		}

		private void scheduleNextPoll() {
			if (disposed || browser == null || browser.isDisposed()) return;

			int interval = getPollingInterval();
			if (interval <= 0) {
				// RUNNING state with WebSocket connected - no polling needed
				// Will be triggered by forceUpdate() on connection status change
				logger.debug("Skipping poll scheduling - relying on WebSocket for RUNNING state");
				return;
			}

			statusUpdateRunnable = new Runnable() {
				@Override
				public void run() {
					if (disposed) return;

					new Thread(RuntimeStatusPoller.this::updateStatus, "ChatView-RuntimeStatus-Poll").start();

					// Schedule next poll with dynamic interval
					scheduleNextPoll();
				}
			};

			Display.getDefault().timerExec(interval, statusUpdateRunnable);
		}

		private int getPollingInterval() {
			// For RUNNING state, check WebSocket connection
			if (currentStatus == RuntimeStatus.RUNNING) {
				boolean wsConnected = websocketManager != null && websocketManager.isConnected();
				if (wsConnected) {
					// WebSocket connected - no need to poll, connection status provides real-time info
					return 0;
				}
				// WebSocket not connected but status is RUNNING - poll to detect changes
				return FAST_POLL_INTERVAL_MS;
			}

			// Transitional states - poll frequently
			if (currentStatus == RuntimeStatus.STARTING ||
				currentStatus == RuntimeStatus.STOPPING ||
				currentStatus == RuntimeStatus.RESTARTING ||
				currentStatus == RuntimeStatus.CONFIGURING) {
				return FAST_POLL_INTERVAL_MS;
			}

			// Stable states (STOPPED, UNKNOWN, etc.) - poll slowly
			return SLOW_POLL_INTERVAL_MS;
		}

		public void stop() {
			logger.debug("RuntimeStatusPoller stopping for session: {}", csid);
			disposed = true;
			if (statusUpdateRunnable != null) {
				Display.getDefault().timerExec(-1, statusUpdateRunnable);
			}
		}

		public void forceUpdate() {
			new Thread(() -> {
				updateStatus();
				// Re-schedule polling after force update (state might have changed)
				SwtUtils.invokeOnDisplayThread(this::scheduleNextPoll, browser);
			}, "ChatView-RuntimeStatus-Force").start();
		}

		private void updateStatus() {
			if (disposed) return;

			RuntimeManager manager = RuntimeManager.getInstance();
			RuntimeHealthSnapshot snapshot = runtimeStatusEvaluator.determineStatus(manager);
			RuntimeStatus newStatus = snapshot.getStatus();

			// 채택(adopted) 런타임 사망 감지: 프로세스 핸들 없이 붙은 런타임이 죽으면
			// 내부 status가 RUNNING에 잔류해 evaluator가 ERROR를 반환하고, ERROR는
			// 핀 해제 조건(STOPPED/NOT_INSTALLED)이 아니라 "인증 실패" 고착이 재현된다.
			// ERROR + 핀 상태에서 health 사망을 이중 확인한 뒤 내부 status를
			// STOPPED로 down-sync하고 재판정 — 이후 기존 게이트가 자연스럽게 핀을 푼다.
			// (관리 핸들 생존 여부는 maybeMarkStoppedWhenRunningButHealthDown 내부에서
			// AdoptedRuntimeDownSyncPolicy로 재검증된다. 핸들이 죽은 경우는 위
			// determineStatus 안의 getStatus() 자체 복구가 이미 STOPPED로 내렸으므로,
			// 여기 도달한 ERROR+RUNNING은 채택 런타임 케이스다.)
			if (authFailed && newStatus == RuntimeStatus.ERROR
					&& manager.isInternalMode()
					&& manager.getStatus() == RuntimeManager.RuntimeStatus.RUNNING
					&& confirmRuntimeDeadByHealth(manager)
					&& manager.maybeMarkStoppedWhenRunningButHealthDown()) {
				snapshot = runtimeStatusEvaluator.determineStatus(manager);
				newStatus = snapshot.getStatus();
			}

			// 인증 실패 핀: 런타임이 살아있는 동안은 폴러가 상태를 덮어쓰지 않음
			// (잘못된 키로 무한 재인증 방지). 단, 런타임 부재(STOPPED/NOT_INSTALLED)가
			// 확인되면 핀을 해제하고 실제 상태를 표시 — 죽은 런타임에 인증 실패
			// 컨텍스트는 무의미하고, 해제하지 않으면 "인증 실패" 표시에 고착된다.
			if (authFailed) {
				if (!AuthFailedStatusGate.releasesAuthFailed(newStatus)) {
					return;
				}
				logger.debug("[RuntimeStatusPoller] auth-failed pin released (runtime absent: {})", newStatus);
				authFailed = false;
				authFailureDialogGate.reset();  // 에피소드 종료 — 다음 실패 시 다이얼로그 1회 재허용
			}

			llmProvider = snapshot.getLlmProvider();
			llmModel = snapshot.getLlmModel();
			llmError = snapshot.getLlmError();

			// [이관국 임시] STARTING/RUNNING/DEGRADED 이후 ERROR 발생 시 유예 처리
			// Runtime Graph 컴파일 중(약 9초) /health 응답 불가 → 10회(10초)까지 "설정 중..."으로 표시
			// 발생 시나리오: STARTING → ERROR (최초 기동), RUNNING → ERROR (재시작/키변경)
			// Runtime에서 project_context_ready 값을 /health에 제공하면 이 임시 로직 제거 예정
			if (newStatus == RuntimeStatus.ERROR &&
				(currentStatus == RuntimeStatus.STARTING || currentStatus == RuntimeStatus.RUNNING ||
				 currentStatus == RuntimeStatus.DEGRADED || currentStatus == RuntimeStatus.CONFIGURING)) {
				healthErrorCount++;
				if (healthErrorCount <= HEALTH_ERROR_GRACE_COUNT) {
					logger.debug("Health error grace period ({}/{}), showing CONFIGURING",
						healthErrorCount, HEALTH_ERROR_GRACE_COUNT);
					newStatus = RuntimeStatus.CONFIGURING;
				}
			} else if (newStatus == RuntimeStatus.RUNNING) {
				// [이관국 임시] RUNNING(연결됨)일 때만 카운터 리셋 — 중간에 STARTING/DEGRADED가 와도 유지
				healthErrorCount = 0;
			}

			if (currentStatus != newStatus) {
				logger.debug("[RuntimeStatusPoller] {} → {} | healthErrorCount={} | llmProvider={} | llmModel={}",
					currentStatus, newStatus, healthErrorCount, llmProvider, llmModel);
			}

			currentStatus = newStatus;  // Track current status for polling interval
			final RuntimeStatus finalStatus = newStatus;

			// Update UI on display thread
			SwtUtils.invokeOnDisplayThread(() -> {
				if (disposed || browser == null || browser.isDisposed()) return;
				updateRuntimeStatusUI(finalStatus, llmProvider, llmModel, llmError);
			}, browser);
		}

		/**
		 * 런타임 사망을 health 재확인으로 이중 검증.
		 * WS 연결 여부(isRunning())로 판정하면 인증 실패 시 WS가 이미 끊겨 있어
		 * 살아있는 런타임까지 부재로 오판하므로, 짧은 간격의 health 재시도로만 확인한다
		 * (VSCode checkHealthAndSync 재시도 패리티). 폴러 전용 백그라운드 스레드에서
		 * 호출되므로 blocking 가능.
		 *
		 * @return 모든 재확인이 사망 근거이면 true
		 */
		private boolean confirmRuntimeDeadByHealth(RuntimeManager manager) {
			for (int i = 0; i < AdoptedRuntimeDownSyncPolicy.CONFIRM_PROBE_COUNT; i++) {
				try {
					Thread.sleep(AdoptedRuntimeDownSyncPolicy.CONFIRM_PROBE_INTERVAL_MS);
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					return false;
				}
				if (disposed) return false;
				RuntimeStatus probe = runtimeStatusEvaluator.checkHealthStatus(manager).getStatus();
				if (!AdoptedRuntimeDownSyncPolicy.isDeadHealthProbe(probe)) {
					logger.debug("[RuntimeStatusPoller] health re-probe {} shows runtime alive ({}), keeping auth-failed pin",
						i + 1, probe);
					return false;
				}
			}
			return true;
		}
	}

	/**
	 * Update runtime status display in browser.
	 */
	private void updateRuntimeStatusUI(RuntimeStatus status, String provider, String model, String error) {
		if (browser == null || browser.isDisposed()) return;

		boolean wsConnected = websocketManager != null && websocketManager.isConnected();

		// 관리 서버에 닿지 못해 인증을 다시 요청하며 기다리는 중 — 런타임과 연결은 살아 있다.
		boolean authWaiting = status == RuntimeStatus.RUNNING && wsConnected && authServerRetry.isWaiting();

		// Determine action based on status
		String action;
		String statusName = authWaiting ? "AUTH_WAITING" : status.name();

		// Use the status from determineStatus() directly
		// determineStatus() already handles external runtime detection
		switch (status) {
			case NOT_INSTALLED:
				action = "install";
				break;
			case STOPPED:
				action = "start";
				break;
			case STARTING:
			case STOPPING:
			case RESTARTING:
			case CONFIGURING:
				action = "loading";
				break;
			case RUNNING:
				action = wsConnected && !authWaiting ? "none" : "loading";
				break;
			case DEGRADED:
			case ERROR:
			case AUTH_FAILED:
				// DEGRADED: LLM 설정 필요, ERROR: 서버 주소 등 설정 문제 가능
				// AUTH_FAILED: 라이선스 키 등 인증 설정 확인 필요
				// 사용자가 설정을 확인/수정할 수 있도록 settings 버튼 표시
				action = "settings";
				break;
			case INCOMPATIBLE:
				action = "update";
				break;
			default:
				action = "loading";
		}

		String providerJs = provider != null ? "'" + StringEscapeUtil.escapeJavaScript(provider) + "'" : "null";
		String modelJs = model != null ? "'" + StringEscapeUtil.escapeJavaScript(model) + "'" : "null";
		String errorJs = error != null ? "'" + StringEscapeUtil.escapeJavaScript(error) + "'" : "null";

		String js = String.format(
			"updateRuntimeStatus('%s', '%s', %s, %s, %s);",
			statusName, action, providerJs, modelJs, errorJs
		);

		browser.execute(js);

		// health=healthy(RUNNING)라도 WebSocket 연결 상태에 따라 분기 처리
		if (status == RuntimeStatus.RUNNING) {
			if (wsConnected) {
				browser.execute("hideConnectionCheckingMessage();");
				if (authWaiting) {
					// 보내도 런타임이 미인증으로 반려하므로 처리 중이어도 입력을 막는다(입력 내용은 그대로 남는다)
					setInputEnabled(false);
				} else if (!isProcessingMessage) {
					setInputEnabled(true);
					logger.debug("Input enabled - health=healthy (RUNNING + WebSocket connected)");
				}
				// DC-980: RUNNING+연결 전환 시 1회 슬래시 레지스트리 강제 재동기화(§6 stale≠미존재).
				if (autocompleteManager != null && !slashRegistrySynced) {
					slashRegistrySynced = true;
					autocompleteManager.refreshAndPushRegistry();
				}
			} else {
				browser.execute("showConnectionCheckingMessage('Agent 재연결 중...');");
				if (!isProcessingMessage) {
					setInputEnabled(false);
				}
				slashRegistrySynced = false; // 재연결 시 다음 연결에서 재동기화
				tryAutoReconnectWebSocket();
			}
		} else {
			// RUNNING이 아닌 모든 상태에서 입력 비활성화 (STOPPED, NOT_INSTALLED, ERROR, DEGRADED 등)
			if (!isProcessingMessage) {
				setInputEnabled(false);
				logger.debug("Input disabled - runtime status is {}", status.name());
			}
			slashRegistrySynced = false; // 상태 이탈 시 다음 RUNNING 진입에서 재동기화
		}
	}

	/**
	 * Runtime은 RUNNING이지만 WebSocket이 끊긴 경우 자동 재연결을 시도한다.
	 * 과도한 재시도를 막기 위해 간격 스로틀을 적용한다.
	 */
	private void tryAutoReconnectWebSocket() {
		if (authFailed || websocketManager == null) {
			return;
		}

		long now = System.currentTimeMillis();
		if (now - lastWsAutoReconnectAttemptMs < WS_AUTO_RECONNECT_INTERVAL_MS) {
			return;
		}
		lastWsAutoReconnectAttemptMs = now;

		new Thread(() -> {
			try {
				boolean initiated;
				if (webSocketFacade != null) {
					initiated = webSocketFacade.connectManually();
				} else {
					initiated = websocketManager.connectManually();
				}
				logger.info("Auto WebSocket reconnect attempt while runtime RUNNING, initiated={}", initiated);
			} catch (Exception e) {
				logger.warn("Auto WebSocket reconnect attempt failed", e);
			}
		}, "ChatView-WS-AutoReconnect").start();
	}

	/**
	 * Force immediate runtime status update
	 */
	public void forceRuntimeStatusUpdate() {
		if (runtimeStatusPoller != null) {
			runtimeStatusPoller.forceUpdate();
		}
	}

	// ── 에러 메시지 매핑: web/config/error-messages.json에서 로드 (DC-425) ──
	// 실제 로딩·조회 로직은 ErrorMessageResolver 로 위임 (DC-1059, StreamLaneUtil 과 동일 분리 패턴 — 단위 테스트 가능하도록 UI 클래스 밖으로 추출).

	private String getUserFriendlyErrorTitle(String errorCode) {
		return ErrorMessageResolver.getTitle(errorCode);
	}

	private String getUserFriendlyErrorMessage(String errorCode) {
		return ErrorMessageResolver.getMessage(errorCode);
	}

	private NotifyMessage.Type getErrorSeverity(String errorCode) {
		switch (ErrorMessageResolver.getSeverity(errorCode)) {
			case "warning": return NotifyMessage.Type.WARNING;
			case "info": return NotifyMessage.Type.INFO;
			default: return NotifyMessage.Type.ERROR;
		}
	}

	// ── DC-836: 서브 lane stream demux (taskId · streamRole) ─────────────────

	private void clearStreamLaneTracking() {
		activeStreamIds.clear();
		cancelledStreamIds.clear();
		streamCancelled = false;
	}

	/**
	 * 모아둔 추론 델타를 브라우저로 넘긴다. 대상이 없거나 버퍼가 비면 no-op.
	 *
	 * DC-499 와 동일한 이유로 asyncExec 를 쓴다 — syncExec 이면 java-websocket 리더 스레드가
	 * UI 스레드를 기다리다 뒤따르는 ping 수신이 밀려 runtime pong timeout 에 걸린다.
	 * reqId 는 리더 스레드에서 미리 캡처해, 런어블 실행 시점에 다른 스트림이 시작돼
	 * currentReqId 가 바뀌어도 엉뚱한 버블에 붙지 않게 한다.
	 */
	private void flushPendingThinking() {
		if (this.pendingThinking.length() == 0) {
			return;
		}
		final String batch = this.pendingThinking.toString();
		this.pendingThinking.setLength(0);
		this.lastThinkingFlushTime = System.currentTimeMillis();

		final String thinkingReqId = this.stateManager.getCurrentReqId();
		if (thinkingReqId == null) {
			return;
		}
		final String escaped = StringEscapeUtil.escapeJavaScript(batch);
		final long arrivedAt = this.lastThinkingArrivalTime;
		Runnable append = () ->
			this.browser.execute("appendThinkingChunk('" + thinkingReqId + "_ai', '" + escaped + "', " + arrivedAt + ");");
		// 히스토리 재생은 syncExec — 뒤이어 동기 렌더되는 텍스트 노드보다 반드시 먼저 붙어야
		// 추론 블록이 도착 순서대로 자리잡는다.
		if (this.isHistoryLoading) {
			SwtUtils.invokeOnDisplayThread(append, this.browser);
		} else {
			SwtUtils.invokeOnDisplayThreadAsync(append, this.browser);
		}
	}

	private boolean shouldDropStreamChunk(ChatResponse chatResponse) {
		// 히스토리 replay 중에는 라이브 취소 플래그를 적용하지 않는다 — 취소는 라이브
		// 스트림에 대한 상태이지 과거 기록 재생과는 무관 (전환 시 리셋 누락 이중 방어)
		if (streamCancelled && !isHistoryLoading) {
			return true;
		}
		String streamId = chatResponse.getStreamId();
		return streamId != null && !streamId.isEmpty() && cancelledStreamIds.contains(streamId);
	}

	/**
	 * 편집 도구가 끝나는 즉시 그 파일 하나만 디스크와 동기화한다.
	 *
	 * <p>Runtime 은 도구를 실행할 때마다 디스크를 바로 쓰지만, 턴 단위 {@code turn_changes} 는
	 * 턴이 끝나고 결정 대기에 진입할 때 도착한다. 그 사이를 메우지 않으면 턴 중간의 편집이
	 * 전부 턴 종료 시점에 한꺼번에 나타난다.</p>
	 *
	 * <p>{@code tool_call} 에서 대상 경로를 기억해 두고 {@code tool_result} 에서 그 파일만
	 * refresh 한다. 변경 검토 UI(패널·inline diff)는 그대로 {@code turn_changes} 가 담당한다.</p>
	 */
	private void trackAndRefreshEditedFile(ChatResponse chatResponse) {
		try {
			String toolCallId = chatResponse.getToolCallId();
			if (toolCallId == null || toolCallId.isEmpty()) {
				return;
			}
			String status = chatResponse.getStatus();

			if ("start".equalsIgnoreCase(status)) {
				String toolName = chatResponse.getToolName();
				if (toolName == null || !FILE_WRITING_TOOLS.contains(toolName)) {
					return;
				}
				String path = extractFilePathFromToolArgs(chatResponse.getQuery());
				if (path != null) {
					editedFileByToolCallId.put(toolCallId, path);
				}
				return;
			}

			if (!"end".equalsIgnoreCase(status)) {
				return;
			}
			String path = editedFileByToolCallId.remove(toolCallId);
			if (path == null) {
				return;
			}
			// 차단·실패한 도구는 디스크를 바꾸지 않았다 — refresh 불필요.
			if (Boolean.FALSE.equals(chatResponse.getSuccess())) {
				return;
			}
			if (diffController != null) {
				diffController.refreshFileFromDisk(path);
			}
		} catch (Exception e) {
			// 화면 갱신 보조 경로 — 실패해도 도구 버블 렌더를 막지 않는다.
			logger.debug("[ToolEdit] 편집 파일 refresh 실패: {}", e.getMessage());
		}
	}

	/** 편집 도구 인자 JSON 에서 {@code file_path} 를 꺼낸다. 없거나 파싱 실패면 null. */
	private String extractFilePathFromToolArgs(String toolArgsJson) {
		if (toolArgsJson == null || toolArgsJson.trim().isEmpty()) {
			return null;
		}
		try {
			com.fasterxml.jackson.databind.JsonNode node =
				new com.fasterxml.jackson.databind.ObjectMapper().readTree(toolArgsJson);
			com.fasterxml.jackson.databind.JsonNode filePath = node.get("file_path");
			if (filePath == null || !filePath.isTextual()) {
				return null;
			}
			String value = filePath.asText();
			return value.trim().isEmpty() ? null : value;
		} catch (Exception e) {
			logger.debug("[ToolEdit] toolArgs 파싱 실패: {}", e.getMessage());
			return null;
		}
	}

	private void clearSubTaskStreamState() {
		activeSubTaskIds.clear();
		subTaskTextBuffers.clear();
		// 결과 없이 끊긴 편집 도구(취소·연결 끊김)의 잔여 항목 정리.
		editedFileByToolCallId.clear();
		subTaskTextSegmentStart.clear();
		subTaskRenderedLength.clear();
	}

	private void registerSubTask(String taskId) {
		activeSubTaskIds.add(taskId);
		subTaskTextBuffers.computeIfAbsent(taskId, k -> new StringBuilder());
		subTaskTextSegmentStart.putIfAbsent(taskId, 0);
		subTaskRenderedLength.putIfAbsent(taskId, 0);
	}

	private void unregisterSubTask(String taskId) {
		activeSubTaskIds.remove(taskId);
		subTaskTextBuffers.remove(taskId);
		subTaskTextSegmentStart.remove(taskId);
		subTaskRenderedLength.remove(taskId);
	}

	/** 도구 시작 시 JS가 TEXT 엔트리를 고정하므로, 이후 chunk는 버퍼의 새 세그먼트만 전송. */
	private void beginSubTaskTextSegment(String taskId) {
		StringBuilder buffer = subTaskTextBuffers.get(taskId);
		int segmentStart = buffer != null ? buffer.length() : 0;
		subTaskTextSegmentStart.put(taskId, segmentStart);
		subTaskRenderedLength.put(taskId, 0);
	}

	private String resolveAiMessageId() {
		String reqId = this.stateManager.getCurrentReqId();
		return reqId != null ? reqId + "_ai" : null;
	}

	/** 서브 TEXT chunk — 본문 인라인 블록에 렌더 (메인 AI 버퍼 제외). */
	private void handleSubTaskChatMessage(ChatResponse chatResponse) {
		if (shouldDropStreamChunk(chatResponse)) {
			return;
		}
		String taskId = chatResponse.getTaskId();
		if (taskId == null || taskId.isEmpty()) {
			logger.debug("DC-836: sub TEXT without taskId, skip");
			return;
		}
		String chunk = chatResponse.getMessage();
		if (chunk == null || chunk.isEmpty()) {
			return;
		}
		String messageId = resolveAiMessageId();
		if (messageId == null) {
			return;
		}
		if (!activeSubTaskIds.contains(taskId)) {
			logger.debug("DC-836: sub TEXT before AGENT_TASK_START, registering taskId={}", taskId);
			registerSubTask(taskId);
		}
		StringBuilder buffer = subTaskTextBuffers.computeIfAbsent(taskId, k -> new StringBuilder());
		buffer.append(chunk);
		int segmentStart = subTaskTextSegmentStart.getOrDefault(taskId, 0);
		if (segmentStart > buffer.length()) {
			segmentStart = 0;
			subTaskTextSegmentStart.put(taskId, 0);
		}
		String segmentText = buffer.substring(segmentStart);
		int prevLen = subTaskRenderedLength.getOrDefault(taskId, 0);
		int segLen = segmentText.length();
		if (segLen <= prevLen) {
			return;
		}
		subTaskRenderedLength.put(taskId, segLen);
		// 현재 세그먼트(도구 사이 TEXT)만 HTML 변환 — 전체 버퍼 시 이전 엔트리와 중복
		String htmlChunk = FlexmarkParser.getInstance().parseStreamingToHtml(segmentText);
		final String escapedMessageId = StringEscapeUtil.escapeJavaScript(messageId);
		final String escapedTaskId = StringEscapeUtil.escapeJavaScript(taskId);
		final String escapedHtml = StringEscapeUtil.escapeJavaScript(htmlChunk);
		Runnable subTextChunk = () -> this.browser.execute(
			"appendAgentTaskTextChunk('"
				+ escapedMessageId + "', '" + escapedTaskId + "', '" + escapedHtml + "');"
		);
		if (this.isHistoryLoading) {
			SwtUtils.invokeOnDisplayThread(subTextChunk, this.browser);
		} else {
			SwtUtils.invokeOnDisplayThreadAsync(subTextChunk, this.browser);
		}
	}

	/** 서브 TOOL_CALL / TOOL_RESULT — 인라인 타임라인 + TazArea 하단 집계 (VS Code parity). */
	private void handleSubTaskToolCall(ChatResponse chatResponse) {
		if (shouldDropStreamChunk(chatResponse)) {
			return;
		}
		String taskId = chatResponse.getTaskId();
		if (taskId == null || taskId.isEmpty()) {
			logger.debug("DC-836: sub TOOL without taskId, skip");
			return;
		}
		String messageId = resolveAiMessageId();
		if (messageId == null) {
			return;
		}
		if (!activeSubTaskIds.contains(taskId)) {
			logger.debug("DC-836: sub TOOL before AGENT_TASK_START, registering taskId={}", taskId);
			registerSubTask(taskId);
		}
		String toolName = chatResponse.getToolName() != null ? chatResponse.getToolName() : "Unknown Tool";
		String status = chatResponse.getStatus() != null ? chatResponse.getStatus() : "running";
		String query = chatResponse.getQuery() != null ? chatResponse.getQuery() : "";
		String toolCallId = chatResponse.getToolCallId() != null ? chatResponse.getToolCallId() : "";
		if (toolCallId.isEmpty()) {
			toolCallId = "temp_" + System.currentTimeMillis() + "_" + toolName.hashCode();
		}
		final String finalMessageId = messageId;
		final String finalTaskId = taskId;
		final String finalToolCallId = toolCallId;
		final String finalToolName = toolName;
		final String finalQuery = query;

		if ("start".equalsIgnoreCase(status)) {
			// DC-1032: 서브에이전트 내부 툴은 expander 타임라인에만 추가한다.
			// 메인 rail(appendToolStartIncremental) append 및 그 tracking(toolMessageIds/subTaskToolMessageIds)을
			// 제거 — 메인 rail에 서브 툴이 중복 출력되던 문제 방지. (H-subagent-tool-rail-routing.md §5)
			beginSubTaskTextSegment(taskId);
			Runnable subToolStart = () -> this.browser.execute(String.format(
				"appendAgentTaskToolStart('%s', '%s', '%s', '%s', '%s');",
				StringEscapeUtil.escapeJavaScript(finalMessageId),
				StringEscapeUtil.escapeJavaScript(finalTaskId),
				StringEscapeUtil.escapeJavaScript(finalToolCallId),
				StringEscapeUtil.escapeJavaScript(finalToolName),
				StringEscapeUtil.escapeJavaScript(finalQuery)
			));
			if (this.isHistoryLoading) {
				SwtUtils.invokeOnDisplayThread(subToolStart, this.browser);
			} else {
				SwtUtils.invokeOnDisplayThreadAsync(subToolStart, this.browser);
			}
			return;
		}
		if (!"end".equalsIgnoreCase(status)) {
			return;
		}
		Object resultContent = chatResponse.getResult() != null ? chatResponse.getResult()
			: (chatResponse.getMessage() != null ? chatResponse.getMessage() : "");
		String resultString = resultContent instanceof String
			? (String) resultContent
			: String.valueOf(resultContent);
		boolean isSuccess = chatResponse.getSuccess() == null || Boolean.TRUE.equals(chatResponse.getSuccess());
		if (chatResponse.getError() != null) {
			isSuccess = false;
			if (resultString == null || resultString.isEmpty()) {
				resultString = String.valueOf(chatResponse.getError());
			}
		}
		final String finalResult = resultString;
		final boolean finalSuccess = isSuccess;
		// DC-1032: 서브 툴 result도 expander 타임라인에만 갱신한다.
		// 메인 rail(updateToolResultIncremental) 갱신 제거 — 중복 출력 방지. (§5)
		Runnable subToolEnd = () -> this.browser.execute(String.format(
			"updateAgentTaskToolResult('%s', '%s', '%s', '%s', %b);",
			StringEscapeUtil.escapeJavaScript(finalMessageId),
			StringEscapeUtil.escapeJavaScript(finalTaskId),
			StringEscapeUtil.escapeJavaScript(finalToolCallId),
			StringEscapeUtil.escapeJavaScript(finalResult),
			finalSuccess
		));
		if (this.isHistoryLoading) {
			SwtUtils.invokeOnDisplayThread(subToolEnd, this.browser);
		} else {
			SwtUtils.invokeOnDisplayThreadAsync(subToolEnd, this.browser);
		}
		beginSubTaskTextSegment(taskId);
	}

	/**
	 * DC-1206: 활성 응답에서 envelope chatId를 회수해 세션에 저장.
	 * chatSessionId가 비어 있고 응답에 chatId가 있으면 채택.
	 * 제외 대상: 제어·히스토리·인증 메시지.
	 */
	private void attemptChatIdRecoveryFromActiveResponse(ChatResponse chatResponse) {
		if (!chatSessionGuard.canRecover()) return;
		if (chatResponse == null) {
			return;
		}
		// 이미 chatSessionId가 있으면 회수 불필요
		if (this.chatSessionId != null && !this.chatSessionId.isEmpty()) {
			return;
		}
		String chatId = chatResponse.getChatId();
		if (chatId == null || chatId.isEmpty()) {
			return;
		}
		// Denylist: 제어 메시지 제외
		String type = chatResponse.getType();
		if (ChatResponse.Type.CHAT_HISTORY_ADD.equals(type) ||
		    ChatResponse.Type.CHAT_HISTORY_LIST.equals(type) ||
		    ChatResponse.Type.CHAT_HISTORY_REMOVE.equals(type) ||
		    ChatResponse.Type.CHAT_HISTORY_TITLE.equals(type) ||
		    ChatResponse.Type.CHAT_HISTORY_LOAD_COMPLETE.equals(type) ||
		    // 히스토리 복원 프레임(옛 대화를 열 때만 옴) — 회수로 임시 선택을
		    // 옛 대화에 이관하면 안 된다. switch 의 CHAT_REQUEST 분기가
		    // 폐기·세션 전환을 책임진다.
		    ChatResponse.Type.CHAT_REQUEST.equals(type) ||
		    ChatResponse.Type.ERROR.equals(type) ||
		    ChatResponse.Type.INTERRUPT_EXPIRED.equals(type) ||
		    ChatResponse.Type.AUTH_STATE.equals(type) ||
		    ChatResponse.Type.AUTH_REQUEST.equals(type) ||
		    ChatResponse.Type.WORKSPACE_STATE.equals(type) ||
		    ChatResponse.Type.WORKSPACE_SYNC.equals(type) ||
		    ChatResponse.Type.PERMISSION_MODE_CHANGED.equals(type)) {
			return;
		}
		// 활성 응답이면 chatId 회수 + 입력 활성화 — 잃어버렸던 자기 대화의 id 를 되찾는
		// 것이므로 확정 전 선택(임시 키)은 이 id 로 이관한다(새 대화 첫 chatId 와 동일).
		// 이 경로는 chatSessionId 가 비어 있을 때만 일어난다(위 조기에 return).
		if (this.websocketManager != null) {
			this.websocketManager.getReasoningEffortState().adoptPendingForChat(chatId.trim());
		}
		applyChatSessionId(chatId.trim());
		this.websocketManager.setChatSessionId(this.chatSessionId);
		this.isChatSessionReady = true;
		// 세션 요청 상태 일괄 초기화 (pending·재시도·타이머)
		resetChatSessionRequestState();
		logger.debug("🔍 DC-1206: Recovered chatId from active response: {}", this.chatSessionId);
		// RUNNING 상태일 때만 입력 활성화
		if (runtimeStatusPoller != null && runtimeStatusPoller.currentStatus == RuntimeStatus.RUNNING) {
			setInputEnabled(true);
		}
	}

	/**
	 * DC-1206: Display.timerExec()로 5초 타이머 등록.
	 * 응답 유실 시 타임아웃 콜백이 재요청(최대 {@link #MAX_CHAT_SESSION_RETRIES}회)하거나 플래그를 해제한다.
	 * 상태 필드(pending·callback·retryCount·display)는 모두 synchronized(this) 아래에서 조작한다.
	 */
	private synchronized void registerChatSessionRequestTimeout() {
		if (this.chatSessionRequestTimeoutCallback != null) {
			// 중복 타이머 방지
			logger.debug("⚠️ DC-1206: Chat session request timeout already registered, skipping");
			return;
		}
		this.chatSessionRequestTimeoutCallback = this::onChatSessionRequestTimeout;
		try {
			Display display = this.browser != null && !this.browser.isDisposed()
				? this.browser.getDisplay()
				: Display.getDefault();
			this.chatSessionRequestTimeoutDisplay = display;
			this.chatSessionRequestTimeoutTimerActive = true;
			display.timerExec((int) CHAT_SESSION_REQUEST_TIMEOUT_MS, this.chatSessionRequestTimeoutCallback);
			logger.debug("🔍 DC-1206: Chat session request timeout timer registered ({}ms)", CHAT_SESSION_REQUEST_TIMEOUT_MS);
		} catch (Exception e) {
			logger.warn("⚠️ DC-1206: Failed to register timeout timer", e);
			this.chatSessionRequestTimeoutCallback = null;
			this.chatSessionRequestTimeoutTimerActive = false;
			this.chatSessionRequestTimeoutDisplay = null;
		}
	}

	/**
	 * DC-1206: 타임아웃 콜백 본체 (Display UI 스레드에서 실행).
	 * 응답이 아직 없으면 재시도 한도 내에서만 재요청하고, 한도를 넘으면 중단한다.
	 */
	private synchronized void onChatSessionRequestTimeout() {
		this.chatSessionRequestTimeoutCallback = null;
		this.chatSessionRequestTimeoutTimerActive = false;
		this.chatSessionRequestTimeoutDisplay = null;
		if (!this.isChatSessionRequestPending) {
			// 이미 응답 수신·회수됨
			return;
		}
		if (this.chatSessionRetryCount >= MAX_CHAT_SESSION_RETRIES) {
			logger.warn("⚠️ DC-1206: Chat session request retry limit ({}) reached, giving up until next trigger",
				MAX_CHAT_SESSION_RETRIES);
			this.isChatSessionRequestPending = false;
			this.chatSessionRequestStartTimeMs = 0L;
			this.chatSessionRetryCount = 0;  // 다음 트리거를 위해 카운터 초기화
			return;
		}
		if (this.websocketManager != null && this.websocketManager.isConnected()) {
			this.chatSessionRetryCount++;
			this.chatSessionRequestStartTimeMs = System.currentTimeMillis();
			logger.warn("⚠️ DC-1206: Chat session request timeout, retry {}/{}",
				this.chatSessionRetryCount, MAX_CHAT_SESSION_RETRIES);
			sendChatHistoryAdd();
			registerChatSessionRequestTimeout();
		} else {
			// 연결이 끊겼으면 재요청하지 않고 플래그만 해제
			this.isChatSessionRequestPending = false;
			this.chatSessionRequestStartTimeMs = 0L;
		}
	}

	/**
	 * DC-1206: 타이머 취소. 응답 수신·회수·disconnect 시 호출.
	 * 등록에 사용한 Display로 timerExec(-1) 해야 취소가 유효하다.
	 */
	private synchronized void cancelChatSessionRequestTimeout() {
		if (this.chatSessionRequestTimeoutCallback == null) {
			return;
		}
		try {
			Display display = this.chatSessionRequestTimeoutDisplay != null
					&& !this.chatSessionRequestTimeoutDisplay.isDisposed()
				? this.chatSessionRequestTimeoutDisplay
				: Display.getDefault();
			// timerExec에 음수를 전달하면 등록된 runnable을 취소
			display.timerExec(-1, this.chatSessionRequestTimeoutCallback);
			logger.debug("🔍 DC-1206: Chat session request timeout timer cancelled");
		} catch (Exception e) {
			logger.debug("⚠️ DC-1206: Failed to cancel timeout timer (likely already fired)", e);
		} finally {
			this.chatSessionRequestTimeoutCallback = null;
			this.chatSessionRequestTimeoutTimerActive = false;
			this.chatSessionRequestTimeoutDisplay = null;
		}
	}

	/**
	 * DC-1206: 세션 요청 상태를 일괄 초기화 (회수·정상 응답·disconnect 공통).
	 * pending·재시도 카운터를 리셋하고 타이머를 취소한다.
	 */
	private synchronized void resetChatSessionRequestState() {
		this.isChatSessionRequestPending = false;
		this.chatSessionRequestStartTimeMs = 0L;
		this.chatSessionRetryCount = 0;
		cancelChatSessionRequestTimeout();
	}

    private boolean ownsRetryStatus(ChatResponse response) {
        return !isHistoryLoading && !streamCancelled
            && response.getStreamId() != null && activeStreamIds.contains(response.getStreamId())
            && response.getReplyTo() != null
            && response.getReplyTo().equals(stateManager.getCurrentReqId())
            && java.util.Objects.equals(chatSessionId, response.getChatId())
            && !cancelledStreamIds.contains(response.getStreamId())
            && !"sub".equals(response.getStreamRole())
            && (response.getTaskId() == null || response.getTaskId().isEmpty());
    }

    private void handleRetryStatus(ChatResponse response) {
        if (!ownsRetryStatus(response) || response.getData() == null) return;
        try {
            String payload = new com.fasterxml.jackson.databind.ObjectMapper()
                .writeValueAsString(response.getData());
            String script = "if (typeof davisApplyRetryStatus === 'function') davisApplyRetryStatus('"
                + StringEscapeUtil.escapeJavaScript(response.getReplyTo() + "_ai") + "', '"
                + StringEscapeUtil.escapeJavaScript(response.getStreamId()) + "', JSON.parse('"
                + StringEscapeUtil.escapeJavaScript(payload) + "'));";
            SwtUtils.invokeOnDisplayThread(() -> {
                if (ownsRetryStatus(response) && browser != null && !browser.isDisposed()) browser.execute(script);
            }, browser);
        } catch (Exception ignored) {
            // Display status must never affect chat execution or final error handling.
        }
    }


}
