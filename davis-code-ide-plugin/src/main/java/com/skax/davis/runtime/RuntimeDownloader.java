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

import org.eclipse.core.runtime.IProgressMonitor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Runtime 다운로드 담당 클래스
 */
public class RuntimeDownloader {

    private static final Logger logger = LoggerFactory.getLogger(RuntimeDownloader.class);

    private static final int CONNECT_TIMEOUT = 10000; // 10초
    private static final int READ_TIMEOUT = 30000;    // 30초
    private static final int BUFFER_SIZE = 8192;

    private String baseUrl;

    /**
     * Constructor with Admin API URL
     *
     * 입력값은 http://host:port/api/ 또는 http://host:port 형식 모두 허용
     * 내부적으로 http://host:port 형식(baseUrl)으로 정규화하여 저장
     *
     * @param adminApiUrl Admin Backend API URL (e.g., "http://localhost:8001/api/")
     */
    public RuntimeDownloader(String adminApiUrl) {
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
     */
    public RuntimeManifest fetchManifest() throws IOException {
        String manifestUrl = baseUrl + "/api/deployments/runtime/manifest.json";
        logger.debug("Fetching manifest from: " + manifestUrl);

        URL url = new URL(manifestUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(CONNECT_TIMEOUT);
        conn.setReadTimeout(READ_TIMEOUT);

        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(conn.getInputStream()))) {

            StringBuilder json = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                json.append(line);
            }

            // JSON 파싱 (Jackson 사용)
            ObjectMapper mapper = new ObjectMapper();
            RuntimeManifest manifest = mapper.readValue(json.toString(), RuntimeManifest.class);

            logger.debug("Manifest fetched successfully. Version: " + manifest.version);
            return manifest;
        } catch (IOException e) {
            logger.error("Failed to fetch manifest", e);
            throw e;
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

        logger.debug("Downloading runtime from: " + downloadUrl);
        logger.debug("Target path: " + targetPath);
        logger.debug("File size: " + formatBytes(fileSize));

        monitor.beginTask("Runtime 다운로드 중...", 100);

        // 임시 파일로 다운로드
        Path tempPath = targetPath.getParent().resolve(targetPath.getFileName() + ".tmp");

        // 재개 다운로드 지원 (Range 헤더)
        long existingSize = 0;
        if (Files.exists(tempPath)) {
            existingSize = Files.size(tempPath);
            logger.debug("Resuming download from: " + formatBytes(existingSize));
            monitor.subTask("다운로드 재개: " + formatBytes(existingSize) + "/" + formatBytes(fileSize));
        }

        URL url = new URL(downloadUrl);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(CONNECT_TIMEOUT);
        conn.setReadTimeout(READ_TIMEOUT);

        if (existingSize > 0) {
            conn.setRequestProperty("Range", "bytes=" + existingSize + "-");
        }

        try (InputStream in = conn.getInputStream();
             FileOutputStream out = new FileOutputStream(tempPath.toFile(), existingSize > 0)) {

            byte[] buffer = new byte[BUFFER_SIZE];
            long totalDownloaded = existingSize;
            int bytesRead;
            long lastUpdateTime = System.currentTimeMillis();
            int lastProgress = 0;

            while ((bytesRead = in.read(buffer)) != -1) {
                // 취소 확인
                if (monitor.isCanceled()) {
                    logger.warn("Download cancelled by user");
                    throw new IOException("다운로드가 취소되었습니다");
                }

                out.write(buffer, 0, bytesRead);
                totalDownloaded += bytesRead;

                // 진행률 업데이트 (0.5초마다)
                long currentTime = System.currentTimeMillis();
                if (currentTime - lastUpdateTime > 500) {
                    int progress = (int) ((totalDownloaded * 100) / fileSize);

                    // 진행률이 변경된 경우에만 업데이트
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

            // 최종 진행률 업데이트
            if (lastProgress < 100) {
                monitor.worked(100 - lastProgress);
            }

            logger.debug("Download completed: " + formatBytes(totalDownloaded));

        } catch (IOException e) {
            logger.error("Download failed", e);
            throw e;
        }

        // 다운로드 완료 후 원래 파일명으로 이동
        Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
        logger.debug("File moved to: " + targetPath);

        monitor.done();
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
}
