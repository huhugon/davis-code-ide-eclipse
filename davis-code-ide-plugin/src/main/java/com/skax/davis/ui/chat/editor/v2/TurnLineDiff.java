package com.skax.davis.ui.chat.editor.v2;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Diff Engine V2 (DC-603): turn 시작 시점 원본 텍스트와 현재 디스크 (혹은 에디터 widget) 텍스트
 * 사이의 line-level diff를 LCS(Longest Common Subsequence)로 계산한다.
 *
 * <p>V1의 hunk 단위 모델과 달리 V2 inline diff는 시각 표시만 필요하므로 단순한
 * "added line set" + "deletion anchor list"만 노출한다. 버튼/번호/네비게이션 등은 없다.</p>
 *
 * <p>큰 파일에서는 O(n*m) 메모리 비용이 부담스러우므로 임계치를 넘으면 빈 결과를
 * 돌려준다 — 이 경우 IDE는 inline 시각화를 비활성화한다 (파일은 그냥 열린다).</p>
 */
public final class TurnLineDiff {

    /** O(n*m) LCS table 최대 셀 수. 약 1M셀 (3.5K x 3.5K) — Java int[][] ≈ 4MB. */
    private static final int MAX_CELLS = 1_000_000;

    private TurnLineDiff() {}

    /**
     * 결과 데이터: 현재 텍스트 기준 ADDED/MODIFIED 라인 인덱스 집합 + 삭제된 라인이 있던
     * 위치(현재 텍스트의 ADDED 가운데 anchor) 표시용 리스트. anchor는 0-based 현재 라인.
     */
    public static final class Result {
        public final Set<Integer> changedLines; // 현재 텍스트에서 추가/수정으로 강조할 라인 (0-based)
        public final List<Integer> deletionAnchors; // 삭제된 줄이 원래 있었던 자리의 현재 라인 (0-based; 시각 마커용)
        public final boolean truncated; // 입력 크기 초과로 LCS 계산을 건너뛰었는지

        public Result(Set<Integer> changedLines, List<Integer> deletionAnchors, boolean truncated) {
            this.changedLines = changedLines;
            this.deletionAnchors = deletionAnchors;
            this.truncated = truncated;
        }

        public static Result empty(boolean truncated) {
            return new Result(Collections.emptySet(), Collections.emptyList(), truncated);
        }
    }

    /**
     * Runtime이 difflib.unified_diff로 생성한 unified diff 텍스트를 파싱해 결과를 만든다.
     *
     * <p>LCS보다 신뢰성이 높다 — Runtime이 가진 정확한 원본/수정본 기준의 diff이며 IDE는
     * tab/space 변환, trailing whitespace 차이 등으로 노이즈를 만들지 않는다.</p>
     *
     * <p>Hunk header 형식: ``@@ -origStart,origCount +newStart,newCount @@``.
     * 카운트가 1이면 ``,1``이 생략될 수 있어 둘 다 처리한다.</p>
     */
    public static Result fromUnifiedDiff(String diffText) {
        if (diffText == null || diffText.isEmpty()) return Result.empty(false);
        java.util.Set<Integer> added = new java.util.HashSet<>();
        java.util.List<Integer> deletionAnchors = new java.util.ArrayList<>();
        int curNewLine = -1; // 0-based; 다음 +/space 라인이 위치할 곳
        for (String line : diffText.split("\n", -1)) {
            if (line.startsWith("@@")) {
                int plusIdx = line.indexOf('+');
                if (plusIdx < 0) continue;
                int end = line.length();
                int commaIdx = line.indexOf(',', plusIdx);
                int spaceIdx = line.indexOf(' ', plusIdx);
                if (commaIdx > 0 && (spaceIdx < 0 || commaIdx < spaceIdx)) end = commaIdx;
                else if (spaceIdx > 0) end = spaceIdx;
                try {
                    int newStart = Integer.parseInt(line.substring(plusIdx + 1, end).trim());
                    curNewLine = Math.max(0, newStart - 1);
                } catch (NumberFormatException e) {
                    // hunk parsing 실패 → 해당 hunk 무시
                }
                continue;
            }
            if (line.startsWith("+++") || line.startsWith("---")) continue;
            if (line.isEmpty()) continue;
            char ch = line.charAt(0);
            if (ch == '+') {
                if (curNewLine >= 0) added.add(curNewLine);
                if (curNewLine >= 0) curNewLine++;
            } else if (ch == '-') {
                if (curNewLine >= 0) deletionAnchors.add(curNewLine);
                // new file 라인은 진행 안 함
            } else if (ch == ' ') {
                if (curNewLine >= 0) curNewLine++;
            }
        }
        return new Result(added, deletionAnchors, false);
    }

