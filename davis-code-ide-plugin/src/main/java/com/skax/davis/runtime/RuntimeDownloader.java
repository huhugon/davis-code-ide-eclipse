package com.skax.davis.runtime;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

import org.eclipse.core.runtime.IProgressMonitor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Runtime 다운로드 담당 클래스
 * Singleton pattern with URL-based caching
 */
public class RuntimeDownloader {

    private static final Logger logger = LoggerFactory.getLogger(RuntimeDownloader.class);

    private static final int CONNECT_TIMEOUT = 10000; // 10초
    private static final int READ_TIMEOUT = 30000;    // 30초
    private static final int BUFFER_SIZE = 8192;

    // Singleton instance cache (URL-based)
    private static volatile RuntimeDownloader instance;
    private static volatile String cachedUrl;
    private static final Object lock = new Object();

    private String baseUrl;

    /**
     * Get singleton instance for the given Admin API URL
     * Creates new instance only if URL has changed
     *
     * @param adminApiUrl Admin Backend API URL (e.g., "http://localhost:8001/api/")
     * @return RuntimeDownloader instance or null if adminApiUrl is null/empty
     */
    public static RuntimeDownloader getInstance(String adminApiUrl) {
        if (adminApiUrl == null || adminApiUrl.isEmpty()) {
            logger.debug("Null or empty URL - returning null");
            return null;
        }

        // Double-check locking pattern
        if (instance == null || !adminApiUrl.equals(cachedUrl)) {
            synchronized (lock) {
                if (instance == null || !adminApiUrl.equals(cachedUrl)) {
                    instance = new RuntimeDownloader(adminApiUrl);
                    cachedUrl = adminApiUrl;
                    logger.debug("RuntimeDownloader instance created/updated with URL: " + adminApiUrl);
                }
            }
        }
        return instance;
    }

    /**
     * Reset singleton instance (useful when preference changes)
     */
    public static void resetInstance() {
        synchronized (lock) {
            instance = null;
            cachedUrl = null;
            logger.debug("RuntimeDownloader instance reset");
        }
    }

    /**
     * Private constructor - use getInstance() instead
     *
     * 입력값은 http://host:port/api/ 또는 http://host:port 형식 모두 허용
     * 내부적으로 http://host:port 형식(baseUrl)으로 정규화하여 저장
     *
     * @param adminApiUrl Admin Backend API URL (e.g., "http://localhost:8001/api/")
     */
    private RuntimeDownloader(String adminApiUrl) {
        if (adminApiUrl != null && !adminApiUrl.isEmpty()) {
            // Normalize to base URL (http://host:port) without /api path
            String normalized = adminApiUrl.replaceAll("/+$", "");
            if (normalized.endsWith("/api")) {
                normalized = normalized.substring(0, normalized.length() - 4);
            }
            this.baseUrl = normalized;
        } else {
            this.baseUrl = "http://localhost:8001"; // 기본값
        }
        logger.debug("RuntimeDownloader initialized with baseUrl: " + this.baseUrl);
    }

