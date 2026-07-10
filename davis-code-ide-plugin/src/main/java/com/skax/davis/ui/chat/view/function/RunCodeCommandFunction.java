package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.fasterxml.jackson.databind.JsonNode;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class RunCodeCommandFunction extends BrowserFunction {
    private static final Logger logger = LoggerFactory.getLogger(RunCodeCommandFunction.class);
    private final ChatContentView view;

    public RunCodeCommandFunction(Browser browser, String name, ChatContentView view) {
        super(browser, name);
        this.view = view;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments.length < 1 || !(arguments[0] instanceof String)) {
            return null;
        }
        String payload = (String) arguments[0];
        Thread worker = new Thread(() -> {
            try {
                JsonNode node = MessageFactory.getObjectMapper().readTree(payload);
                String command = text(node, "command");
                String mode = text(node, "mode");
                String messageId = text(node, "messageId");
                view.handleCodeCommandAction(command, mode, messageId);
            } catch (Exception e) {
                logger.error("Failed to handle code command action", e);
                view.showCommandError(e.getMessage());
            }
        }, "davis-run-code-command");
        worker.setDaemon(true);
        worker.start();
        return null;
    }

    private static String text(JsonNode node, String field) {
        JsonNode value = node != null ? node.get(field) : null;
        return value != null && !value.isNull() ? value.asText() : "";
    }
}
