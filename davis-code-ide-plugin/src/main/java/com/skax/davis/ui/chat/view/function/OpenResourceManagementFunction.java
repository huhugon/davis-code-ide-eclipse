package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle opening the resource management popup.
 * This function displays the web-based resource management interface.
 */
public class OpenResourceManagementFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(OpenResourceManagementFunction.class);
	private final ChatContentView chatView;

	public OpenResourceManagementFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// 웹 기반 리소스 관리 팝업을 브라우저에서 직접 열기
				chatView.executeJavaScript("showResourcePopup();");
			} catch (Exception e) {
				logger.error("Error opening resource management popup", e);
			}
		});
		return null;
	}
}
