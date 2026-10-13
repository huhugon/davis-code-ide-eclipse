package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction — 세션 루프 패널의 [중지] 클릭 시 loop_cancel 을 발신한다 (ADR-039).
 *
 * <p>JS: {@code davisLoopCancel(loopId)}. 루프 목록의 정본은
 * {@code LoopStatusBroker}(Java)이며, 취소 결과는 kind=loop 응답이 broker 를 갱신해
 * 패널이 재렌더된다. 생성은 이 경로가 아니다 — /loop 는 일반 chat 텍스트로 전송된다.</p>
 */
public class LoopCancelFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(LoopCancelFunction.class);
	private final ChatContentView chatView;

	public LoopCancelFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments == null || arguments.length < 1 || !(arguments[0] instanceof String)) {
			logger.warn("davisLoopCancel called without loopId");
			return null;
		}
		final String loopId = (String) arguments[0];
		logger.info("[loop] davisLoopCancel invoked: loopId={}", loopId);
		Display.getDefault().asyncExec(() -> {
			try {
				chatView.cancelLoopById(loopId);
			} catch (Exception e) {
				logger.error("Error cancelling loop", e);
			}
		});
		return null;
	}
}
