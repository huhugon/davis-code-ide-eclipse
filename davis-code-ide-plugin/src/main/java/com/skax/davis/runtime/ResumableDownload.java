package com.skax.davis.runtime;

import java.io.BufferedReader;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.runtime.IProgressMonitor;

/**
 * 임시 파일(<대상>.tmp)에 받고 끊기면 Range 요청으로 이어 받는 다운로드.
 *
 * <p>Eclipse Platform 의존 static 필드가 없어 순수 JVM 단위 테스트가 가능하다.
 * {@link RuntimeDownloader#download}가 본 클래스에 위임한다.
 *
 * <p>무결성 규칙:
 * <ul>
 *   <li>임시 파일 옆 URL 기록(<대상>.tmp.url)이 현재 URL과 같을 때만 이어 받는다.
 *       기록이 없거나 다르면 임시 파일을 버리고 처음부터 받는다.</li>
 *   <li>Range 요청에 서버가 206이 아닌 코드로 답하면 이어 붙이지 않고 처음부터 쓴다.</li>
 *   <li>206 응답의 Content-Range 시작 위치가 요청 위치와 다르거나 읽을 수 없으면 이어 붙이지 않는다.
 *       임시 파일과 URL 기록을 지우고 실패하므로 다음 시도는 처음부터 받는다.</li>
 *   <li>예상 크기(&gt; 0)와 받은 크기가 다르면 임시 파일과 URL 기록을 지우고 실패한다.
 *       예상 크기를 모르면 검증을 건너뛰고 그 사실을 로그에 남긴다.</li>
 * </ul>
 */
final class ResumableDownload {

    private static final int BUFFER_SIZE = 8192;
    private static final long PROGRESS_INTERVAL_MS = 500;
    private static final int MAX_ERROR_BODY_LENGTH = 200;
    private static final Pattern CONTENT_RANGE_START =
            Pattern.compile("^\\s*bytes\\s+(\\d{1,18})-", Pattern.CASE_INSENSITIVE);

    private ResumableDownload() {
    }

    /**
     * downloadUrl 을 targetPath 로 받는다. 성공하면 임시 파일과 URL 기록은 남지 않는다.
     *
     * @param expectedSize 예상 크기(바이트). 0 이하면 크기 검증을 건너뛴다
     * @param log 디버그 로그 출력
     */
    static void download(String downloadUrl, Path targetPath, long expectedSize,
                         int connectTimeout, int readTimeout,
                         IProgressMonitor monitor, Consumer<String> log) throws IOException {
        Path tempPath = targetPath.resolveSibling(targetPath.getFileName() + ".tmp");
        Path urlRecord = tempPath.resolveSibling(tempPath.getFileName() + ".url");
        log.accept("Temp file path: " + tempPath);

        long offset = resumeOffset(tempPath, urlRecord, downloadUrl, expectedSize, log);
        if (offset > 0) {
            monitor.subTask("다운로드 재개: " + formatBytes(offset) + "/" + formatBytes(expectedSize));
        }
        log.accept("Download URL: " + downloadUrl + (offset > 0 ? " (Range: bytes=" + offset + "-)" : ""));

        HttpURLConnection conn = (HttpURLConnection) new URL(downloadUrl).openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(connectTimeout);
            conn.setReadTimeout(readTimeout);
            if (offset > 0) {
                conn.setRequestProperty("Range", "bytes=" + offset + "-");
            }

            int responseCode = conn.getResponseCode();
            log.accept("HTTP Response: " + responseCode + " " + conn.getResponseMessage());
            if (responseCode >= 400) {
                throw new IOException("다운로드 실패 (HTTP " + responseCode + "): " + readErrorStream(conn));
            }

            boolean append = offset > 0 && responseCode == HttpURLConnection.HTTP_PARTIAL;
            String contentRange = conn.getHeaderField("Content-Range");
            if (append && contentRangeStart(contentRange) != offset) {
                // 다른 위치부터 온 본문을 이어 붙이면 크기가 맞아도 내용이 틀린다 — 받던 파일을 버리고 실패한다
                Files.deleteIfExists(tempPath);
                Files.deleteIfExists(urlRecord);
                throw new IOException("이어 받기 응답의 시작 위치가 요청(" + offset + "바이트)과 다릅니다 (Content-Range: "
                        + contentRange + "). 받던 파일을 지웠으니 다시 시도하면 처음부터 받습니다.");
            }
            if (offset > 0 && !append) {
                log.accept("Server ignored Range (HTTP " + responseCode + ") - rewriting from start");
            }
            writeBody(conn, tempPath, append ? offset : 0, expectedSize, monitor, log);
        } finally {
            conn.disconnect();
        }

