package com.skax.davis.commands;

/**
 * ADR-011 §3 {@code DecisionReason} 의 wire-format 매핑 (ADR-012 §결정 2).
 *
 * <p>Runtime 의 {@code DecisionReasonResponse}(app/schemas/command.py)와 1:1 대응한다.
 *
 * <p>이 값이 필요한 건 모달 표시만이 아니다. ADR-012 §결정 0 이 정책을 두 Layer 로 나눠 놓았고
 * <b>사용자가 취할 액션이 다르다</b> — {@code rule}/{@code mode}/{@code default} 는 Layer 1
 * (운영 정책, admin 에서 조정 가능)이고 {@code safetyCheck} 는 Layer 2(코드 박제 안전망,
 * 어떤 룰로도 못 풂)다. 사유를 안 보여주면 사용자는 둘을 구분할 수 없다.
 */
public class CommandDecisionReason {
    public static final String TYPE_RULE = "rule";
    public static final String TYPE_MODE = "mode";
    public static final String TYPE_DEFAULT = "default";
    public static final String TYPE_SAFETY_CHECK = "safetyCheck";

    private final String type;
    private final CommandRuleRef rule;
    private final String mode;
    private final String safetyCheck;
    private final String defaultCategory;

    public CommandDecisionReason(String type, CommandRuleRef rule, String mode,
                                 String safetyCheck, String defaultCategory) {
        this.type = type;
        this.rule = rule;
        this.mode = mode;
        this.safetyCheck = safetyCheck;
        this.defaultCategory = defaultCategory;
    }

    /** Runtime 이 보낼 수 있는 {@code reason.type} 인지 — 그 외 값은 응답 자체를 malformed 로 본다. */
    public static boolean isKnownType(String type) {
        return TYPE_RULE.equals(type)
            || TYPE_MODE.equals(type)
            || TYPE_DEFAULT.equals(type)
            || TYPE_SAFETY_CHECK.equals(type);
    }

    /** 검증 자체가 실패했을 때 쓰는 폴백 사유 — VSCode {@code denyFallback()} 과 동일하게 {@code default}. */
    public static CommandDecisionReason ofDefault() {
        return new CommandDecisionReason(TYPE_DEFAULT, null, null, null, null);
    }

    public String getType() {
        return type;
    }

    public CommandRuleRef getRule() {
        return rule;
    }

    public String getMode() {
        return mode;
    }

    public String getSafetyCheck() {
        return safetyCheck;
    }

    public String getDefaultCategory() {
        return defaultCategory;
    }

    /**
     * 승인 모달에 표시할 정책 출처.
     *
     * <p>VSCode {@code ChatViewProvider.approve()} 의 {@code reasonSource} 규칙과 동일하다 —
     * {@code rule} 이면 룰의 source, 그 외에는 {@code type} 자체.
     */
    public String source() {
        if (TYPE_RULE.equals(type) && rule != null
                && rule.getSource() != null && !rule.getSource().trim().isEmpty()) {
            return rule.getSource();
        }
        return type;
    }
}
