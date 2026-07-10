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

    private static CommandValidationDecision validate(String runtimeHttpUrl) {
        return new CommandValidator().validate(
            runtimeHttpUrl,
            "session-1",
            "npm test",
            "workspace_write",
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
