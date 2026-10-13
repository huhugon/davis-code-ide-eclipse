package com.skax.davis.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

/**
 * 승인 모달 문구 조립 — ADR-012 §결정 0 의 Layer 구분이 사용자에게 드러나는지 고정한다.
 *
 * <p>사유만 보여주고 출처를 감추면 사용자는 "admin 에 문의하면 풀리는 건지"(Layer 1) 아니면
 * "코드 릴리스 전엔 절대 안 풀리는 건지"(Layer 2)를 구분할 수 없다.
 */
class CommandApprovalTextTest {

    private static CommandValidationDecision ask(CommandDecisionReason reason, String message) {
        return new CommandValidationDecision("ask", reason, message);
    }

    @Test
    void reasonMessageFallsBackWhenRuntimeSentBlank() {
        CommandValidationDecision decision = ask(CommandDecisionReason.ofDefault(), "");

        assertEquals(CommandApprovalText.DEFAULT_ASK_MESSAGE, CommandApprovalText.reasonMessage(decision));
    }

    @Test
    void reasonMessageUsesRuntimeMessageWhenPresent() {
        CommandValidationDecision decision = ask(CommandDecisionReason.ofDefault(), "삭제성 명령입니다.");

        assertEquals("삭제성 명령입니다.", CommandApprovalText.reasonMessage(decision));
    }

    @Test
    void safetyCheckReasonExposesLayer2Source() {
        CommandDecisionReason reason = new CommandDecisionReason(
            CommandDecisionReason.TYPE_SAFETY_CHECK, null, null, "destructive_command", null);

        List<String> lines = CommandApprovalText.sourceLines(ask(reason, "위험한 명령"));

        assertEquals(2, lines.size());
        assertEquals("정책 출처: safetyCheck", lines.get(0));
        assertEquals("안전 점검: destructive_command", lines.get(1));
    }

    @Test
    void ruleReasonShowsRuleSourceAndId() {
        CommandRuleRef rule = new CommandRuleRef("project", "r-42", "run_command=ask");
        CommandDecisionReason reason = new CommandDecisionReason(
            CommandDecisionReason.TYPE_RULE, rule, null, null, null);

        List<String> lines = CommandApprovalText.sourceLines(ask(reason, "확인 필요"));

        // VSCode reasonSource 규칙: rule 이면 type 이 아니라 룰의 source 를 보여준다
        assertEquals("정책 출처: project", lines.get(0));
        assertTrue(lines.contains("룰 ID: r-42"), lines.toString());
    }

    @Test
    void modeReasonShowsPermissionMode() {
        CommandDecisionReason reason = new CommandDecisionReason(
            CommandDecisionReason.TYPE_MODE, null, "plan", null, null);

        List<String> lines = CommandApprovalText.sourceLines(ask(reason, "Plan 모드"));

        assertEquals("정책 출처: mode", lines.get(0));
        assertTrue(lines.contains("권한 모드: plan"), lines.toString());
    }

    @Test
    void blankOptionalFieldsAreOmitted() {
        CommandDecisionReason reason = new CommandDecisionReason(
            CommandDecisionReason.TYPE_DEFAULT, null, "  ", "", null);

        List<String> lines = CommandApprovalText.sourceLines(ask(reason, "기본"));

        assertEquals(1, lines.size());
        assertEquals("정책 출처: default", lines.get(0));
    }

    @Test
    void ruleWithBlankSourceFallsBackToType() {
        CommandRuleRef rule = new CommandRuleRef("   ", null, null);
        CommandDecisionReason reason = new CommandDecisionReason(
            CommandDecisionReason.TYPE_RULE, rule, null, null, null);

        assertEquals(CommandDecisionReason.TYPE_RULE, reason.source());
    }

    @Test
    void plainMessageCarriesReasonSourceCommandAndEnterNotice() {
        CommandDecisionReason reason = new CommandDecisionReason(
            CommandDecisionReason.TYPE_SAFETY_CHECK, null, null, "destructive_command", null);

        String text = CommandApprovalText.plainMessage("rm -rf /tmp/build", ask(reason, "삭제성 명령입니다."));

        assertTrue(text.contains("삭제성 명령입니다."), text);
        assertTrue(text.contains("정책 출처: safetyCheck"), text);
        assertTrue(text.contains("안전 점검: destructive_command"), text);
        assertTrue(text.contains("rm -rf /tmp/build"), text);
        // Enter 안내는 정책의 전제다 — 붙여넣기만 하고 실행은 사용자 몫이라는 계약
        assertTrue(text.contains(CommandApprovalText.ENTER_NOTICE), text);
    }

    @Test
    void knownReasonTypesAreExactlyTheContractFour() {
        assertTrue(CommandDecisionReason.isKnownType("rule"));
        assertTrue(CommandDecisionReason.isKnownType("mode"));
        assertTrue(CommandDecisionReason.isKnownType("default"));
        assertTrue(CommandDecisionReason.isKnownType("safetyCheck"));

        assertFalse(CommandDecisionReason.isKnownType("safety_check"));
        assertFalse(CommandDecisionReason.isKnownType(""));
        assertFalse(CommandDecisionReason.isKnownType(null));
    }
}
