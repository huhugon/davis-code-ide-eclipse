package com.skax.davis.ui.chat.protocol.external;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import com.skax.davis.ui.chat.protocol.external.ExternalChatResult.DiffSummary;

/**
 * DC-810 — {@code applyProposedDiff} 결과. 외부 플러그인은
 * {@value com.skax.davis.ui.chat.bridge.ExternalChatBridge#TOPIC_APPLY_RESPONSE}
 * IEventBroker 토픽의 result property 로 수신하며 {@code requestId} + {@code diffId} 로
 * 자신이 보낸 적용 요청과 매칭한다.
 *
 * <p>Runtime(DC-809) chat/apply_proposed_diff 응답형태와 정합:
 * {@code {status: ok|conflict|error, appliedDiff?, error?}}.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2.A</p>
 *
 * @since 3.3.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ExternalApplyResult {

	/** 정상 적용. */
	public static final String STATUS_OK = "ok";
	/** 동시 편집/snapshot 불일치 등으로 적용 불가. */
	public static final String STATUS_CONFLICT = "conflict";
	/** 그 외 실패. */
	public static final String STATUS_ERROR = "error";

	private final String requestId;
	private final String diffId;
	private final String status;
	private final DiffSummary appliedDiff;
	private final String error;

	private ExternalApplyResult(Builder b) {
		this.requestId = b.requestId;
		this.diffId = b.diffId;
		this.status = b.status;
		this.appliedDiff = b.appliedDiff;
		this.error = b.error;
	}

	@JsonProperty("requestId")
	public String getRequestId() { return requestId; }

	@JsonProperty("diffId")
	public String getDiffId() { return diffId; }

	@JsonProperty("status")
	public String getStatus() { return status; }

	/** status='ok' 시 적용된 변경 요약. */
	@JsonProperty("appliedDiff")
	public DiffSummary getAppliedDiff() { return appliedDiff; }

	/**
	 * status='conflict'|'error' 시 사유 코드.
	 * 'hash_mismatch' | 'snapshot_unavailable' | 'turn_already_finalized'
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
		private DiffSummary appliedDiff;
		private String error;

		public Builder requestId(String v) { this.requestId = v; return this; }
		public Builder diffId(String v) { this.diffId = v; return this; }
		public Builder status(String v) { this.status = v; return this; }
		public Builder appliedDiff(DiffSummary v) { this.appliedDiff = v; return this; }
		public Builder error(String v) { this.error = v; return this; }

		public ExternalApplyResult build() {
			return new ExternalApplyResult(this);
		}
	}
}
