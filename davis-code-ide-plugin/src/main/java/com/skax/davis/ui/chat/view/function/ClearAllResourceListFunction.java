package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to clear all resources from the chat context.
 * This function removes all resources from the repository.
 */
public class ClearAllResourceListFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ClearAllResourceListFunction.class);

	public ClearAllResourceListFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();
			repository.clearAllResources();
			logger.debug("Cleared all resources");
			return true;
		} catch (Exception e) {
			logger.error("Error clearing all resources", e);
			return false;
		}
	}
}
