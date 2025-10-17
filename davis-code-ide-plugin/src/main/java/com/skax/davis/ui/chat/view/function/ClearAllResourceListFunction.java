package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to clear all resources from the chat context.
 * This function removes all resources from the repository.
 * The repository will notify listeners (including ChatContentView) which will close the popup.
 */
public class ClearAllResourceListFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ClearAllResourceListFunction.class);
	private final ChatContentView view;

	public ClearAllResourceListFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			view.getResourceRepository().clearAllResources();
			logger.debug("Cleared all resources");
			return true;
		} catch (Exception e) {
			logger.error("Error clearing all resources", e);
			return false;
		}
	}
}
