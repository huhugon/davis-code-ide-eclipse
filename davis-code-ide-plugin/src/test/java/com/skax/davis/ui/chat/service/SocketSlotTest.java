package com.skax.davis.ui.chat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.junit.jupiter.api.Test;

/**
 * 채팅 매니저 하나에 열린 소켓은 하나다.
 *
 * <p>연결 경로가 겹치면(Eclipse 재기동 직후, 업데이트 뒤 재연결과 자동 재연결) 소켓이 두 개 열리고 필드에는 나중 것만 남았다.
 * 남은 소켓은 런타임이 연결로 세지만 자기 연결 수에서는 빠져, 정지 확인이 "다른 연결 1개" 를 묻고 정지 요청이 거부됐다.</p>
 */
class SocketSlotTest {

    private static final class FakeSocket {
        int closed;
    }

    @Test
    void installingASecondSocketClosesTheFirst() {
        List<FakeSocket> closed = new ArrayList<>();
        SocketSlot<FakeSocket> slot = new SocketSlot<>(socket -> {
            socket.closed++;
            closed.add(socket);
        });
        FakeSocket first = new FakeSocket();
        FakeSocket second = new FakeSocket();

        assertFalse(slot.install(first), "처음 들인 소켓에는 닫을 앞 소켓이 없다");
        assertTrue(slot.install(second));

        assertEquals(List.of(first), closed, "앞 소켓만 닫는다");
        assertSame(second, slot.get());
        assertTrue(slot.isCurrent(second));
        assertFalse(slot.isCurrent(first), "대체된 소켓의 콜백은 걸러진다");
    }

    @Test
    void reinstallingTheSameSocketDoesNotCloseItAndClearingClosesTheLast() {
        List<FakeSocket> closed = new ArrayList<>();
        SocketSlot<FakeSocket> slot = new SocketSlot<>(closed::add);
        FakeSocket only = new FakeSocket();
        slot.install(only);

        assertFalse(slot.install(only));
        assertTrue(closed.isEmpty());

        assertTrue(slot.install(null), "비우면 마지막 소켓을 닫는다");
        assertEquals(List.of(only), closed);
        assertNull(slot.get());
        assertFalse(slot.isCurrent(null));
    }

    private static String managerSource() throws IOException {
        Path p = Paths.get("src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java");
        assertTrue(Files.exists(p), "소스 없음: " + p.toAbsolutePath());
        // Windows 체크아웃(CRLF)에서도 같은 기준으로 비교한다
        return new String(Files.readAllBytes(p), StandardCharsets.UTF_8).replace("\r\n", "\n");
    }

    private static int count(String text, String token) {
        int n = 0;
        for (int i = text.indexOf(token); i >= 0; i = text.indexOf(token, i + token.length())) {
            n++;
        }
        return n;
    }

    @Test
    void everyConnectPathInstallsThroughTheSlotAndStaleCallbacksAreIgnored() throws IOException {
        String source = managerSource();
        int created = count(source, "final WebSocketClient created = new WebSocketClient(");

        assertTrue(created >= 3, "연결 경로 셋이 모두 지역 변수로 만든다");
        assertEquals(created, count(source, "new WebSocketClient("), "필드에 바로 넣는 경로가 없어야 한다");
        assertEquals(created, count(source, "installClient(created);"), "만든 소켓은 모두 installClient 로 들인다");
        assertFalse(Pattern.compile("\\bclient\\s*=").matcher(source).find(), "소켓 필드를 직접 바꾸지 않는다");

        for (String callback : new String[] {"onOpen(ServerHandshake handshake)", "onMessage(String message)",
                "onClose(int code, String reason, boolean remote)", "onError(Exception ex)"}) {
            Matcher m = Pattern.compile("public void " + Pattern.quote(callback) + " \\{\\n\\s*if \\(!clientSlot\\.isCurrent\\(this\\)\\)")
                    .matcher(source);
            int guarded = 0;
            while (m.find()) {
                guarded++;
            }
            assertEquals(created, guarded, callback + " 는 대체된 소켓이면 매니저 상태를 바꾸지 않는다");
        }
    }

    @Test
    void installClientClearsTheIntentionalCloseMarkOfThePreviousSocket() throws IOException {
        String source = managerSource();
        int start = source.indexOf("private void installClient(WebSocketClient next)");
        int end = source.indexOf("\n    }\n", start);
        assertTrue(start >= 0 && end > start, "installClient 를 찾지 못함");
        String body = source.substring(start, end);

        int clear = body.indexOf("userInitiatedDisconnect = false;");
        int install = body.indexOf("clientSlot.install(next)");
        assertTrue(clear >= 0 && install > clear,
                "앞 소켓의 onClose 가 걸러져 의도한 종료 표시가 남으면 새 소켓의 끊김 알림을 삼킨다 — 들이기 전에 지운다");
    }
}
