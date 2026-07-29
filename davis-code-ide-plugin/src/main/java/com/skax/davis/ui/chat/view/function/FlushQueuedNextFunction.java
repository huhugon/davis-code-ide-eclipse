package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction — 큐 flush 디스패치가 로컬에서 소비된 경우(전송 없음) 다음 항목 진행 요청.
 *
 * <p>JS {@code davisDispatchQueuedWire} 가 flush 시점 슬래시 인터셉트(/rename·/model 등)로
 * wire 를 로컬 소비하면 Runtime 전송이 없어 다음 turn 완료 신호가 오지 않는다 — 이때
 * {@code davisFlushQueuedNext()} 로 남은 큐를 이어서 flush 한다. 처리 중이거나 큐가 비면
 * {@link ChatContentView#maybeFlushQueuedMessage()} 내부 가드로 no-op.
 * 동작 스펙: vscode 레포 docs/convention-guides/chat-input-queueing/README.md §4.</p>
 */
public class FlushQueuedNextFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(FlushQueuedNextFunction.class);
	private final ChatContentView chatView;

	public FlushQueuedNextFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				chatView.maybeFlushQueuedMessage();
			} catch (Exception e) {
				logger.error("Error flushing next queued message", e);
			}
		});
		return null;
	}
}
