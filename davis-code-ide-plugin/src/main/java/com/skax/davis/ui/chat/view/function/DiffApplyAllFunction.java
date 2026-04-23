package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * BrowserFunction that handles applying all diff hunks at once.
 * Called from JS as davisDiffApplyAll(changeSetId).
 */
public class DiffApplyAllFunction extends BrowserFunction {

	private final ChatContentView view;

	public DiffApplyAllFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments == null || arguments.length < 1) return null;
		String changeSetId = String.valueOf(arguments[0]);
		view.onDiffApplyAll(changeSetId);
		return null;
	}
}
