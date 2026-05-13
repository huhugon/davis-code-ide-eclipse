package com.skax.davis.ui.chat.protocol.external;

import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * sendToChat 호출의 최종 결과 페이로드. 외부 플러그인은
 * {@code davis/chat/response} IEventBroker 토픽에서 result property 로 수신한다.
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2</p>
 *
 * <p>SP#18 단건 시나리오 (§5.1) 에서는 appliedDiffs / proposedDiffs / failedDiffs
 * 는 사용하지 않는다 (사용자가 ChatView 내장 Diff 에디터로 검토). content,
 * status, requestId, durationMs 만 채워진다. 본 클래스는 spec 의 모든 필드를
 * 미리 정의해 두어 후속 §5.2 (DC-614 Headless Auto-Apply) 에서 동일 클래스를
 * 그대로 확장 사용한다.</p>
 *
 * @since 3.2.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ExternalChatResult {

	private final String requestId;
	private final String tabId;
	private final String status;
	private final String content;
	private final List<DiffSummary> appliedDiffs;
	private final List<ProposedDiff> proposedDiffs;
	private final Boolean partial;
	private final List<FailedDiff> failedDiffs;
	private final Long durationMs;
	private final String error;

	private ExternalChatResult(Builder b) {
		this.requestId = b.requestId;
		this.tabId = b.tabId;
		this.status = b.status;
		this.content = b.content;
		this.appliedDiffs = b.appliedDiffs == null ? null : List.copyOf(b.appliedDiffs);
		this.proposedDiffs = b.proposedDiffs == null ? null : List.copyOf(b.proposedDiffs);
		this.partial = b.partial;
		this.failedDiffs = b.failedDiffs == null ? null : List.copyOf(b.failedDiffs);
		this.durationMs = b.durationMs;
		this.error = b.error;
	}

	@JsonProperty("requestId")
	public String getRequestId() { return requestId; }

	@JsonProperty("tabId")
	public String getTabId() { return tabId; }

	@JsonProperty("status")
	public String getStatus() { return status; }

	@JsonProperty("content")
	public String getContent() { return content; }

	@JsonProperty("appliedDiffs")
	public List<DiffSummary> getAppliedDiffs() { return appliedDiffs; }

	@JsonProperty("proposedDiffs")
	public List<ProposedDiff> getProposedDiffs() { return proposedDiffs; }

	@JsonProperty("partial")
	public Boolean getPartial() { return partial; }

	@JsonProperty("failedDiffs")
	public List<FailedDiff> getFailedDiffs() { return failedDiffs; }

	@JsonProperty("durationMs")
	public Long getDurationMs() { return durationMs; }

	@JsonProperty("error")
	public String getError() { return error; }

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {
		private String requestId;
		private String tabId;
		private String status;
		private String content;
		private List<DiffSummary> appliedDiffs;
		private List<ProposedDiff> proposedDiffs;
		private Boolean partial;
		private List<FailedDiff> failedDiffs;
		private Long durationMs;
		private String error;

		public Builder requestId(String v) { this.requestId = v; return this; }
		public Builder tabId(String v) { this.tabId = v; return this; }
		public Builder status(String v) { this.status = v; return this; }
		public Builder content(String v) { this.content = v; return this; }
		public Builder appliedDiffs(List<DiffSummary> v) { this.appliedDiffs = v; return this; }
		public Builder proposedDiffs(List<ProposedDiff> v) { this.proposedDiffs = v; return this; }
		public Builder partial(Boolean v) { this.partial = v; return this; }
		public Builder failedDiffs(List<FailedDiff> v) { this.failedDiffs = v; return this; }
		public Builder durationMs(Long v) { this.durationMs = v; return this; }
		public Builder error(String v) { this.error = v; return this; }

		public ExternalChatResult build() {
			Objects.requireNonNull(requestId, "requestId is required");
			Objects.requireNonNull(status, "status is required");
			return new ExternalChatResult(this);
		}
	}

	/**
	 * spec §3.2 DiffSummary
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public static final class DiffSummary {
		private final String path;
		private final String changeKind;
		private final Integer hunks;

		public DiffSummary(String path, String changeKind, Integer hunks) {
			this.path = path;
			this.changeKind = changeKind;
			this.hunks = hunks;
		}

		@JsonProperty("path")
		public String getPath() { return path; }

		@JsonProperty("changeKind")
		public String getChangeKind() { return changeKind; }

		@JsonProperty("hunks")
		public Integer getHunks() { return hunks; }
	}

	/**
	 * spec §3.2 FailedDiff
	 */
	@JsonInclude(JsonInclude.Include.NON_NULL)
	public static final class FailedDiff {
		private final String path;
		private final String reason;
		private final String message;

		public FailedDiff(String path, String reason, String message) {
			this.path = path;
			this.reason = reason;
			this.message = message;
		}

		@JsonProperty("path")
		public String getPath() { return path; }

		@JsonProperty("reason")
		public String getReason() { return reason; }

		@JsonProperty("message")
		public String getMessage() { return message; }
	}
}
