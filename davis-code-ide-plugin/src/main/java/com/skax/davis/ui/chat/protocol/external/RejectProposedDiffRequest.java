package com.skax.davis.ui.chat.protocol.external;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * DC-810 — reviewMode='external' 외부 view 의 제안 diff 거절(reject) 요청 payload.
 *
 * <p>Eclipse command {@code com.skax.davis.ui.commands.RejectProposedDiff} 의 payload
 * 파라미터(JSON)로 전달된다. 결과는 비동기로
 * {@value com.skax.davis.ui.chat.bridge.ExternalChatBridge#TOPIC_REJECT_RESPONSE} 토픽에
 * 발행된다.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2.B</p>
 *
 * @since 3.3.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public final class RejectProposedDiffRequest {

	private String requestId;
	private String diffId;
	private String reason;

	public RejectProposedDiffRequest() {
	}

	/** 원 chat request 의 requestId (외부에 노출된 값). */
	@JsonProperty("requestId")
	public String getRequestId() { return requestId; }
	public void setRequestId(String v) { this.requestId = v; }

	/** 거절 대상 ProposedDiff.diffId. 생략 시 turn 의 모든 변경 일괄 거절 (spec §3.2.2.B). */
	@JsonProperty("diffId")
	public String getDiffId() { return diffId; }
	public void setDiffId(String v) { this.diffId = v; }

	/** 거절 사유 (감사 로그·LLM 후속 컨텍스트 힌트). 선택. */
	@JsonProperty("reason")
	public String getReason() { return reason; }
	public void setReason(String v) { this.reason = v; }
}
