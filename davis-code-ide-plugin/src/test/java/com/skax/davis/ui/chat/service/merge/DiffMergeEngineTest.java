package com.skax.davis.ui.chat.service.merge;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.service.merge.support.ChangeSetBuilder;
import com.skax.davis.ui.chat.service.merge.support.HunkBuilder;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;

class DiffMergeEngineTest {

    private DiffMergeEngine engine;

    @BeforeEach
    public void setUp() {
        engine = new DiffMergeEngine();
    }

    // === IT-07: 첫 CS 도착 ===

    @Test
    public void it07_firstChangeSet_initializes() {
        String original = "A\nB\nC\nD\nE";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .build();

        MergeResult result = engine.initialize("cs1", cs1);

        assertEquals(MergeStatus.SUCCESS, result.getStatus("Foo.java"));
        assertEquals("A\nX\nC\nD\nE", engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === IT-01: Case 1 비겹침 ===

    @Test
    public void it01_nonOverlapping_bothApplied() {
        String original = buildOriginal(60);
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(10, 10, "L10")
                    .delete(11, "L11")
                    .insert(11, "X11")
                    .context(12, 12, "L12")
                    .build())
            .build();
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .context(50, 50, "L50")
                    .delete(51, "L51")
                    .insert(51, "Y51")
                    .context(52, 52, "L52")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        MergeResult result = engine.applyIncremental("cs1", cs2);

        String buf = engine.getWorkingBuffer("cs1", "Foo.java");
        assertTrue(buf.contains("X11"));
        assertTrue(buf.contains("Y51"));
        assertFalse(buf.contains("\nL11\n"));
        assertFalse(buf.contains("\nL51\n"));
        assertEquals(MergeStatus.SUCCESS, result.getStatus("Foo.java"));
    }

    private static String buildOriginal(int numLines) {
        StringBuilder sb = new StringBuilder();
        for (int i = 1; i <= numLines; i++) {
            if (i > 1) sb.append('\n');
            sb.append(String.format("L%02d", i));
        }
        return sb.toString();
    }

    // === IT-02: Case 2 완전 겹침 ===

    @Test
    public void it02_completeOverlap() {
        String original = "A\nB\nC\nD\nE";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .delete(3, "C")
                    .insert(2, "X")
                    .insert(3, "Y")
                    .insert(4, "Z")
                    .context(4, 5, "D")
                    .build())
            .build();
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .context(1, 1, "A")
                    .delete(2, "X")
                    .delete(3, "Y")
                    .delete(4, "Z")
                    .insert(2, "W")
                    .context(5, 3, "D")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        engine.applyIncremental("cs1", cs2);

        assertEquals("A\nW\nD\nE", engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === IT-03: Case 3 부분 겹침 ===

    @Test
    public void it03_partialOverlap() {
        String original = "A\nB\nC\nD\nE\nF\nG";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .delete(3, "C")
                    .delete(4, "D")
                    .delete(5, "E")
                    .insert(2, "X")
                    .insert(3, "Y")
                    .context(6, 4, "F")
                    .build())
            .build();
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .context(2, 2, "X")
                    .delete(3, "Y")
                    .delete(4, "F")
                    .insert(3, "W")
                    .insert(4, "V")
                    .context(5, 5, "G")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        engine.applyIncremental("cs1", cs2);

        assertEquals("A\nX\nW\nV\nG", engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === IT-04: Case 4 왔다갔다 ===

    @Test
    public void it04_nonSequentialJumps() {
        String original = buildOriginal(60);

        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(49, 49, "L49")
                    .delete(50, "L50")
                    .insert(50, "M50")
                    .context(51, 51, "L51")
                    .build())
            .build();

        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .context(9, 9, "L09")
                    .delete(10, "L10")
                    .insert(10, "M10")
                    .context(11, 11, "L11")
                    .build())
            .build();

        ChangeSetInfo cs3 = ChangeSetBuilder.of("cs3")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h3")
                    .context(49, 49, "L49")
                    .delete(50, "M50")
                    .insert(50, "N50")
                    .context(51, 51, "L51")
                    .build())
            .build();

        ChangeSetInfo cs4 = ChangeSetBuilder.of("cs4")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h4")
                    .context(29, 29, "L29")
                    .delete(30, "L30")
                    .insert(30, "M30")
                    .context(31, 31, "L31")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        engine.applyIncremental("cs1", cs2);
        engine.applyIncremental("cs1", cs3);
        engine.applyIncremental("cs1", cs4);

        String buf = engine.getWorkingBuffer("cs1", "Foo.java");
        assertTrue(buf.contains("M10"));
        assertTrue(buf.contains("M30"));
        assertTrue(buf.contains("N50"));
        assertFalse(buf.contains("\nL10\n"));
        assertFalse(buf.contains("\nL30\n"));
        assertFalse(buf.contains("\nL50\n"));
        assertFalse(buf.contains("\nM50\n"));
    }

