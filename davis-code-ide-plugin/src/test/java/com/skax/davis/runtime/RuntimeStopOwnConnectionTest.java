package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * 정지를 요청하기 전에 이 Eclipse 자신의 채팅 연결을 닫는다.
 *
 * <p>런타임 {@code /api/shutdown} 은 0.5초 뒤 연결 수를 다시 보고 연결이 있으면 정지를 거부한다. 자기 연결이 붙은 채로
 * 요청하면 버전 변경·재시작 때마다 직접 띄운 런타임은 10초 대기 뒤 SIGTERM 으로, 핸들 없는 런타임은 kill 로 끝난다.
 * {@code RuntimeManager}·{@code ChatWebSocketManager} 는 Platform 의존이라 단위 시험으로 띄울 수 없어 소스로 확인한다 —
 * 기다리는 판정은 {@code SharedRuntimeStopPolicyTest} 가 시험한다.</p>
 */
class RuntimeStopOwnConnectionTest {

    private static final Path RUNTIME_MANAGER = Paths.get("src/main/java/com/skax/davis/runtime/RuntimeManager.java");
    private static final Path REGISTRY = Paths.get(
            "src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManagerRegistry.java");
    private static final Path MANAGER = Paths.get("src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java");

    private static String read(Path path) throws IOException {
        assertTrue(Files.exists(path), "소스 없음: " + path.toAbsolutePath());
        // Windows 체크아웃(CRLF)에서도 같은 기준으로 비교한다
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String methodBody(String source, String signature, String indent) {
        int start = source.indexOf(signature);
        int end = source.indexOf("\n" + indent + "}\n", start);
        assertTrue(start >= 0 && end > start, signature + " 를 찾지 못함");
        return source.substring(start, end);
    }

    private static void assertOrder(String body, String first, String then, String message) {
        int a = body.indexOf(first);
        int b = body.indexOf(then, Math.max(a, 0));
        assertTrue(a >= 0 && b > a, message);
    }

    @Test
    void shutdownRequestClosesOwnConnectionsFirst() throws IOException {
        String source = read(RUNTIME_MANAGER);
        String request = methodBody(source, "private boolean requestGracefulShutdown(String contextId, int port)", "    ");
        assertOrder(request, "closeOwnConnections(contextId, port);", "/api/shutdown",
                "정지를 요청하기 전에 자기 연결을 닫아야 런타임이 연결 수를 보고 거부하지 않는다");

        String close = methodBody(source, "private void closeOwnConnections(String contextId, int port)", "    ");
        assertOrder(close, ".closeConnections(port)", "SharedRuntimeStopPolicy.awaitOwnDisconnect(",
                "닫은 연결이 런타임에서 빠질 때까지 기다린 뒤 요청한다");
    }

    @Test
    void everyStopPathIsStoppingBeforeTheRequest() throws IOException {
        String stop = methodBody(read(RUNTIME_MANAGER), "public synchronized void stop(boolean force)", "    ");

        assertOrder(stop, "status = RuntimeStatus.STOPPING;", "forceStopByInstanceRecord(stopContext);",
                "핸들 없는 정지도 STOPPING 이어야 채팅 뷰가 닫은 연결을 다시 붙이지 않는다");
        String managed = stop.substring(stop.indexOf("forceStopByInstanceRecord(stopContext);"));
        assertOrder(managed, "status = RuntimeStatus.STOPPING;", "requestGracefulShutdown(stopContext)",
                "직접 띄운 런타임의 정지도 STOPPING 뒤에 요청한다");
    }

    @Test
    void onlyThisPortsConnectionsAreClosedAndManagersStayReusable() throws IOException {
        String closeAll = methodBody(read(REGISTRY), "public int closeConnections(int port)", "\t");
        assertOrder(closeAll, "manager.getConnectedPort() == port", "&& manager.closeConnection()",
                "다른 포트의 런타임에 붙은 연결은 닫지 않고, 실제로 닫은 열린 연결만 센다 — 0 이면 빠지길 기다리지 않는다");

        String closeOne = methodBody(read(MANAGER), "public boolean closeConnection()", "    ");
        assertOrder(closeOne, "userInitiatedDisconnect = true;", ".close();",
                "의도한 종료로 표시해 끊김 오류를 알리지 않는다");
        assertFalse(closeOne.contains("disconnect()"), "disconnect() 는 스케줄러를 내려 정지 뒤 다시 연결할 수 없다");
    }
}
