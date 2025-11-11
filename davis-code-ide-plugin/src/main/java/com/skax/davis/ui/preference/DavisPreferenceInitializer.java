package com.skax.davis.ui.preference;

import org.eclipse.core.runtime.preferences.AbstractPreferenceInitializer;
import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;

/**
 * Class used to initialize default preference values.
 */
public class DavisPreferenceInitializer extends AbstractPreferenceInitializer {

	@Override
	public void initializeDefaultPreferences() {
		IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
		store.setDefault(DavisPreferenceConstants.DAVIS_RUNTIME_URI, "localhost:8000");
		store.setDefault(DavisPreferenceConstants.DAVIS_LICENSE_KEY, "");
		store.setDefault(DavisPreferenceConstants.DAVIS_API_KEY, "");
		store.setDefault(DavisPreferenceConstants.DEBUG_LOG_ENABLED, false);
		store.setDefault(DavisPreferenceConstants.RUNTIME_IF_LOG_ENABLED, false);
		store.setDefault(DavisPreferenceConstants.RUNTIME_IF_LOG_SYSOUT_ENABLED, false);
		store.setDefault(DavisPreferenceConstants.TMP_USE_SERVER_SESSION, false);
		store.setDefault(DavisPreferenceConstants.TMP_USE_API_KEY, false);
		store.setDefault(DavisPreferenceConstants.DAVIS_DARK_THEME, true);
	}
}