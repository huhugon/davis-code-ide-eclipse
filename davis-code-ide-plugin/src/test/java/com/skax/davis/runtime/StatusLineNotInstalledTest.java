package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * 런타임이 설치되지 않았으면 상태 표시줄은 "Not Installed" 다 (DC-3088).
 *
 * <p>상태 표시줄은 {@code RuntimeStatusBroker} 의 판정을 그린다. 채팅 창이 쓰는 {@code RuntimeStatusEvaluator} 는
 * 설치본이 없으면 NOT_INSTALLED 를 돌려주지만 브로커에는 그 판정이 없어, 미설치인데 "AXGentic: Stopped" 로 보였다.
 * 브로커는 Platform(Display) 의존이라 단위 시험으로 띄울 수 없어 소스로 확인한다.</p>
 */
class StatusLineNotInstalledTest {

    private static final Path BROKER = Paths.get("src/main/java/com/skax/davis/runtime/RuntimeStatusBroker.java");

    private static String read(Path path) throws IOException {
        assertTrue(Files.exists(path), "소스 없음: " + path.toAbsolutePath());
        // Windows 체크아웃(CRLF)에서도 같은 기준으로 비교한다
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    void brokerReportsNotInstalledBeforeReadingInternalStatus() throws IOException {
        String source = read(BROKER);
        int start = source.indexOf("private RuntimeStatus determineStatus(RuntimeManager manager");
        assertTrue(start >= 0, "determineStatus 를 찾지 못함");
        int external = source.indexOf("DavisPreferenceUtil.isRuntimeExternal()", start);
        int notInstalled = source.indexOf("if (!manager.isInstalled()) {\n            return RuntimeStatus.NOT_INSTALLED;", start);
        int internal = source.indexOf("manager.getStatus()", start);
        assertTrue(notInstalled > external && notInstalled < internal,
                "외부 런타임 모드 판정 뒤, 내부 상태를 읽기 전에 미설치를 NOT_INSTALLED 로 돌려줘야 한다");
    }
}
