package com.skax.davis.ui.chat.service;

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
 * 실행 여부를 알 수 없는 요청(연결 끊김·재연결)은 자동으로 다시 보내지 않는다.
 *
 * <p>Runtime 이 처리 전에 인증으로 거부한 요청만 예외로, 재인증 뒤 한 번 다시 보낸다.
 * 그 판정은 {@code AuthRejectionResendGate} 가 맡고(단위 테스트는 그쪽), 여기서는 화면·연결
 * 코드가 게이트를 거치지 않는 재전송 경로를 만들지 않았는지 소스로 확인한다. 두 클래스는
 * UI·OSGi 의존이라 단위 테스트로 실행할 수 없다.</p>
 */
class NoAutoResendAfterFailureTest {

	private static final Path VIEW_SOURCE = Paths.get(
		"src/main/java/com/skax/davis/ui/chat/view/ChatContentView.java");
	private static final Path MANAGER_SOURCE = Paths.get(
		"src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java");

	private static String read(Path path) throws IOException {
		assertTrue(Files.exists(path), "소스 없음: " + path.toAbsolutePath());
		// Windows 체크아웃(CRLF)에서도 같은 기준으로 비교한다
		return new String(Files.readAllBytes(path), StandardCharsets.UTF_8).replace("\r\n", "\n");
	}

	@Test
	void authRejectionResendGoesOnlyThroughGate() throws IOException {
		String view = read(VIEW_SOURCE);

		assertEquals(1, count(view, "resendRawMessage("),
			"거부 요청 재전송은 재인증 뒤 한 곳에서만 해야 한다");
		assertTrue(view.contains("authResendGate.takeForResend()"),
			"재전송할 요청은 게이트에서만 꺼내야 한다 (한 번·재인증 뒤 보장)");
		assertFalse(view.contains("pendingResendMessage"),
			"게이트를 거치지 않는 보류 원문 필드가 있으면 안 된다");
	}

	@Test
	void connectionCloseDropsHeldAuthRejectedRequest() throws IOException {
		String view = read(VIEW_SOURCE);
		int start = view.indexOf("public void onConnectionStatusChanged(");
		int end = view.indexOf("\n\t}\n", start);

		assertTrue(start >= 0 && end > start, "onConnectionStatusChanged 를 찾지 못함");
		assertTrue(view.substring(start, end).contains("giveUpHeldAuthResend()"),
			"연결이 끊기면 재인증 뒤 보내려던 요청을 버리고 알려야 한다");
	}

	private static int count(String text, String token) {
		int n = 0;
		for (int i = text.indexOf(token); i >= 0; i = text.indexOf(token, i + token.length())) {
			n++;
		}
		return n;
	}

	@Test
	void reconnectDoesNotSendQueuedMessage() throws IOException {
		String manager = read(MANAGER_SOURCE);

		assertFalse(manager.contains("pendingMessage"),
			"재연결 직후 보류 메시지를 자동 전송하는 경로가 있으면 안 된다");
		assertFalse(manager.contains("autoReconnectOnSend"),
			"전송 시 자동 재연결 후 재전송 설정이 있으면 안 된다");
	}
}
