package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-631: BrowserFunction called from chatview.js when the user approves or
 * denies a tool execution request shown in the chat panel.
 *
 * JS call signature: davisToolApprovalResponse(requestId, approved, chatId, toolName, sessionAutoApprove, jsTurnReqId)
 *   approved:           "true" | "false" (string from JS)
 *   sessionAutoApprove: "true" | "false" — 체크박스 선택 시 true
 *   jsTurnReqId:        original chat_request reqId from inbound message (for resume correlation)
 *
 * Cancels the safety-net timeout and sends tool_approval_response to Runtime.
 */
public class ToolApprovalResponseFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(ToolApprovalResponseFunction.class);
    private final ChatContentView chatView;

    public ToolApprovalResponseFunction(Browser browser, String name, ChatContentView chatView) {
        super(browser, name);
        this.chatView = chatView;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 2) {
            logger.warn("davisToolApprovalResponse called with insufficient arguments");
            return null;
        }
        String requestId       = arguments[0] != null ? arguments[0].toString() : null;
        boolean approved       = Boolean.parseBoolean(arguments[1] != null ? arguments[1].toString() : "false");
        String chatId          = arguments.length > 2 && arguments[2] != null ? arguments[2].toString() : "";
        String toolName        = arguments.length > 3 && arguments[3] != null ? arguments[3].toString() : "";
        boolean sessionApprove = arguments.length > 4 && Boolean.parseBoolean(
                arguments[4] != null ? arguments[4].toString() : "false");
        String jsTurnReqId     = arguments.length > 5 && arguments[5] != null ? arguments[5].toString() : "";

        if (requestId == null || requestId.isEmpty()) {
            logger.warn("davisToolApprovalResponse: requestId is null or empty");
            return null;
        }

        logger.debug("tool_approval response — requestId={} approved={} sessionApprove={} chatId={} jsTurnReqId={}",
                requestId, approved, sessionApprove, chatId, jsTurnReqId);

        chatView.getWebSocketManager().cancelToolApprovalTimeout(requestId);

        if (approved && sessionApprove && !toolName.isEmpty()) {
            chatView.getWebSocketManager().registerSessionAutoApprove(toolName);
        }

        String comment = approved ? "사용자 승인" : "사용자 거부";
        String turnReqId = !jsTurnReqId.isEmpty() ? jsTurnReqId : null;
        // DC-966: 세션 자동 승인 선택 시 autoApprove=true → Runtime SessionToolAutoApproveStore에 등록
        boolean autoApprove = approved && sessionApprove;
        chatView.getWebSocketManager().sendToolApprovalResponse(requestId, approved, comment, chatId, turnReqId, autoApprove);
        return null;
    }
}
