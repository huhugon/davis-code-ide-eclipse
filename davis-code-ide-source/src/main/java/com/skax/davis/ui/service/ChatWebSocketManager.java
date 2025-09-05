package com.skax.davis.ui.service;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.UUID;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.handshake.ServerHandshake;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.google.gson.Gson;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.listener.ChatEventListener;
import com.skax.davis.ui.protocol.ChatRequest;
import com.skax.davis.ui.protocol.ChatResponse;

public class ChatWebSocketManager {

    private static ChatWebSocketManager instance = null;
	private static Gson gson = new Gson();
    private static String serverUri = "ws://localhost:8000/api/v1/chat/";

    private LinkedHashSet<ChatEventListener> listeners = new LinkedHashSet<>();
    private WebSocketClient client = null;
    private boolean isConnected = false;

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final int MAX_RECONNECT_ATTEMPTS = 5; // 0이면 무한
    private int reconnectAttempts = 0;
    private boolean isReconnecting = false;
    
    private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketManager.class);

    private ChatWebSocketManager() {
    	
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
            client = new WebSocketClient(new URI(serverUri + UUID.randomUUID().toString())) {
                @Override
                public void onOpen(ServerHandshake handshake) {
                	logger.debug("websocket is opened");
                    isConnected = true;
                    reconnectAttempts = 0;
                    isReconnecting = false;
                    onConnectionEvent(true);
                }

                @Override
                public void onMessage(String message) {
//                	logger.debug("receiveMessage: {}", message);
                    receiveMessage(message);
                }

                @Override
                public void onClose(int code, String reason, boolean remote) {
                	logger.debug("websocket is closed. code: {}, reason: {}, remote: {}", code, reason, remote);
                    isConnected = false;
                    onConnectionEvent(false);
                    tryReconnect();
                }

                @Override
                public void onError(Exception ex) {
                	logger.debug("websocket is error.", ex);
                    isConnected = false;
                    onConnectionError(ex);
                    tryReconnect();
                }
            };
            
            client.connect();
            
        } catch (Exception e) {
            e.printStackTrace();
            tryReconnect(); // 초기 연결 실패 시 재시도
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
    		logger.info("메시지 전송: {}", message);
    		
    		ChatRequest chatMessage = new ChatRequest(message);
            client.send(gson.toJson(chatMessage));
        }
    }

    private void tryReconnect() {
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
    }

    public void addListener(ChatEventListener listener) {
        listeners.add(listener);
    }

    public void removeListener(ChatEventListener listener) {
        listeners.remove(listener);
    }

    private void receiveMessage(String message) {
    	ChatResponse response = gson.fromJson(message, ChatResponse.class);
        for (ChatEventListener listener : listeners) {
            listener.onMessageReceived(response);
        }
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
    
}
