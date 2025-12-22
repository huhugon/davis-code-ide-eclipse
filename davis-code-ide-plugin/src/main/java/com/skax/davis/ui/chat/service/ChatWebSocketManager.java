package com.skax.davis.ui.chat.service;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.eclipse.core.resources.IProject;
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
import org.eclipse.ui.dialogs.PreferencesUtil;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.protocol.ChatResponse;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.chat.session.ChatHistoryManagerFactory;
import com.skax.davis.ui.chat.session.IChatHistoryManager;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.chat.workspace.WorkspaceMessageBuilder;
import com.skax.davis.ui.listener.ChatEventListener;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceConstants;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.util.EditorInfoExtractor;
import com.skax.davis.util.ProjectChangeMonitor;

public class ChatWebSocketManager implements IPropertyChangeListener, AutoCloseable {

	//private final boolean TRACE_DATA = true;	// flag 4 send/recv raw message logging
	//private final boolean TRACE_DATA_SYSOUT = false;	// flag 4 send/recv raw message logging
	

    // Legacy singleton instance for backward compatibility
	private static ObjectMapper objectMapper = new ObjectMapper();
    private static String SERVER_URL_PREFIX = "ws://";
    private static String SERVER_URL_SUFFIX = "/ws?csid=";

    private LinkedHashSet<ChatEventListener> listeners = new LinkedHashSet<>();
    private WebSocketClient client = null;
    private boolean isConnected = false;

    private ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final int MAX_RECONNECT_ATTEMPTS = 3; // 최대 재시도 횟수 (네트워크 일시 장애 대응)
    private final int RECONNECT_DELAY_SECONDS = 5; // 5초 간격
    private int reconnectAttempts = 0;
    private boolean isReconnecting = false;

    // Initial connection retry settings
    private static final int MAX_INITIAL_RETRY_ATTEMPTS = 5;
    private static final int INITIAL_RETRY_DELAY_MS = 1000; // 1 second

    // CSID (Client Session ID) for plugin instance identification
    private String csid = null;
    private boolean sessionPersistenceEnabled = true;

    // Request tracking
    private Map<String, String> pendingRequests = new ConcurrentHashMap<>();

    // Message queuing for auto-reconnect
    private String pendingMessage = null;
    private boolean autoReconnectOnSend = true;
    private boolean isManualRetry = false;

    // Chat history manager
    private IChatHistoryManager historyManager = null;

