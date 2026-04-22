package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.skax.davis.ui.announcement.AnnouncementManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction called from JS when user dismisses an announcement.
 */
public class DismissAnnouncementFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(DismissAnnouncementFunction.class);

	public DismissAnnouncementFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String announcementId = (String) arguments[0];
			logger.debug("Dismissing announcement: {}", announcementId);
			AnnouncementManager.getInstance().dismiss(announcementId);
		}
		return null;
	}
}
