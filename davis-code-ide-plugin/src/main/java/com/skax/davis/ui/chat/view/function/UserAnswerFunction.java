package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-631: BrowserFunction called from chatview.js when the user submits an
 * answer to a HIL (ask_user) question.
 *
 * JS call signature:  davisUserAnswer(questionId, answer, chatId, jsTurnReqId)
 *   jsTurnReqId: original chat_request reqId from inbound user_question message (for resume correlation)
 *
 * Forwards the answer to ChatWebSocketManager which sends
 * {kind:"chat", action:"user_answer", data:{questionId, answer}} to the Runtime.
 */
public class UserAnswerFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(UserAnswerFunction.class);
    private final ChatContentView chatView;

    public UserAnswerFunction(Browser browser, String name, ChatContentView chatView) {
        super(browser, name);
        this.chatView = chatView;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 2) {
            logger.warn("davisUserAnswer called with insufficient arguments");
            return null;
        }
        String questionId = arguments[0] != null ? arguments[0].toString() : null;
        // answer null = 명시적 취소 신호 — ""(빈 제출)와 구분해 그대로 전달한다
        String answer     = arguments[1] != null ? arguments[1].toString() : null;
        String chatId     = arguments.length > 2 && arguments[2] != null ? arguments[2].toString() : "";
        String jsTurnReqId = arguments.length > 3 && arguments[3] != null ? arguments[3].toString() : "";

        if (questionId == null || questionId.isEmpty()) {
            logger.warn("davisUserAnswer: questionId is null or empty");
            return null;
        }

        logger.debug("HIL answer received — questionId={} chatId={} jsTurnReqId={}", questionId, chatId, jsTurnReqId);
        chatView.getWebSocketManager().cancelUserQuestionTimeout(questionId);
        String turnReqId = !jsTurnReqId.isEmpty() ? jsTurnReqId : null;
        chatView.getWebSocketManager().sendUserAnswer(questionId, answer, chatId, turnReqId);
        return null;
    }
}
