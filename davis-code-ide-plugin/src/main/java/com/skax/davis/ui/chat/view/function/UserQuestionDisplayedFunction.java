package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-723: BrowserFunction called from chatview.js when the user_question widget
 * is actually rendered (after FIFO queue drain). Schedules the Java 31-second
 * safety-net timeout at display time, not at message arrival.
 *
 * JS call signature: davisUserQuestionDisplayed(questionId, chatId, turnReqId)
 */
public class UserQuestionDisplayedFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(UserQuestionDisplayedFunction.class);
    private final ChatContentView chatView;

    public UserQuestionDisplayedFunction(Browser browser, String name, ChatContentView chatView) {
        super(browser, name);
        this.chatView = chatView;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments == null || arguments.length < 1) {
            logger.warn("davisUserQuestionDisplayed called with insufficient arguments");
            return null;
        }
        String questionId = arguments[0] != null ? arguments[0].toString() : null;
        String chatId     = arguments.length > 1 && arguments[1] != null ? arguments[1].toString() : "";
        String turnReqId  = arguments.length > 2 && arguments[2] != null ? arguments[2].toString() : "";

        if (questionId == null || questionId.isEmpty()) {
            logger.warn("davisUserQuestionDisplayed: questionId is null or empty");
            return null;
        }

        logger.debug("user_question displayed — scheduling safety-net id={}", questionId);
        chatView.getWebSocketManager().scheduleUserQuestionSafetyTimeout(questionId, chatId, turnReqId);
        return null;
    }
}
