package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.dnd.Clipboard;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction that copies code blocks to the system clipboard.
 */
public class CopyCodeFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(CopyCodeFunction.class);

	public CopyCodeFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String codeBlock = (String) arguments[0];
			logger.debug("codeBlock: {}", codeBlock);
			// Copy to clipboard
			Display.getDefault().asyncExec(() -> {
				try {
					Clipboard clipboard = new Clipboard(Display.getDefault());
					TextTransfer textTransfer = TextTransfer.getInstance();
					clipboard.setContents(new Object[] { codeBlock }, new Transfer[] { textTransfer });
					clipboard.dispose();
					logger.debug("Code copied to clipboard");
				} catch (Exception e) {
					logger.error("Error copying code to clipboard", e);
				}
			});
		}
		return null;
	}
}
