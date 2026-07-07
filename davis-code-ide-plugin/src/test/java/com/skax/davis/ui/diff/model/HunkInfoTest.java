package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class HunkInfoTest {

    private HunkInfo hunkInfo;

    @BeforeEach
    public void setUp() {
        hunkInfo = new HunkInfo();
    }

    @Test
    public void id_getSet() {
        hunkInfo.setId("hunk-123");
        assertEquals("hunk-123", hunkInfo.getId());
    }

    @Test
    public void header_getSet() {
        HunkHeaderInfo header = new HunkHeaderInfo();
        header.setOldStart(1);
        header.setNewStart(1);
        hunkInfo.setHeader(header);

        assertNotNull(hunkInfo.getHeader());
        assertEquals(1, hunkInfo.getHeader().getOldStart());
    }

    @Test
    public void header_null() {
        assertNull(hunkInfo.getHeader());
    }

    @Test
    public void changes_defaultEmpty() {
        assertNotNull(hunkInfo.getChanges());
        assertEquals(0, hunkInfo.getChanges().size());
    }

    @Test
    public void changes_getSet() {
        List<ChangeInfo> changes = new ArrayList<>();
        ChangeInfo change1 = new ChangeInfo();
        change1.setType("context");
        change1.setContent("line 1");
        changes.add(change1);

        ChangeInfo change2 = new ChangeInfo();
        change2.setType("insert");
        change2.setContent("new line");
        changes.add(change2);

        hunkInfo.setChanges(changes);
        assertEquals(2, hunkInfo.getChanges().size());
    }

    @Test
    public void status_defaultPending() {
        assertEquals("pending", hunkInfo.getStatus());
    }

    @Test
    public void status_getSet() {
        hunkInfo.setStatus("accepted");
        assertEquals("accepted", hunkInfo.getStatus());
    }

    @Test
    public void status_accepted() {
        hunkInfo.setStatus("accepted");
        assertEquals("accepted", hunkInfo.getStatus());
    }

    @Test
    public void status_rejected() {
        hunkInfo.setStatus("rejected");
        assertEquals("rejected", hunkInfo.getStatus());
    }

    @Test
    public void status_pending() {
        hunkInfo.setStatus("pending");
        assertEquals("pending", hunkInfo.getStatus());
    }

    @Test
    public void defaultValues() {
        HunkInfo newHunk = new HunkInfo();
        assertNull(newHunk.getId());
        assertNull(newHunk.getHeader());
        assertNotNull(newHunk.getChanges());
        assertEquals(0, newHunk.getChanges().size());
        assertEquals("pending", newHunk.getStatus());
    }

    @Test
    public void completeHunkInfo() {
        // Setup
        HunkHeaderInfo header = new HunkHeaderInfo();
        header.setOldStart(10);
        header.setOldCount(5);
        header.setNewStart(10);
        header.setNewCount(7);

        List<ChangeInfo> changes = new ArrayList<>();
        ChangeInfo change = new ChangeInfo();
        change.setType("context");
        change.setContent("existing");
        changes.add(change);

        // Set all fields
        hunkInfo.setId("hunk-456");
        hunkInfo.setHeader(header);
        hunkInfo.setChanges(changes);
        hunkInfo.setStatus("accepted");

        // Verify
        assertEquals("hunk-456", hunkInfo.getId());
        assertEquals(10, hunkInfo.getHeader().getOldStart());
        assertEquals(1, hunkInfo.getChanges().size());
        assertEquals("accepted", hunkInfo.getStatus());
    }

    @Test
    public void multipleChanges() {
        List<ChangeInfo> changes = new ArrayList<>();
        for (int i = 0; i < 5; i++) {
            ChangeInfo change = new ChangeInfo();
            change.setType(i % 2 == 0 ? "context" : "insert");
            change.setContent("line " + i);
            changes.add(change);
        }

        hunkInfo.setChanges(changes);
        assertEquals(5, hunkInfo.getChanges().size());
    }
}
