package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RecordPortBindingTest {

	@Test
	void ownerDetermined_pidMatch_true() {
		assertTrue(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", true, "1234", false, null, null, null));
	}

	@Test
	void ownerDetermined_pidMismatch_false() {
		assertFalse(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", true, "9999", false, null, null, null));
	}

	@Test
	void ownerDetermined_ownerPidNull_false() {
		assertFalse(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", true, null, false, null, null, null));
	}

	@Test
	void ownerDetermined_ownerPidPadded_true() {
		assertTrue(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", true, "  1234  ", false, null, null, null));
	}

	@Test
	void ownerDetermined_healthIrregardless_true() {
		// health 가 다른 pid 를 싣고 있어도 점유자 일치면 true
		assertTrue(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", true, "1234", true, 9999L, "9.9.9", "other"));
	}

	@Test
	void ownerUndetermined_healthNoAnswer_false() {
		assertFalse(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", false, null, false, null, null, null));
	}

	@Test
	void ownerUndetermined_healthPidMatch_true() {
		assertTrue(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", false, null, true, 1234L, "1.0.0", "dev"));
	}

	@Test
	void ownerUndetermined_healthPidMismatch_false() {
		// 버전·프로파일이 같아도 pid 불일치면 false
		assertFalse(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", false, null, true, 9999L, "1.0.0", "dev"));
	}

	@Test
	void ownerUndetermined_healthPidNull_versionSame_true() {
		assertTrue(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", false, null, true, null, "1.0.0", "dev"));
	}

	@Test
	void ownerUndetermined_healthPidNull_versionDifferent_false() {
		assertFalse(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", false, null, true, null, "2.0.0", "dev"));
	}

	@Test
	void ownerUndetermined_healthPidNull_healthVersionNull_false() {
		assertFalse(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", false, null, true, null, null, "dev"));
	}

	@Test
	void ownerUndetermined_healthPidNull_recordVersionNull_false() {
		assertFalse(RecordPortBinding.matches(
				1234L, null, "dev", false, null, true, null, "1.0.0", "dev"));
	}

	@Test
	void ownerUndetermined_versionSame_profilesBothPresentAndDifferent_false() {
		assertFalse(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", false, null, true, null, "1.0.0", "prod"));
	}

	@Test
	void ownerUndetermined_versionSame_profileOneSideNull_true() {
		assertTrue(RecordPortBinding.matches(
				1234L, "1.0.0", null, false, null, true, null, "1.0.0", "prod"));
		assertTrue(RecordPortBinding.matches(
				1234L, "1.0.0", "dev", false, null, true, null, "1.0.0", null));
	}
}
