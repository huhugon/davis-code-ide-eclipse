package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpServer;

/**
 * 파일에서 설치할 때 대조할 체크섬 — 배포 매니페스트에서 같은 버전·플랫폼의 sha256 을 찾지 못하면 빈 문자열이다.
 */
class ManifestChecksumLookupTest {

    private static final String SHA = "abc123def456";

    private HttpServer server;
    private final AtomicReference<String> query = new AtomicReference<>();
    private volatile int status;
    private volatile String body;

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/deployments/runtime/manifest.json", exchange -> {
            query.set(exchange.getRequestURI().getRawQuery());
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, bytes.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    /** RuntimeManager 가 쓰는 형식(끝에 /api/)으로 넘긴다. */
    private String lookup(String version, String platform) {
        String adminApiUrl = "http://127.0.0.1:" + server.getAddress().getPort() + "/api/";
        return ManifestChecksumLookup.expectedSha256(adminApiUrl, version, platform);
    }

    private void respond(int code, String json) {
        status = code;
        body = json;
    }

    @Test
    @DisplayName("요청한 버전의 매니페스트에 플랫폼 sha256 이 있으면 그 값을 돌려준다")
    void returnsShaForRequestedVersion() {
        respond(200, "{\"version\":\"3.4.3\",\"platforms\":{\"macos-arm64\":{\"sha256\":\"" + SHA + "\"}}}");

        assertEquals(SHA, lookup("3.4.3", "macos-arm64"));
        assertEquals("version=3.4.3", query.get());
    }

    @Test
    @DisplayName("플랫폼 항목이 없으면 빈 문자열이다")
    void blankWhenPlatformMissing() {
        respond(200, "{\"version\":\"3.4.3\",\"platforms\":{\"linux-x64\":{\"sha256\":\"" + SHA + "\"}}}");

        assertEquals("", lookup("3.4.3", "macos-arm64"));
    }

    @Test
    @DisplayName("응답 버전이 요청 버전과 다르면 빈 문자열이다")
    void blankWhenResponseVersionDiffers() {
        respond(200, "{\"version\":\"3.4.4\",\"platforms\":{\"macos-arm64\":{\"sha256\":\"" + SHA + "\"}}}");

        assertEquals("", lookup("3.4.3", "macos-arm64"));
    }

    @Test
    @DisplayName("HTTP 404 면 빈 문자열이다")
    void blankWhenNotFound() {
        respond(404, "{\"detail\":\"요청한 버전(3.4.3)의 런타임 배포본이 없습니다.\"}");

        assertEquals("", lookup("3.4.3", "macos-arm64"));
    }
}
