package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle cancel button click during streaming responses.
 * This function cancels the current streaming response from the AI.
 */
public class CancelStreamFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(CancelStreamFunction.class);
	private final ChatContentView chatView;

	public CancelStreamFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				String currentStreamId = chatView.getCurrentStreamId();
				if (currentStreamId != null) {
					logger.info("Cancelling stream: " + currentStreamId);
					chatView.sendStreamCancel(currentStreamId);

					// Cancel timer, hide cancel button immediately
					chatView.cancelButtonTimerCancel();
					chatView.hideCancelButton();

					// Clear current stream
					chatView.clearCurrentStreamId();
				}
			} catch (Exception e) {
				logger.error("Error cancelling stream", e);
			}
		});
		return null;
	}
}
