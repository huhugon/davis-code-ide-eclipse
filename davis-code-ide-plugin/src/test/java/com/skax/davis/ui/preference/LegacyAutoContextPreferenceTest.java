package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;

import org.eclipse.jface.preference.PreferenceStore;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 자동 컨텍스트 설정을 없앤 뒤에도, 옛 버전이 저장한 설정 키가 남아 있는 저장소를 오류 없이 읽고 무시한다.
 */
@DisplayName("남아 있는 옛 자동 컨텍스트 설정 키")
class LegacyAutoContextPreferenceTest {

	/** 옛 버전이 저장한 키. 상수는 지웠으므로 글자 그대로 쓴다. */
	private static final String LEGACY_KEY = "davis.auto.context.enabled";

	@Test
	@DisplayName("옛 키가 저장돼 있어도 기본값 등록과 나머지 설정 읽기가 그대로 동작한다")
	void staleKeyDoesNotAffectOtherPreferences() {
		for (boolean stored : new boolean[] { true, false }) {
			PreferenceStore store = new PreferenceStore();
			store.setValue(LEGACY_KEY, stored);
			store.setValue(DavisPreferenceConstants.DEBUG_LOG_ENABLED, true);

			assertDoesNotThrow(() -> DavisPreferenceInitializer.initializeDefaults(store));

			// 나머지 설정은 저장값·기본값 그대로
			assertTrue(store.getBoolean(DavisPreferenceConstants.DEBUG_LOG_ENABLED));
			assertTrue(store.getBoolean(DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK));
			assertTrue(store.getBoolean(DavisPreferenceConstants.ANNOUNCEMENT_PUSH_ENABLED));
			assertEquals("8000", store.getString(DavisPreferenceConstants.DAVIS_RUNTIME_PORT));
		}
	}

	@Test
	@DisplayName("기본값 등록이 옛 키를 다시 만들지 않는다")
	void defaultsDoNotRegisterLegacyKey() {
		PreferenceStore store = new PreferenceStore();

		DavisPreferenceInitializer.initializeDefaults(store);

		assertFalse(store.contains(LEGACY_KEY));
		assertFalse(store.getBoolean(LEGACY_KEY));
	}
}
