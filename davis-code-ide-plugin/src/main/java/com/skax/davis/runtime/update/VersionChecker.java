package com.skax.davis.runtime.update;

import java.io.BufferedReader;
import java.io.File;
import java.io.FileReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * Runtime 버전 체크 담당 클래스
 *
 * IDE 주도 업데이트 아키텍처에서:
 * 1. Runtime의 /api/version 엔드포인트에서 현재 버전 조회
 * 2. Backend check-update로 "서버 지정 버전과 다른지" 판정을 위임
 * 3. Backend 응답을 쓸 수 없을 때만 매니페스트 지정 버전과 다른지 확인
 *
 * <p>판정 기준은 "더 높은가"가 아니라 "서버 지정과 다른가"다(ADR-054). 관리자가 지정을
 * 이전 버전으로 되돌리면 클라이언트도 그 버전으로 되돌아간다. 어느 경로에서도 클라이언트가
 * 버전의 크기를 비교해 설치 여부를 결정하지 않는다.
 */
public class VersionChecker {

    private static final Logger logger = LoggerFactory.getLogger(VersionChecker.class);

    private static final int CONNECT_TIMEOUT = 5000;  // 5초
    private static final int READ_TIMEOUT = 10000;    // 10초
    // Admin API URL이 설정되지 않으면 null 반환 (fallback 없음)

    private final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * 버전 정보 데이터 클래스
     */
    public static class VersionInfo {
        public String version;
        public String platform;
        public String downloadUrl;
        public long fileSize;
        public String sha256;

        @Override
        public String toString() {
            return "VersionInfo{version='" + version + "', platform='" + platform + "'}";
        }
    }

    /**
     * Backend check-update 응답 데이터 클래스
     *
     * Backend API 응답:
     * {
     *   "update_available": boolean,   // 서버 지정 버전과 다르면 true
     *   "change_kind": String|null,    // upgrade|downgrade|switch. 신 서버는 null이어도 키를 항상 내려준다
     *   "current_version": String,
     *   "latest_version": String|null,
     *   "download_url": String|null,
     *   "release_notes": String|null,
     *   "file_size": Long|null
     * }
     */
    public static class CheckUpdateResponse {
        public boolean updateAvailable;
        public String changeKind;
        public String currentVersion;
        public String latestVersion;
        public String downloadUrl;
        public String releaseNotes;
        public Long fileSize;

        @Override
        public String toString() {
            return "CheckUpdateResponse{updateAvailable=" + updateAvailable +
                   ", changeKind='" + changeKind + "'" +
                   ", currentVersion='" + currentVersion + "'" +
                   ", latestVersion='" + latestVersion + "'}";
        }
    }

    /**
     * Runtime의 /api/version 엔드포인트에서 현재 버전 조회
     * API 실패 시 로컬 .version 파일에서 읽기 시도
     *
     * @return 현재 Runtime 버전 정보, 조회 실패 시 null
     */
    public VersionInfo getCurrentVersion() {
        RuntimeManager manager = RuntimeManager.getInstance();

        // 1차: Runtime API에서 조회 시도
        if (manager.getStatus() == RuntimeManager.RuntimeStatus.RUNNING) {
            VersionInfo apiVersion = getVersionFromApi(manager.getRuntimeUrl());
            if (apiVersion != null) {
                return apiVersion;
            }
        }

        // 2차: 로컬 .version 파일에서 조회 (API 실패 또는 Runtime 미실행 시)
        VersionInfo localVersion = getVersionFromLocalFile();
        if (localVersion != null) {
            return localVersion;
        }

        logger.debug("Cannot determine current version from API or local file");
        return null;
    }

    /**
     * Runtime API에서 버전 조회
     */
    private VersionInfo getVersionFromApi(String runtimeUrl) {
        String versionUrl = runtimeUrl + "/api/version";
        logger.debug("Fetching current version from API: " + versionUrl);

        HttpURLConnection conn = null;
        try {
            URL url = new URL(versionUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                logger.debug("Version API returned HTTP " + responseCode + ", will try local file");
                return null;
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream()))) {
                StringBuilder json = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    json.append(line);
                }

                JsonNode root = objectMapper.readTree(json.toString());
                VersionInfo info = new VersionInfo();
                info.version = root.path("version").asText();
                info.platform = root.path("platform").asText();

