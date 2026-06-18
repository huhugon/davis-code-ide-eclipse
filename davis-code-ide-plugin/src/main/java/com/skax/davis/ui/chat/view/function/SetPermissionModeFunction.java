package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle DC-654 permission mode changes from JavaScript.
 * Sends workspace/set_permission_mode to the runtime immediately on mode change.
 *
 * Modes: "default", "plan", "acceptEdits"
 */
public class SetPermissionModeFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(SetPermissionModeFunction.class);
    private final ChatContentView chatView;

    public SetPermissionModeFunction(Browser browser, String name, ChatContentView chatView) {
        super(browser, name);
        this.chatView = chatView;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments.length < 1) return null;

        String mode = String.valueOf(arguments[0]);
        logger.info("Permission mode change requested: {}", mode);

        chatView.sendPermissionModeToRuntime(mode);
        return null;
    }
}
