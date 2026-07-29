package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.facade.ChatViewFacade;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle clearing chat and starting a new conversation.
 *
 * <p>This function has been refactored (v2.0.0) to use ChatViewFacade,
 * which encapsulates the complex orchestration logic for clearing chat
 * and reconnecting with a fresh session.</p>
 *
 * <p>Before refactoring, this class contained 25+ lines of orchestration logic.
 * After refactoring, it delegates to a single facade method, making it a thin adapter.</p>
 *
 * @since 1.0.0
 * @see ChatViewFacade#clearChatAndReconnect()
 */
public class ClearChatFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ClearChatFunction.class);
	private final ChatContentView chatView;

	public ClearChatFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// 새 채팅 전환 — 큐잉된 메시지를 먼저 폐기 (재연결 복원 경로에서 새지 않게)
				chatView.clearQueuedMessages();
				// diff 세션 초기화: pending hunk 원본 복원 후 시각화 제거
				if (chatView.getDiffController() != null) {
					chatView.getDiffController().discardPendingDiffs();
				}
				chatView.getChatViewFacade().clearChatAndReconnect();
			} catch (Exception e) {
				logger.error("Error clearing chat", e);
			}
		});
		return null;
	}
}
