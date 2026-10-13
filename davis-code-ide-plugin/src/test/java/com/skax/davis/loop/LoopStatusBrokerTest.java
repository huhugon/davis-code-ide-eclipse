package com.skax.davis.loop;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LoopStatusBroker 상태 반영·broadcast 단위 테스트 (ADR-039).
 *
 * <p>broker 는 workbench 전역 singleton 이므로 각 테스트가 replaceAll 로 상태를 초기화한다.
 * 리스너는 테스트 종료 시 반드시 해제한다 (테스트 간 오염 방지).</p>
 */
@DisplayName("LoopStatusBroker")
class LoopStatusBrokerTest {

	private static Map<String, Object> loop(String loopId, String chatId, String state) {
		Map<String, Object> m = new HashMap<>();
		m.put("loopId", loopId);
		m.put("chatId", chatId);
		m.put("state", state);
		return m;
	}

	@Test
	@DisplayName("isActive — running/waiting 은 활성, 종료 상태 집합은 비활성")
	void testIsActive() {
		assertTrue(LoopStatusBroker.isActive(loop("l1", "c1", "running")));
		assertTrue(LoopStatusBroker.isActive(loop("l1", "c1", "waiting")));
		for (String ended : LoopStatusBroker.ENDED_STATES) {
			assertFalse(LoopStatusBroker.isActive(loop("l1", "c1", ended)));
		}
		assertFalse(LoopStatusBroker.isActive(null));
	}

	@Test
	@DisplayName("replaceAll — 목록 전체 교체 + listener broadcast (loopId 없는 항목은 버림)")
	void testReplaceAllBroadcasts() {
		LoopStatusBroker broker = LoopStatusBroker.getInstance();
		List<List<Map<String, Object>>> received = new ArrayList<>();
		LoopStatusBroker.Listener listener = received::add;
		broker.addListener(listener); // 등록 즉시 현재 상태 1회 수신
		try {
			List<Map<String, Object>> loops = new ArrayList<>();
			loops.add(loop("l1", "c1", "running"));
			loops.add(new HashMap<>()); // loopId 없음 — 버려져야 함
			broker.replaceAll(loops);

			assertEquals(2, received.size());
			assertEquals(1, received.get(1).size());
			assertEquals("l1", received.get(1).get(0).get("loopId"));
			assertEquals(1, broker.getLoops().size());
		} finally {
			broker.removeListener(listener);
			broker.replaceAll(new ArrayList<>());
		}
	}

	@Test
	@DisplayName("upsert — 동일 loopId 는 교체, 신규는 추가")
	void testUpsert() {
		LoopStatusBroker broker = LoopStatusBroker.getInstance();
		try {
			broker.replaceAll(List.of(loop("l1", "c1", "running")));
			broker.upsert(loop("l1", "c1", "waiting"));
			assertEquals(1, broker.getLoops().size());
			assertEquals("waiting", broker.getLoops().get(0).get("state"));

			broker.upsert(loop("l2", "c1", "running"));
			assertEquals(2, broker.getLoops().size());

			broker.upsert(null); // no-op
			broker.upsert(new HashMap<>()); // loopId 없음 — no-op
			assertEquals(2, broker.getLoops().size());
		} finally {
			broker.replaceAll(new ArrayList<>());
		}
	}

	@Test
	@DisplayName("addListener — 등록 즉시 현재 상태를 전달한다 (늦게 붙은 패널 복원)")
	void testAddListenerPushesCurrentState() {
		LoopStatusBroker broker = LoopStatusBroker.getInstance();
		try {
			broker.replaceAll(List.of(loop("l1", "c1", "waiting")));
			List<List<Map<String, Object>>> received = new ArrayList<>();
			LoopStatusBroker.Listener listener = received::add;
			broker.addListener(listener);
			broker.removeListener(listener);

			assertEquals(1, received.size());
			assertEquals("l1", received.get(0).get(0).get("loopId"));
		} finally {
			broker.replaceAll(new ArrayList<>());
		}
	}

	@Test
	@DisplayName("notifyRejected — 거부 message 를 rejection listener 로 broadcast")
	void testNotifyRejected() {
		LoopStatusBroker broker = LoopStatusBroker.getInstance();
		List<String> messages = new ArrayList<>();
		LoopStatusBroker.RejectionListener listener = messages::add;
		broker.addRejectionListener(listener);
		try {
			broker.notifyRejected("Loop not found: loop-x");
			assertEquals(List.of("Loop not found: loop-x"), messages);
		} finally {
			broker.removeRejectionListener(listener);
		}
	}
}
