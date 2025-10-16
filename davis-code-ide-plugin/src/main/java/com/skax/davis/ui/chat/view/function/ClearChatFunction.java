package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle clearing chat and starting a new conversation.
 * This function clears the chat UI, disconnects the WebSocket, clears the session,
 * and reconnects to start a fresh conversation.
 */
public class ClearChatFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ClearChatFunction.class);
	private final ChatContentView chatView;

	public ClearChatFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// Clear chat state immediately
				chatView.clearCurrentAiMessage();
				chatView.clearCurrentReqId();

				// Clear input field
				chatView.clearInputArea();

				// Clear browser chat content immediately
				chatView.executeJavaScript("clearChat();");
				chatView.executeJavaScript("showWelcomeMessage();");

				// Disconnect existing WebSocket and clear session
				chatView.disconnectWebSocket();
				chatView.clearWebSocketSession(); // Clear session for new conversation
				logger.info("WebSocket disconnected and session cleared for chat clear");

				// Reset connection status
				chatView.onConnectionStatusChanged(false);

				// Wait for disconnect to complete before reconnecting
				Display.getDefault().timerExec(500, () -> {
					chatView.connectWebSocket();
					logger.info("WebSocket reconnecting after chat clear");
				});

				logger.info("Chat cleared and WebSocket reconnection scheduled");
			} catch (Exception e) {
				logger.error("Error clearing chat", e);
			}
		});
		return null;
	}
}
