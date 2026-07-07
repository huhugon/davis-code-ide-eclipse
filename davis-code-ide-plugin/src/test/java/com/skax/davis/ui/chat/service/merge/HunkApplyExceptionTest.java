package com.skax.davis.ui.chat.service.merge;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public class HunkApplyExceptionTest {

    @Test
    public void constructor_storesAllFields() {
        HunkApplyException ex = new HunkApplyException(
            "src/Main.java",
            "hunk-123",
            42,
            "expected line",
            "actual line",
            "Context mismatch"
        );

        assertEquals("src/Main.java", ex.getFilePath());
        assertEquals("hunk-123", ex.getHunkId());
        assertEquals(42, ex.getFailedLineNumber());
        assertEquals("expected line", ex.getExpectedContent());
        assertEquals("actual line", ex.getActualContent());
    }

    @Test
    public void getMessage_includesAllDetails() {
        HunkApplyException ex = new HunkApplyException(
            "test/File.java",
            "hunk-456",
            10,
            "old content",
            "new content",
            "Mismatch"
        );

        String message = ex.getMessage();
        assertTrue(message.contains("Mismatch"));
        assertTrue(message.contains("test/File.java"));
        assertTrue(message.contains("hunk-456"));
        assertTrue(message.contains("10"));
        assertTrue(message.contains("old content"));
        assertTrue(message.contains("new content"));
    }

    @Test
    public void nullContent_handledGracefully() {
        HunkApplyException ex = new HunkApplyException(
            "file.java",
            "hunk-789",
            5,
            null,
            null,
            "Null content"
        );

        assertNull(ex.getExpectedContent());
        assertNull(ex.getActualContent());
        String message = ex.getMessage();
        assertTrue(message.contains("null"));
    }

    @Test
    public void newlineInContent_escaped() {
        HunkApplyException ex = new HunkApplyException(
            "file.java",
            "hunk-111",
            20,
            "line1\nline2",
            "line1\nmodified",
            "Multiline mismatch"
        );

        String message = ex.getMessage();
        assertTrue(message.contains("\\n"));
    }

    @Test
    public void getters_returnCorrectValues() {
        HunkApplyException ex = new HunkApplyException(
            "src/Test.java",
            "hunk-999",
            100,
            "expected",
            "actual",
            "Error reason"
        );

        assertEquals("src/Test.java", ex.getFilePath());
        assertEquals("hunk-999", ex.getHunkId());
        assertEquals(100, ex.getFailedLineNumber());
        assertEquals("expected", ex.getExpectedContent());
        assertEquals("actual", ex.getActualContent());
    }

    @Test
    public void isRuntimeException() {
        HunkApplyException ex = new HunkApplyException(
            "file.java", "hunk", 1, "exp", "act", "reason"
        );

        assertInstanceOf(RuntimeException.class, ex);
    }

    @Test
    public void multipleExceptions_independent() {
        HunkApplyException ex1 = new HunkApplyException(
            "file1.java", "hunk1", 10, "exp1", "act1", "reason1"
        );

        HunkApplyException ex2 = new HunkApplyException(
            "file2.java", "hunk2", 20, "exp2", "act2", "reason2"
        );

        assertEquals("file1.java", ex1.getFilePath());
        assertEquals("file2.java", ex2.getFilePath());
        assertEquals("hunk1", ex1.getHunkId());
        assertEquals("hunk2", ex2.getHunkId());
    }

    @Test
    public void lineNumber_zero() {
        HunkApplyException ex = new HunkApplyException(
            "file.java", "hunk", 0, "exp", "act", "reason"
        );
        assertEquals(0, ex.getFailedLineNumber());
    }

    @Test
    public void lineNumber_negative() {
        HunkApplyException ex = new HunkApplyException(
            "file.java", "hunk", -1, "exp", "act", "reason"
        );
        assertEquals(-1, ex.getFailedLineNumber());
    }
}
