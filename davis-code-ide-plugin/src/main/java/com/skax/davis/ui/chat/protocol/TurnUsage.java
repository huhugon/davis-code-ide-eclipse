package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * 대화 턴 한도 사용량 — stream_end 의 turnUsage. 한도가 무제한이면 런타임이 객체를 생략한다.
 *
 * <p>ignoreUnknown: TokenUsage 와 같은 이유 — 런타임이 필드를 더해도 구 IDE 는 무시한다.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class TurnUsage {

    @JsonProperty("turnCount")
    private Integer turnCount;

    @JsonProperty("maxTurns")
    private Integer maxTurns;

    public TurnUsage() {
    }

    public Integer getTurnCount() {
        return turnCount;
    }

    public void setTurnCount(Integer turnCount) {
        this.turnCount = turnCount;
    }

    public Integer getMaxTurns() {
        return maxTurns;
    }

    public void setMaxTurns(Integer maxTurns) {
        this.maxTurns = maxTurns;
    }
}
