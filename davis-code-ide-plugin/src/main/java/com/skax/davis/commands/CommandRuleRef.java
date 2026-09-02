package com.skax.davis.commands;

/**
 * ADR-012 §결정 2 의 {@code reason.rule} — 결정 근거가 된 정책 룰 참조.
 *
 * <p>Runtime 의 {@code RuleRefResponse}(app/schemas/command.py)와 1:1 대응한다.
 * wire format 이 snake_case 이므로 파싱은 {@link CommandValidator} 가 담당한다.
 */
public class CommandRuleRef {
    private final String source;
    private final String ruleId;
    private final String ruleContent;

    public CommandRuleRef(String source, String ruleId, String ruleContent) {
        this.source = source;
        this.ruleId = ruleId;
        this.ruleContent = ruleContent;
    }

    /** 룰 출처(ADR-011 §1 multi-source). null 가능. */
    public String getSource() {
        return source;
    }

    public String getRuleId() {
        return ruleId;
    }

    public String getRuleContent() {
        return ruleContent;
    }
}
