package com.skax.davis.ui.diff.model;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

public class HunkHeaderInfoTest {

    private HunkHeaderInfo hunkHeaderInfo;

    @BeforeEach
    public void setUp() {
        hunkHeaderInfo = new HunkHeaderInfo();
    }

    @Test
    public void oldStart_getSet() {
        hunkHeaderInfo.setOldStart(10);
        assertEquals(10, hunkHeaderInfo.getOldStart());
    }

    @Test
    public void oldStart_zero() {
        hunkHeaderInfo.setOldStart(0);
        assertEquals(0, hunkHeaderInfo.getOldStart());
    }

    @Test
    public void oldCount_getSet() {
        hunkHeaderInfo.setOldCount(5);
        assertEquals(5, hunkHeaderInfo.getOldCount());
    }

    @Test
    public void oldCount_zero() {
        hunkHeaderInfo.setOldCount(0);
        assertEquals(0, hunkHeaderInfo.getOldCount());
    }

    @Test
    public void newStart_getSet() {
        hunkHeaderInfo.setNewStart(15);
        assertEquals(15, hunkHeaderInfo.getNewStart());
    }

    @Test
    public void newStart_zero() {
        hunkHeaderInfo.setNewStart(0);
        assertEquals(0, hunkHeaderInfo.getNewStart());
    }

    @Test
    public void newCount_getSet() {
        hunkHeaderInfo.setNewCount(7);
        assertEquals(7, hunkHeaderInfo.getNewCount());
    }

    @Test
    public void newCount_zero() {
        hunkHeaderInfo.setNewCount(0);
        assertEquals(0, hunkHeaderInfo.getNewCount());
    }

    @Test
    public void sectionHeader_getSet() {
        hunkHeaderInfo.setSectionHeader("public class Main {");
        assertEquals("public class Main {", hunkHeaderInfo.getSectionHeader());
    }

    @Test
    public void sectionHeader_null() {
        assertNull(hunkHeaderInfo.getSectionHeader());
    }

    @Test
    public void defaultValues() {
        HunkHeaderInfo newHeader = new HunkHeaderInfo();
        assertEquals(0, newHeader.getOldStart());
        assertEquals(0, newHeader.getOldCount());
        assertEquals(0, newHeader.getNewStart());
        assertEquals(0, newHeader.getNewCount());
        assertNull(newHeader.getSectionHeader());
    }

    @Test
    public void typicalHunkHeader() {
        hunkHeaderInfo.setOldStart(1);
        hunkHeaderInfo.setOldCount(10);
        hunkHeaderInfo.setNewStart(1);
        hunkHeaderInfo.setNewCount(12);
        hunkHeaderInfo.setSectionHeader("public static void main");

        assertEquals(1, hunkHeaderInfo.getOldStart());
        assertEquals(10, hunkHeaderInfo.getOldCount());
        assertEquals(1, hunkHeaderInfo.getNewStart());
        assertEquals(12, hunkHeaderInfo.getNewCount());
        assertEquals("public static void main", hunkHeaderInfo.getSectionHeader());
    }

    @Test
    public void largeLineNumbers() {
        hunkHeaderInfo.setOldStart(1000);
        hunkHeaderInfo.setOldCount(500);
        hunkHeaderInfo.setNewStart(2000);
        hunkHeaderInfo.setNewCount(600);

        assertEquals(1000, hunkHeaderInfo.getOldStart());
        assertEquals(500, hunkHeaderInfo.getOldCount());
        assertEquals(2000, hunkHeaderInfo.getNewStart());
        assertEquals(600, hunkHeaderInfo.getNewCount());
    }

    @Test
    public void emptyChange() {
        hunkHeaderInfo.setOldStart(50);
        hunkHeaderInfo.setOldCount(0);
        hunkHeaderInfo.setNewStart(50);
        hunkHeaderInfo.setNewCount(5);

        assertEquals(0, hunkHeaderInfo.getOldCount());
        assertEquals(5, hunkHeaderInfo.getNewCount());
    }
}
