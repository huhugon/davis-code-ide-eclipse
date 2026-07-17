package com.skax.davis.ui.chat.editor.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.diff.model.TurnChangeBlock;
import com.skax.davis.ui.diff.model.TurnFileChange;

/**
 * 구조화 변경 블록(changeBlocks) → hunk 시각화 모델 매핑 검증.
 *
 * <p>inline diff 시각화(TurnInlineDiffManager)는 HunkInfo/ChangeInfo만 소비하므로,
 * 이 매핑이 unified diff 파싱 결과와 같은 형태를 내면 데이터 소스 전환이 렌더링을
 * 보존한다. 폴백 신호(빈 목록) 조건도 함께 고정한다.</p>
 */
class StructuredChangeMapperTest {

    private static TurnChangeBlock block(String kind, int oldStart, int oldEnd,
                                         int newStart, int newEnd, String deletedText) {
        TurnChangeBlock b = new TurnChangeBlock();
        b.setKind(kind);
        b.setOldStartLine(oldStart);
        b.setOldEndLine(oldEnd);
        b.setNewStartLine(newStart);
        b.setNewEndLine(newEnd);
        b.setDeletedText(deletedText);
        return b;
    }

    private static TurnFileChange fileWith(TurnChangeBlock... blocks) {
        TurnFileChange f = new TurnFileChange();
        f.setPath("/ws/a.py");
        f.setChangeBlocks(Arrays.asList(blocks));
        return f;
    }

    private static List<ChangeInfo> changesOf(HunkInfo hunk, String type) {
        List<ChangeInfo> out = new java.util.ArrayList<>();
        for (ChangeInfo c : hunk.getChanges()) {
            if (type.equals(c.getType())) out.add(c);
        }
        return out;
    }

