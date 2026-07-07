package com.skax.davis.ui.chat.service.merge;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.diff.model.FileDiffInfo;

public class MergeResultTest {

    private MergeResult mergeResult;
    private FileDiffInfo file1;
    private FileDiffInfo file2;

    @BeforeEach
    public void setUp() {
        mergeResult = new MergeResult();
        file1 = new FileDiffInfo();
        file1.setPath("src/Main.java");
        file2 = new FileDiffInfo();
        file2.setPath("src/Test.java");
    }

    @Test
    public void put_addsFileAndStatus() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);

        assertEquals(MergeStatus.SUCCESS, mergeResult.getStatus("src/Main.java"));
        assertTrue(mergeResult.getMergedFiles().containsKey("src/Main.java"));
    }

    @Test
    public void getStatus_returnsCorrectStatus() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);
        mergeResult.put("src/Test.java", file2, MergeStatus.FALLBACK);

        assertEquals(MergeStatus.SUCCESS, mergeResult.getStatus("src/Main.java"));
        assertEquals(MergeStatus.FALLBACK, mergeResult.getStatus("src/Test.java"));
    }

    @Test
    public void getStatus_nonexistentPath_returnsNull() {
        assertNull(mergeResult.getStatus("nonexistent.java"));
    }

    @Test
    public void getMergedFiles_returnsUnmodifiableMap() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);

        assertThrows(UnsupportedOperationException.class, () -> {
            mergeResult.getMergedFiles().put("src/New.java", new FileDiffInfo());
        });
    }

    @Test
    public void getMergedFiles_returnsCopy() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);
        assertEquals(1, mergeResult.getMergedFiles().size());
    }

    @Test
    public void getStatuses_returnsUnmodifiableMap() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);

        assertThrows(UnsupportedOperationException.class, () -> {
            mergeResult.getStatuses().put("src/New.java", MergeStatus.FALLBACK);
        });
    }

    @Test
    public void getStatuses_returnsCopy() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);
        mergeResult.put("src/Test.java", file2, MergeStatus.FALLBACK);
        assertEquals(2, mergeResult.getStatuses().size());
    }

    @Test
    public void addWarning_storesWarning() {
        mergeResult.put("src/Main.java", file1, MergeStatus.FALLBACK);
        mergeResult.addWarning("src/Main.java", "Failed to apply hunk");

        assertTrue(mergeResult.getWarnings().containsKey("src/Main.java"));
        assertEquals("Failed to apply hunk", mergeResult.getWarnings().get("src/Main.java"));
    }

    @Test
    public void getWarnings_returnsUnmodifiableMap() {
        mergeResult.addWarning("src/Main.java", "error");

        assertThrows(UnsupportedOperationException.class, () -> {
            mergeResult.getWarnings().put("src/New.java", "another error");
        });
    }

    @Test
    public void getWarnings_empty() {
        assertTrue(mergeResult.getWarnings().isEmpty());
    }

    @Test
    public void hasFallback_withoutFallback_returnsFalse() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);
        assertFalse(mergeResult.hasFallback());
    }

    @Test
    public void hasFallback_withFallback_returnsTrue() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);
        mergeResult.put("src/Test.java", file2, MergeStatus.FALLBACK);
        assertTrue(mergeResult.hasFallback());
    }

    @Test
    public void hasFallback_onlyFallback_returnsTrue() {
        mergeResult.put("src/Main.java", file1, MergeStatus.FALLBACK);
        assertTrue(mergeResult.hasFallback());
    }

    @Test
    public void multipleFiles_allSuccess() {
        mergeResult.put("file1.java", file1, MergeStatus.SUCCESS);
        mergeResult.put("file2.java", file2, MergeStatus.SUCCESS);

        assertEquals(2, mergeResult.getMergedFiles().size());
        assertEquals(2, mergeResult.getStatuses().size());
        assertFalse(mergeResult.hasFallback());
    }

    @Test
    public void multipleFiles_mixedStatus() {
        mergeResult.put("file1.java", file1, MergeStatus.SUCCESS);
        mergeResult.put("file2.java", file2, MergeStatus.FALLBACK);
        mergeResult.addWarning("file2.java", "error message");

        assertEquals(2, mergeResult.getMergedFiles().size());
        assertEquals(2, mergeResult.getStatuses().size());
        assertEquals(1, mergeResult.getWarnings().size());
        assertTrue(mergeResult.hasFallback());
    }

    @Test
    public void put_overwritesPreviousEntry() {
        mergeResult.put("src/Main.java", file1, MergeStatus.SUCCESS);
        mergeResult.put("src/Main.java", file2, MergeStatus.FALLBACK);

        assertEquals(1, mergeResult.getMergedFiles().size());
        assertEquals(MergeStatus.FALLBACK, mergeResult.getStatus("src/Main.java"));
    }
}
