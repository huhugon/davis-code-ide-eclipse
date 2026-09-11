package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-1929: BrowserFunction to query the next auto-refresh time for each config item
 * (설정 새로고침 아이콘 마우스 오버 시 호출). Result arrives asynchronously as
 * kind=agent_config action=config_status push.
 */
public class GetConfigStatusFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(GetConfigStatusFunction.class);
	private final ChatContentView chatView;

	public GetConfigStatusFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			chatView.sendConfigStatus();
			logger.debug("Called config status");
			return null;
		} catch (Exception e) {
			logger.error("Error calling config status", e);
			return null;
		}
	}
}
