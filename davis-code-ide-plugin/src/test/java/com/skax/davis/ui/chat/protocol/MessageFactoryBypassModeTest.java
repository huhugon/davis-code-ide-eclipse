package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * bypass 권한 모드의 프로토콜 파싱.
 *
 * <p>핀하는 계약:
 * <ul>
 *   <li>workspace_state 의 {@code bypassAllowed} 를 Boolean 으로 읽는다</li>
 *   <li>값을 싣지 않는(옛) Runtime 은 null 이다 — "쓸 수 없음"(false)과 가른다</li>
 *   <li>오류 응답의 {@code reason} 을 읽는다 — 전환 거부를 문구가 아니라 이 값으로 가른다</li>
 * </ul>
 */
class MessageFactoryBypassModeTest {

	private static final Path FIXTURES = Paths.get("src/test/resources/protocol_fixtures");

	private static ChatResponse convert(String json) {
		return MessageFactory.toLegacyChatResponse(null, MessageFactory.parse(json));
	}

	@Test
	@DisplayName("픽스처의 bypassAllowed 를 읽는다")
	void readsBypassAllowedFromFixture() throws Exception {
		ChatResponse r = convert(Files.readString(FIXTURES.resolve("workspace.workspace_state.s2c.json")));

		assertNotNull(r);
		assertEquals(ChatResponse.Type.WORKSPACE_STATE, r.getType());
		assertEquals(Boolean.FALSE, r.getBypassAllowed());
	}

	@Test
	@DisplayName("허용이면 true 로 읽는다")
	void readsAllowedTrue() {
		String json = "{\"kind\":\"workspace\",\"action\":\"workspace_state\",\"reqId\":\"r1\","
				+ "\"timestamp\":\"2026-01-01T00:00:00Z\",\"data\":{\"state\":\"ready\","
				+ "\"message\":\"Context ready\",\"bypassAllowed\":true}}";

		assertEquals(Boolean.TRUE, convert(json).getBypassAllowed());
	}

	@Test
	@DisplayName("값이 없으면 null — 선택지를 바꾸지 않는다")
	void absentStaysNull() {
		String json = "{\"kind\":\"workspace\",\"action\":\"workspace_state\",\"reqId\":\"r1\","
				+ "\"timestamp\":\"2026-01-01T00:00:00Z\",\"data\":{\"state\":\"ready\","
				+ "\"message\":\"Context ready\"}}";

		assertNull(convert(json).getBypassAllowed());
	}

	@Test
	@DisplayName("boolean 이 아닌 값은 무시한다")
	void nonBooleanIgnored() {
		String json = "{\"kind\":\"workspace\",\"action\":\"workspace_state\",\"reqId\":\"r1\","
				+ "\"timestamp\":\"2026-01-01T00:00:00Z\",\"data\":{\"state\":\"ready\","
				+ "\"message\":\"Context ready\",\"bypassAllowed\":\"true\"}}";

		assertNull(convert(json).getBypassAllowed());
	}

	@Test
	@DisplayName("전환 거부의 reason 을 읽는다 — 문구로 분기하지 않는다")
	void readsRejectionReason() {
		String json = "{\"kind\":\"workspace\",\"action\":\"error\",\"reqId\":\"r1\","
				+ "\"timestamp\":\"2026-01-01T00:00:00Z\",\"data\":{\"code\":\"BAD_REQUEST\","
				+ "\"message\":\"이 프로젝트에서는 bypass 모드가 허용되지 않았습니다.\","
				+ "\"reason\":\"bypass_not_allowed\"}}";

		ChatResponse r = convert(json);

		assertEquals(ChatResponse.Type.ERROR, r.getType());
		assertEquals("bypass_not_allowed", r.getBypassRejectReason());
	}

	@Test
	@DisplayName("reason 이 없는 오류는 null 이다")
	void errorWithoutReason() {
		String json = "{\"kind\":\"workspace\",\"action\":\"error\",\"reqId\":\"r1\","
				+ "\"timestamp\":\"2026-01-01T00:00:00Z\",\"data\":{\"code\":\"BAD_REQUEST\","
				+ "\"message\":\"무슨 오류\"}}";

		assertNull(convert(json).getBypassRejectReason());
	}
}