    /**
     * 두 텍스트의 line-level LCS diff를 계산한다.
     *
     * @param original turn 시작 시점 원본 (null이면 CREATE — 모든 현재 라인이 ADDED)
     * @param current 현재 widget 또는 디스크 텍스트
     */
    public static Result compute(String original, String current) {
        String[] curr = splitLines(current);
        if (original == null) {
            // CREATE — 전체 ADDED
            Set<Integer> all = new HashSet<>();
            for (int i = 0; i < curr.length; i++) all.add(i);
            return new Result(all, Collections.emptyList(), false);
        }
        String[] orig = splitLines(original);
        int n = orig.length;
        int m = curr.length;
        if (n == 0 && m == 0) return Result.empty(false);

        // 크기 가드 — LCS 메모리 폭증 방지
        long cells = (long) (n + 1) * (m + 1);
        if (cells > MAX_CELLS) {
            return Result.empty(true);
        }

        // 빠른 경로: 동일 텍스트
        if (n == m) {
            boolean identical = true;
            for (int i = 0; i < n; i++) {
                if (!orig[i].equals(curr[i])) { identical = false; break; }
            }
            if (identical) return Result.empty(false);
        }

        // 표준 LCS DP
        int[][] lcs = new int[n + 1][m + 1];
        for (int i = 1; i <= n; i++) {
            String[] origLines = orig;
            for (int j = 1; j <= m; j++) {
                if (origLines[i - 1].equals(curr[j - 1])) {
                    lcs[i][j] = lcs[i - 1][j - 1] + 1;
                } else {
                    int top = lcs[i - 1][j];
                    int left = lcs[i][j - 1];
                    lcs[i][j] = top >= left ? top : left;
                }
            }
        }

        Set<Integer> changed = new HashSet<>();
        List<Integer> deletionAnchors = new ArrayList<>();

        // 역추적: i,j를 끝에서부터 줄여가며 ADDED/DELETED 표시
        int i = n;
        int j = m;
        while (i > 0 || j > 0) {
            if (i > 0 && j > 0 && orig[i - 1].equals(curr[j - 1])) {
                i--;
                j--;
            } else if (j > 0 && (i == 0 || lcs[i][j - 1] >= lcs[i - 1][j])) {
                // 현재 라인 j-1은 ADDED (원본에 없던 라인)
                changed.add(j - 1);
                j--;
            } else if (i > 0) {
                // 원본 i-1은 삭제됨. 현재 텍스트에서 그 자리에 anchor를 잡는다 (= j 위치).
                // j는 현재 텍스트에서 다음에 매칭될 라인의 index. 삭제 anchor를 j로 둔다 (마커).
                deletionAnchors.add(j);
                i--;
            } else {
                break; // safety
            }
        }

        return new Result(changed, deletionAnchors, false);
    }

    private static String[] splitLines(String text) {
        if (text == null || text.isEmpty()) return new String[0];
        // CRLF/CR 정규화 — Runtime은 LF, SWT StyledText는 플랫폼/원본에 따라 CRLF가 섞일 수 있다.
        // 정규화 없이 split하면 라인 끝에 \r 잔존으로 거의 모든 라인이 미스매치 처리된다.
        String normalized = text;
        if (normalized.indexOf('\r') >= 0) {
            normalized = normalized.replace("\r\n", "\n").replace('\r', '\n');
        }
        // 마지막 trailing newline까지 정확히 분리하려면 limit=-1 사용.
        return normalized.split("\n", -1);
    }
}
