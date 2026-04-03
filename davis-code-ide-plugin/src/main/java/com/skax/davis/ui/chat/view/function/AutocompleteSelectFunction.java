package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction called from JS when user selects an autocomplete item.
 * Bridges the HTML popup selection back to Java AutocompleteManager.
 */
public class AutocompleteSelectFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(AutocompleteSelectFunction.class);
	private final ChatContentView view;

	public AutocompleteSelectFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String itemJson = (String) arguments[0];
			logger.debug("Autocomplete selection: {}", itemJson);
			Display.getDefault().asyncExec(() -> {
				try {
					if (view.getAutocompleteManager() != null) {
						view.getAutocompleteManager().handleSelection(itemJson);
					}
				} catch (Exception e) {
					logger.error("Error handling autocomplete selection", e);
				}
			});
		}
		return null;
	}
}
