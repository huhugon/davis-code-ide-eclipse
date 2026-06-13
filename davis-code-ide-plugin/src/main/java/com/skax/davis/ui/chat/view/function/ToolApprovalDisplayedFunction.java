package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-723: BrowserFunction called from chatview.js when the tool approval modal
 * is actually rendered (after FIFO queue drain). Schedules the Java 31-second
 * safety-net timeout at display time, not at WebSocket arrival.
 *
 * JS call signature: davisToolApprovalDisplayed(requestId, chatId, turnReqId)
 */
public class ToolApprovalDisplayedFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(ToolApprovalDisplayedFunction.class);
    private final ChatContentView chatView;

    public ToolApprovalDisplayedFunction(Browser browser, String name, ChatContentView chatView) {
        super(browser, name);
        this.chatView = chatView;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 1) {
            logger.warn("davisToolApprovalDisplayed called with insufficient arguments");
            return null;
        }
        String requestId = arguments[0] != null ? arguments[0].toString() : null;
        String chatId    = arguments.length > 1 && arguments[1] != null ? arguments[1].toString() : "";
        String turnReqId = arguments.length > 2 && arguments[2] != null ? arguments[2].toString() : "";

        if (requestId == null || requestId.isEmpty()) {
            logger.warn("davisToolApprovalDisplayed: requestId is null or empty");
            return null;
        }

        logger.debug("tool_approval displayed — scheduling safety-net id={}", requestId);
        chatView.getWebSocketManager().scheduleToolApprovalSafetyTimeout(requestId, chatId, turnReqId);
        return null;
    }
}
