package com.skax.davis.ui.chat.facade;

import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.state.ChatStateManager;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Facade providing high-level operations for BrowserFunctions.
 *
 * <p>This class orchestrates multiple low-level operations into meaningful
 * business operations, simplifying the code in BrowserFunction implementations
 * and making the logic more testable.</p>
 *
 * <p>Benefits:</p>
 * <ul>
 *   <li>Reduces code duplication in BrowserFunction classes</li>
 *   <li>Centralizes orchestration logic for easier testing</li>
 *   <li>Makes BrowserFunction classes thin adapters</li>
 *   <li>Provides clear, high-level API for common operations</li>
 * </ul>
 *
 * @since 2.0.0
 */
public class ChatViewFacade {

	private static final Logger logger = LoggerFactory.getLogger(ChatViewFacade.class);

	private final ChatStateManager stateManager;
	private final WebSocketFacade webSocketFacade;
	private final ChatUIOperations uiOperations;
	private final ChatBrowserOperations browserOperations;

	/**
	 * Creates a new ChatViewFacade.
	 *
	 * @param stateManager the chat state manager
	 * @param webSocketFacade the WebSocket facade
	 * @param uiOperations UI operations interface
	 * @param browserOperations browser operations interface
	 */
	public ChatViewFacade(
			ChatStateManager stateManager,
			WebSocketFacade webSocketFacade,
			ChatUIOperations uiOperations,
			ChatBrowserOperations browserOperations) {
		this.stateManager = stateManager;
		this.webSocketFacade = webSocketFacade;
		this.uiOperations = uiOperations;
		this.browserOperations = browserOperations;
	}

	/**
	 * Clears the chat and reconnects with a fresh session.
	 *
	 * <p>This operation:</p>
	 * <ol>
	 *   <li>Clears all chat state (messages, request IDs, stream IDs)</li>
	 *   <li>Clears the input field</li>
	 *   <li>Clears the browser chat UI</li>
	 *   <li>Disconnects and clears the WebSocket session</li>
	 *   <li>Updates connection status</li>
	 *   <li>Reconnects after a short delay</li>
	 * </ol>
	 *
	 * <p>Used by: ClearChatFunction</p>
	 */
	public void clearChatAndReconnect() {
		logger.debug("Clearing chat and reconnecting with fresh session");

		// 새 대화 시작 — 세션 자동 승인 목록 초기화
		if (webSocketFacade.getManager() != null) {
			webSocketFacade.getManager().clearSessionAutoApprove();
		}

		// Clear state
		stateManager.clearAll();

		// Clear input field
		uiOperations.clearInputArea();

		// Clear browser UI
		browserOperations.executeJavaScript("clearChat();");

		// Disconnect and clear session
		webSocketFacade.disconnect();
		webSocketFacade.clearSession();
		logger.debug("WebSocket disconnected and session cleared");

		// Update UI status
		uiOperations.onConnectionStatusChanged(false);

		// Schedule reconnection after short delay
		Display.getDefault().timerExec(500, () -> {
			browserOperations.executeJavaScript("showWelcomeMessage();");
			boolean connectionAttempted = webSocketFacade.connect();
			if (connectionAttempted) {
				logger.debug("WebSocket reconnecting after chat clear");
			} else {
				logger.warn("WebSocket reconnection was not attempted after chat clear (API key may be missing)");
			}
		});
	}

	/**
	 * Clears the chat UI but keeps the current session.
	 *
	 * <p>This operation:</p>
	 * <ol>
	 *   <li>Clears all chat state</li>
	 *   <li>Clears the input field</li>
	 *   <li>Clears the browser chat UI</li>
	 *   <li>Disconnects but does NOT clear the session</li>
	 *   <li>Reconnects to continue the session</li>
	 * </ol>
	 *
	 * <p>Used by: ClearChatKeepSessionFunction</p>
	 */
	public void clearChatKeepSession(String id) {
		logger.debug("Clearing chat UI but keeping session");

		// Clear state
		stateManager.clearAll();

		// Clear input field
		uiOperations.clearInputArea();

		// Clear browser UI
		browserOperations.executeJavaScript("clearChat();");
		
		uiOperations.setHistoryLoading(true);
		webSocketFacade.sendChatHistoryLoad(id);

	}
	
	/**
	 * remove chat session
	 *
	 * <p>This operation:</p>
	 * <ol>
	 *   <li>remove chat session</li>
	 * </ol>
	 *
	 * <p>Used by: ClearChatKeepSessionFunction</p>
	 */
	public void removeChatSession(String id) {
		logger.debug("Remove chat session");
		webSocketFacade.sendChatHistoryRemove(id);
	}

	/**
	 * Cancels the current streaming response.
	 *
	 * <p>This operation:</p>
	 * <ol>
	 *   <li>Gets the current stream ID</li>
	 *   <li>Sends a cancel request to the server</li>
	 *   <li>Cancels the cancel button timer</li>
	 *   <li>Hides the cancel button</li>
	 *   <li>Clears the current stream ID</li>
	 * </ol>
	 *
	 * <p>Used by: CancelStreamFunction</p>
	 */
	public void cancelCurrentStream() {
		String currentStreamId = stateManager.getCurrentStreamId();
		if (currentStreamId == null) {
			logger.warn("Cannot cancel stream: no active stream");
			return;
		}

		logger.debug("Cancelling stream: {}", currentStreamId);

		// Send cancel request
		webSocketFacade.sendStreamCancel(currentStreamId);

		// Cancel timer and hide button immediately
		uiOperations.cancelButtonTimerCancel();
		uiOperations.hideCancelButton();

		// Clear current stream state
		stateManager.clearCurrentStreamId();

		logger.debug("Stream cancelled successfully");
	}

