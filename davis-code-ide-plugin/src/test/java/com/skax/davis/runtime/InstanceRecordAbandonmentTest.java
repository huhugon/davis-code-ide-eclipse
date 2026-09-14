package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class InstanceRecordAbandonmentTest {

	private static final long NOW = 1_000_000_000_000L;
	private static final long THIRTY_MIN = 30L * 60L * 1000L;

	// --- port != FREE → false ---

	@Test
	void inUse_neverAbandoned() {
		assertFalse(InstanceRecordAbandonment.isAbandoned(
				false, InstanceRecordAbandonment.PortProbe.IN_USE, true,
				THIRTY_MIN + 60_000L, true));
	}

	@Test
	void unknown_neverAbandoned() {
		assertFalse(InstanceRecordAbandonment.isAbandoned(
				false, InstanceRecordAbandonment.PortProbe.UNKNOWN, true,
				THIRTY_MIN + 60_000L, true));
	}

	// --- FREE + pidAlive ---

	@Test
	void free_pidAlive_stale_old_abandoned() {
		assertTrue(InstanceRecordAbandonment.isAbandoned(
				true, InstanceRecordAbandonment.PortProbe.FREE, true,
				THIRTY_MIN + 60_000L, true));
	}

	@Test
	void free_pidAlive_freshHeartbeat_old_notAbandoned() {
		assertFalse(InstanceRecordAbandonment.isAbandoned(
				true, InstanceRecordAbandonment.PortProbe.FREE, false,
				THIRTY_MIN + 60_000L, true));
	}

	@Test
	void free_pidAlive_stale_young_notAbandoned() {
		assertFalse(InstanceRecordAbandonment.isAbandoned(
				true, InstanceRecordAbandonment.PortProbe.FREE, true,
				THIRTY_MIN - 60_000L, true));
	}

	@Test
	void free_pidAlive_stale_ageNull_notAbandoned() {
		assertFalse(InstanceRecordAbandonment.isAbandoned(
				true, InstanceRecordAbandonment.PortProbe.FREE, true,
				null, true));
	}

	// --- FREE + pid dead ---

	@Test
	void free_pidDead_ownController_abandoned() {
		assertTrue(InstanceRecordAbandonment.isAbandoned(
				false, InstanceRecordAbandonment.PortProbe.FREE, false,
				null, true));
	}

	@Test
	void free_pidDead_foreign_stale_old_abandoned() {
		assertTrue(InstanceRecordAbandonment.isAbandoned(
				false, InstanceRecordAbandonment.PortProbe.FREE, true,
				THIRTY_MIN + 60_000L, false));
	}

	@Test
	void free_pidDead_foreign_freshHeartbeat_old_notAbandoned() {
		assertFalse(InstanceRecordAbandonment.isAbandoned(
				false, InstanceRecordAbandonment.PortProbe.FREE, false,
				THIRTY_MIN + 60_000L, false));
	}

	@Test
	void free_pidDead_foreign_stale_young_notAbandoned() {
		assertFalse(InstanceRecordAbandonment.isAbandoned(
				false, InstanceRecordAbandonment.PortProbe.FREE, true,
				THIRTY_MIN - 60_000L, false));
	}

	@Test
	void free_pidDead_foreign_stale_ageNull_notAbandoned() {
		assertFalse(InstanceRecordAbandonment.isAbandoned(
				false, InstanceRecordAbandonment.PortProbe.FREE, true,
				null, false));
	}

	// --- 경계: 정확히 30분 ---

	@Test
	void free_pidAlive_stale_exactlyThirtyMinutes_abandoned() {
		assertTrue(InstanceRecordAbandonment.isAbandoned(
				true, InstanceRecordAbandonment.PortProbe.FREE, true,
				THIRTY_MIN, true));
	}

	// --- recordAgeMs ---

	@Test
	void recordAgeMs_prefersUpdatedAt() {
		String updatedAt = iso(NOW - 10_000L);
		String startedAt = iso(NOW - 100_000L);
		assertEquals(10_000L, InstanceRecordAbandonment.recordAgeMs(updatedAt, startedAt, NOW));
	}

	@Test
	void recordAgeMs_fallsBackToStartedAt_whenUpdatedAtUnreadable() {
		String startedAt = iso(NOW - 100_000L);
		assertEquals(100_000L, InstanceRecordAbandonment.recordAgeMs("not-a-date", startedAt, NOW));
	}

	@Test
	void recordAgeMs_null_whenBothUnreadable() {
		assertNull(InstanceRecordAbandonment.recordAgeMs(null, null, NOW));
		assertNull(InstanceRecordAbandonment.recordAgeMs("garbage", "also-garbage", NOW));
	}

	@Test
	void recordAgeMs_futureClampedToZero() {
		String future = iso(NOW + 60_000L);
		assertEquals(0L, InstanceRecordAbandonment.recordAgeMs(future, null, NOW));
	}

	private static String iso(long epochMs) {
		return java.time.Instant.ofEpochMilli(epochMs)
				.atZone(java.time.ZoneOffset.UTC)
				.format(java.time.format.DateTimeFormatter.ISO_INSTANT);
	}
}
