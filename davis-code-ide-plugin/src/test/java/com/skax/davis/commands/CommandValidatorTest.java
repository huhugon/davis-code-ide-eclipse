package com.skax.davis.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

class CommandValidatorTest {
    @Test
    void returnsDenyFallbackWhenRuntimeReturnsHttpError() throws Exception {
        withServer((exchange) -> respond(exchange, 500, "{\"error\":\"boom\"}"), (url) -> {
            CommandValidationDecision decision = validate(url);

            assertTrue(decision.isDeny());
            assertEquals("deny", decision.getDecision());
        });
    }

    @Test
    void returnsDenyFallbackWhenRuntimeResponseIsMalformed() throws Exception {
        withServer((exchange) -> respond(exchange, 200, "{\"decision\":\"later\"}"), (url) -> {
            CommandValidationDecision decision = validate(url);

            assertTrue(decision.isDeny());
            assertEquals("deny", decision.getDecision());
        });
    }

    @Test
    void returnsDenyFallbackWhenRuntimeReadTimesOut() throws Exception {
        withServer((exchange) -> {
            try {
                Thread.sleep(3_000);
                respond(exchange, 200, "{\"decision\":\"allow\"}");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }, (url) -> {
            AtomicReference<CommandValidationDecision> decision = new AtomicReference<>();

            assertTimeoutPreemptively(Duration.ofMillis(2_800), () -> decision.set(validate(url)));
            assertTrue(decision.get().isDeny());
            assertEquals("deny", decision.get().getDecision());
        });
    }

    // ── ADR-012 §결정 2 계약 파싱 — fail-open 회귀 방지 ─────────────────────────
    //
    // 예전 파서는 `decision` 값만 보고 통과시켜 reason·message 없는 응답도 allow 로 흘렸다.
    // VSCode `parseDecision()` 은 같은 응답을 malformed 로 보고 deny 한다. 아래 네 케이스가
    // 그 기준을 고정한다 — 검증 실패는 반드시 안전한 쪽(deny)으로 떨어져야 한다.

    @Test
    void deniesWhenReasonAndMessageAreMissing() throws Exception {
        assertDeniedFor("{\"decision\":\"allow\"}");
    }

    @Test
    void deniesWhenReasonIsMissing() throws Exception {
        assertDeniedFor("{\"decision\":\"allow\",\"message\":\"ok\"}");
    }

    @Test
    void deniesWhenReasonTypeIsUnknown() throws Exception {
        assertDeniedFor("{\"decision\":\"allow\",\"reason\":{\"type\":\"bogus\"},\"message\":\"ok\"}");
    }

    @Test
    void deniesWhenMessageIsNotAString() throws Exception {
        assertDeniedFor("{\"decision\":\"allow\",\"reason\":{\"type\":\"default\"},\"message\":42}");
    }

    @Test
    void acceptsContractCompliantAllow() throws Exception {
        withServer((exchange) -> respond(exchange, 200,
            "{\"decision\":\"allow\",\"reason\":{\"type\":\"default\"},\"message\":\"\"}"), (url) -> {
            CommandValidationDecision decision = validate(url);

            assertTrue(decision.isAllow());
            assertEquals(CommandDecisionReason.TYPE_DEFAULT, decision.getReason().getType());
            assertEquals("", decision.getMessage());
        });
    }

    @Test
    void mapsSafetyCheckReasonAndExposesItAsSource() throws Exception {
        withServer((exchange) -> respond(exchange, 200,
            "{\"decision\":\"ask\",\"reason\":{\"type\":\"safetyCheck\",\"safety_check\":\"destructive_command\"},"
                + "\"message\":\"삭제성 명령입니다.\"}"), (url) -> {
            CommandValidationDecision decision = validate(url);

            assertTrue(decision.isAsk());
            // Layer 2 — 어떤 룰로도 못 푸는 안전망. 사용자가 이걸 알아야 admin 문의가 헛돌지 않는다.
            assertEquals("safetyCheck", decision.getSource());
            assertEquals("destructive_command", decision.getReason().getSafetyCheck());
        });
    }

    @Test
    void mapsRuleReasonAndUsesRuleSourceAsSource() throws Exception {
        withServer((exchange) -> respond(exchange, 200,
            "{\"decision\":\"ask\",\"reason\":{\"type\":\"rule\",\"rule\":{\"source\":\"project\","
                + "\"rule_id\":\"r-42\",\"rule_content\":\"run_command=ask\"}},\"message\":\"확인이 필요합니다.\"}"),
            (url) -> {
                CommandValidationDecision decision = validate(url);

                // VSCode reasonSource 규칙: rule 이면 룰의 source, 그 외에는 type 자체
                assertEquals("project", decision.getSource());
                assertEquals("r-42", decision.getRule().getRuleId());
            });
    }

    private static void assertDeniedFor(String responseBody) throws Exception {
        withServer((exchange) -> respond(exchange, 200, responseBody), (url) -> {
            CommandValidationDecision decision = validate(url);

            assertTrue(decision.isDeny(), "계약 위반 응답은 deny 로 떨어져야 한다: " + responseBody);
            assertEquals(CommandDecisionReason.TYPE_DEFAULT, decision.getReason().getType());
        });
    }

    private static CommandValidationDecision validate(String runtimeHttpUrl) {
        return new CommandValidator().validate(
            runtimeHttpUrl,
            "session-1",
            "npm test",
            // ADR-012 §결정 2 의 execution_mode 는 "terminal" | "tool" 둘뿐이다
            "terminal",
            "project"
        );
    }

    private static void withServer(ExchangeHandler handler, ServerAssertion assertion) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        ExecutorService executor = Executors.newCachedThreadPool();
        server.createContext("/api/runtime/command/validate", (exchange) -> handle(exchange, handler));
        server.setExecutor(executor);
        server.start();
        try {
            assertion.run("http://127.0.0.1:" + server.getAddress().getPort());
        } finally {
            server.stop(0);
            executor.shutdownNow();
        }
    }

    private static void handle(HttpExchange exchange, ExchangeHandler handler) throws IOException {
        try {
            handler.handle(exchange);
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            throw new IOException(e);
        }
    }

    private static void respond(HttpExchange exchange, int status, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    @FunctionalInterface
    private interface ExchangeHandler {
        void handle(HttpExchange exchange) throws Exception;
    }

    @FunctionalInterface
    private interface ServerAssertion {
        void run(String runtimeHttpUrl) throws Exception;
    }
}
