package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.StringEscapeUtil;

/**
 * BrowserFunction to handle manual retry connection from the connection failed overlay.
 * This function allows users to manually attempt reconnection to the WebSocket server.
 */
public class RetryConnectionFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(RetryConnectionFunction.class);
	private final ChatContentView chatView;

	public RetryConnectionFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// Reset reconnection attempts to allow retry
				chatView.resetWebSocketReconnectAttempts();

				// Attempt connection
				if (!chatView.isWebSocketConnected()) {
					chatView.connectWebSocketManually();
					logger.info("Manual reconnection attempt initiated from overlay");
				} else {
					// Already connected, hide overlay
					this.getBrowser().execute("hideConnectionFailedOverlay();");
					logger.info("Connection already established, hiding overlay");
				}
			} catch (Exception e) {
				logger.error("Error during manual reconnection attempt", e);
				// Show error in overlay
				String errorMsg = "재연결에 실패했습니다. Agent 상태를 확인해주세요.";
				this.getBrowser().execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(errorMsg) + "');");
			}
		});
		return null;
	}
}
