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
     * check-update 요청 본문 JSON (DC-1558).
     *
     * <p>{@code dev}는 두 뜻으로 쓰인다 — 사용자가 고른 <b>개발 채널</b>과, 아무것도 고르지 않은
     * 사람에게 붙던 옛 어휘("최신 아무거나", {@link #legacyRuntimeToken}). 서버는 표시가 없으면
     * 후자로 번역해 검증(staging) 빌드를 먼저 주므로, 드롭다운에서 {@code dev}를 골라도
     * staging이 내려왔다. 고른 값일 때만 {@code channel_explicit}를 실어 구분한다.
     *
     * <p><b>안 고른 경우에는 키를 넣지 않는다</b> — 폴백 요청 본문이 이 변경 전과 한 글자도
     * 다르지 않아야 받는 빌드가 그대로다(서버 기본값 false).
     *
     * <p>OSGi/preference store와 분리해 순수 단위 테스트가 가능하게 여기에 둔다.
     *
     * @param currentVersion  설치된 Runtime 버전
     * @param channel         요청 채널 — 고른 값이 있으면 그 값, 없으면 옛 어휘
     * @param platform        플랫폼 식별자, 없으면 null (그때는 {@code "platform":null})
     * @param channelExplicit 그 채널을 사용자가 직접 고른 값인가
     */
    public static String checkUpdateBody(String currentVersion, String channel, String platform,
                                         boolean channelExplicit) {
        StringBuilder json = new StringBuilder();
        json.append("{");
        json.append("\"current_version\":\"").append(escapeJson(currentVersion)).append("\"");
        json.append(",\"channel\":\"").append(channel).append("\"");
        if (platform != null) {
            json.append(",\"platform\":\"").append(escapeJson(platform)).append("\"");
        } else {
            json.append(",\"platform\":null");
        }
        if (channelExplicit) {
            json.append(",\"channel_explicit\":true");
        }
        json.append("}");
        return json.toString();
    }

    /**
     * JSON 문자열 이스케이프
     */
    private static String escapeJson(String str) {
        if (str == null) return "";
        return str.replace("\\", "\\\\")
                  .replace("\"", "\\\"")
                  .replace("\n", "\\n")
                  .replace("\r", "\\r")
                  .replace("\t", "\\t");
    }

    /**
     * 화면 표시 이름 — <b>서버가 준 원시 값 그대로</b>다. 번역하지 않는다.
     *
     * <p>한글로 옮기던 것을 걷어냈다. {@code 개발}·{@code 검증}은 <b>서버 이름</b>에서 온 말이고
     * {@code 정식}은 <b>빌드의 성격</b>이라 축이 달라 나란히 놓으면 어색했다. 원시 값으로 두면
     * 그 축 문제가 사라지고, 화면이 서버 로그·DB 값과 같아져 문의 대응이 쉬워진다.
     *
     * <p>고객사 채널도 접두사를 떼지 않고 {@code customer/SKON} 전체를 보여준다.
     */
    public static String displayName(String channel) {
        return channel == null ? "" : channel.trim();
    }
}
