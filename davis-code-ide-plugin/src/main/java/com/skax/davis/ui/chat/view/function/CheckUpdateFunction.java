package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.runtime.update.UpdateScheduler;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to check for Runtime updates.
 *
 * JavaScript에서 호출:
 * - davisCheckUpdate() : 즉시 업데이트 체크 요청
 * - davisGetUpdateInfo() : 마지막 체크된 업데이트 정보 반환
 */
public class CheckUpdateFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(CheckUpdateFunction.class);

    private final Browser browser;

    public CheckUpdateFunction(Browser browser, String name) {
        super(browser, name);
        this.browser = browser;
    }

    @Override
    public Object function(Object[] arguments) {
        logger.debug("CheckUpdateFunction called");

        // 즉시 업데이트 체크 요청
        UpdateScheduler.getInstance().checkNow();

        return null;
    }
}
