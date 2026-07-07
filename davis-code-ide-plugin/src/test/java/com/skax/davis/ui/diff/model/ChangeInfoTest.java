package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class ChangeInfoTest {

    private ChangeInfo changeInfo;

    @BeforeEach
    public void setUp() {
        changeInfo = new ChangeInfo();
    }

    @Test
    public void type_getSet() {
        changeInfo.setType("context");
        assertEquals("context", changeInfo.getType());
    }

    @Test
    public void type_insert() {
        changeInfo.setType("insert");
        assertEquals("insert", changeInfo.getType());
    }

    @Test
    public void type_delete() {
        changeInfo.setType("delete");
        assertEquals("delete", changeInfo.getType());
    }

    @Test
    public void content_getSet() {
        changeInfo.setContent("public class Main {}");
        assertEquals("public class Main {}", changeInfo.getContent());
    }

    @Test
    public void oldLineNumber_getSet() {
        changeInfo.setOldLineNumber(42);
        assertEquals(42, changeInfo.getOldLineNumber());
    }

    @Test
    public void oldLineNumber_null() {
        assertNull(changeInfo.getOldLineNumber());
    }

    @Test
    public void newLineNumber_getSet() {
        changeInfo.setNewLineNumber(43);
        assertEquals(43, changeInfo.getNewLineNumber());
    }

    @Test
    public void newLineNumber_null() {
        assertNull(changeInfo.getNewLineNumber());
    }

    @Test
    public void defaultValues() {
        ChangeInfo newChange = new ChangeInfo();
        assertNull(newChange.getType());
        assertNull(newChange.getContent());
        assertNull(newChange.getOldLineNumber());
        assertNull(newChange.getNewLineNumber());
    }

    @Test
    public void contextChange() {
        changeInfo.setType("context");
        changeInfo.setContent("existing line");
        changeInfo.setOldLineNumber(10);
        changeInfo.setNewLineNumber(10);

        assertEquals("context", changeInfo.getType());
        assertEquals("existing line", changeInfo.getContent());
        assertEquals(10, changeInfo.getOldLineNumber());
        assertEquals(10, changeInfo.getNewLineNumber());
    }

    @Test
    public void insertChange() {
        changeInfo.setType("insert");
        changeInfo.setContent("new line");
        changeInfo.setNewLineNumber(11);

        assertEquals("insert", changeInfo.getType());
        assertEquals("new line", changeInfo.getContent());
        assertNull(changeInfo.getOldLineNumber());
        assertEquals(11, changeInfo.getNewLineNumber());
    }

    @Test
    public void deleteChange() {
        changeInfo.setType("delete");
        changeInfo.setContent("removed line");
        changeInfo.setOldLineNumber(12);

        assertEquals("delete", changeInfo.getType());
        assertEquals("removed line", changeInfo.getContent());
        assertEquals(12, changeInfo.getOldLineNumber());
        assertNull(changeInfo.getNewLineNumber());
    }

    @Test
    public void multipleChangesIndependent() {
        ChangeInfo change1 = new ChangeInfo();
        change1.setType("insert");
        change1.setContent("line 1");

        ChangeInfo change2 = new ChangeInfo();
        change2.setType("delete");
        change2.setContent("line 2");

        assertEquals("insert", change1.getType());
        assertEquals("delete", change2.getType());
        assertEquals("line 1", change1.getContent());
        assertEquals("line 2", change2.getContent());
    }
}
