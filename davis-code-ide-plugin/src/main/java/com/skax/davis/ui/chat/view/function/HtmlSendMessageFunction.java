package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction called from HTML textarea when user presses Enter to send.
 * Bridges the HTML input to the existing Java handleSendMessage flow.
 */
public class HtmlSendMessageFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(HtmlSendMessageFunction.class);
	private final ChatContentView view;

	public HtmlSendMessageFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String message = ((String) arguments[0]).trim();
			if (!message.isEmpty()) {
				logger.debug("HTML input send: {}", message.substring(0, Math.min(50, message.length())));
				Display.getDefault().asyncExec(() -> {
					try {
						view.handleSendMessage(message);
					} catch (Exception e) {
						logger.error("Error sending message from HTML input", e);
					}
				});
			}
		}
		return null;
	}
}