    /**
     * 최신 버전 정보 조회
     *
     * @param stableOnly true면 stable 버전만 조회, false면 모든 버전 중 최신
     */
    public RuntimeManifest fetchManifest(boolean stableOnly) throws IOException {
        String manifestUrl = baseUrl + "/api/deployments/runtime/manifest.json?stable_only=" + stableOnly;
        logger.debug("Fetching manifest from: " + manifestUrl + " (stableOnly=" + stableOnly + ")");

        HttpURLConnection conn = null;
        try {
            URL url = new URL(manifestUrl);
            logger.debug("Opening connection to: " + url.toString());

            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);

            // HTTP 응답 코드 확인
            int responseCode = conn.getResponseCode();
            logger.debug("Manifest response code: " + responseCode);

            if (responseCode >= 400) {
                String errorMessage = ResumableDownload.readErrorStream(conn);
                logger.error("Manifest fetch failed with HTTP " + responseCode + ": " + errorMessage);
                throw new IOException("Manifest 조회 실패 (HTTP " + responseCode + "): " + errorMessage);
            }

            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(conn.getInputStream()))) {

                StringBuilder json = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    json.append(line);
                }

                logger.debug("Manifest JSON received, length: " + json.length());

                // JSON 파싱 (Jackson 사용)
                ObjectMapper mapper = new ObjectMapper();
                RuntimeManifest manifest = mapper.readValue(json.toString(), RuntimeManifest.class);

                logger.debug("Manifest fetched successfully. Version: " + manifest.version);
                return manifest;
            }
        } catch (IOException e) {
            logger.error("Failed to fetch manifest: " + e.getClass().getName() + " - " + e.getMessage(), e);
            throw new IOException("Manifest 조회 중 오류: " + e.getMessage(), e);
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    /**
     * Runtime 다운로드
     *
     * @param downloadUrl 다운로드 URL
     * @param targetPath 저장할 경로
     * @param fileSize 파일 크기
     * @param monitor 진행률 모니터
     */
    public void download(String downloadUrl, Path targetPath, long fileSize,
                        IProgressMonitor monitor) throws IOException {

        logger.debug("=== Download Start ===");
        logger.debug("Download URL: " + downloadUrl);
        logger.debug("Target path: " + targetPath);
        logger.debug("Target path (absolute): " + targetPath.toAbsolutePath());
        logger.debug("File size: " + ResumableDownload.formatBytes(fileSize));

        monitor.beginTask("Runtime 다운로드 중...", 100);

        // 부모 디렉토리 존재 확인 및 생성
        Path parentDir = targetPath.getParent();
        logger.debug("Parent directory: " + parentDir);

        if (parentDir != null) {
            if (!Files.exists(parentDir)) {
                logger.debug("Creating parent directory: " + parentDir);
                try {
                    Files.createDirectories(parentDir);
                    logger.debug("Parent directory created successfully");
                } catch (IOException e) {
                    logger.error("Failed to create directory: " + e.getClass().getName() + " - " + e.getMessage(), e);
                    throw new IOException("디렉토리 생성 실패 (" + parentDir + "): " + e.getMessage(), e);
                }
            } else {
                logger.debug("Parent directory already exists");
            }
        }

        // 임시 파일로 받고 같은 URL일 때만 이어 받는다. 크기 검증 후 대상 경로로 옮긴다.
        try {
            ResumableDownload.download(downloadUrl, targetPath, fileSize,
                    CONNECT_TIMEOUT, READ_TIMEOUT, monitor, message -> logger.debug(message));
        } catch (java.net.MalformedURLException e) {
            logger.error("Invalid URL: " + e.getMessage(), e);
            throw new IOException("잘못된 다운로드 URL: " + e.getMessage(), e);
        } catch (java.net.ConnectException e) {
            logger.error("Connection refused: " + e.getMessage(), e);
            throw new IOException("서버 연결 거부: " + e.getMessage(), e);
        } catch (java.net.SocketTimeoutException e) {
            logger.error("Connection timeout: " + e.getMessage(), e);
            throw new IOException("서버 연결 시간 초과: " + e.getMessage(), e);
        } catch (java.io.FileNotFoundException e) {
            logger.error("File not found: " + e.getMessage(), e);
            throw new IOException("파일을 찾을 수 없음: " + e.getMessage(), e);
        } catch (IOException e) {
            logger.error("Download IO error: " + e.getClass().getName() + " - " + e.getMessage(), e);
            throw new IOException("다운로드 중 오류 (" + e.getClass().getSimpleName() + "): " + e.getMessage(), e);
        }

        monitor.done();
        logger.debug("=== Download Complete ===");
    }

    /**
     * 파일 체크섬 검증
     */
    public boolean verifyChecksum(Path filePath, String expectedSha256) throws IOException {
        logger.debug("Verifying checksum...");
        logger.debug("Expected SHA256: " + expectedSha256);

        MessageDigest digest;
        try {
            digest = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IOException("SHA-256 알고리즘을 찾을 수 없습니다", e);
        }

        try (InputStream in = Files.newInputStream(filePath)) {
            byte[] buffer = new byte[BUFFER_SIZE];
            int bytesRead;

            while ((bytesRead = in.read(buffer)) != -1) {
                digest.update(buffer, 0, bytesRead);
            }
        }

        byte[] hashBytes = digest.digest();
        StringBuilder hexString = new StringBuilder();
        for (byte b : hashBytes) {
            String hex = Integer.toHexString(0xff & b);
            if (hex.length() == 1) {
                hexString.append('0');
            }
            hexString.append(hex);
        }

        String actualSha256 = hexString.toString();
        logger.debug("Actual SHA256: " + actualSha256);

        boolean matches = actualSha256.equalsIgnoreCase(expectedSha256);
        logger.debug("Checksum match: " + matches);

        return matches;
    }
}
