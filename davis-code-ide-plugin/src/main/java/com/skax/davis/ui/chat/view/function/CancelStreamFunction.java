package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.facade.ChatViewFacade;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle cancel button click during streaming responses.
 *
 * <p>This function has been refactored (v2.0.0) to use ChatViewFacade,
 * which encapsulates the logic for canceling the current stream.</p>
 *
 * <p>Before refactoring: 10+ lines of orchestration logic.
 * After refactoring: Single method call to facade.</p>
 *
 * @since 1.0.0
 * @see ChatViewFacade#cancelCurrentStream()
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
				chatView.getChatViewFacade().cancelCurrentStream();
			} catch (Exception e) {
				logger.error("Error cancelling stream", e);
			}
		});
		return null;
	}
}
