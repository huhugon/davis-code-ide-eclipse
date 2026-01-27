package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to get the Runtime server URL.
 * This allows JavaScript to access the current Runtime URL for API calls.
 */
public class GetRuntimeUrlFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(GetRuntimeUrlFunction.class);

	public GetRuntimeUrlFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			RuntimeManager manager = RuntimeManager.getInstance();
			String url = manager.getRuntimeUrl();
			logger.debug("getRuntimeUrl called, returning: {}", url);
			return url;
		} catch (Exception e) {
			logger.error("Error getting runtime URL", e);
			return "http://localhost:8000";
		}
	}
}
