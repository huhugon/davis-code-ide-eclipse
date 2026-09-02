package com.skax.davis.runtime;

import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.function.Consumer;

import org.eclipse.core.runtime.IProgressMonitor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.runtime.update.UpdateChannels;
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
     * @param channel    DC-1558: 사용자가 고른 채널. null이면 채널을 URL에 싣지 않고
     *                   {@code stable_only}만 붙인다 — 이 기능 도입 이전과 완전히 같은 URL
     * @param stableOnly channel이 null일 때만 쓰인다. true면 stable 버전만 조회
     */
    public RuntimeManifest fetchManifest(String channel, boolean stableOnly) throws IOException {
        return fetchManifest(channel, stableOnly, null);
    }

    /**
     * 최신 버전 정보 조회 (서버가 실제로 내려준 채널을 함께 확인)
     *
     * @param channel           고른 채널. null이면 {@code stable_only}만 붙인다
     * @param stableOnly        channel이 null일 때만 쓰인다
     * @param servedChannelSink DC-1558: 응답 헤더 {@code X-Release-Channel} 수신자.
     *                          목표가 지정되지 않은 채널을 골랐을 때 서버가 다른 채널
     *                          빌드로 폴백하는 것을 호출자가 알 수 있게 한다 (ADR-054 결정 1).
     *                          헤더가 없으면 호출되지 않는다 (best-effort). null 허용
     */
    public RuntimeManifest fetchManifest(String channel, boolean stableOnly,
                                         Consumer<String> servedChannelSink) throws IOException {
        String manifestUrl = baseUrl + "/api/deployments/runtime/manifest.json"
                + UpdateChannels.manifestQuery(channel, stableOnly);
        logger.debug("Fetching manifest from: " + manifestUrl
                + " (channel=" + channel + ", stableOnly=" + stableOnly + ")");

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

            if (servedChannelSink != null) {
                String servedChannel = conn.getHeaderField("X-Release-Channel");
                if (servedChannel != null && !servedChannel.trim().isEmpty()) {
                    servedChannelSink.accept(servedChannel.trim());
                }
            }

            if (responseCode >= 400) {
                String errorMessage = readErrorStream(conn);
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
        logger.debug("File size: " + formatBytes(fileSize));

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

        // 임시 파일로 다운로드
        Path tempPath = parentDir.resolve(targetPath.getFileName() + ".tmp");
        logger.debug("Temp file path: " + tempPath);

        // 재개 다운로드 지원 (Range 헤더)
        long existingSize = 0;
        if (Files.exists(tempPath)) {
            existingSize = Files.size(tempPath);
            logger.debug("Resuming download from: " + formatBytes(existingSize));
            monitor.subTask("다운로드 재개: " + formatBytes(existingSize) + "/" + formatBytes(fileSize));
        }

        HttpURLConnection conn = null;
        try {
            logger.debug("Creating URL object...");
            URL url = new URL(downloadUrl);
            logger.debug("URL created: host=" + url.getHost() + ", port=" + url.getPort() + ", path=" + url.getPath());

            logger.debug("Opening HTTP connection...");
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT);
            conn.setReadTimeout(READ_TIMEOUT);

            if (existingSize > 0) {
                conn.setRequestProperty("Range", "bytes=" + existingSize + "-");
            }

            logger.debug("Getting response code...");
            int responseCode = conn.getResponseCode();
            logger.debug("HTTP Response: " + responseCode + " " + conn.getResponseMessage());

            if (responseCode >= 400) {
                String errorMessage = readErrorStream(conn);
                logger.error("Download failed with HTTP " + responseCode + ": " + errorMessage);
                throw new IOException("다운로드 실패 (HTTP " + responseCode + "): " + errorMessage);
            }

            logger.debug("Opening streams for download...");
            try (InputStream in = conn.getInputStream();
                 FileOutputStream out = new FileOutputStream(tempPath.toFile(), existingSize > 0)) {

                logger.debug("Streams opened successfully, starting download...");
                byte[] buffer = new byte[BUFFER_SIZE];
                long totalDownloaded = existingSize;
                int bytesRead;
                long lastUpdateTime = System.currentTimeMillis();
                int lastProgress = 0;

                while ((bytesRead = in.read(buffer)) != -1) {
                    if (monitor.isCanceled()) {
                        logger.warn("Download cancelled by user");
                        throw new IOException("다운로드가 취소되었습니다");
                    }

                    out.write(buffer, 0, bytesRead);
                    totalDownloaded += bytesRead;

                    long currentTime = System.currentTimeMillis();
                    if (currentTime - lastUpdateTime > 500) {
                        int progress = (int) ((totalDownloaded * 100) / fileSize);

                        if (progress > lastProgress) {
                            monitor.worked(progress - lastProgress);
                            lastProgress = progress;

                            monitor.subTask(String.format(
                                "다운로드: %s / %s (%.1f%%)",
                                formatBytes(totalDownloaded),
                                formatBytes(fileSize),
                                (totalDownloaded * 100.0) / fileSize
                            ));

                            logger.debug("Download progress: " + progress + "%");
                        }

                        lastUpdateTime = currentTime;
                    }
                }

                if (lastProgress < 100) {
                    monitor.worked(100 - lastProgress);
                }

                logger.debug("Download completed: " + formatBytes(totalDownloaded));
            }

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
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }

        // 다운로드 완료 후 원래 파일명으로 이동
        logger.debug("Moving temp file to target...");
        try {
            Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
            logger.debug("File moved successfully to: " + targetPath);
        } catch (IOException e) {
            logger.error("Failed to move file: " + e.getMessage(), e);
            throw new IOException("파일 이동 실패: " + e.getMessage(), e);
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

    /**
     * 바이트를 읽기 쉬운 형식으로 변환
     */
    private String formatBytes(long bytes) {
        if (bytes < 1024) {
            return bytes + " B";
        } else if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        } else {
            return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        }
    }

    /**
     * HTTP 에러 응답 스트림에서 에러 메시지 읽기
     */
    private String readErrorStream(HttpURLConnection conn) {
        try {
            InputStream errorStream = conn.getErrorStream();
            if (errorStream == null) {
                return "Unknown error";
            }
            try (BufferedReader reader = new BufferedReader(new InputStreamReader(errorStream))) {
                StringBuilder sb = new StringBuilder();
                String line;
                while ((line = reader.readLine()) != null) {
                    sb.append(line);
                }
                String errorBody = sb.toString();
                // JSON 응답에서 detail 필드 추출 시도
                if (errorBody.contains("\"detail\"")) {
                    int start = errorBody.indexOf("\"detail\"");
                    int colonIdx = errorBody.indexOf(":", start);
                    int valueStart = errorBody.indexOf("\"", colonIdx);
                    int valueEnd = errorBody.indexOf("\"", valueStart + 1);
                    if (valueStart >= 0 && valueEnd > valueStart) {
                        return errorBody.substring(valueStart + 1, valueEnd);
                    }
                }
                return errorBody.length() > 200 ? errorBody.substring(0, 200) + "..." : errorBody;
            }
        } catch (Exception e) {
            return "Failed to read error: " + e.getMessage();
        }
    }
}
