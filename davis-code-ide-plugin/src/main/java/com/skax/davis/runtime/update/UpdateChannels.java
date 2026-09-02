package com.skax.davis.runtime.update;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 업데이트 채널 값의 표시 이름·정렬·병합 규칙 (DC-1558).
 *
 * <p>OSGi/SWT와 분리해 순수 단위 테스트가 가능하게 둔다 (PersonalLlmUiHelper와 같은 방식).
 *
 * <p>채널 값 자체는 서버가 정하는 원시 문자열이다. 알 수 없는 값이 와도 숨기지 않고
 * 원시 값 그대로 보여준다 — 숨기면 현재 선택값이 목록에서 사라져 화면과 저장값이 어긋난다.
 */
public final class UpdateChannels {

    /** 채널을 확정할 수 없을 때 보여줄 유일한 항목 (조회 실패·404·목표 0건). */
    public static final String RELEASE = "release";
    public static final String STAGING = "staging";
    public static final String DEV = "dev";
    public static final String CUSTOMER_PREFIX = "customer/";

    /**
     * 채널을 확정할 수 없을 때의 목록. 기본 3종으로 떨어지지 않는다 —
     * 서버가 갖고 있다고 말한 적 없는 채널을 고를 수 있는 것처럼 보이면 안 된다.
     */
    public static final List<String> FALLBACK_CHANNELS = Collections.singletonList(RELEASE);

    private UpdateChannels() {}

    /**
     * 계약 정렬: release → staging → dev → 그 밖(이름 오름차순).
     *
     * <p>서버가 이미 이 순서로 주지만, 두 종류(runtime/eclipse)의 합집합에는
     * 클라이언트가 같은 규칙을 다시 적용해야 한다.
     */
    public static List<String> sorted(Collection<String> channels) {
        Set<String> unique = new LinkedHashSet<>();
        if (channels != null) {
            for (String channel : channels) {
                if (channel != null && !channel.trim().isEmpty()) {
                    unique.add(channel.trim());
                }
            }
        }
        List<String> result = new ArrayList<>(unique);
        result.sort((a, b) -> {
            int rankDiff = rank(a) - rank(b);
            return rankDiff != 0 ? rankDiff : a.compareTo(b);
        });
        return result;
    }

    private static int rank(String channel) {
        if (RELEASE.equals(channel)) {
            return 0;
        }
        if (STAGING.equals(channel)) {
            return 1;
        }
        if (DEV.equals(channel)) {
            return 2;
        }
        return 3;
    }

    /**
     * 목록에 현재 값을 합친다. 서버 목록에 없는 값이어도 반드시 항목으로 들어간다.
     *
     * @param base  서버가 준 목록 (또는 확정 불가 시 FALLBACK_CHANNELS)
     * @param extra 합칠 현재 값 (null·빈 값이면 무시)
     */
    public static List<String> merged(Collection<String> base, String extra) {
        List<String> combined = new ArrayList<>();
        if (base != null) {
            combined.addAll(base);
        }
        if (extra != null && !extra.trim().isEmpty()) {
            combined.add(extra.trim());
        }
        return sorted(combined);
    }

    /**
     * 채널을 고르지 않았을 때 Runtime 업데이트 요청에 실을 옛 어휘.
     *
     * <p>이 값을 서버가 채널로 번역한다. 클라이언트가 자기가 계산한 채널을 보내지 않는 것이
     * "안 건드리면 동작이 안 바뀐다"가 구조적으로 보장되는 지점이다.
     */
    public static String legacyRuntimeToken(boolean stableOnly) {
        return stableOnly ? "stable" : "dev";
    }

    /**
     * 매니페스트 조회 URL의 쿼리 문자열.
     *
     * <p>채널을 고르지 않았으면(null·빈 값) {@code channel}을 아예 싣지 않고
     * {@code stable_only}만 붙인다 — 이 기능 도입 이전과 한 글자도 다르지 않은 URL이다.
     *
     * @param channel    고른 채널, 미설정이면 null
     * @param stableOnly channel이 미설정일 때만 쓰인다
     */
    public static String manifestQuery(String channel, boolean stableOnly) {
        if (channel != null && !channel.trim().isEmpty()) {
            // 고객사 채널(customer/SKON)의 슬래시가 경로로 새지 않게 인코딩한다.
            return "?channel=" + URLEncoder.encode(channel.trim(), StandardCharsets.UTF_8);
        }
        return "?stable_only=" + stableOnly;
    }

    /**
     * 화면 표시 이름. 매핑에 없는 값은 원시 값 그대로 돌려준다.
     *
     * <p>고객사 채널은 접두사만 떼고 이름은 서버가 준 대소문자 그대로 쓴다.
     */
    public static String displayName(String channel) {
        if (channel == null || channel.trim().isEmpty()) {
            return "";
        }
        String value = channel.trim();
        if (RELEASE.equals(value)) {
            return "정식";
        }
        if (STAGING.equals(value)) {
            return "검증";
        }
        if (DEV.equals(value)) {
            return "개발";
        }
        if (value.startsWith(CUSTOMER_PREFIX) && value.length() > CUSTOMER_PREFIX.length()) {
            return value.substring(CUSTOMER_PREFIX.length());
        }
        return value;
    }
}
