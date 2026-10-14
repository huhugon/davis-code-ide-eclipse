package com.skax.davis.ui.chat.editor.v2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.function.BiPredicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.HunkHeaderInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.diff.model.TurnChangeBlock;
import com.skax.davis.ui.diff.model.TurnFileChange;
import com.skax.davis.ui.diff.model.TurnReview;

/**
 * DC-2861 — 과거 턴 inline diff 의 줄 번호를 현재 문서 위치로 옮긴다.
 *
 * <p>과거 턴 파일을 다시 열면 에디터는 현재 파일을 보여 주는데, 그 턴의 hunk 줄 번호는 턴 직후
 * 파일 기준이다. 이후 턴들의 변경 블록(oldRange → newRange)을 순서대로 적용해 줄 번호를 현재 위치로
 * 옮기고, 이후 턴이 다시 고치거나 지운 줄은 그 턴의 변경이 아니므로 뺀다.</p>
 *
 * <p>전문(baseline/afterContent)은 쓰지 않는다 — 변경 블록만으로 계산하므로 파일 크기와 무관하고,
 * Runtime 이 다음 턴 시작 시 이전 턴 스토어를 지운 뒤에도 동작한다.</p>
 *
 * <p>줄 규약: 1-based inclusive, 빈 범위는 end == start - 1 (삽입·삭제 지점).</p>
 *
 * <p>(주의) Tycho 순수 유닛 테스트 대상 — Eclipse Platform 의존(로거 포함)을 두지 말 것.</p>
 */
public final class TurnLineShift {

    private static final Pattern HUNK_HEADER =
        Pattern.compile("^@@\\s+-(\\d+)(?:,(\\d+))?\\s+\\+(\\d+)(?:,(\\d+))?\\s+@@");

    private TurnLineShift() {}

    /** 한 변경 블록의 변경 전/후 줄 범위. */
    public static final class LineBlock {
        final int oldStart;
        final int oldEnd;
        final int newStart;
        final int newEnd;

        public LineBlock(int oldStart, int oldEnd, int newStart, int newEnd) {
            this.oldStart = oldStart;
            this.oldEnd = oldEnd;
            this.newStart = newStart;
            this.newEnd = newEnd;
        }

        int oldCount() { return Math.max(0, oldEnd - oldStart + 1); }

        int newCount() { return Math.max(0, newEnd - newStart + 1); }

        @Override
        public String toString() {
            return "[" + oldStart + "," + oldEnd + "→" + newStart + "," + newEnd + "]";
        }
    }

    /** {@link #collectLaterTurns} 결과. */
    public static final class LaterTurns {
        /** 이후 턴들의 변경 블록(오래된 순). 비어 있으면 옮기지 않는다. */
        public final List<List<LineBlock>> blocks;
        /** 이후 턴이 파일을 새로 만들거나 지워 그 턴의 줄이 남아 있지 않다 — 표시하지 않는다. */
        public final boolean replaced;

        LaterTurns(List<List<LineBlock>> blocks, boolean replaced) {
            this.blocks = blocks;
            this.replaced = replaced;
        }
    }

