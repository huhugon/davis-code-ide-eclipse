package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction called from HTML textarea when user presses Enter to send.
 * Accepts message text and optional mode (quick/edit/agent).
 */
public class HtmlSendMessageFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(HtmlSendMessageFunction.class);
	private final ChatContentView view;

	public HtmlSendMessageFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String message = ((String) arguments[0]).trim();
			String mode = (arguments.length > 1 && arguments[1] instanceof String)
				? (String) arguments[1] : "quick";
			// DC-1322: 채팅 요청별 모델 오버라이드. 미선택(null/빈 문자열)이면 기본값 유지.
			String model = (arguments.length > 2 && arguments[2] instanceof String)
				? (String) arguments[2] : null;
			// DC-2388: 대기열 자동 전송이면 그 항목 id(JS 숫자 → Double). 없으면 일반 전송.
			int queuedId = (arguments.length > 3 && arguments[3] instanceof Number)
				? ((Number) arguments[3]).intValue() : ChatContentView.NO_QUEUED_ID;

			if (!message.isEmpty()) {
				logger.debug("HTML send [{}]: {}", mode, message.substring(0, Math.min(50, message.length())));
				Display.getDefault().asyncExec(() -> {
					try {
						// Store mode for WebSocket message construction
						view.setCurrentMode(mode);
						view.setSelectedModel(model);
						view.handleSendMessage(message, queuedId);
					} catch (Exception e) {
						logger.error("Error sending message from HTML input", e);
					}
				});
			}
		}
		return null;
	}
}
