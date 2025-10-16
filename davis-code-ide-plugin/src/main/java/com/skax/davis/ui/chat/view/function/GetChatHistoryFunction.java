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
			// Get chat sessions from ChatView and build JSON
			String json = chatView.getChatSessionsAsJson();
			logger.info("Returning chat history JSON");
			return json;

		} catch (Exception e) {
			logger.error("Error getting chat history", e);
			return "[]";
		}
	}
}