    /**
     * 그 턴 뒤에 도착한 review 들(오래된 순)에서 같은 파일을 고친 변경 블록을 모은다.
     *
     * <ul>
     *   <li>다른 대화의 턴은 뺀다 — 캐시는 대화를 바꿔도 비워지지 않아, 예전 대화를 열면 그 대화의 과거 턴이
     *       재전달되며 나중에 도착한 것처럼 보인다. 도착 순서가 시간 순서인 것은 같은 대화 안에서뿐이다.</li>
     *   <li>REJECTED/REJECTING 턴과 {@code isReverted(turnId, path)} 가 true 인 파일(되돌림)은 뺀다.</li>
     *   <li>이후 턴이 파일을 새로 만들거나(create) 지웠으면(delete) {@code replaced}.</li>
     *   <li>이후 턴의 변경 범위를 알 수 없으면 옮기지 않는다(빈 blocks) — 기존 표시를 유지한다.</li>
     * </ul>
     *
     * @param chatId 그 턴의 대화. null 이면 대화로 거르지 않는다.
     */
    public static LaterTurns collectLaterTurns(List<TurnReview> laterReviews, String absolutePath, String chatId,
                                               BiPredicate<String, String> isReverted) {
        List<List<LineBlock>> out = new ArrayList<>();
        if (laterReviews == null || absolutePath == null) return new LaterTurns(out, false);
        for (TurnReview review : laterReviews) {
            if (review == null) continue;
            if (chatId != null && review.getChatId() != null && !chatId.equals(review.getChatId())) continue;
            String st = review.getStatus();
            if ("REJECTED".equals(st) || "REJECTING".equals(st)) continue;
            TurnFileChange match = null;
            for (TurnFileChange f : review.getFilesUnmodifiable()) {
                if (samePath(absolutePath, f.getPath())) { match = f; break; }
            }
            if (match == null) continue;
            if (isReverted != null && isReverted.test(review.getTurnId(), match.getPath())) continue;
            String op = match.getOperation();
            if ("create".equals(op) || "delete".equals(op)) return new LaterTurns(new ArrayList<>(), true);
            List<LineBlock> blocks = lineBlocks(match);
            if (blocks == null) return new LaterTurns(new ArrayList<>(), false);
            out.add(blocks);
        }
        return new LaterTurns(out, false);
    }

    /** 같은 파일 경로인가 — 구분자와 Windows 드라이브·대소문자 차이는 무시한다. */
    public static boolean samePath(String a, String b) {
        if (a == null || b == null) return false;
        if (a.equals(b)) return true;
        return a.replace('\\', '/').equalsIgnoreCase(b.replace('\\', '/'));
    }

    /**
     * 파일 항목의 변경 블록(oldStart 순). 구조화 changeBlocks 우선, 없으면 diffText 파싱.
     * 둘 다 없으면 null — 그 턴이 파일을 어떻게 바꿨는지 알 수 없다.
     */
    public static List<LineBlock> lineBlocks(TurnFileChange file) {
        if (file == null) return null;
        List<LineBlock> out = new ArrayList<>();
        if (StructuredChangeMapper.hasStructuredBlocks(file)) {
            for (TurnChangeBlock b : file.getChangeBlocks()) {
                if (b == null) continue;
                out.add(new LineBlock(b.getOldStartLine(), b.getOldEndLine(), b.getNewStartLine(), b.getNewEndLine()));
            }
        } else if (file.getDiffText() != null && !file.getDiffText().isEmpty()) {
            out.addAll(blocksFromDiffText(file.getDiffText()));
        } else {
            return null;
        }
        out.sort(Comparator.comparingInt(b -> b.oldStart));
        return out;
    }

    /** unified diff 를 연속 add/remove 구간 단위 블록으로 쪼갠다. context 줄은 블록이 아니다. */
    static List<LineBlock> blocksFromDiffText(String diffText) {
        List<LineBlock> out = new ArrayList<>();
        int o = 0;
        int n = 0;
        int openOld = -1;
        int openNew = -1;
        boolean inHunk = false;
        for (String raw : diffText.split("\n", -1)) {
            String line = raw.endsWith("\r") ? raw.substring(0, raw.length() - 1) : raw;
            if (line.startsWith("---") || line.startsWith("+++")) continue;
            Matcher m = HUNK_HEADER.matcher(line);
            if (m.find()) {
                if (openOld >= 0) { out.add(new LineBlock(openOld, o - 1, openNew, n - 1)); openOld = -1; }
                int oldStart = Integer.parseInt(m.group(1));
                int oldCount = m.group(2) != null ? Integer.parseInt(m.group(2)) : 1;
                int newStart = Integer.parseInt(m.group(3));
                int newCount = m.group(4) != null ? Integer.parseInt(m.group(4)) : 1;
                // 빈 쪽의 start 는 "직전 줄" 표기(-N,0 / +N,0)라 다음 줄 번호로 맞춘다.
                o = oldCount == 0 ? oldStart + 1 : oldStart;
                n = newCount == 0 ? newStart + 1 : newStart;
                inHunk = true;
                continue;
            }
            if (!inHunk || line.isEmpty()) continue;
            char ch = line.charAt(0);
            if (ch == ' ') {
                if (openOld >= 0) { out.add(new LineBlock(openOld, o - 1, openNew, n - 1)); openOld = -1; }
                o++;
                n++;
            } else if (ch == '-' || ch == '+') {
                if (openOld < 0) { openOld = o; openNew = n; }
                if (ch == '-') o++; else n++;
            }
        }
        if (openOld >= 0) out.add(new LineBlock(openOld, o - 1, openNew, n - 1));
        return out;
    }

