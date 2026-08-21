package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Token usage statistics from stream_end message.
 * Maps to Runtime's tokenUsage field (optional, DC-1019).
 */
public class TokenUsage {

    @JsonProperty("contextBreakdown")
    private ContextBreakdown contextBreakdown;

    @JsonProperty("usageWarningLevel")
    private String usageWarningLevel;

    @JsonProperty("effectiveWorkingWindow")
    private Integer effectiveWorkingWindow;

    @JsonProperty("contextLength")
    private Integer contextLength;

    @JsonProperty("contextUsageRatio")
    private Double contextUsageRatio;

    @JsonProperty("inputTokens")
    private Integer inputTokens;

    @JsonProperty("outputTokens")
    private Integer outputTokens;

    @JsonProperty("totalTokens")
    private Integer totalTokens;

    @JsonProperty("lastInputTokens")
    private Integer lastInputTokens;

    @JsonProperty("lastOutputTokens")
    private Integer lastOutputTokens;

    @JsonProperty("llmCallCount")
    private Integer llmCallCount;

    // Constructors
    public TokenUsage() {
    }

    // Getters and setters
    public ContextBreakdown getContextBreakdown() {
        return contextBreakdown;
    }

    public void setContextBreakdown(ContextBreakdown contextBreakdown) {
        this.contextBreakdown = contextBreakdown;
    }

    public String getUsageWarningLevel() {
        return usageWarningLevel;
    }

    public void setUsageWarningLevel(String usageWarningLevel) {
        this.usageWarningLevel = usageWarningLevel;
    }

    public Integer getEffectiveWorkingWindow() {
        return effectiveWorkingWindow;
    }

    public void setEffectiveWorkingWindow(Integer effectiveWorkingWindow) {
        this.effectiveWorkingWindow = effectiveWorkingWindow;
    }

    public Integer getContextLength() {
        return contextLength;
    }

    public void setContextLength(Integer contextLength) {
        this.contextLength = contextLength;
    }

    public Double getContextUsageRatio() {
        return contextUsageRatio;
    }

    public void setContextUsageRatio(Double contextUsageRatio) {
        this.contextUsageRatio = contextUsageRatio;
    }

    public Integer getInputTokens() {
        return inputTokens;
    }

    public void setInputTokens(Integer inputTokens) {
        this.inputTokens = inputTokens;
    }

    public Integer getOutputTokens() {
        return outputTokens;
    }

    public void setOutputTokens(Integer outputTokens) {
        this.outputTokens = outputTokens;
    }

    public Integer getTotalTokens() {
        return totalTokens;
    }

    public void setTotalTokens(Integer totalTokens) {
        this.totalTokens = totalTokens;
    }

    public Integer getLastInputTokens() {
        return lastInputTokens;
    }

    public void setLastInputTokens(Integer lastInputTokens) {
        this.lastInputTokens = lastInputTokens;
    }

    public Integer getLastOutputTokens() {
        return lastOutputTokens;
    }

    public void setLastOutputTokens(Integer lastOutputTokens) {
        this.lastOutputTokens = lastOutputTokens;
    }

    public Integer getLlmCallCount() {
        return llmCallCount;
    }

    public void setLlmCallCount(Integer llmCallCount) {
        this.llmCallCount = llmCallCount;
    }

    /**
     * Enum for usage warning levels.
     */
    public static final class WarningLevel {
        public static final String NORMAL = "normal";
        public static final String CAUTION = "caution";
        public static final String DANGER = "danger";
    }
}
