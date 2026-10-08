package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.eclipse.jface.preference.PreferenceStore;
import org.junit.jupiter.api.Test;

/**
 * 시작 시 런타임 버전 안내(웹뷰 배너)는 기본 설정에서 켜져 있어야 한다.
 * 이 설정을 켰을 때 시작 시 동작은 비모달 배너 하나뿐이다.
 */
class RuntimeAutoUpdateCheckDefaultTest {

	private static PreferenceStore storeWithDefaults() {
		PreferenceStore store = new PreferenceStore();
		DavisPreferenceInitializer.initializeDefaults(store);
		return store;
	}

	@Test
	void autoUpdateCheck_isOnByDefault() {
		PreferenceStore store = storeWithDefaults();

		assertTrue(store.getDefaultBoolean(DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK));
		assertTrue(store.getBoolean(DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK));
	}

	@Test
	void storedOffValue_isKeptOverNewDefault() {
		PreferenceStore store = storeWithDefaults();

		store.setValue(DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK, false);

		assertFalse(store.getBoolean(DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK));
	}
}
