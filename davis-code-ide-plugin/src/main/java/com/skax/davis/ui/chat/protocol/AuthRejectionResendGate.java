package com.skax.davis.ui.chat.protocol;

/**
 * 인증 거부된 요청을 재인증 뒤 한 번만 다시 보내도록 관리한다.
 *
 * <p>Runtime 이 인증 게이트에서 거부한 요청은 처리 전에 거부된 것이라 다시 보내도 중복 실행이
 * 아니다. 그래도 범위를 좁힌다:</p>
 * <ul>
 *   <li>보류는 한 건만 — 다른 요청이 또 거부되면 그 요청은 보내지 못한 것으로 처리한다</li>
 *   <li>재인증 성공 뒤(workspace ready)에만, 한 번만 보낸다</li>
 *   <li>다시 보낸 요청이 또 거부되면 멈춘다</li>
 *   <li>재인증 실패·연결 끊김이면 보류 요청을 버린다 ({@link #abandon()} 이 알림 대상을 돌려줌)</li>
 *   <li>에이전트 질문·승인 응답은 다시 보내지 않는다</li>
 * </ul>
 * <p>연결이 끊긴 뒤의 요청은 실행 여부를 알 수 없으므로 이 게이트의 대상이 아니다.</p>
 *
 * <p>로거 등 플랫폼 의존 static 필드를 두지 않는다 — 단위 테스트에서 클래스 초기화가 실패한다.</p>
 */
public final class AuthRejectionResendGate {

	public enum Outcome {
		/** 보류했다 — 재인증 뒤 한 번 다시 보낸다 */
		RESEND_AFTER_REAUTH,
		/** 다시 보내지 않는다 — 보내지 못했다고 알리고 채팅이면 입력을 되돌린다 */
		NOT_SENT,
		/** 응답 중 즉시 전송한 대기열 입력 — 로컬 대기열로 되돌린다 */
		RETURN_TO_QUEUE,
		/** 화면이 스스로 다시 조회하는 요청 — 아무것도 하지 않는다 */
		IGNORE
	}

	/** 보류 중인 거부 요청 */
	public static final class Held {
		private final String reqId;
		private final String rawMessage;
		private final AuthRejectedRequest request;

		private Held(String reqId, String rawMessage, AuthRejectedRequest request) {
			this.reqId = reqId;
			this.rawMessage = rawMessage;
			this.request = request;
		}

		public String getReqId() {
			return reqId;
		}

		public String getRawMessage() {
			return rawMessage;
		}

		public AuthRejectedRequest getRequest() {
			return request;
		}
	}

	private Held held;
	private boolean reauthenticated;
	/** 이미 한 번 다시 보낸 요청의 reqId — 또 거부되면 멈춘다 */
	private String resentReqId;

	/** 인증 거부 응답(replyTo = reqId)을 받았을 때 처리 방식을 정한다. */
	public synchronized Outcome onRejected(String reqId, String rawMessage, AuthRejectedRequest request) {
		switch (request.getHandling()) {
			case MID_TURN_INPUT:
				return Outcome.RETURN_TO_QUEUE;
			case BACKGROUND:
				return Outcome.IGNORE;
			case HIL_RESPONSE:
				return Outcome.NOT_SENT;
			default:
				break;
		}
		if (reqId.equals(resentReqId)) {
			resentReqId = null;
			return Outcome.NOT_SENT;
		}
		if (held == null) {
			held = new Held(reqId, rawMessage, request);
			reauthenticated = false;
			return Outcome.RESEND_AFTER_REAUTH;
		}
		return held.reqId.equals(reqId) ? Outcome.RESEND_AFTER_REAUTH : Outcome.NOT_SENT;
	}

	/** 재인증 성공 — 이후 workspace ready 에서 보류 요청을 꺼낼 수 있다. */
	public synchronized void onReauthenticated() {
		reauthenticated = true;
	}

	/**
	 * 재인증 뒤 workspace ready 에서 호출. 보낼 요청을 한 번만 돌려준다.
	 *
	 * @return 다시 보낼 요청, 없거나 아직 재인증 전이면 null
	 */
	public synchronized Held takeForResend() {
		if (held == null || !reauthenticated) {
			return null;
		}
		Held toSend = held;
		held = null;
		reauthenticated = false;
		resentReqId = toSend.reqId;
		return toSend;
	}

	/**
	 * 재인증 실패·연결 끊김 — 보류 요청을 버리고 이력을 지운다.
	 *
	 * @return 보내지 못한 보류 요청(알림·입력 복원 대상), 없으면 null
	 */
	public synchronized Held abandon() {
		Held dropped = held;
		held = null;
		reauthenticated = false;
		resentReqId = null;
		return dropped;
	}
}
