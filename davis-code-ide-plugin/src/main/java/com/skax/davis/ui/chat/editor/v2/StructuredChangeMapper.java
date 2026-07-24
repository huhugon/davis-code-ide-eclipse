package com.skax.davis.ui.chat.editor.v2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.HunkHeaderInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.diff.model.TurnChangeBlock;
import com.skax.davis.ui.diff.model.TurnFileChange;

/**
 * 구조화 변경 블록(changeBlocks)을 기존 hunk 시각화 모델({@link HunkInfo} + {@link ChangeInfo})로
 * 변환한다. unified diff 텍스트 재파싱({@link UnifiedDiffParser}) 대신 Runtime이 이미 계산해
 * 보낸 블록을 직접 소비하기 위한 매퍼다 — 시각화 코드({@link TurnInlineDiffManager})는 동일한
 * 모델을 받으므로 데이터 소스만 바뀐다.
 *
 * <p>블록이 없거나(구버전 Runtime) 삭제 원문을 확보할 수 없으면(미해석 ref) 빈 목록을 반환해
 * 호출부가 diffText 재파싱으로 폴백하도록 한다.</p>
 *
 * <p>(주의) Tycho 순수 유닛 테스트 대상 — Eclipse Platform 의존(로거 포함)을 두지 말 것.</p>
 */
public final class StructuredChangeMapper {

    private StructuredChangeMapper() {}

    /** 구조화 변경 블록이 존재하는지. */
    public static boolean hasStructuredBlocks(TurnFileChange file) {
        return file != null && file.getChangeBlocks() != null && !file.getChangeBlocks().isEmpty();
    }

    /**
     * 삭제 라인 원문 확보를 위해 baseline 전문의 ref 해석(turn_fetch_content)이 선행되어야
     * 하는지. deletedText를 쓸 수 없는(없거나 라인 수 불일치) delete/replace 블록이 있는데
     * baseline이 ref 마커로만 온 경우 true.
     */
    public static boolean needsBaselineContent(TurnFileChange file) {
        if (!hasStructuredBlocks(file)) return false;
        if (file.getBaselineText() != null) return false;
        if (file.getBaselineRef() == null) return false;
        for (TurnChangeBlock block : file.getChangeBlocks()) {
            if (block != null && requiresDeletedLines(block) && !isDeletedTextUsable(block)) {
                return true;
            }
        }
        return false;
    }

    /**
     * changeBlocks → HunkInfo 목록 (블록당 hunk 1개, unified diff와 동일한 라인 규약).
     *
     * <p>다음의 경우 빈 목록을 반환한다 (호출부는 diffText 재파싱으로 폴백):</p>
     * <ul>
     *   <li>구조화 블록이 없다 (구버전 Runtime)</li>
     *   <li>모르는 블록 kind가 있다 — 임의 해석하지 않는다</li>
     *   <li>삭제 원문을 채울 수 없는 delete/replace 블록이 있다 (baseline ref 미해석)</li>
     * </ul>
     */
    public static List<HunkInfo> toHunks(TurnFileChange file) {
        if (!hasStructuredBlocks(file)) return Collections.emptyList();
        List<HunkInfo> hunks = new ArrayList<>();
        int seq = 0;
        for (TurnChangeBlock block : file.getChangeBlocks()) {
            if (block == null || !isKnownKind(block.getKind())) {
                return Collections.emptyList();
            }
            List<String> deletedLines = Collections.emptyList();
            if (requiresDeletedLines(block)) {
                deletedLines = resolveDeletedLines(block, file);
                if (deletedLines == null) {
                    return Collections.emptyList();
                }
            }
            hunks.add(toHunk(block, deletedLines, seq++));
        }
        return hunks;
    }

    /**
     * 첫 변경 라인(0-based, 수정본 기준). 파일 열기 직후 커서/스크롤 이동용.
     *
     * <p>렌더링과 같은 유효성 판정을 공유하기 위해 {@link #toHunks} 결과에서 계산한다 —
     * 블록이 폴백 대상(모르는 kind, 삭제 원문 확보 불가 등)이면 -1을 반환해 호출부가
     * diffText 기반 계산으로 함께 폴백하도록 한다 (이동 위치와 표시 소스의 불일치 방지).</p>
     */
    public static int firstChangeLine0(TurnFileChange file) {
        List<HunkInfo> hunks = toHunks(file);
        if (hunks.isEmpty()) return -1;
        HunkInfo first = hunks.get(0);
        // 레거시 diffText 경로(computeFirstChangeLine0)와 동일한 도출:
        // 첫 insert 라인 우선, 없으면(삭제 전용) header.newStart(직전 라인 표기) 폴백.
        for (ChangeInfo c : first.getChanges()) {
            if ("insert".equals(c.getType()) && c.getNewLineNumber() != null) {
                return Math.max(0, c.getNewLineNumber() - 1);
            }
        }
        if (first.getHeader() != null) {
            return Math.max(0, first.getHeader().getNewStart() - 1);
        }
        return -1;
    }

    // ──────────────────────────────────────────────
    //  내부
    // ──────────────────────────────────────────────

