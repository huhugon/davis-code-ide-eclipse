package com.skax.davis.runtime.update;

import java.util.LinkedHashMap;
import java.util.Map;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 업데이트 채널을 Admin 서버별로 보관하는 저장 형식 (DC-1558).
 *
 * <p>채널은 서버에 매인 값이다 (ADR-054 결정 2: 클라이언트는 서버와 채널을 함께 고른다).
 * 전역 문자열 하나로 두면 개발↔검증 서버를 오갈 때 옛 서버에서 정한 값이 새 서버에
 * 그대로 적용돼, 그 서버에 없는 채널을 가리키며 업데이트가 조용히 멈춘다.
 *
 * <p>IPreferenceStore는 문자열만 담으므로 JSON 객체 한 줄로 직렬화한다:
 * <pre>{"http://dev-server:8001":"dev","http://staging-server:8001":"staging"}</pre>
 *
 * <p>OSGi/preference store와 분리해 순수 단위 테스트가 가능하게 둔다.
 */
public final class UpdateChannelStore {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private UpdateChannelStore() {}

    /**
     * 저장 키로 쓸 Admin URL 정규화. 끝 슬래시와 {@code /api} 접미사만 다듬는다.
     *
     * <p>더 느슨하게 보면 "안 바뀌었다"로 오판할 위험이 커지는데, 그 방향의 오판이
     * 바로 이 저장 형식이 막으려는 사고다(옛 서버 값이 새 서버에 적용됨).
     *
     * @return 정규화된 URL, 입력이 null·빈 값이면 빈 문자열
     */
    public static String normalizeAdminUrl(String url) {
        if (url == null) {
            return "";
        }
        String normalized = url.trim();
        if (normalized.isEmpty()) {
            return "";
        }
        normalized = normalized.replaceAll("/+$", "");
        if (normalized.endsWith("/api")) {
            normalized = normalized.substring(0, normalized.length() - 4);
            normalized = normalized.replaceAll("/+$", "");
        }
        return normalized;
    }

    /**
     * 지금 붙어 있는 서버에 대해 저장된 채널을 읽는다.
     *
     * @param stored   preference store에 들어 있는 원본 문자열 (JSON 객체 또는 빈 값)
     * @param adminUrl 현재 Admin Backend URL (정규화 전 값도 허용)
     * @return 저장된 채널, 없거나 읽을 수 없으면 null (= 미설정 → 옛 어휘로 요청)
     */
    public static String read(String stored, String adminUrl) {
        String key = normalizeAdminUrl(adminUrl);
        if (key.isEmpty()) {
            return null;
        }
        String channel = readAll(stored).get(key);
        if (channel == null || channel.trim().isEmpty()) {
            return null;
        }
        return channel.trim();
    }

    /**
     * 한 서버의 채널만 갱신한 새 저장 문자열을 만든다. 다른 서버 항목은 그대로 보존한다.
     *
     * @param stored   기존 저장 문자열
     * @param adminUrl 값을 매어 둘 서버 URL — 그 표시값을 만들어 준 서버여야 한다
     * @param channel  저장할 채널
     * @return 새 저장 문자열. 서버 URL이나 채널이 비어 있으면 {@code stored}를 그대로 돌려준다
     *         (값을 매어 둘 서버가 없으면 쓰지 않는다)
     */
    public static String write(String stored, String adminUrl, String channel) {
        String key = normalizeAdminUrl(adminUrl);
        if (key.isEmpty() || channel == null || channel.trim().isEmpty()) {
            return stored;
        }
        Map<String, String> map = readAll(stored);
        map.put(key, channel.trim());
        try {
            return MAPPER.writeValueAsString(map);
        } catch (Exception e) {
            return stored;
        }
    }

    /**
     * 저장된 전체 맵. 삽입 순서를 유지한다.
     *
     * <p>형식이 깨졌거나 값이 문자열이 아니면 <b>빈 맵</b>을 돌려준다 — 미설정으로 취급돼
     * 옛 어휘로 요청이 나가므로 동작이 오늘과 같아진다.
     */
    static Map<String, String> readAll(String stored) {
        if (stored == null || stored.trim().isEmpty()) {
            return new LinkedHashMap<>();
        }
        try {
            Map<String, String> map =
                    MAPPER.readValue(stored, new TypeReference<LinkedHashMap<String, String>>() {});
            return map != null ? map : new LinkedHashMap<>();
        } catch (Exception e) {
            return new LinkedHashMap<>();
        }
    }
}
