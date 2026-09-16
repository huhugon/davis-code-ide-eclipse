package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-1929: BrowserFunction to trigger a config reload (설정 새로고침 버튼 클릭).
 * Result arrives asynchronously as kind=agent_config action=config_reload push.
 */
public class ReloadConfigFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ReloadConfigFunction.class);
	private final ChatContentView chatView;

	public ReloadConfigFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			chatView.sendConfigReload();
			logger.debug("Called config reload");
			return null;
		} catch (Exception e) {
			logger.error("Error calling config reload", e);
			return null;
		}
	}
}
