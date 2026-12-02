package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-631/DC-660: BrowserFunction called from chatview.js when the user approves or
 * denies a tool execution request shown in the chat panel.
 *
 * JS call signature: davisToolApprovalResponse(requestId, approved, chatId, toolName, followUpChoice, jsTurnReqId)
 *   approved:       "true" | "false" (string from JS)
 *   followUpChoice: "none" | "session" | "allCommands" | "local" — 라디오 그룹 선택값
 *                    (none=이번만, session=이 세션 동안, allCommands=이 대화의 모든 명령(run_command 전용),
 *                     local=이 PC에서 항상)
 *   jsTurnReqId:    original chat_request reqId from inbound message (for resume correlation)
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
        String requestId      = arguments[0] != null ? arguments[0].toString() : null;
        boolean approved      = Boolean.parseBoolean(arguments[1] != null ? arguments[1].toString() : "false");
        String chatId         = arguments.length > 2 && arguments[2] != null ? arguments[2].toString() : "";
        String toolName       = arguments.length > 3 && arguments[3] != null ? arguments[3].toString() : "";
        String followUpChoice = arguments.length > 4 && arguments[4] != null ? arguments[4].toString() : "none";
        String jsTurnReqId    = arguments.length > 5 && arguments[5] != null ? arguments[5].toString() : "";

        if (requestId == null || requestId.isEmpty()) {
            logger.warn("davisToolApprovalResponse: requestId is null or empty");
            return null;
        }

        logger.debug("tool_approval response — requestId={} approved={} toolName={} followUpChoice={} chatId={} jsTurnReqId={}",
                requestId, approved, toolName, followUpChoice, chatId, jsTurnReqId);

        chatView.getWebSocketManager().cancelToolApprovalTimeout(requestId);

        // DC-660/DC-921: "이 세션 동안"/"이 PC에서 항상" 모두 Runtime의 followUp('session_allow'/
        // 'local_allow')으로 처리한다(각각 chat_id/project_id 한정). 과거 DC-966의 클라이언트 측
        // 세션 캐시(registerSessionAutoApprove)는 cross-chat 누수 위험이 있어 제거됨 — Runtime이
        // chat_id 단위로 직접 억제한다.
        // DC-2013: "allCommands"(이 대화의 모든 명령 허용)는 'session_allow_all_commands' 로 보낸다.
        String runtimeFollowUp = ToolApprovalFollowUp.toRuntimeFollowUp(approved, followUpChoice);

        boolean externalWrite = arguments.length > 6 && "1".equals(String.valueOf(arguments[6]));
        if (externalWrite) runtimeFollowUp = null;
        // 쓰기 승인 범위는 followUp 과 다른 축이다 — 'folder' 면 그 요청이 들고 있던 폴더를 이 대화
        // 동안 허용한다. 웹뷰는 Runtime 이 선택지를 낸 요청에서 고른 때만 값을 싣는다.
        String writeScope = arguments.length > 7 && arguments[7] != null ? arguments[7].toString() : "";
        String runtimeWriteScope = (externalWrite && "folder".equals(writeScope)) ? "folder" : null;
        String comment = approved ? "사용자 승인" : "사용자 거부";
        String turnReqId = !jsTurnReqId.isEmpty() ? jsTurnReqId : null;
        chatView.getWebSocketManager().sendToolApprovalResponse(requestId, approved, comment, chatId, turnReqId, runtimeFollowUp, externalWrite ? 1 : null, runtimeWriteScope);
        return null;
    }
}
