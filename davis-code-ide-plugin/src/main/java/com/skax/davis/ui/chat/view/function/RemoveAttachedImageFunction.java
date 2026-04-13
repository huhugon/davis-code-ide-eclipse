package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to remove an attached image by index.
 * Called from JavaScript when the user clicks the remove button on an image thumbnail.
 */
public class RemoveAttachedImageFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(RemoveAttachedImageFunction.class);
	private final ChatContentView chatView;

	public RemoveAttachedImageFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length < 1) {
			logger.warn("RemoveAttachedImageFunction called without index argument");
			return null;
		}

		final int index;
		try {
			index = ((Number) arguments[0]).intValue();
		} catch (Exception e) {
			logger.error("Invalid index argument for RemoveAttachedImageFunction", e);
			return null;
		}

		Display.getDefault().asyncExec(() -> {
			try {
				chatView.removePendingImage(index);
				logger.debug("Removed attached image at index: {}", index);
			} catch (Exception e) {
				logger.error("Error removing attached image at index: {}", index, e);
			}
		});
		return null;
	}
}
