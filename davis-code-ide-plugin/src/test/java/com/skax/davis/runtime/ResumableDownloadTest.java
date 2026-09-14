package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import org.eclipse.core.runtime.NullProgressMonitor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.sun.net.httpserver.HttpServer;

/**
 * {@link ResumableDownload} 단위 테스트.
 *
 * <p>{@link RuntimeDownloader}는 Platform 의존 static 로거 때문에 순수 JVM에서 로드할 수 없어
 * 다운로드 로직을 추출한 클래스를 대상으로 한다. 로컬 HTTP 서버로 Range 요청과 응답 코드를 재현한다.
 */
class ResumableDownloadTest {

    private static final byte[] CONTENT = "0123456789abcdefghij".getBytes(StandardCharsets.US_ASCII);
    private static final int TIMEOUT_MS = 5000;

    @TempDir
    Path dir;

    private HttpServer server;
    private final AtomicReference<String> rangeHeader = new AtomicReference<>();
    private final List<String> logs = new ArrayList<>();
    private Path target;
    private Path temp;
    private Path sidecar;

    @BeforeEach
    void setUp() {
        target = dir.resolve("davis-runtime.download.eclipse");
        temp = dir.resolve("davis-runtime.download.eclipse.tmp");
        sidecar = dir.resolve("davis-runtime.download.eclipse.tmp.url");
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    @Test
    @DisplayName("다른 URL의 임시 파일은 버리고 Range 없이 처음부터 받는다")
    void discardsTempFileFromDifferentUrl() throws Exception {
        String url = serve(true);
        Files.write(temp, "XXXXXX".getBytes(StandardCharsets.US_ASCII));
        Files.write(sidecar, (url.replace("runtime.bin", "old.bin")).getBytes(StandardCharsets.UTF_8));

        download(url, CONTENT.length);

        assertNull(rangeHeader.get());
        assertArrayEquals(CONTENT, Files.readAllBytes(target));
        assertNoLeftovers();
    }

    @Test
    @DisplayName("URL 기록이 없는 임시 파일은 버리고 처음부터 받는다")
    void discardsTempFileWithoutSidecar() throws Exception {
        String url = serve(true);
        Files.write(temp, "XXXXXX".getBytes(StandardCharsets.US_ASCII));

        download(url, CONTENT.length);

        assertNull(rangeHeader.get());
        assertArrayEquals(CONTENT, Files.readAllBytes(target));
        assertNoLeftovers();
    }

    @Test
    @DisplayName("같은 URL의 임시 파일은 Range 요청으로 이어 받는다")
    void resumesTempFileFromSameUrl() throws Exception {
        String url = serve(true);
        Files.write(temp, Arrays.copyOfRange(CONTENT, 0, 6));
        Files.write(sidecar, url.getBytes(StandardCharsets.UTF_8));

        download(url, CONTENT.length);

        assertEquals("bytes=6-", rangeHeader.get());
        assertArrayEquals(CONTENT, Files.readAllBytes(target));
        assertNoLeftovers();
    }

    @Test
    @DisplayName("서버가 Range를 무시하고 200으로 전체를 주면 이어 붙이지 않고 처음부터 쓴다")
    void rewritesFromStartWhenServerIgnoresRange() throws Exception {
        String url = serve(false);
        Files.write(temp, Arrays.copyOfRange(CONTENT, 0, 6));
        Files.write(sidecar, url.getBytes(StandardCharsets.UTF_8));

        download(url, CONTENT.length);

        assertEquals("bytes=6-", rangeHeader.get());
        assertArrayEquals(CONTENT, Files.readAllBytes(target));
        assertNoLeftovers();
    }

    @Test
    @DisplayName("임시 파일이 이미 예상 크기 이상이면 이어 받지 않고 처음부터 받는다")
    void restartsWhenTempFileAlreadyReachesExpectedSize() throws Exception {
        String url = serve(true);
        Files.write(temp, CONTENT);
        Files.write(sidecar, url.getBytes(StandardCharsets.UTF_8));

        download(url, CONTENT.length);

        assertNull(rangeHeader.get());
        assertArrayEquals(CONTENT, Files.readAllBytes(target));
        assertNoLeftovers();
    }

    @Test
    @DisplayName("받은 크기가 예상과 다르면 예외를 내고 대상·임시 파일·URL 기록을 남기지 않는다")
    void failsAndCleansUpOnSizeMismatch() throws Exception {
        String url = serve(true);
        long expected = CONTENT.length + 10L;

        IOException error = assertThrows(IOException.class, () -> download(url, expected));

        assertTrue(error.getMessage().contains(String.valueOf(expected)), error.getMessage());
        assertTrue(error.getMessage().contains(String.valueOf(CONTENT.length)), error.getMessage());
        assertFalse(Files.exists(target));
        assertNoLeftovers();
    }

    @Test
    @DisplayName("206 응답의 Content-Range 시작 위치가 요청과 다르면 이어 붙이지 않고 임시 파일·URL 기록을 지운 뒤 실패한다")
    void failsAndCleansUpWhenContentRangeStartDiffers() throws Exception {
        // 요청한 6이 아니라 0부터 같은 길이를 준다 — 이어 붙이면 크기는 맞지만 내용이 틀린다
        String url = serve(true, 0);
        Files.write(temp, Arrays.copyOfRange(CONTENT, 0, 6));
        Files.write(sidecar, url.getBytes(StandardCharsets.UTF_8));

        IOException error = assertThrows(IOException.class, () -> download(url, CONTENT.length));

        assertEquals("bytes=6-", rangeHeader.get());
        assertTrue(error.getMessage().contains("Content-Range"), error.getMessage());
        assertFalse(Files.exists(target));
        assertNoLeftovers();
    }

    @Test
    @DisplayName("요청 URL을 로그에 남기고, 예상 크기를 모르면 크기 검증을 건너뛴다고 남긴다")
    void logsUrlAndSkippedSizeCheckWhenSizeUnknown() throws Exception {
        String url = serve(true);

        download(url, 0);

        assertArrayEquals(CONTENT, Files.readAllBytes(target));
        assertTrue(logs.stream().anyMatch(m -> m.contains(url)), logs.toString());
        assertTrue(logs.stream().anyMatch(m -> m.contains("size check skipped")), logs.toString());
        assertNoLeftovers();
    }

    private void download(String url, long expectedSize) throws IOException {
        ResumableDownload.download(url, target, expectedSize, TIMEOUT_MS, TIMEOUT_MS,
                new NullProgressMonitor(), logs::add);
    }

    private void assertNoLeftovers() {
        assertFalse(Files.exists(temp), "임시 파일이 남았다");
        assertFalse(Files.exists(sidecar), "URL 기록 파일이 남았다");
    }

    private String serve(boolean honorRange) throws IOException {
        return serve(honorRange, -1);
    }

    /**
     * CONTENT 를 내려주는 서버를 띄운다. honorRange 가 false 면 Range 를 무시하고 항상 200 전체를 준다.
     * servedStart 가 0 이상이면 Range 요청에 요청 위치 대신 그 위치부터 요청한 길이만큼을 206 으로 준다.
     */
    private String serve(boolean honorRange, int servedStart) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            String range = exchange.getRequestHeaders().getFirst("Range");
            rangeHeader.set(range);
            int start = honorRange && range != null
                    ? Integer.parseInt(range.replaceAll("^bytes=(\\d+)-$", "$1"))
                    : 0;
            int from = start > 0 && servedStart >= 0 ? servedStart : start;
            byte[] body = Arrays.copyOfRange(CONTENT, from, from + CONTENT.length - start);
            if (start > 0) {
                exchange.getResponseHeaders().set("Content-Range",
                        "bytes " + from + "-" + (from + body.length - 1) + "/" + CONTENT.length);
            }
            exchange.sendResponseHeaders(start > 0 ? 206 : 200, body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        });
        server.start();
        return "http://127.0.0.1:" + server.getAddress().getPort() + "/runtime.bin";
    }
}