    /** 변경 전 파일의 줄(1-based)을 변경 후 파일의 줄로 옮긴다. 블록 안(수정·삭제됨)이면 null. */
    public static Integer shiftLine(int line, List<LineBlock> blocks) {
        int delta = 0;
        for (LineBlock b : blocks) {
            if (b.oldCount() == 0) {
                // 순수 삽입 — old 줄 oldStart 앞에 들어간다.
                if (line >= b.oldStart) { delta += b.newCount(); continue; }
                break;
            }
            if (line > b.oldEnd) { delta += b.newCount() - b.oldCount(); continue; }
            if (line >= b.oldStart) return null;
            break;
        }
        return line + delta;
    }

    /**
     * "이 줄 아래" 위치(0 = 1번 줄 위)를 옮긴다. 위치가 이후 수정 구간 안에 들어가면 그 구간의
     * 새 시작 직전으로 붙인다. 위치와 같은 지점에 삽입된 줄은 위치 아래에 둔다.
     */
    public static int shiftAfterLine(int afterLine, List<LineBlock> blocks) {
        int delta = 0;
        for (LineBlock b : blocks) {
            if (b.oldCount() == 0) {
                if (b.oldStart - 1 < afterLine) { delta += b.newCount(); continue; }
                break;
            }
            if (b.oldEnd <= afterLine) { delta += b.newCount() - b.oldCount(); continue; }
            if (b.oldStart <= afterLine) return Math.max(0, b.newStart - 1);
            break;
        }
        return Math.max(0, afterLine + delta);
    }

