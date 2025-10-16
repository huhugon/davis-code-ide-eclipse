package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.dialogs.PreferencesUtil;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle opening the DAVIS settings/preferences dialog.
 * This function opens the DAVIS preference page when triggered from the browser UI.
 */
public class OpenSettingsFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(OpenSettingsFunction.class);

	public OpenSettingsFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// Open DAVIS preference page
				PreferencesUtil.createPreferenceDialogOn(
					PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
					"com.skax.davis.ui.preference.DavisPreferencePage",
					null,
					null
				).open();
				logger.debug("Settings dialog opened");
			} catch (Exception e) {
				logger.error("Error opening settings dialog", e);
			}
		});
		return null;
	}
}
