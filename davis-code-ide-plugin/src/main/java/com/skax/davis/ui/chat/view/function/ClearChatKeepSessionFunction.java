package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle clearing chat while keeping the current session.
 * This function clears the chat UI but maintains the session ID when reconnecting,
 * allowing the conversation to continue in the same context.
 */
public class ClearChatKeepSessionFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ClearChatKeepSessionFunction.class);
	private final ChatContentView chatView;

	public ClearChatKeepSessionFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// Clear chat state but keep session ID
				chatView.clearCurrentAiMessage();
				chatView.clearCurrentReqId();

				// Clear input field
				chatView.clearInputArea();

				// Clear browser chat content immediately
				chatView.executeJavaScript("clearChat();");
				chatView.executeJavaScript("showWelcomeMessage();");

				// Reset connection status
				chatView.onConnectionStatusChanged(false);

				// Disconnect and wait before reconnecting with existing session
				chatView.disconnectWebSocket();
				// Note: No clearSession() call - keep existing session ID
				logger.info("WebSocket disconnected, will reconnect with existing session");

				// Wait for disconnect to complete before reconnecting
				Display.getDefault().timerExec(500, () -> {
					chatView.connectWebSocket();
					logger.info("WebSocket reconnecting with existing session after chat clear");
				});

				logger.info("Chat cleared with existing session, reconnection scheduled");
			} catch (Exception e) {
				logger.error("Error clearing chat with keep session", e);
			}
		});
		return null;
	}
}
