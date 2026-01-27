package com.skax.davis.ui.chat.view.function;

import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to open the update page or settings dialog.
 * This allows JavaScript to trigger the update/settings UI.
 */
public class OpenUpdatePageFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(OpenUpdatePageFunction.class);
	private static final String DAVIS_PREFERENCE_PAGE_ID = "com.skax.davis.ui.preference.DavisPreferencePage";

	public OpenUpdatePageFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		try {
			logger.info("Opening update/settings page from browser");

			Display.getDefault().asyncExec(new Runnable() {
				@Override
				public void run() {
					try {
						// Open DAVIS Code preferences page where update settings are shown
						PreferenceDialog dialog = new PreferenceDialog(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							PlatformUI.getWorkbench().getPreferenceManager());
						dialog.setSelectedNode(DAVIS_PREFERENCE_PAGE_ID);
						dialog.open();
					} catch (Exception e) {
						logger.error("Failed to open preferences dialog", e);
					}
				}
			});

			return true;
		} catch (Exception e) {
			logger.error("Error opening update page", e);
			return false;
		}
	}
}
