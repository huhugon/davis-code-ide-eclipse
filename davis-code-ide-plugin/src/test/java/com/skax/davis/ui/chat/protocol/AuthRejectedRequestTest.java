package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.protocol.AuthRejectedRequest.Handling;

class AuthRejectedRequestTest {

	private static String message(String kind, String action, String data) {
		return "{\"kind\":\"" + kind + "\",\"action\":\"" + action + "\",\"reqId\":\"req-1\",\"data\":" + data + "}";
	}

	@Test
	void chatRequestEndsTurnAndReturnsPromptForInput() {
		AuthRejectedRequest rejected = AuthRejectedRequest.of(
			message("chat", "chat_request", "{\"query\":\"hello\\nworld\",\"midTurnInject\":null}"));

		assertEquals(Handling.CHAT_TURN, rejected.getHandling());
		assertEquals("hello\nworld", rejected.getPromptText());
	}

	@Test
	void midTurnInputGoesBackToQueueWithoutPromptRestore() {
		AuthRejectedRequest rejected = AuthRejectedRequest.of(
			message("chat", "chat_request", "{\"query\":\"also utils.py\",\"midTurnInject\":true}"));

		assertEquals(Handling.MID_TURN_INPUT, rejected.getHandling());
		assertEquals("", rejected.getPromptText());
	}

	@Test
	void shellCommandAndFileWritesAreUserActions() {
		assertEquals(Handling.USER_ACTION,
			AuthRejectedRequest.of(message("tool", "tool_invoke", "{\"command\":\"rm -rf build\"}")).getHandling());
		assertEquals(Handling.USER_ACTION,
			AuthRejectedRequest.of(message("chat", "apply_proposed_diff", "{}")).getHandling());
		assertEquals(Handling.USER_ACTION,
			AuthRejectedRequest.of(message("diff", "chat_rewind", "{}")).getHandling());
	}

	@Test
	void hilResponsesAreSeparatedFromUserActions() {
		assertEquals(Handling.HIL_RESPONSE,
			AuthRejectedRequest.of(message("chat", "tool_approval_response", "{}")).getHandling());
		assertEquals(Handling.HIL_RESPONSE,
			AuthRejectedRequest.of(message("chat", "user_answer", "{}")).getHandling());
		assertEquals(Handling.HIL_RESPONSE,
			AuthRejectedRequest.of(message("chat", "plan_approval_response", "{}")).getHandling());
	}

	@Test
	void backgroundQueriesAreNotAnnounced() {
		assertEquals(Handling.BACKGROUND,
			AuthRejectedRequest.of(message("loop", "loop_list", "{}")).getHandling());
		assertEquals(Handling.BACKGROUND,
			AuthRejectedRequest.of(message("config", "mcp_oauth_restore", "{}")).getHandling());
	}

	@Test
	void unknownOrBrokenMessageIsBackground() {
		assertEquals(Handling.BACKGROUND, AuthRejectedRequest.of(null).getHandling());
		assertEquals(Handling.BACKGROUND, AuthRejectedRequest.of("{broken").getHandling());
		assertEquals("", AuthRejectedRequest.of("{broken").getPromptText());
	}

	@Test
	void chatRequestWithoutQueryRestoresNothing() {
		AuthRejectedRequest rejected = AuthRejectedRequest.of(message("chat", "chat_request", "{}"));

		assertEquals(Handling.CHAT_TURN, rejected.getHandling());
		assertEquals("", rejected.getPromptText());
	}
}
