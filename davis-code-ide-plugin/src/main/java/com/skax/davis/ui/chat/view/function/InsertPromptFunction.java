package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Text;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction that inserts a prompt text into the SWT input area.
 * Used by welcome screen cards to pre-fill the chat input.
 */
public class InsertPromptFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(InsertPromptFunction.class);
	private final ChatContentView view;

	public InsertPromptFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String prompt = (String) arguments[0];
			logger.debug("Inserting welcome prompt: {}", prompt);
			Display.getDefault().asyncExec(() -> {
				try {
					Text inputArea = view.getInputArea();
					if (inputArea != null && !inputArea.isDisposed()) {
						inputArea.setText(prompt);
						inputArea.setFocus();
						inputArea.setSelection(prompt.length());
					}
				} catch (Exception e) {
					logger.error("Error inserting prompt", e);
				}
			});
		}
		return null;
	}
}
