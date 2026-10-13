package com.skax.davis.commands;

import java.util.ArrayList;
import java.util.List;

/**
 * 사전 검증 승인 모달의 표시 문구 — SWT/JFace 의존이 없는 순수 로직.
 *
 * <p>다이얼로그는 렌더링만 하도록 문구 구성을 여기로 분리해 단위 테스트 대상으로 둔다
 * ({@code ChatContentView} 는 워크벤치 없이는 로드되지 않는다).
 */
public final class CommandApprovalText {
    public static final String TITLE = "⚠ 명령 확인 필요";
    public static final String DEFAULT_ASK_MESSAGE = "이 명령은 실행 전 확인이 필요합니다.";
    public static final String ENTER_NOTICE =
        "터미널에 붙여넣기만 합니다. 실행은 사용자가 Enter 를 눌러야 합니다.";

    static final String SOURCE_LABEL = "정책 출처";
    static final String SAFETY_CHECK_LABEL = "안전 점검";
    static final String MODE_LABEL = "권한 모드";
    static final String RULE_ID_LABEL = "룰 ID";
    static final String COMMAND_LABEL = "명령어";

    private CommandApprovalText() {
    }

    /** 모달 본문 — Runtime 이 준 사유(`message`). 비어 있으면 기본 문구. */
    public static String reasonMessage(CommandValidationDecision decision) {
        return nonBlank(decision != null ? decision.getMessage() : null, DEFAULT_ASK_MESSAGE);
    }

    /**
     * 사유의 출처 표시 줄들 — 첫 줄은 항상 {@code 정책 출처}, 나머지는 있는 것만.
     *
     * <p>ADR-012 §결정 2 의 {@code reason} 을 그대로 노출해 사용자가 "왜 물어보는지"와
     * "admin 에서 풀 수 있는 것인지"를 판단할 수 있게 한다.
     */
    public static List<String> sourceLines(CommandValidationDecision decision) {
        List<String> lines = new ArrayList<>();
        if (decision == null) {
            return lines;
        }
        CommandDecisionReason reason = decision.getReason();
        lines.add(SOURCE_LABEL + ": " + decision.getSource());
        if (reason != null) {
            addIfPresent(lines, SAFETY_CHECK_LABEL, reason.getSafetyCheck());
            addIfPresent(lines, MODE_LABEL, reason.getMode());
            CommandRuleRef rule = reason.getRule();
            if (rule != null) {
                addIfPresent(lines, RULE_ID_LABEL, rule.getRuleId());
            }
        }
        return lines;
    }

    /** {@code MessageDialog} 처럼 한 덩어리 문자열만 받는 자리를 위한 평문 조합. */
    public static String plainMessage(String command, CommandValidationDecision decision) {
        StringBuilder sb = new StringBuilder(reasonMessage(decision));
        List<String> lines = sourceLines(decision);
        if (!lines.isEmpty()) {
            sb.append("\n\n").append(String.join("\n", lines));
        }
        sb.append("\n\n").append(COMMAND_LABEL).append(": ").append(command != null ? command : "");
        sb.append("\n\n").append(ENTER_NOTICE);
        return sb.toString();
    }

    private static void addIfPresent(List<String> lines, String label, String value) {
        if (value != null && !value.trim().isEmpty()) {
            lines.add(label + ": " + value);
        }
    }

    private static String nonBlank(String value, String fallback) {
        return value != null && !value.trim().isEmpty() ? value : fallback;
    }
}
