package com.skax.davis.ui.chat.interrupt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class ExpiredInterruptPolicyTest {

	@Test
	@DisplayName("만료 알림은 현재 대화의 라이브 프레임에만 적용한다 — 히스토리 재생·다른 대화는 무시")
	void applies_onlyToLiveFramesOfCurrentChat() {
		assertTrue(ExpiredInterruptPolicy.applies(false, "chat-1", "chat-1"));
		assertTrue(ExpiredInterruptPolicy.applies(false, "chat-1", null), "chatId 없는 프레임은 카드 쪽 chatId 로 다시 거른다");
		assertFalse(ExpiredInterruptPolicy.applies(true, "chat-1", "chat-1"));
		assertFalse(ExpiredInterruptPolicy.applies(false, "chat-1", "chat-2"));
	}

	@Test
	@DisplayName("interruptIds 는 문자열 목록으로 꺼내고 형식이 다르면 빈 목록")
	void interruptIds_extractsStrings() {
		Map<String, Object> data = new HashMap<>();
		data.put("interruptIds", Arrays.asList("req-1", "", null, "q-1"));
		assertEquals(Arrays.asList("req-1", "q-1"), ExpiredInterruptPolicy.interruptIds(data));
		assertEquals(Collections.emptyList(), ExpiredInterruptPolicy.interruptIds(null));
		assertEquals(Collections.emptyList(),
				ExpiredInterruptPolicy.interruptIds(Collections.singletonMap("interruptIds", "req-1")));
	}

	@Test
	@DisplayName("INTERRUPT_NOT_PENDING 의 data.interruptId 를 꺼낸다 — 다른 오류·null 값은 null")
	void notPendingInterruptId_readsInterruptIdField() {
		Map<String, Object> data = new HashMap<>();
		data.put("details", null);
		data.put("interruptId", "req-1");
		assertEquals("req-1", ExpiredInterruptPolicy.notPendingInterruptId("INTERRUPT_NOT_PENDING", data));
		assertNull(ExpiredInterruptPolicy.notPendingInterruptId("INTERNAL_ERROR", data));
		assertNull(ExpiredInterruptPolicy.notPendingInterruptId("INTERRUPT_NOT_PENDING", null));
		assertNull(ExpiredInterruptPolicy.notPendingInterruptId("INTERRUPT_NOT_PENDING",
				Collections.singletonMap("interruptId", null)), "모든 error 에 생긴 interruptId 키는 대개 null");
	}

	@Test
	@DisplayName("INTERRUPT_NOT_PENDING 은 스트림도 남은 확인 창도 없을 때만 턴을 끝낸다")
	void interruptNotPending_endsTurnOnlyWhenNothingRemains() {
		assertTrue(ExpiredInterruptPolicy.errorEndsTurn("INTERRUPT_NOT_PENDING", false, false, false), "(a) 스트림·창 없음");
		assertFalse(ExpiredInterruptPolicy.errorEndsTurn("INTERRUPT_NOT_PENDING", false, true, false), "(b) 남은 확인 창");
		assertFalse(ExpiredInterruptPolicy.errorEndsTurn("INTERRUPT_NOT_PENDING", true, false, false), "(c) 스트림 진행 중");
		assertTrue(ExpiredInterruptPolicy.errorEndsTurn("INTERNAL_ERROR", true, true, true), "다른 오류는 종전대로");
		assertTrue(ExpiredInterruptPolicy.errorEndsTurn(null, true, true, true));
	}

	@Test
	@DisplayName("시간 초과 직후 답한 경우: 만료 알림을 먼저 받은 요청의 오류는 안내 스트림 전이라도 턴을 끝내지 않는다")
	void interruptNotPending_afterExpiredNotice_keepsTurnForResume() {
		// 순서: 사용자가 카드에 답함(카드·대기 id 사라짐) → interrupt_expired(같은 id) → INTERRUPT_NOT_PENDING
		//      → 안내 stream_start·비종단 end → 재개 stream_start·종단 end.
		// 오류 시점에는 스트림도 남은 창도 없지만 Runtime 이 그 요청을 끝냈다고 알렸으므로 재개 스트림이 온다.
		assertFalse(ExpiredInterruptPolicy.errorEndsTurn("INTERRUPT_NOT_PENDING", false, false, true));
	}
}
