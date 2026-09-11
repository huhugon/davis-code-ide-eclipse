package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Context token breakdown by category.
 * Maps to Runtime's contextBreakdown field (DC-1019).
 *
 * <p>ignoreUnknown: 카테고리는 런타임이 늘려 나가는 축이다. 중첩 모델이 엄격하면
 * 바깥 {@link TokenUsage} 파싱까지 함께 실패한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class ContextBreakdown {

    @JsonProperty("systemPrompt")
    private Integer systemPrompt;

    @JsonProperty("agent")
    private Integer agent;

    @JsonProperty("memory")
    private Integer memory;

    @JsonProperty("skills")
    private Integer skills;

    @JsonProperty("conversation")
    private Integer conversation;

    @JsonProperty("toolResults")
    private Integer toolResults;

    // Constructors
    public ContextBreakdown() {
    }

    // Getters and setters
    public Integer getSystemPrompt() {
        return systemPrompt;
    }

    public void setSystemPrompt(Integer systemPrompt) {
        this.systemPrompt = systemPrompt;
    }

    public Integer getAgent() {
        return agent;
    }

    public void setAgent(Integer agent) {
        this.agent = agent;
    }

    public Integer getMemory() {
        return memory;
    }

    public void setMemory(Integer memory) {
        this.memory = memory;
    }

    public Integer getSkills() {
        return skills;
    }

    public void setSkills(Integer skills) {
        this.skills = skills;
    }

    public Integer getConversation() {
        return conversation;
    }

    public void setConversation(Integer conversation) {
        this.conversation = conversation;
    }

    public Integer getToolResults() {
        return toolResults;
    }

    public void setToolResults(Integer toolResults) {
        this.toolResults = toolResults;
    }

    /**
     * Calculate total tokens from breakdown.
     */
    public int getTotal() {
        int total = 0;
        if (systemPrompt != null) total += systemPrompt;
        if (agent != null) total += agent;
        if (memory != null) total += memory;
        if (skills != null) total += skills;
        if (conversation != null) total += conversation;
        if (toolResults != null) total += toolResults;
        return total;
    }
}
