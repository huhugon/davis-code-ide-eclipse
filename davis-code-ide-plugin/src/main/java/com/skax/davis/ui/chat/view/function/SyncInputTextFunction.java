package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Text;

import com.skax.davis.ui.chat.autocomplete.AutocompleteManager;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction that syncs HTML textarea content to the SWT Text widget
 * and triggers autocomplete detection.
 */
public class SyncInputTextFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(SyncInputTextFunction.class);
	private final ChatContentView view;

	public SyncInputTextFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String text = (String) arguments[0];
			Display.getDefault().asyncExec(() -> {
				// Trigger autocomplete first (independent of SWT Text state)
				try {
					AutocompleteManager acm = view.getAutocompleteManager();
					if (acm != null) {
						acm.handleTextModifiedFromHtml(text);
					}
				} catch (Exception e) {
					logger.error("Error triggering autocomplete", e);
				}

				// Sync to hidden SWT Text for compatibility (may fail if disabled)
				try {
					Text inputArea = view.getInputArea();
					if (inputArea != null && !inputArea.isDisposed() && inputArea.isEnabled()) {
						inputArea.setText(text);
						inputArea.setSelection(text.length());
					}
				} catch (Exception e) {
					logger.error("Error syncing input text", e);
				}
			});
		}
		return null;
	}
}
