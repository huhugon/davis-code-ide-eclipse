package com.skax.davis.ui.chat.protocol.external;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

import com.skax.davis.ui.chat.protocol.external.ExternalChatResult.DiffSummary;

/**
 * {@link DecideProposedDiffRequest} 의 처리 결과. 외부 플러그인은
 * {@code davis/chat/decision} IEventBroker 토픽에서 result property 로 수신하며,
 * {@code requestId} + {@code diffId} 로 자신이 보낸 결정과 매칭한다.
 *
 * <p>DC-813: spec 의 {@code ApplyProposedDiffResult} / {@code RejectProposedDiffResult}
 * 를 통합한 형태. {@code decision} 으로 어느 쪽 결과인지 구분한다.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2</p>
 *
 * @since 3.2.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class DecideProposedDiffResult {

	/** 정상 처리. */
	public static final String STATUS_OK = "ok";
	/** 동시 편집/snapshot 불일치 등으로 적용 불가 (apply 한정). */
	public static final String STATUS_CONFLICT = "conflict";
	/** 그 외 실패. */
	public static final String STATUS_ERROR = "error";

	private final String requestId;
	private final String diffId;
	private final String decision;
	private final String status;
	private final DiffSummary diff;
	private final String error;

	private DecideProposedDiffResult(Builder b) {
		this.requestId = b.requestId;
		this.diffId = b.diffId;
		this.decision = b.decision;
		this.status = b.status;
		this.diff = b.diff;
		this.error = b.error;
	}

	@JsonProperty("requestId")
	public String getRequestId() { return requestId; }

	@JsonProperty("diffId")
	public String getDiffId() { return diffId; }

	@JsonProperty("decision")
	public String getDecision() { return decision; }

	@JsonProperty("status")
	public String getStatus() { return status; }

	/** ok 시 채워짐 — apply 는 적용된 변경, reject 는 복원된 변경 요약. */
	@JsonProperty("diff")
	public DiffSummary getDiff() { return diff; }

	/**
	 * status='conflict'|'error' 시 사유 코드.
	 * 'hash_mismatch' | 'file_modified_externally' | 'snapshot_unavailable'
	 * | 'turn_already_finalized' | 'turn_in_progress' | 'unknown_request' | ...
	 */
	@JsonProperty("error")
	public String getError() { return error; }

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {
		private String requestId;
		private String diffId;
		private String decision;
		private String status;
		private DiffSummary diff;
		private String error;

		public Builder requestId(String v) { this.requestId = v; return this; }
		public Builder diffId(String v) { this.diffId = v; return this; }
		public Builder decision(String v) { this.decision = v; return this; }
		public Builder status(String v) { this.status = v; return this; }
		public Builder diff(DiffSummary v) { this.diff = v; return this; }
		public Builder error(String v) { this.error = v; return this; }

		public DecideProposedDiffResult build() {
			return new DecideProposedDiffResult(this);
		}
	}
}
