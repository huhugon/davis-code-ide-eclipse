package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class ChangeSetInfoTest {

    private ChangeSetInfo changeSetInfo;

    @BeforeEach
    public void setUp() {
        changeSetInfo = new ChangeSetInfo();
    }

    @Test
    public void id_getSet() {
        changeSetInfo.setId("cs-123");
        assertEquals("cs-123", changeSetInfo.getId());
    }

    @Test
    public void timestamp_getSet() {
        changeSetInfo.setTimestamp("2026-07-03T16:50:00Z");
        assertEquals("2026-07-03T16:50:00Z", changeSetInfo.getTimestamp());
    }

    @Test
    public void files_defaultEmpty() {
        assertNotNull(changeSetInfo.getFiles());
        assertEquals(0, changeSetInfo.getFiles().size());
    }

    @Test
    public void files_getSet() {
        List<FileDiffInfo> files = new ArrayList<>();
        FileDiffInfo file1 = new FileDiffInfo();
        file1.setPath("src/Main.java");
        files.add(file1);

        changeSetInfo.setFiles(files);
        assertEquals(1, changeSetInfo.getFiles().size());
        assertEquals("src/Main.java", changeSetInfo.getFiles().get(0).getPath());
    }

    @Test
    public void totalHunks_getSet() {
        changeSetInfo.setTotalHunks(10);
        assertEquals(10, changeSetInfo.getTotalHunks());
    }

    @Test
    public void totalHunks_zero() {
        changeSetInfo.setTotalHunks(0);
        assertEquals(0, changeSetInfo.getTotalHunks());
    }

    @Test
    public void pendingHunks_getSet() {
        changeSetInfo.setPendingHunks(5);
        assertEquals(5, changeSetInfo.getPendingHunks());
    }

    @Test
    public void pendingHunks_zero() {
        changeSetInfo.setPendingHunks(0);
        assertEquals(0, changeSetInfo.getPendingHunks());
    }

    @Test
    public void defaultValues() {
        ChangeSetInfo newChangeSet = new ChangeSetInfo();
        assertNull(newChangeSet.getId());
        assertNull(newChangeSet.getTimestamp());
        assertNotNull(newChangeSet.getFiles());
        assertEquals(0, newChangeSet.getFiles().size());
        assertEquals(0, newChangeSet.getTotalHunks());
        assertEquals(0, newChangeSet.getPendingHunks());
    }

    @Test
    public void multipleFieldsSet() {
        List<FileDiffInfo> files = new ArrayList<>();
        FileDiffInfo file1 = new FileDiffInfo();
        file1.setPath("src/Test.java");
        files.add(file1);

        changeSetInfo.setId("cs-456");
        changeSetInfo.setTimestamp("2026-07-03T17:00:00Z");
        changeSetInfo.setFiles(files);
        changeSetInfo.setTotalHunks(15);
        changeSetInfo.setPendingHunks(8);

        assertEquals("cs-456", changeSetInfo.getId());
        assertEquals("2026-07-03T17:00:00Z", changeSetInfo.getTimestamp());
        assertEquals(1, changeSetInfo.getFiles().size());
        assertEquals(15, changeSetInfo.getTotalHunks());
        assertEquals(8, changeSetInfo.getPendingHunks());
    }

    @Test
    public void multipleFiles() {
        List<FileDiffInfo> files = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            FileDiffInfo file = new FileDiffInfo();
            file.setPath("src/File" + i + ".java");
            files.add(file);
        }

        changeSetInfo.setFiles(files);
        assertEquals(5, changeSetInfo.getFiles().size());
    }
}
