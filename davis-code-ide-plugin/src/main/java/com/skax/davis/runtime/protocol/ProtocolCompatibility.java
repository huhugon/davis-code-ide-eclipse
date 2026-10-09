package com.skax.davis.runtime.protocol;

/**
 * DC-435: IDE ↔ Runtime 프로토콜 호환성 판정.
 *
 * Runtime 측 구현: davis-code-runtime/src/app/websocket/protocol.py
 * (check_compatibility 함수 Java 포팅). Runtime 값은 {@code GET /info} 의
 * {@code protocol_version}·{@code min_protocol_version} 에서 읽는다({@code RuntimeFeatures}).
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
        INCOMPATIBLE,
        /** Runtime 규약 값이 없거나 해석할 수 없다(/info 조회 실패 포함) — 판정하지 않았다. 막지 않는다. */
        UNKNOWN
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
     * @param runtimeProtocol    Runtime 현재 프로토콜 버전 (null·해석 불가면 UNKNOWN)
     * @param runtimeMinProtocol Runtime이 수용 가능한 최소 프로토콜 버전
     */
    public static CompatResult checkCompatibility(
            String ideProtocol, String runtimeProtocol, String runtimeMinProtocol) {
        ParsedVersion ide = parseVersion(ideProtocol);
        ParsedVersion rt = parseVersion(runtimeProtocol);
        ParsedVersion minReq = parseVersion(runtimeMinProtocol);

        // 값이 없으면 버전을 모르는 것이지 다르다는 근거가 아니다 → 판정하지 않는다.
        if (!rt.valid) {
            return CompatResult.UNKNOWN;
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

    /** 사용자 노출용 메시지 생성. */
    public static String resultMessage(
            CompatResult result, String runtimeProtocol, String runtimeVersion) {
        String rtLabel = (runtimeVersion != null && !runtimeVersion.isEmpty())
                ? " v" + runtimeVersion : "";
        String protoLabel = runtimeProtocol != null ? runtimeProtocol : "?";
        switch (result) {
            case COMPATIBLE:
                return "Runtime" + rtLabel + " protocol " + protoLabel + " compatible";
            case DEGRADED:
                return "Runtime" + rtLabel + " protocol " + protoLabel
                        + " differs — some features may be unavailable";
            case INCOMPATIBLE:
                return "Runtime" + rtLabel + " protocol " + protoLabel
                        + " incompatible with IDE protocol " + IDE_PROTOCOL_VERSION
                        + " — please update";
            case UNKNOWN:
                return "Runtime" + rtLabel + " protocol version unavailable — compatibility not checked";
            default:
                return "Runtime" + rtLabel + " protocol " + protoLabel;
        }
    }
}
