package com.skax.davis.ui.chat.editor.v2;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.HunkHeaderInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Diff Engine V2 (DC-603): Runtime이 difflib.unified_diff로 생성한 unified diff 텍스트를
 * 표시 전용 hunk 모델({@link HunkInfo} + {@link ChangeInfo})로 변환한다.
 *
 * <p>{@link com.skax.davis.ui.chat.editor.DiffPaintListener}가 이 모델로 정확한
 * +/- 라인 표시를 그린다 — 결정 단위가 아니라 렌더링 데이터다 (ADR-038 §1).</p>
 *
 * <p>지원 형식: ``@@ -origStart[,origCount] +newStart[,newCount] @@``.</p>
 */
public final class UnifiedDiffParser {

    private static final Pattern HUNK_HEADER =
        Pattern.compile("^@@\\s*-(\\d+)(?:,(\\d+))?\\s*\\+(\\d+)(?:,(\\d+))?\\s*@@.*$");

    private static final Logger logger = LoggerFactory.getLogger(UnifiedDiffParser.class);

    private UnifiedDiffParser() {}

    public static List<HunkInfo> parseHunks(String diffText) {
        List<HunkInfo> hunks = new ArrayList<>();
        if (diffText == null || diffText.isEmpty()) return hunks;

        // [DC-603 debug] 입력 dump
        logger.info("[V2-parse] diffText length=" + diffText.length() + " sample(0..400):\n"
            + diffText.substring(0, Math.min(400, diffText.length())));

        HunkInfo current = null;
        int curOldLine = 1;
        int curNewLine = 1;
        int hunkSeq = 0;

        for (String line : diffText.split("\n", -1)) {
            if (line.startsWith("---") || line.startsWith("+++")) continue;
            if (line.startsWith("@@")) {
                Matcher m = HUNK_HEADER.matcher(line);
                if (!m.find()) continue;
                int origStart = Integer.parseInt(m.group(1));
                int origCount = m.group(2) != null ? Integer.parseInt(m.group(2)) : 1;
                int newStart = Integer.parseInt(m.group(3));
                int newCount = m.group(4) != null ? Integer.parseInt(m.group(4)) : 1;
                curOldLine = origStart;
                curNewLine = newStart;
                current = new HunkInfo();
                current.setId("v2-h" + (hunkSeq++));
                HunkHeaderInfo header = new HunkHeaderInfo();
                header.setOldStart(origStart);
                header.setOldCount(origCount);
                header.setNewStart(newStart);
                header.setNewCount(newCount);
                current.setHeader(header);
                hunks.add(current);
                continue;
            }
            if (current == null) continue;
            if (line.isEmpty()) continue;
            char ch = line.charAt(0);
            String content = line.length() > 1 ? line.substring(1) : "";
            ChangeInfo ci = new ChangeInfo();
            ci.setContent(content);
            if (ch == ' ') {
                ci.setType("context");
                ci.setOldLineNumber(curOldLine++);
                ci.setNewLineNumber(curNewLine++);
            } else if (ch == '-') {
                ci.setType("delete");
                ci.setOldLineNumber(curOldLine++);
            } else if (ch == '+') {
                ci.setType("insert");
                ci.setNewLineNumber(curNewLine++);
            } else {
                // "\ No newline at end of file" 같은 라인 — 무시.
                continue;
            }
            current.getChanges().add(ci);
        }
        // [DC-603 debug] 파싱 결과 dump
        for (HunkInfo h : hunks) {
            HunkHeaderInfo hh = h.getHeader();
            int inserts = 0, deletes = 0;
            for (ChangeInfo c : h.getChanges()) {
                if ("insert".equals(c.getType())) inserts++;
                else if ("delete".equals(c.getType())) deletes++;
            }
            logger.info("[V2-parse] hunk " + h.getId()
                + " header=-" + (hh != null ? hh.getOldStart() : -1) + "," + (hh != null ? hh.getOldCount() : -1)
                + " +" + (hh != null ? hh.getNewStart() : -1) + "," + (hh != null ? hh.getNewCount() : -1)
                + " inserts=" + inserts + " deletes=" + deletes
                + " changes=" + h.getChanges().size());
        }
        return hunks;
    }
}
