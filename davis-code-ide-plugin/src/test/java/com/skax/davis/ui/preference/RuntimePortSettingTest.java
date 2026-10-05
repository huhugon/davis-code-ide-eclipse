package com.skax.davis.ui.preference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RuntimePortSettingTest {

	private static RuntimePortSetting resolve(String sysProp, String env, String storedMode, String storedPort) {
		return RuntimePortSetting.resolve(sysProp, env, storedMode, storedPort);
	}

	@Test
	void nothingStored_autoWithDefaultPort() {
		RuntimePortSetting s = resolve(null, null, null, null);
		assertFalse(s.isFixed());
		assertEquals(8000, s.getPort());
	}

	@Test
	void explicitFixedMode_withDefaultPortDroppedByStore_staysFixed8000() {
		// 기본값과 같은 8000 은 저장소에 키가 남지 않는다 — 모드가 fixed 면 8000 고정이다
		RuntimePortSetting s = resolve(null, null, "fixed", null);
		assertTrue(s.isFixed());
		assertEquals(8000, s.getPort());
	}

	@Test
	void explicitFixedMode_usesStoredPort() {
		RuntimePortSetting s = resolve(null, null, "fixed", "8012");
		assertTrue(s.isFixed());
		assertEquals(8012, s.getPort());
	}

	@Test
	void explicitAutoMode_ignoresStoredPort_prefers8000() {
		RuntimePortSetting s = resolve(null, null, "auto", "8012");
		assertFalse(s.isFixed());
		assertEquals(8000, s.getPort());
	}

	@Test
	void noMode_storedPortKeyPresent_migratesToFixed() {
		// 모드 필드가 없는 기존 설정: 저장된 포트 키는 사용자가 넣은 값으로 보고 고정한다
		RuntimePortSetting s = resolve(null, null, null, "8005");
		assertTrue(s.isFixed());
		assertEquals(8005, s.getPort());
	}

	@Test
	void unknownMode_treatedAsMissing() {
		assertTrue(resolve(null, null, "weird", "8005").isFixed());
		assertFalse(resolve(null, null, "", null).isFixed());
	}

	@Test
	void systemProperty_isFixed_andBeatsStoredAuto() {
		RuntimePortSetting s = resolve("8030", "8040", "auto", null);
		assertTrue(s.isFixed());
		assertEquals(8030, s.getPort());
	}

	@Test
	void environmentVariable_isFixed() {
		RuntimePortSetting s = resolve(null, " 8040 ", "auto", null);
		assertTrue(s.isFixed());
		assertEquals(8040, s.getPort());
	}

	@Test
	void invalidValue_fallsBackToAuto8000() {
		RuntimePortSetting s = resolve("abc", null, null, null);
		assertFalse(s.isFixed());
		assertEquals(8000, s.getPort());
		assertFalse(resolve(null, null, "fixed", "70000").isFixed());
	}
}
