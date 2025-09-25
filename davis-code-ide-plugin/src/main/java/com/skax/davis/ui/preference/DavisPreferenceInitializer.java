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
		store.setDefault(DavisPreferenceConstants.DAVIS_SERVER_URL, "https://api.example.com/v1");
		store.setDefault(DavisPreferenceConstants.DAVIS_API_KEY, "**********");
	}
}