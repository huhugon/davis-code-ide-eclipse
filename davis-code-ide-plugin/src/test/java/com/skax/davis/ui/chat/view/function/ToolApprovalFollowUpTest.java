package com.skax.davis.ui.chat.view.function;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import org.junit.jupiter.api.Test;

class ToolApprovalFollowUpTest {

    @Test
    void mapsEachApprovedChoiceToRuntimeFollowUp() {
        assertNull(ToolApprovalFollowUp.toRuntimeFollowUp(true, "none"));
        assertEquals("session_allow", ToolApprovalFollowUp.toRuntimeFollowUp(true, "session"));
        assertEquals("session_allow_all_commands", ToolApprovalFollowUp.toRuntimeFollowUp(true, "allCommands"));
        assertEquals("local_allow", ToolApprovalFollowUp.toRuntimeFollowUp(true, "local"));
    }

    @Test
    void deniedOrUnknownChoiceRegistersNoRule() {
        assertNull(ToolApprovalFollowUp.toRuntimeFollowUp(false, "allCommands"));
        assertNull(ToolApprovalFollowUp.toRuntimeFollowUp(false, "session"));
        assertNull(ToolApprovalFollowUp.toRuntimeFollowUp(true, null));
        assertNull(ToolApprovalFollowUp.toRuntimeFollowUp(true, "something-else"));
    }
}
