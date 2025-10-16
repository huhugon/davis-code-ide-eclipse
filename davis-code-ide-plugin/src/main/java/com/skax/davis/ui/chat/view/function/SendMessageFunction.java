package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle sending messages from the browser UI.
 * This function is triggered when the user clicks the send button in the status area.
 */
public class SendMessageFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(SendMessageFunction.class);
	private final ChatContentView chatView;

	public SendMessageFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// Get message from SWT input area
				String message = chatView.getInputAreaText();

				if (!message.isEmpty() && chatView.isInputEnabled()) {
					// Clear SWT input area
					chatView.clearInputArea();

					// Handle the message
					chatView.handleSendMessage(message);
					logger.debug("Message sent from status area button: " + message);
				}
			} catch (Exception e) {
				logger.error("Error sending message from status area button", e);
			}
		});
		return null;
	}
}
