package com.skax.davis.runtime.status;

import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;

/**
 * UI 컴포넌트 간에 공유하는 Runtime 상태/헬스 데이터의 스냅샷.
 */
public class RuntimeHealthSnapshot {

	private final RuntimeStatus status;
	private final String llmProvider;
	private final String llmModel;
	private final String llmError;
	private final String llmStatusMessage;
	private final String llmSetupGuide;
	private final String compatibilityWarning;
	private final String runtimeVersion;

	public RuntimeHealthSnapshot(
		RuntimeStatus status,
		String llmProvider,
		String llmModel,
		String llmError,
		String llmStatusMessage,
		String llmSetupGuide,
		String compatibilityWarning,
		String runtimeVersion
	) {
		this.status = status;
		this.llmProvider = llmProvider;
		this.llmModel = llmModel;
		this.llmError = llmError;
		this.llmStatusMessage = llmStatusMessage;
		this.llmSetupGuide = llmSetupGuide;
		this.compatibilityWarning = compatibilityWarning;
		this.runtimeVersion = runtimeVersion;
	}

	public RuntimeStatus getStatus() {
		return status;
	}

	public String getLlmProvider() {
		return llmProvider;
	}

	public String getLlmModel() {
		return llmModel;
	}

	public String getLlmError() {
		return llmError;
	}

	public String getLlmStatusMessage() {
		return llmStatusMessage;
	}

	public String getLlmSetupGuide() {
		return llmSetupGuide;
	}

	public String getCompatibilityWarning() {
		return compatibilityWarning;
	}

	public String getRuntimeVersion() {
		return runtimeVersion;
	}
}
