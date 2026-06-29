package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-776: BrowserFunction called from chatview.js when the user approves or
 * rejects a plan card shown in the chat panel.
 *
 * JS call signature: dPlanApprovalResponse(planId, approved, comment, chatId, jsTurnReqId)
 *   approved:    "true" | "false" (string from JS)
 *   comment:     optional user comment
 *   jsTurnReqId: original chat_request reqId (for resume correlation)
 *
 * Cancels the safety-net timeout and sends plan_approval_response to Runtime.
 */
public class PlanApprovalResponseFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(PlanApprovalResponseFunction.class);
    private final ChatContentView chatView;

    public PlanApprovalResponseFunction(Browser browser, String name, ChatContentView chatView) {
        super(browser, name);
        this.chatView = chatView;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 2) {
            logger.warn("dPlanApprovalResponse called with insufficient arguments");
            return null;
        }
        String planId      = arguments[0] != null ? arguments[0].toString() : null;
        boolean approved   = Boolean.parseBoolean(arguments[1] != null ? arguments[1].toString() : "false");
        String comment     = arguments.length > 2 && arguments[2] != null ? arguments[2].toString() : "";
        String chatId      = arguments.length > 3 && arguments[3] != null ? arguments[3].toString() : "";
        String jsTurnReqId = arguments.length > 4 && arguments[4] != null ? arguments[4].toString() : "";

        if (planId == null || planId.isEmpty()) {
            logger.warn("dPlanApprovalResponse: planId is null or empty");
            return null;
        }

        logger.debug("plan_approval response — planId={} approved={} chatId={}", planId, approved, chatId);

        chatView.getWebSocketManager().cancelPlanApprovalTimeout(planId);

        String resolvedComment = (comment != null && !comment.isEmpty()) ? comment
                : (approved ? "사용자 승인" : "사용자 거부");
        String turnReqId = (!jsTurnReqId.isEmpty()) ? jsTurnReqId : null;
        chatView.getWebSocketManager().sendPlanApprovalResponse(planId, approved, resolvedComment, chatId, turnReqId);
        return null;
    }
}
