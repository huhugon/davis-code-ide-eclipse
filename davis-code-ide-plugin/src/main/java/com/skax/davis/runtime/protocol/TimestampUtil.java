package com.skax.davis.runtime.protocol;

/**
 * DC-436: ISO 8601 타임스탬프 파싱 유틸.
 *
 * <p>Runtime의 {@code heartbeat_at} 필드는 현재 {@code datetime.now().isoformat()}
 * (timezone-naive)을 사용하지만, 향후 offset-aware 또는 zoned 포맷으로 변경될 수
 * 있으므로 3단계로 시도한다:
 * <ol>
 *   <li>{@link java.time.OffsetDateTime} (예: {@code 2026-04-10T15:30:45+09:00})</li>
 *   <li>{@link java.time.ZonedDateTime} (예: {@code 2026-04-10T15:30:45+09:00[Asia/Seoul]})</li>
 *   <li>{@link java.time.LocalDateTime} (예: {@code 2026-04-10T15:30:45.123456}) — 현재 Runtime 포맷</li>
 * </ol>
 *
 * <p>독립 유틸 클래스로 분리한 이유: Eclipse {@code RuntimeManager}는 OSGi 전용
 * 클래스를 import하기 때문에 surefire 단위 테스트 환경에서 클래스 초기화 실패.
 * 순수 Java만 쓰는 이 유틸은 안전하게 테스트 가능.
 */
public final class TimestampUtil {

    private TimestampUtil() {
        // Utility class
    }

    /**
     * ISO 8601 문자열을 epoch milliseconds로 변환.
     *
     * @param isoString ISO 8601 형식 문자열
     * @return epoch milliseconds, 파싱 실패 시 {@code null}
     */
    public static Long parseIsoToEpochMillis(String isoString) {
        if (isoString == null || isoString.isEmpty()) {
            return null;
        }
        try {
            return java.time.OffsetDateTime.parse(isoString).toInstant().toEpochMilli();
        } catch (Exception ignored) { /* fallthrough */ }
        try {
            return java.time.ZonedDateTime.parse(isoString).toInstant().toEpochMilli();
        } catch (Exception ignored) { /* fallthrough */ }
        try {
            return java.time.LocalDateTime.parse(isoString)
                    .atZone(java.time.ZoneId.systemDefault())
                    .toInstant()
                    .toEpochMilli();
        } catch (Exception ignored) { /* fallthrough */ }
        return null;
    }
}
