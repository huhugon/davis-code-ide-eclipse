package com.skax.davis.ui.chat.facade;

import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Facade for WebSocket operations, providing a simplified interface
 * and eliminating null-check duplication.
 *
 * <p>This class follows the Facade pattern to provide a cleaner API
 * for WebSocket management, hiding the complexity of null checks and
 * providing meaningful high-level operations.</p>
 *
 * <p>All methods are null-safe - they gracefully handle the case where
 * the underlying WebSocket manager is not available.</p>
 *
 * @since 2.0.0
 */
public class WebSocketFacade {

	private static final Logger logger = LoggerFactory.getLogger(WebSocketFacade.class);

	private final ChatWebSocketManager manager;

	/**
	 * Creates a new WebSocketFacade.
	 *
	 * @param manager the underlying ChatWebSocketManager (may be null)
	 */
	public WebSocketFacade(ChatWebSocketManager manager) {
		this.manager = manager;
	}

	/**
	 * Gets the underlying WebSocket manager.
	 *
	 * @return the ChatWebSocketManager, or null if not available
	 */
	public ChatWebSocketManager getManager() {
		return manager;
	}

	/**
	 * Disconnects the WebSocket connection.
	 * Safe to call even if not connected.
	 */
	public void disconnect() {
		if (manager != null) {
			manager.disconnect();
			logger.debug("WebSocket disconnected");
		} else {
			logger.warn("Cannot disconnect: WebSocket manager is null");
		}
	}

	/**
	 * Connects or reconnects the WebSocket.
	 *
	 * @return true if connection attempt was initiated, false otherwise
	 */
	public boolean connect() {
		if (manager != null) {
			boolean result = manager.connect();
			logger.debug("WebSocket connecting... result: {}", result);
			return result;
		} else {
			logger.warn("Cannot connect: WebSocket manager is null");
			return false;
		}
	}

	/**
	 * Manually initiates a connection (used for retry after failure).
	 *
	 * @return true if connection attempt was initiated, false otherwise
	 */
	public boolean connectManually() {
		if (manager != null) {
			boolean result = manager.connectManually();
			logger.debug("WebSocket manual connection initiated: {}", result);
			return result;
		} else {
			logger.warn("Cannot connect manually: WebSocket manager is null");
			return false;
		}
	}

	/**
	 * Forces a fresh reconnect by closing the live WebSocket (if any) and reconnecting.
	 *
	 * <p>Use this when the runtime endpoint has changed while a connection is alive
	 * (e.g. external Runtime port changed). A plain {@link #connectManually()} would
	 * return early because {@code isConnected()} is still true on the stale socket.</p>
	 *
	 * @return true if a reconnect attempt was initiated
	 */
	public boolean forceReconnect() {
		if (manager != null) {
			boolean result = manager.forceReconnect();
			logger.debug("WebSocket force reconnect initiated: {}", result);
			return result;
		} else {
			logger.warn("Cannot force reconnect: WebSocket manager is null");
			return false;
		}
	}

	/**
	 * Clears the current WebSocket session.
	 * This is typically called when starting a fresh conversation.
	 */
	public void clearSession() {
		if (manager != null) {
			manager.clearSession();
			logger.debug("WebSocket session cleared");
		} else {
			logger.warn("Cannot clear session: WebSocket manager is null");
		}
	}

	/**
	 * Checks if the WebSocket is currently connected.
	 *
	 * @return true if connected, false otherwise
	 */
	public boolean isConnected() {
		if (manager != null) {
			return manager.isConnected();
		}
		return false;
	}

	/**
	 * Resets the reconnection attempt counter.
	 * This should be called before manual retry to allow new attempts.
	 */
	public void resetReconnectAttempts() {
		if (manager != null) {
			manager.resetReconnectAttempts();
			logger.debug("WebSocket reconnect attempts reset");
		} else {
			logger.warn("Cannot reset reconnect attempts: WebSocket manager is null");
		}
	}

	/**
	 * Sends a stream cancellation message.
	 *
	 * @param streamId the ID of the stream to cancel
	 */
	public void sendStreamCancel(String streamId) {
		if (manager != null) {
			manager.sendStreamCancel(streamId);
			logger.debug("Stream cancel request sent: {}", streamId);
		} else {
			logger.warn("Cannot send stream cancel: WebSocket manager is null");
		}
	}

