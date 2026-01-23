package com.skax.davis.ui.chat.view.function;

import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to handle opening the DAVIS settings/preferences dialog.
 * This function opens the DAVIS preference page when triggered from the browser UI.
 */
public class OpenSettingsFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(OpenSettingsFunction.class);
	private static final String DAVIS_PREFERENCE_PAGE_ID = "com.skax.davis.ui.preference.DavisPreferencePage";

	public OpenSettingsFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// Open DAVIS preference page
				PreferenceDialog dialog = new PreferenceDialog(
					PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
					PlatformUI.getWorkbench().getPreferenceManager());
				dialog.setSelectedNode(DAVIS_PREFERENCE_PAGE_ID);
				dialog.open();
				logger.debug("Settings dialog opened");
			} catch (Exception e) {
				logger.error("Error opening settings dialog", e);
			}
		});
		return null;
	}
}
