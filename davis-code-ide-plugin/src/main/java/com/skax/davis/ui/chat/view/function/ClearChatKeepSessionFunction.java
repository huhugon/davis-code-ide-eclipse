package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.facade.ChatViewFacade;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle clearing chat while keeping the current session.
 *
 * <p>This function has been refactored (v2.0.0) to use ChatViewFacade,
 * which encapsulates the logic for clearing chat UI while preserving the session.</p>
 *
 * @since 1.0.0
 * @see ChatViewFacade#clearChatKeepSession()
 */
public class ClearChatKeepSessionFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ClearChatKeepSessionFunction.class);
	private final ChatContentView chatView;

	public ClearChatKeepSessionFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length >= 1 && arguments[0] instanceof String) {
			String id = (String) arguments[0];
			
			Display.getDefault().asyncExec(() -> {
				try {
					// diff 세션 초기화: pending hunk 원본 복원 후 시각화 제거
					System.out.println("[임시..이관국] 초기화 함수 call : 채팅 이력에서 다른 채팅 선택 (ClearChatKeepSessionFunction)");
					if (chatView.getDiffController() != null) {
						chatView.getDiffController().discardPendingDiffs();
					}
					chatView.getChatViewFacade().clearChatKeepSession(id);
				} catch (Exception e) {
					logger.error("Error clearing chat with keep session", e);
				}
			});
		}
		return null;
	}
}
