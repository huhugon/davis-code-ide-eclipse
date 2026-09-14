package com.skax.davis.runtime;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * 배포 매니페스트에서 특정 Runtime 버전·플랫폼의 sha256 을 조회한다.
 * 파일에서 설치할 때 선택한 파일이 배포본과 같은지 대조하는 데 쓴다.
 *
 * Platform·OSGi 에 의존하지 않고 static 로거도 두지 않는다 — 순수 유닛 테스트 대상이다.
 * 로그는 호출자가 남긴다.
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
     * @return sha256. HTTP 200 이 아니거나, 응답 버전이 요청 버전과 다르거나, 플랫폼·sha256 이 없거나,
     *         조회 중 예외가 나면 빈 문자열
     */
    public static String expectedSha256(String adminApiUrl, String version, String platform) {
        HttpURLConnection conn = null;
        try {
            String manifestUrl = adminApiUrl.replaceAll("/+$", "")
                    + "/deployments/runtime/manifest.json?version="
                    + URLEncoder.encode(version, StandardCharsets.UTF_8);
            conn = (HttpURLConnection) new URL(manifestUrl).openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);

            if (conn.getResponseCode() != 200) {
                return "";
            }
            JsonNode root;
            try (InputStream in = conn.getInputStream()) {
                root = new ObjectMapper().readTree(in);
            }
            // 다른 버전의 해시로 대조하면 정상 파일도 거부된다 — 응답 버전이 요청 버전과 같을 때만 쓴다
            if (!version.equals(root.path("version").asText())) {
                return "";
            }
            return root.path("platforms").path(platform).path("sha256").asText("");
        } catch (Exception e) {
            return "";
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
