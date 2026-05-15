package com.skax.davis.ui.chat.protocol.external;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * autoApplyCodeDiff=false + reviewMode='external' 응답에서 외부 플러그인이 davis-code
 * 내장 Diff 에디터에 의존하지 않고 자체 diff/after-source view 를 구현할 수 있도록
 * 제공되는 변경 제안 객체.
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.2 ProposedDiff</p>
 *
 * <p>정본(canonical) = {@link #afterContent}. {@link #unifiedDiff} 는 렌더링 힌트이며
 * afterContent 와 불일치 시 외부 플러그인은 afterContent 를 신뢰한다.</p>
 *
 * <p>{@link #truncated}=true 항목은 외부 view 에서 처리 금지 — applyProposedDiff
 * (snapshot 기반) 또는 ChatView fallback 사용 (spec §3.2.1, §3.2.2).</p>
 *
 * @since 3.2.0
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public final class ProposedDiff {

	private final String path;
	private final String changeKind;
	private final Integer hunks;
	private final String diffId;
	private final String beforeContent;
	private final String afterContent;
	private final String afterHash;
	private final String unifiedDiff;
	private final String language;
	private final Boolean truncated;
	private final String encoding;

	private ProposedDiff(Builder b) {
		this.path = b.path;
		this.changeKind = b.changeKind;
		this.hunks = b.hunks;
		this.diffId = b.diffId;
		this.beforeContent = b.beforeContent;
		this.afterContent = b.afterContent;
		this.afterHash = b.afterHash;
		this.unifiedDiff = b.unifiedDiff;
		this.language = b.language;
		this.truncated = b.truncated;
		this.encoding = b.encoding;
	}

	@JsonProperty("path")
	public String getPath() { return path; }

	@JsonProperty("changeKind")
	public String getChangeKind() { return changeKind; }

	@JsonProperty("hunks")
	public Integer getHunks() { return hunks; }

	@JsonProperty("diffId")
	public String getDiffId() { return diffId; }

	@JsonProperty("beforeContent")
	public String getBeforeContent() { return beforeContent; }

	@JsonProperty("afterContent")
	public String getAfterContent() { return afterContent; }

	@JsonProperty("afterHash")
	public String getAfterHash() { return afterHash; }

	@JsonProperty("unifiedDiff")
	public String getUnifiedDiff() { return unifiedDiff; }

	@JsonProperty("language")
	public String getLanguage() { return language; }

	@JsonProperty("truncated")
	public Boolean getTruncated() { return truncated; }

	@JsonProperty("encoding")
	public String getEncoding() { return encoding; }

	public static Builder builder() {
		return new Builder();
	}

	public static final class Builder {
		private String path;
		private String changeKind;
		private Integer hunks;
		private String diffId;
		private String beforeContent;
		private String afterContent;
		private String afterHash;
		private String unifiedDiff;
		private String language;
		private Boolean truncated;
		private String encoding;

		public Builder path(String v) { this.path = v; return this; }
		public Builder changeKind(String v) { this.changeKind = v; return this; }
		public Builder hunks(Integer v) { this.hunks = v; return this; }
		public Builder diffId(String v) { this.diffId = v; return this; }
		public Builder beforeContent(String v) { this.beforeContent = v; return this; }
		public Builder afterContent(String v) { this.afterContent = v; return this; }
		public Builder afterHash(String v) { this.afterHash = v; return this; }
		public Builder unifiedDiff(String v) { this.unifiedDiff = v; return this; }
		public Builder language(String v) { this.language = v; return this; }
		public Builder truncated(Boolean v) { this.truncated = v; return this; }
		public Builder encoding(String v) { this.encoding = v; return this; }

		public ProposedDiff build() {
			return new ProposedDiff(this);
		}
	}
}
