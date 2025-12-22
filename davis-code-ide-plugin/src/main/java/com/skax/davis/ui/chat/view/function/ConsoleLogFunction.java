package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle console logging from the browser JavaScript.
 * This function allows JavaScript console messages to be logged through the Eclipse logger.
 */
public class ConsoleLogFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ConsoleLogFunction.class);

	public ConsoleLogFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			if (arguments.length > 0) {
				String level = "INFO";
				String message = "";

				if (arguments.length >= 2) {
					level = arguments[0] != null ? arguments[0].toString() : "INFO";
					message = arguments[1] != null ? arguments[1].toString() : "";
				} else {
					message = arguments[0] != null ? arguments[0].toString() : "";
				}

				// Eclipse logger로 출력
				switch (level.toUpperCase()) {
					case "ERROR":
						logger.error("[Browser] {}", message);
						break;
					case "WARN":
					case "WARNING":
						logger.warn("[Browser] {}", message);
						break;
					case "DEBUG":
						logger.debug("[Browser] {}", message);
						break;
					default:
						logger.debug("[Browser] {}", message);
						break;
				}
			}
			return null;
		} catch (Exception e) {
			logger.error("Error in console log function", e);
			return null;
		}
	}
}
