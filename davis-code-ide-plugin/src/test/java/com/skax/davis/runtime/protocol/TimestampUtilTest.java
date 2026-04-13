package com.skax.davis.runtime.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * DC-436: TimestampUtil.parseIsoToEpochMillis 단위 테스트.
 *
 * Runtime이 datetime.now().isoformat()으로 쓰는 timezone-naive 포맷 처리를 검증하고,
 * 향후 offset-aware 포맷이 도입돼도 안전하게 동작하는지 확인.
 */
class TimestampUtilTest {

    @Test
    @DisplayName("parses Python datetime.now().isoformat() (naive)")
    void parsesNaiveIso() {
        String iso = "2026-04-10T15:30:45.123456";
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);

        long expected = LocalDateTime.parse(iso)
                .atZone(java.time.ZoneId.systemDefault())
                .toInstant()
                .toEpochMilli();
        assertEquals(expected, epoch);
    }

    @Test
    @DisplayName("parses naive without microseconds")
    void parsesNaiveWithoutMicros() {
        String iso = "2026-04-10T15:30:45";
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);
    }

    @Test
    @DisplayName("parses OffsetDateTime with +00:00")
    void parsesOffsetUtc() {
        String iso = "2026-04-10T15:30:45+00:00";
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);
        long expected = OffsetDateTime.parse(iso).toInstant().toEpochMilli();
        assertEquals(expected, epoch);
    }

    @Test
    @DisplayName("parses OffsetDateTime with +09:00 (Asia/Seoul)")
    void parsesOffsetSeoul() {
        String iso = "2026-04-10T15:30:45+09:00";
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);
        long expected = OffsetDateTime.parse(iso).toInstant().toEpochMilli();
        assertEquals(expected, epoch);
    }

    @Test
    @DisplayName("parses ISO Z (UTC)")
    void parsesUtcZ() {
        String iso = "2026-04-10T15:30:45Z";
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);
        assertEquals(Instant.parse(iso).toEpochMilli(), epoch);
    }

    @Test
    @DisplayName("parses ZonedDateTime with bracketed zone ID")
    void parsesZonedWithBracket() {
        String iso = "2026-04-10T15:30:45+09:00[Asia/Seoul]";
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);
        long expected = java.time.ZonedDateTime.parse(iso).toInstant().toEpochMilli();
        assertEquals(expected, epoch);
    }

    @Test
    @DisplayName("parses milliseconds-only fraction")
    void parsesMillisOnly() {
        String iso = "2026-04-10T15:30:45.123";
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);
    }

    @Test
    @DisplayName("parses nanoseconds fraction")
    void parsesNanosFraction() {
        String iso = "2026-04-10T15:30:45.123456789";
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @DisplayName("returns null for null/empty")
    void nullOrEmpty(String input) {
        assertNull(TimestampUtil.parseIsoToEpochMillis(input));
    }

    @ParameterizedTest
    @ValueSource(strings = {"not-a-date", "2026-04-10", "abc123"})
    @DisplayName("returns null for invalid input")
    void invalidReturnsNull(String input) {
        assertNull(TimestampUtil.parseIsoToEpochMillis(input));
    }

    @Test
    @DisplayName("parses current time correctly")
    void parsesCurrentTime() {
        LocalDateTime now = LocalDateTime.now();
        String iso = now.toString();
        Long epoch = TimestampUtil.parseIsoToEpochMillis(iso);
        assertNotNull(epoch);

        long currentMs = System.currentTimeMillis();
        assertTrue(Math.abs(epoch - currentMs) < 1000,
                "epoch=" + epoch + " currentMs=" + currentMs);
    }
}
