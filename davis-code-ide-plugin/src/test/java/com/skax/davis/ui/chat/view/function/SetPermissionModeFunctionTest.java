package com.skax.davis.ui.chat.view.function;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.view.function.SetPermissionModeFunction.Verdict;

/**
 * 권한 모드 전환의 Java 측 게이트 — 웹뷰가 아닌 곳에서 판정되는 것이 계약이다:
 * 화이트리스트, 관리자 허용(기본 꺼짐), 프로세스(IDE 세션)당 진입 확인.
 */
class SetPermissionModeFunctionTest {

    @Test
    @DisplayName("bypass가 아닌 모드(default/plan/acceptEdits)는 항상 허용된다")
    void nonBypassAlwaysAccepted() {
        for (String mode : new String[] {"default", "plan", "acceptEdits"}) {
            assertEquals(Verdict.ACCEPT, SetPermissionModeFunction.verdict(mode, false, false), mode);
            assertEquals(Verdict.ACCEPT, SetPermissionModeFunction.verdict(mode, true, true), mode);
        }
    }

    @Test
    @DisplayName("알 수 없는 모드는 거부 — Runtime으로 전달하지 않는다")
    void unknownModeRejected() {
        assertEquals(Verdict.REJECT, SetPermissionModeFunction.verdict("danger", true, true));
        assertEquals(Verdict.REJECT, SetPermissionModeFunction.verdict("", true, true));
        assertEquals(Verdict.REJECT, SetPermissionModeFunction.verdict(null, true, true));
        assertEquals(SetPermissionModeFunction.REASON_INVALID_MODE,
            SetPermissionModeFunction.rejectReason("danger", true));
    }

    @Test
    @DisplayName("관리자 허용 없이 bypass는 거부 — Runtime이 안 알려 준 상태는 허용 안 함(기본 꺼짐)")
    void bypassWithoutPermissionRejected() {
        assertEquals(Verdict.REJECT, SetPermissionModeFunction.verdict("bypassPermissions", false, false));
        assertEquals(Verdict.REJECT, SetPermissionModeFunction.verdict("bypassPermissions", false, true));
        assertEquals(SetPermissionModeFunction.REASON_NOT_ALLOWED,
            SetPermissionModeFunction.rejectReason("bypassPermissions", false));
    }

    @Test
    @DisplayName("관리자 허용돼도 아직 확인 없으면 확인을 먼저 구한다")
    void bypassFirstTimeAsksConfirmation() {
        assertEquals(Verdict.ASK_CONFIRM, SetPermissionModeFunction.verdict("bypassPermissions", true, false));
    }

    @Test
    @DisplayName("프로세스(세션)당 확인을 한 번 받으면 이후에는 바로 허용된다")
    void bypassAfterSessionAcknowledgementAccepted() {
        assertEquals(Verdict.ACCEPT, SetPermissionModeFunction.verdict("bypassPermissions", true, true));
    }
}
