package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * ADR-0002: JS callback for checkpoint rollback icons.
 *
 * <p>JS 호출: {@code davisDiffRewindToTurn(turnId)}</p>
 */
public class DiffRewindToTurnFunction extends BrowserFunction {

    private final ChatContentView view;

    public DiffRewindToTurnFunction(Browser browser, String name, ChatContentView view) {
        super(browser, name);
        this.view = view;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 1) return null;
        String turnId = String.valueOf(arguments[0]);
        view.onDiffRewindToTurn(turnId);
        return null;
    }
}