    @Test
    @DisplayName("replace 블록 — delete(원문 포함) + insert 라인으로 매핑, header는 unified diff 규약")
    void replaceBlock_mapsDeleteAndInsert() {
        // 픽스처 turn_changes files[0]과 동일한 모양: 2행 replace
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_REPLACE, 2, 2, 2, 2, "    pass"));

        List<HunkInfo> hunks = StructuredChangeMapper.toHunks(file);

        assertEquals(1, hunks.size());
        HunkInfo hunk = hunks.get(0);
        assertEquals(2, hunk.getHeader().getOldStart());
        assertEquals(1, hunk.getHeader().getOldCount());
        assertEquals(2, hunk.getHeader().getNewStart());
        assertEquals(1, hunk.getHeader().getNewCount());

        List<ChangeInfo> deletes = changesOf(hunk, "delete");
        assertEquals(1, deletes.size());
        assertEquals("    pass", deletes.get(0).getContent());
        assertEquals(2, deletes.get(0).getOldLineNumber().intValue());

        List<ChangeInfo> inserts = changesOf(hunk, "insert");
        assertEquals(1, inserts.size());
        assertEquals(2, inserts.get(0).getNewLineNumber().intValue());
    }

    @Test
    @DisplayName("insert 블록(빈 old 범위) — 삽입 라인 번호와 header 표기(@@ -l,0 +m,n @@)가 맞아야 함")
    void insertBlock_emptyOldRange() {
        // 픽스처 turn_changes files[1]과 동일한 모양: baseline 100행 뒤에 101..103 삽입
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_INSERT, 101, 100, 101, 103, null));

        List<HunkInfo> hunks = StructuredChangeMapper.toHunks(file);

        assertEquals(1, hunks.size());
        HunkInfo hunk = hunks.get(0);
        // 빈 범위의 시작은 직전 라인 번호로 표기 (unified diff: -100,0)
        assertEquals(100, hunk.getHeader().getOldStart());
        assertEquals(0, hunk.getHeader().getOldCount());
        assertEquals(101, hunk.getHeader().getNewStart());
        assertEquals(3, hunk.getHeader().getNewCount());

        assertTrue(changesOf(hunk, "delete").isEmpty());
        List<ChangeInfo> inserts = changesOf(hunk, "insert");
        assertEquals(3, inserts.size());
        assertEquals(101, inserts.get(0).getNewLineNumber().intValue());
        assertEquals(103, inserts.get(2).getNewLineNumber().intValue());
    }

    @Test
    @DisplayName("delete 블록(빈 new 범위) — 삭제 원문 라인 + delete-only 앵커(header.newStart)")
    void deleteBlock_deletedTextLines() {
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_DELETE, 5, 7, 5, 4, "a\nb\nc"));

        List<HunkInfo> hunks = StructuredChangeMapper.toHunks(file);

        assertEquals(1, hunks.size());
        HunkInfo hunk = hunks.get(0);
        assertEquals(5, hunk.getHeader().getOldStart());
        assertEquals(3, hunk.getHeader().getOldCount());
        // delete-only 앵커: unified diff 규약대로 직전 라인 (+4,0)
        assertEquals(4, hunk.getHeader().getNewStart());
        assertEquals(0, hunk.getHeader().getNewCount());

        List<ChangeInfo> deletes = changesOf(hunk, "delete");
        assertEquals(3, deletes.size());
        assertEquals("a", deletes.get(0).getContent());
        assertEquals(5, deletes.get(0).getOldLineNumber().intValue());
        assertEquals("c", deletes.get(2).getContent());
        assertEquals(7, deletes.get(2).getOldLineNumber().intValue());
        assertTrue(changesOf(hunk, "insert").isEmpty());
    }

    @Test
    @DisplayName("CRLF deletedText — 라인 분리 시 \\r 제거 (\"\\n\" join 규약이라 모든 조각이 라인)")
    void deletedText_crlfNormalized() {
        // CRLF 파일의 삭제 라인 2줄을 "\n"으로 join하면 "x\r\ny\r" 형태가 된다.
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_DELETE, 1, 2, 1, 0, "x\r\ny\r"));

        List<HunkInfo> hunks = StructuredChangeMapper.toHunks(file);

        List<ChangeInfo> deletes = changesOf(hunks.get(0), "delete");
        assertEquals(2, deletes.size());
        assertEquals("x", deletes.get(0).getContent());
        assertEquals("y", deletes.get(1).getContent());
    }

    @Test
    @DisplayName("빈 라인 1줄 삭제 — deletedText=\"\"는 빈 라인 1줄이며 폴백 신호가 아님")
    void blankLineDelete_emptyDeletedTextIsOneLine() {
        // "\n".join([""]) == "" — 빈 문자열은 삭제 없음이 아니라 빈 라인 1줄 삭제다.
        // 폴백(빈 목록)으로 오인되면 이 삭제 표시가 통째로 사라진다.
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_DELETE, 3, 3, 3, 2, ""));

        List<HunkInfo> hunks = StructuredChangeMapper.toHunks(file);

        assertEquals(1, hunks.size());
        List<ChangeInfo> deletes = changesOf(hunks.get(0), "delete");
        assertEquals(1, deletes.size());
        assertEquals("", deletes.get(0).getContent());
        assertEquals(3, deletes.get(0).getOldLineNumber().intValue());
    }

    @Test
    @DisplayName("deletedText 라인 수 불일치 — baseline 전문이 있으면 baseline 추출을 우선")
    void deletedTextCountMismatch_prefersBaselineSlice() {
        // oldRange는 2줄인데 deletedText는 1줄 → deletedText를 신뢰하지 않는다.
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_REPLACE, 2, 3, 2, 2, "onlyone"));
        file.setBaselineText("l1\nl2\nl3\nl4");

        List<ChangeInfo> deletes = changesOf(StructuredChangeMapper.toHunks(file).get(0), "delete");
        assertEquals(2, deletes.size());
        assertEquals("l2", deletes.get(0).getContent());
        assertEquals("l3", deletes.get(1).getContent());
    }

    @Test
    @DisplayName("deletedText 라인 수 불일치 + baseline 없음 — 폴백 신호(빈 목록) + ref 해석 대상 승격")
    void deletedTextCountMismatch_withoutBaseline_fallsBack() {
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_REPLACE, 2, 3, 2, 2, "onlyone"));

        assertTrue(StructuredChangeMapper.toHunks(file).isEmpty());

        // baseline이 ref로만 오면 해석 대상이 되어야 한다 (해석 후 baseline 추출 경로).
        file.setBaselineRef("ref-1");
        assertTrue(StructuredChangeMapper.needsBaselineContent(file));
    }

    @Test
    @DisplayName("deletedText 없음 + baseline 전문(inline) — oldRange 라인을 baseline에서 추출")
    void missingDeletedText_slicedFromBaseline() {
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_DELETE, 2, 3, 2, 1, null));
        file.setBaselineText("l1\nl2\nl3\nl4");

        List<HunkInfo> hunks = StructuredChangeMapper.toHunks(file);

        List<ChangeInfo> deletes = changesOf(hunks.get(0), "delete");
        assertEquals(2, deletes.size());
        assertEquals("l2", deletes.get(0).getContent());
        assertEquals("l3", deletes.get(1).getContent());
    }

    @Test
    @DisplayName("deletedText 없음 + baseline이 미해석 ref — 빈 목록(폴백 신호) + needsBaselineContent=true")
    void missingDeletedText_unresolvedRef_fallsBack() {
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_DELETE, 2, 3, 2, 1, null));
        file.setBaselineRef("sha256-of-baseline");

        assertTrue(StructuredChangeMapper.needsBaselineContent(file));
        assertTrue(StructuredChangeMapper.toHunks(file).isEmpty());
    }

    @Test
    @DisplayName("baseline 범위 밖 oldRange — 임의 해석하지 않고 폴백")
    void baselineSliceOutOfRange_fallsBack() {
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_DELETE, 10, 12, 10, 9, null));
        file.setBaselineText("only\nthree\nlines");

        assertTrue(StructuredChangeMapper.toHunks(file).isEmpty());
    }

    @Test
    @DisplayName("모르는 블록 kind — 임의 해석하지 않고 전체 폴백")
    void unknownKind_fallsBack() {
        TurnFileChange file = fileWith(
            block(TurnChangeBlock.KIND_INSERT, 1, 0, 1, 1, null),
            block("move", 3, 4, 3, 4, null));

        assertTrue(StructuredChangeMapper.toHunks(file).isEmpty());
    }

    @Test
    @DisplayName("구조화 블록 없음 — hasStructuredBlocks=false, toHunks 빈 목록, firstChangeLine0=-1")
    void noBlocks_signalsLegacyFallback() {
        TurnFileChange legacy = new TurnFileChange();
        legacy.setDiffText("@@ -1 +1 @@\n-a\n+b");

        assertFalse(StructuredChangeMapper.hasStructuredBlocks(legacy));
        assertFalse(StructuredChangeMapper.needsBaselineContent(legacy));
        assertTrue(StructuredChangeMapper.toHunks(legacy).isEmpty());
        assertEquals(-1, StructuredChangeMapper.firstChangeLine0(legacy));
        assertEquals(-1, StructuredChangeMapper.firstChangeLine0(null));
    }

    @Test
    @DisplayName("needsBaselineContent — deletedText/inline baseline/insert 전용이면 false")
    void needsBaselineContent_falseCases() {
        TurnFileChange withDeletedText = fileWith(
            block(TurnChangeBlock.KIND_REPLACE, 1, 1, 1, 1, "old"));
        withDeletedText.setBaselineRef("ref-1");
        assertFalse(StructuredChangeMapper.needsBaselineContent(withDeletedText));

        TurnFileChange withInlineBaseline = fileWith(
            block(TurnChangeBlock.KIND_DELETE, 1, 1, 1, 0, null));
        withInlineBaseline.setBaselineText("old");
        assertFalse(StructuredChangeMapper.needsBaselineContent(withInlineBaseline));

        TurnFileChange insertOnly = fileWith(
            block(TurnChangeBlock.KIND_INSERT, 5, 4, 5, 6, null));
        insertOnly.setBaselineRef("ref-2");
        assertFalse(StructuredChangeMapper.needsBaselineContent(insertOnly));
    }

    @Test
    @DisplayName("firstChangeLine0 — 첫 블록의 수정본 기준 시작 라인(0-based)")
    void firstChangeLine0_perKind() {
        assertEquals(1, StructuredChangeMapper.firstChangeLine0(
            fileWith(block(TurnChangeBlock.KIND_REPLACE, 2, 2, 2, 2, "x"))));
        assertEquals(100, StructuredChangeMapper.firstChangeLine0(
            fileWith(block(TurnChangeBlock.KIND_INSERT, 101, 100, 101, 103, null))));
        // 삭제 전용: 직전 라인 앵커 (new 5..4 → 1-based 4 → 0-based 3)
        assertEquals(3, StructuredChangeMapper.firstChangeLine0(
            fileWith(block(TurnChangeBlock.KIND_DELETE, 5, 7, 5, 4, "a\nb\nc"))));
    }

    @Test
    @DisplayName("firstChangeLine0 — 렌더링 폴백 조건과 동일하게 -1 (이동 위치·표시 소스 일치)")
    void firstChangeLine0_gatedByHunkUsability() {
        // 모르는 kind 블록: 렌더링은 diffText로 폴백하므로 이동 위치도 diffText 경로를 따라야 한다.
        TurnFileChange unknownKind = fileWith(block("move", 3, 4, 3, 4, null));
        unknownKind.setDiffText("@@ -50 +50 @@\n-a\n+b");
        assertEquals(-1, StructuredChangeMapper.firstChangeLine0(unknownKind));

        // 미해석 ref로 삭제 원문 확보 불가: 마찬가지로 -1 → 호출부 diffText 계산 폴백.
        TurnFileChange unresolvedRef = fileWith(block(TurnChangeBlock.KIND_DELETE, 2, 3, 2, 1, null));
        unresolvedRef.setBaselineRef("ref-x");
        unresolvedRef.setDiffText("@@ -2,2 +1,0 @@\n-l2\n-l3");
        assertEquals(-1, StructuredChangeMapper.firstChangeLine0(unresolvedRef));
    }

    @Test
    @DisplayName("splitLines — 빈 문자열/마지막 개행 처리 (baseline 전문 규칙)")
    void splitLines_edges() {
        assertTrue(StructuredChangeMapper.splitLines("").isEmpty());
        assertTrue(StructuredChangeMapper.splitLines(null).isEmpty());
        assertEquals(Arrays.asList("a", "b"), StructuredChangeMapper.splitLines("a\nb\n"));
        assertEquals(Arrays.asList("a", "", "b"), StructuredChangeMapper.splitLines("a\n\nb"));
    }

    @Test
    @DisplayName("splitDeletedText — \"\\n\" join 규약: 모든 조각이 라인 (빈 문자열 = 빈 라인 1줄)")
    void splitDeletedText_joinConvention() {
        assertEquals(Arrays.asList(""), StructuredChangeMapper.splitDeletedText(""));
        assertEquals(Arrays.asList("a"), StructuredChangeMapper.splitDeletedText("a"));
        // 끝의 빈 조각도 마지막 빈 라인이다 ("a"와 "" 두 줄 삭제) — splitLines와 다른 점.
        assertEquals(Arrays.asList("a", ""), StructuredChangeMapper.splitDeletedText("a\n"));
        assertEquals(Arrays.asList("x", "y"), StructuredChangeMapper.splitDeletedText("x\r\ny\r"));
    }
}
