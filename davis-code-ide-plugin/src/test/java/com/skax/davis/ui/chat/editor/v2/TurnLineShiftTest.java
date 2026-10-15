package com.skax.davis.ui.chat.editor.v2;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.ui.chat.editor.v2.TurnLineShift.LineBlock;
import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.diff.model.TurnChangeBlock;
import com.skax.davis.ui.diff.model.TurnFileChange;
import com.skax.davis.ui.diff.model.TurnReview;

/**
 * DC-2861 — 과거 턴 inline diff 줄 위치 이동.
 *
 * <p>재현: 1턴에서 calc.py(13줄)를 만들고 2턴이 6번째 줄 앞에 multiply 5줄을 넣은 뒤 1턴 파일을
 * 다시 열면, 현재 파일(18줄) 위에 1턴 기준 줄 번호(1~13)가 그대로 칠해져 multiply 가 1턴 변경처럼
 * 보이고 1턴에서 만든 14~18줄은 강조가 빠졌다. 이후 턴의 변경 블록만큼 줄을 옮겨야 한다.</p>
 */
class TurnLineShiftTest {

    private static final String PATH = "D:\\ws\\calc.py";

    /** 2턴: 변경 전 6번째 줄 앞에 5줄 삽입 (Runtime insert 블록 규약: oldRange 빈 범위). */
    private static final LineBlock INSERT_MULTIPLY = new LineBlock(6, 5, 6, 10);

    private static List<Integer> range(int from, int to) {
        List<Integer> out = new ArrayList<>();
        for (int i = from; i <= to; i++) out.add(i);
        return out;
    }

    private static List<Integer> concat(List<Integer> a, List<Integer> b) {
        List<Integer> out = new ArrayList<>(a);
        out.addAll(b);
        return out;
    }

    private static TurnChangeBlock block(String kind, int oldStart, int oldEnd, int newStart, int newEnd) {
        TurnChangeBlock b = new TurnChangeBlock();
        b.setKind(kind);
        b.setOldStartLine(oldStart);
        b.setOldEndLine(oldEnd);
        b.setNewStartLine(newStart);
        b.setNewEndLine(newEnd);
        return b;
    }

    private static TurnFileChange file(String operation, TurnChangeBlock... blocks) {
        TurnFileChange f = new TurnFileChange();
        f.setPath(PATH);
        f.setOperation(operation);
        f.setChangeBlocks(new ArrayList<>(Arrays.asList(blocks)));
        return f;
    }

    private static TurnReview review(String turnId, String status, TurnFileChange... files) {
        TurnReview r = new TurnReview();
        r.setTurnId(turnId);
        r.setStatus(status);
        for (TurnFileChange f : files) r.getFiles().add(f);
        return r;
    }

    /** insert 줄 목록만 가진 hunk. */
    private static HunkInfo insertHunk(String id, List<Integer> lines) {
        HunkInfo h = new HunkInfo();
        h.setId(id);
        com.skax.davis.ui.diff.model.HunkHeaderInfo hdr = new com.skax.davis.ui.diff.model.HunkHeaderInfo();
        hdr.setNewStart(lines.get(0));
        hdr.setNewCount(lines.size());
        h.setHeader(hdr);
        for (int line : lines) {
            ChangeInfo c = new ChangeInfo();
            c.setType("insert");
            c.setNewLineNumber(line);
            h.getChanges().add(c);
        }
        return h;
    }

    private static List<Integer> insertLines(List<HunkInfo> hunks) {
        List<Integer> out = new ArrayList<>();
        for (HunkInfo h : hunks) {
            for (ChangeInfo c : h.getChanges()) {
                if ("insert".equals(c.getType())) out.add(c.getNewLineNumber());
            }
        }
        return out;
    }

    // ── 변경 블록 추출 ─────────────────────────────

    @Test
    @DisplayName("구조화 changeBlocks 의 범위를 그대로 쓴다")
    void lineBlocks_structured() {
        List<LineBlock> blocks = TurnLineShift.lineBlocks(file("modify", block("insert", 101, 100, 101, 103)));
        assertEquals("[[101,100→101,103]]", blocks.toString());
    }

    @Test
    @DisplayName("diffText 는 context 줄을 빼고 add/remove 구간만 블록으로 만든다")
    void lineBlocks_diffText() {
        TurnFileChange f = new TurnFileChange();
        f.setDiffText(String.join("\n", "@@ -4,4 +4,5 @@", " a", "-b", "+B1", "+B2", " c", " d"));
        assertEquals("[[5,5→5,6]]", TurnLineShift.lineBlocks(f).toString());
    }

    @Test
    @DisplayName("diffText 의 순수 삽입(-N,0)은 다음 줄 앞 삽입으로 맞춘다")
    void lineBlocks_diffTextPureInsert() {
        TurnFileChange f = new TurnFileChange();
        f.setDiffText(String.join("\n", "@@ -5,0 +6,2 @@", "+x", "+y"));
        assertEquals("[[6,5→6,7]]", TurnLineShift.lineBlocks(f).toString());
    }

