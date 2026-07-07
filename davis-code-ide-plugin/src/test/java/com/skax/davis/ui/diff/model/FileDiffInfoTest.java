package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class FileDiffInfoTest {

    private FileDiffInfo fileDiffInfo;

    @BeforeEach
    public void setUp() {
        fileDiffInfo = new FileDiffInfo();
    }

    @Test
    public void id_getSet() {
        fileDiffInfo.setId("file-123");
        assertEquals("file-123", fileDiffInfo.getId());
    }

    @Test
    public void oldPath_getSet() {
        fileDiffInfo.setOldPath("src/OldFile.java");
        assertEquals("src/OldFile.java", fileDiffInfo.getOldPath());
    }

    @Test
    public void newPath_getSet() {
        fileDiffInfo.setNewPath("src/NewFile.java");
        assertEquals("src/NewFile.java", fileDiffInfo.getNewPath());
    }

    @Test
    public void path_getSet() {
        fileDiffInfo.setPath("src/Main.java");
        assertEquals("src/Main.java", fileDiffInfo.getPath());
    }

    @Test
    public void operation_getSet() {
        fileDiffInfo.setOperation("modify");
        assertEquals("modify", fileDiffInfo.getOperation());
    }

    @Test
    public void operation_create() {
        fileDiffInfo.setOperation("create");
        assertEquals("create", fileDiffInfo.getOperation());
    }

    @Test
    public void operation_delete() {
        fileDiffInfo.setOperation("delete");
        assertEquals("delete", fileDiffInfo.getOperation());
    }

    @Test
    public void operation_rename() {
        fileDiffInfo.setOperation("rename");
        assertEquals("rename", fileDiffInfo.getOperation());
    }

    @Test
    public void hunks_getSet() {
        List<HunkInfo> hunks = new ArrayList<>();
        hunks.add(new HunkInfo());
        hunks.add(new HunkInfo());
        fileDiffInfo.setHunks(hunks);
        assertEquals(2, fileDiffInfo.getHunks().size());
    }

    @Test
    public void hunks_defaultEmpty() {
        assertEquals(0, fileDiffInfo.getHunks().size());
        assertNotNull(fileDiffInfo.getHunks());
    }

    @Test
    public void modifiedCode_getSet() {
        String code = "public class Modified {}";
        fileDiffInfo.setModifiedCode(code);
        assertEquals(code, fileDiffInfo.getModifiedCode());
    }

    @Test
    public void originalCode_getSet() {
        String code = "public class Original {}";
        fileDiffInfo.setOriginalCode(code);
        assertEquals(code, fileDiffInfo.getOriginalCode());
    }

    @Test
    public void defaultValues() {
        FileDiffInfo newFile = new FileDiffInfo();
        assertNull(newFile.getId());
        assertNull(newFile.getOldPath());
        assertNull(newFile.getNewPath());
        assertNull(newFile.getPath());
        assertNull(newFile.getOperation());
        assertNotNull(newFile.getHunks());
        assertEquals(0, newFile.getHunks().size());
        assertNull(newFile.getModifiedCode());
        assertNull(newFile.getOriginalCode());
    }

    @Test
    public void multipleFieldsSet() {
        fileDiffInfo.setId("file-456");
        fileDiffInfo.setPath("src/Test.java");
        fileDiffInfo.setOperation("modify");
        fileDiffInfo.setOriginalCode("original code");
        fileDiffInfo.setModifiedCode("modified code");

        assertEquals("file-456", fileDiffInfo.getId());
        assertEquals("src/Test.java", fileDiffInfo.getPath());
        assertEquals("modify", fileDiffInfo.getOperation());
        assertEquals("original code", fileDiffInfo.getOriginalCode());
        assertEquals("modified code", fileDiffInfo.getModifiedCode());
    }

    @Test
    public void renameOperation() {
        fileDiffInfo.setOldPath("src/OldName.java");
        fileDiffInfo.setNewPath("src/NewName.java");
        fileDiffInfo.setOperation("rename");

        assertEquals("src/OldName.java", fileDiffInfo.getOldPath());
        assertEquals("src/NewName.java", fileDiffInfo.getNewPath());
        assertEquals("rename", fileDiffInfo.getOperation());
    }
}
