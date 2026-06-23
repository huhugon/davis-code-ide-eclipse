package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-776: BrowserFunction called from chatview.js when the plan approval modal
 * is actually rendered. Schedules the Java 31-second safety-net timeout at
 * display time, not at WebSocket arrival (DC-723 FIFO parity).
 *
 * JS call signature: dPlanApprovalDisplayed(planId, chatId, turnReqId)
 */
public class PlanApprovalDisplayedFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(PlanApprovalDisplayedFunction.class);
    private final ChatContentView chatView;

    public PlanApprovalDisplayedFunction(Browser browser, String name, ChatContentView chatView) {
        super(browser, name);
        this.chatView = chatView;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 1) {
            logger.warn("dPlanApprovalDisplayed called with insufficient arguments");
            return null;
        }
        String planId    = arguments[0] != null ? arguments[0].toString() : null;
        String chatId    = arguments.length > 1 && arguments[1] != null ? arguments[1].toString() : "";
        String turnReqId = arguments.length > 2 && arguments[2] != null ? arguments[2].toString() : "";

        if (planId == null || planId.isEmpty()) {
            logger.warn("dPlanApprovalDisplayed: planId is null or empty");
            return null;
        }

        logger.debug("plan_approval displayed — scheduling safety-net id={}", planId);
        chatView.getWebSocketManager().schedulePlanSafetyTimeout(planId, chatId, turnReqId);
        return null;
    }
}
