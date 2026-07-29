package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction — 응답 중 큐잉된 메시지 칩의 ✕ 클릭 시 해당 항목을 큐에서 제거한다.
 *
 * <p>JS: {@code davisRemoveQueuedMessage(id)}. 큐 상태의 정본은
 * {@link ChatContentView}(Java)이며 제거 후 칩 UI 는 Java 가 재렌더한다.
 * 동작 스펙: vscode 레포 docs/convention-guides/chat-input-queueing/README.md.</p>
 */
public class RemoveQueuedMessageFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(RemoveQueuedMessageFunction.class);
	private final ChatContentView chatView;

	public RemoveQueuedMessageFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments == null || arguments.length < 1 || !(arguments[0] instanceof Number)) {
			logger.warn("davisRemoveQueuedMessage called without numeric id");
			return null;
		}
		final int id = ((Number) arguments[0]).intValue();
		Display.getDefault().asyncExec(() -> {
			try {
				chatView.removeQueuedMessageById(id);
			} catch (Exception e) {
				logger.error("Error removing queued message", e);
			}
		});
		return null;
	}
}