    /**
     * 그 턴 직후 기준 hunk 들을 이후 턴들의 변경 블록(오래된 순)으로 옮긴 새 hunk 목록.
     *
     * <ul>
     *   <li>insert 줄: 옮긴 위치로 바꾸고, 이후 턴이 고친 줄과 현재 문서 밖 줄은 뺀다.</li>
     *   <li>delete 줄(삭제 원문): 그대로 둔다. header.newStart 는 삭제 지점("이 줄 아래")을 옮긴 값이다
     *       — insert 가 모두 빠진 hunk 는 delete-only 로 그려진다.</li>
     *   <li>표시할 insert·delete 가 하나도 남지 않은 hunk 는 뺀다.</li>
     * </ul>
     * 이후 턴이 없으면 입력을 그대로 돌려준다.
     */
    public static List<HunkInfo> shiftHunks(List<HunkInfo> hunks, List<List<LineBlock>> laterTurns, int lineCount) {
        if (hunks == null || laterTurns == null || laterTurns.isEmpty()) return hunks;
        List<HunkInfo> out = new ArrayList<>();
        for (HunkInfo hunk : hunks) {
            List<ChangeInfo> deletes = new ArrayList<>();
            List<Integer> inserts = new ArrayList<>();
            for (ChangeInfo c : hunk.getChanges()) {
                if ("delete".equals(c.getType())) {
                    deletes.add(c);
                } else if ("insert".equals(c.getType()) && c.getNewLineNumber() != null) {
                    inserts.add(c.getNewLineNumber());
                }
            }
            List<Integer> shifted = shiftLines(inserts, laterTurns, lineCount);
            if (shifted.isEmpty() && deletes.isEmpty()) continue;

            HunkHeaderInfo src = hunk.getHeader();
            HunkHeaderInfo header = new HunkHeaderInfo();
            if (src != null) {
                header.setOldStart(src.getOldStart());
                header.setOldCount(src.getOldCount());
                header.setSectionHeader(src.getSectionHeader());
            }
            if (!shifted.isEmpty()) {
                header.setNewStart(shifted.get(0));
                header.setNewCount(shifted.size());
            } else {
                // 삭제 지점: insert 가 있던 hunk 는 첫 insert 줄 위, delete-only 는 header.newStart(직전 줄 표기).
                int after = src == null ? 0
                    : (src.getNewCount() == 0 ? src.getNewStart() : src.getNewStart() - 1);
                for (List<LineBlock> blocks : laterTurns) after = shiftAfterLine(after, blocks);
                header.setNewStart(Math.min(after, Math.max(0, lineCount)));
                header.setNewCount(0);
            }

            HunkInfo copy = new HunkInfo();
            copy.setId(hunk.getId());
            copy.setHeader(header);
            List<ChangeInfo> changes = new ArrayList<>(deletes);
            for (Integer line : shifted) {
                ChangeInfo ci = new ChangeInfo();
                ci.setType("insert");
                ci.setContent("");
                ci.setNewLineNumber(line);
                changes.add(ci);
            }
            copy.setChanges(changes);
            out.add(copy);
        }
        return out;
    }

    /**
     * 정렬된 줄 목록을 턴마다 한 번씩 옮긴다. 줄마다 {@link #shiftLine} 을 부르면 줄 수 × 블록 수가
     * 되므로, 정렬된 줄과 정렬된 블록을 함께 한 번만 훑는다. 옮겨도 순서가 유지된다.
     */
    static List<Integer> shiftLines(List<Integer> lines, List<List<LineBlock>> laterTurns, int lineCount) {
        List<Integer> current = new ArrayList<>(lines);
        Collections.sort(current);
        for (List<LineBlock> blocks : laterTurns) {
            List<Integer> next = new ArrayList<>(current.size());
            int i = 0;
            int delta = 0;
            for (int line : current) {
                boolean changedLater = false;
                while (i < blocks.size()) {
                    LineBlock b = blocks.get(i);
                    if (b.oldCount() == 0) {
                        if (line >= b.oldStart) { delta += b.newCount(); i++; continue; }
                        break;
                    }
                    if (line > b.oldEnd) { delta += b.newCount() - b.oldCount(); i++; continue; }
                    changedLater = line >= b.oldStart;
                    break;
                }
                if (!changedLater) next.add(line + delta);
            }
            current = next;
        }
        List<Integer> out = new ArrayList<>(current.size());
        for (int line : current) {
            if (line >= 1 && line <= lineCount) out.add(line);
        }
        return out;
    }

    /**
     * 첫 변경 줄(0-based). 첫 hunk 의 첫 insert 줄, 없으면(삭제 전용) header.newStart 직전 줄 표기를 쓴다
     * — {@link StructuredChangeMapper#firstChangeLine0} 과 같은 도출. hunk 가 없으면 -1.
     */
    public static int firstChangeLine0(List<HunkInfo> hunks) {
        if (hunks == null || hunks.isEmpty()) return -1;
        HunkInfo first = hunks.get(0);
        for (ChangeInfo c : first.getChanges()) {
            if ("insert".equals(c.getType()) && c.getNewLineNumber() != null) {
                return Math.max(0, c.getNewLineNumber() - 1);
            }
        }
        return first.getHeader() != null ? Math.max(0, first.getHeader().getNewStart() - 1) : -1;
    }
}
