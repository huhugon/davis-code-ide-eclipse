package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * 버전 변경·재시작은 옛 런타임을 멈춘 뒤 바로 새 런타임을 띄운다.
 *
 * <p>핸들 없는 런타임(이전 Eclipse 가 남긴 런타임에 재접속한 경우)은 kill 로 끝내는데 kill 은 종료를 기다리지 않는다. 포트가
 * 비기 전에 돌아가면 이어지는 기동이 고정 포트 충돌로 실패한다. 선택({@code .version} 수정 시각)은 기동 전에 바뀌므로 기동하지
 * 못하면 되돌려야 같은 변경을 다시 시도할 수 있다. {@code RuntimeManager}·{@code UpdateManager} 는 Platform 의존이라
 * 단위 시험으로 띄울 수 없어 소스로 확인한다 — 되돌리기 판정은 {@code RuntimeVersionInstallTest} 가 시험한다.</p>
 */
class RuntimeVersionChangeRecoveryTest {

    private static final Path RUNTIME_MANAGER = Paths.get("src/main/java/com/skax/davis/runtime/RuntimeManager.java");
    private static final Path UPDATE_MANAGER = Paths.get("src/main/java/com/skax/davis/runtime/update/UpdateManager.java");

    private static String read(Path path) throws IOException {
        assertTrue(Files.exists(path), "소스 없음: " + path.toAbsolutePath());
        // Windows 체크아웃(CRLF)에서도 같은 기준으로 비교한다
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String methodBody(String source, String signature) {
        int start = source.indexOf(signature);
        int end = source.indexOf("\n    }\n", start);
        assertTrue(start >= 0 && end > start, signature + " 를 찾지 못함");
        return source.substring(start, end);
    }

    private static void assertOrder(String body, String first, String then, String message) {
        int a = body.indexOf(first);
        int b = body.indexOf(then, Math.max(a, 0));
        assertTrue(a >= 0 && b > a, message);
    }

    @Test
    void forceStopWaitsForThePortAfterKilling() throws IOException {
        String body = methodBody(read(RUNTIME_MANAGER),
                "private void forceStopByInstanceRecord(String stopContext, boolean recheckLoadBeforeKill)");

        assertOrder(body, "killProcess(", "waitForPortRelease(port)",
                "kill 뒤 포트가 빌 때까지 기다려야 바로 이어지는 기동이 포트 충돌로 실패하지 않는다");
    }

    @Test
    void versionChangeRestoresTheSelectionUnlessTheNewRuntimeStarted() throws IOException {
        String body = methodBody(read(UPDATE_MANAGER), "private IStatus performUpdate(");

        assertOrder(body, "String previousVersion = runtimeManager.getInstalledVersion();", "InstallSequence.runOrReuse(",
                "선택을 바꾸기 전 버전을 먼저 기억한다");
        assertOrder(body, "runtimeManager.start();", "started = true;", "기동에 성공한 뒤에만 선택을 확정한다");
        assertOrder(body, "} finally {", "if (!started) {\n                restoreSelection(layout, previousVersion, monitor);",
                "기동하지 못하고 끝나면(실패·취소·정지 거절) 선택을 되돌린다");
    }
}
