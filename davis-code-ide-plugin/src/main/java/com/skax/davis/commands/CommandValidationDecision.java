package com.skax.davis.commands;

/**
 * ADR-012 §결정 2 {@code POST /api/runtime/command/validate} 응답 =
 * Runtime {@code PermissionDecision} 의 wire-format 매핑.
 */
public class CommandValidationDecision {
    private final String decision;
    private final CommandDecisionReason reason;
    private final String message;

    public CommandValidationDecision(String decision, CommandDecisionReason reason, String message) {
        this.decision = decision;
        this.reason = reason != null ? reason : CommandDecisionReason.ofDefault();
        this.message = message != null ? message : "";
    }

    /** 사유 없이 만드는 편의 생성자 — 검증 실패 폴백처럼 Runtime 응답이 없는 자리에서만 쓴다. */
    public CommandValidationDecision(String decision, String message) {
        this(decision, CommandDecisionReason.ofDefault(), message);
    }

    public String getDecision() {
        return decision;
    }

    public CommandDecisionReason getReason() {
        return reason;
    }

    public String getMessage() {
        return message;
    }

    public boolean isAllow() {
        return "allow".equals(decision);
    }

    public boolean isAsk() {
        return "ask".equals(decision);
    }

    public boolean isDeny() {
        return "deny".equals(decision);
    }

    /** 승인 모달에 표시할 정책 출처 — {@link CommandDecisionReason#source()} 위임. */
    public String getSource() {
        return reason.source();
    }

    /** 결정 근거가 룰이면 그 룰 참조, 아니면 null. */
    public CommandRuleRef getRule() {
        return reason.getRule();
    }
}
