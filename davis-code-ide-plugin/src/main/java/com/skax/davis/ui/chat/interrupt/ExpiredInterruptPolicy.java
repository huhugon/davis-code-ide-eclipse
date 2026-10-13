package com.skax.davis.ui.chat.interrupt;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Runtime 이 응답 없이 끝낸 확인 요청(chat/interrupt_expired, INTERRUPT_NOT_PENDING 오류) 처리 판정.
 * ChatContentView 는 단위 시험에서 띄울 수 없어 판정만 이 순수 클래스에 둔다(static 로거 금지).
 */
public final class ExpiredInterruptPolicy {

	/** 대기 중인 확인 요청이 없는 HIL 응답에 Runtime 이 보내는 오류 코드. */
	public static final String INTERRUPT_NOT_PENDING = "INTERRUPT_NOT_PENDING";

	private ExpiredInterruptPolicy() {
	}

	/**
	 * 만료 알림을 적용하는지 — 히스토리 재생 중 프레임과 다른 대화의 프레임은 무시한다
	 * (다른 확인 요청 프레임과 같은 가드). chatId 가 없는 쪽은 카드의 chatId 로 다시 거른다.
	 */
	public static boolean applies(boolean historyLoading, String currentChatId, String frameChatId) {
		if (historyLoading) {
			return false;
		}
		return isBlank(frameChatId) || isBlank(currentChatId) || currentChatId.equals(frameChatId);
	}

	/** interrupt_expired 의 data.interruptIds — 문자열이 아닌 값·빈 값은 버린다. */
	public static List<String> interruptIds(Map<String, Object> data) {
		Object raw = data != null ? data.get("interruptIds") : null;
		if (!(raw instanceof List)) {
			return Collections.emptyList();
		}
		List<String> ids = new ArrayList<>();
		for (Object id : (List<?>) raw) {
			if (id instanceof String && !((String) id).isEmpty()) {
				ids.add((String) id);
			}
		}
		return ids;
	}

	/**
	 * INTERRUPT_NOT_PENDING 오류의 data.interruptId — 다른 오류거나 없으면 null. 모든 error 에
	 * interruptId 키가 있지만 대개 null 이다(details 는 배포된 웹뷰 호환을 위해 null 로 온다).
	 */
	public static String notPendingInterruptId(String errorCode, Map<String, Object> data) {
		if (!INTERRUPT_NOT_PENDING.equals(errorCode) || data == null) {
			return null;
		}
		Object id = data.get("interruptId");
		return id instanceof String && !((String) id).isEmpty() ? (String) id : null;
	}

	/**
	 * error 프레임이 현재 턴을 끝내는지. 이미 끝난 확인 요청 오류는 실패한 턴이 아니므로
	 * 같은 대화에 진행 중인 스트림도, 남은 확인 창도 없을 때만 진행 표시를 끝낸다
	 * (병렬 확인 중 하나만 만료됐으면 남은 창에 답해 턴이 이어진다).
	 * 시간 초과 직후 답한 경우처럼 Runtime 이 그 요청의 만료를 먼저 알렸으면(interrupt_expired)
	 * 안내·재개 스트림이 곧 이어지므로 오류가 그 스트림보다 먼저 와도 턴을 끝내지 않는다.
	 */
	public static boolean errorEndsTurn(String errorCode, boolean hasActiveStream, boolean hasPendingInterrupts,
			boolean expiredByRuntime) {
		if (!INTERRUPT_NOT_PENDING.equals(errorCode)) {
			return true;
		}
		return !hasActiveStream && !hasPendingInterrupts && !expiredByRuntime;
	}

	private static boolean isBlank(String value) {
		return value == null || value.isEmpty();
	}
}
