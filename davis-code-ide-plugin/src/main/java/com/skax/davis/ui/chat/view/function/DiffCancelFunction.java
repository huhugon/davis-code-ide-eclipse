package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * BrowserFunction that handles cancelling a diff review session.
 * Called from JS as davisDiffCancel(changeSetId).
 */
public class DiffCancelFunction extends BrowserFunction {

	private final ChatContentView view;

	public DiffCancelFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments == null || arguments.length < 1) return null;
		String changeSetId = String.valueOf(arguments[0]);
		view.onDiffCancel(changeSetId);
		return null;
	}
}
