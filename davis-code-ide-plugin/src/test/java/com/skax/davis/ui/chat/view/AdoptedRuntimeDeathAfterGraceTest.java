package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * 이어 쓰던(채택한) 런타임이 죽으면 health 오류 유예가 끝난 뒤 STOPPED 로 내려 "시작" 을 보인다 (DC-3092).
 *
 * <p>채택 런타임은 프로세스 핸들이 없어 프로세스 사망 감지가 돌지 않는다. 그래서 내부 상태가 RUNNING 에 남고
 * 폴러는 health 오류 유예(설정 중) 뒤 ERROR 를 그대로 보였다 — 다운 동기화가 인증 실패 고정 상태에서만 돌았기
 * 때문이다. 유예는 재시작·키 변경 중 응답 없는 런타임을 위한 것이라 그대로 두고, 유예를 다 쓴 ERROR 에서도
 * 이중 확인 뒤 다운 동기화를 탄다. 내렸으면 유예 카운터를 되돌려 다음 기동이 유예를 다시 받게 한다.
 * {@code ChatContentView} 는 SWT 의존이라 소스로 확인한다.</p>
 */
class AdoptedRuntimeDeathAfterGraceTest {

    private static final Path VIEW = Paths.get("src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java");

    private static String read(Path path) throws IOException {
        assertTrue(Files.exists(path), "소스 없음: " + path.toAbsolutePath());
        // Windows 체크아웃(CRLF)에서도 같은 기준으로 비교한다
        return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    @Test
    void downSyncAlsoRunsAfterTheHealthErrorGraceIsUsedUp() throws IOException {
        String source = read(VIEW);
        int start = source.indexOf("private void updateStatus()");
        assertTrue(start >= 0, "updateStatus 를 찾지 못함");
        // 판정 자체는 AdoptedRuntimeDownSyncPolicyTest 가 상태 조합으로 확인한다. 여기서는 폴러가 그 판정에
        // 유예 소진 여부를 넘기는지만 본다.
        int guard = source.indexOf(
                "AdoptedRuntimeDownSyncPolicy.shouldProbeForDownSync(authFailed,\n"
                        + "\t\t\t\t\thealthErrorCount > HEALTH_ERROR_GRACE_COUNT",
                start);
        int downSync = source.indexOf("manager.maybeMarkStoppedWhenRunningButHealthDown()", start);
        int reset = source.indexOf("healthErrorCount = 0;", downSync);
        int grace = source.indexOf("healthErrorCount++;", start);
        assertTrue(guard > start && guard < downSync,
                "인증 실패 고정이 아니어도 유예를 다 쓴 ERROR 면 다운 동기화를 시도해야 한다");
        assertTrue(reset > downSync && reset < grace,
                "다운 동기화로 내렸으면 유예 카운터를 되돌려 다음 기동이 유예를 받아야 한다");
    }
}
