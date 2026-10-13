package com.skax.davis.runtime.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.commands.RunAndSendTracker;

/**
 * 관리 서버 연결 실패(auth_request 응답 invalid + AUTH_SERVER_UNAVAILABLE) 뒤 인증 재요청 예약.
 *
 * <p>일시 장애(절전 해제·Wi-Fi 재연결 등)는 연결을 유지한 채 5·10·20·30초, 이후 30초마다
 * auth_request 를 다시 보낸다. 런타임이 요청 하나에 최대 30초를 재시도에 쓰므로 한 주기는 35~60초다.
 * 장애가 얼마나 갈지 모르므로 연결이 살아 있는 동안 횟수 제한 없이 계속한다. 응답을 받은 뒤에만
 * 예약하므로 요청이 겹치지 않는다. 키 거부 같은 확정 실패에는 쓰지 않는다.</p>
 *
 * <p>스레드: 예약 콜백은 스케줄러 스레드에서 실행된다. 화면 갱신은 호출자가 display thread 로
 * 넘긴다. SWT 비의존 — 단위 테스트 seam.</p>
 */
public final class AuthServerRetry {

	private static final long[] DELAYS_MS = { 5_000L, 10_000L, 20_000L, 30_000L };
	private static final ObjectMapper JSON = new ObjectMapper();

	/** 인증 대기 중 보내지 않은 요청을 알리는 문구. */
	public static final String NOT_SENT_NOTICE =
		"관리 서버 인증 대기 중이라 요청을 보내지 않았습니다. 연결되면 다시 보내 주세요.";

	private final RunAndSendTracker.Scheduler scheduler;
	private final Runnable sendAuthRequest;
	private RunAndSendTracker.Cancellable pending;
	private int attempts;
	private boolean waiting;

	/**
	 * @param scheduler       지연 실행 예약기
	 * @param sendAuthRequest 예약 시각에 auth_request 를 보내는 동작 (연결 여부는 이 동작이 확인한다)
	 */
	public AuthServerRetry(RunAndSendTracker.Scheduler scheduler, Runnable sendAuthRequest) {
		this.scheduler = scheduler;
		this.sendAuthRequest = sendAuthRequest;
	}

	/** n번째(1부터) 재요청까지 기다리는 시간. */
	public static long delayMs(int attempt) {
		int index = Math.min(Math.max(attempt, 1), DELAYS_MS.length) - 1;
		return DELAYS_MS[index];
	}

	/**
	 * 관리 서버 연결 실패 응답을 받았다 — 다음 재요청을 예약하고 인증 대기 상태로 둔다.
	 *
	 * @return 예약한 대기 시간(ms)
	 */
	public synchronized long onServerUnavailable() {
		cancelPending();
		attempts++;
		long delay = delayMs(attempts);
		waiting = true;
		pending = scheduler.schedule(this::fire, delay);
		return delay;
	}

	/**
	 * 인증 반려(AUTH_REQUIRED·invalid·expired)를 받았을 때 바로 auth_request 를 보내 재인증할지.
	 * 대기 중이면 false — 재요청은 예약해 둔 것이 맡고, 재인증 시도 횟수에도 넣지 않는다
	 * (넣으면 3회째에 인증 실패 대화상자·설정 창이 뜬다).
	 */
	public synchronized boolean shouldReauthenticateOnRejection() {
		return !waiting;
	}

	/**
	 * 인증 대기 중 이 원문을 보내지 말아야 하는지. auth 외 요청은 런타임이 AUTH_REQUIRED 로 반려하고,
	 * 그 응답이 재인증을 따로 시작해 대기 중 재요청과 겹친다.
	 */
	public static boolean blocksOutbound(boolean waiting, String rawMessage) {
		if (!waiting) {
			return false;
		}
		try {
			JsonNode kind = JSON.readTree(rawMessage).get("kind");
			return kind == null || !"auth".equals(kind.asText());
		} catch (Exception e) {
			return true;
		}
	}

	/** 인증 대기 중인지. 상태 표시가 이 값으로 "인증 대기"를 보인다. */
	public synchronized boolean isWaiting() {
		return waiting;
	}

	/**
	 * 인증 성공·연결 끊김·뷰 dispose 때 예약을 취소하고 대기를 끝낸다.
	 *
	 * @return 대기 중이었으면 true (호출자가 상태 표시를 다시 그린다)
	 */
	public synchronized boolean clear() {
		boolean wasWaiting = waiting;
		cancelPending();
		waiting = false;
		attempts = 0;
		return wasWaiting;
	}

	private void fire() {
		synchronized (this) {
			if (!waiting || pending == null) {
				return;
			}
			pending = null;
		}
		// 대기 표시는 다음 응답이 올 때까지 유지한다
		sendAuthRequest.run();
	}

	private void cancelPending() {
		if (pending != null) {
			pending.cancel();
			pending = null;
		}
	}
}
