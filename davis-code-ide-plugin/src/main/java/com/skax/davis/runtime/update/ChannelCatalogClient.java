package com.skax.davis.runtime.update;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 채널 목록 조회 (DC-1558) — {@code GET /api/deployments/channels}.
 *
 * <p>무인증이다. 설정 화면은 라이선스 키를 입력하기 전에도 열리므로 인증을 요구하면
 * 최초 설정 시 목록이 항상 비게 된다. 형제 엔드포인트(manifest.json, check-update)도
 * 모두 무인증이라 같은 시점에 같은 클라이언트가 부르는 이 조회만 다를 이유가 없다.
 *
 * <p>에러 본문은 {@code {"error":{...}}}로 래핑돼 오므로 <b>본문을 파싱하지 않고
 * status code로만 판단</b>한다.
 */
public final class ChannelCatalogClient {

    private static final Logger logger = LoggerFactory.getLogger(ChannelCatalogClient.class);

    /** 설정 화면을 여는 동안 기다리는 조회라 짧게 잡는다. */
    private static final int CONNECT_TIMEOUT = 5000;
    private static final int READ_TIMEOUT = 5000;

    /**
     * 알아볼 배포 종류. 반복 쿼리로 보낸다 (콤마 결합이 아니다).
     *
     * <p>Eclipse는 이 설정으로 런타임만 지배하지만(플러그인은 p2 업데이트 사이트가 정한다),
     * 목록 자체는 VS Code와 같은 규칙으로 만든다 — 같은 서버에 붙은 두 IDE가 서로 다른
     * 채널 집합을 보여주면 안 된다. 어느 한쪽에만 목표가 있는 채널을 골라도 사고가 아니다
     * (ADR-054 결정 1: 목표가 없으면 설치된 것을 그대로 둔다).
     */
    private static final String CATEGORY_QUERY = "?category=runtime&category=eclipse";

    private ChannelCatalogClient() {}

    /**
     * 채널 목록을 조회한다.
     *
     * @param adminBackendUrl Admin Backend URL ({@code http://host:port} 또는 {@code .../api})
     * @return 조회 결과, 실패(미설정·네트워크 오류·404·5xx·형식 오류)면 null
     */
    public static ChannelCatalog fetch(String adminBackendUrl) {
        String base = UpdateChannelStore.normalizeAdminUrl(adminBackendUrl);
        if (base.isEmpty()) {
            logger.debug("Channel catalog fetch skipped: Admin Backend URL is not configured");
            return null;
        }

        String catalogUrl = base + "/api/deployments/channels" + CATEGORY_QUERY;
        HttpURLConnection conn = null;
        try {
            URL url = new URL(catalogUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                // 404 = 채널 목록 API가 아직 없는 구버전 서버. 본문을 읽지 않는다.
                logger.warn("Channel catalog returned HTTP " + responseCode + " (" + catalogUrl + ")");
                return null;
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream(), "UTF-8"))) {
                StringBuilder json = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    json.append(line);
                }

                ChannelCatalog catalog = new ObjectMapper().readValue(json.toString(), ChannelCatalog.class);
                if (catalog == null || catalog.categories == null) {
                    logger.warn("Channel catalog response has no 'categories' — treating as unavailable");
                    return null;
                }
                return catalog;
            }
        } catch (Exception e) {
            logger.warn("Failed to fetch channel catalog: " + e.getMessage());
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }
}
