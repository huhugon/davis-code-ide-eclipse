package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.skax.davis.ui.chat.view.ChatContentView;

/**
 * 채팅 대화 Markdown 내보내기 브리지.
 *
 * <p>webview 헤더의 내보내기 드롭다운에서 고른 방식을 받아 Java 측 export 흐름을 시작한다.
 * 인자: {@code "save"}(파일 저장) 또는 {@code "clipboard"}(클립보드 복사).
 * Markdown 생성은 Runtime(chat_history_export → .md 경로 회신)이 담당하고,
 * 플러그인은 그 파일을 읽어 저장/복사만 한다 (3-IDE 동일 동작).</p>
 */
public class ExportChatSessionFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ExportChatSessionFunction.class);
	private final ChatContentView chatView;

	public ExportChatSessionFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length >= 1 && arguments[0] instanceof String) {
			String mode = ((String) arguments[0]).trim();
			if (!"save".equals(mode) && !"clipboard".equals(mode)) {
				return null;
			}
			// 두 번째 인자: 세션 제목 (저장 기본 파일명 힌트 — 다른 IDE 와 동일하게 {제목}.md)
			String title = arguments.length >= 2 && arguments[1] instanceof String
				? ((String) arguments[1]).trim() : "";
			Display.getDefault().asyncExec(() -> {
				try {
					chatView.exportChatSession(mode, title);
				} catch (Exception e) {
					logger.error("Error exporting chat session", e);
				}
			});
		}
		return null;
	}
}