	/**
	 * Sends a history list message.
	 *
	 */
	public void sendChatHistoryList() {
		if (manager != null) {
			manager.sendChatHistoryList();
			logger.debug("Chat Session list request sent");
		} else {
			logger.warn("Cannot send Chat Session list request : WebSocket manager is null");
		}
	}
	
	/**
	 * DC-1929: 설정 새로고침 요청 전송.
	 */
	public void sendConfigReload() {
		if (manager != null) {
			manager.sendConfigReload();
			logger.debug("Config reload request sent");
		} else {
			logger.warn("Cannot send config reload request: WebSocket manager is null");
		}
	}

	/**
	 * DC-1929: 반영 시점 조회 요청 전송(호버 툴팁용).
	 */
	public void sendConfigStatus() {
		if (manager != null) {
			manager.sendConfigStatus();
			logger.debug("Config status request sent");
		} else {
			logger.warn("Cannot send config status request: WebSocket manager is null");
		}
	}

	/**
	 * Sends a history add message.
	 *
	 */
	public void sendChatHistoryAdd() {
		sendChatHistoryAdd(null);
	}

	public void sendChatHistoryAdd(java.util.function.Consumer<String> beforeSend) {
		if (manager != null) {
			manager.sendChatHistoryAdd(beforeSend);
			logger.debug("New Chat Session request sent");
		} else {
			logger.warn("Cannot send New Chat Session request : WebSocket manager is null");
		}
	}
	
	/**
	 * Sends a history remove message.
	 *
	 * @param chatSessionId the ID of the chat session to remove
	 */
	public void sendChatHistoryRemove(String chatSessionId) {
		if (manager != null) {
			manager.sendChatHistoryRemove(chatSessionId);
			logger.debug("Remove Chat Session request sent");
		} else {
			logger.warn("Cannot send remove Chat Session request : WebSocket manager is null");
		}
	}

	/**
	 * DC-1043 — Sends a chat history rename(사용자 지정 제목) message.
	 *
	 * @param chatSessionId the chat session id (null/empty면 manager가 활성 세션으로 해석)
	 * @param title the new user-defined title
	 */
	public void sendChatHistoryRename(String chatSessionId, String title) {
		if (manager != null) {
			manager.sendChatHistoryRename(chatSessionId, title);
			logger.debug("Rename Chat Session request sent");
		} else {
			logger.warn("Cannot send rename Chat Session request : WebSocket manager is null");
		}
	}
	
	/**
	 * Sends a history load message.
	 *
	 * @param chatSessionId the ID of the chat session to load
	 */
	public void sendChatHistoryLoad(String chatSessionId) {
		if (manager != null) {
			manager.sendChatHistoryLoad(chatSessionId);
			logger.debug("Load Chat Session request sent");
		} else {
			logger.warn("Cannot send load Chat Session request : WebSocket manager is null");
		}
	}
	

	// High-level orchestration methods

	/**
	 * Disconnects and then reconnects the WebSocket.
	 * Useful when refreshing the connection.
	 *
	 * @return true if connection attempt was initiated, false otherwise
	 */
	public boolean reconnect() {
		if (manager != null) {
			disconnect();
			// Small delay could be added here if needed
			boolean result = connect();
			logger.debug("WebSocket reconnect initiated: {}", result);
			return result;
		} else {
			logger.warn("Cannot reconnect: WebSocket manager is null");
			return false;
		}
	}

	/**
	 * Starts a fresh session by clearing the current session and reconnecting.
	 *
	 * @return true if connection attempt was initiated, false otherwise
	 */
	public boolean startFreshSession() {
		if (manager != null) {
			disconnect();
			clearSession();
			boolean result = connect();
			logger.debug("Fresh WebSocket session started: {}", result);
			return result;
		} else {
			logger.warn("Cannot start fresh session: WebSocket manager is null");
			return false;
		}
	}

	/**
	 * Safely disconnects and clears session without reconnecting.
	 * Used when closing the chat view.
	 */
	public void shutdown() {
		if (manager != null) {
			disconnect();
			clearSession();
			logger.debug("WebSocket shutdown complete");
		}
	}
}
