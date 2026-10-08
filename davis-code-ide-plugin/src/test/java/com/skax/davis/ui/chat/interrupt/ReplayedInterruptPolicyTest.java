package com.skax.davis.ui.chat.interrupt;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * DC-2648: 과거 대화 재생 시 끝난 승인·질문·계획 요청이 다시 활성화되는 문제.
 *
 * 재현: 재생 프레임의 과거 기록 표시(isReplay)를 보지 않고 "불러오는 중" 상태 하나로 과거와 실시간을 가른다.
 * 완료 판정이 재생 시작부터 10초 고정이라 큰 대화는 재생 도중 완료로 처리되고, 그 뒤 과거 요청에 창을 띄운다.
 */
class ReplayedInterruptPolicyTest {

	@Test
	@DisplayName("isReplay 인 요청은 불러오기 상태와 상관없이 끝난 기록이다")
	void isReplayed_replayFlagWinsRegardlessOfLoading() {
		Map<String, Object> data = new HashMap<>();
		data.put("requestId", "req-old");
		data.put("isReplay", Boolean.TRUE);
		assertTrue(ReplayedInterruptPolicy.isReplayed(false, data));
		assertTrue(ReplayedInterruptPolicy.isReplayed(true, data));
	}

	@Test
	@DisplayName("표시 없는 요청은 불러오는 중에 받았을 때만 끝난 기록으로 본다 (구 Runtime 재생)")
	void isReplayed_unmarkedOnlyWhileLoading() {
		Map<String, Object> live = Collections.singletonMap("requestId", "req-live");
		assertFalse(ReplayedInterruptPolicy.isReplayed(false, live));
		assertTrue(ReplayedInterruptPolicy.isReplayed(true, live));
		assertFalse(ReplayedInterruptPolicy.isReplayed(false, null));
		assertFalse(ReplayedInterruptPolicy.isReplayed(false, Collections.singletonMap("isReplay", "true")),
				"문자열 \"true\" 는 표시로 보지 않는다");
	}

	@Test
	@DisplayName("불러오기 완료는 마지막 프레임 뒤 대기 시간이 지나야 판정한다 — 재생 시작 기준이 아니다")
	void idleRemainingMs_measuresFromLastFrame() {
		long idle = 10_000;
		// 재생 시작 30초 뒤라도 1초 전에 프레임이 왔으면 9초 더 기다린다
		assertEquals(9_000, ReplayedInterruptPolicy.idleRemainingMs(29_000, 30_000, idle));
		assertEquals(0, ReplayedInterruptPolicy.idleRemainingMs(20_000, 30_000, idle));
		assertEquals(0, ReplayedInterruptPolicy.idleRemainingMs(10_000, 30_000, idle));
	}
}