	/**
	 * WebSocket 취소 메시지만 즉시 전송 (별도 스레드에서 호출용, Display 스레드 큐 우회)
	 */
	public void sendStreamCancelImmediate() {
		String currentStreamId = stateManager.getCurrentStreamId();
		if (currentStreamId == null) {
			logger.warn("Cannot cancel stream: no active stream");
			return;
		}
		logger.debug("Sending stream cancel immediately: {}", currentStreamId);
		webSocketFacade.sendStreamCancel(currentStreamId);
	}

	/**
	 * 취소 후 UI 처리만 수행 (Display 스레드에서 호출용)
	 */
	public void cancelCurrentStreamUI() {
		uiOperations.cancelButtonTimerCancel();
		uiOperations.hideCancelButton();
		stateManager.clearCurrentStreamId();
		// 취소 후 새 채팅(+) 버튼 활성화
		browserOperations.executeJavaScript("setNewChatEnabled(true);");
		logger.debug("Stream cancel UI updated");
	}

	/**
	 * Retries the WebSocket connection manually.
	 *
	 * <p>This operation:</p>
	 * <ol>
	 *   <li>Resets the reconnection attempt counter</li>
	 *   <li>Attempts to connect if not already connected</li>
	 * </ol>
	 *
	 * <p>Used by: RetryConnectionFunction</p>
	 */
	public void retryConnection() {
		logger.debug("Manual connection retry initiated");

		// Reset reconnect attempts to allow fresh attempts
		webSocketFacade.resetReconnectAttempts();

		// Only connect if not already connected
		if (!webSocketFacade.isConnected()) {
			boolean connectionAttempted = webSocketFacade.connectManually();
			if (connectionAttempted) {
				logger.debug("Attempting manual connection");
			} else {
				logger.warn("Manual connection was not attempted (API key may be missing)");
			}
		} else {
			logger.debug("Already connected, retry not needed");
		}
	}

	/**
	 * Forces a fresh WebSocket reconnect — closes the current socket and reconnects.
	 *
	 * <p>Unlike {@link #retryConnection()}, this does <em>not</em> short-circuit when the
	 * existing socket is still open. Required when the target endpoint has changed
	 * (e.g. user updated the Runtime port in External Runtime mode), where the stale
	 * socket must be torn down before connecting to the new port.</p>
	 */
	public void forceReconnect() {
		logger.debug("Force WebSocket reconnect initiated");
		webSocketFacade.resetReconnectAttempts();
		boolean connectionAttempted = webSocketFacade.forceReconnect();
		if (!connectionAttempted) {
			logger.warn("Force reconnect was not initiated");
		}
	}

	/**
	 * Sends a message from the input area.
	 *
	 * <p>This operation:</p>
	 * <ol>
	 *   <li>Gets the message from the input area</li>
	 *   <li>Validates that the message is not empty and input is enabled</li>
	 *   <li>Clears the input area</li>
	 *   <li>Returns the message for further processing</li>
	 * </ol>
	 *
	 * <p>Used by: SendMessageFunction</p>
	 *
	 * @return the message to send, or null if invalid
	 */
	public String prepareMessageToSend() {
		String message = uiOperations.getInputAreaText();

		if (message == null || message.isEmpty()) {
			logger.debug("Message is empty, not sending");
			return null;
		}

		if (!uiOperations.isInputEnabled()) {
			logger.warn("Input is disabled, cannot send message");
			return null;
		}

		// Clear input area
		uiOperations.clearInputArea();

		logger.debug("Message prepared for sending: length={}", message.length());
		return message;
	}

	/**
	 * Handles showing the appropriate file wizard based on extension.
	 *
	 * <p>This operation:</p>
	 * <ol>
	 *   <li>Checks if the extension is .java and new class wizard is enabled</li>
	 *   <li>Shows either NewClassWizard or CustomNewFileWizard accordingly</li>
	 * </ol>
	 *
	 * <p>Used by: ShowNewFileWizardFunction</p>
	 *
	 * @param codeContent the code content to populate
	 * @param charset the character set
	 * @param extension the file extension (e.g., ".java", ".xml")
	 */
	public void showFileWizard(String codeContent, String charset, String extension) {
		logger.debug("Showing file wizard for extension: {}", extension);

		if (uiOperations.shouldUseNewClassWizard() && ".java".equals(extension)) {
			uiOperations.showNewClassWizard(codeContent, charset);
		} else {
			uiOperations.showCustomNewFileWizard(codeContent, charset, extension);
		}
	}

	// Getters for direct access when needed

	/**
	 * Gets the chat state manager.
	 *
	 * @return the state manager
	 */
	public ChatStateManager getStateManager() {
		return stateManager;
	}

	/**
	 * Gets the WebSocket facade.
	 *
	 * @return the WebSocket facade
	 */
	public WebSocketFacade getWebSocketFacade() {
		return webSocketFacade;
	}

	/**
	 * Gets the UI operations interface.
	 *
	 * @return the UI operations
	 */
	public ChatUIOperations getUiOperations() {
		return uiOperations;
	}

	/**
	 * Gets the browser operations interface.
	 *
	 * @return the browser operations
	 */
	public ChatBrowserOperations getBrowserOperations() {
		return browserOperations;
	}
}
