package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.Collections;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Runtime 골든 픽스처 hil.interrupt_expired.s2c.json · error.interrupt_not_pending.s2c.json 형태.
 * 클라이언트 픽스처 사본에는 아직 없으므로 시험 안에 직접 만든다(동기화 PR 의 계약 시험이 같은 경로를 탄다).
 */
class MessageFactoryInterruptExpiredTest {

	private static final String EXPIRED = "{\"action\":\"interrupt_expired\",\"chatId\":\"chat-fixture-0001\","
			+ "\"data\":{\"interruptIds\":[\"req-tool-approval-fixture\"],\"message\":\"\","
			+ "\"messageType\":\"interrupt_expired\",\"reason\":\"timeout\",\"streamRole\":null,\"taskId\":null},"
			+ "\"kind\":\"chat\",\"replyTo\":null,\"streamId\":null,\"timestamp\":\"2026-01-01T00:00:00Z\"}";

	private static final String NOT_PENDING = "{\"action\":\"error\",\"chatId\":\"chat-fixture-0001\","
			+ "\"data\":{\"code\":\"INTERRUPT_NOT_PENDING\",\"details\":null,\"interruptId\":\"req-tool-approval-fixture\","
			+ "\"message\":\"이미 끝난 확인 요청입니다.\",\"reason\":null},"
			+ "\"kind\":\"chat\",\"replyTo\":\"req-fixture-0001\",\"streamId\":null,\"timestamp\":\"2026-01-01T00:00:00Z\"}";

	@Test
	@DisplayName("auth_request 는 client_capabilities 에 interrupt_expired 를 선언한다 — 선언해야 만료 알림이 온다")
	void authRequest_declaresInterruptExpired() {
		java.util.Map<String, Object> data = MessageFactory.authRequestData("key");

		// text_retract — 선언해야 런타임이 철회 뒤 합친 답(검증 촉구 응답 병합)을 보낸다
		assertEquals(java.util.List.of("interrupt_expired", "text_retract"), data.get("client_capabilities"));
		assertEquals("eclipse", data.get("ide_type"));
		assertEquals("license_key", data.get("type"));
	}

	@Test
	@DisplayName("chat/interrupt_expired 는 기본 분기로 버려지지 않고 만료 응답으로 변환된다")
	void interruptExpired_isRouted() {
		MessageFactory.consumeLastIgnoredType();
		ChatResponse response = MessageFactory.toLegacyChatResponse(null, MessageFactory.parse(EXPIRED));

		assertNull(MessageFactory.consumeLastIgnoredType());
		assertNotNull(response);
		assertEquals(ChatResponse.Type.INTERRUPT_EXPIRED, response.getType());
		assertEquals("chat-fixture-0001", response.getChatId());
		assertEquals(Collections.singletonList("req-tool-approval-fixture"), response.getData().get("interruptIds"));
	}

	@Test
	@DisplayName("INTERRUPT_NOT_PENDING 오류는 data.interruptId 를 넘긴다 (details 는 null)")
	void interruptNotPending_keepsInterruptId() {
		ChatResponse response = MessageFactory.toLegacyChatResponse(null, MessageFactory.parse(NOT_PENDING));

		assertEquals(ChatResponse.Type.ERROR, response.getType());
		assertEquals("INTERRUPT_NOT_PENDING", response.getErrorCode());
		assertEquals("req-tool-approval-fixture", response.getData().get("interruptId"));
		assertNull(response.getAdditionalErrorMessage());
	}
}
