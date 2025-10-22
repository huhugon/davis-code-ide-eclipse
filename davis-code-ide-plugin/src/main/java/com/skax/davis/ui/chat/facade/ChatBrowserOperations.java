package com.skax.davis.ui.chat.facade;

/**
 * Interface for executing JavaScript in the chat browser.
 *
 * <p>This interface provides a thin abstraction over browser script execution,
 * following the Dependency Inversion Principle (DIP).</p>
 *
 * @since 2.0.0
 */
@FunctionalInterface
public interface ChatBrowserOperations {

	/**
	 * Executes a JavaScript script in the browser.
	 *
	 * @param script the JavaScript code to execute
	 */
	void executeJavaScript(String script);
}
