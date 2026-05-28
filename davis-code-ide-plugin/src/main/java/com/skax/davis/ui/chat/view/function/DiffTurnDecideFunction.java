package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * Diff Engine V2 (DC-603): JS의 turn-level Accept/Reject 버튼 콜백.
 *
 * <p>JS 호출: {@code davisDiffTurnDecide(turnId, action)}</p>
 * <p>action: {@code "accept"} | {@code "reject"} | {@code "accept_current"} | {@code "mark_resolved"}</p>
 */
public class DiffTurnDecideFunction extends BrowserFunction {

    private final ChatContentView view;

    public DiffTurnDecideFunction(Browser browser, String name, ChatContentView view) {
        super(browser, name);
        this.view = view;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 2) return null;
        String turnId = String.valueOf(arguments[0]);
        String action = String.valueOf(arguments[1]);
        view.onDiffTurnDecide(turnId, action);
        return null;
    }
}
