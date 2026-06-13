package com.skax.davis.ui.chat.protocol.external;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * reviewMode='external' 외부 view 의 머지 판정 요청 (적용/거절 단일 입구).
 *
 * <p>DC-813: spec 의 {@code applyProposedDiff} / {@code rejectProposedDiff} 두 API 를
 * {@code decision} 플래그를 가진 단일 입구로 통합한 형태. 외부 플러그인은 동일한
 * payload 구조로 {@code decision} 만 바꿔 적용/거절을 선택한다.</p>
 *
 * <ul>
 *   <li>{@code decision='apply'}  → turn/ack  (turn 변경을 baseline 에 확정)</li>
 *   <li>{@code decision='reject'} → turn/reject (turn snapshot 원본으로 디스크 복원)</li>
 * </ul>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2</p>
 *
 * @since 3.2.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public final class DecideProposedDiffRequest {

	/** {@code decision='apply'} — 확정 (turn/ack). */
	public static final String DECISION_APPLY = "apply";
	/** {@code decision='reject'} — 거절 (turn/reject). */
	public static final String DECISION_REJECT = "reject";

	private String requestId;
	private String diffId;
	private String decision;
	private String expectedAfterHash;
	private String reason;

	public DecideProposedDiffRequest() {
	}

	@JsonProperty("requestId")
	public String getRequestId() { return requestId; }
	public void setRequestId(String v) { this.requestId = v; }

	/**
	 * 대상 ProposedDiff.diffId. {@code decision='reject'} 에서는 생략 가능 —
	 * 생략 시 turn 의 모든 변경 일괄 거절 (spec §3.2.2.B).
	 */
	@JsonProperty("diffId")
	public String getDiffId() { return diffId; }
	public void setDiffId(String v) { this.diffId = v; }

	/** {@link #DECISION_APPLY} | {@link #DECISION_REJECT}. */
	@JsonProperty("decision")
	public String getDecision() { return decision; }
	public void setDecision(String v) { this.decision = v; }

	/**
	 * apply 시 필수 — ProposedDiff.afterHash 와 일치해야 한다 (변조/race 감지).
	 * reject 시 무시.
	 */
	@JsonProperty("expectedAfterHash")
	public String getExpectedAfterHash() { return expectedAfterHash; }
	public void setExpectedAfterHash(String v) { this.expectedAfterHash = v; }

	/** reject 사유 (감사 로그·LLM 후속 컨텍스트 힌트). 선택. */
	@JsonProperty("reason")
	public String getReason() { return reason; }
	public void setReason(String v) { this.reason = v; }

	public boolean isApply() { return DECISION_APPLY.equals(decision); }
	public boolean isReject() { return DECISION_REJECT.equals(decision); }
}
