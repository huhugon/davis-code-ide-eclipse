package com.skax.davis.ui.chat.protocol;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ChatSessionGuardTest {
    @Test void lateTurnCannotRestorePreviousChatAfterReset() {
        ChatSessionGuard guard = new ChatSessionGuard();
        assertTrue(guard.canRecover());
        long oldGeneration = guard.generation();
        guard.reset();
        assertFalse(guard.isCurrent(oldGeneration));
        assertFalse(guard.canRecover());
        assertFalse(guard.acceptsTurn(null, "chat-old"));
        assertFalse(guard.acceptsCreation("req-old"));
        guard.requested("req-new");
        assertTrue(guard.acceptsCreation("req-new"));
        assertFalse(guard.acceptsTurn("chat-new", "chat-old"));
        assertTrue(guard.acceptsTurn("chat-new", "chat-new"));
    }

    @Test void onlyLatestCreationResponseCanChangeChat() {
        ChatSessionGuard guard = new ChatSessionGuard();
        guard.reset();
        guard.requested("req-a");
        guard.reset();
        guard.requested("req-b");
        assertFalse(guard.acceptsCreation("req-a"));
        assertFalse(guard.acceptsCreation(null));
        assertTrue(guard.acceptsCreation("req-b"));
        assertFalse(guard.acceptsCreation("req-a"));
    }
}
