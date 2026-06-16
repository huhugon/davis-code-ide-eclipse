package com.skax.davis.ui.chat.protocol.external;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import com.skax.davis.ui.chat.protocol.external.ExternalChatResult.DiffSummary;

/**
 * DC-810 — {@code rejectProposedDiff} 결과. 외부 플러그인은
 * {@value com.skax.davis.ui.chat.bridge.ExternalChatBridge#TOPIC_REJECT_RESPONSE}
 * IEventBroker 토픽의 result property 로 수신하며 {@code requestId} 로 자신이 보낸
 * 거절 요청과 매칭한다.
 *
 * <p>Runtime(DC-809) chat/reject_proposed_diff 응답형태와 정합:
 * {@code {status: ok|error, rejectedDiff?, filesRestored?, error?}}.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2.B</p>
 *
 * @since 3.3.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ExternalRejectResult {

	/** 정상 거절(디스크 원복). */
	public static final String STATUS_OK = "ok";
	/** 실패. */
	public static final String STATUS_ERROR = "error";

	private final String requestId;
	private final String diffId;
	private final String status;
	private final DiffSummary rejectedDiff;
	private final List<String> filesRestored;
	private final String error;

	private ExternalRejectResult(Builder b) {
		this.requestId = b.requestId;
		this.diffId = b.diffId;
		this.status = b.status;
		this.rejectedDiff = b.rejectedDiff;
		this.filesRestored = b.filesRestored;
		this.error = b.error;
	}

	@JsonProperty("requestId")
	public String getRequestId() { return requestId; }

	@JsonProperty("diffId")
	public String getDiffId() { return diffId; }

	@JsonProperty("status")
	public String getStatus() { return status; }

	/** status='ok' 시 거절(복원)된 변경 요약 (diffId 미지정 turn 일괄 거절이면 null). */
	@JsonProperty("rejectedDiff")
	public DiffSummary getRejectedDiff() { return rejectedDiff; }

	/** status='ok' 시 디스크에서 원복된 파일 경로 목록. */
	@JsonProperty("filesRestored")
	public List<String> getFilesRestored() { return filesRestored; }

	/**
	 * status='error' 시 사유 코드.
	 * 'snapshot_unavailable' | 'turn_already_finalized' | 'turn_in_progress'
	 * | 'unknown_diff' | 'invalid_request' | ...
	 */
	@JsonProperty("error")
	public String getError() { return error; }

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {
		private String requestId;
		private String diffId;
		private String status;
		private DiffSummary rejectedDiff;
		private List<String> filesRestored;
		private String error;

		public Builder requestId(String v) { this.requestId = v; return this; }
		public Builder diffId(String v) { this.diffId = v; return this; }
		public Builder status(String v) { this.status = v; return this; }
		public Builder rejectedDiff(DiffSummary v) { this.rejectedDiff = v; return this; }
		public Builder filesRestored(List<String> v) { this.filesRestored = v; return this; }
		public Builder error(String v) { this.error = v; return this; }

		public ExternalRejectResult build() {
			return new ExternalRejectResult(this);
		}
	}
}
