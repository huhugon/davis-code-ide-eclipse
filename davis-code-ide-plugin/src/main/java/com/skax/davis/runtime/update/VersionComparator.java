package com.skax.davis.runtime.update;

/**
 * 버전 문자열 비교 유틸리티.
 *
 * <p>Eclipse Platform/OSGi 의존성이 없는 순수 로직이라 단위 테스트가 가능하다.
 * {@link VersionChecker}의 업데이트 판정이 본 클래스에 위임한다.
 *
 * <p>지원 형식:
 * <ul>
 *   <li>SemVer: {@code "3.2.0"}</li>
 *   <li>pre-release: {@code "3.2.0-dev.202606090903"}, {@code "3.2.0-staging.202605281112"}</li>
 *   <li>특수 토큰: {@code "unknown"} / {@code "manual"} / {@code "local"} (비교 불가로 취급)</li>
 * </ul>
 */
public final class VersionComparator {

    private VersionComparator() {
    }

    /**
     * 설치 버전이 서버 지정 버전과 다른지 판정한다.
     *
     * <p>어느 쪽이 높은지 따지지 않는다 — 관리자가 지정을 이전 버전으로 되돌리면
     * 그것도 "맞춰야 함"이다(ADR-054). 미설치("unknown")·수동 설치("manual")도
     * 지정과 다르므로 자연히 맞춰야 함이 된다.
     *
     * @param designatedVersion 서버가 지정한 버전
     * @param installedVersion  현재 설치된 버전
     * @return 두 버전이 다르면 true
     */
    public static boolean differsFromDesignated(String designatedVersion, String installedVersion) {
        return compareVersions(designatedVersion, installedVersion) != 0;
    }

    /**
     * 두 버전 문자열을 비교한다.
     *
     * <p>설치 필요 여부 판정에는 이 메서드의 부호가 아니라
     * {@link #differsFromDesignated(String, String)}를 쓴다.
     *
     * @param v1 서버(remote) 버전
     * @param v2 로컬(installed) 버전
     * @return v1 &gt; v2이면 양수, 같으면 0, v1 &lt; v2이면 음수
     */
    public static int compareVersions(String v1, String v2) {
        if (v1 == null && v2 == null) return 0;
        if (v1 == null) return -1;
        if (v2 == null) return 1;

        // 특수 버전 처리: v1(서버)이 특수 버전이면 비교 불가
        if ("unknown".equals(v1) || "manual".equals(v1) || "local".equals(v1)) {
            return 0;
        }
        // v2(로컬)가 특수 버전이면 서버 버전이 항상 더 높다고 판단
        if ("unknown".equals(v2) || "manual".equals(v2) || "local".equals(v2)) {
            return 1;
        }

        // 프리릴리스 접미사 분리 (-SNAPSHOT, -rc1 등)
        String[] parts1 = v1.split("-", 2);
        String[] parts2 = v2.split("-", 2);
        String base1 = parts1[0];
        String base2 = parts2[0];
        String suffix1 = parts1.length > 1 ? parts1[1] : null;
        String suffix2 = parts2.length > 1 ? parts2[1] : null;

        // 기본 버전 비교 (숫자 부분)
        String[] nums1 = base1.split("\\.");
        String[] nums2 = base2.split("\\.");
        int maxLen = Math.max(nums1.length, nums2.length);

        for (int i = 0; i < maxLen; i++) {
            long n1 = i < nums1.length ? parseLong(nums1[i]) : 0;
            long n2 = i < nums2.length ? parseLong(nums2[i]) : 0;
            if (n1 != n2) {
                return Long.compare(n1, n2);
            }
        }

        // 기본 버전이 같으면 접미사 비교
        // 접미사가 없는 버전이 프리릴리스보다 높음 (2.0.0 > 2.0.0-SNAPSHOT)
        if (suffix1 == null && suffix2 != null) return 1;
        if (suffix1 != null && suffix2 == null) return -1;
        if (suffix1 != null && suffix2 != null) {
            // 로컬 빌드는 날짜가 찍힌 서버 빌드보다 낮다. 양쪽 모두 local이면 동등 (대칭성 유지).
            boolean isLocal1 = suffix1.endsWith("local");
            boolean isLocal2 = suffix2.endsWith("local");
            if (isLocal1 && isLocal2) return 0;
            if (isLocal2) return 1;
            if (isLocal1) return -1;

            // 채널명이 아니라 빌드 타임스탬프로 비교한다. suffix 형식은 "<channel>.<timestamp>"
            // (예: "dev.202606090903", "staging.202605281112"). 채널 순서(dev/staging/main)가
            // 최신성을 결정하면 안 된다 — 그렇지 않으면 더 최신 dev 빌드('dev.202606…')가 오래된
            // staging 빌드('staging.202605…')보다 'd' < 's' 때문에 낮게 판정되어 dev 채널
            // 자동 업데이트가 막힌다. (DC-857)
            String ts1 = buildTimestamp(suffix1);
            String ts2 = buildTimestamp(suffix2);
            // 양쪽 모두 순수 숫자 타임스탬프(YYYYMMDDHHMM)일 때만 수치 비교. 정규식이 빈 문자열도
            // 걸러내고, parseLong이 잘못된 suffix를 부분 파싱("202605xyz"→202605)하는 것을 막는다.
            if (ts1.matches("\\d+") && ts2.matches("\\d+")) {
                return Long.compare(parseLong(ts1), parseLong(ts2));
            }
            // 타임스탬프가 없으면(예: "beta" vs "dev") 사전식 비교로 폴백 (대칭적).
            return suffix1.compareTo(suffix2);
        }

        return 0;
    }

    /** suffix("<channel>.<timestamp>")에서 '.' 뒤 빌드 타임스탬프를 추출한다. '.'가 없으면 빈 문자열. */
    private static String buildTimestamp(String suffix) {
        int dot = suffix.indexOf('.');
        return dot >= 0 ? suffix.substring(dot + 1) : "";
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }
}
