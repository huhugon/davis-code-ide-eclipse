package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle image attachment via file dialog.
 * Called from JavaScript when the user clicks the image attach button.
 */
public class AttachImageFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(AttachImageFunction.class);
	private final ChatContentView chatView;

	public AttachImageFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				chatView.openImageFileDialog();
			} catch (Exception e) {
				logger.error("Error opening image file dialog", e);
			}
		});
		return null;
	}
}
