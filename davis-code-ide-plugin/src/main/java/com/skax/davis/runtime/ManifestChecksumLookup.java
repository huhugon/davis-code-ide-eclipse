package com.skax.davis.runtime;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.function.Consumer;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 배포 매니페스트에서 특정 Runtime 버전·플랫폼의 sha256 을 조회한다.
 * 파일에서 설치할 때 선택한 파일이 배포본과 같은지 대조하는 데 쓴다.
 *
 * Platform·OSGi 에 의존하지 않고 static 로거도 두지 않는다 — 순수 유닛 테스트 대상이다.
 * 로그는 호출자가 남긴다. 실패 사유는 {@code onFailure} 로 넘긴다.
 */
public final class ManifestChecksumLookup {

    private static final int CONNECT_TIMEOUT = 5000;  // 5초
    private static final int READ_TIMEOUT = 10000;    // 10초

    private ManifestChecksumLookup() {
    }

    /**
     * GET {adminApiUrl}/deployments/runtime/manifest.json?version=&lt;version&gt; 의 platforms[platform].sha256.
     *
     * @param adminApiUrl Admin API URL (예: http://host:port/api/ — 끝의 / 는 있어도 없어도 된다)
     * @param onFailure 빈 문자열을 돌려줄 때 한 번 받는 실패 사유 — Admin URL 설정 오류·연결 실패와
     *                  미배포 버전·플랫폼 누락을 운영자가 구분할 수 있게 한다
     * @return sha256. HTTP 200 이 아니거나, 응답 버전이 요청 버전과 다르거나, 플랫폼·sha256 이 없거나,
     *         조회 중 예외가 나면 빈 문자열
     */
    public static String expectedSha256(String adminApiUrl, String version, String platform,
            Consumer<String> onFailure) {
        HttpURLConnection conn = null;
        try {
            String manifestUrl = adminApiUrl.replaceAll("/+$", "")
                    + "/deployments/runtime/manifest.json?version="
                    + URLEncoder.encode(version, StandardCharsets.UTF_8);
            conn = (HttpURLConnection) new URL(manifestUrl).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                onFailure.accept("HTTP " + responseCode + " 응답 (" + manifestUrl + ")");
                return "";
            }
            JsonNode root;
            try (InputStream in = conn.getInputStream()) {
                root = new ObjectMapper().readTree(in);
            }
            // 다른 버전의 해시로 대조하면 정상 파일도 거부된다 — 응답 버전이 요청 버전과 같을 때만 쓴다
            String responseVersion = root.path("version").asText();
            if (!version.equals(responseVersion)) {
                onFailure.accept("응답 버전 " + responseVersion + " 이(가) 요청 버전 " + version + " 과(와) 다릅니다");
                return "";
            }
            String sha256 = root.path("platforms").path(platform).path("sha256").asText("");
            if (sha256.isBlank()) {
                onFailure.accept("매니페스트에 플랫폼 " + platform + " 항목 또는 sha256 이 없습니다");
            }
            return sha256;
        } catch (Exception e) {
            // 연결 실패·JSON 파싱 오류가 모두 여기로 온다 — 예외 종류로 구분한다
            onFailure.accept("조회 중 예외 " + e.getClass().getSimpleName() + ": " + e.getMessage()
                    + " (Admin API " + adminApiUrl + ")");
            return "";
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
