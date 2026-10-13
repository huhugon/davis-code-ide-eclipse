package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * Runtime 시작 실패는 대화상자 하나로 알린다.
 *
 * <p>자체 대화상자를 띄운 Job 이 ERROR 를 돌려주면 플랫폼(ProgressManager)이 "Problem Occurred" 를 하나 더 띄운다.
 * 포트 충돌 안내에는 그 포트에 맞는 해결 방법만 둔다. 시작 경로는 Platform 의존이라 소스로 확인한다.</p>
 */
class RuntimeStartFailureTextTest {

    @Test
    void portConflictShowsOnlyItsOwnGuidance() {
        String guidance = StartPortDecision.conflictMessage(8095, StartPortDecision.Occupant.INCOMPATIBLE, null);
        Exception conflict = new RuntimeManager.PortConflictException(guidance, 8095, null);

        assertEquals("포트 충돌", RuntimeStartFailureText.title(conflict));
        assertEquals(guidance, RuntimeStartFailureText.message(conflict),
                "다시 시작은 포트가 그대로면 다시 실패한다 — 일반 해결 방법을 덧붙이지 않는다");
    }

    @Test
    void otherFailuresPointToTheChatViewStartButton() {
        String message = RuntimeStartFailureText.message(new java.io.FileNotFoundException("Runtime이 설치되지 않았습니다"));

        assertEquals("Runtime 시작 실패", RuntimeStartFailureText.title(new IllegalStateException("x")));
        assertTrue(message.contains("Runtime이 설치되지 않았습니다"));
        assertTrue(message.contains("[시작]"), "채팅 화면의 시작 버튼으로 안내한다");
        assertFalse(message.contains("Status Line"), "상태 표시줄에는 메뉴가 없다");
    }

    private static String read(String path) throws IOException {
        Path p = Paths.get(path);
        assertTrue(Files.exists(p), "소스 없음: " + p.toAbsolutePath());
        // Windows 체크아웃(CRLF)에서도 같은 기준으로 비교한다
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static String methodBody(String source, String signature) {
        int start = source.indexOf(signature);
        int end = source.indexOf("\n    }\n", start);
        int tabEnd = source.indexOf("\n\t}\n", start);
        if (tabEnd > start && (end < 0 || tabEnd < end)) {
            end = tabEnd;
        }
        assertTrue(start >= 0 && end > start, signature + " 를 찾지 못함");
        return source.substring(start, end);
    }

    /** 대화상자를 띄운 뒤 처음 나오는 return 이 ERROR 결과가 아니어야 한다. */
    private static void assertNoErrorResultAfterDialog(String body, String where) {
        int dialogs = 0;
        for (String dialog : new String[] {"MessageDialog.open", "showRuntimeStartFailure("}) {
            for (int i = body.indexOf(dialog); i >= 0; i = body.indexOf(dialog, i + 1)) {
                dialogs++;
                int ret = body.indexOf("return ", i);
                assertTrue(ret > i, where + ": 대화상자 뒤에 return 이 없다");
                assertFalse(body.startsWith("return new Status(IStatus.ERROR", ret),
                        where + ": 대화상자를 띄운 Job 이 ERROR 를 돌려주면 Problem Occurred 가 하나 더 뜬다");
            }
        }
        assertTrue(dialogs > 0, where + ": 대화상자 호출을 찾지 못함");
    }

    @Test
    void startJobsThatShowADialogDoNotReturnAnErrorResult() throws IOException {
        String ui = read("src/main/java/com/skax/davis/ui/DavisCodeUI.java");
        String manager = read("src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java");

        assertNoErrorResultAfterDialog(methodBody(ui, "private void startRuntimeInBackground()"), "Eclipse 시작");
        assertNoErrorResultAfterDialog(methodBody(manager, "private boolean startRuntimeAndConnect()"), "채팅 연결 시작");
        assertNoErrorResultAfterDialog(methodBody(manager, "private boolean waitForRuntimeAndConnect()"), "시작 대기");
    }
}
