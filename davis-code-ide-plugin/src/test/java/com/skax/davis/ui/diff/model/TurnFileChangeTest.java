package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class TurnFileChangeTest {

    private TurnFileChange fileChange;

    @BeforeEach
    public void setUp() {
        fileChange = new TurnFileChange();
    }

    @Test
    public void path_getSet() {
        fileChange.setPath("src/Main.java");
        assertEquals("src/Main.java", fileChange.getPath());
    }

    @Test
    public void operation_getSet() {
        fileChange.setOperation("modify");
        assertEquals("modify", fileChange.getOperation());
    }

    @Test
    public void operation_create() {
        fileChange.setOperation("create");
        assertEquals("create", fileChange.getOperation());
    }

    @Test
    public void operation_delete() {
        fileChange.setOperation("delete");
        assertEquals("delete", fileChange.getOperation());
    }

    @Test
    public void additions_getSet() {
        fileChange.setAdditions(42);
        assertEquals(42, fileChange.getAdditions());
    }

    @Test
    public void deletions_getSet() {
        fileChange.setDeletions(17);
        assertEquals(17, fileChange.getDeletions());
    }

    @Test
    public void diffText_getSet() {
        String diff = "--- a/file.txt\n+++ b/file.txt\n@@ -1,1 +1,2 @@\n line1\n+line2";
        fileChange.setDiffText(diff);
        assertEquals(diff, fileChange.getDiffText());
    }

    @Test
    public void originalContent_getSet() {
        String content = "public class Main {\n  public static void main(String[] args) {}\n}";
        fileChange.setOriginalContent(content);
        assertEquals(content, fileChange.getOriginalContent());
    }

    @Test
    public void originalTruncated_getSet() {
        fileChange.setOriginalTruncated(true);
        assertTrue(fileChange.isOriginalTruncated());

        fileChange.setOriginalTruncated(false);
        assertFalse(fileChange.isOriginalTruncated());
    }

    @Test
    public void openable_getSet() {
        fileChange.setOpenable(true);
        assertTrue(fileChange.isOpenable());

        fileChange.setOpenable(false);
        assertFalse(fileChange.isOpenable());
    }

    @Test
    public void conflictReason_getSet() {
        fileChange.setConflictReason("current_hash != expected_current_hash");
        assertEquals("current_hash != expected_current_hash", fileChange.getConflictReason());
    }

    @Test
    public void afterContent_getSet() {
        String content = "public class Main {\n  public static void main(String[] args) {\n    System.out.println(\"Hello\");\n  }\n}";
        fileChange.setAfterContent(content);
        assertEquals(content, fileChange.getAfterContent());
    }

    @Test
    public void afterHash_getSet() {
        fileChange.setAfterHash("abc123def456");
        assertEquals("abc123def456", fileChange.getAfterHash());
    }

    @Test
    public void afterTruncated_getSet() {
        fileChange.setAfterTruncated(true);
        assertTrue(fileChange.isAfterTruncated());

        fileChange.setAfterTruncated(false);
        assertFalse(fileChange.isAfterTruncated());
    }

    @Test
    public void diffId_getSet() {
        fileChange.setDiffId("turn-123-src/Main.java");
        assertEquals("turn-123-src/Main.java", fileChange.getDiffId());
    }

    @Test
    public void defaultValues() {
        TurnFileChange defaultFile = new TurnFileChange();
        assertNull(defaultFile.getPath());
        assertNull(defaultFile.getOperation());
        assertEquals(0, defaultFile.getAdditions());
        assertEquals(0, defaultFile.getDeletions());
        assertNull(defaultFile.getDiffText());
        assertFalse(defaultFile.isOriginalTruncated());
        assertFalse(defaultFile.isOpenable());
        assertNull(defaultFile.getConflictReason());
        assertNull(defaultFile.getAfterContent());
        assertNull(defaultFile.getAfterHash());
        assertFalse(defaultFile.isAfterTruncated());
        assertNull(defaultFile.getDiffId());
    }

    @Test
    public void multipleFieldsSet() {
        fileChange.setPath("src/Main.java");
        fileChange.setOperation("modify");
        fileChange.setAdditions(10);
        fileChange.setDeletions(5);
        fileChange.setOpenable(true);

        assertEquals("src/Main.java", fileChange.getPath());
        assertEquals("modify", fileChange.getOperation());
        assertEquals(10, fileChange.getAdditions());
        assertEquals(5, fileChange.getDeletions());
        assertTrue(fileChange.isOpenable());
    }
}
