package com.skax.davis.commands;

public class CommandValidationDecision {
    private final String decision;
    private final String message;

    public CommandValidationDecision(String decision, String message) {
        this.decision = decision;
        this.message = message != null ? message : "";
    }

    public String getDecision() {
        return decision;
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
}