    private static boolean isKnownKind(String kind) {
        return TurnChangeBlock.KIND_INSERT.equals(kind)
            || TurnChangeBlock.KIND_DELETE.equals(kind)
            || TurnChangeBlock.KIND_REPLACE.equals(kind);
    }

    private static boolean requiresDeletedLines(TurnChangeBlock block) {
        return TurnChangeBlock.KIND_DELETE.equals(block.getKind())
            || TurnChangeBlock.KIND_REPLACE.equals(block.getKind());
    }

    /**
     * deletedText가 그대로 사용 가능한지 — Runtime 규약은 삭제 라인들을 "\n"으로 join한
     * 문자열이므로 분리 결과의 라인 수가 oldRange 라인 수와 정확히 일치해야 한다.
     * (빈 문자열 = 빈 라인 1줄 삭제. 라인 수가 어긋나면 신뢰하지 않고 baseline 추출로 넘어간다.)
     */
    private static boolean isDeletedTextUsable(TurnChangeBlock block) {
        return block.getDeletedText() != null
            && splitDeletedText(block.getDeletedText()).size() == block.getOldLineCount();
    }

    /**
     * 삭제 라인 원문. 우선순위: 블록의 deletedText(라인 수 일치 시) → baseline 전문에서
     * oldRange 라인 추출. 둘 다 불가능하면 null (폴백 신호 — diffText 재파싱).
     */
    private static List<String> resolveDeletedLines(TurnChangeBlock block, TurnFileChange file) {
        if (isDeletedTextUsable(block)) {
            return splitDeletedText(block.getDeletedText());
        }
        String baseline = file.getBaselineText();
        if (baseline == null) return null;
        List<String> lines = splitLines(baseline);
        int from = block.getOldStartLine();
        int to = block.getOldEndLine();
        if (from < 1 || to < from || to > lines.size()) return null;
        return new ArrayList<>(lines.subList(from - 1, to));
    }

    /**
     * deletedText 라인 분리 — "\n" join 규약이므로 모든 조각이 라인이다.
     * 빈 문자열은 빈 라인 1줄이고, 끝의 빈 조각도 마지막 빈 라인으로 센다
     * ({@link #splitLines}의 파일 전문 규칙과 다른 점). CRLF 잔여 \r은 제거한다.
     */
    static List<String> splitDeletedText(String text) {
        String[] parts = text.split("\n", -1);
        List<String> lines = new ArrayList<>(parts.length);
        for (String part : parts) {
            lines.add(part.endsWith("\r") ? part.substring(0, part.length() - 1) : part);
        }
        return lines;
    }

    /**
     * 라인 분리 (\n / \r\n 모두 지원). 마지막 개행 뒤 빈 조각은 라인으로 세지 않는다
     * — unified diff의 라인 정의와 동일.
     */
    static List<String> splitLines(String text) {
        if (text == null || text.isEmpty()) return Collections.emptyList();
        String[] parts = text.split("\n", -1);
        int count = parts.length;
        if (count > 0 && parts[count - 1].isEmpty()) {
            count--;  // trailing newline
        }
        List<String> lines = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            String line = parts[i];
            if (line.endsWith("\r")) {
                line = line.substring(0, line.length() - 1);
            }
            lines.add(line);
        }
        return lines;
    }

    /**
     * 블록 1개 → hunk 1개. header는 unified diff 규약을 따른다
     * (빈 범위의 시작 라인은 직전 라인 번호로 표기: {@code @@ -l,0 +m,n @@}).
     */
    private static HunkInfo toHunk(TurnChangeBlock block, List<String> deletedLines, int seq) {
        HunkInfo hunk = new HunkInfo();
        hunk.setId("sb-h" + seq);

        HunkHeaderInfo header = new HunkHeaderInfo();
        int oldCount = block.getOldLineCount();
        int newCount = block.getNewLineCount();
        header.setOldStart(oldCount == 0 ? Math.max(0, block.getOldStartLine() - 1) : block.getOldStartLine());
        header.setOldCount(oldCount);
        header.setNewStart(newCount == 0 ? Math.max(0, block.getNewStartLine() - 1) : block.getNewStartLine());
        header.setNewCount(newCount);
        hunk.setHeader(header);

        // unified diff hunk 내부 순서와 동일: delete 라인들 다음 insert 라인들.
        int oldLine = block.getOldStartLine();
        for (String content : deletedLines) {
            ChangeInfo ci = new ChangeInfo();
            ci.setType("delete");
            ci.setContent(content);
            ci.setOldLineNumber(oldLine++);
            hunk.getChanges().add(ci);
        }
        for (int line = block.getNewStartLine(); line <= block.getNewEndLine(); line++) {
            ChangeInfo ci = new ChangeInfo();
            ci.setType("insert");
            // 시각화는 라인 번호만 사용한다 (본문은 에디터가 이미 표시 중인 디스크 내용).
            ci.setContent("");
            ci.setNewLineNumber(line);
            hunk.getChanges().add(ci);
        }
        return hunk;
    }
}
