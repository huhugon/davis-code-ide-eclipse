package com.skax.davis.ui.chat.service.merge;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.service.merge.support.HunkBuilder;
import com.skax.davis.ui.diff.model.HunkInfo;

class HunkApplierTest {

    // === Happy path ===

    @Test
    public void ut01_singleLineEdit_deleteInsert() {
        StringBuilder buffer = new StringBuilder("A\nB\nC");
        HunkInfo hunk = HunkBuilder.of("h1")
            .context(1, 1, "A")
            .delete(2, "B")
            .insert(2, "X")
            .context(3, 3, "C")
            .build();

        HunkApplier.apply("test.java", buffer, hunk);

        assertEquals("A\nX\nC", buffer.toString());
    }

    @Test
    public void ut02_multiLineInsert() {
        StringBuilder buffer = new StringBuilder("A\nB\nC");
        HunkInfo hunk = HunkBuilder.of("h1")
            .context(2, 2, "B")
            .insert(3, "X")
            .insert(4, "Y")
            .context(3, 5, "C")
            .build();

        HunkApplier.apply("test.java", buffer, hunk);

        assertEquals("A\nB\nX\nY\nC", buffer.toString());
    }

    @Test
    public void ut03_multiLineDelete() {
        StringBuilder buffer = new StringBuilder("A\nB\nC\nD");
        HunkInfo hunk = HunkBuilder.of("h1")
            .context(1, 1, "A")
            .delete(2, "B")
            .delete(3, "C")
            .context(4, 2, "D")
            .build();

        HunkApplier.apply("test.java", buffer, hunk);

        assertEquals("A\nD", buffer.toString());
    }

    @Test
    public void ut08_emptyBuffer_insertOnly() {
        StringBuilder buffer = new StringBuilder("");
        HunkInfo hunk = HunkBuilder.of("h1")
            .insert(1, "A")
            .insert(2, "B")
            .insert(3, "C")
            .build();

        HunkApplier.apply("test.java", buffer, hunk);

        assertEquals("A\nB\nC", buffer.toString());
    }

    @Test
    public void ut09_fullDelete() {
        StringBuilder buffer = new StringBuilder("A\nB\nC");
        HunkInfo hunk = HunkBuilder.of("h1")
            .delete(1, "A")
            .delete(2, "B")
            .delete(3, "C")
            .build();

        HunkApplier.apply("test.java", buffer, hunk);

        assertEquals("", buffer.toString());
    }

    // === Validation failures ===

    @Test
    public void ut04_deleteContentMismatch() {
        StringBuilder buffer = new StringBuilder("A\nB\nC");
        HunkInfo hunk = HunkBuilder.of("h1")
            .delete(2, "X")  // 실제는 "B"
            .insert(2, "Z")
            .build();

        HunkApplyException ex = assertThrows(HunkApplyException.class,
            () -> HunkApplier.apply("test.java", buffer, hunk));

        assertEquals("A\nB\nC", buffer.toString());
        assertEquals(2, ex.getFailedLineNumber());
        assertEquals("X", ex.getExpectedContent());
        assertEquals("B", ex.getActualContent());
    }

    @Test
    public void ut05_contextContentMismatch() {
        StringBuilder buffer = new StringBuilder("A\nB\nC");
        HunkInfo hunk = HunkBuilder.of("h1")
            .context(1, 1, "X")  // 실제는 "A"
            .delete(2, "B")
            .insert(2, "Z")
            .build();

        assertThrows(HunkApplyException.class,
            () -> HunkApplier.apply("test.java", buffer, hunk));

        assertEquals("A\nB\nC", buffer.toString());
    }

    @Test
    public void ut06_outOfRange() {
        StringBuilder buffer = new StringBuilder("A\nB");
        HunkInfo hunk = HunkBuilder.of("h1")
            .delete(5, "X")
            .build();

        HunkApplyException ex = assertThrows(HunkApplyException.class,
            () -> HunkApplier.apply("test.java", buffer, hunk));

        assertEquals("A\nB", buffer.toString());
        assertTrue(ex.getMessage().contains("out-of-range"));
    }

    @Test
    public void ut10_trailingWhitespaceIsNormalized() {
        StringBuilder buffer = new StringBuilder("A \nB");
        HunkInfo hunk = HunkBuilder.of("h1")
            .delete(1, "A")  // trailing space 차이는 정규화로 무시됨
            .insert(1, "X")
            .build();

        assertDoesNotThrow(
            () -> HunkApplier.apply("test.java", buffer, hunk));

        assertEquals("X\nB", buffer.toString());
    }

    // === All-or-nothing across multiple hunks ===

    @Test
    public void ut07_twoHunks_secondFails_firstCommitted() {
        StringBuilder buffer = new StringBuilder("A\nB\nC\nD");
        HunkInfo hunk1 = HunkBuilder.of("h1")
            .context(1, 1, "A")
            .delete(2, "B")
            .insert(2, "X")
            .build();
        HunkInfo hunk2 = HunkBuilder.of("h2")
            .delete(3, "WRONG")
            .insert(3, "Y")
            .build();

        HunkApplier.apply("test.java", buffer, hunk1);
        assertEquals("A\nX\nC\nD", buffer.toString());

        assertThrows(HunkApplyException.class,
            () -> HunkApplier.apply("test.java", buffer, hunk2));
        assertEquals("A\nX\nC\nD", buffer.toString());
    }

    @Test
    public void ut07b_singleApply_allOrNothing_bufferUnchanged() {
        StringBuilder buffer = new StringBuilder("A\nB\nC");
        HunkInfo hunk = HunkBuilder.of("h1")
            .context(1, 1, "A")
            .delete(2, "B")
            .delete(3, "WRONG")
            .insert(2, "X")
            .build();

        assertThrows(HunkApplyException.class,
            () -> HunkApplier.apply("test.java", buffer, hunk));
        assertEquals("A\nB\nC", buffer.toString());
    }
}
