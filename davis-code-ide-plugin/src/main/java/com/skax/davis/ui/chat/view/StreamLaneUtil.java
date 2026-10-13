package com.skax.davis.ui.chat.view;

import com.skax.davis.ui.chat.protocol.ChatResponse;

/** DC-836: Runtime / VS Code 와 동일한 서브 lane 판별 (taskId 우선, streamRole=sub). */
public final class StreamLaneUtil {

	private StreamLaneUtil() {
	}

	public static boolean isSubStreamLane(ChatResponse chatResponse) {
		if (chatResponse == null) {
			return false;
		}
		String taskId = chatResponse.getTaskId();
		if (taskId != null && !taskId.isEmpty()) {
			return true;
		}
		String role = chatResponse.getStreamRole();
		return role != null && "sub".equalsIgnoreCase(role.trim());
	}

	// ── 인터리브 스트림(외부 lane) 판별 — 세션 루프 (ADR-039) ──────────────
	// Runtime 은 루프 합성 턴을 현재 스트림이 아직 열려 있는 동안 인터리브해 발신할 수
	// 있다 (예: 사용자 턴의 마지막 세그먼트가 끝나기 전에 반복 1 턴의 stream_start 가
	// 먼저 도착). Eclipse 의 스트리밍 상태는 단일 current 라, 이런 스트림을 current 로
	// 받으면 버퍼 오염·조기 finalize·확정 커서 역전이 생긴다. current 는 유지하고 외부
	// lane 으로 분리 수집한다.
	// VSCode 도 단일 current 스트림 모델이지만(스트림별 버퍼 없음) 메시지 배열 tail-append
	// 라 경계 겹침을 버블 병합 정도로 흡수한다. Eclipse 는 누적 버퍼+확정 커서가 남의
	// 스트림에 물리면 텍스트가 유실되므로 lane 분리가 필요하다 — 동작 목표(텍스트 무유실·
	// 턴별 버블)는 동일, 메커니즘은 플랫폼 적응.

	/**
	 * 새 stream_start 가 외부 lane 인지 — current 스트림이 살아 있는데 다른 reqId 의
	 * 스트림이 시작되는 경우.
	 */
	public static boolean isForeignStreamStart(String replyTo, String newStreamId,
			String currentStreamId, boolean currentStreamActive, String currentReqId) {
		if (replyTo == null || newStreamId == null || newStreamId.isEmpty()) {
			return false;
		}
		if (currentStreamId == null || currentStreamId.isEmpty() || !currentStreamActive) {
			return false;
		}
		return currentReqId != null && !replyTo.equals(currentReqId);
	}

	/**
	 * 청크(TEXT 등)가 외부 lane 소속인지 — replyTo 가 current reqId 와 다른 경우.
	 * (사용자 전송이 current 를 전환한 뒤 남은 이전 스트림의 꼬리도 lazy 로 흡수)
	 */
	public static boolean isForeignChunk(String replyTo, String currentReqId) {
		return replyTo != null && currentReqId != null && !replyTo.equals(currentReqId);
	}

	/**
	 * stream_end 가 외부 lane 종료인지 — 외부 lane 으로 등록됐거나(knownForeign),
	 * replyTo·streamId 가 모두 current 와 어긋나는 경우.
	 */
	public static boolean isForeignStreamEnd(boolean knownForeign, String replyTo,
			String endStreamId, String currentStreamId, String currentReqId) {
		if (knownForeign) {
			return true;
		}
		if (replyTo == null || currentReqId == null || replyTo.equals(currentReqId)) {
			return false;
		}
		// current 스트림이 없거나(사용자 전송으로 전환된 직후) id 가 다른 스트림의 종료
		return currentStreamId == null || currentStreamId.isEmpty()
			|| (endStreamId != null && !endStreamId.equals(currentStreamId));
	}

	/**
	 * Runtime 발신 합성 요청(세션 루프 재주입·종료 알림 턴) 표식 — 표시 계층 숨김 근거.
	 * 마커 문자열 파싱이 아니라 구조화 필드(isMeta, JSONL 재생은 snake_case is_meta)만 본다.
	 */
	public static boolean isMetaChatRequest(java.util.Map<String, Object> data) {
		if (data == null) {
			return false;
		}
		return Boolean.TRUE.equals(data.get("isMeta")) || Boolean.TRUE.equals(data.get("is_meta"));
	}
}
