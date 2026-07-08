package com.skax.davis.commands;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class CommandValidationDecisionTest {
    @Test
    void classifiesDecisions() {
        assertTrue(new CommandValidationDecision("allow", "").isAllow());
        assertTrue(new CommandValidationDecision("ask", "").isAsk());
        assertTrue(new CommandValidationDecision("deny", "").isDeny());
        assertFalse(new CommandValidationDecision("allow", "").isDeny());
    }
}
