package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 채팅 세션 요청 타임아웃 타이머의 UI 스레드 전환 배선.
 *
 * <p>{@code Display.timerExec} 은 UI 스레드에서만 부를 수 있는데, 등록·취소는 WebSocket 수신 스레드
 * (workspace ready 처리)에서도 들어온다. 전환을 빼먹으면 SWTException 이 WARN 으로만 삼켜져 복구
 * 타이머가 통째로 안 걸린다 — 응답이 유실되는 날에만 드러나므로 조용히 꺼진다.</p>
 *
 * <p>화면은 SWT 위젯이라 이 레포의 일반 JVM 시험(surefire, 화면 없음)에서 띄울 수 없어 소스로 확인한다
 * (같은 방식: {@code SettingsTwoTabsStructureTest}). 판정 로직은 {@link ChatSessionTimeoutLogicTest}
 * 가 시험한다.</p>
 */
@DisplayName("채팅 세션 타이머 UI 스레드 전환")
class ChatSessionTimeoutDispatchTest {

	private static final String SRC = "src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java";

	private static String read() throws IOException {
		return new String(Files.readAllBytes(Paths.get(SRC)), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	private static String body(String src, String signature) {
		int at = src.indexOf(signature);
		assertTrue(at >= 0, signature + " 를 찾지 못함");
		int end = src.indexOf("\n\t}\n", at);
		assertTrue(end > at, signature + " 의 끝을 찾지 못함");
		return src.substring(at, end);
	}

	private static void assertOrder(String text, String... tokens) {
		int prev = -1;
		for (String t : tokens) {
			int at = text.indexOf(t, prev + 1);
			assertTrue(at > prev, "순서가 어긋남: " + t);
			prev = at;
		}
	}

	@Test
	@DisplayName("등록은 timerExec 을 직접 부르지 않고 UI 스레드로 넘긴다")
	void registerDispatchesToUiThread() throws IOException {
		String register = body(read(), "private synchronized void registerChatSessionRequestTimeout()");
		assertFalse(register.contains("timerExec("), "등록이 timerExec 을 직접 부른다");
		assertTrue(register.contains("SwtUtils.invokeOnDisplayThreadAsync("), "UI 스레드 전환이 없다");
		assertTrue(register.contains("armChatSessionRequestTimeout(callback)"));
	}

	@Test
	@DisplayName("syncExec 은 쓰지 않는다 — 잠금을 쥔 채 UI 스레드를 기다리면 서로 물린다")
	void neverSyncExec() throws IOException {
		String src = read();
		for (String sig : new String[] {
				"private synchronized void registerChatSessionRequestTimeout()",
				"private synchronized void cancelChatSessionRequestTimeout()" }) {
			String m = body(src, sig);
			assertFalse(m.contains("invokeOnDisplayThread("), sig + " 가 syncExec 경로를 쓴다");
			assertFalse(m.contains("syncExec("), sig + " 가 syncExec 을 직접 부른다");
		}
	}

	@Test
	@DisplayName("실제 등록 단계는 콜백이 그대로일 때만 타이머를 건다")
	void armChecksCallbackIdentity() throws IOException {
		String arm = body(read(), "private synchronized void armChatSessionRequestTimeout(Runnable callback)");
		assertOrder(arm, "this.chatSessionRequestTimeoutCallback != callback", "return;", "timerExec(");
	}

	@Test
	@DisplayName("취소는 상태를 먼저 비우고 timerExec(-1) 만 UI 스레드로 넘긴다")
	void cancelClearsStateBeforeDispatch() throws IOException {
		String cancel = body(read(), "private synchronized void cancelChatSessionRequestTimeout()");
		assertOrder(cancel,
				"this.chatSessionRequestTimeoutCallback = null;",
				"SwtUtils.invokeOnDisplayThreadAsync(",
				"timerExec(-1, callback)");
	}

	@Test
	@DisplayName("등록에 실패하면 pending 을 풀어 다음 ready 통지의 재요청 길을 남긴다")
	void armFailureReleasesPending() throws IOException {
		String arm = body(read(), "private synchronized void armChatSessionRequestTimeout(Runnable callback)");
		assertOrder(arm, "catch (Exception e)", "logger.error(", "this.isChatSessionRequestPending = false;");
	}
}
