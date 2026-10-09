package com.skax.davis.ui.chat.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.Test;

/**
 * 런타임 기능(턴 도중 입력, ADR-071)은 연결 경로와 무관하게 연결마다 /info 로 확인한다.
 *
 * <p>이미 떠 있는 런타임에 붙는 경로만 확인하고 이 Eclipse 가 런타임을 띄운 뒤 붙는 경로·외부 런타임 경로는
 * 건너뛰면, 그 연결에서는 기능이 꺼진 채로 남아 응답 중 Enter 로 보낸 입력이 진행 중인 턴에 전달되지 않는다.
 * {@code ChatWebSocketManager} 는 OSGi 의존이라 단위 테스트로 띄울 수 없어 소스로 확인한다.</p>
 */
class RuntimeFeatureNegotiationTest {

	private static final Path MANAGER_SOURCE = Paths.get(
		"src/main/java/com/skax/davis/ui/chat/service/ChatWebSocketManager.java");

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

	private static int count(String text, String token) {
		int n = 0;
		for (int i = text.indexOf(token); i >= 0; i = text.indexOf(token, i + token.length())) {
			n++;
		}
		return n;
	}

	@Test
	void everyConnectionNegotiatesFeaturesInOnePlace() throws IOException {
		String manager = read(MANAGER_SOURCE);
		String body = methodBody(manager, "private void onConnectionEvent(boolean connected)");

		assertTrue(body.contains("refreshRuntimeFeaturesAsync();"),
			"연결 알림(onConnectionEvent)에서 기능을 확인해야 모든 연결 경로가 거친다");
		assertTrue(body.contains("midTurnInputSupported = false;"),
			"연결이 끊기면 이전 연결의 기능 확인 결과를 버려야 한다");
		assertEquals(1, count(manager, "refreshRuntimeFeaturesAsync();"),
			"기능 확인은 onConnectionEvent 한 곳에서만 한다");
	}

	@Test
	void everySocketReportsConnectionThroughOnConnectionEvent() throws IOException {
		String manager = read(MANAGER_SOURCE);

		assertEquals(count(manager, "new WebSocketClient("), count(manager, "onConnectionEvent(true);"),
			"WebSocket 을 여는 경로마다 onOpen 에서 onConnectionEvent(true) 를 불러야 기능 확인을 거친다");
	}

	@Test
	void featuresAreReadFromTheConnectedPort() throws IOException {
		String body = methodBody(read(MANAGER_SOURCE), "private void refreshRuntimeFeaturesAsync()");

		assertTrue(body.contains("getConnectedPort()"),
			"기능은 실제로 연결된 포트의 /info 에서 읽어야 한다 — 외부 런타임 연결은 RuntimeManager 포트를 갱신하지 않는다");
	}
}