    // === IT-05: Case 5 수정 후 전체 삭제 ===

    @Test
    public void it05_modifyThenDeleteAll() {
        String original = "A\nB\nC\nD\nE";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .build();
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .delete(1, "A")
                    .delete(2, "X")
                    .delete(3, "C")
                    .delete(4, "D")
                    .delete(5, "E")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        engine.applyIncremental("cs1", cs2);

        assertEquals("", engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === IT-06: Case 6 같은 영역 3회 연속 수정 ===

    @Test
    public void it06_sameRegionThreeEdits() {
        String original = "A\nB\nC";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .build();
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .context(1, 1, "A")
                    .delete(2, "X")
                    .insert(2, "Y")
                    .context(3, 3, "C")
                    .build())
            .build();
        ChangeSetInfo cs3 = ChangeSetBuilder.of("cs3")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h3")
                    .context(1, 1, "A")
                    .delete(2, "Y")
                    .insert(2, "Z")
                    .context(3, 3, "C")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        engine.applyIncremental("cs1", cs2);
        engine.applyIncremental("cs1", cs3);

        assertEquals("A\nZ\nC", engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === regenerateMerged: merged hunks 생성 검증 ===

    @Test
    public void regenerateMerged_singleFile_producesUnifiedHunk() {
        String original = "A\nB\nC";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        ChangeSetInfo merged = engine.regenerateMerged("cs1");

        assertNotNull(merged);
        assertEquals(1, merged.getFiles().size());
        FileDiffInfo mf = merged.getFiles().get(0);
        assertEquals("Foo.java", mf.getPath());
        assertEquals("A\nX\nC", mf.getModifiedCode());
        assertTrue(mf.getHunks().size() >= 1);
    }

    @Test
    public void regenerateMerged_noChanges_producesEmptyHunks() {
        String original = "A\nB\nC";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original)
            .build();

        engine.initialize("cs1", cs1);
        ChangeSetInfo merged = engine.regenerateMerged("cs1");

        FileDiffInfo mf = merged.getFiles().get(0);
        assertEquals(0, mf.getHunks().size());
        assertEquals("A\nB\nC", mf.getModifiedCode());
    }

    // === FB-01: CS2 실패 → 파일 단위 폴백 ===

    @Test
    public void fb01_cs2ValidationFails_workingBufferUnchanged() {
        String original = "A\nB\nC";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .build();
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .delete(2, "Y")
                    .insert(2, "Z")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        MergeResult result = engine.applyIncremental("cs1", cs2);

        assertEquals(MergeStatus.FALLBACK, result.getStatus("Foo.java"));
        assertEquals("A\nX\nC", engine.getWorkingBuffer("cs1", "Foo.java"));
        assertTrue(result.getWarnings().containsKey("Foo.java"));
    }

    // === FB-02: 폴백 후 CS3 정상 적용 ===

    @Test
    public void fb02_fallbackThenRecover() {
        String original = "A\nB\nC";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .build();
        ChangeSetInfo cs2Fail = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .delete(2, "WRONG")
                    .build())
            .build();
        ChangeSetInfo cs3 = ChangeSetBuilder.of("cs3")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h3")
                    .context(2, 2, "X")
                    .delete(3, "C")
                    .insert(3, "Z")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        MergeResult r2 = engine.applyIncremental("cs1", cs2Fail);
        assertEquals(MergeStatus.FALLBACK, r2.getStatus("Foo.java"));

        MergeResult r3 = engine.applyIncremental("cs1", cs3);
        assertEquals(MergeStatus.SUCCESS, r3.getStatus("Foo.java"));
        assertEquals("A\nX\nZ", engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === FB-03: 폴백 후 재실패 ===

    @Test
    public void fb03_fallbackThenAnotherFailure() {
        String original = "A\nB\nC";
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", original,
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .build();
        ChangeSetInfo cs2Fail = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2").delete(2, "WRONG").build())
            .build();
        ChangeSetInfo cs3Fail = ChangeSetBuilder.of("cs3")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h3").delete(1, "ALSO-WRONG").build())
            .build();

        engine.initialize("cs1", cs1);
        engine.applyIncremental("cs1", cs2Fail);
        MergeResult r3 = engine.applyIncremental("cs1", cs3Fail);

        assertEquals(MergeStatus.FALLBACK, r3.getStatus("Foo.java"));
        assertEquals("A\nX\nC", engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === FB-04: 파일 A 성공 + 파일 B 실패 ===

    @Test
    public void fb04_oneFileSuccess_oneFileFallback() {
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("fa", "A.java", "A\nB\nC",
                HunkBuilder.of("ha1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .file("fb", "B.java", "P\nQ\nR",
                HunkBuilder.of("hb1")
                    .context(1, 1, "P")
                    .delete(2, "Q")
                    .insert(2, "Y")
                    .context(3, 3, "R")
                    .build())
            .build();
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("fa", "A.java", null,
                HunkBuilder.of("ha2")
                    .context(2, 2, "X")
                    .delete(3, "C")
                    .insert(3, "Z")
                    .build())
            .file("fb", "B.java", null,
                HunkBuilder.of("hb2")
                    .delete(2, "WRONG")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        MergeResult result = engine.applyIncremental("cs1", cs2);

        assertEquals(MergeStatus.SUCCESS, result.getStatus("A.java"));
        assertEquals(MergeStatus.FALLBACK, result.getStatus("B.java"));
        assertEquals("A\nX\nZ", engine.getWorkingBuffer("cs1", "A.java"));
        assertEquals("P\nY\nR", engine.getWorkingBuffer("cs1", "B.java"));
    }

    // === FB-05: originalCode null → 폴백 ===

    @Test
    public void fb05_nullOriginalCode_fallback() {
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h1")
                    .delete(1, "A")
                    .build())
            .build();

        MergeResult result = engine.initialize("cs1", cs1);

        assertEquals(MergeStatus.FALLBACK, result.getStatus("Foo.java"));
    }

    // === FB-05b: initialize FALLBACK 후 applyIncremental 재시도 (회귀 방지) ===

    @Test
    public void fb05b_initializeFallback_thenIncrementalRetry_noNpe() {
        // CS1: delete 내용 불일치 → FALLBACK, workMap에 원본 유지
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", "A\nB\nC",
                HunkBuilder.of("h1")
                    .delete(1, "WRONG")
                    .build())
            .build();
        // CS2: CS1 실패 후 원본 기준으로 올바른 hunk 적용
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("f1", "Foo.java", null,
                HunkBuilder.of("h2")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .context(3, 3, "C")
                    .build())
            .build();

        MergeResult r1 = engine.initialize("cs1", cs1);
        assertEquals(MergeStatus.FALLBACK, r1.getStatus("Foo.java"));
        // 핵심: workMap에 원본이 등록되어 있어야 한다 (NPE 방지)
        assertEquals("A\nB\nC", engine.getWorkingBuffer("cs1", "Foo.java"));

        // applyIncremental 재시도 — NPE 없이 정상 동작해야 함
        MergeResult r2 = engine.applyIncremental("cs1", cs2);
        assertEquals(MergeStatus.SUCCESS, r2.getStatus("Foo.java"));
        assertEquals("A\nX\nC", engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === FB-06: 새 파일 추가 (CREATE) ===

    @Test
    public void fb06_newFileInSecondChangeSet() {
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("fa", "A.java", "A\nB",
                HunkBuilder.of("ha1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .build())
            .build();
        ChangeSetInfo cs2 = ChangeSetBuilder.of("cs2")
            .file("fb", "B.java", "",
                HunkBuilder.of("hb1")
                    .insert(1, "new1")
                    .insert(2, "new2")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        MergeResult result = engine.applyIncremental("cs1", cs2);

        assertEquals(MergeStatus.SUCCESS, result.getStatus("B.java"));
        assertEquals("new1\nnew2", engine.getWorkingBuffer("cs1", "B.java"));
        assertEquals("A\nX", engine.getWorkingBuffer("cs1", "A.java"));
    }

    // === FB-07: clear() ===

    @Test
    public void fb07_clearReleasesAllBuffers() {
        ChangeSetInfo cs1 = ChangeSetBuilder.of("cs1")
            .file("f1", "Foo.java", "A\nB",
                HunkBuilder.of("h1")
                    .context(1, 1, "A")
                    .delete(2, "B")
                    .insert(2, "X")
                    .build())
            .build();

        engine.initialize("cs1", cs1);
        assertNotNull(engine.getWorkingBuffer("cs1", "Foo.java"));

        engine.clear();

        assertNull(engine.getWorkingBuffer("cs1", "Foo.java"));
    }

    // === IT-08: release()는 지정된 CS만 해제 ===

    @Test
    public void it08_releaseKeepsOtherChangeSets() {
        engine.initialize("cs1", ChangeSetBuilder.of("cs1")
            .file("f1", "A.java", "A", HunkBuilder.of("h").insert(2, "Z").build())
            .build());
        engine.initialize("cs2", ChangeSetBuilder.of("cs2")
            .file("f2", "B.java", "B", HunkBuilder.of("h").insert(2, "Y").build())
            .build());

        engine.release("cs1");

        assertNull(engine.getWorkingBuffer("cs1", "A.java"));
        assertNotNull(engine.getWorkingBuffer("cs2", "B.java"));
    }
}
