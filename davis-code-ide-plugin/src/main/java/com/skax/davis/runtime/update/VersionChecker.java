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
 * 2. Admin API에서 최신 버전 조회
 * 3. 버전 비교하여 업데이트 필요 여부 결정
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
     *   "update_available": boolean,
     *   "current_version": String,
     *   "latest_version": String|null,
     *   "download_url": String|null,
     *   "release_notes": String|null,
     *   "file_size": Long|null
     * }
     */
    public static class CheckUpdateResponse {
        public boolean updateAvailable;
        public String currentVersion;
        public String latestVersion;
        public String downloadUrl;
        public String releaseNotes;
        public Long fileSize;

        @Override
        public String toString() {
            return "CheckUpdateResponse{updateAvailable=" + updateAvailable +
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
     * Admin API에서 최신 Runtime 버전 조회 (legacy manifest fallback 경로)
     *
     * TODO(DC-934): Backend 위임 안정화 후 이 메서드 및 isUpdateAvailable() 폴백 경로 제거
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

        String manifestUrl = adminApiUrl + "/deployments/runtime/manifest.json?stable_only=" + stableOnly;

        logger.debug("Fetching latest version from: " + manifestUrl + " (stableOnly=" + stableOnly + ")");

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
     * 업데이트 필요 여부 확인 (병행 폴백 구조, DC-933)
     *
     * 1차: Backend의 check-update 엔드포인트로 위임
     * 2차: Backend 실패 시 legacy manifest 비교로 폴백 (manifest 폴백 경로 유지)
     *
     * @return true if update is available, false otherwise
     */
    public boolean isUpdateAvailable() {
        VersionInfo current = getCurrentVersion();
        if (current == null) {
            logger.debug("Cannot determine current version, assuming no update needed");
            return false;
        }

        // 1차: Backend check-update 엔드포인트로 위임
        CheckUpdateResponse response = checkUpdateViaBackend(current.version, current.platform);
        if (response != null) {
            logger.debug("Version check via Backend: current=" + current.version +
                        ", latest=" + response.latestVersion + ", updateAvailable=" + response.updateAvailable);
            return response.updateAvailable;
        }

        // 2차: Backend 실패 시 legacy manifest 폴백 (DC-934: Backend 안정화 후 제거 예정)
        logger.warn("Backend check-update failed or returned null, falling back to legacy manifest comparison");
        VersionInfo latest = getLatestVersion(current.platform);
        if (latest == null || latest.version == null || latest.version.isEmpty()) {
            logger.warn("Legacy manifest fallback also failed (no latest version found), assuming no update needed");
            return false;
        }

        // manifest에서 최신 버전을 찾았으므로 비교
        int cmp = compareVersions(latest.version, current.version);
        boolean updateAvailable = cmp != 0;  // 서버가 가리키는 버전과 다르면 업데이트 필요 (되돌리기 포함)

        logger.debug("Version check via legacy manifest: current=" + current.version +
                    ", latest=" + latest.version + ", updateAvailable=" + updateAvailable);

        return updateAvailable;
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
     * 버전 문자열 비교. 순수 비교 로직은 {@link VersionComparator}에 위임한다
     * (OSGi 의존성 없이 단위 테스트가 가능하도록 분리).
     *
     * @param v1 첫 번째 버전(서버/remote)
     * @param v2 두 번째 버전(로컬/installed)
     * @return v1 < v2이면 음수, v1 == v2이면 0, v1 > v2이면 양수
     */
    public static int compareVersions(String v1, String v2) {
        return VersionComparator.compareVersions(v1, v2);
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
     * Response JSON: {"update_available": boolean, "current_version": String, "latest_version": String|null, ...}
     *
     * @param currentVersion 현재 설치된 Runtime 버전
     * @param platform 플랫폼 식별자 (예: "windows-x64", null 시 무시)
     * @return CheckUpdateResponse 또는 null (호출 실패/비200 응답)
     */
    private CheckUpdateResponse checkUpdateViaBackend(String currentVersion, String platform) {
        String adminApiUrl = getAdminApiUrl();
        if (adminApiUrl == null) {
            logger.debug("Cannot call Backend check-update: Admin Backend URL is not configured");
            return null;
        }

        String checkUpdateUrl = adminApiUrl + "deployments/runtime/check-update";
        logger.debug("Calling Backend check-update: " + checkUpdateUrl);

        HttpURLConnection conn = null;
        try {
            // 1. 요청 JSON 생성
            boolean stableOnly = RuntimeManager.getInstance().isStableOnly();
            String channel = stableOnly ? "stable" : "dev";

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
                CheckUpdateResponse response = new CheckUpdateResponse();
                response.updateAvailable = root.path("update_available").asBoolean(false);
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
