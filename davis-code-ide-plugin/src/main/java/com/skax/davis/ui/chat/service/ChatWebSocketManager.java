package com.skax.davis.ui.chat.service;

import java.net.URI;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.resource.ImageDescriptor;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.model.ImageAttachmentItem;
import com.skax.davis.job.JobEventBroker;
import com.skax.davis.loop.LoopStatusBroker;
import com.skax.davis.ui.chat.protocol.JobAction;
import com.skax.davis.ui.chat.protocol.ChatAction;
import com.skax.davis.ui.chat.protocol.ChatResponse;
import com.skax.davis.ui.chat.protocol.LoopAction;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.MessageKind;
import com.skax.davis.ui.chat.protocol.NotificationAction;
import com.skax.davis.ui.chat.protocol.WorkspaceAction;
import com.skax.davis.ui.notification.NotificationCenter;
import com.skax.davis.worktree.WorkingDirStatusBroker;
import com.skax.davis.ui.chat.protocol.OutboundRequestCache;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.chat.protocol.WorktreeAction;
import com.skax.davis.worktree.WorktreeStatusBroker;
import com.skax.davis.ui.chat.session.ChatHistoryManagerFactory;
import com.skax.davis.ui.chat.session.IChatHistoryManager;
import com.skax.davis.runtime.RuntimeFeatures;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.protocol.ProtocolCompatibility;
import com.skax.davis.runtime.protocol.ProtocolCompatibility.CompatResult;
import com.skax.davis.runtime.protocol.SystemData;
import com.skax.davis.ui.chat.workspace.WorkspaceMessageBuilder;
import com.skax.davis.ui.listener.ChatEventListener;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceConstants;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.util.EditorInfoExtractor;
import com.skax.davis.util.ProjectChangeMonitor;
import com.skax.davis.util.RecentFileTracker;

public class ChatWebSocketManager implements IPropertyChangeListener, AutoCloseable {

	//private final boolean TRACE_DATA = true;	// flag 4 send/recv raw message logging
	//private final boolean TRACE_DATA_SYSOUT = false;	// flag 4 send/recv raw message logging
	

    // Legacy singleton instance for backward compatibility
	private static ObjectMapper objectMapper = new ObjectMapper();
    private static String SERVER_URL_PREFIX = "ws://";
    private static String SERVER_URL_SUFFIX = "/ws?csid=";

    private LinkedHashSet<ChatEventListener> listeners = new LinkedHashSet<>();
    private final SocketSlot<WebSocketClient> clientSlot = new SocketSlot<>(ChatWebSocketManager::closeQuietly);
    private boolean isConnected = false;

    private ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private int reconnectAttempts = 0; // Used by onReconnectFailed (no auto-reconnect on close/error).

    // DC-593: 사용자/시스템 의도로 disconnect()/forceReconnect()를 호출한 경우 true.
    // onClose 콜백이 onReconnectFailed로 흘러갈 때 listener 알림(ERROR 로그)을 스킵하기 위한 가드.
    // onReconnectFailed에서 항상 false로 리셋되므로 다음 비정상 종료는 정상적으로 ERROR 처리됨.
    private volatile boolean userInitiatedDisconnect = false;
    private volatile boolean midTurnInputSupported = false;

    // DCI-676: WebSocket Heartbeat watchdog (ADR-007)
    // Runtime이 30s마다 보내는 system/ping을 감지하여 pong 응답 + 90s timeout watchdog 동작.
    private static final long PING_WATCHDOG_MS = 90_000L; // 3 × ping_interval(30s)
    private ScheduledFuture<?> pingWatchdogTask = null;
    private final Object pingWatchdogLock = new Object();

    // Initial connection retry settings
    private static final int MAX_INITIAL_RETRY_ATTEMPTS = 5;
    private static final int INITIAL_RETRY_DELAY_MS = 1000; // 1 second

    // CSID (Client Session ID) for plugin instance identification
    private String csid = null;
    private boolean sessionPersistenceEnabled = true;

    // Request tracking
    private Map<String, String> pendingRequests = new ConcurrentHashMap<>();

    // DC-810: 외부 IDE 머지 판정 RPC(apply/reject_proposed_diff)의 요청-응답 상관.
    // chat-kind 응답은 receiveMessage 에서 replyTo(=보낸 reqId)로 매칭해 future 를 완료한다.
    // diff_engine 의 DiffEngineClient.sendAndWait 패턴을 chat 채널에 맞춰 옮긴 것.
    private static final long PROPOSED_DIFF_TIMEOUT_MS = 30_000L;
    private final Map<String, CompletableFuture<Map<String, Object>>> proposedDiffPending = new ConcurrentHashMap<>();

    // 대화 Markdown export(chat_history_export)의 요청-응답 상관 — 같은 sendAndWait 패턴.
    // 응답 payload 는 {chat_id, path} 뿐이고 Markdown 본문은 경로의 파일에서 읽는다.
    private static final long CHAT_EXPORT_TIMEOUT_MS = 60_000L;
    private final Map<String, CompletableFuture<Map<String, Object>>> chatExportPending = new ConcurrentHashMap<>();

    private boolean isManualRetry = false;

    // DC-744: License Key 미설정 안내 다이얼로그 중첩 방지 가드.
    // connect()가 짧은 간격으로 여러 번 호출되어도(여러 ChatView 탭, 자동 업데이트
    // 후 reconnect, 폴링 등) 다이얼로그는 세션당 한 번만 띄운다.
    // 사용자가 라이선스 키를 입력하면 propertyChange에서 false로 리셋하여
    // 이후 키가 다시 비워지는 경우 한 번 더 안내한다.
    private static final AtomicBoolean licenseDialogShownInSession = new AtomicBoolean(false);

    // 라이선스 키 변경 시 즉시 재연결 억제 플래그.
    // Admin Backend URL과 라이선스 키를 함께 저장하는 구간에서만 DavisPreferencePage가 켜고 끈다
    // (저장 구간을 감싸는 try/finally로 해제 보장). 그 시점의 Runtime은 아직 이전 Admin URL로
    // 떠 있어 새 키 인증이 실패하므로, 재연결은 Runtime 재시작 흐름에 맡긴다.
    private static final AtomicBoolean licenseKeyReconnectSuppressed = new AtomicBoolean(false);

    // Chat history manager
    private IChatHistoryManager historyManager = null;

