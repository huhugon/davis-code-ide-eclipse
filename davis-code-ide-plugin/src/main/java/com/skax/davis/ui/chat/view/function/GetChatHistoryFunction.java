package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to get chat history.
 * This function returns a JSON array of chat sessions with their IDs, titles, and timestamps.
 */
public class GetChatHistoryFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(GetChatHistoryFunction.class);
	private final ChatContentView chatView;

	public GetChatHistoryFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			// Async call chat sessions from ChatContentView
			chatView.sendChatHistoryList();
			logger.debug("Called chat history JSON");
			return null;

		} catch (Exception e) {
			logger.error("Error calling chat history", e);
			return null;
		}
	}
}
