package com.skax.davis.ui.chat.protocol;

/**
 * 턴 도중 입력(ADR-071)의 클라이언트 측 판단 — 순수 로직 (static 로거 금지, AGENTS.md 함정 11).
 */
public final class MidTurnInputPolicy {

	public static final String REASON_COMMAND_DURING_TURN = "command_during_turn";
	public static final String REASON_NOT_OWNER = "not_owner";
	public static final String REASON_QUEUE_FULL = "queue_full";

	private MidTurnInputPolicy() {
	}

	/**
	 * 기능이 있고 슬래시 명령이 아니면 즉시 전송한다. 슬래시 명령은 서버도 거부하므로
	 * 클라이언트가 먼저 걸러 기존처럼 로컬 대기열에 두었다가 턴 종료 뒤 보낸다.
	 */
	public static boolean shouldSendImmediately(boolean featureSupported, String wire) {
		return featureSupported && wire != null && !wire.trim().startsWith("/");
	}

	/** 거부 reason 별 안내 문구. 조용히 대기해야 하는 reason(not_owner)·미지 reason 은 null. */
	public static String rejectionNotice(String reason) {
		if (REASON_COMMAND_DURING_TURN.equals(reason)) {
			return "명령은 턴이 끝난 뒤 실행됩니다";
		}
		if (REASON_QUEUE_FULL.equals(reason)) {
			return "대기 입력이 많아 턴이 끝난 뒤 보냅니다";
		}
		return null;
	}
}
