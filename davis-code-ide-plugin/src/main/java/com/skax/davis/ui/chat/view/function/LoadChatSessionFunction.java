package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to load a specific chat session.
 * This function takes a session ID and loads the corresponding chat session.
 */
public class LoadChatSessionFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(LoadChatSessionFunction.class);
	private final ChatContentView chatView;

	public LoadChatSessionFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String sessionId = (String) arguments[0];
			logger.debug("LoadChatSessionFunction called with sessionId: {}", sessionId);

			// Load the session through ChatView
			chatView.loadChatSession(sessionId);
			return null;
		}

		logger.warn("Invalid arguments for LoadChatSessionFunction");
		return null;
	}
}
