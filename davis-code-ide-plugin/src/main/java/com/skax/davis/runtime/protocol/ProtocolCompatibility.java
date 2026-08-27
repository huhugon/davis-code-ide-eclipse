package com.skax.davis.runtime.protocol;

/**
 * DC-435: IDE ↔ Runtime 프로토콜 호환성 판정.
 *
 * Runtime 측 구현: davis-code-runtime/src/app/websocket/protocol.py
 * (check_compatibility 함수 Java 포팅)
 */
public final class ProtocolCompatibility {

    /**
     * IDE가 지원하는 프로토콜 버전. Runtime 업데이트에 맞춰 이 상수를 수정.
     */
    public static final String IDE_PROTOCOL_VERSION = "2.6";

    public enum CompatResult {
        /** MAJOR/MINOR 동일 — 정상 동작 */
        COMPATIBLE,
        /** MAJOR 동일, MINOR 차이 — 동작은 하나 일부 기능 제한 (하위 호환) */
        DEGRADED,
        /** MAJOR 불일치 또는 min_protocol 미달 — 동작 불가 */
        INCOMPATIBLE
    }

    private ProtocolCompatibility() {
        // Utility class
    }

    /** 버전 파싱 결과 — 실패 시 {@code valid=false}. */
    public static final class ParsedVersion {
        public final int major;
        public final int minor;
        public final boolean valid;

        ParsedVersion(int major, int minor, boolean valid) {
            this.major = major;
            this.minor = minor;
            this.valid = valid;
        }
    }

    /**
     * "MAJOR.MINOR" 문자열을 파싱. 잘못된 형식은 {@code valid=false} 반환.
     */
    public static ParsedVersion parseVersion(String version) {
        if (version == null || version.trim().isEmpty()) {
            return new ParsedVersion(0, 0, false);
        }
        String[] parts = version.trim().split("\\.");
        if (parts.length < 2) {
            return new ParsedVersion(0, 0, false);
        }
        try {
            int major = Integer.parseInt(parts[0]);
            int minor = Integer.parseInt(parts[1]);
            return new ParsedVersion(major, minor, true);
        } catch (NumberFormatException e) {
            return new ParsedVersion(0, 0, false);
        }
    }

    /**
     * IDE와 Runtime 간 프로토콜 호환성 판정.
     *
     * @param ideProtocol        IDE가 지원하는 프로토콜 버전 ("MAJOR.MINOR")
     * @param runtimeProtocol    Runtime 현재 프로토콜 버전 (null이면 구버전 Runtime)
     * @param runtimeMinProtocol Runtime이 수용 가능한 최소 프로토콜 버전
     */
    public static CompatResult checkCompatibility(
            String ideProtocol, String runtimeProtocol, String runtimeMinProtocol) {
        ParsedVersion ide = parseVersion(ideProtocol);
        ParsedVersion rt = parseVersion(runtimeProtocol);
        ParsedVersion minReq = parseVersion(runtimeMinProtocol);

        // Runtime이 protocol_version을 보내지 않으면 구버전 Runtime → DEGRADED
        if (!rt.valid) {
            return CompatResult.DEGRADED;
        }

        // IDE 프로토콜이 Runtime 최소 요구보다 낮으면 비호환
        if (minReq.valid) {
            if (ide.major < minReq.major
                    || (ide.major == minReq.major && ide.minor < minReq.minor)) {
                return CompatResult.INCOMPATIBLE;
            }
        }

        // MAJOR 버전 불일치 → 비호환
        if (ide.major != rt.major) {
            return CompatResult.INCOMPATIBLE;
        }

        // MINOR 버전 차이 → DEGRADED (하위 호환)
        if (ide.minor != rt.minor) {
            return CompatResult.DEGRADED;
        }

        return CompatResult.COMPATIBLE;
    }

    /**
     * 사용자 노출용 메시지 생성 (상태 표시줄 툴팁 · 로그 공용).
     *
     * <p>표시 측에서 앞에 {@code "⚠ "}를 붙인다 — 이 메서드는 본문만 돌려준다.
     * COMPATIBLE 메시지는 로그 전용이며 툴팁에는 노출하지 않는다.</p>
     *
     * @param result          호환성 판정 결과
     * @param runtimeProtocol Runtime이 알린 프로토콜 버전 (null·형식오류면 미고지)
     */
    public static String resultMessage(CompatResult result, String runtimeProtocol) {
        if (!parseVersion(runtimeProtocol).valid) {
            return "런타임이 통신 규약 버전을 알리지 않습니다 — 구버전 런타임일 수 있습니다";
        }
        String versions = " (런타임 " + runtimeProtocol.trim()
                + " / 플러그인 " + IDE_PROTOCOL_VERSION + ")";
        switch (result) {
            case DEGRADED:
                return "통신 규약이 다릅니다" + versions + " — 일부 기능이 제한될 수 있습니다";
            case INCOMPATIBLE:
                return "통신 규약이 호환되지 않습니다" + versions
                        + " — " + updateTarget(runtimeProtocol);
            case COMPATIBLE:
            default:
                return "통신 규약 호환" + versions;
        }
    }

    /** 비호환 시 업데이트 대상 — 플러그인이 더 높으면 런타임, 아니면 플러그인. */
    private static String updateTarget(String runtimeProtocol) {
        ParsedVersion ide = parseVersion(IDE_PROTOCOL_VERSION);
        ParsedVersion rt = parseVersion(runtimeProtocol);
        boolean ideNewer = ide.major > rt.major
                || (ide.major == rt.major && ide.minor > rt.minor);
        return ideNewer ? "런타임을 업데이트하세요" : "플러그인을 업데이트하세요";
    }
}
