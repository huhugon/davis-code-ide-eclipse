package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.protocol.AuthRejectionResendGate.Held;
import com.skax.davis.ui.chat.protocol.AuthRejectionResendGate.Outcome;

class AuthRejectionResendGateTest {

	private static final String CHAT = raw("req-chat", "chat", "chat_request", "{\"query\":\"hello\"}");
	private static final String OTHER_CHAT = raw("req-chat-2", "chat", "chat_request", "{\"query\":\"second\"}");
	private static final String SHELL = raw("req-shell", "tool", "tool_invoke", "{\"command\":\"ls\"}");
	private static final String HIL = raw("req-hil", "chat", "tool_approval_response", "{\"approved\":true}");

	private AuthRejectionResendGate gate;

	private static String raw(String reqId, String kind, String action, String data) {
		return "{\"kind\":\"" + kind + "\",\"action\":\"" + action + "\",\"reqId\":\"" + reqId + "\",\"data\":" + data + "}";
	}

	private Outcome reject(String reqId, String rawMessage) {
		return gate.onRejected(reqId, rawMessage, AuthRejectedRequest.of(rawMessage));
	}

	@BeforeEach
	void setUp() {
		gate = new AuthRejectionResendGate();
	}

	@Test
	void rejectedRequestIsResentExactlyOnceAfterReauth() {
		assertEquals(Outcome.RESEND_AFTER_REAUTH, reject("req-chat", CHAT));
		assertNull(gate.takeForResend(), "재인증 전에는 보내지 않는다");

		gate.onReauthenticated();
		Held held = gate.takeForResend();

		assertNotNull(held);
		assertEquals("req-chat", held.getReqId());
		assertEquals(CHAT, held.getRawMessage());
		assertEquals("hello", held.getRequest().getPromptText());
		gate.onReauthenticated();
		assertNull(gate.takeForResend(), "한 번만 보낸다");
	}

	@Test
	void secondRejectionOfResentRequestStops() {
		reject("req-chat", CHAT);
		gate.onReauthenticated();
		gate.takeForResend();

		assertEquals(Outcome.NOT_SENT, reject("req-chat", CHAT));
		gate.onReauthenticated();
		assertNull(gate.takeForResend());
	}

	@Test
	void hilResponseIsNotResent() {
		assertEquals(Outcome.NOT_SENT, reject("req-hil", HIL));
		gate.onReauthenticated();
		assertNull(gate.takeForResend());
	}

	@Test
	void connectionClosedBeforeResendDropsHeldRequest() {
		reject("req-chat", CHAT);

		Held abandoned = gate.abandon();

		assertNotNull(abandoned, "보류 요청은 알림·입력 복원 대상으로 돌려준다");
		assertEquals("req-chat", abandoned.getReqId());
		gate.onReauthenticated();
		assertNull(gate.takeForResend(), "연결이 끊긴 뒤에는 보내지 않는다");
		assertNull(gate.abandon());
	}

	@Test
	void reauthFailureDropsHeldRequest() {
		reject("req-shell", SHELL);

		assertEquals("req-shell", gate.abandon().getReqId());
		gate.onReauthenticated();
		assertNull(gate.takeForResend());
	}

	@Test
	void shellCommandIsResentOnce() {
		assertEquals(Outcome.RESEND_AFTER_REAUTH, reject("req-shell", SHELL));
		gate.onReauthenticated();
		assertEquals(SHELL, gate.takeForResend().getRawMessage());
	}

	@Test
	void onlyOneRejectedRequestIsHeld() {
		reject("req-chat", CHAT);

		assertEquals(Outcome.NOT_SENT, reject("req-chat-2", OTHER_CHAT));
		assertEquals(Outcome.RESEND_AFTER_REAUTH, reject("req-chat", CHAT), "같은 요청의 중복 거부는 보류 유지");
		gate.onReauthenticated();
		assertEquals("req-chat", gate.takeForResend().getReqId());
		assertNull(gate.takeForResend());
	}

	@Test
	void midTurnInputReturnsToQueueAndBackgroundIsIgnored() {
		String midTurn = raw("req-mid", "chat", "chat_request", "{\"query\":\"q\",\"midTurnInject\":true}");
		String loopList = raw("req-loop", "loop", "loop_list", "{}");

		assertEquals(Outcome.RETURN_TO_QUEUE, reject("req-mid", midTurn));
		assertEquals(Outcome.IGNORE, reject("req-loop", loopList));
		gate.onReauthenticated();
		assertNull(gate.takeForResend());
	}

	@Test
	void resentRequestInFlightIsNotResentAfterClose() {
		reject("req-chat", CHAT);
		gate.onReauthenticated();
		gate.takeForResend();

		assertNull(gate.abandon(), "이미 보낸 요청은 끊김 뒤 실행 여부를 알 수 없으므로 다시 보내지도 돌려주지도 않는다");
		assertEquals(Outcome.RESEND_AFTER_REAUTH, reject("req-chat", CHAT), "끊김으로 이력이 지워진 뒤 새 연결의 거부는 새 건으로 본다");
	}
}