    // 히스토리 복원 중인지 플래그 (복원 중에는 record 안 함)
    private boolean isRestoringHistory = false;

    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketManager.class);

    private boolean listenerRegistered = false;

    // ProjectChangeMonitor listener for project events
    private ProjectChangeMonitor.ProjectEventListener projectEventListener;

    // Diff Engine controller
    private DiffController diffController;

    // interrupt handler for tool_approval_request
    private com.skax.davis.ui.chat.interrupt.InterruptManager interruptManager;

	private String chatSessionId = "";
	private volatile String runtimeSessionId = "";

	/** chat_history_load 요청 reqId — chat_history_load_complete replyTo 매칭용 */
	private String pendingHistoryLoadReqId = null;

	/** 보낸 요청 원문(reqId별) — 인증 거부된 요청이 무엇이었는지 확인하는 용도 */
	private final OutboundRequestCache outboundRequestCache = new OutboundRequestCache();

    /**
     * Constructor for instance-based usage (recommended)
     * @param csid unique identifier for this chat connection
     */
    public ChatWebSocketManager(String csid) {
        // Use chatSessionId as CSID
        this.csid = csid;
        // Initialize history manager
        //this.historyManager = ChatHistoryManagerFactory.create(chatSessionId);
        initializePreferenceChangeListener();

        // Create project event listener (will be registered by Registry)
        this.projectEventListener = new ProjectEventListenerImpl();

        // interrupt lifecycle manager
        this.interruptManager = new com.skax.davis.ui.chat.interrupt.InterruptManager(this);

        logger.debug("ChatWebSocketManager initialized for session: {}", csid);
    }

    /**
     * ProjectEventListener 구현체 - 프로젝트 변경 이벤트를 WebSocket으로 전송
     */
    private class ProjectEventListenerImpl implements ProjectChangeMonitor.ProjectEventListener {

        @Override
        public void onProjectAdded(IProject project) {
            if (isConnected()) {
                try {
                    String reqId = sendProjectAdded(project);
                    logger.debug("📤 [Session: {}] Project added message sent, reqId: {}", csid, reqId);
                } catch (Exception e) {
                    logger.error("❌ [Session: {}] Failed to send project added message: {}", csid, e.getMessage(), e);
                }
            }
        }

        @Override
        public void onProjectUpdated(IProject project) {
            if (isConnected()) {
                try {
                    String reqId = sendProjectUpdated(project);
                    logger.debug("📤 [Session: {}] Project updated message sent, reqId: {}", csid, reqId);
                } catch (Exception e) {
                    logger.error("❌ [Session: {}] Failed to send project updated message: {}", csid, e.getMessage(), e);
                }
            }
        }

        @Override
        public void onProjectRemoved(IProject project) {
            if (isConnected()) {
                try {
                    String reqId = sendProjectRemoved(project);
                    logger.debug("📤 [Session: {}] Project removed message sent, reqId: {}", csid, reqId);
                } catch (Exception e) {
                    logger.error("❌ [Session: {}] Failed to send project removed message: {}", csid, e.getMessage(), e);
                }
            }
        }
    }

    /**
     * Get the ProjectEventListener instance for registration
     * @return the ProjectEventListener instance
     */
    public ProjectChangeMonitor.ProjectEventListener getProjectEventListener() {
        return projectEventListener;
    }
    
    /**
     * Attempts to connect to the WebSocket server.
     *
     * @return true if connection attempt was initiated, false if connection was not attempted
     *         (e.g., License key not configured, already connected)
     */
    public boolean connect() {
        // Recreate scheduler if it was shut down (e.g., after disconnect)
        if (scheduler.isShutdown() || scheduler.isTerminated()) {
            logger.debug("Recreating scheduler (was shut down)");
            scheduler = Executors.newSingleThreadScheduledExecutor();
        }

		if(DavisPreferenceUtil.isTmpUseLicenseKey()) {
			// Check if License key is configured before attempting connection
	        String licenseKey = DavisPreferenceUtil.getLicenseKey();
	        if (licenseKey == null || licenseKey.trim().isEmpty()) {
	            // DC-744: 다이얼로그 중첩 방지 — 이미 띄운 적이 있으면 추가 호출은 skip.
	            // 라이선스 키 변경(propertyChange)에서 flag를 false로 리셋한다.
	            if (!licenseDialogShownInSession.compareAndSet(false, true)) {
	                logger.debug("License key not configured; dialog already shown in this session, skipping duplicate");
	                return false;
	            }
	            logger.warn("License key is not configured. Showing message dialog...");
	            // 서버 주소가 있으면(업데이트 사이트 주소로 자동 설정 포함) 라이선스 키만 넣으면 된다고 안내한다
	            String adminUrl = DavisPreferenceUtil.getAdminBackendUrl();
	            String licenseMessage = adminUrl != null
	            		? "License Key가 설정되지 않았습니다.\n서버 주소(" + adminUrl + ")는 설정되어 있습니다. 설정에서 License Key만 입력해주세요."
	            		: "License Key가 설정되지 않았습니다.\n연결을 위해 설정에서 License Key와 Admin Backend URL(서버 주소)을 입력해주세요.";

	            // Show message dialog and open settings on UI thread
	            Display.getDefault().asyncExec(() -> {
	            	org.eclipse.swt.graphics.Image dialogImage = null;
	                try {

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
	                        "License Key Required",
	    					dialogImage,
	    					licenseMessage,
	    					MessageDialog.ERROR,
	    					new String[] {"Open Settings", "Close"},
	    					0
	    				);
	            	
	    				int result = dialog.open();

	    				if (result == 0 || result == 1) {
	    					// Then open settings dialog
		                    org.eclipse.jface.preference.PreferenceDialog prefDialog = new org.eclipse.jface.preference.PreferenceDialog(
		                        PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
		                        PlatformUI.getWorkbench().getPreferenceManager());
		                    prefDialog.setSelectedNode("com.skax.davis.ui.preference.DavisPreferencePage");
		                    prefDialog.open();

		                    logger.debug("Settings dialog opened for License key configuration");
	    				}
	                	
	                	/*
	                	// Show information message first
	                    MessageDialog.openInformation(
	                        PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
	                        "License Key Required",
	                        "License Key가 설정되지 않았습니다.\n연결을 위해 License Key를 입력해주세요."
	                    );
						*/
	    				
	                    
	                } catch (Exception e) {
	                    logger.error("Failed to open message or settings dialog", e);
	                }
	            });

	            // Stop connection attempt and return false
	            logger.debug("Connection attempt stopped due to missing License key");
	            return false;
	        }
		}

        if (isClientOpen()) {
            logger.debug("Already connected, skipping connection attempt");
            return true;
        }

        // External Runtime 모드: 프로세스 관리 없이 설정 포트로 WebSocket 직접 연결
        if (DavisPreferenceUtil.isRuntimeExternal()) {
            logger.info("External Runtime mode — connecting directly to configured port (skipping runtime management)");
            return connectExternalRuntime();
        }

        // Ensure we connect to our own runtime (start on free port if configured port is in use by another process, e.g. VS Code).
        // Prevents Eclipse from reconnecting to 8001 when VS Code has already started runtime on 8001.
        try {
            RuntimeManager.EnsureOwnResult result = RuntimeManager.getInstance().ensureOwnRuntimeBeforeConnect();
            if (result.portChanged) {
                logger.info("Port changed to {} (configured port was in use), connecting to own runtime", result.newPort);
            }
        } catch (Exception e) {
            logger.warn("ensureOwnRuntimeBeforeConnect failed: {}", e.getMessage());
        }

        // Check runtime status and start if needed (via Eclipse Job for Progress Bar display)
        RuntimeManager runtimeManager = RuntimeManager.getInstance();
        RuntimeManager.RuntimeStatus runtimeStatus = runtimeManager.getStatus();

        if (runtimeStatus != RuntimeManager.RuntimeStatus.RUNNING) {
            logger.debug("Runtime is not ready (status={}), checking if auto-start is allowed...", runtimeStatus);

            if (runtimeStatus == RuntimeManager.RuntimeStatus.STOPPED) {
                // Check if runtime is installed first
                if (!runtimeManager.isInstalled()) {
                    logger.debug("Runtime is not installed. User can install via ChatView status button.");
                    // RuntimeStatusPoller가 상태 표시 + [설치] 버튼 제공
                    return false;
                }

                // Check if user manually stopped the runtime - don't auto-start
                if (runtimeManager.isManuallyStopped()) {
                    logger.debug("Runtime was manually stopped by user, not auto-starting. Use Settings to start manually.");
                    notifyConnectionError("Runtime이 수동으로 중지되었습니다. 설정에서 시작해주세요.");
                    return false;
                }

                // Start runtime via Eclipse Job (shows in Progress Bar)
                logger.debug("Runtime is stopped, starting via Eclipse Job...");
                return startRuntimeAndConnect();
            } else if (runtimeStatus == RuntimeManager.RuntimeStatus.STARTING) {
                // Runtime is already starting, wait for it to become healthy via Job
                logger.debug("Runtime is already starting, waiting via Eclipse Job...");
                return waitForRuntimeAndConnect();
            }
        } else {
            logger.debug("Runtime is already running and healthy");
        }

        // Retry logic with exponential backoff
        int attempt = 0;
        int delay = INITIAL_RETRY_DELAY_MS;

        while (attempt < MAX_INITIAL_RETRY_ATTEMPTS) {
            try {
                // Generate or reuse CSID for this plugin instance
                String currentCsid = getOrCreateCSID();

                int runtimePort = RuntimeManager.getInstance().getRuntimePort();
                String serverUri = SERVER_URL_PREFIX + "127.0.0.1:" + runtimePort + SERVER_URL_SUFFIX;
                final WebSocketClient created = new WebSocketClient(new URI(serverUri + currentCsid)) {
                    @Override
                    public void onOpen(ServerHandshake handshake) {
                        if (!clientSlot.isCurrent(this)) { this.close(); return; } // 대체된 소켓은 매니저 상태를 바꾸지 않는다
                    	logger.debug("websocket is opened with CSID: {}", currentCsid);
                        isConnected = true;
                        reconnectAttempts = 0;
                        // DCI-676: capability gating — 첫 ping 수신 시 자동 시작.
                        // (구버전 runtime 호환을 위해 onOpen에서 미리 시작하지 않음)
                        onConnectionEvent(true);
                    }

                    @Override
                    public void onMessage(String message) {
                        if (!clientSlot.isCurrent(this)) { return; }
                        logger.debug("[rawRecvMessage <<<] {}", message);
                        receiveMessage(message);
                    }

                    @Override
                    public void onClose(int code, String reason, boolean remote) {
                        if (!clientSlot.isCurrent(this)) { return; }
                    	logger.debug("websocket is closed. code: {}, reason: {}, remote: {}", code, reason, remote);
                        isConnected = false;
                        runtimeSessionId = "";
                        // DCI-676: 연결 종료 시 watchdog 정리
                        cancelPingWatchdog();
                        onConnectionEvent(false);
                        // Do not auto-reconnect: user must click Reconnect or Start (VS Code parity).
                        logger.debug("Connection closed (code: {}), not auto-reconnecting", code);
                        onReconnectFailed();
                    }

                    @Override
                    public void onError(Exception ex) {
                        if (!clientSlot.isCurrent(this)) { return; }
                    	logger.debug("websocket error: {}", ex.getMessage(), ex);
                        isConnected = false;
                        // DCI-676: 에러 시에도 watchdog 정리
                        cancelPingWatchdog();
                        onConnectionError(ex);
                        // Do not auto-reconnect: user must click Reconnect or Start (VS Code parity).
                        logger.debug("Connection error, not auto-reconnecting");
                        onReconnectFailed();
                    }
                };

                installClient(created);
                created.connect();
                logger.debug("WebSocket connection attempt {} initiated successfully", attempt + 1);
                return true;

            } catch (Exception e) {
                attempt++;
                if (attempt >= MAX_INITIAL_RETRY_ATTEMPTS) {
                    logger.error("Failed to connect after {} attempts", MAX_INITIAL_RETRY_ATTEMPTS, e);
                    onReconnectFailed();
                    return false;
                }

                logger.warn("Connection attempt {} failed, retrying in {}ms: {}", attempt, delay, e.getMessage());

                try {
                    Thread.sleep(delay);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    logger.error("Connection retry interrupted", ie);
                    onReconnectFailed();
                    return false;
                }

                // Exponential backoff: 1s, 2s, 4s, 8s, 16s
                delay *= 2;
            }
        }

        // This should never be reached, but for safety
        onReconnectFailed();
        return false;
    }

    /**
     * 히스토리 복원 - WebSocketMessage를 읽어서 ChatResponse로 변환하여 리스너에 전달
     *
     * @param sessionId 복원할 세션 ID
     */
    public void replayHistory(String sessionId) {
        logger.debug("Replaying history for session: {}", sessionId);

        // 히스토리 복원 시작 - record 방지 플래그 설정
        isRestoringHistory = true;
        IChatHistoryManager tempManager = null;

        try {
            // 지정된 세션의 히스토리 매니저 생성 후 replay
            tempManager = ChatHistoryManagerFactory.create(sessionId);
            tempManager.replay(wsMessage -> {
                try {
                    // WebSocketMessage를 ChatResponse로 변환
                    ChatResponse response = MessageFactory.toLegacyChatResponse(ChatWebSocketManager.this, wsMessage);

                    // null이 아니면 리스너에게 전달 (UI 스레드에서 순차적으로 실행)
                    if (response != null) {
                        logger.debug("[REPLAY] type={}, message={}", response.getType(),
                            response.getMessage() != null && response.getMessage().length() > 50
                                ? response.getMessage().substring(0, 50) + "..."
                                : response.getMessage());

                        // syncExec으로 변경하여 순서 보장
                        Display.getDefault().syncExec(() -> {
                            for (ChatEventListener listener : listeners) {
                                listener.onMessageReceived(response);
                            }
                        });
                    } else {
                        logger.debug("[REPLAY] Skipped (null response) for message type: {}", wsMessage.getMessageType());
                    }
                } catch (Exception e) {
                    logger.error("Failed to replay message: {}", wsMessage, e);
                }
            });
        } finally {
            // 임시 매니저 리소스 정리 (파일 핸들 누수 방지)
            if (tempManager != null) {
                try {
                    tempManager.close();
                    logger.debug("Temp history manager closed for session: {}", sessionId);
                } catch (Exception e) {
                    logger.error("Failed to close temp history manager", e);
                }
            }

            // 히스토리 복원 완료 - 플래그 해제
            isRestoringHistory = false;
            logger.debug("History replay completed for session: {}", sessionId);
        }
    }

    /**
     * AutoCloseable 구현 - try-with-resources 지원
     */
    @Override
    public void close() {
        disconnect();
        if (interruptManager != null) {
            interruptManager.dispose();
        }
        // Preference 리스너 해제는 close()에서만 수행 (disconnect 시에는 유지하여 라이선스 키 재변경 감지)
        if (listenerRegistered) {
            try {
                IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
                store.removePropertyChangeListener(this);
                listenerRegistered = false;
                logger.debug("Preference listener removed for session: {}", csid);
            } catch (Exception e) {
                logger.error("Failed to remove preference listener for session: {}", csid, e);
            }
        }
    }

    public void disconnect() {
        // DC-593: 의도적 종료 표시. onClose에서 onReconnectFailed가 listener를 깨우지 않도록 함.
        userInitiatedDisconnect = true;

        // 1. WebSocket 종료
        WebSocketClient current = client();
        if (current != null && current.isOpen()) {
            current.close();
        }

        // 2. HistoryManager 종료 (멱등성 보장)
        if (historyManager != null) {
            try {
                historyManager.close();
                logger.debug("History manager closed for session: {}", csid);
            } catch (Exception e) {
                logger.error("Failed to close history manager for session: {}", csid, e);
            } finally {
                historyManager = null; // 중복 close 방지
            }
        }

        // 3. Preference 리스너는 disconnect()에서 제거하지 않음 — 라이선스 키 2회 이상 변경 시에도
        //    propertyChange가 계속 호출되도록 유지. 리스너 해제는 close()에서만 수행.

        // 4. 캐시 정리
        outboundRequestCache.clear();

        // 5. 기타 리소스 정리
        isConnected = false;
        scheduler.shutdownNow();  // 중단
    }

    /**
     * 런타임을 멈추기 전에 연결만 닫는다 — 의도한 종료로 표시해 끊김 오류를 알리지 않는다. {@link #disconnect()} 와 달리 다른
     * 자원은 그대로 두어 정지 뒤 다시 연결할 수 있다.
     *
     * @return 열린 연결을 닫았으면 true
     */
    public boolean closeConnection() {
        WebSocketClient current = client();
        if (current == null || !current.isOpen()) {
            return false;
        }
        userInitiatedDisconnect = true;
        current.close();
        return true;
    }

    private WebSocketClient client() {
        return clientSlot.get();
    }

    private boolean isClientOpen() {
        WebSocketClient current = client();
        return current != null && current.isOpen();
    }

    /**
     * 새 소켓을 들이며 앞 소켓을 닫는다 — 매니저당 열린 소켓은 하나다({@link SocketSlot}). 연결 경로가 겹쳐 앞 소켓을 남기면
     * 런타임은 그것도 연결로 세는데 자기 연결 수에서는 빠져, 정지가 "다른 연결" 때문에 거부된다. 앞 소켓의 콜백은 지금 소켓이
     * 아니어서 걸러지므로 그 콜백이 하던 정리를 여기서 한다.
     */
    private void installClient(WebSocketClient next) {
        boolean wasConnected = isConnected;
        isConnected = false;
        // 앞 소켓에 건 의도한 종료 표시는 그 소켓의 onClose 가 걸러지면 소비되지 않는다 — 새 소켓의 끊김 알림을 삼키지 않게 지운다
        userInitiatedDisconnect = false;
        if (!clientSlot.install(next)) {
            return;
        }
        runtimeSessionId = "";
        cancelPingWatchdog();
        if (wasConnected) {
            onConnectionEvent(false);
        }
    }

    private static void closeQuietly(WebSocketClient socket) {
        try {
            socket.close();
        } catch (Exception e) {
            // 닫기 실패는 무시한다 — 그 소켓의 콜백은 이미 걸러진다
        }
    }

    public boolean isConnected() {
        return isConnected;
    }

    /** 지금 연결된 Runtime 의 포트. 연결돼 있지 않으면 -1. */
    public int getConnectedPort() {
        WebSocketClient current = client();
        return isConnected && current != null ? current.getURI().getPort() : -1;
    }

    /** 턴 도중 입력(ADR-071) 기능 협상 결과 — 연결 동안 캐시, 조회 실패·구버전은 false. */
    public boolean isMidTurnInputSupported() {
        return midTurnInputSupported;
    }

    /**
     * 연결 직후 연결된 포트의 /info 를 한 번 조회해 기능 플래그를 캐시하고 통신 규약 호환성을 로그로 남긴다
     * (HTTP 이므로 별도 스레드). 판정은 로그만 남기며 연결·상태 표시를 바꾸지 않는다.
     * 외부 런타임 연결은 RuntimeManager 포트를 갱신하지 않으므로 소켓의 포트를 쓴다.
     */
    private void refreshRuntimeFeaturesAsync() {
        int port = getConnectedPort();
        Thread t = new Thread(() -> {
            RuntimeFeatures features = RuntimeFeatures.NONE;
            try {
                features = RuntimeManager.getInstance().fetchRuntimeFeatures(port);
            } catch (Exception e) {
                logger.debug("Runtime feature negotiation failed: {}", e.getMessage());
            }
            midTurnInputSupported = features.midTurnInput;
            logger.debug("Runtime feature midTurnInput={}", midTurnInputSupported);
            logProtocolCompatibility(features);
        }, "davis-runtime-features");
        t.setDaemon(true);
        t.start();
    }

    public void sendMessage(String message) {
        if (isClientOpen()) {
            sendChatMessage(message);
        } else {
            // Connection lost, immediately show failure overlay
            logger.debug("Connection lost. Cannot send message, showing failure overlay: {}", message);
            onReconnectFailed();
        }
    }

    public String sendChatMessage(String query) {
        // 에디터 정보 추출 (기본 메서드 사용)
        EditorInfoExtractor.EditorInfo editorInfo = EditorInfoExtractor.extractEditorInfo();

        // 자동 컨텍스트 수집 (설정이 활성화된 경우)
        if (DavisPreferenceUtil.isAutoContextEnabled()) {
            collectAutoContext(editorInfo);
        }

        // 에디터 정보를 포함한 chat request 생성
        WebSocketMessage chatRequest = MessageFactory.createChatRequestWithEditorInfo(query, this.chatSessionId, editorInfo);

        // DC-1322: 요청별 모델 오버라이드 (레거시 전송 경로에도 동일 적용)
        if (chatRequest.getData() != null && this.selectedModel != null && !this.selectedModel.isBlank()) {
            chatRequest.getData().put("model", this.selectedModel);
        }

        // 생각 강도 — 사용자가 이 대화에서 명시적으로 고른 값만 그대로 싣는다.
        // 고르지 않은 대화는 맵을 그대로 둔다(요청이 지금과 동일한 형태).
        if (chatRequest.getData() != null) {
            reasoningEffortState.applyToChatRequestData(chatRequest.getData(), this.chatSessionId);
        }

        if(!DavisPreferenceUtil.isUseServerSession()) {
        	// 히스토리 저장 (사용자 메시지)
        	if (historyManager != null) {
        		historyManager.record(chatRequest);
        	}
        }

        String rawMessage = MessageFactory.serialize(chatRequest);
        sendMessageDirect(rawMessage);
        return chatRequest.getReqId();
    }

    // Chat mode (quick/edit/agent) - set by plugin before sending
    private volatile String chatMode = "quick";
    private volatile String editMode = "ask";
    // DC-614.f: 헤드리스 자동 적용 모드. 외부 IDE 플러그인이 SendToChat 으로 turn 단위로 set 한 뒤
    // 직후 send 한 번에 한해 chat_request 페이로드의 autoApplyCodeDiff=true 로 전달된다.
    // send 후 즉시 false 로 리셋되므로 다음 chat 은 인터랙티브 모드(false) 로 복원.
    private volatile boolean nextAutoApplyCodeDiff = false;
    // DC-614.c: reviewMode 단발 플래그. 외부 IDE 가 reviewMode='external' 로 호출하면 직후 send 한 번에
    // 한해 chat_request 페이로드에 reviewMode=external 이 포함된다. send 후 null 로 리셋된다 (default inline).
    private volatile String nextReviewMode = null;
    // DC-1322: 채팅 요청별 모델 오버라이드. chatMode/editMode 와 동일하게 "세션 상태"가 아니라
    // 매 요청 재전송 필드다 — Runtime 은 이 값을 기억하지 않으므로(ADR-045 §3), 사용자가
    // 다시 바꾸거나 새 채팅을 시작하기 전까지 이 필드 값이 매 chat_request 마다 그대로 실린다.
    // null/blank = 오버라이드 없음(설정된 모델 사용, 필드 자체를 생략).
    private volatile String selectedModel = null;

    public void setChatMode(String mode) {
        this.chatMode = mode;
    }

    public void setEditMode(String mode) {
        this.editMode = mode;
    }

    /** DC-1322: 요청별 모델 오버라이드 설정. null 또는 공백이면 오버라이드 해제(기본값 사용). */
    public void setSelectedModel(String model) {
        this.selectedModel = (model != null && !model.isBlank()) ? model : null;
        // 모델을 따로 고른 대화는 생각 강도를 싣지 않는다 — data.model 을 싣는 기준과 같은 값을 넘긴다.
        this.reasoningEffortState.setModelOverride(this.selectedModel);
    }

    public String getSelectedModel() {
        return this.selectedModel;
    }

    // 생각 강도(reasoningEffort) — 런타임이 workspace_state 로 알려 준 공식 값 목록과,
    // 대화(chatId)별 사용자 선택 기억. 사용자가 명시적으로 고른 값만 chat_request.data 에
    // 싣는다 — 고르지 않은 대화는 필드 자체를 빼야 요청이 지금과 동일하기 때문이다.
    // 표시(화면)와 전송(값)은 이 상태 안에 분리돼 있다: defaultEffort 는 표시용 정보일 뿐
    // 선택으로 저장되지 않는다. 대화에서 모델을 따로 고른 동안(selectedModel 이 있는 동안)은
    // 어느 전송 경로에서도 싣지 않는다 — setSelectedModel 이 같은 값을 이 상태에 넘긴다.
    private final ReasoningEffortState reasoningEffortState = new ReasoningEffortState();

    public ReasoningEffortState getReasoningEffortState() {
        return reasoningEffortState;
    }

    /**
     * DC-614.f: 다음 send 1회에 한해 chat_request 페이로드에 autoApplyCodeDiff=true 를 포함시킨다.
     * 외부 IDE 플러그인이 SendToChat 흐름에서 호출. 인터랙티브 chat 사용자는 호출하지 않으며
     * 기본 false 가 유지된다. send 후 자동 false 리셋.
     */
    public void setNextAutoApplyCodeDiff(boolean autoApplyCodeDiff) {
        this.nextAutoApplyCodeDiff = autoApplyCodeDiff;
    }

    /**
     * DC-614.c: 다음 send 1회에 한해 chat_request 페이로드에 reviewMode 를 포함시킨다.
     * 외부 IDE 가 reviewMode='external' 로 자체 diff view 를 사용할 때 호출. send 후 null 로 리셋.
     */
    public void setNextReviewMode(String reviewMode) {
        this.nextReviewMode = reviewMode;
    }

    public String sendChatMessageWithCurrentResource(String query, org.eclipse.core.resources.IResource currentSelectedResource, boolean activeEditorEnabled, ChatTargetResourceRepository repository) {
        return sendChatMessageWithCurrentResource(query, currentSelectedResource, activeEditorEnabled, repository, null);
    }

    public String sendChatMessageWithCurrentResource(String query, org.eclipse.core.resources.IResource currentSelectedResource, boolean activeEditorEnabled, ChatTargetResourceRepository repository, java.util.List<ImageAttachmentItem> images) {
        return sendChatMessageWithCurrentResource(query, currentSelectedResource, activeEditorEnabled, repository, images, false);
    }

    /** midTurnInject=true 이면 진행 중인 턴에 입력을 실어 보낸다(ADR-071, data.midTurnInject). */
    public String sendChatMessageWithCurrentResource(String query, org.eclipse.core.resources.IResource currentSelectedResource, boolean activeEditorEnabled, ChatTargetResourceRepository repository, java.util.List<ImageAttachmentItem> images, boolean midTurnInject) {
        // currentSelectedResource와 activeEditorEnabled를 활용한 에디터 정보 추출
        EditorInfoExtractor.EditorInfo editorInfo = EditorInfoExtractor.extractEditorInfoWithCurrentResource(currentSelectedResource, activeEditorEnabled);

        // 리소스 목록 추가
        java.util.List<com.skax.davis.ui.chat.model.ChatTargetResourceItem> resources = repository.getAllResources();
        for (com.skax.davis.ui.chat.model.ChatTargetResourceItem resource : resources) {
            String type = resource.getType() == com.skax.davis.ui.chat.model.ChatTargetResourceItem.ResourceType.FILE ? "file" : "dir";
            editorInfo.contextFiles.add(new EditorInfoExtractor.ContextFile(resource.getAbsolutePath(), type));
        }

        // 자동 컨텍스트 수집 (설정이 활성화된 경우)
        if (DavisPreferenceUtil.isAutoContextEnabled()) {
            collectAutoContext(editorInfo);
        }

        // 에디터 정보를 포함한 chat request 생성 (이미지 포함)
        WebSocketMessage chatRequest;
        if (images != null && !images.isEmpty()) {
            chatRequest = MessageFactory.createChatRequestWithEditorInfo(query, this.chatSessionId, editorInfo, images);
            logger.debug("Chat request created with {} images", images.size());
        } else {
            chatRequest = MessageFactory.createChatRequestWithEditorInfo(query, this.chatSessionId, editorInfo);
        }

        if (midTurnInject && chatRequest.getData() != null) {
            chatRequest.getData().put("midTurnInject", true);
        }

        // Add mode to request data (quick/edit/agent)
        if (chatRequest.getData() != null && this.chatMode != null) {
            chatRequest.getData().put("mode", this.chatMode);
        }

        // Add editMode to request data (plan/ask/auto) - DC-426
        // Runtime uses this to control code generation behavior
        if (chatRequest.getData() != null && this.editMode != null) {
            chatRequest.getData().put("editMode", this.editMode);
        }

        // DC-614.f: autoApplyCodeDiff 단발 전달 (헤드리스 자동 적용 모드).
        // Runtime ChatData.auto_apply_code_diff (alias: autoApplyCodeDiff) 로 매핑되어
        // stream end 시점에 PENDING_DECISION 발행 없이 자동 finalize 된다.
        // 다음 chat 이 다시 인터랙티브 모드로 돌아오도록 send 직후 false 로 리셋한다.
        if (chatRequest.getData() != null && this.nextAutoApplyCodeDiff) {
            chatRequest.getData().put("autoApplyCodeDiff", true);
        }
        this.nextAutoApplyCodeDiff = false;

        // DC-614.c: reviewMode 단발 전달 (외부 IDE 자체 diff view).
        // Runtime ChatData.review_mode 는 현재 미사용이지만 외부 IDE 가 보낸 reviewMode 를
        // Runtime 에 그대로 echo 하면 ChatRequest extra fields 로 silent ignore 된다 (Pydantic 기본).
        // Eclipse 측에서는 ExternalChatBridge.isReviewModeExternal(internalReqId) 로 ChatView inline 분기.
        if (chatRequest.getData() != null && this.nextReviewMode != null) {
            chatRequest.getData().put("reviewMode", this.nextReviewMode);
        }
        this.nextReviewMode = null;

        // DC-1322: 요청별 모델 오버라이드. 미지정 시 필드 자체를 생략 → Runtime이 설정된
        // 모델을 그대로 사용(하위호환). chatMode/editMode 와 달리 send 후 리셋하지 않는다 —
        // 사용자가 다시 바꾸거나 새 채팅을 시작하기 전까지 매 요청에 계속 실려야 한다.
        if (chatRequest.getData() != null && this.selectedModel != null && !this.selectedModel.isBlank()) {
            chatRequest.getData().put("model", this.selectedModel);
        }

        // 생각 강도 — 사용자가 이 대화에서 명시적으로 고른 값만 그대로 싣는다.
        // 턴 도중 입력(midTurnInject) 요청에는 싣지 않는다 — 그 요청은 진행 중인 턴에
        // 추가하는 것이라 강도 변경 대상이 아니라 다음 정규 턴부터 적용되는 것이 원칙이다.
        if (!midTurnInject && chatRequest.getData() != null) {
            reasoningEffortState.applyToChatRequestData(chatRequest.getData(), this.chatSessionId);
        }

        if(!DavisPreferenceUtil.isUseServerSession()) {
        	// 히스토리 저장 (사용자 메시지)
        	if (historyManager != null) {
        		historyManager.record(chatRequest);
        	}
        }

        String rawMessage = MessageFactory.serialize(chatRequest);
        sendMessageDirect(rawMessage);

        // 전송 완료 후 리소스 목록 clear
        repository.clearAllResources();
        logger.debug("Context files sent and cleared: {} files", resources.size());

        return chatRequest.getReqId();
    }

    /**
     * 자동 컨텍스트 수집: 최근 수정된 파일을 editorInfo.autoContext에 추가.
     * 이미 contextFiles에 포함된 파일은 제외하고, 활성 프로젝트 범위로 제한.
     */
    private void collectAutoContext(EditorInfoExtractor.EditorInfo editorInfo) {
        try {
            RecentFileTracker tracker = RecentFileTracker.getInstance();

            // 이미 포함된 파일 경로 수집 (contextFiles + openEditors의 파일)
            java.util.List<String> excludePaths = new java.util.ArrayList<>();
            if (editorInfo.contextFiles != null) {
                for (EditorInfoExtractor.ContextFile cf : editorInfo.contextFiles) {
                    excludePaths.add(cf.filePath);
                }
            }
            if (editorInfo.activeEditor != null && editorInfo.activeEditor.filePath != null) {
                excludePaths.add(editorInfo.activeEditor.filePath);
            }

            // 활성 프로젝트 결정 (DC-505):
            //   1순위: activeEditor.project (편집 중인 파일의 프로젝트)
            //   2순위: editorInfo.activeProject (프로젝트 탐색기 등에서 선택된 프로젝트)
            // 둘 다 null이면 unfiltered (모든 프로젝트의 최근 파일 반환).
            IProject activeProject = null;
            if (editorInfo.activeEditor != null && editorInfo.activeEditor.project != null) {
                activeProject = editorInfo.activeEditor.project;
            } else if (editorInfo.activeProject != null && !editorInfo.activeProject.isEmpty()) {
                try {
                    IProject byName = ResourcesPlugin
                        .getWorkspace().getRoot().getProject(editorInfo.activeProject);
                    if (byName != null && byName.exists()) {
                        activeProject = byName;
                    }
                } catch (Exception e) {
                    logger.debug("activeProject lookup failed for '{}': {}",
                        editorInfo.activeProject, e.getMessage());
                }
            }

            java.util.List<String> recentFiles = tracker.getRecentFiles(activeProject, excludePaths);

            for (String filePath : recentFiles) {
                editorInfo.autoContext.add(new EditorInfoExtractor.ContextFile(filePath, "file"));
            }

            if (!recentFiles.isEmpty()) {
                logger.debug("Auto context collected: {} recently modified files", recentFiles.size());
            }
        } catch (Exception e) {
            logger.debug("Failed to collect auto context: {}", e.getMessage());
        }
    }

    /** 관리 서버 연결 실패로 인증 대기 중 — auth 외 요청을 보내지 않는다. 대기를 관리하는 화면이 켜고 끈다. */
    private volatile boolean authWaiting = false;
    private volatile java.util.function.Consumer<String> authWaitingBlockedHandler = null;

    /**
     * @param waiting   인증 대기 여부
     * @param onBlocked 대기 중 막은 요청을 화면에 알리는 동작(원문을 받는다). 대기를 끝낼 때는 null
     */
    public void setAuthWaiting(boolean waiting, java.util.function.Consumer<String> onBlocked) {
        this.authWaitingBlockedHandler = onBlocked;
        this.authWaiting = waiting;
    }

    /** @return 소켓이 열려 있어 실제로 나갔으면 true. */
    public boolean sendWebSocketMessage(WebSocketMessage message) {
        String rawMessage = MessageFactory.serialize(message);
        return sendMessageDirect(rawMessage);
    }

    public String invokeTool(String toolName, Map<String, Object> toolArgs, String chatId) {
        return invokeTool(toolName, toolArgs, chatId, false);
    }

    /**
     * 경로 B — {@code tool_invoke} 를 내보내고 응답 매칭에 쓸 reqId 를 돌려준다.
     *
     * <p><b>전송에 실패하면 {@code null} 이다.</b> 소켓이 닫혀 있으면 메시지는 조용히 버려지는데,
     * 그때도 reqId 를 돌려주면 호출자가 오지 않을 {@code tool_result} 를 30초 상한까지 기다린 뒤
     * "결과를 받지 못했습니다" 로 끝난다 — 원인이 단절임을 즉시 알 수 있는데도 30초를 쓴다.
     * VSCode {@code AiWebsocket.invokeTool} 이 미연결 시 {@code ToolInvokeDisconnectedError} 로
     * 즉시 거절하는 것과 같은 처리다.
     *
     * @return 발급된 reqId, 전송하지 못했으면 {@code null}
     */
    public String invokeTool(String toolName, Map<String, Object> toolArgs, String chatId, boolean requiresRuntimeApproval) {
        String resolvedChatId = (chatId != null && !chatId.trim().isEmpty()) ? chatId : chatSessionId;
        WebSocketMessage message = MessageFactory.createToolInvoke(toolName, toolArgs, resolvedChatId, requiresRuntimeApproval);
        if (!sendWebSocketMessage(message)) {
            logger.warn("tool_invoke 전송 실패 — 소켓이 닫혀 있다: tool={}", toolName);
            return null;
        }
        return message.getReqId();
    }

    public String getRuntimeHttpUrl() {
        return RuntimeManager.getInstance().getRuntimeUrl();
    }

    public String getRuntimeSessionId() {
        return runtimeSessionId;
    }

    public String getChatSessionId() {
        return chatSessionId;
    }

    /**
     * DC-810 — chat/apply_proposed_diff 송신 후 Runtime(DC-809) 응답을 비동기로 대기한다.
     * 응답은 {@link #receiveMessage}에서 replyTo(=보낸 reqId)로 매칭되어 future 를 완료한다.
     * 30초 초과 시 {@link TimeoutException}으로 완료된다.
     *
     * @param requestId 원 chat request 의 reqId (= Runtime external_request_id)
     * @param diffId 적용 대상 diff 식별자
     * @param expectedAfterHash 적용 후 기대 해시 (null 허용)
     * @return Runtime 응답 data({status, appliedDiff?, error?, ...})
     */
    public CompletableFuture<Map<String, Object>> sendApplyProposedDiff(
            String requestId, String diffId, String expectedAfterHash) {
        WebSocketMessage msg = MessageFactory.createApplyProposedDiff(requestId, diffId, expectedAfterHash);
        return sendProposedDiffAndWait(msg);
    }

    /**
     * DC-810 — chat/reject_proposed_diff 송신 후 Runtime(DC-809) 응답을 비동기로 대기한다.
     *
     * @param requestId 원 chat request 의 reqId (= Runtime external_request_id)
     * @param diffId 거절 대상 diff 식별자 (null 이면 turn 일괄 거절)
     * @param reason 거절 사유 (null 허용)
     * @return Runtime 응답 data({status, rejectedDiff?, filesRestored?, error?, ...})
     */
    public CompletableFuture<Map<String, Object>> sendRejectProposedDiff(
            String requestId, String diffId, String reason) {
        WebSocketMessage msg = MessageFactory.createRejectProposedDiff(requestId, diffId, reason);
        return sendProposedDiffAndWait(msg);
    }

    /**
     * DC-810 — 머지 판정 RPC 송신 + 응답 대기 공통 경로 (DiffEngineClient.sendAndWait 미러).
     * reqId 로 future 를 등록하고, 타임아웃을 스케줄한 뒤 메시지를 보낸다.
     */
    private CompletableFuture<Map<String, Object>> sendProposedDiffAndWait(WebSocketMessage msg) {
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        final String reqId = msg.getReqId();

        ScheduledFuture<?> timeout = scheduler.schedule(() -> {
            CompletableFuture<Map<String, Object>> removed = proposedDiffPending.remove(reqId);
            if (removed != null) {
                removed.completeExceptionally(
                    new TimeoutException("Proposed-diff request timeout: " + msg.getAction()));
            }
        }, PROPOSED_DIFF_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        future.whenComplete((result, ex) -> timeout.cancel(false));

        proposedDiffPending.put(reqId, future);
        sendWebSocketMessage(msg);
        return future;
    }

    /**
     * DC-810 — chat-kind 머지 판정 응답을 가로채 대기 중 future 를 완료한다.
     * {@link #receiveMessage}가 일반 chat 처리로 넘기기 전에 호출한다.
     *
     * @return 머지 판정 응답이라 소비했으면 true (이후 처리 중단)
     */
    private boolean handleProposedDiffResponse(WebSocketMessage wsMessage) {
        String replyTo = wsMessage.getReplyTo();
        if (replyTo == null) {
            return false;
        }
        CompletableFuture<Map<String, Object>> future = proposedDiffPending.remove(replyTo);
        if (future == null) {
            return false;
        }
        future.complete(wsMessage.getData());
        return true;
    }

    /**
     * DC-878: Send llm_config_set to Runtime (apply personal LLM settings).
     *
     * @param config Personal LLM configuration
     * @param apiKey API key (empty = keep existing)
     */
    public void sendLlmConfigSet(
        com.skax.davis.ui.preference.PersonalLlmConfig config,
        String apiKey
    ) {
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("llm_config")
                .action("llm_config_set")
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .addData("enabled", config.enabled())
                .addData("provider_type", config.providerType())
                .addData("model", config.model())
                .addData("base_url", config.baseUrl())
                .addData("api_key", apiKey != null ? apiKey : "")
                .build();

            sendWebSocketMessage(msg);
            logger.debug("llm_config_set sent: enabled={}, provider={}, model={}", config.enabled(),
                config.providerType(), config.model());
        } catch (Exception e) {
            logger.error("Failed to send llm_config_set: {}", e.getMessage());
        }
    }

    /**
     * DC-878: Send llm_config_test to Runtime (test personal LLM connection).
     *
     * @param config Personal LLM configuration
     * @param apiKey API key
     */
    public void sendLlmConfigTest(
        com.skax.davis.ui.preference.PersonalLlmConfig config,
        String apiKey
    ) {
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("llm_config")
                .action("llm_config_test")
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .addData("enabled", config.enabled())
                .addData("provider_type", config.providerType())
                .addData("model", config.model())
                .addData("base_url", config.baseUrl())
                .addData("api_key", apiKey != null ? apiKey : "")
                .build();

            sendWebSocketMessage(msg);
            logger.debug("llm_config_test sent: provider={}, model={}", config.providerType(), config.model());
        } catch (Exception e) {
            logger.error("Failed to send llm_config_test: {}", e.getMessage());
        }
    }

    /**
     * DC-1319: Send llm_config_models to Runtime (query models available at an endpoint).
     * model/enabled 불필요 — provider_type + base_url만 필수(Runtime 검증).
     *
     * @param providerType LLM provider (vllm, ollama, openai, openrouter, azure)
     * @param baseUrl endpoint base URL
     * @param apiKey API key (optional — Ollama 등은 불필요)
     */
    public void sendLlmConfigModels(String providerType, String baseUrl, String apiKey) {
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("llm_config")
                .action("llm_config_models")
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .addData("provider_type", providerType)
                .addData("base_url", baseUrl)
                .addData("api_key", apiKey != null ? apiKey : "")
                .build();

            sendWebSocketMessage(msg);
            logger.debug("llm_config_models sent: provider={}, baseUrl={}", providerType, baseUrl);
        } catch (Exception e) {
            logger.error("Failed to send llm_config_models: {}", e.getMessage());
        }
    }

    /**
     * DC-878: Send llm_config_status request to Runtime.
     */
    public void sendLlmConfigStatus() {
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("llm_config")
                .action("llm_config_status")
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .data(new java.util.HashMap<>())
                .build();

            sendWebSocketMessage(msg);
            logger.debug("llm_config_status sent");
        } catch (Exception e) {
            logger.error("Failed to send llm_config_status: {}", e.getMessage());
        }
    }

    // ── DC-1225: Personal MCP Server Credentials (stdio only) ──

    /**
     * DC-1225: Send mcp_config_set to Runtime (apply or clear one server's personal credentials).
     * enabled=false or empty credentials clears the server's stored personal credentials.
     *
     * <p>Returns the request's reqId so the caller can match the async ack/error response —
     * unlike llm_config (single global config), mcp_config responses don't reliably carry
     * server_name, so callers with multiple servers in flight must track by reqId.
     *
     * @param serverName MCP server name
     * @param credentials personal credential key→value map
     * @param enabled apply (true) or clear (false)
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendMcpConfigSet(String serverName, java.util.Map<String, String> credentials, boolean enabled) {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("mcp_config")
                .action("mcp_config_set")
                .reqId(reqId)
                .addData("server_name", serverName)
                .addData("enabled", enabled)
                .addData("credentials", credentials != null ? credentials : new java.util.HashMap<>())
                .build();

            sendWebSocketMessage(msg);
            logger.debug("mcp_config_set sent: server={}, enabled={}", serverName, enabled);
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send mcp_config_set: {}", e.getMessage());
            return null;
        }
    }

    /**
     * DC-1225: Send mcp_config_test to Runtime (one-off connection test, not persisted).
     *
     * @param serverName MCP server name
     * @param credentials personal credential key→value map to test with
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendMcpConfigTest(String serverName, java.util.Map<String, String> credentials) {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("mcp_config")
                .action("mcp_config_test")
                .reqId(reqId)
                .addData("server_name", serverName)
                .addData("enabled", true)
                .addData("credentials", credentials != null ? credentials : new java.util.HashMap<>())
                .build();

            sendWebSocketMessage(msg);
            logger.debug("mcp_config_test sent: server={}", serverName);
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send mcp_config_test: {}", e.getMessage());
            return null;
        }
    }

    /**
     * DC-1225: Send mcp_config_status request to Runtime (query personal-eligible server
     * list + credential schema + policy).
     *
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendMcpConfigStatus() {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("mcp_config")
                .action("mcp_config_status")
                .reqId(reqId)
                .addData("server_name", null)
                .addData("enabled", true)
                .addData("credentials", new java.util.HashMap<>())
                .build();

            sendWebSocketMessage(msg);
            logger.debug("mcp_config_status sent");
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send mcp_config_status: {}", e.getMessage());
            return null;
        }
    }

    // ── DC-1929: 설정 새로고침(config_reload) / 반영 시점 조회(config_status) ──
    // chatId 불필요(프로젝트 스코프) — Runtime 픽스처도 chatId: null.

    /**
     * DC-1929: Send config_reload to Runtime — 캐시 무효화 + orchestrator 명시 리셋을 트리거한다.
     * 결과(성공/실패, "다음 요청부터 적용됩니다" 류 메시지)는 kind=agent_config 응답으로 비동기 push.
     *
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendConfigReload() {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.AGENT_CONFIG)
                .action("config_reload")
                .reqId(reqId)
                .data(new java.util.HashMap<>())
                .build();
            sendWebSocketMessage(msg);
            logger.debug("config_reload sent");
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send config_reload: {}", e.getMessage());
            return null;
        }
    }

    /**
     * DC-1929: Send config_status to Runtime — 각 설정 항목의 다음 자동 갱신까지 남은 시간을
     * 조회한다(호버 툴팁용, 매번 새로 조회 — 캐시하지 않음).
     *
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendConfigStatus() {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.AGENT_CONFIG)
                .action("config_status")
                .reqId(reqId)
                .data(new java.util.HashMap<>())
                .build();
            sendWebSocketMessage(msg);
            logger.debug("config_status sent");
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send config_status: {}", e.getMessage());
            return null;
        }
    }

    // ── DC-1502: 이 PC에 저장된 도구 허용 설정(local_allow/session_allow) 조회·해제 ──

    /**
     * DC-1502: Send tool_permission_status to Runtime (local_allow(현재 프로젝트) +
     * session_allow(chatId가 있으면 해당 대화) 통합 조회).
     *
     * @param chatId 세션 룰도 함께 조회하려면 현재 대화의 chatId, 없으면 null(local만 조회)
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendToolPermissionStatus(String chatId) {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage.Builder builder = WebSocketMessage.builder()
                .kind("tool_permission")
                .action("tool_permission_status")
                .reqId(reqId)
                .addData("rule_id", null)
                .addData("source", null);
            if (chatId != null) {
                builder.chatId(chatId);
            }
            sendWebSocketMessage(builder.build());
            logger.debug("tool_permission_status sent");
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send tool_permission_status: {}", e.getMessage());
            return null;
        }
    }

    /**
     * DC-1502: Send tool_permission_revoke to Runtime (rule_id 단위 개별 해제).
     *
     * @param ruleId 해제할 룰의 rule_id
     * @param source "local" | "session"
     * @param chatId source="session"이면 필수(해당 대화의 session 룰 저장소를 식별)
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendToolPermissionRevoke(String ruleId, String source, String chatId) {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage.Builder builder = WebSocketMessage.builder()
                .kind("tool_permission")
                .action("tool_permission_revoke")
                .reqId(reqId)
                .addData("rule_id", ruleId)
                .addData("source", source);
            if (chatId != null) {
                builder.chatId(chatId);
            }
            sendWebSocketMessage(builder.build());
            logger.debug("tool_permission_revoke sent: ruleId={}, source={}", ruleId, source);
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send tool_permission_revoke: {}", e.getMessage());
            return null;
        }
    }

    /**
     * DC-1502: Send tool_permission_reset to Runtime (현재 프로젝트의 local 룰 전체 +
     * chatId가 있으면 해당 대화의 session 룰 전체 초기화).
     *
     * @param chatId 세션 룰도 함께 초기화하려면 현재 대화의 chatId, 없으면 null(local만 초기화)
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendToolPermissionReset(String chatId) {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage.Builder builder = WebSocketMessage.builder()
                .kind("tool_permission")
                .action("tool_permission_reset")
                .reqId(reqId)
                .addData("rule_id", null)
                .addData("source", null);
            if (chatId != null) {
                builder.chatId(chatId);
            }
            sendWebSocketMessage(builder.build());
            logger.debug("tool_permission_reset sent");
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send tool_permission_reset: {}", e.getMessage());
            return null;
        }
    }

    // ── DC-1227: 개인 원격 MCP OAuth 2.1 로그인 ──

    /**
     * DC-1227: Send mcp_oauth_start to Runtime (begin OAuth login for a remote server).
     * Runtime acks immediately (browser opening) and pushes mcp_oauth_complete asynchronously
     * once the callback is received.
     *
     * @param serverName MCP server name
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendMcpOAuthStart(String serverName) {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("mcp_config")
                .action("mcp_oauth_start")
                .reqId(reqId)
                .addData("server_name", serverName)
                .build();

            sendWebSocketMessage(msg);
            logger.debug("mcp_oauth_start sent: server={}", serverName);
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send mcp_oauth_start: {}", e.getMessage());
            return null;
        }
    }

    /**
     * DC-1227: Send mcp_oauth_status to Runtime (query OAuth login state for eligible servers).
     *
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendMcpOAuthStatus() {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("mcp_config")
                .action("mcp_oauth_status")
                .reqId(reqId)
                .build();

            sendWebSocketMessage(msg);
            logger.debug("mcp_oauth_status sent");
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send mcp_oauth_status: {}", e.getMessage());
            return null;
        }
    }

    /**
     * DC-1227: Send mcp_oauth_restore to Runtime (silently re-derive an access_token from a
     * stored refresh_token on session start, no browser).
     *
     * @param serverName MCP server name
     * @param refreshToken stored refresh_token
     * @param clientId stored client_id
     * @param tokenEndpoint stored token_endpoint
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendMcpOAuthRestore(String serverName, String refreshToken, String clientId, String tokenEndpoint) {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            java.util.Map<String, String> credentials = new java.util.HashMap<>();
            credentials.put("refresh_token", refreshToken);
            credentials.put("client_id", clientId);
            credentials.put("token_endpoint", tokenEndpoint);

            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("mcp_config")
                .action("mcp_oauth_restore")
                .reqId(reqId)
                .addData("server_name", serverName)
                .addData("credentials", credentials)
                .build();

            sendWebSocketMessage(msg);
            logger.debug("mcp_oauth_restore sent: server={}", serverName);
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send mcp_oauth_restore: {}", e.getMessage());
            return null;
        }
    }

    /**
     * DC-1227: Send mcp_oauth_logout to Runtime (revoke/clear a server's OAuth token).
     *
     * @param serverName MCP server name
     * @return the reqId of the sent request, or null if sending failed
     */
    public String sendMcpOAuthLogout(String serverName) {
        try {
            String reqId = com.skax.davis.util.PluginUniqueId.createReqId();
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind("mcp_config")
                .action("mcp_oauth_logout")
                .reqId(reqId)
                .addData("server_name", serverName)
                .build();

            sendWebSocketMessage(msg);
            logger.debug("mcp_oauth_logout sent: server={}", serverName);
            return reqId;
        } catch (Exception e) {
            logger.error("Failed to send mcp_oauth_logout: {}", e.getMessage());
            return null;
        }
    }

    // ── DC-777: Worktree status / exit ──

    /**
     * DC-777: Send worktree_status request (IDE → Runtime: query current worktree status).
     * Runtime replies with kind=worktree action=worktree_status (상태바 동기화).
     */
    public void sendWorktreeStatus() {
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.WORKTREE)
                .action(WorktreeAction.WORKTREE_STATUS)
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .data(new java.util.HashMap<>())
                .build();

            sendWebSocketMessage(msg);
            logger.debug("worktree_status sent");
        } catch (Exception e) {
            logger.error("Failed to send worktree_status: {}", e.getMessage());
        }
    }

    /**
     * DC-777: Send worktree_exit request (IDE → Runtime: integrate/abandon worktree).
     * 변경은 매 turn 자동 커밋되므로 보존(keep) 단계는 없다 — mode는 'merge' | 'discard'.
     *
     * @param mode "merge"(원본 브랜치로 병합) | "discard"(worktree·브랜치 삭제)
     */
    public void sendWorktreeExit(String mode) {
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.WORKTREE)
                .action(WorktreeAction.WORKTREE_EXIT)
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .addData("mode", mode)
                .build();

            sendWebSocketMessage(msg);
            logger.debug("worktree_exit sent: mode={}", mode);
        } catch (Exception e) {
            logger.error("Failed to send worktree_exit: {}", e.getMessage());
        }
    }

    /**
     * Send loop_list request (IDE → Runtime: 세션 루프 목록 — 활성+종료). 본문 없음.
     * 인증 완료(proceedAfterAuth) 후에만 호출된다 — 인증 전 kind=loop 발신은 Runtime
     * 인증 게이트의 AUTH_REQUIRED 응답을 유발해 재인증 카운터를 오염시킨다.
     */
    public void sendLoopList() {
        if (!isConnected()) {
            return;
        }
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.LOOP)
                .action(LoopAction.LOOP_LIST)
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .data(new java.util.HashMap<>())
                .build();

            sendWebSocketMessage(msg);
            logger.debug("loop_list sent");
        } catch (Exception e) {
            logger.error("Failed to send loop_list: {}", e.getMessage());
        }
    }

    /**
     * Send loop_status request (IDE → Runtime: 단건 상태 조회).
     */
    public void sendLoopStatus(String loopId) {
        if (!isConnected()) {
            return;
        }
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.LOOP)
                .action(LoopAction.LOOP_STATUS)
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .addData("loopId", loopId)
                .build();

            sendWebSocketMessage(msg);
            logger.debug("loop_status sent: loopId={}", loopId);
        } catch (Exception e) {
            logger.error("Failed to send loop_status: {}", e.getMessage());
        }
    }

    /**
     * Send loop_cancel request (IDE → Runtime: 사용자 취소 — 실행 중 반복도 중단).
     */
    public void sendLoopCancel(String loopId) {
        if (!isConnected()) {
            logger.warn("Not connected, cannot send loop_cancel");
            return;
        }
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.LOOP)
                .action(LoopAction.LOOP_CANCEL)
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .addData("loopId", loopId)
                .build();

            sendWebSocketMessage(msg);
            logger.info("loop_cancel sent: loopId={} reqId={}", loopId, msg.getReqId());
        } catch (Exception e) {
            logger.error("Failed to send loop_cancel: {}", e.getMessage());
        }
    }

    // ── Background Job: list / status / cancel ──
    // 생성은 kind=job 액션이 아니다 — run_command(background=true) 도구 호출이 유일한 생성 경로.

    /**
     * job 메시지 처리 — 잡 broker 로 envelope 원문 전달.
     * 목록 계산(job_status upsert·종결 sticky·job_list 교체)은 webview 의 공통 모듈
     * axgentic-jobs 리듀서가 한다 — 여기서는 거부(ok=false) 표면화와 전달만.
     */
    private void handleJobMessage(WebSocketMessage wsMessage) {
        try {
            String action = wsMessage.getAction();
            java.util.Map<String, Object> data = wsMessage.getData();
            if (data == null) {
                data = new java.util.HashMap<>();
            }

            if ((JobAction.JOB_STATUS.equals(action) || JobAction.JOB_CANCEL.equals(action))
                    && Boolean.FALSE.equals(data.get("ok"))) {
                // 미존재·스코프 밖·kill 실패 등 거부 사유는 Runtime message 를 그대로 표면화.
                // 거부 응답의 job 은 null 이라 webview 리듀서는 무변경 — 전달은 해도 무해하다.
                String message = asString(data.get("message"));
                JobEventBroker.getInstance().notifyRejected(
                    message != null && !message.isEmpty() ? message : "잡 요청이 거부되었습니다.");
            }

            java.util.Map<String, Object> envelope = new java.util.HashMap<>();
            envelope.put("kind", wsMessage.getKind());
            envelope.put("action", action);
            envelope.put("replyTo", wsMessage.getReplyTo());
            envelope.put("data", data);
            JobEventBroker.getInstance().publish(envelope);
        } catch (Exception e) {
            logger.warn("Failed to handle job message: {}", e.getMessage());
        }
    }

    /**
     * Send job_list request (IDE → Runtime: 세션 워크스페이스 잡 목록). 본문 없음.
     * loop_list 와 같은 인증 게이트 — 인증 전 발신은 AUTH_REQUIRED 오탐을 만든다.
     */
    public void sendJobList() {
        if (!isConnected()) {
            return;
        }
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.JOB)
                .action(JobAction.JOB_LIST)
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .data(new java.util.HashMap<>())
                .build();

            sendWebSocketMessage(msg);
            logger.debug("job_list sent");
        } catch (Exception e) {
            logger.error("Failed to send job_list: {}", e.getMessage());
        }
    }

    /**
     * Send job_status request (IDE → Runtime: 단건 상태 조회).
     */
    public void sendJobStatus(String jobId) {
        if (!isConnected()) {
            return;
        }
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.JOB)
                .action(JobAction.JOB_STATUS)
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .addData("jobId", jobId)
                .build();

            sendWebSocketMessage(msg);
            logger.debug("job_status sent: jobId={}", jobId);
        } catch (Exception e) {
            logger.error("Failed to send job_status: {}", e.getMessage());
        }
    }

    /**
     * Send job_cancel request (IDE → Runtime: 사용자 취소 — running 잡 kill).
     */
    public void sendJobCancel(String jobId) {
        if (!isConnected()) {
            logger.warn("Not connected, cannot send job_cancel");
            return;
        }
        try {
            WebSocketMessage msg = WebSocketMessage.builder()
                .kind(MessageKind.JOB)
                .action(JobAction.JOB_CANCEL)
                .reqId(com.skax.davis.util.PluginUniqueId.createReqId())
                .addData("jobId", jobId)
                .build();

            sendWebSocketMessage(msg);
            logger.info("job_cancel sent: jobId={} reqId={}", jobId, msg.getReqId());
        } catch (Exception e) {
            logger.error("Failed to send job_cancel: {}", e.getMessage());
        }
    }

    /**
     * Sends tool_approval_response to Runtime (graph resume).
     */
    public void cancelToolApprovalTimeout(String requestId) {
        interruptManager.cancelTimeout(requestId);
    }

    public void scheduleToolApprovalSafetyTimeout(String requestId, String chatId, String turnReqId) {
        interruptManager.scheduleSafetyTimeout(requestId, chatId, turnReqId);
    }

    public boolean handleUserQuestionIncoming(String questionId) {
        return interruptManager.handleUserQuestionIncoming(questionId);
    }

    public boolean handleToolApprovalIncoming(
            String requestId, String toolName, String chatId, String turnReqId) {
        return interruptManager.handleToolApprovalIncoming(requestId, toolName, chatId, turnReqId);
    }

    public void scheduleUserQuestionSafetyTimeout(String questionId, String chatId, String turnReqId) {
        interruptManager.scheduleUserQuestionSafetyTimeout(questionId, chatId, turnReqId);
    }

    public void cancelUserQuestionTimeout(String questionId) {
        interruptManager.cancelUserQuestionTimeout(questionId);
    }

    public void cancelTimeout(String requestId) {
        interruptManager.cancelTimeout(requestId);
    }

    public void cancelPlanTimeout(String planId) {
        interruptManager.cancelPlanTimeout(planId);
    }

    /** Runtime 이 응답 없이 끝낸 확인 요청 id 를 대기 목록에서 지운다 (응답은 보내지 않는다). */
    public void expireInterrupts(java.util.Collection<String> ids) {
        interruptManager.expireInterrupts(ids);
    }

    /** 대기 기록을 응답 없이 모두 지운다 — 다른 대화를 불러올 때 (DC-2648). */
    public void forgetAllInterrupts() {
        interruptManager.forgetAll();
    }

    /** HIL 응답 대기 중인지 (표시·대기 중 interrupt 존재 여부) — 중단 no-op 판정용. */
    public boolean hasActiveInterrupts() {
        return interruptManager.hasActiveInterrupts();
    }

    public void sendToolApprovalResponse(String requestId, boolean approved, String comment, String chatId, String turnReqId) {
        sendToolApprovalResponse(requestId, approved, comment, chatId, turnReqId, null);
    }

    /**
     * DC-660/DC-921: followUp='session_allow'|'local_allow' 시 Runtime이 각각 chat_id/project_id
     * 한정 영속 룰을 등록한다. 이후 동일 도구 호출은 Runtime이 interrupt 자체를 호출하지 않는다.
     * (구 DC-966 autoApprove 플래그는 session_allow로 흡수 — 클라이언트 측 세션 캐시는 cross-chat
     * 누수 위험이 있어 제거됨. followUp이 null/empty 면 "이번만" — 영속 룰 등록 없음.)
     */
    public void sendToolApprovalResponse(String requestId, boolean approved, String comment, String chatId, String turnReqId, String followUp) {
        sendToolApprovalResponse(requestId, approved, comment, chatId, turnReqId, followUp, null);
    }

    public void sendToolApprovalResponse(String requestId, boolean approved, String comment, String chatId, String turnReqId, String followUp, Integer writeAccessVersion) {
        WebSocketMessage.Builder builder = WebSocketMessage.builder()
                .kind(com.skax.davis.ui.chat.protocol.MessageKind.CHAT)
                .action(com.skax.davis.ui.chat.protocol.ChatAction.TOOL_APPROVAL_RESPONSE)
                .reqId(turnReqId != null ? turnReqId : com.skax.davis.util.PluginUniqueId.createReqId())
                .chatId(chatId != null ? chatId : chatSessionId)
                .addData("requestId", requestId)
                .addData("approved", approved)
                .addData("comment", comment != null ? comment : "");
        if (Integer.valueOf(1).equals(writeAccessVersion)) {
            builder.addData("writeAccessVersion", 1);
        } else if (followUp != null && !followUp.isEmpty()) {
            builder.addData("followUp", followUp);
        }
        sendMessageDirect(MessageFactory.serialize(builder.build()));
        logger.debug("DC-631 tool_approval_response sent — requestId={} approved={} followUp={} chatId={} reqId(turn)={}", requestId, approved, followUp, chatId, turnReqId);
    }

    /**
     * DC-776: Sends plan_approval_response to Runtime for HIL (propose_plan) resume.
     */
    public void sendPlanApprovalResponse(String planId, boolean approved, String comment, String chatId, String turnReqId) {
        String resolvedChatId = (chatId != null && !chatId.isEmpty()) ? chatId : chatSessionId;
        WebSocketMessage msg = WebSocketMessage.builder()
                .kind(com.skax.davis.ui.chat.protocol.MessageKind.CHAT)
                .action(com.skax.davis.ui.chat.protocol.ChatAction.PLAN_APPROVAL_RESPONSE)
                .reqId(turnReqId != null ? turnReqId : com.skax.davis.util.PluginUniqueId.createReqId())
                .chatId(resolvedChatId)
                .addData("planId", planId)
                .addData("planApproved", approved)
                .addData("planComment", comment != null ? comment : "")
                .build();
        sendMessageDirect(MessageFactory.serialize(msg));
        logger.debug("DC-776 plan_approval_response sent — planId={} approved={} chatId={}", planId, approved, chatId);
    }

    public boolean handlePlanApprovalIncoming(String planId) {
        return interruptManager.handlePlanApprovalIncoming(planId);
    }

    public void schedulePlanSafetyTimeout(String planId, String chatId, String turnReqId) {
        interruptManager.schedulePlanSafetyTimeout(planId, chatId, turnReqId);
    }

    public void cancelPlanApprovalTimeout(String planId) {
        interruptManager.cancelPlanTimeout(planId);
    }

    /**
     * DC-631: Sends user_answer to Runtime for HIL (ask_user) resume.
     * answer null = 취소 신호(Runtime이 취소 상황 설명으로 정규화) — ""(빈 제출)와 구분.
     */
    public void sendUserAnswer(String questionId, String answer, String chatId, String turnReqId) {
        String resolvedChatId = (chatId != null && !chatId.isEmpty()) ? chatId : chatSessionId;
        WebSocketMessage msg = WebSocketMessage.builder()
                .kind(com.skax.davis.ui.chat.protocol.MessageKind.CHAT)
                .action(com.skax.davis.ui.chat.protocol.ChatAction.USER_ANSWER)
                .reqId(turnReqId != null ? turnReqId : com.skax.davis.util.PluginUniqueId.createReqId())
                .chatId(resolvedChatId)
                .addData("questionId", questionId)
                .addData("answer", answer)
                .build();
        sendMessageDirect(MessageFactory.serialize(msg));
        logger.debug("DC-631 user_answer sent — questionId={} chatId={} jsTurnReqId={} reqId(turn)={}", questionId, resolvedChatId, turnReqId, msg.getReqId());
    }

    /**
     * 소켓이 열려 있을 때만 실제로 내보낸다.
     *
     * @return 전송했으면 true. false 는 <b>버려졌다</b>는 뜻이다 — 응답을 기다리는 호출자
     *     ({@link #invokeTool})는 이 값을 확인해야 오지 않을 응답을 상한까지 기다리지 않는다.
     */
    private boolean sendMessageDirect(String rawMessage) {
        if (com.skax.davis.runtime.status.AuthServerRetry.blocksOutbound(authWaiting, rawMessage)) {
            logger.warn("Not sent while waiting for authentication (management server unreachable)");
            java.util.function.Consumer<String> handler = authWaitingBlockedHandler;
            if (handler != null) {
                handler.accept(rawMessage);
            }
            return false;
        }
        WebSocketClient current = client();
        if (current != null && current.isOpen()) {
            logger.debug("[rawSendMessage >>>] {}", rawMessage);
            outboundRequestCache.remember(rawMessage);
            current.send(rawMessage);
            return true;
        }
        return false;
    }

    /**************************************************************
     * 
     * listener control 
     * 
     **************************************************************/

    public void addListener(ChatEventListener listener) {
        listeners.add(listener);
    }

    public void removeListener(ChatEventListener listener) {
        listeners.remove(listener);
    }

    public void setDiffController(DiffController controller) {
        this.diffController = controller;
    }

    public DiffController getDiffController() {
        return this.diffController;
    }

    /**************************************************************
     *
     * listener events
     *
     **************************************************************/

    /**
     * DCI-676: ADR-007 system/ping 빠른 경로 처리.
     *
     * Runtime이 30s마다 보내는 {kind:"system", action:"ping", ping_id:X}을 감지하여
     * 같은 ping_id로 pong을 회신하고 watchdog timer를 reset한다. 이 메시지는
     * RequestEnvelope 파싱·history·listener 어디로도 전파되지 않는다.
     *
     * @return ping이 처리되었으면 true (호출자는 즉시 return)
     */
    private boolean handleSystemPingFast(String rawMessage) {
        // 가벼운 substring 검사로 일반 메시지에는 부담 X
        if (rawMessage == null || rawMessage.length() < 30) {
            return false;
        }
        if (!rawMessage.contains("\"system\"") || !rawMessage.contains("\"ping\"")) {
            return false;
        }
        try {
            com.fasterxml.jackson.databind.JsonNode node =
                MessageFactory.getObjectMapper().readTree(rawMessage);
            if (!"system".equals(node.path("kind").asText(null))
                    || !"ping".equals(node.path("action").asText(null))) {
                return false;
            }
            String pingId = node.path("ping_id").asText(null);
            if (pingId == null || pingId.isEmpty()) {
                return false;
            }
            // Pong 회신 (동일 ping_id echo). Locale-safe ASCII JSON.
            String pong = "{\"kind\":\"system\",\"action\":\"pong\",\"ping_id\":\"" + pingId + "\"}";
            try {
                WebSocketClient current = client();
                if (current != null && current.isOpen()) {
                    current.send(pong);
                }
            } catch (Exception sendEx) {
                logger.debug("Failed to send pong (ping_id={}): {}", pingId, sendEx.getMessage());
            }
            resetPingWatchdog();
            return true;
        } catch (Exception parseEx) {
            // JSON 파싱 실패 → ping 아님으로 간주
            return false;
        }
    }

    /**
     * DCI-676: ping 수신 시 호출. 90초 안에 다음 ping이 없으면 client를 close(4000).
     */
    private void resetPingWatchdog() {
        synchronized (pingWatchdogLock) {
            if (pingWatchdogTask != null) {
                pingWatchdogTask.cancel(false);
            }
            pingWatchdogTask = scheduler.schedule(() -> {
                logger.warn("DCI-676: No ping from server for {}ms — closing connection (code=4000)",
                    PING_WATCHDOG_MS);
                try {
                    WebSocketClient current = client();
                    if (current != null && current.isOpen()) {
                        current.close(4000, "Ping watchdog timeout");
                    }
                } catch (Exception closeEx) {
                    logger.debug("Watchdog close failed: {}", closeEx.getMessage());
                }
            }, PING_WATCHDOG_MS, TimeUnit.MILLISECONDS);
        }
    }

    /**
     * DCI-676: 연결 종료 시 watchdog 정리.
     */
    private void cancelPingWatchdog() {
        synchronized (pingWatchdogLock) {
            if (pingWatchdogTask != null) {
                pingWatchdogTask.cancel(false);
                pingWatchdogTask = null;
            }
        }
    }

    /**
     * Message handler - processes new protocol messages only
     */
    private void receiveMessage(String message) {
        // DCI-676: ADR-007 ping을 빠른 경로에서 swallow (UI/listener에 전파 차단)
        if (handleSystemPingFast(message)) {
            return;
        }

        ChatResponse response = null;
        try {
            // Parse as WebSocketMessage and convert to legacy ChatResponse for compatibility
            WebSocketMessage wsMessage = MessageFactory.parse(message);
            if(!DavisPreferenceUtil.isUseServerSession()) {
            	// 히스토리 저장 (WebSocketMessage 원본 저장)
            	// 단, 히스토리 복원 중에는 저장하지 않음 (중복 방지)
            	if (historyManager != null && !isRestoringHistory) {
            		historyManager.record(wsMessage);
            	}
            }

            // DC-878: Handle personal LLM configuration messages (status, success, error)
            if ("llm_config".equals(wsMessage.getKind())) {
                handleLlmConfigMessage(wsMessage);
                return; // Don't process as chat message
            }

            // DC-1225: Handle personal MCP credential messages (status, success, error)
            if ("mcp_config".equals(wsMessage.getKind())) {
                handleMcpConfigMessage(wsMessage);
                return; // Don't process as chat message
            }

            // DC-1502: 이 PC/이 세션에 저장된 도구 허용 설정 조회·해제 응답 — 설정 UI로 라우팅
            if ("tool_permission".equals(wsMessage.getKind())) {
                handleToolPermissionMessage(wsMessage);
                return; // Don't process as chat message
            }

            // DC-777: worktree 상태/응답 — 상태바 broker로 라우팅 (chat 경로 제외)
            if (MessageKind.WORKTREE.equals(wsMessage.getKind())) {
                handleWorktreeMessage(wsMessage);
                return;
            }

            // 세션 루프 응답/상태 push — 루프 broker로 라우팅 (chat 경로 제외).
            // 선분기 없이 두면 MessageFactory default 분기가 이 응답을 조용히 버려
            // 루프 상태가 갱신되지 않는다.
            if (MessageKind.LOOP.equals(wsMessage.getKind())) {
                handleLoopMessage(wsMessage);
                return;
            }

            // 백그라운드 잡 응답/상태 push/재접속 catch-up — 잡 broker 로 라우팅 (chat 경로 제외).
            // loop 와 같은 이유로 선분기 필수 — 없으면 default 분기가 조용히 버린다.
            if (MessageKind.JOB.equals(wsMessage.getKind())) {
                handleJobMessage(wsMessage);
                return;
            }

            // ADR-036: 현재 세션 작업 경로 push — 작업경로 상태바 broker로 라우팅.
            // workspace kind의 다른 액션(sync/state)은 기존 경로 유지.
            if (MessageKind.WORKSPACE.equals(wsMessage.getKind())
                    && WorkspaceAction.WORKING_DIR_STATE.equals(wsMessage.getAction())) {
                handleWorkingDirMessage(wsMessage);
                return;
            }

            // 사용자 대면 알림 push (kind=notification) — 토스트/알림 센터로 라우팅 (chat 경로 제외).
            // Runtime은 클라이언트 capability 게이팅 없이 발신하므로 여기서 반드시 가로채야 한다 —
            // 방치하면 MessageFactory default 분기가 조용히 버려 사용자가 통지를 못 받는다.
            // 미지 action(향후 확장)은 표시하지 않고 소비만 한다.
            if (MessageKind.NOTIFICATION.equals(wsMessage.getKind())) {
                if (NotificationAction.NOTIFY.equals(wsMessage.getAction())) {
                    NotificationCenter.getInstance().handlePush(wsMessage.getData(), wsMessage.getChatId());
                } else {
                    logger.debug("미지 notification action 무시: {}", wsMessage.getAction());
                }
                // 루프 종료 알림 — 레지스트리에서 endReason 확정치를 재조회해 패널을 갱신한다
                // (토스트 표시는 위 NotificationCenter 몫, 여기서는 상태 동기화 트리거만).
                try {
                    java.util.Map<String, Object> notiData = wsMessage.getData();
                    if (notiData != null && "loop".equals(notiData.get("source"))) {
                        sendLoopList();
                    }
                    // 잡 종결 알림 — 종결 push 는 유실 허용이라 목록 재조회로 확정치를 맞춘다
                    if (notiData != null && "job".equals(notiData.get("source"))) {
                        sendJobList();
                    }
                } catch (Exception e) {
                    logger.debug("루프/잡 종료 알림 후 목록 재조회 실패: {}", e.getMessage());
                }
                return; // Don't process as chat message
            }

            // Handle system announcements from Runtime (push channel)
            if ("system".equals(wsMessage.getKind()) && "announcement".equals(wsMessage.getAction())) {
                try {
                    Object data = wsMessage.getData();
                    if (data != null) {
                        String annJson = new com.fasterxml.jackson.databind.ObjectMapper().writeValueAsString(data);
                        com.skax.davis.ui.announcement.AnnouncementManager.getInstance().handlePushAnnouncement(annJson);
                    }
                } catch (Exception e) {
                    logger.debug("Failed to process announcement push: {}", e.getMessage());
                }
                return; // Don't process as chat message
            }

            if ("system".equals(wsMessage.getKind()) && "connected".equals(wsMessage.getAction())) {
                handleSystemConnected(wsMessage);
                return; // System handshake only updates connection metadata.
            }

            if ("system".equals(wsMessage.getKind()) && "disconnected".equals(wsMessage.getAction())) {
                runtimeSessionId = "";
                return;
            }

            // Diff Engine 메시지 직접 라우팅
            if (MessageKind.DIFF.equals(wsMessage.getKind())) {
                logger.warn("[DC-603-IDE] websocket diff route: action={} replyTo={} streamId={} hasController={}",
                    wsMessage.getAction(), wsMessage.getReplyTo(), wsMessage.getStreamId(), diffController != null);
                if (diffController != null) {
                    diffController.handleMessage(wsMessage);
                } else {
                    logger.warn("[DC-603-IDE] websocket diff route dropped: no DiffController action={}",
                        wsMessage.getAction());
                }
                return;
            }

            // DC-810: 외부 IDE 머지 판정 RPC 응답(apply/reject_proposed_diff_result)을
            // 대기 중 future 로 라우팅한다. 일반 chat 리스너 파이프라인으로는 넘기지 않는다.
            if (handleProposedDiffResponse(wsMessage)) {
                return;
            }

            // 대화 Markdown export 응답/에러 — 대기 future 로 라우팅 (chat 경로 제외).
            // 가로채지 않으면 chat_history/chat_history_export 는 toLegacyChatResponse default
            // 분기의 Unknown-type ERROR 버블이 되고, chat_history/error 는 채팅 에러 버블로 뜬다.
            if (MessageKind.CHAT_HISTORY.equals(wsMessage.getKind())
                    && (ChatAction.CHAT_HISTORY_EXPORT.equals(wsMessage.getAction())
                        || ChatAction.ERROR.equals(wsMessage.getAction()))
                    && handleChatExportReply(wsMessage)) {
                return;
            }

            // user_question 수신 로그 (라우팅 확인용)
            if ("chat".equals(wsMessage.getKind()) && "user_question".equals(wsMessage.getAction())) {
                logger.info("DC-631 user_question received — data={}", wsMessage.getData());
            }

            response = MessageFactory.toLegacyChatResponse(this, wsMessage);

            // Track reqId for responses
            if (wsMessage.getReplyTo() != null) {
                pendingRequests.remove(wsMessage.getReplyTo());
            }

            if(response != null) {
                // Notify all listeners
                for (ChatEventListener listener : listeners) {
                    listener.onMessageReceived(response);
                }
            }

        } catch(Exception ex) {
            logger.error("Error processing message: " + message, ex);
            response = new ChatResponse(ChatResponse.Type.ERROR, "Agent 응답 메시지 처리 중 에러 : " + ex.toString());
            response.setAdditionalErrorMessage(message);
            for (ChatEventListener listener : listeners) {
                listener.onMessageReceived(response);
            }
        }
    }

    
    private void onConnectionEvent(boolean connected) {
        // 기능 확인은 연결마다 한다 — 이미 떠 있는 런타임·이 Eclipse 가 띄운 런타임·외부 런타임 연결이 모두 여기를 지난다
        if (connected) {
            refreshRuntimeFeaturesAsync();
        } else {
            midTurnInputSupported = false;
        }
        for (ChatEventListener listener : listeners) {
        	if(connected) listener.onInitAfterConnected();
            listener.onConnectionStatusChanged(connected);
        }
    }

    /**
     * Runtime의 system/connected 메시지에서 Runtime 세션 ID를 받는다.
     * 통신 규약 호환성은 이 메시지가 아니라 /info 로 판정한다({@link #refreshRuntimeFeaturesAsync()}).
     */
    private void handleSystemConnected(WebSocketMessage wsMessage) {
        try {
            Map<String, Object> dataMap = wsMessage.getData();
            if (dataMap == null) {
                logger.warn("ChatWebSocketManager: system/connected received without data");
                return;
            }
            // WebSocketMessage.data는 Map<String, Object>로 파싱되어 있으므로 ObjectMapper로 재변환
            ObjectMapper mapper = new ObjectMapper();
            SystemData data = mapper.convertValue(dataMap, SystemData.class);
            if (data.getSessionId() != null && !data.getSessionId().trim().isEmpty()) {
                this.runtimeSessionId = data.getSessionId();
                logger.info("ChatWebSocketManager: runtime session ID received: {}...", abbreviate(data.getSessionId(), 8));
            } else {
                logger.warn("ChatWebSocketManager: system/connected has no sessionId. data={}", dataMap);
            }
        } catch (Exception e) {
            logger.debug("Failed to parse system/connected SystemData: " + e.getMessage());
        }
    }

    /**
     * DC-435/DC-436: /info 의 통신 규약 값으로 판정한 호환성을 로그로 남긴다.
     * COMPATIBLE·UNKNOWN(값 없음·조회 실패) info, DEGRADED warn, INCOMPATIBLE error.
     */
    private static void logProtocolCompatibility(RuntimeFeatures features) {
        CompatResult result = features.protocolCompatibility();
        String msg = "ChatWebSocketManager: " + ProtocolCompatibility.resultMessage(
                result, features.protocolVersion, features.runtimeVersion);
        switch (result) {
            case DEGRADED:
                logger.warn(msg);
                break;
            case INCOMPATIBLE:
                logger.error(msg);
                break;
            default:
                logger.info(msg);
                break;
        }
    }

	private void onConnectionError(Exception ex) {
        for (ChatEventListener listener : listeners) {
            listener.onConnectionError(ex);
        }
    }

    private static String abbreviate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max);
    }
    
    private void onReconnectFailed() {
        // DC-593: 사용자/시스템이 의도적으로 종료한 경우(disconnect, forceReconnect)는
        // listener에게 ERROR로 알리지 않고 조용히 정리만 한다.
        boolean wasUserInitiated = userInitiatedDisconnect;
        userInitiatedDisconnect = false; // 다음 비정상 종료가 정상적으로 ERROR로 보고되도록 항상 리셋

        int finalAttemptCount = reconnectAttempts;  // Save before reset
        reconnectAttempts = 0;

        // Reset manual retry flag (의도/비정상 모두 동일하게 정리)
        isManualRetry = false;

        if (wasUserInitiated) {
            logger.debug("WebSocket closed by user/system intent — skipping reconnect failure notification");
            return;
        }

        for (ChatEventListener listener : listeners) {
            listener.onReconnectFailed(finalAttemptCount);
        }
    }

    /**
     * Notify all listeners about connection error
     */
    private void notifyConnectionError(String message) {
        for (ChatEventListener listener : listeners) {
            listener.onConnectionError(new Exception(message));
        }
    }

    /**
     * Start Runtime via Eclipse Job and then connect
     * This shows progress in Eclipse's Progress Bar
     */
    private boolean startRuntimeAndConnect() {
        Job job = new Job("AXGentic Runtime 시작") {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    monitor.beginTask("AXGentic Runtime을 시작하는 중...", IProgressMonitor.UNKNOWN);

                    RuntimeManager runtimeManager = RuntimeManager.getInstance();
                    runtimeManager.start();

                    logger.debug("Runtime started successfully via Job");

                    // Now connect WebSocket
                    monitor.setTaskName("Agent 연결 중...");
                    boolean connected = connectWebSocketInternal();

                    if (connected) {
                        logger.debug("WebSocket connected after Runtime start");
                    } else {
                        logger.warn("WebSocket connection failed after Runtime start");
                    }

                    monitor.done();
                    return Status.OK_STATUS;

                } catch (Exception e) {
                    logger.error("Failed to start Runtime via Job: {}", e.getMessage());

                    // Notify listeners on UI thread
                    Display.getDefault().asyncExec(() -> {
                        notifyConnectionError("Runtime 시작 실패: " + e.getMessage());
                        DavisCodeUI.showRuntimeStartFailure(e);
                    });

                    // 로그와 대화상자로 이미 알렸다 — ERROR 를 돌려주면 플랫폼(ProgressManager)이 "Problem Occurred" 를 하나 더 띄운다
                    return Status.OK_STATUS;
                }
            }
        };

        job.setUser(false);  // Don't show modal dialog, just show in Progress Bar
        job.schedule();

        // Return false since connection will happen asynchronously
        return false;
    }

    /**
     * Wait for Runtime to become healthy via Eclipse Job and then connect
     */
    private boolean waitForRuntimeAndConnect() {
        Job job = new Job("AXGentic Runtime 대기") {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    monitor.beginTask("AXGentic Runtime이 준비될 때까지 대기 중...", IProgressMonitor.UNKNOWN);

                    RuntimeManager runtimeManager = RuntimeManager.getInstance();
                    boolean healthy = runtimeManager.waitForHealthy(60);

                    if (!healthy) {
                        logger.warn("Runtime did not become healthy within timeout");

                        Display.getDefault().asyncExec(() -> {
                            notifyConnectionError("Runtime 시작 시간 초과 (60초)");
                            MessageDialog.openError(
                                PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
                                "Runtime 시작 시간 초과",
                                "AXGentic Runtime이 60초 내에 시작되지 않았습니다.\n설정에서 Runtime 상태를 확인해주세요.");
                        });

                        // 대화상자로 이미 알렸다 — ERROR 를 돌려주면 플랫폼이 "Problem Occurred" 를 하나 더 띄운다
                        return Status.OK_STATUS;
                    }

                    logger.debug("Runtime is now healthy");

                    // Now connect WebSocket
                    monitor.setTaskName("Agent 연결 중...");
                    boolean connected = connectWebSocketInternal();

                    if (connected) {
                        logger.debug("WebSocket connected after Runtime ready");
                    } else {
                        logger.warn("WebSocket connection failed after Runtime ready");
                    }

                    monitor.done();
                    return Status.OK_STATUS;

                } catch (Exception e) {
                    logger.error("Error waiting for Runtime: {}", e.getMessage());

                    Display.getDefault().asyncExec(() -> {
                        notifyConnectionError("Runtime 대기 중 오류: " + e.getMessage());
                    });

                    return new Status(IStatus.ERROR, DavisCodeUI.PLUGIN_ID,
                        "Runtime 대기 중 오류: " + e.getMessage(), e);
                }
            }
        };

        job.setUser(false);  // Don't show modal dialog, just show in Progress Bar
        job.schedule();

        // Return false since connection will happen asynchronously
        return false;
    }

    /**
     * External Runtime 모드 전용 연결.
     * Runtime 프로세스 시작 없이 설정 포트로 WebSocket 연결만 시도한다.
     * 최대 10회, 3초 간격, 총 30초 대기.
     */
    private boolean connectExternalRuntime() {
        final int maxAttempts = 10;
        final int retryDelayMs = 3000;

        Job job = new Job("외부 Runtime 연결") {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                monitor.beginTask("외부 Runtime에 연결하는 중...", maxAttempts);

                for (int attempt = 1; attempt <= maxAttempts; attempt++) {
                    if (monitor.isCanceled()) {
                        return Status.CANCEL_STATUS;
                    }

                    monitor.subTask("연결 시도 " + attempt + "/" + maxAttempts);
                    logger.debug("External Runtime connection attempt {}/{}", attempt, maxAttempts);

                    try {
                        String currentCsid = getOrCreateCSID();
                        // 외부 Runtime 모드에서는 RuntimeManager.start()/ensureOwnRuntimeBeforeConnect()가 모두 no-op이므로
                        // RuntimeManager.runtimePort 캐시는 갱신되지 않는다. preference에서 매 시도마다 직접 읽어
                        // Apply 후 새 포트로 즉시 재연결되도록 보장한다 (DC-530).
                        int runtimePort = DavisPreferenceUtil.getRuntimePort();
                        String serverUri = SERVER_URL_PREFIX + "127.0.0.1:" + runtimePort + SERVER_URL_SUFFIX;

                        final String csidForCallback = currentCsid;
                        final WebSocketClient created = new WebSocketClient(new URI(serverUri + currentCsid)) {
                            @Override
                            public void onOpen(ServerHandshake handshake) {
                                if (!clientSlot.isCurrent(this)) { this.close(); return; } // 대체된 소켓은 매니저 상태를 바꾸지 않는다
                                logger.debug("websocket is opened with CSID: {}", csidForCallback);
                                isConnected = true;
                                reconnectAttempts = 0;
                                onConnectionEvent(true);
                            }

                            @Override
                            public void onMessage(String message) {
                                if (!clientSlot.isCurrent(this)) { return; }
                                logger.debug("[rawRecvMessage <<<] {}", message);
                                receiveMessage(message);
                            }

                            @Override
                            public void onClose(int code, String reason, boolean remote) {
                                if (!clientSlot.isCurrent(this)) { return; }
                                logger.debug("websocket is closed. code: {}, reason: {}, remote: {}", code, reason, remote);
                                isConnected = false;
                                // DCI-676: 연결 종료 시 watchdog 정리
                                cancelPingWatchdog();
                                onConnectionEvent(false);
                                logger.debug("Connection closed (code: {}), not auto-reconnecting", code);
                            }

                            @Override
                            public void onError(Exception ex) {
                                if (!clientSlot.isCurrent(this)) { return; }
                                logger.debug("websocket error: {}", ex.getMessage());
                                isConnected = false;
                                // DCI-676: watchdog 정리 (재시도 루프 내에서는 onError 후 재시도)
                                cancelPingWatchdog();
                            }
                        };

                        installClient(created);
                        created.setConnectionLostTimeout(30);
                        boolean connected = created.connectBlocking(5, java.util.concurrent.TimeUnit.SECONDS);
                        if (connected) {
                            logger.info("External Runtime connected on attempt {}", attempt);
                            monitor.done();
                            return Status.OK_STATUS;
                        }
                        logger.debug("External Runtime connection attempt {} failed", attempt);
                        try { created.close(); } catch (Exception ignored) {}

                    } catch (Exception e) {
                        logger.warn("External Runtime connection attempt {} error: {}", attempt, e.getMessage());
                    }

                    if (attempt < maxAttempts) {
                        try {
                            Thread.sleep(retryDelayMs);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            return Status.CANCEL_STATUS;
                        }
                    }

                    monitor.worked(1);
                }

                logger.warn("External Runtime connection failed after {} attempts", maxAttempts);
                Display.getDefault().asyncExec(() -> {
                    int port = DavisPreferenceUtil.getRuntimePort();
                    notifyConnectionError(
                        "외부 Runtime(포트 " + port + ")에 연결할 수 없습니다.\n" +
                        "Runtime이 실행 중인지 확인해주세요."
                    );
                });
                onReconnectFailed();

                monitor.done();
                return new Status(IStatus.ERROR, DavisCodeUI.PLUGIN_ID,
                    "외부 Runtime 연결 실패");
            }
        };

        job.setUser(false);
        job.schedule();
        return false;
    }

    /**
     * Internal method to connect WebSocket (called from Job)
     */
    private boolean connectWebSocketInternal() {
        // Retry logic with exponential backoff
        int attempt = 0;
        int delay = INITIAL_RETRY_DELAY_MS;

        while (attempt < MAX_INITIAL_RETRY_ATTEMPTS) {
            try {
                String currentCsid = getOrCreateCSID();
                int runtimePort = RuntimeManager.getInstance().getRuntimePort();
                String serverUri = SERVER_URL_PREFIX + "127.0.0.1:" + runtimePort + SERVER_URL_SUFFIX;

                final String csidForCallback = currentCsid;
                final WebSocketClient created = new WebSocketClient(new URI(serverUri + currentCsid)) {
                    @Override
                    public void onOpen(ServerHandshake handshake) {
                        if (!clientSlot.isCurrent(this)) { this.close(); return; } // 대체된 소켓은 매니저 상태를 바꾸지 않는다
                        logger.debug("websocket is opened with CSID: {}", csidForCallback);
                        isConnected = true;
                        reconnectAttempts = 0;
                        onConnectionEvent(true);
                    }

                    @Override
                    public void onMessage(String message) {
                        if (!clientSlot.isCurrent(this)) { return; }
                        logger.debug("[rawRecvMessage <<<] {}", message);
                        receiveMessage(message);
                    }

                    @Override
                    public void onClose(int code, String reason, boolean remote) {
                        if (!clientSlot.isCurrent(this)) { return; }
                        logger.debug("websocket is closed. code: {}, reason: {}, remote: {}", code, reason, remote);
                        isConnected = false;
                        onConnectionEvent(false);
                        // Do not auto-reconnect: user must click Reconnect or Start (VS Code parity).
                        logger.debug("Connection closed (code: {}), not auto-reconnecting", code);
                        onReconnectFailed();
                    }

                    @Override
                    public void onError(Exception ex) {
                        if (!clientSlot.isCurrent(this)) { return; }
                        logger.debug("websocket error: {}", ex.getMessage());
                        isConnected = false;
                        onConnectionError(ex);
                        // Do not auto-reconnect: user must click Reconnect or Start (VS Code parity).
                        onReconnectFailed();
                    }
                };

                installClient(created);
                created.setConnectionLostTimeout(30);
                logger.debug("WebSocket connection attempt {} initiated successfully", attempt + 1);
                created.connect();
                return true;

            } catch (Exception e) {
                attempt++;
                logger.warn("Connection attempt {} failed: {}", attempt, e.getMessage());

                if (attempt < MAX_INITIAL_RETRY_ATTEMPTS) {
                    try {
                        Thread.sleep(delay);
                        delay *= 2;
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return false;
                    }
                }
            }
        }

        logger.error("All {} connection attempts failed", MAX_INITIAL_RETRY_ATTEMPTS);
        return false;
    }

    /**************************************************************
     *
     * CSID and Session management methods
     *
     **************************************************************/

    private String getOrCreateCSID() {
        // CSID is now generated once during initialization and always reused
        logger.debug("Using persistent CSID: {}", csid);
        return csid;
    }

    public void clearSession() {
        logger.debug("Clearing session: chatSessionId={}, keeping persistent CSID={}", chatSessionId, csid);
        // Keep CSID persistent, but reset chatSessionId so a new chat truly starts a new server session
        chatSessionId = "";
        pendingRequests.clear(); // Clear pending requests
        // DC-810: 대기 중 머지 판정 RPC future 는 세션이 끊기면 더 응답을 못 받으므로 실패 처리.
        if (!proposedDiffPending.isEmpty()) {
            for (CompletableFuture<Map<String, Object>> f : proposedDiffPending.values()) {
                f.completeExceptionally(new IllegalStateException("Chat session cleared before proposed-diff response"));
            }
            proposedDiffPending.clear();
        }
    }

    public String getCurrentCSID() {
        return csid;
    }

    // Legacy method for backward compatibility
    public String getCurrentSessionId() {
        return csid;
    }

    public void setSessionPersistenceEnabled(boolean enabled) {
        this.sessionPersistenceEnabled = enabled;
        logger.debug("Session persistence {}", enabled ? "enabled" : "disabled");
    }

    public boolean isSessionPersistenceEnabled() {
        return sessionPersistenceEnabled;
    }

    public void resetReconnectAttempts() {
        reconnectAttempts = 0;
        isManualRetry = true;
        logger.debug("Reconnect attempts reset for manual retry");
    }

    /**
     * Manually initiates a connection (used for retry after failure).
     * Clears the manual stop flag so the runtime can be auto-started.
     * Ensures IDE connects to its own runtime (starts on free port if configured port is in use by another process). VS Code ensureOwnRuntimeBeforeConnect parity.
     *
     * @return true if connection attempt was initiated, false otherwise
     */
    public boolean connectManually() {
        isManualRetry = true;

        // External Runtime 모드: 프로세스 관리 없이 바로 연결
        if (DavisPreferenceUtil.isRuntimeExternal()) {
            logger.info("External Runtime mode — manual connect (skipping runtime management)");
            return connect();
        }

        // Clear manual stop flag so runtime can be started
        RuntimeManager.getInstance().clearManuallyStopped();
        try {
            RuntimeManager.EnsureOwnResult result = RuntimeManager.getInstance().ensureOwnRuntimeBeforeConnect();
            if (result.portChanged) {
                logger.info("Port changed to {} (configured port was in use), connecting to own runtime", result.newPort);
            }
        } catch (Exception e) {
            logger.warn("ensureOwnRuntimeBeforeConnect failed: {}", e.getMessage());
            // Continue with connect() anyway; connect() will use current port or start runtime when STOPPED
        }
        return connect();
    }

    /**
     * Force a fresh reconnect: close the current WebSocket (if open) and call {@link #connectManually()}.
     *
     * Used when the runtime endpoint changes while a connection is alive — for example when the user
     * updates the Runtime port in External Runtime mode. {@link #connectManually()} alone returns early
     * if {@code client.isOpen()} is true, so the stale endpoint would never be replaced.
     *
     * java-websocket 의 {@code close()} 는 비동기라 닫은 직후에도 {@code isOpen()} 이 true 일 수 있다. 그래서 앞 소켓을 닫고
     * 비워({@code installClient(null)}) {@link #connect()} 의 "이미 열림" 확인을 통과시켜 새 엔드포인트로 새 소켓을 만든다.
     *
     * @return true if a reconnect attempt was initiated
     */
    public boolean forceReconnect() {
        // 앞 소켓은 installClient 가 닫는다. 그 소켓의 콜백은 지금 소켓이 아니어서 걸러지므로 끊김 알림을 막는 표시가 필요 없다
        installClient(null);
        return connectManually();
    }

    /**************************************************************
     *
     * Workspace domain methods
     *
     **************************************************************/

    /**
     * Send workspace synchronization message
     */
    public String sendWorkspaceSync() {
        WebSocketMessage message = WorkspaceMessageBuilder.buildWorkspaceSync();
        sendWebSocketMessage(message);
        return message.getReqId();
    }

    /**
     * Send project added message
     */
    public String sendProjectAdded(IProject project) {
        WebSocketMessage message = WorkspaceMessageBuilder.buildProjectAdded(project);
        sendWebSocketMessage(message);
        return message.getReqId();
    }

    /**
     * Send project updated message
     */
    public String sendProjectUpdated(IProject project) {
        WebSocketMessage message = WorkspaceMessageBuilder.buildProjectUpdated(project);
        sendWebSocketMessage(message);
        return message.getReqId();
    }

    /**
     * Send project removed message
     */
    public String sendProjectRemoved(IProject project) {
        WebSocketMessage message = WorkspaceMessageBuilder.buildProjectRemoved(project);
        sendWebSocketMessage(message);
        return message.getReqId();
    }

    /**
     * Send stream cancel message
     */
    public void sendStreamCancel(String streamId) {
        WebSocketMessage message = MessageFactory.createStreamCancel(streamId);
        sendWebSocketMessage(message);
    }

    /**
     * Send UI action message
     */
    public String sendUIAction(String action, Map<String, Object> data) {
        WebSocketMessage message = MessageFactory.createUIAction(action, data);
        sendWebSocketMessage(message);
        return message.getReqId();
    }

    /**
     * Send auth state check message
     *
     * @return request ID for tracking
     */
    public String sendAuthState() {
        WebSocketMessage message = MessageFactory.createAuthState();
        sendWebSocketMessage(message);
        return message.getReqId();
    }

    /**
     * Send auth request message with License key
     *
     * @param licenseKey License key for authentication
     * @return request ID for tracking
     */
    public String sendAuthRequest(String licenseKey) {
        WebSocketMessage message = MessageFactory.createAuthRequest(licenseKey);
        sendWebSocketMessage(message);
        return message.getReqId();
    }
    
    
    /**
     * Send history list message
     */
    public void sendChatHistoryList() {
        WebSocketMessage message = MessageFactory.createChatHistoryList();
        sendWebSocketMessage(message);
    }
    
    /**
     * Send history add message
     */
    public void sendChatHistoryAdd() {
        sendChatHistoryAdd(null);
    }

    public void sendChatHistoryAdd(java.util.function.Consumer<String> beforeSend) {
        WebSocketMessage message = MessageFactory.createChatHistoryAdd();
        if (beforeSend != null) beforeSend.accept(message.getReqId());
        sendWebSocketMessage(message);
    }

    /**
     * Send history remove message
     */
    public void sendChatHistoryRemove(String chatSessionId) {
        WebSocketMessage message = MessageFactory.createChatHistoryRemove(chatSessionId);
        sendWebSocketMessage(message);
    }

    /**
     * DC-1043 — 사용자 지정 세션 제목 변경 메시지 전송.
     * chatId 가 비어 있으면 현재 활성 세션({@link #chatSessionId})으로 해석한다(웹뷰는 활성 세션 id를
     * 신뢰성 있게 알지 못하므로 Java 측에서 결정).
     */
    public void sendChatHistoryRename(String chatId, String title) {
        String id = (chatId == null || chatId.isEmpty()) ? this.chatSessionId : chatId;
        WebSocketMessage message = MessageFactory.createChatHistoryRename(id, title);
        sendWebSocketMessage(message);
    }

    /**
     * 대화 Markdown export 요청 — Runtime 이 세션 저장소 옆에 .md 를 만들고 경로만 회신한다.
     * chatId 가 비어 있으면 현재 활성 세션으로 해석한다 (rename 과 동일 규칙).
     * 응답은 replyTo 로 매칭되며, 같은 reqId 의 chat_history/error·타임아웃 시 예외로 완료된다.
     *
     * @return Runtime 응답 data({chat_id, path})
     */
    public CompletableFuture<Map<String, Object>> exportChatHistory(String chatId) {
        String id = (chatId == null || chatId.isEmpty()) ? this.chatSessionId : chatId;
        WebSocketMessage msg = MessageFactory.createChatHistoryExport(id);
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        final String reqId = msg.getReqId();

        ScheduledFuture<?> timeout = scheduler.schedule(() -> {
            CompletableFuture<Map<String, Object>> removed = chatExportPending.remove(reqId);
            if (removed != null) {
                removed.completeExceptionally(new TimeoutException("Chat export timed out"));
            }
        }, CHAT_EXPORT_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        future.whenComplete((result, ex) -> timeout.cancel(false));

        chatExportPending.put(reqId, future);
        sendWebSocketMessage(msg);
        return future;
    }

    /**
     * chat_history_export 응답/에러를 대기 future 로 라우팅한다.
     *
     * @return true 면 대기 요청을 settle 했으므로 호출자는 메시지를 더 전파하지 않는다
     */
    private boolean handleChatExportReply(WebSocketMessage wsMessage) {
        String replyTo = wsMessage.getReplyTo();
        if (replyTo == null) {
            return false;
        }
        CompletableFuture<Map<String, Object>> future = chatExportPending.remove(replyTo);
        if (future == null) {
            return false;
        }
        Map<String, Object> data = wsMessage.getData();
        if (ChatAction.ERROR.equals(wsMessage.getAction())) {
            Object detail = data != null ? data.get("message") : null;
            future.completeExceptionally(new RuntimeException(
                detail instanceof String ? (String) detail : "Chat export failed"));
            return true;
        }
        Object path = data != null ? data.get("path") : null;
        if (!(path instanceof String) || ((String) path).isEmpty()) {
            future.completeExceptionally(new RuntimeException("Chat export reply has no path"));
            return true;
        }
        future.complete(data);
        return true;
    }

    /**
     * Send history load message
     */
    public void sendChatHistoryLoad(String chatSessionId) {
        // 히스토리 로드 시작 시점에 임시 선택(chatId 확정 전)을 먼저 버린다 —
        // 히스토리로 옛 대화를 여는 순간 끝나지 않은 새 대화는 없고, 그 선택이
        // 옛 대화의 복원 프레임에 실려서 넘어가는 일이 없어야 한다.
        reasoningEffortState.clearPendingSelection();
        WebSocketMessage message = MessageFactory.createChatHistoryLoad(chatSessionId);
        this.pendingHistoryLoadReqId = message.getReqId();
        sendWebSocketMessage(message);
    }

    public String getPendingHistoryLoadReqId() {
        return this.pendingHistoryLoadReqId;
    }

    public void clearPendingHistoryLoadReqId() {
        this.pendingHistoryLoadReqId = null;
    }

    /**
     * 보낸 요청 원문을 reqId 로 찾는다 (인증 거부 응답의 replyTo 로 어떤 요청이었는지 확인).
     *
     * @return 원문 JSON, 없으면 null
     */
    public String getOutboundRequest(String reqId) {
        return outboundRequestCache.get(reqId);
    }

    /**
     * 인증 거부된 요청 원문을 그대로 다시 보낸다 (같은 reqId). 재인증 뒤 한 번만 쓰며, 호출 여부는
     * {@code AuthRejectionResendGate} 가 정한다. sendMessage()/sendChatMessage() 를 쓰면 원문 JSON 이
     * 새 chat_request 의 본문으로 감싸지므로 직접 보낸다.
     *
     * @return 보냈으면 true, 소켓이 닫혀 보내지 못했으면 false
     */
    public boolean resendRawMessage(String rawMessage) {
        if (rawMessage == null || rawMessage.trim().isEmpty()) {
            return false;
        }
        return sendMessageDirect(rawMessage);
    }
    
    
    
    /**************************************************************
    *
    * test
    *
    **************************************************************/
    
    public void testMessage(String message) {
    	Display.getDefault().asyncExec(() -> {
        	// JSON 이스케이프 처리 - 멀티라인 JSON을 유효한 JSON으로 변환
        	String escapedMessage = escapeJsonForTest(message);
        	receiveMessage(escapedMessage);
    		
    	});
    }

    /**
     * 테스트 메시지의 JSON 이스케이프 처리
     * Jackson의 표준 API를 사용하여 JSON 정규화 및 이스케이프 처리
     * - ObjectMapper.writeValueAsString()이 자동으로 모든 JSON 이스케이프 처리
     * - 멀티라인 JSON을 표준 JSON 포맷으로 변환
     */
    private String escapeJsonForTest(String jsonMessage) {
        // Jackson으로 파싱 후 compact JSON으로 재직렬화
        try {
            // JSON 파싱 후 공백 없이 compact 형태로 재직렬화 (기본 동작)
            Object jsonObject = objectMapper.readValue(jsonMessage, Object.class);
            return objectMapper.writeValueAsString(jsonObject);
        } catch (Exception e) {
            // 파싱 실패 시 수동 이스케이프 처리
            logger.warn("JSON parsing failed, applying manual escape: " + e.getMessage());

            // 실제 제어문자를 JSON 이스케이프 시퀀스로 변환
            return jsonMessage
                .replace("\n", "\\n")   // 실제 개행문자를 \n으로
                .replace("\r", "\\r")   // 실제 캐리지리턴을 \r로
                .replace("\t", "\\t");  // 실제 탭을 \t로
        }
    }
    
    /**
     * 환경설정 변경 리스너 등록 (라이선스 키 변경 시 세션 리셋·재연결 처리).
     */
    private void initializePreferenceChangeListener() {
        try {
            IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
            if (!listenerRegistered) {
                store.addPropertyChangeListener(this);
                listenerRegistered = true;
            }
        } catch (Exception e) {
            logger.warn("[ChatWebSocketManager] Failed to register preference change listener", e);
        }
    }
    
    /**
     * 라이선스 키 변경 시그널에 따른 즉시 재연결을 억제할지 설정한다.
     *
     * <p>Admin Backend URL과 라이선스 키를 함께 저장하는 구간에서만 켠다. 켠 쪽이
     * 반드시 finally로 해제해야 한다 (영구 잠금 방지).</p>
     */
    public static void setLicenseKeyReconnectSuppressed(boolean suppressed) {
        licenseKeyReconnectSuppressed.set(suppressed);
    }

    @Override
    public void propertyChange(PropertyChangeEvent event) {
        if (DavisPreferenceConstants.DAVIS_LICENSE_KEY.equals(event.getProperty())) {
            // 라이선스 키 변경: 세션/UI 리셋 후 WebSocket 재연결 (VS Code parity)
            // DC-744: 키 변경 시 다이얼로그 가드 리셋 — 키가 다시 비워지는 경우 한 번 더 안내 가능.
            licenseDialogShownInSession.set(false);
            // Admin URL도 함께 바뀌는 중이면 세션 리셋까지만 하고 재연결은 건너뛴다 — 지금 연결하면
            // 아직 이전 Admin URL로 떠 있는 Runtime이 새 키를 검증해 실패한다. 억제 플래그는
            // 저장 구간에서만 유효하므로 이벤트 시점에 값을 확정해 Job으로 넘긴다.
            final boolean deferReconnect = licenseKeyReconnectSuppressed.get();
            logger.debug("[ChatWebSocketManager] License key changed, resetting chat session (reconnect deferred={}, csid={})", deferReconnect, csid);
            org.eclipse.core.runtime.jobs.Job reconnectJob = new org.eclipse.core.runtime.jobs.Job("AXGentic License Key Reconnect") {
                @Override
                protected org.eclipse.core.runtime.IStatus run(org.eclipse.core.runtime.IProgressMonitor monitor) {
                    try {
                        List<ChatEventListener> snapshot = new ArrayList<>(listeners);
                        Display.getDefault().syncExec(() -> {
                            for (ChatEventListener listener : snapshot) {
                                try {
                                    listener.onLicenseKeyChangeBeforeReconnect();
                                } catch (Exception ex) {
                                    logger.warn("[ChatWebSocketManager] onLicenseKeyChangeBeforeReconnect failed", ex);
                                }
                            }
                        });
                        if (deferReconnect) {
                            // 재연결은 ChatView.restartRuntimeAndReconnect()가 새 Admin URL로
                            // Runtime을 다시 띄운 뒤 수행한다. 다만 기존 소켓은 여기서 끊는다 —
                            // 살려두면 재시작을 거절했을 때 "새 채팅" 한 번으로 이전 키·이전 Admin
                            // 서버 세션이 그대로 되살아나, 설정에는 새 키가 보이는데 실제 대화는
                            // 이전 테넌트에서 처리되는 조용한 오작동이 된다.
                            disconnect();
                            return org.eclipse.core.runtime.Status.OK_STATUS;
                        }
                        disconnect();
                        Thread.sleep(300);
                        resetReconnectAttempts();
                        connect();
                    } catch (Exception e) {
                        logger.error("[ChatWebSocketManager] Failed to reconnect after license key change", e);
                    }
                    return org.eclipse.core.runtime.Status.OK_STATUS;
                }
            };
            reconnectJob.setSystem(true);
            reconnectJob.schedule();
        }
    }

	public void setChatSessionId(String chatSessionId) {
		this.chatSessionId  = chatSessionId;
	}

    /**
     * DC-878: Handle llm_config responses from Runtime.
     * Updates cached policy and logs result.
     *
     * @param wsMessage WebSocket message with kind=llm_config
     */
    /**
     * ADR-036: working_dir_state 메시지 처리 — 작업경로 상태바 broker로 라우팅.
     * set_working_directory 전환/복귀 시 push되는 현재 세션 작업 경로를 반영한다.
     */
    private void handleWorkingDirMessage(WebSocketMessage wsMessage) {
        try {
            java.util.Map<String, Object> data = wsMessage.getData();
            if (data == null) {
                data = new java.util.HashMap<>();
            }
            boolean active = Boolean.TRUE.equals(data.get("active"));
            WorkingDirStatusBroker.State state = active
                ? new WorkingDirStatusBroker.State(
                    true,
                    asString(data.get("kind")),
                    asString(data.get("path")),
                    asString(data.get("projectName")))
                : WorkingDirStatusBroker.State.inactive();
            WorkingDirStatusBroker.getInstance().update(state);
        } catch (Exception e) {
            logger.warn("working_dir_state 처리 실패(무시): " + e.getMessage());
        }
    }

    /**
     * DC-777: worktree 메시지 처리 — 상태바 broker로 라우팅.
     * worktree_state/worktree_status → 활성 상태 갱신, worktree_exit → 결과 알림.
     */
    @SuppressWarnings("unchecked")
    private void handleWorktreeMessage(WebSocketMessage wsMessage) {
        try {
            String action = wsMessage.getAction();
            java.util.Map<String, Object> data = wsMessage.getData();
            if (data == null) {
                data = new java.util.HashMap<>();
            }

            if (WorktreeAction.WORKTREE_STATE.equals(action)
                    || WorktreeAction.WORKTREE_STATUS.equals(action)) {
                boolean active = Boolean.TRUE.equals(data.get("active"));
                WorktreeStatusBroker.State state;
                Object aw = data.get("activeWorktree");
                if (active && aw instanceof java.util.Map) {
                    java.util.Map<String, Object> w = (java.util.Map<String, Object>) aw;
                    state = new WorktreeStatusBroker.State(
                        true,
                        asString(w.get("name")),
                        asString(w.get("branch")),
                        asString(w.get("worktreePath")),
                        asString(w.get("baseProject"))
                    );
                } else {
                    state = WorktreeStatusBroker.State.inactive();
                }
                WorktreeStatusBroker.getInstance().update(state);
            } else if (WorktreeAction.WORKTREE_EXIT.equals(action)) {
                boolean ok = Boolean.TRUE.equals(data.get("ok"));
                String message = asString(data.get("message"));
                WorktreeStatusBroker.getInstance().notifyExitResult(ok, message);
            }
        } catch (Exception e) {
            logger.warn("Failed to handle worktree message: {}", e.getMessage());
        }
    }

    private static String asString(Object o) {
        return o != null ? o.toString() : null;
    }

    // ── Session Loop: list / status / cancel ──
    // 생성은 kind=loop 액션이 아니다 — /loop 슬래시(일반 chat 텍스트)·create_loop 도구가
    // 유일한 생성 경로 (Runtime 이 파싱·합성).

    /**
     * loop 메시지 처리 — 루프 broker로 라우팅.
     * loop_list → 목록 전체 교체, loop_status/loop_cancel(및 unsolicited push) → 단건 upsert.
     * 거부(ok=false — 미존재·상한 초과 등)는 Runtime message를 그대로 표면화한다.
     */
    @SuppressWarnings("unchecked")
    private void handleLoopMessage(WebSocketMessage wsMessage) {
        try {
            String action = wsMessage.getAction();
            java.util.Map<String, Object> data = wsMessage.getData();
            if (data == null) {
                data = new java.util.HashMap<>();
            }

            if (LoopAction.LOOP_LIST.equals(action)) {
                java.util.List<java.util.Map<String, Object>> loops = new java.util.ArrayList<>();
                Object raw = data.get("loops");
                if (raw instanceof java.util.List) {
                    for (Object item : (java.util.List<Object>) raw) {
                        if (item instanceof java.util.Map) {
                            loops.add((java.util.Map<String, Object>) item);
                        }
                    }
                }
                LoopStatusBroker.getInstance().replaceAll(loops);
            } else if (LoopAction.LOOP_STATUS.equals(action) || LoopAction.LOOP_CANCEL.equals(action)) {
                if (!Boolean.TRUE.equals(data.get("ok"))) {
                    String message = asString(data.get("message"));
                    LoopStatusBroker.getInstance().notifyRejected(
                        message != null && !message.isEmpty() ? message : "루프 요청이 거부되었습니다.");
                    return;
                }
                Object loop = data.get("loop");
                if (loop instanceof java.util.Map) {
                    // 생성 확인은 채팅 버블(모델 요약)이 담당 — 토스트 없이 패널만 갱신한다.
                    // 생성 직후·반복 경계의 상태는 Runtime 이 loop_status 로 unsolicited push 한다.
                    LoopStatusBroker.getInstance().upsert((java.util.Map<String, Object>) loop);
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to handle loop message: {}", e.getMessage());
        }
    }

    private void handleLlmConfigMessage(WebSocketMessage wsMessage) {
        try {
            String action = wsMessage.getAction();
            Object data = wsMessage.getData();

            if (data == null) {
                logger.warn("llm_config message has no data payload");
                return;
            }

            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            com.skax.davis.ui.chat.protocol.LlmConfigMessage msg =
                mapper.convertValue(data, com.skax.davis.ui.chat.protocol.LlmConfigMessage.class);

            if ("llm_config_status".equals(action) || "ack".equals(action)) {
                // 정책 캐시는 status 응답마다 무조건 갱신 — true일 때만 쓰면
                // 관리자가 비활성으로 바꿨을 때 캐시가 영영 안 바뀐다 (fail-open 금지)
                if ("llm_config_status".equals(action)) {
                    try {
                        org.eclipse.jface.preference.IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
                        store.setValue("llm.policy.enabled", msg.policyEnabled);
                        store.setValue("llm.policy.allowed_providers", msg.allowedProviders != null ? msg.allowedProviders : "");
                        logger.debug("Cached LLM policy: enabled=" + msg.policyEnabled + ", providers=" + (msg.allowedProviders != null ? msg.allowedProviders : ""));
                    } catch (Exception e) {
                        logger.warn("Failed to cache LLM policy: {}", e.getMessage());
                    }
                }

                if ("llm_config_status".equals(action)) {
                    logger.info("LLM config status: source={}, enabled={}, provider={}, model={}, policy_enabled={}",
                        msg.source, msg.enabled, msg.providerType, msg.model, msg.policyEnabled);
                }
            } else if ("error".equals(action)) {
                logger.error("LLM config error: {}", msg.message != null ? msg.message : "Unknown error");
            }

            notifyLlmConfigListeners(action, msg);
        } catch (Exception e) {
            logger.warn("Failed to handle llm_config message (action={}): {} - {}",
                wsMessage.getAction(), e.getClass().getSimpleName(), e.getMessage());
        }
    }

    // ── DC-878: 설정 UI용 llm_config 응답 리스너 ──────────────────────
    // 응답이 어느 매니저(채팅 탭)로 오든 설정 페이지가 받을 수 있도록 static 보관.

    public interface LlmConfigListener {
        void onLlmConfigMessage(String action, com.skax.davis.ui.chat.protocol.LlmConfigMessage msg);
    }

    private static final java.util.List<LlmConfigListener> llmConfigListeners =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void addLlmConfigListener(LlmConfigListener listener) {
        if (listener != null && !llmConfigListeners.contains(listener)) {
            llmConfigListeners.add(listener);
        }
    }

    public static void removeLlmConfigListener(LlmConfigListener listener) {
        llmConfigListeners.remove(listener);
    }

    private static void notifyLlmConfigListeners(String action, com.skax.davis.ui.chat.protocol.LlmConfigMessage msg) {
        for (LlmConfigListener listener : llmConfigListeners) {
            try {
                listener.onLlmConfigMessage(action, msg);
            } catch (Exception e) {
                logger.warn("LlmConfigListener 처리 실패: {}", e.getMessage());
            }
        }
    }

    private void handleMcpConfigMessage(WebSocketMessage wsMessage) {
        try {
            String action = wsMessage.getAction();
            Object data = wsMessage.getData();

            if (data == null) {
                logger.warn("mcp_config message has no data payload");
                return;
            }

            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            com.skax.davis.ui.chat.protocol.McpConfigMessage msg =
                mapper.convertValue(data, com.skax.davis.ui.chat.protocol.McpConfigMessage.class);

            if ("mcp_config_status".equals(action)) {
                logger.info("MCP config status: servers={}, policy_enabled={}",
                    msg.servers != null ? msg.servers.size() : 0, msg.policyEnabled);
            } else if ("error".equals(action)) {
                logger.error("MCP config error: {}", msg.message != null ? msg.message : "Unknown error");
            }

            notifyMcpConfigListeners(action, wsMessage.getReplyTo(), msg);
        } catch (Exception e) {
            // 여기서 끊기면 리스너가 통지받지 못해 설정 화면은 빈 목록·시간 초과로만 보인다.
            // 로그만으로 원인을 확인할 수 있도록 action과 예외 타입을 함께 남긴다.
            logger.warn("Failed to handle mcp_config message (action={}): {} - {}",
                wsMessage.getAction(), e.getClass().getSimpleName(), e.getMessage());
        }
    }

    // ── DC-1225: 설정 UI용 mcp_config 응답 리스너 ──────────────────────
    // 응답이 어느 매니저(채팅 탭)로 오든 설정 페이지가 받을 수 있도록 static 보관.
    // llm_config와 달리 replyTo를 함께 전달한다 — 서버가 여러 개라 응답 payload만으로는
    // 어느 서버에 대한 ack/error인지 알 수 없어, 리스너가 reqId 기준으로 매칭해야 한다.

    public interface McpConfigListener {
        void onMcpConfigMessage(String action, String replyTo, com.skax.davis.ui.chat.protocol.McpConfigMessage msg);
    }

    private static final java.util.List<McpConfigListener> mcpConfigListeners =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void addMcpConfigListener(McpConfigListener listener) {
        if (listener != null && !mcpConfigListeners.contains(listener)) {
            mcpConfigListeners.add(listener);
        }
    }

    public static void removeMcpConfigListener(McpConfigListener listener) {
        mcpConfigListeners.remove(listener);
    }

    private static void notifyMcpConfigListeners(
            String action, String replyTo, com.skax.davis.ui.chat.protocol.McpConfigMessage msg) {
        for (McpConfigListener listener : mcpConfigListeners) {
            try {
                listener.onMcpConfigMessage(action, replyTo, msg);
            } catch (Exception e) {
                logger.warn("McpConfigListener 처리 실패: {}", e.getMessage());
            }
        }
    }

    // ── DC-1502: 설정 UI용 tool_permission 응답 리스너 ──────────────────────
    // mcp_config와 동일하게 응답이 어느 매니저(채팅 탭)로 오든 설정 페이지가 받을 수 있도록
    // static 보관. reqId(replyTo) 매칭은 이 기능에서는 불필요(rules 전체 목록을 매 응답마다
    // 그대로 반영) — 리스너는 action/msg만 받는다.

    private void handleToolPermissionMessage(WebSocketMessage wsMessage) {
        try {
            String action = wsMessage.getAction();
            Object data = wsMessage.getData();

            if (data == null) {
                logger.warn("tool_permission message has no data payload");
                return;
            }

            com.fasterxml.jackson.databind.ObjectMapper mapper = new com.fasterxml.jackson.databind.ObjectMapper();
            com.skax.davis.ui.chat.protocol.ToolPermissionMessage msg =
                mapper.convertValue(data, com.skax.davis.ui.chat.protocol.ToolPermissionMessage.class);

            if ("error".equals(action)) {
                logger.error("Tool permission error: {}", msg.message != null ? msg.message : "Unknown error");
            } else {
                logger.info("Tool permission {}: rules={}, sessionRulesIncluded={}",
                    action, msg.rules != null ? msg.rules.size() : 0, msg.sessionRulesIncluded);
            }

            notifyToolPermissionListeners(action, msg);
        } catch (Exception e) {
            logger.warn("Failed to handle tool_permission message (action={}): {} - {}",
                wsMessage.getAction(), e.getClass().getSimpleName(), e.getMessage());
        }
    }

    public interface ToolPermissionListener {
        void onToolPermissionMessage(String action, com.skax.davis.ui.chat.protocol.ToolPermissionMessage msg);
    }

    private static final java.util.List<ToolPermissionListener> toolPermissionListeners =
            new java.util.concurrent.CopyOnWriteArrayList<>();

    public static void addToolPermissionListener(ToolPermissionListener listener) {
        if (listener != null && !toolPermissionListeners.contains(listener)) {
            toolPermissionListeners.add(listener);
        }
    }

    public static void removeToolPermissionListener(ToolPermissionListener listener) {
        toolPermissionListeners.remove(listener);
    }

    private static void notifyToolPermissionListeners(
            String action, com.skax.davis.ui.chat.protocol.ToolPermissionMessage msg) {
        for (ToolPermissionListener listener : toolPermissionListeners) {
            try {
                listener.onToolPermissionMessage(action, msg);
            } catch (Exception e) {
                logger.warn("ToolPermissionListener 처리 실패: {}", e.getMessage());
            }
        }
    }

}