                logger.debug("Current Runtime version (from API): " + info.version + " (" + info.platform + ")");
                return info;
            }

        } catch (Exception e) {
            logger.debug("Failed to get version from API: " + e.getMessage() + ", will try local file");
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * 로컬 .version 파일에서 버전 조회
     */
    private VersionInfo getVersionFromLocalFile() {
        try {
            String userHome = System.getProperty("user.home");
            Path versionFilePath = Path.of(userHome, ".davis-code", "runtime", ".version");
            File versionFile = versionFilePath.toFile();

            if (!versionFile.exists()) {
                logger.debug("Local .version file not found: " + versionFilePath);
                return null;
            }

            String version = Files.readString(versionFilePath).trim();
            if (version.isEmpty()) {
                logger.debug("Local .version file is empty");
                return null;
            }

            VersionInfo info = new VersionInfo();
            info.version = version;
            info.platform = getCurrentPlatform();

            logger.debug("Current Runtime version (from local file): " + info.version + " (" + info.platform + ")");
            return info;

        } catch (Exception e) {
            logger.warn("Failed to read local .version file: " + e.getMessage());
            return null;
        }
    }

    /**
     * Admin API 매니페스트에서 서버 지정 Runtime 버전 조회
     *
     * <p>다운로드 URL·sha256·파일 크기는 매니페스트에만 있으므로 설치 경로가 이 값을 쓴다.
     * 판정(설치 필요 여부)의 대체 경로이기도 하다 — Backend check-update를 쓸 수 없을 때만.
     *
     * @param platform 플랫폼 식별자 (예: "windows-x64", "macos-arm64")
     * @return 최신 버전 정보, 조회 실패 시 null
     */
    public VersionInfo getLatestVersion(String platform) {
        String adminApiUrl = getAdminApiUrl();
        if (adminApiUrl == null) {
            logger.debug("Cannot check for updates: Admin Backend URL is not configured");
            return null;
        }

        boolean stableOnly = RuntimeManager.getInstance().isStableOnly();
        // DC-1558: 채널을 고르지 않았으면 채널을 URL에 싣지 않는다 — 오늘과 같은 URL이 나가고
        // 서버가 옛 어휘를 번역한다. 고른 뒤에만 그 채널을 보낸다.
        String channel = RuntimeManager.getInstance().getUpdateChannel();

        String manifestUrl = adminApiUrl + "/deployments/runtime/manifest.json"
                + UpdateChannels.manifestQuery(channel, stableOnly);

        logger.debug("Fetching latest version from: " + manifestUrl
                + " (channel=" + channel + ", stableOnly=" + stableOnly + ")");

        HttpURLConnection conn = null;
        try {
            URL url = new URL(manifestUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);

            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                logger.warn("Manifest API returned HTTP " + responseCode);
                return null;
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream()))) {
                StringBuilder json = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    json.append(line);
                }

                JsonNode root = objectMapper.readTree(json.toString());
                String version = root.path("version").asText();

                JsonNode platformInfo = root.path("platforms").path(platform);
                if (platformInfo.isMissingNode()) {
                    logger.warn("Platform " + platform + " not found in manifest");
                    return null;
                }

                VersionInfo info = new VersionInfo();
                info.version = version;
                info.platform = platform;
                info.downloadUrl = fixDownloadUrl(platformInfo.path("url").asText());
                info.fileSize = platformInfo.path("size").asLong();
                info.sha256 = platformInfo.path("sha256").asText();

                logger.debug("Latest Runtime version: " + info.version + " (" + info.platform + ")");
                return info;
            }

        } catch (Exception e) {
            logger.warn("Failed to get latest Runtime version: " + e.getMessage());
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * 설치 버전이 서버 지정 버전과 다른지 판정한다. 업데이트 판정의 유일한 지점이다.
     *
     * <p>1차는 Backend check-update 위임 — 클라이언트가 다시 계산하지 않는다.
     * 응답을 쓸 수 없으면(구 서버 응답·요청 실패) 매니페스트 지정 버전과 다른지로 물러선다.
     * 대체 경로도 "더 높은가"가 아니라 "다른가"다 — 여기서 크기 비교를 되살리면 서버가
     * 잠깐 안 될 때 조용히 옛 동작(되돌리기 무시)으로 돌아간다.
     *
     * @param currentVersion    설치된 버전 (확인 불가 시 "unknown")
     * @param platform          플랫폼 식별자 (예: "windows-x64")
     * @param designatedVersion 호출자가 이미 조회해 둔 매니페스트 지정 버전.
     *                          null이면 대체 경로에서만 직접 조회한다
     * @return 서버 지정 버전과 달라 설치가 필요하면 true
     */
    public boolean isUpdateNeeded(String currentVersion, String platform, String designatedVersion) {
        // 1차: Backend check-update 판정을 그대로 따른다
        CheckUpdateResponse response = checkUpdateViaBackend(currentVersion, platform);
        if (response != null) {
            logger.debug("Update decision via Backend: current=" + currentVersion +
                        ", designated=" + response.latestVersion +
                        ", changeKind=" + response.changeKind +
                        ", updateAvailable=" + response.updateAvailable);
            return response.updateAvailable;
        }

        // 2차: 구 서버·요청 실패 — 매니페스트 지정 버전과 다른지로 물러선다
        logger.warn("Backend check-update unusable (old server or request failed), falling back to manifest comparison");
        String designated = designatedVersion;
        if (designated == null) {
            VersionInfo latest = getLatestVersion(platform);
            designated = latest != null ? latest.version : null;
        }
        if (designated == null || designated.isEmpty()) {
            logger.warn("Manifest fallback also failed (no designated version found), assuming nothing to apply");
            return false;
        }

        boolean updateNeeded = VersionComparator.differsFromDesignated(designated, currentVersion);
        logger.debug("Update decision via manifest fallback: current=" + currentVersion +
                    ", designated=" + designated + ", updateAvailable=" + updateNeeded);

        return updateNeeded;
    }

    /**
     * 업데이트 필요 여부 확인 (현재 버전을 스스로 조회하는 편의 진입점)
     *
     * @return 서버 지정 버전과 달라 설치가 필요하면 true
     */
    public boolean isUpdateAvailable() {
        VersionInfo current = getCurrentVersion();
        if (current == null) {
            logger.debug("Cannot determine current version, assuming nothing to apply");
            return false;
        }
        return isUpdateNeeded(current.version, current.platform, null);
    }

    /**
     * 현재 플랫폼 식별자 반환
     *
     * @return 플랫폼 식별자 (예: "windows-x64", "macos-arm64")
     */
    public String getCurrentPlatform() {
        String os = System.getProperty("os.name").toLowerCase();
        String arch = System.getProperty("os.arch").toLowerCase();

        String osName;
        if (os.contains("win")) {
            osName = "windows";
        } else if (os.contains("mac")) {
            osName = "macos";
        } else {
            osName = "linux";
        }

        String archName;
        if (arch.contains("aarch64") || arch.contains("arm64")) {
            archName = "arm64";
        } else {
            archName = "x64";
        }

        return osName + "-" + archName;
    }

    /**
     * Admin API URL 가져오기
     * @return Admin API URL, 설정되지 않은 경우 null
     */
    private String getAdminApiUrl() {
        String url = DavisPreferenceUtil.getAdminBackendUrl();
        if (url == null || url.isBlank()) {
            logger.debug("Admin Backend URL is not configured");
            return null;
        }

        // Normalize URL
        url = url.replaceAll("/+$", "");
        if (!url.endsWith("/api")) {
            url = url + "/api";
        }

        return url;
    }

    /**
     * Backend check-update 엔드포인트 호출
     *
     * POST {adminApiUrl}/deployments/runtime/check-update
     * Request JSON: {"current_version": String, "channel": "dev"|"stable", "platform": String|null}
     * Response JSON: {"update_available": boolean, "change_kind": String|null, "latest_version": String|null, ...}
     *
     * <p>구 서버는 같은 엔드포인트가 "최신 > 현재" 판정을 200으로 돌려준다. 그대로 믿으면
     * 되돌리기가 깎이므로, {@code change_kind} 키가 없으면 구 서버로 보고 null을 반환해
     * 호출자가 대체 경로로 물러서게 한다. 신 서버는 값이 null이어도 키를 항상 직렬화하므로
     * 값이 아니라 키의 존재로 판별한다.
     *
     * @param currentVersion 현재 설치된 Runtime 버전
     * @param platform 플랫폼 식별자 (예: "windows-x64", null 시 무시)
     * @return CheckUpdateResponse 또는 null (호출 실패/비200 응답/구 서버 응답)
     */
    private CheckUpdateResponse checkUpdateViaBackend(String currentVersion, String platform) {
        String adminApiUrl = getAdminApiUrl();
        if (adminApiUrl == null) {
            logger.debug("Cannot call Backend check-update: Admin Backend URL is not configured");
            return null;
        }

        String checkUpdateUrl = adminApiUrl + "/deployments/runtime/check-update";
        logger.debug("Calling Backend check-update: " + checkUpdateUrl);

        HttpURLConnection conn = null;
        try {
            // 1. 요청 JSON 생성
            // DC-1558: 채널 미설정이면 옛 어휘(stable/dev)를 그대로 보낸다 — 이 기능 도입
            // 이전과 완전히 같은 바디가 나가고, 번역은 서버가 한다.
            String channel = DavisPreferenceUtil.getRuntimeUpdateChannel();

            String requestJson = buildCheckUpdateRequest(currentVersion, channel, platform);
            byte[] requestBytes = requestJson.getBytes("UTF-8");

            // 2. HTTP POST 연결
            URL url = new URL(checkUpdateUrl);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setRequestProperty("Content-Length", String.valueOf(requestBytes.length));
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);

            // 3. 요청 전송
            try (java.io.OutputStream os = conn.getOutputStream()) {
                os.write(requestBytes);
                os.flush();
            }

            // 4. 응답 코드 확인
            int responseCode = conn.getResponseCode();
            if (responseCode != 200) {
                logger.warn("Backend check-update returned HTTP " + responseCode);
                return null;
            }

            // 5. 응답 JSON 파싱
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream()))) {
                StringBuilder json = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    json.append(line);
                }

                JsonNode root = objectMapper.readTree(json.toString());

                // 신 계약 판별: change_kind 키가 없으면 구 서버("최신 > 현재" 판정)다.
                // 그 판정을 믿으면 되돌리기가 깎이므로 대체 경로로 물러선다.
                if (!root.path("update_available").isBoolean() || !root.has("change_kind")) {
                    logger.warn("Backend check-update response is not the current contract (no change_kind); " +
                                "treating as old server and falling back");
                    return null;
                }

                CheckUpdateResponse response = new CheckUpdateResponse();
                response.updateAvailable = root.path("update_available").asBoolean(false);
                response.changeKind = root.path("change_kind").isTextual() ? root.path("change_kind").asText() : null;
                response.currentVersion = root.path("current_version").asText();
                response.latestVersion = root.path("latest_version").asText(null);
                response.downloadUrl = root.path("download_url").asText(null);
                response.releaseNotes = root.path("release_notes").asText(null);

                JsonNode fileSizeNode = root.path("file_size");
                if (!fileSizeNode.isMissingNode() && fileSizeNode.isNumber()) {
                    response.fileSize = fileSizeNode.asLong();
                }

                logger.debug("Backend check-update response: " + response);
                return response;
            }

        } catch (Exception e) {
            logger.warn("Failed to call Backend check-update: " + e.getMessage());
            return null;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * check-update 요청 JSON 생성
     */
    private String buildCheckUpdateRequest(String currentVersion, String channel, String platform) {
        StringBuilder json = new StringBuilder();
        json.append("{");
        json.append("\"current_version\":\"").append(escapeJson(currentVersion)).append("\"");
        json.append(",\"channel\":\"").append(channel).append("\"");
        if (platform != null) {
            json.append(",\"platform\":\"").append(escapeJson(platform)).append("\"");
        } else {
            json.append(",\"platform\":null");
        }
        json.append("}");
        return json.toString();
    }

    /**
     * JSON 문자열 이스케이프
     */
    private String escapeJson(String str) {
        if (str == null) return "";
        return str.replace("\\", "\\\\")
                  .replace("\"", "\\\"")
                  .replace("\n", "\\n")
                  .replace("\r", "\\r")
                  .replace("\t", "\\t");
    }

    /**
     * 다운로드 URL을 현재 설정된 Admin Backend URL로 교체
     */
    private String fixDownloadUrl(String manifestUrl) {
        try {
            java.net.URL url = new java.net.URL(manifestUrl);
            String path = url.getPath();
            String query = url.getQuery();

            // 현재 설정된 base URL 사용
            String baseUrl = getAdminApiUrl();
            if (baseUrl == null) {
                return manifestUrl;  // URL 미설정 시 원본 반환
            }
            baseUrl = baseUrl.replaceAll("/api$", "");

            String fixedUrl = baseUrl + path;
            if (query != null && !query.isEmpty()) {
                fixedUrl += "?" + query;
            }

            logger.debug("Fixed download URL: " + manifestUrl + " -> " + fixedUrl);
            return fixedUrl;
        } catch (Exception e) {
            logger.warn("Failed to fix download URL, using original: " + e.getMessage());
            return manifestUrl;
        }
    }
}
