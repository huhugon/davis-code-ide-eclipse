package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle edit mode changes from JavaScript.
 * Maps to Claude Code's "Ask before edits" / "Edit automatically" / "Plan mode" feature.
 *
 * Modes:
 * - "ask": Show diff for user approval before applying (default)
 * - "auto": Automatically apply code edits
 * - "plan": Explore and plan only, no edits
 */
public class SetEditModeFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(SetEditModeFunction.class);
	private final ChatContentView chatView;

	public SetEditModeFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length < 1) return null;

		String mode = String.valueOf(arguments[0]);
		logger.info("Edit mode changed to: {}", mode);

		chatView.setEditMode(mode);
		return null;
	}
}