    @Test
    @DisplayName("변경 범위를 알 수 없으면 null")
    void lineBlocks_unknown() {
        assertNull(TurnLineShift.lineBlocks(new TurnFileChange()));
    }

    // ── 줄·위치 이동 ─────────────────────────────

    @Test
    @DisplayName("삽입 지점 앞 줄은 그대로, 뒤 줄은 삽입 줄 수만큼 밀린다")
    void shiftLine_insert() {
        List<LineBlock> b = Collections.singletonList(INSERT_MULTIPLY);
        assertEquals(Integer.valueOf(5), TurnLineShift.shiftLine(5, b));
        assertEquals(Integer.valueOf(11), TurnLineShift.shiftLine(6, b));
        assertEquals(Integer.valueOf(18), TurnLineShift.shiftLine(13, b));
    }

    @Test
    @DisplayName("이후 턴이 고치거나 지운 줄은 null, 그 뒤 줄은 줄 수 차이만큼 옮긴다")
    void shiftLine_replaceAndDelete() {
        List<LineBlock> replace = Collections.singletonList(new LineBlock(3, 4, 3, 5));
        assertNull(TurnLineShift.shiftLine(3, replace));
        assertNull(TurnLineShift.shiftLine(4, replace));
        assertEquals(Integer.valueOf(7), TurnLineShift.shiftLine(6, replace));

        List<LineBlock> del = Collections.singletonList(new LineBlock(2, 3, 2, 1));
        assertNull(TurnLineShift.shiftLine(2, del));
        assertEquals(Integer.valueOf(2), TurnLineShift.shiftLine(4, del));
    }

    @Test
    @DisplayName("삭제 위치(이 줄 아래)는 같은 지점 삽입 줄 위에 남고, 수정 구간 안이면 새 시작 직전으로 붙는다")
    void shiftAfterLine() {
        List<LineBlock> b = Collections.singletonList(INSERT_MULTIPLY);
        assertEquals(5, TurnLineShift.shiftAfterLine(5, b));
        assertEquals(11, TurnLineShift.shiftAfterLine(6, b));
        assertEquals(0, TurnLineShift.shiftAfterLine(0, b));

        List<LineBlock> replace = Collections.singletonList(new LineBlock(3, 5, 3, 3));
        assertEquals(2, TurnLineShift.shiftAfterLine(4, replace));
        assertEquals(3, TurnLineShift.shiftAfterLine(5, replace));
    }

    // ── hunk 이동 (calc.py 재현) ─────────────────────────────

    @Test
    @DisplayName("1턴 13줄 강조가 multiply(6~10)를 건너뛰어 1~5, 11~18 로 옮겨진다")
    void shiftHunks_calcScenario() {
        List<HunkInfo> shifted = TurnLineShift.shiftHunks(
            Collections.singletonList(insertHunk("h0", range(1, 13))),
            Collections.singletonList(Collections.singletonList(INSERT_MULTIPLY)), 18);
        assertEquals(concat(range(1, 5), range(11, 18)), insertLines(shifted));
        assertEquals(0, TurnLineShift.firstChangeLine0(shifted));
    }

    @Test
    @DisplayName("이후 턴이 없으면 입력을 그대로 돌려준다")
    void shiftHunks_noLaterTurns() {
        List<HunkInfo> hunks = Collections.singletonList(insertHunk("h0", range(1, 13)));
        assertSame(hunks, TurnLineShift.shiftHunks(hunks, Collections.emptyList(), 13));
    }

    @Test
    @DisplayName("여러 턴을 순서대로 거치고, 남는 줄이 없는 hunk 는 빼고, 문서 밖 줄은 버린다")
    void shiftHunks_multiTurnDropAndClamp() {
        List<List<LineBlock>> later = Arrays.asList(
            Collections.singletonList(INSERT_MULTIPLY),
            Collections.singletonList(new LineBlock(1, 0, 1, 2)));
        List<HunkInfo> shifted = TurnLineShift.shiftHunks(
            Collections.singletonList(insertHunk("h0", range(1, 13))), later, 20);
        assertEquals(concat(range(3, 7), range(13, 20)), insertLines(shifted));

        List<HunkInfo> two = Arrays.asList(insertHunk("a", Collections.singletonList(2)),
            insertHunk("b", Collections.singletonList(10)));
        List<HunkInfo> dropped = TurnLineShift.shiftHunks(two,
            Collections.singletonList(Collections.singletonList(new LineBlock(2, 2, 2, 1))), 12);
        assertEquals(1, dropped.size());
        assertEquals(Collections.singletonList(9), insertLines(dropped));

        List<HunkInfo> clamped = TurnLineShift.shiftHunks(
            Collections.singletonList(insertHunk("h0", range(1, 13))),
            Collections.singletonList(Collections.singletonList(INSERT_MULTIPLY)), 15);
        assertEquals(concat(range(1, 5), range(11, 15)), insertLines(clamped));
    }

