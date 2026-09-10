package com.skax.davis.ui.chat.protocol;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * 세션 루프 프로토콜 상수 + 합성 요청(isMeta) 표시 숨김 단위 테스트 (ADR-039).
 *
 * <p>loop c2s wire 형태는 {@code ProtocolFixtureContractTest}(골든 픽스처 대조)가 핀한다.
 * 생성 액션은 없다 — /loop 슬래시(일반 chat 텍스트)·create_loop 도구가 유일한 생성 경로.</p>
 */
@DisplayName("MessageFactory Session Loop")
class MessageFactoryLoopTest {

	@Test
	@DisplayName("loop 상수가 runtime 계약과 일치한다 (kind/actions)")
	void constantsMatchRuntimeContract() {
		assertEquals("loop", MessageKind.LOOP);
		assertEquals("loop_list", LoopAction.LOOP_LIST);
		assertEquals("loop_status", LoopAction.LOOP_STATUS);
		assertEquals("loop_cancel", LoopAction.LOOP_CANCEL);
	}

	// ── 합성 프롬프트(isMeta) chat_request — 변환은 유지, 숨김 판정은 뷰 계층 ──
	// 숨김을 MessageFactory 에서 하면 "보이지 않는 턴 경계"가 사라져 JS 의 같은 턴 버블
	// 재사용(DC-1112)이 루프 턴들을 한 버블로 병합한다. 판정 자체는
	// StreamLaneUtil.isMetaChatRequest 가 담당한다 (StreamLaneUtilForeignStreamTest).

	private static WebSocketMessage chatRequest(Map<String, Object> data) {
		return WebSocketMessage.builder()
			.kind(MessageKind.CHAT)
			.action("chat_request")
			.chatId("chat-1")
			.data(data)
			.build();
	}

	@Test
	@DisplayName("isMeta chat_request 도 변환된다 — 숨김 판정용 data 가 뷰까지 전달")
	void isMetaChatRequestConvertedWithData() {
		Map<String, Object> data = new HashMap<>();
		data.put("query", "루프 재주입 프롬프트");
		data.put("isMeta", Boolean.TRUE);
		ChatResponse resp = MessageFactory.toLegacyChatResponse(null, chatRequest(data));
		assertNotNull(resp);
		assertEquals(ChatResponse.Type.CHAT_REQUEST, resp.getType());
		assertNotNull(resp.getData());
		assertEquals(Boolean.TRUE, resp.getData().get("isMeta"));
	}

	@Test
	@DisplayName("일반 chat_request 는 종전대로 변환된다 (회귀 없음)")
	void nonMetaChatRequestRendered() {
		Map<String, Object> without = new HashMap<>();
		without.put("query", "일반 사용자 메시지");
		ChatResponse legacy = MessageFactory.toLegacyChatResponse(null, chatRequest(without));
		assertNotNull(legacy);
		assertEquals(ChatResponse.Type.CHAT_REQUEST, legacy.getType());
	}
}
