package com.skax.davis.ui.chat.protocol.external;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * DC-810 — reviewMode='external' 외부 view 의 제안 diff 적용(apply) 요청 payload.
 *
 * <p>Eclipse command {@code com.skax.davis.ui.commands.ApplyProposedDiff} 의 payload
 * 파라미터(JSON)로 전달된다. 결과는 비동기로
 * {@value com.skax.davis.ui.chat.bridge.ExternalChatBridge#TOPIC_APPLY_RESPONSE} 토픽에
 * 발행된다.</p>
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2.2.A</p>
 *
 * @since 3.3.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
@JsonIgnoreProperties(ignoreUnknown = true)
public final class ApplyProposedDiffRequest {

	private String requestId;
	private String diffId;
	private String expectedAfterHash;

	public ApplyProposedDiffRequest() {
	}

	/** 원 chat request 의 requestId (외부에 노출된 값). */
	@JsonProperty("requestId")
	public String getRequestId() { return requestId; }
	public void setRequestId(String v) { this.requestId = v; }

	/** 적용 대상 ProposedDiff.diffId (필수). */
	@JsonProperty("diffId")
	public String getDiffId() { return diffId; }
	public void setDiffId(String v) { this.diffId = v; }

	/** 적용 후 기대 내용 해시 (ProposedDiff.afterHash). null 이면 Runtime 검증 생략. */
	@JsonProperty("expectedAfterHash")
	public String getExpectedAfterHash() { return expectedAfterHash; }
	public void setExpectedAfterHash(String v) { this.expectedAfterHash = v; }
}
