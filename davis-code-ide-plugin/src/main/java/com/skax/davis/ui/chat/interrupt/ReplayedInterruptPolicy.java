package com.skax.davis.ui.chat.interrupt;

import java.util.Map;

/**
 * DC-2648 — 히스토리 재생으로 받은 확인 요청(승인·질문·계획) 판정과 재생 완료 판정.
 * ChatContentView 는 단위 시험에서 띄울 수 없어 판정만 이 순수 클래스에 둔다(static 로거 금지).
 */
public final class ReplayedInterruptPolicy {

	private ReplayedInterruptPolicy() {
	}

	/**
	 * 끝난 기록으로 볼 확인 요청인지 — 창을 띄우지도 응답하지도 않는다. Runtime 이 재생 프레임에 붙인
	 * data.isReplay 는 불러오기 상태와 상관없이 따른다. 표시가 없어도 불러오는 중에 받았으면(구 Runtime
	 * 재생) 끝난 기록으로 본다 — 대기 중인 요청은 Runtime 이 불러오기 뒤 다시 보내고, 응답이 오지 않는
	 * 대기는 Runtime 워치독이 회수한다. 거부·취소를 보내면 끝난 요청은 INTERRUPT_NOT_PENDING 오류가 되고
	 * 대기 중인 요청은 실제로 거부된다.
	 */
	public static boolean isReplayed(boolean historyLoading, Map<String, Object> data) {
		return historyLoading || (data != null && Boolean.TRUE.equals(data.get("isReplay")));
	}

	/**
	 * 재생 완료로 판정하기까지 더 기다릴 시간(ms) — 0 이면 완료. 재생 시작이 아니라 마지막 수신 프레임부터
	 * 잰다 — 고정 시간이면 큰 대화는 재생 도중 완료로 처리돼 그 뒤 프레임이 진행 중인 응답처럼 보인다.
	 */
	public static long idleRemainingMs(long lastFrameAtMs, long nowMs, long idleMs) {
		return Math.max(0, lastFrameAtMs + idleMs - nowMs);
	}
}
