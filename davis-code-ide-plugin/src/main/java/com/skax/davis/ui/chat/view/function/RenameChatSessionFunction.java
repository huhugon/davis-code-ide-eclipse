package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.facade.ChatViewFacade;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-1043 — BrowserFunction: 채팅 세션 제목 우클릭 이름변경.
 *
 * <p>웹뷰의 제목(#subtitle) 우클릭 → "타이틀 변경" → 입력 팝업에서 저장 시 {@code davisRenameChatSession(title)}
 * 으로 호출된다. 활성 세션의 chat_id 는 Java(매니저) 측에서 해석하므로 새 제목만 전달받는다.</p>
 *
 * @since 1.0.0
 * @see ChatViewFacade#renameChatSession(String)
 */
public class RenameChatSessionFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(RenameChatSessionFunction.class);
	private final ChatContentView chatView;

	public RenameChatSessionFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length >= 1 && arguments[0] instanceof String) {
			String title = ((String) arguments[0]).trim();
			if (title.isEmpty()) {
				return null;
			}
			Display.getDefault().asyncExec(() -> {
				try {
					chatView.getChatViewFacade().renameChatSession(title);
				} catch (Exception e) {
					logger.error("Error renaming chat session", e);
				}
			});
		}
		return null;
	}
}