    @Test
    @DisplayName("삭제만 남은 hunk 는 삭제 지점(header.newStart)을 옮긴다")
    void shiftHunks_deleteOnlyAnchor() {
        HunkInfo del = StructuredChangeMapper.toHunks(fileWithDeleted()).get(0);
        // 변경 전 9번 줄 하나 삭제 → newRange 빈 범위(8번 줄 아래) → header.newStart = 8
        assertEquals(8, del.getHeader().getNewStart());
        List<HunkInfo> shifted = TurnLineShift.shiftHunks(Collections.singletonList(del),
            Collections.singletonList(Collections.singletonList(INSERT_MULTIPLY)), 30);
        assertEquals(13, shifted.get(0).getHeader().getNewStart());
        assertEquals(1, shifted.get(0).getChanges().size());
    }

    private static TurnFileChange fileWithDeleted() {
        TurnChangeBlock b = block("delete", 9, 9, 9, 8);
        b.setDeletedText("old");
        return file("modify", b);
    }

    @Test
    @DisplayName("2만 줄 × 이후 10턴 × 턴당 100블록도 빠르게 옮긴다")
    void shiftHunks_largeInput() {
        int lines = 20000;
        List<List<LineBlock>> later = new ArrayList<>();
        for (int t = 0; t < 10; t++) {
            List<LineBlock> blocks = new ArrayList<>();
            for (int i = 1; i <= 100; i++) {
                int s = i * lines / 101 + t;
                blocks.add(new LineBlock(s, s + 1, s, s + 4));
            }
            later.add(blocks);
        }
        long t0 = System.nanoTime();
        List<HunkInfo> shifted = TurnLineShift.shiftHunks(
            Collections.singletonList(insertHunk("h0", range(1, lines))), later, lines * 2);
        long ms = (System.nanoTime() - t0) / 1_000_000;
        assertTrue(!shifted.isEmpty());
        assertTrue(ms < 2000, "too slow: " + ms + "ms");
    }

    // ── 이후 턴 수집 ─────────────────────────────

    @Test
    @DisplayName("거부된 턴·되돌린 파일은 빼고, 다른 파일만 고친 턴은 건너뛴다")
    void collectLaterTurns_filters() {
        TurnFileChange other = file("modify", block("insert", 1, 0, 1, 1));
        other.setPath("D:\\ws\\other.py");
        List<TurnReview> later = Arrays.asList(
            review("t2", "ACCEPTED", file("modify", block("insert", 6, 5, 6, 10))),
            review("t3", "REJECTED", file("modify", block("insert", 1, 0, 1, 3))),
            review("t4", "ACCEPTED", file("modify", block("insert", 1, 0, 1, 2))),
            review("t5", "ACCEPTED", other));

        TurnLineShift.LaterTurns got = TurnLineShift.collectLaterTurns(later, "d:/ws/calc.py", null,
            (turnId, path) -> "t4".equals(turnId));
        assertEquals(1, got.blocks.size());
        assertEquals("[[6,5→6,10]]", got.blocks.get(0).toString());
        assertTrue(!got.replaced);
    }

    @Test
    @DisplayName("이후 턴이 파일을 새로 만들었으면 replaced")
    void collectLaterTurns_replaced() {
        TurnLineShift.LaterTurns got = TurnLineShift.collectLaterTurns(
            Collections.singletonList(review("t2", "ACCEPTED", file("create", block("insert", 1, 0, 1, 4)))),
            PATH, null, null);
        assertTrue(got.replaced);
    }

    @Test
    @DisplayName("이후 턴의 변경 범위를 알 수 없으면 옮기지 않는다")
    void collectLaterTurns_unknownRangeNoShift() {
        TurnFileChange unknown = new TurnFileChange();
        unknown.setPath(PATH);
        unknown.setOperation("modify");
        TurnLineShift.LaterTurns got = TurnLineShift.collectLaterTurns(Arrays.asList(
            review("t2", "ACCEPTED", file("modify", block("insert", 6, 5, 6, 10))),
            review("t3", "ACCEPTED", unknown)), PATH, null, null);
        assertTrue(got.blocks.isEmpty());
        assertTrue(!got.replaced);
    }

    @Test
    @DisplayName("다른 대화의 턴은 뒤에 도착했어도 위치 계산에 쓰지 않는다 (예전 대화 재전달 순서 오인 방지)")
    void collectLaterTurns_otherChatSkipped() {
        TurnReview sameChat = review("a2", "ACCEPTED", file("modify", block("insert", 6, 5, 6, 10)));
        sameChat.setChatId("chat-A");
        TurnReview otherChat = review("b1", "ACCEPTED", file("modify", block("insert", 1, 0, 1, 3)));
        otherChat.setChatId("chat-B");

        TurnLineShift.LaterTurns got = TurnLineShift.collectLaterTurns(
            Arrays.asList(otherChat, sameChat), PATH, "chat-A", null);
        assertEquals(1, got.blocks.size());
        assertEquals("[[6,5→6,10]]", got.blocks.get(0).toString());

        TurnLineShift.LaterTurns none = TurnLineShift.collectLaterTurns(
            Collections.singletonList(otherChat), PATH, "chat-A", null);
        assertTrue(none.blocks.isEmpty());
    }
}