        long actualSize = Files.size(tempPath);
        if (expectedSize <= 0) {
            log.accept("Expected size unknown - size check skipped (received " + formatBytes(actualSize) + ")");
        } else if (actualSize != expectedSize) {
            Files.deleteIfExists(tempPath);
            Files.deleteIfExists(urlRecord);
            throw new IOException("다운로드한 파일 크기가 예상과 다릅니다 (예상 " + expectedSize
                    + "바이트, 실제 " + actualSize + "바이트)");
        }

        try {
            Files.move(tempPath, targetPath, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new IOException("파일 이동 실패: " + e.getMessage(), e);
        }
        Files.deleteIfExists(urlRecord);
        log.accept("File moved successfully to: " + targetPath);
    }

    /**
     * 이어 받을 시작 위치를 정한다. 같은 URL의 미완료 임시 파일일 때만 그 크기를 돌려주고,
     * 아니면 임시 파일을 버린 뒤 현재 URL을 기록하고 0을 돌려준다.
     *
     * <p>임시 파일이 이미 예상 크기 이상이면 버린다 — 이어 받으면 서버가 416으로 거절해
     * 같은 실패가 매번 반복된다.
     */
    private static long resumeOffset(Path tempPath, Path urlRecord, String downloadUrl,
                                     long expectedSize, Consumer<String> log) throws IOException {
        long existingSize = Files.exists(tempPath) ? Files.size(tempPath) : 0;
        boolean sameUrl = Files.exists(urlRecord)
                && downloadUrl.equals(new String(Files.readAllBytes(urlRecord), StandardCharsets.UTF_8));
        boolean incomplete = expectedSize <= 0 || existingSize < expectedSize;

        if (existingSize > 0 && sameUrl && incomplete) {
            log.accept("Resuming download from: " + formatBytes(existingSize));
            return existingSize;
        }
        if (existingSize > 0) {
            log.accept("Discarding temp file (" + formatBytes(existingSize) + ", sameUrl=" + sameUrl
                    + ") - downloading from start");
        }
        Files.deleteIfExists(tempPath);
        Files.write(urlRecord, downloadUrl.getBytes(StandardCharsets.UTF_8));
        return 0;
    }

    /** {@code Content-Range: bytes <start>-<end>/<total>} 의 시작 위치. 헤더가 없거나 형식이 다르면 -1. */
    private static long contentRangeStart(String contentRange) {
        if (contentRange == null) {
            return -1;
        }
        Matcher matcher = CONTENT_RANGE_START.matcher(contentRange);
        return matcher.find() ? Long.parseLong(matcher.group(1)) : -1;
    }

    /** 응답 본문을 임시 파일에 쓴다. startOffset 이 0이면 파일을 비우고 처음부터 쓴다. */
    private static void writeBody(HttpURLConnection conn, Path tempPath, long startOffset,
                                  long expectedSize, IProgressMonitor monitor,
                                  Consumer<String> log) throws IOException {
        try (InputStream in = conn.getInputStream();
             FileOutputStream out = new FileOutputStream(tempPath.toFile(), startOffset > 0)) {

            byte[] buffer = new byte[BUFFER_SIZE];
            long totalDownloaded = startOffset;
            int bytesRead;
            long lastUpdateTime = System.currentTimeMillis();
            int lastProgress = 0;

            while ((bytesRead = in.read(buffer)) != -1) {
                if (monitor.isCanceled()) {
                    throw new IOException("다운로드가 취소되었습니다");
                }

                out.write(buffer, 0, bytesRead);
                totalDownloaded += bytesRead;

                long currentTime = System.currentTimeMillis();
                if (expectedSize > 0 && currentTime - lastUpdateTime > PROGRESS_INTERVAL_MS) {
                    int progress = (int) ((totalDownloaded * 100) / expectedSize);
                    if (progress > lastProgress) {
                        monitor.worked(progress - lastProgress);
                        lastProgress = progress;
                        monitor.subTask(String.format(
                            "다운로드: %s / %s (%.1f%%)",
                            formatBytes(totalDownloaded),
                            formatBytes(expectedSize),
                            (totalDownloaded * 100.0) / expectedSize
                        ));
                    }
                    lastUpdateTime = currentTime;
                }
            }

            if (lastProgress < 100) {
                monitor.worked(100 - lastProgress);
            }
            log.accept("Download completed: " + formatBytes(totalDownloaded));
        }
    }

    /**
     * 바이트를 읽기 쉬운 형식으로 변환
     */
    static String formatBytes(long bytes) {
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
    static String readErrorStream(HttpURLConnection conn) {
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
                return errorBody.length() > MAX_ERROR_BODY_LENGTH
                        ? errorBody.substring(0, MAX_ERROR_BODY_LENGTH) + "..." : errorBody;
            }
        } catch (Exception e) {
            return "Failed to read error: " + e.getMessage();
        }
    }
}
