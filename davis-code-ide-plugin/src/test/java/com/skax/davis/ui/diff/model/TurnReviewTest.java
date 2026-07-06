package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class TurnReviewTest {

    private TurnReview turnReview;

    @BeforeEach
    public void setUp() {
        turnReview = new TurnReview();
    }

    // === Getters and Setters ===

    @Test
    public void workspaceId_getSet() {
        turnReview.setWorkspaceId("ws-123");
        assertEquals("ws-123", turnReview.getWorkspaceId());
    }

    @Test
    public void chatId_getSet() {
        turnReview.setChatId("chat-456");
        assertEquals("chat-456", turnReview.getChatId());
    }

    @Test
    public void turnId_getSet() {
        turnReview.setTurnId("turn-789");
        assertEquals("turn-789", turnReview.getTurnId());
    }

    @Test
    public void streamId_getSet() {
        turnReview.setStreamId("stream-111");
        assertEquals("stream-111", turnReview.getStreamId());
    }

    @Test
    public void chatTurnId_getSet() {
        turnReview.setChatTurnId("chatTurn-222");
        assertEquals("chatTurn-222", turnReview.getChatTurnId());
    }

    @Test
    public void status_getSet() {
        turnReview.setStatus("PENDING_DECISION");
        assertEquals("PENDING_DECISION", turnReview.getStatus());
    }

    @Test
    public void totalFiles_getSet() {
        turnReview.setTotalFiles(5);
        assertEquals(5, turnReview.getTotalFiles());
    }

    @Test
    public void totalAdditions_getSet() {
        turnReview.setTotalAdditions(100);
        assertEquals(100, turnReview.getTotalAdditions());
    }

    @Test
    public void totalDeletions_getSet() {
        turnReview.setTotalDeletions(50);
        assertEquals(50, turnReview.getTotalDeletions());
    }

    @Test
    public void files_getSet() {
        List<TurnFileChange> files = new ArrayList<>();
        files.add(new TurnFileChange());
        turnReview.setFiles(files);
        assertEquals(1, turnReview.getFiles().size());
    }

    @Test
    public void files_setNull_defaultsToEmpty() {
        turnReview.setFiles(null);
        assertNotNull(turnReview.getFiles());
        assertEquals(0, turnReview.getFiles().size());
    }

    @Test
    public void actions_getSet() {
        List<String> actions = Arrays.asList("ACCEPT", "REJECT");
        turnReview.setActions(actions);
        assertEquals(2, turnReview.getActions().size());
        assertTrue(turnReview.getActions().contains("ACCEPT"));
    }

    @Test
    public void actions_setNull_defaultsToEmpty() {
        turnReview.setActions(null);
        assertNotNull(turnReview.getActions());
        assertEquals(0, turnReview.getActions().size());
    }

    @Test
    public void commitSha_getSet() {
        turnReview.setCommitSha("abc123def456");
        assertEquals("abc123def456", turnReview.getCommitSha());
    }

    @Test
    public void resolution_getSet() {
        turnReview.setResolution("normal");
        assertEquals("normal", turnReview.getResolution());
    }

    @Test
    public void isFinalized_getSet() {
        turnReview.setFinalized(true);
        assertTrue(turnReview.isFinalized());

        turnReview.setFinalized(false);
        assertFalse(turnReview.isFinalized());
    }

    @Test
    public void decisionCount_getSet() {
        turnReview.setDecisionCount(3);
        assertEquals(3, turnReview.getDecisionCount());
    }

    @Test
    public void verification_getSet() {
        TurnReview.VerificationInfo verInfo = new TurnReview.VerificationInfo();
        verInfo.setStatus("verified");
        verInfo.setReason(null);
        verInfo.setCommands(Arrays.asList("pytest tests/ -q"));
        verInfo.setBasis("pattern:pytest");
        turnReview.setVerification(verInfo);

        assertNotNull(turnReview.getVerification());
        assertEquals("verified", turnReview.getVerification().getStatus());
        assertEquals(1, turnReview.getVerification().getCommands().size());
        assertEquals("pattern:pytest", turnReview.getVerification().getBasis());
    }

    @Test
    public void verification_unverified() {
        TurnReview.VerificationInfo verInfo = new TurnReview.VerificationInfo();
        verInfo.setStatus("unverified");
        verInfo.setReason("No tests found");
        verInfo.setCommands(new ArrayList<>());
        turnReview.setVerification(verInfo);

        assertEquals("unverified", turnReview.getVerification().getStatus());
        assertEquals("No tests found", turnReview.getVerification().getReason());
        assertTrue(turnReview.getVerification().getCommands().isEmpty());
    }

    @Test
    public void verification_null() {
        turnReview.setVerification(null);
        assertNull(turnReview.getVerification());
    }

    // === Business Logic: isProvisional ===

    @Test
    public void isProvisional_acceptedNotFinalized_returnsTrue() {
        turnReview.setStatus("ACCEPTED");
        turnReview.setFinalized(false);
        assertTrue(turnReview.isProvisional());
    }

    @Test
    public void isProvisional_rejectedNotFinalized_returnsTrue() {
        turnReview.setStatus("REJECTED");
        turnReview.setFinalized(false);
        assertTrue(turnReview.isProvisional());
    }

    @Test
    public void isProvisional_acceptedFinalized_returnsFalse() {
        turnReview.setStatus("ACCEPTED");
        turnReview.setFinalized(true);
        assertFalse(turnReview.isProvisional());
    }

    @Test
    public void isProvisional_pendingDecision_returnsFalse() {
        turnReview.setStatus("PENDING_DECISION");
        turnReview.setFinalized(false);
        assertFalse(turnReview.isProvisional());
    }

    // === Business Logic: allows ===

    @Test
    public void allows_actionInList_returnsTrue() {
        turnReview.setActions(Arrays.asList("ACCEPT", "REJECT"));
        assertTrue(turnReview.allows("ACCEPT"));
        assertTrue(turnReview.allows("REJECT"));
    }

    @Test
    public void allows_actionNotInList_returnsFalse() {
        turnReview.setActions(Arrays.asList("ACCEPT"));
        assertFalse(turnReview.allows("REJECT"));
    }

    @Test
    public void allows_nullAction_returnsFalse() {
        turnReview.setActions(Arrays.asList("ACCEPT"));
        assertFalse(turnReview.allows(null));
    }

    @Test
    public void allows_nullActionsList_returnsFalse() {
        turnReview.setActions(null);
        assertFalse(turnReview.allows("ACCEPT"));
    }

    @Test
    public void allows_emptyActionsList_returnsFalse() {
        turnReview.setActions(new ArrayList<>());
        assertFalse(turnReview.allows("ACCEPT"));
    }

    // === Business Logic: isTerminal ===

    @Test
    public void isTerminal_acceptedStatus_returnsTrue() {
        turnReview.setStatus("ACCEPTED");
        assertTrue(turnReview.isTerminal());
    }

    @Test
    public void isTerminal_userAckedStatus_returnsTrue() {
        turnReview.setStatus("USER_ACKED");
        assertTrue(turnReview.isTerminal());
    }

    @Test
    public void isTerminal_rejectedStatus_returnsTrue() {
        turnReview.setStatus("REJECTED");
        assertTrue(turnReview.isTerminal());
    }

    @Test
    public void isTerminal_resolvedManuallyStatus_returnsTrue() {
        turnReview.setStatus("RESOLVED_MANUALLY");
        assertTrue(turnReview.isTerminal());
    }

    @Test
    public void isTerminal_pendingDecisionStatus_returnsFalse() {
        turnReview.setStatus("PENDING_DECISION");
        assertFalse(turnReview.isTerminal());
    }

    @Test
    public void isTerminal_nullStatus_returnsFalse() {
        turnReview.setStatus(null);
        assertFalse(turnReview.isTerminal());
    }

    @Test
    public void isTerminal_unknownStatus_returnsFalse() {
        turnReview.setStatus("UNKNOWN_STATUS");
        assertFalse(turnReview.isTerminal());
    }
}
