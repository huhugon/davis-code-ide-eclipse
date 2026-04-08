package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * BrowserFunction that handles accepting a single diff hunk.
 * Called from JS as davisDiffAcceptHunk(changeSetId, fileId, hunkId).
 */
public class DiffAcceptHunkFunction extends BrowserFunction {

	private final ChatContentView view;

	public DiffAcceptHunkFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments == null || arguments.length < 3) return null;
		String changeSetId = String.valueOf(arguments[0]);
		String fileId = String.valueOf(arguments[1]);
		String hunkId = String.valueOf(arguments[2]);
		view.onDiffHunkDecide(changeSetId, fileId, hunkId, "accept");
		return null;
	}
}