    // 히스토리 복원 중인지 플래그 (복원 중에는 record 안 함)
    private boolean isRestoringHistory = false;

    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketManager.class);

    private boolean isRuntimeIfLogEnabled = false;
    private boolean isRuntimeIfLogSysoutEnabled = false;
    private boolean listenerRegistered = false;

    // ProjectChangeMonitor listener for project events
    private ProjectChangeMonitor.ProjectEventListener projectEventListener;
    
	private String chatSessionId = "";

    /**
     * Constructor for instance-based usage (recommended)
     * @param csid unique identifier for this chat connection
     */
    public ChatWebSocketManager(String csid) {
        // Use chatSessionId as CSID
        this.csid = csid;
        // Initialize history manager
        //this.historyManager = ChatHistoryManagerFactory.create(chatSessionId);
        initializeRuntimeIfLogEnabledState();

        // Create project event listener (will be registered by Registry)
        this.projectEventListener = new ProjectEventListenerImpl();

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
	            logger.warn("License key is not configured. Showing message dialog...");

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
	    					"License Key가 설정되지 않았습니다.\n연결을 위해 설정에서 License Key를 입력해주세요.",
	    					MessageDialog.ERROR,
	    					new String[] {"Open Settings", "Close"},
	    					0
	    				);
	            	
	    				int result = dialog.open();

	    				if (result == 0 || result == 1) {
	    					// Then open settings dialog
		                    PreferencesUtil.createPreferenceDialogOn(
		                        PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
		                        "com.skax.davis.ui.preference.DavisPreferencePage",
		                        null,
		                        null
		                    ).open();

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

        if (client != null && client.isOpen()) {
            logger.debug("Already connected, skipping connection attempt");
            return true;
        }

        // Check runtime status and start if needed (via Eclipse Job for Progress Bar display)
        RuntimeManager runtimeManager = RuntimeManager.getInstance();
        RuntimeManager.RuntimeStatus runtimeStatus = runtimeManager.getStatus();

        if (runtimeStatus != RuntimeManager.RuntimeStatus.RUNNING) {
            logger.debug("Runtime is not ready (status={}), checking if auto-start is allowed...", runtimeStatus);

            if (runtimeStatus == RuntimeManager.RuntimeStatus.STOPPED) {
                // Check if runtime is installed first
                if (!runtimeManager.isInstalled()) {
                    logger.error("Runtime is not installed. Please install Runtime from Settings.");
                    notifyConnectionError("Runtime이 설치되지 않았습니다. 설정에서 Runtime을 설치해주세요.");
                    showRuntimeNotInstalledDialog();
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

                // Get runtime port from preferences (default: 9000)
                int runtimePort = DavisPreferenceUtil.getRuntimePort();
                String serverUri = SERVER_URL_PREFIX + "127.0.0.1:" + runtimePort + SERVER_URL_SUFFIX;

                client = new WebSocketClient(new URI(serverUri + currentCsid)) {
                    @Override
                    public void onOpen(ServerHandshake handshake) {
                    	logger.debug("websocket is opened with CSID: {}", currentCsid);
                        isConnected = true;
                        reconnectAttempts = 0;
                        isReconnecting = false;
                        onConnectionEvent(true);

                        // Send pending message if exists
                        if (pendingMessage != null) {
                            logger.debug("Sending pending message after reconnection: {}", pendingMessage);
                            sendMessageDirect(pendingMessage);
                            pendingMessage = null;
                        }
                    }

                    @Override
                    public void onMessage(String message) {
                        if(isRuntimeIfLogEnabled) logger.debug("[rawRecvMessage <<<] {}", message);
                        if(isRuntimeIfLogSysoutEnabled) System.out.println("[rawRecvMessage <<<] " + message);

                        receiveMessage(message);
                    }

                    @Override
                    public void onClose(int code, String reason, boolean remote) {
                    	logger.debug("websocket is closed. code: {}, reason: {}, remote: {}", code, reason, remote);
                        isConnected = false;
                        onConnectionEvent(false);

                        // Attempt reconnection for unexpected disconnections
                        // Code 1000 is normal closure, don't reconnect
                        if (code != 1000) {
                            logger.debug("Unexpected connection lost (code: {}), attempting reconnect", code);
                            tryReconnect();
                        } else {
                            logger.debug("Normal WebSocket closure (code: 1000), no reconnect needed");
                        }
                    }

                    @Override
                    public void onError(Exception ex) {
                    	logger.debug("websocket error: {}", ex.getMessage(), ex);
                        isConnected = false;
                        onConnectionError(ex);

                        // Attempt reconnection on error
                        logger.debug("Connection error, attempting reconnect");
                        tryReconnect();
                    }
                };

                client.connect();
                logger.debug("WebSocket connection attempt {} initiated successfully", attempt + 1);
                return true;

            } catch (Exception e) {
                attempt++;
                if (attempt >= MAX_INITIAL_RETRY_ATTEMPTS) {
                    logger.error("Failed to connect after {} attempts", MAX_INITIAL_RETRY_ATTEMPTS, e);
                    e.printStackTrace();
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
    }

    public void disconnect() {
        // 1. WebSocket 종료
        if (client != null && client.isOpen()) {
            client.close();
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

        // 3. Preference 리스너 해제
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

        // 4. 기타 리소스 정리
        isConnected = false;
        isReconnecting = false;
        scheduler.shutdownNow();  // 중단
    }

    public boolean isConnected() {
        return isConnected;
    }

    public void sendMessage(String message) {
        if (client != null && client.isOpen()) {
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

        // 에디터 정보를 포함한 chat request 생성
        WebSocketMessage chatRequest = MessageFactory.createChatRequestWithEditorInfo(query, this.chatSessionId, editorInfo);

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

    public String sendChatMessageWithCurrentResource(String query, org.eclipse.core.resources.IResource currentSelectedResource, boolean activeEditorEnabled, ChatTargetResourceRepository repository) {
        // currentSelectedResource와 activeEditorEnabled를 활용한 에디터 정보 추출
        EditorInfoExtractor.EditorInfo editorInfo = EditorInfoExtractor.extractEditorInfoWithCurrentResource(currentSelectedResource, activeEditorEnabled);

        // 리소스 목록 추가
        java.util.List<com.skax.davis.ui.chat.model.ChatTargetResourceItem> resources = repository.getAllResources();
        for (com.skax.davis.ui.chat.model.ChatTargetResourceItem resource : resources) {
            String type = resource.getType() == com.skax.davis.ui.chat.model.ChatTargetResourceItem.ResourceType.FILE ? "file" : "dir";
            editorInfo.contextFiles.add(new EditorInfoExtractor.ContextFile(resource.getAbsolutePath(), type));
        }

        // 에디터 정보를 포함한 chat request 생성
        WebSocketMessage chatRequest = MessageFactory.createChatRequestWithEditorInfo(query, this.chatSessionId, editorInfo);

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

    public void sendWebSocketMessage(WebSocketMessage message) {
        String rawMessage = MessageFactory.serialize(message);
        sendMessageDirect(rawMessage);
    }

    private void sendMessageDirect(String rawMessage) {
        if (client != null && client.isOpen()) {
            if(isRuntimeIfLogEnabled) logger.debug("[rawSendMessage >>>] {}", rawMessage);
            if(isRuntimeIfLogSysoutEnabled) System.out.println("[rawSendMessage >>>] " + rawMessage);
            client.send(rawMessage);
        }
    }

    /**
     * WebSocket 재연결 시도
     *
     * 케이스별 동작:
     * A. 설정에서 수동 중지 (manuallyStopped): 즉시 실패 오버레이
     * B. 그 외 모든 경우: 3번 재시도 후 실패 오버레이
     * C. 재연결 버튼 클릭: connectManually()에서 처리
     */
    private void tryReconnect() {
        // Skip if scheduler is shut down
        if (scheduler.isShutdown() || scheduler.isTerminated()) {
            logger.debug("Scheduler is shut down, skipping reconnect attempt");
            return;
        }

        // Skip if already reconnecting
        if (isReconnecting) {
            return;
        }

        RuntimeManager runtimeManager = RuntimeManager.getInstance();
        RuntimeManager.RuntimeStatus runtimeStatus = runtimeManager.getStatus();
        logger.debug("tryReconnect called, runtime status: {}, manuallyStopped: {}, attempts: {}/{}",
                    runtimeStatus, runtimeManager.isManuallyStopped(), reconnectAttempts, MAX_RECONNECT_ATTEMPTS);

        // 케이스 A: 설정에서 수동 중지 → 즉시 실패
        if (runtimeManager.isManuallyStopped()) {
            logger.debug("[Case A] Runtime manually stopped, showing failure overlay");
            onReconnectFailed();
            return;
        }

        // 케이스 B: 그 외 모든 경우 → 3번 재시도
        if (reconnectAttempts >= MAX_RECONNECT_ATTEMPTS) {
            logger.warn("[Case B] Max reconnect attempts ({}) reached, showing failure overlay", MAX_RECONNECT_ATTEMPTS);
            onReconnectFailed();
            return;
        }

        reconnectAttempts++;
        scheduleReconnect(reconnectAttempts, MAX_RECONNECT_ATTEMPTS, RECONNECT_DELAY_SECONDS);
    }

    /**
     * 재연결 스케줄링
     */
    private void scheduleReconnect(int attemptNumber, int maxAttempts, int delaySeconds) {
        isReconnecting = true;

        // UI에 상태 표시
        logger.debug("Scheduling reconnect attempt {}/{} in {} seconds", attemptNumber, maxAttempts, delaySeconds);
        for (ChatEventListener listener : listeners) {
            listener.onReconnectAttempt(attemptNumber, maxAttempts, delaySeconds);
        }

        try {
            scheduler.schedule(() -> {
                isReconnecting = false;

                // 수동 중지된 경우 즉시 실패
                RuntimeManager runtimeManager = RuntimeManager.getInstance();
                if (runtimeManager.isManuallyStopped()) {
                    logger.debug("Runtime manually stopped during wait, showing failure overlay");
                    onReconnectFailed();
                    return;
                }

                // WebSocket 연결 시도 (런타임 상태와 관계없이)
                logger.debug("Attempting WebSocket connection (attempt {}/{})", reconnectAttempts, MAX_RECONNECT_ATTEMPTS);
                connectWebSocketOnly();
                // 연결 결과는 onOpen(성공) 또는 onError(실패)에서 처리됨
            }, delaySeconds, java.util.concurrent.TimeUnit.SECONDS);
        } catch (java.util.concurrent.RejectedExecutionException e) {
            logger.debug("Scheduler rejected reconnect task: {}", e.getMessage());
            isReconnecting = false;
        }
    }

    /**
     * WebSocket 연결만 시도 (런타임 시작 없이)
     * 비동기로 연결을 시도하며, 결과는 onOpen(성공) 또는 onError(실패) 콜백에서 처리됨
     */
    private void connectWebSocketOnly() {
        if (client != null && client.isOpen()) {
            logger.debug("WebSocket already connected");
            reconnectAttempts = 0;
            isReconnecting = false;
            return;
        }

        try {
            String currentCsid = getOrCreateCSID();
            int runtimePort = DavisPreferenceUtil.getRuntimePort();
            String serverUri = SERVER_URL_PREFIX + "127.0.0.1:" + runtimePort + SERVER_URL_SUFFIX;

            client = new WebSocketClient(new URI(serverUri + currentCsid)) {
                @Override
                public void onOpen(ServerHandshake handshake) {
                    logger.debug("WebSocket reconnected successfully with CSID: {}", currentCsid);
                    isConnected = true;
                    reconnectAttempts = 0;  // 성공 시에만 리셋
                    isReconnecting = false;
                    onConnectionEvent(true);

                    if (pendingMessage != null) {
                        logger.debug("Sending pending message after reconnection");
                        sendMessageDirect(pendingMessage);
                        pendingMessage = null;
                    }
                }

                @Override
                public void onMessage(String message) {
                    if (isRuntimeIfLogEnabled) logger.debug("[rawRecvMessage <<<] {}", message);
                    if (isRuntimeIfLogSysoutEnabled) System.out.println("[rawRecvMessage <<<] " + message);
                    receiveMessage(message);
                }

                @Override
                public void onClose(int code, String reason, boolean remote) {
                    logger.debug("WebSocket closed. code: {}, reason: {}, remote: {}", code, reason, remote);
                    isConnected = false;
                    onConnectionEvent(false);
                    // 재연결 중 onClose는 무시 (onError에서 처리)
                    // 정상 종료(code 1000)도 무시
                }

                @Override
                public void onError(Exception ex) {
                    logger.debug("WebSocket error during reconnect: {}", ex.getMessage());
                    isConnected = false;
                    // onError 후 tryReconnect()가 호출되면 reconnectAttempts가 유지되어
                    // 다음 시도 번호(2/3, 3/3)가 표시됨
                    tryReconnect();
                }
            };

            client.connect();

        } catch (Exception e) {
            logger.error("Failed to create WebSocket connection: {}", e.getMessage());
            tryReconnect();
        }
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

    /**************************************************************
     *
     * listener events
     *
     **************************************************************/

    /**
     * Message handler - processes new protocol messages only
     */
    private void receiveMessage(String message) {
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
        for (ChatEventListener listener : listeners) {
        	if(connected) listener.onInitAfterConnected();
            listener.onConnectionStatusChanged(connected);
        }
    }

	private void onConnectionError(Exception ex) {
        for (ChatEventListener listener : listeners) {
            listener.onConnectionError(ex);
        }
    }
    
    private void onReconnectFailed() {
        isReconnecting = false;
        reconnectAttempts = 0;
        pendingMessage = null; // Clear pending message on final failure

        for (ChatEventListener listener : listeners) {
            listener.onReconnectFailed(reconnectAttempts);
        }

        // Reset manual retry flag
        isManualRetry = false;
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
     * Show dialog when Runtime is not installed
     */
    private void showRuntimeNotInstalledDialog() {
        Display.getDefault().asyncExec(() -> {
            try {
                boolean openSettings = MessageDialog.openQuestion(
                    PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
                    "Runtime 미설치",
                    "DAVIS Runtime이 설치되지 않았습니다.\n설정에서 Runtime을 다운로드하시겠습니까?");

                if (openSettings) {
                    PreferencesUtil.createPreferenceDialogOn(
                        PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
                        "com.skax.davis.ui.preference.DavisPreferencePage",
                        null,
                        null
                    ).open();

                    // 설정 다이얼로그가 닫힌 후 Runtime 상태 확인하고 연결 시도
                    RuntimeManager runtimeManager = RuntimeManager.getInstance();
                    if (runtimeManager.isInstalled() && runtimeManager.getStatus() == RuntimeManager.RuntimeStatus.RUNNING) {
                        logger.debug("Runtime is now installed and running, attempting WebSocket connection...");
                        connect();
                    }
                }
            } catch (Exception e) {
                logger.error("Failed to show Runtime not installed dialog", e);
            }
        });
    }

    /**
     * Start Runtime via Eclipse Job and then connect
     * This shows progress in Eclipse's Progress Bar
     */
    private boolean startRuntimeAndConnect() {
        Job job = new Job("DAVIS Runtime 시작") {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    monitor.beginTask("DAVIS Runtime을 시작하는 중...", IProgressMonitor.UNKNOWN);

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

                        // Show error dialog with option to open settings
                        boolean openSettings = MessageDialog.openQuestion(
                            PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
                            "Runtime 시작 실패",
                            "DAVIS Runtime 시작에 실패했습니다.\n\n오류: " + e.getMessage() +
                            "\n\n설정을 확인하시겠습니까?");

                        if (openSettings) {
                            PreferencesUtil.createPreferenceDialogOn(
                                PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
                                "com.skax.davis.ui.preference.DavisPreferencePage",
                                null,
                                null
                            ).open();
                        }
                    });

                    return new Status(IStatus.ERROR, DavisCodeUI.PLUGIN_ID,
                        "Runtime 시작 실패: " + e.getMessage(), e);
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
        Job job = new Job("DAVIS Runtime 대기") {
            @Override
            protected IStatus run(IProgressMonitor monitor) {
                try {
                    monitor.beginTask("DAVIS Runtime이 준비될 때까지 대기 중...", IProgressMonitor.UNKNOWN);

                    RuntimeManager runtimeManager = RuntimeManager.getInstance();
                    boolean healthy = runtimeManager.waitForHealthy(60);

                    if (!healthy) {
                        logger.warn("Runtime did not become healthy within timeout");

                        Display.getDefault().asyncExec(() -> {
                            notifyConnectionError("Runtime 시작 시간 초과 (60초)");
                            MessageDialog.openError(
                                PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
                                "Runtime 시작 시간 초과",
                                "DAVIS Runtime이 60초 내에 시작되지 않았습니다.\n설정에서 Runtime 상태를 확인해주세요.");
                        });

                        return new Status(IStatus.ERROR, DavisCodeUI.PLUGIN_ID, "Runtime 시작 시간 초과");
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
     * Internal method to connect WebSocket (called from Job)
     */
    private boolean connectWebSocketInternal() {
        // Retry logic with exponential backoff
        int attempt = 0;
        int delay = INITIAL_RETRY_DELAY_MS;

        while (attempt < MAX_INITIAL_RETRY_ATTEMPTS) {
            try {
                String currentCsid = getOrCreateCSID();
                int runtimePort = DavisPreferenceUtil.getRuntimePort();
                String serverUri = SERVER_URL_PREFIX + "127.0.0.1:" + runtimePort + SERVER_URL_SUFFIX;

                final String csidForCallback = currentCsid;
                client = new WebSocketClient(new URI(serverUri + currentCsid)) {
                    @Override
                    public void onOpen(ServerHandshake handshake) {
                        logger.debug("websocket is opened with CSID: {}", csidForCallback);
                        isConnected = true;
                        reconnectAttempts = 0;
                        isReconnecting = false;
                        onConnectionEvent(true);

                        if (pendingMessage != null) {
                            logger.debug("Sending pending message after reconnection: {}", pendingMessage);
                            sendMessageDirect(pendingMessage);
                            pendingMessage = null;
                        }
                    }

                    @Override
                    public void onMessage(String message) {
                        if(isRuntimeIfLogEnabled) logger.debug("[rawRecvMessage <<<] {}", message);
                        if(isRuntimeIfLogSysoutEnabled) System.out.println("[rawRecvMessage <<<] " + message);
                        receiveMessage(message);
                    }

                    @Override
                    public void onClose(int code, String reason, boolean remote) {
                        logger.debug("websocket is closed. code: {}, reason: {}, remote: {}", code, reason, remote);
                        isConnected = false;
                        onConnectionEvent(false);

                        if (remote || (code != 1000 && code != 1001)) {
                            logger.debug("Unexpected connection lost (code: {}), attempting reconnect", code);
                            tryReconnect();
                        }
                    }

                    @Override
                    public void onError(Exception ex) {
                        logger.debug("websocket error: {}", ex.getMessage());
                        isConnected = false;
                        onConnectionError(ex);
                        tryReconnect();
                    }
                };

                client.setConnectionLostTimeout(30);
                logger.debug("WebSocket connection attempt {} initiated successfully", attempt + 1);
                client.connect();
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
        logger.debug("Clearing session data but keeping persistent CSID: {}", csid);
        // Keep CSID persistent, only clear temporary data
        pendingMessage = null; // Clear pending message when session is cleared
        pendingRequests.clear(); // Clear pending requests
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

    public void setAutoReconnectOnSend(boolean enabled) {
        this.autoReconnectOnSend = enabled;
        logger.debug("Auto-reconnect on send {}", enabled ? "enabled" : "disabled");
    }

    public boolean isAutoReconnectOnSend() {
        return autoReconnectOnSend;
    }

    public String getPendingMessage() {
        return pendingMessage;
    }

    public void resetReconnectAttempts() {
        reconnectAttempts = 0;
        isReconnecting = false;
        isManualRetry = true;
        logger.debug("Reconnect attempts reset for manual retry");
    }

    /**
     * Manually initiates a connection (used for retry after failure).
     * Clears the manual stop flag so the runtime can be auto-started.
     *
     * @return true if connection attempt was initiated, false otherwise
     */
    public boolean connectManually() {
        isManualRetry = true;
        // Clear manual stop flag so runtime can be started
        RuntimeManager.getInstance().clearManuallyStopped();
        return connect();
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
        WebSocketMessage message = MessageFactory.createChatHistoryAdd();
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
     * Send history load message
     */
    public void sendChatHistoryLoad(String chatSessionId) {
        WebSocketMessage message = MessageFactory.createChatHistoryLoad(chatSessionId);
        sendWebSocketMessage(message);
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
     * Runtime I/F log enabled 상태 초기화 및 리스너 등록
     */
    private void initializeRuntimeIfLogEnabledState() {
        try {
            IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
            this.isRuntimeIfLogEnabled = DavisPreferenceUtil.isRuntimeIfLogEnabled();
            this.isRuntimeIfLogSysoutEnabled = DavisPreferenceUtil.isRuntimeIfLogSysoutEnabled();
            
            if (!listenerRegistered) {
                store.addPropertyChangeListener(this);
                listenerRegistered = true;
            }
        } catch (Exception e) {
            this.isRuntimeIfLogEnabled = false;
            this.isRuntimeIfLogSysoutEnabled = false;
        }
    }
    
    @Override
    public void propertyChange(PropertyChangeEvent event) {
        if (DavisPreferenceConstants.RUNTIME_IF_LOG_ENABLED.equals(event.getProperty())) {
            Object newValue = event.getNewValue();
            if (newValue instanceof Boolean) {
                this.isRuntimeIfLogEnabled = (Boolean) newValue;
            } else if (newValue instanceof String) {
                this.isRuntimeIfLogEnabled = Boolean.parseBoolean((String) newValue);
            } else {
                // fallback: 예상치 못한 타입의 경우 PreferenceStore에서 직접 읽기
                try {
                    IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
                    this.isRuntimeIfLogEnabled = store.getBoolean(DavisPreferenceConstants.RUNTIME_IF_LOG_ENABLED);
                } catch (Exception e) {
                    this.isRuntimeIfLogEnabled = false;
                }
            }
        } else if (DavisPreferenceConstants.RUNTIME_IF_LOG_SYSOUT_ENABLED.equals(event.getProperty())) {
            Object newValue = event.getNewValue();
            if (newValue instanceof Boolean) {
                this.isRuntimeIfLogSysoutEnabled = (Boolean) newValue;
            } else if (newValue instanceof String) {
                this.isRuntimeIfLogSysoutEnabled = Boolean.parseBoolean((String) newValue);
            } else {
                // fallback: 예상치 못한 타입의 경우 PreferenceStore에서 직접 읽기
                try {
                    IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
                    this.isRuntimeIfLogSysoutEnabled = store.getBoolean(DavisPreferenceConstants.RUNTIME_IF_LOG_SYSOUT_ENABLED);
                } catch (Exception e) {
                    this.isRuntimeIfLogSysoutEnabled = false;
                }
            }
        }
    }

	public void setChatSessionId(String chatSessionId) {
		this.chatSessionId  = chatSessionId;
	}
    
}
