package com.skax.davis.ui.chat.protocol.external;

import java.util.List;
import java.util.Objects;

import com.fasterxml.jackson.annotation.JsonCreator;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 외부 IDE 플러그인이 davis-code 측에 채팅 요청을 보낼 때 사용하는
 * payload 데이터 모델.
 *
 * <p>정식 사양: docs/conventions/external-ide-integration.md §3.1</p>
 *
 * <p>JSON round-trip 보장을 위해 모든 alias 는 spec 상의 camelCase 필드명을
 * 그대로 사용한다. 모르는 필드는 silent ignore (forward compatibility) 한다.
 * 신규 필드는 RoundTripTest 로 검증한다.</p>
 *
 * @since 3.2.0
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public final class ExternalChatRequest {

	private final String prompt;
	private final List<String> resourcePaths;
	private final Selection selection;
	private final Boolean autoSubmit;
	private final String targetTab;
	private final Boolean autoApplyCodeDiff;
	private final String reviewMode;
	private final String callerTag;

	@JsonCreator
	public ExternalChatRequest(
			@JsonProperty("prompt") String prompt,
			@JsonProperty("resourcePaths") List<String> resourcePaths,
			@JsonProperty("selection") Selection selection,
			@JsonProperty("autoSubmit") Boolean autoSubmit,
			@JsonProperty("targetTab") String targetTab,
			@JsonProperty("autoApplyCodeDiff") Boolean autoApplyCodeDiff,
			@JsonProperty("reviewMode") String reviewMode,
			@JsonProperty("callerTag") String callerTag) {
		this.prompt = prompt;
		this.resourcePaths = resourcePaths == null ? null : List.copyOf(resourcePaths);
		this.selection = selection;
		this.autoSubmit = autoSubmit;
		this.targetTab = targetTab;
		this.autoApplyCodeDiff = autoApplyCodeDiff;
		this.reviewMode = reviewMode;
		this.callerTag = callerTag;
	}

	public String getPrompt() {
		return prompt;
	}

	public List<String> getResourcePaths() {
		return resourcePaths;
	}

	public Selection getSelection() {
		return selection;
	}

	public Boolean getAutoSubmit() {
		return autoSubmit;
	}

	/**
	 * spec default = true.
	 */
	public boolean isAutoSubmitOrDefault() {
		return autoSubmit == null || autoSubmit;
	}

	public String getTargetTab() {
		return targetTab;
	}

	/**
	 * spec default = "active".
	 */
	public String getTargetTabOrDefault() {
		return targetTab == null ? "active" : targetTab;
	}

	public Boolean getAutoApplyCodeDiff() {
		return autoApplyCodeDiff;
	}

	/**
	 * spec default = false.
	 */
	public boolean isAutoApplyCodeDiffOrDefault() {
		return autoApplyCodeDiff != null && autoApplyCodeDiff;
	}

	public String getReviewMode() {
		return reviewMode;
	}

	/**
	 * spec default = "inline".
	 */
	public String getReviewModeOrDefault() {
		return reviewMode == null ? "inline" : reviewMode;
	}

	public String getCallerTag() {
		return callerTag;
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) return true;
		if (!(o instanceof ExternalChatRequest)) return false;
		ExternalChatRequest other = (ExternalChatRequest) o;
		return Objects.equals(prompt, other.prompt)
				&& Objects.equals(resourcePaths, other.resourcePaths)
				&& Objects.equals(selection, other.selection)
				&& Objects.equals(autoSubmit, other.autoSubmit)
				&& Objects.equals(targetTab, other.targetTab)
				&& Objects.equals(autoApplyCodeDiff, other.autoApplyCodeDiff)
				&& Objects.equals(reviewMode, other.reviewMode)
				&& Objects.equals(callerTag, other.callerTag);
	}

	@Override
	public int hashCode() {
		return Objects.hash(prompt, resourcePaths, selection, autoSubmit, targetTab,
				autoApplyCodeDiff, reviewMode, callerTag);
	}

	/**
	 * 에디터 선택 영역. 단건 처리에서 주로 사용.
	 *
	 * <p>spec §3.1 Selection</p>
	 */
	@JsonIgnoreProperties(ignoreUnknown = true)
	public static final class Selection {

		private final String file;
		private final int startLine;
		private final int endLine;
		private final String text;

		@JsonCreator
		public Selection(
				@JsonProperty("file") String file,
				@JsonProperty("startLine") int startLine,
				@JsonProperty("endLine") int endLine,
				@JsonProperty("text") String text) {
			this.file = file;
			this.startLine = startLine;
			this.endLine = endLine;
			this.text = text;
		}

		public String getFile() {
			return file;
		}

		public int getStartLine() {
			return startLine;
		}

		public int getEndLine() {
			return endLine;
		}

		public String getText() {
			return text;
		}

		@Override
		public boolean equals(Object o) {
			if (this == o) return true;
			if (!(o instanceof Selection)) return false;
			Selection other = (Selection) o;
			return startLine == other.startLine
					&& endLine == other.endLine
					&& Objects.equals(file, other.file)
					&& Objects.equals(text, other.text);
		}

		@Override
		public int hashCode() {
			return Objects.hash(file, startLine, endLine, text);
		}
	}
}
