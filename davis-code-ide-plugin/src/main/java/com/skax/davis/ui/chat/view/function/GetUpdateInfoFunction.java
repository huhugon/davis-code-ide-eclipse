package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.runtime.update.UpdateScheduler;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to get current update information.
 *
 * JavaScript에서 호출:
 * - davisGetUpdateInfo() : 마지막 체크된 업데이트 정보 JSON 반환
 */
public class GetUpdateInfoFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(GetUpdateInfoFunction.class);

    public GetUpdateInfoFunction(Browser browser, String name) {
        super(browser, name);
    }

    @Override
    public Object function(Object[] arguments) {
        logger.debug("GetUpdateInfoFunction called");

        String json = UpdateScheduler.getInstance().getUpdateInfoAsJson();
        logger.debug("Returning update info: " + json);

        return json;
    }
}
