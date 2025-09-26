package com.skax.davis.ui.chat.service;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

import org.eclipse.core.resources.IProject;
import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

import com.google.gson.Gson;
import com.skax.davis.ui.chat.protocol.ChatResponse;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.chat.util.EditorInfoExtractor;
import com.skax.davis.ui.chat.workspace.WorkspaceMessageBuilder;
import com.skax.davis.ui.listener.ChatEventListener;

public class ChatWebSocketManager {

	private final boolean TRACE_DATA = true;	// flag 4 send/recv raw message logging
	
    private static ChatWebSocketManager instance = null;
	private static Gson gson = new Gson();
    private static String serverUri = "ws://localhost:8000/ws?csid=";

    private LinkedHashSet<ChatEventListener> listeners = new LinkedHashSet<>();
    private WebSocketClient client = null;
    private boolean isConnected = false;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final int MAX_RECONNECT_ATTEMPTS = 3; // 3번 시도 후 실패
    private final int RECONNECT_DELAY_SECONDS = 5; // 5초 간격
    private int reconnectAttempts = 0;
    private boolean isReconnecting = false;

    // CSID (Client Session ID) for plugin instance identification
    private String csid = null;
    private boolean sessionPersistenceEnabled = true;

    // Request tracking
    private Map<String, String> pendingRequests = new ConcurrentHashMap<>();

