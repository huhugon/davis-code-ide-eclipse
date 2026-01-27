package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.facade.ChatViewFacade;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle sending messages from the browser UI.
 *
 * <p>This function has been refactored (v2.0.0) to use ChatViewFacade
 * for validating and preparing the message before sending.</p>
 *
 * @since 1.0.0
 * @see ChatViewFacade#prepareMessageToSend()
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
				String message = chatView.getChatViewFacade().prepareMessageToSend();

				// Send the message if valid
				if (message != null) {
					chatView.handleSendMessage(message);
					logger.debug("Message sent: length={}", message.length());
				}
			} catch (Exception e) {
				logger.error("Error sending message from status area button", e);
			}
		});
		return null;
	}
}
