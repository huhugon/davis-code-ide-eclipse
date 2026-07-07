package com.skax.davis.ui.chat.protocol.external;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

public class ProposedDiffTest {

    @Test
    public void builder_allFields() {
        ProposedDiff diff = ProposedDiff.builder()
            .path("src/Main.java")
            .changeKind("modify")
            .hunks(3)
            .diffId("turn-123-src/Main.java")
            .beforeContent("old code")
            .afterContent("new code")
            .afterHash("hash123")
            .unifiedDiff("--- a/src/Main.java\n+++ b/src/Main.java")
            .language("java")
            .truncated(false)
            .encoding("utf-8")
            .build();

        assertEquals("src/Main.java", diff.getPath());
        assertEquals("modify", diff.getChangeKind());
        assertEquals(3, diff.getHunks());
        assertEquals("turn-123-src/Main.java", diff.getDiffId());
        assertEquals("old code", diff.getBeforeContent());
        assertEquals("new code", diff.getAfterContent());
        assertEquals("hash123", diff.getAfterHash());
        assertTrue(diff.getUnifiedDiff().contains("---"));
        assertEquals("java", diff.getLanguage());
        assertFalse(diff.getTruncated());
        assertEquals("utf-8", diff.getEncoding());
    }

    @Test
    public void builder_minimalFields() {
        ProposedDiff diff = ProposedDiff.builder()
            .path("test.txt")
            .afterContent("content")
            .build();

        assertEquals("test.txt", diff.getPath());
        assertEquals("content", diff.getAfterContent());
        assertNull(diff.getChangeKind());
        assertNull(diff.getHunks());
        assertNull(diff.getDiffId());
    }

    @Test
    public void builder_chaining() {
        ProposedDiff diff = ProposedDiff.builder()
            .path("file.java")
            .changeKind("create")
            .afterContent("public class New {}")
            .language("java")
            .build();

        assertEquals("file.java", diff.getPath());
        assertEquals("create", diff.getChangeKind());
        assertEquals("java", diff.getLanguage());
    }

    @Test
    public void getters_returnBuilderValues() {
        ProposedDiff diff = ProposedDiff.builder()
            .path("path/to/file")
            .changeKind("delete")
            .hunks(5)
            .diffId("diff-abc")
            .beforeContent("content before")
            .afterContent("content after")
            .afterHash("abc123def456")
            .unifiedDiff("unified diff content")
            .language("python")
            .truncated(true)
            .encoding("utf-16")
            .build();

        assertEquals("path/to/file", diff.getPath());
        assertEquals("delete", diff.getChangeKind());
        assertEquals(5, diff.getHunks());
        assertEquals("diff-abc", diff.getDiffId());
        assertEquals("content before", diff.getBeforeContent());
        assertEquals("content after", diff.getAfterContent());
        assertEquals("abc123def456", diff.getAfterHash());
        assertEquals("unified diff content", diff.getUnifiedDiff());
        assertEquals("python", diff.getLanguage());
        assertTrue(diff.getTruncated());
        assertEquals("utf-16", diff.getEncoding());
    }

    @Test
    public void nullFields_permitted() {
        ProposedDiff diff = ProposedDiff.builder()
            .path("file.txt")
            .build();

        assertEquals("file.txt", diff.getPath());
        assertNull(diff.getChangeKind());
        assertNull(diff.getHunks());
        assertNull(diff.getDiffId());
        assertNull(diff.getBeforeContent());
        assertNull(diff.getAfterContent());
        assertNull(diff.getAfterHash());
        assertNull(diff.getUnifiedDiff());
        assertNull(diff.getLanguage());
        assertNull(diff.getTruncated());
        assertNull(diff.getEncoding());
    }

    @Test
    public void truncated_true() {
        ProposedDiff diff = ProposedDiff.builder()
            .path("large-file.java")
            .afterContent("truncated...")
            .truncated(true)
            .build();

        assertTrue(diff.getTruncated());
    }

    @Test
    public void truncated_false() {
        ProposedDiff diff = ProposedDiff.builder()
            .path("file.java")
            .afterContent("full content")
            .truncated(false)
            .build();

        assertFalse(diff.getTruncated());
    }

    @Test
    public void operationTypes() {
        // Test create
        ProposedDiff create = ProposedDiff.builder()
            .path("new.java")
            .changeKind("create")
            .build();
        assertEquals("create", create.getChangeKind());

        // Test modify
        ProposedDiff modify = ProposedDiff.builder()
            .path("existing.java")
            .changeKind("modify")
            .build();
        assertEquals("modify", modify.getChangeKind());

        // Test delete
        ProposedDiff delete = ProposedDiff.builder()
            .path("old.java")
            .changeKind("delete")
            .build();
        assertEquals("delete", delete.getChangeKind());
    }

    @Test
    public void languages() {
        String[] languages = {"java", "python", "javascript", "typescript", "kotlin", "go"};
        for (String lang : languages) {
            ProposedDiff diff = ProposedDiff.builder()
                .path("file." + lang)
                .language(lang)
                .build();
            assertEquals(lang, diff.getLanguage());
        }
    }
}