    // Message queuing for auto-reconnect
    private String pendingMessage = null;
    private boolean autoReconnectOnSend = true;
    private boolean isManualRetry = false;
    
    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketManager.class);

    private ChatWebSocketManager() {
        // Generate CSID once during plugin initialization
        csid = UUID.randomUUID().toString();
        logger.info("ChatWebSocketManager initialized with persistent CSID: {}", csid);
    }
    
    public static synchronized ChatWebSocketManager getInstance() {
        if (instance == null) {
            instance = new ChatWebSocketManager();
        }
        return instance;
    }

    public void connect() {
        if (client != null && client.isOpen()) {
            return;
        }

        try {
            // Generate or reuse CSID for this plugin instance
            String currentCsid = getOrCreateCSID();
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
                        logger.info("Sending pending message after reconnection: {}", pendingMessage);
                        sendMessageDirect(pendingMessage);
                        pendingMessage = null;
                    }
                }

                @Override
                public void onMessage(String message) {
//                	logger.debug("receiveMessage: {}", message);
                    if(TRACE_DATA) logger.debug("[rawRecvMessage] {}", message);
                    receiveMessageWithDualProtocol(message);
                }

                @Override
                public void onClose(int code, String reason, boolean remote) {
                	logger.debug("websocket is closed. code: {}, reason: {}, remote: {}", code, reason, remote);
                    isConnected = false;
                    onConnectionEvent(false);

                    // Only show failure overlay for unexpected disconnections
                    // Code 1000 is normal closure, don't treat as failure
                    if (code != 1000) {
                        logger.info("Unexpected connection lost (code: {}), showing failure overlay", code);
                        onReconnectFailed();
                    } else {
                        logger.debug("Normal WebSocket closure (code: 1000), no failure overlay needed");
                    }
                    
                    // not-use
                    //tryReconnect();
                }

                @Override
                public void onError(Exception ex) {
                	logger.debug("websocket is error.", ex);
                    isConnected = false;
                    onConnectionError(ex);

                    // No retry, immediately notify connection failed
                    logger.info("Connection error, showing failure overlay immediately");
                    onReconnectFailed();
                    
                    
                 // not-use
                 //tryReconnect();
                    
                }
            };
            
            client.connect();
            
        } catch (Exception e) {
            e.printStackTrace();

            // No retry, immediately notify connection failed
            logger.info("Initial connection attempt failed with exception: {}", e.getMessage());
            onReconnectFailed();
            
            // not-use
            //tryReconnect();
        }
    }

    public void disconnect() {
        if (client != null && client.isOpen()) {
            client.close();
        }
        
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
            logger.info("Connection lost. Cannot send message, showing failure overlay: {}", message);
            onReconnectFailed();
        }
    }

    public String sendChatMessage(String query) {
        // 에디터 정보 추출 (기본 메서드 사용)
        EditorInfoExtractor.EditorInfo editorInfo = EditorInfoExtractor.extractEditorInfo();

        // 에디터 정보를 포함한 chat request 생성
        WebSocketMessage chatRequest = MessageFactory.createChatRequestWithEditorInfo(query, editorInfo);
        String rawMessage = MessageFactory.serialize(chatRequest);
        sendMessageDirect(rawMessage);
        return chatRequest.getReqId();
    }

    public String sendChatMessageWithCurrentResource(String query, org.eclipse.core.resources.IResource currentSelectedResource) {
        // currentSelectedResource를 활용한 에디터 정보 추출
        EditorInfoExtractor.EditorInfo editorInfo = EditorInfoExtractor.extractEditorInfoWithCurrentResource(currentSelectedResource);

        // 에디터 정보를 포함한 chat request 생성
        WebSocketMessage chatRequest = MessageFactory.createChatRequestWithEditorInfo(query, editorInfo);
        String rawMessage = MessageFactory.serialize(chatRequest);
        sendMessageDirect(rawMessage);
        return chatRequest.getReqId();
    }

    public void sendWebSocketMessage(WebSocketMessage message) {
        String rawMessage = MessageFactory.serialize(message);
        sendMessageDirect(rawMessage);
    }

    private void sendMessageDirect(String rawMessage) {
        if (client != null && client.isOpen()) {
            //logger.info("메시지 전송: {}", rawMessage);
            if(TRACE_DATA) logger.debug("[rawSendMessage] {}", rawMessage);
            client.send(rawMessage);
        }
    }

    // Removed automatic retry logic - now immediately fails on disconnection
    private void tryReconnect() {

        // No longer used - connections fail immediately
        logger.debug("tryReconnect() called but automatic retry is disabled");
    	
    	
    	/****
    	// 연결 끊기면 재시도
        if (isReconnecting || (MAX_RECONNECT_ATTEMPTS > 0 && reconnectAttempts >= MAX_RECONNECT_ATTEMPTS)) {
            return;
        }

        isReconnecting = true;
        reconnectAttempts++;

        int delaySeconds = Math.min(60, (int) Math.pow(2, reconnectAttempts)); // 최대 60초 제한

        scheduler.schedule(() -> {
            logger.info("재연결 시도 중... ({})", reconnectAttempts);
            connect();
        }, delaySeconds, TimeUnit.SECONDS);
        
    	*******/
    	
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
     * Dual protocol message handler - supports both legacy and new protocol
     */
    private void receiveMessageWithDualProtocol(String message) {
        ChatResponse response = null;
        try {
            if (MessageFactory.isNewProtocol(message)) {
                // New protocol: parse as WebSocketMessage and convert to legacy
                WebSocketMessage wsMessage = MessageFactory.parse(message);
                response = MessageFactory.toLegacyChatResponse(wsMessage);

                // Track reqId for responses
                if (wsMessage.getReplyTo() != null) {
                    pendingRequests.remove(wsMessage.getReplyTo());
                }

            } else {
                // Legacy protocol: parse directly as ChatResponse
                response = gson.fromJson(message, ChatResponse.class);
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

    /**
     * Legacy method for backward compatibility
     */
    private void receiveMessage(String message) {
        receiveMessageWithDualProtocol(message);
    }

    private void onConnectionEvent(boolean connected) {
        for (ChatEventListener listener : listeners) {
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
        pendingMessage = null; // Clear pending message on final failure

        for (ChatEventListener listener : listeners) {
            listener.onReconnectFailed(1); // Always 1 attempt now
        }

        // Reset manual retry flag
        isManualRetry = false;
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
        logger.info("Clearing session data but keeping persistent CSID: {}", csid);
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
        logger.info("Session persistence {}", enabled ? "enabled" : "disabled");
    }

    public boolean isSessionPersistenceEnabled() {
        return sessionPersistenceEnabled;
    }

    public void setAutoReconnectOnSend(boolean enabled) {
        this.autoReconnectOnSend = enabled;
        logger.info("Auto-reconnect on send {}", enabled ? "enabled" : "disabled");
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
        logger.info("Reconnect attempts reset for manual retry");
    }

    public void connectManually() {
        isManualRetry = true;
        connect();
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
    
    /**************************************************************
    *
    * test
    *
    **************************************************************/
    
    public void testMessage(String message) {
    	receiveMessage(message);
    }
    
    
    
}
