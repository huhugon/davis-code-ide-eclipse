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
     * Admin API에서 최신 Runtime 버전 조회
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
     * 업데이트 필요 여부 확인
     *
     * @return true if update is available, false otherwise
     */
    public boolean isUpdateAvailable() {
        VersionInfo current = getCurrentVersion();
        if (current == null) {
            logger.debug("Cannot determine current version, assuming no update needed");
            return false;
        }

        VersionInfo latest = getLatestVersion(current.platform);
        if (latest == null) {
            logger.debug("Cannot determine latest version, assuming no update needed");
            return false;
        }

        int comparison = compareVersions(latest.version, current.version);
        boolean updateAvailable = comparison > 0;

        logger.debug("Version comparison: current=" + current.version +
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
     * 버전 문자열 비교
     *
     * @param v1 첫 번째 버전
     * @param v2 두 번째 버전
     * @return v1 < v2이면 음수, v1 == v2이면 0, v1 > v2이면 양수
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
            // 로컬 개발 빌드 (예: 2.4.0-dev.local): 같은 기본 버전이면 서버 빌드가 항상 더 높음
            if (suffix2.endsWith("local")) return 1;
            return suffix1.compareTo(suffix2);
        }

        return 0;
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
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
