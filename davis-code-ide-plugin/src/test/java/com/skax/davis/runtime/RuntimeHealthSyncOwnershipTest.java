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
 * health 확인으로 상태를 RUNNING 으로 맞출 때 이 Eclipse 가 띄운 프로세스의 핸들을 지우지 않는다 (ADR-063 종료 계약).
 *
 * <p>상태 폴러(RuntimeStatusEvaluator·RuntimeStatusBroker)는 STARTING·RESTARTING 중 health 가 먼저 성공하면
 * {@code syncStatusFromHealth(true)} 를 부른다. {@code startedByThisSession} 이 이미 켜져 있으면(채택한 런타임이 죽어
 * down-sync 로 STOPPED 가 된 뒤 다시 시작하는 경우 — down-sync 는 그 값을 일부러 남긴다) 막 띄운 런타임의 핸들이
 * 지워지고, Eclipse 종료({@code requestShutdown}) 는 핸들 없음을 외부 런타임으로 보고 끄지 않는다. 런타임은 연결 유휴
 * 감시로 몇 분 뒤에야 끝난다 (IntelliJ DC-3086 과 같은 꼴).</p>
 *
 * <p>{@code RuntimeManager} 는 Platform 의존이라 단위 시험으로 띄울 수 없어 소스로 확인한다.</p>
 */
class RuntimeHealthSyncOwnershipTest {

    private static final Path RUNTIME_MANAGER = Paths.get("src/main/java/com/skax/davis/runtime/RuntimeManager.java");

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

    @Test
    void healthSyncDoesNotDropTheHandleOfTheRuntimeThisEclipseLaunched() throws IOException {
        String body = methodBody(read(RUNTIME_MANAGER), "public void syncStatusFromHealth(boolean isHealthy)");
        assertFalse(body.contains("runtimeProcess = null;"),
                "health 동기화가 핸들을 무조건 지우면 막 띄운 런타임이 Eclipse 종료 때 꺼지지 않는다:\n" + body);
        assertTrue(body.contains("runtimeProcess = HealthSyncHandlePolicy.handleAfterHealthSync(runtimeProcess);"),
                "살아 있는 핸들은 남기고 끝난 핸들만 버리는 판정을 써야 한다:\n" + body);
    }
}
