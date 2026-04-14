package com.skax.davis.ui.chat.service.merge;

import java.util.ArrayList;
import java.util.List;

import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.HunkInfo;

/**
 * 단일 HunkInfo를 StringBuilder 버퍼에 적용하는 순수 함수 유틸리티.
 *
 * all-or-nothing 시멘틱:
 *   1. 먼저 모든 ChangeInfo를 검증 (delete/context 라인 내용 비교)
 *   2. 모두 통과 시에만 실제 수정 적용
 *   3. 검증 실패 시 HunkApplyException throw, 버퍼는 미변경
 *
 * 라인 번호는 1-based (ChangeInfo.oldLineNumber/newLineNumber 관례).
 *
 * <p><b>입력 계약 (Runtime CS 형식 전제):</b>
 * <ul>
 *   <li>ChangeInfo 목록은 unified diff 관례대로 <b>oldLineNumber 오름차순</b>이어야 한다.
 *       즉 context/delete가 순서대로 나열되고, insert는 그 사이에 끼어 있는 형태여야 한다.</li>
 *   <li>각 hunk는 최소 하나의 context 또는 delete를 포함하여 위치가 앵커링되어야 한다.
 *       <b>insert-only hunk는 파일 맨 앞에 삽입되는 초기화 케이스(빈 버퍼)로만 지원</b>한다.
 *       비어 있지 않은 버퍼 + insert-only hunk 조합은 위치가 불명확하므로 권장하지 않는다.</li>
 *   <li>버퍼 텍스트는 LF (\n) 개행을 전제한다. CRLF가 섞이면 라인 매칭이 실패할 수 있으므로
 *       호출자가 사전 정규화해야 한다.</li>
 * </ul>
 *
 * <p>예외 발생 시 {@link HunkApplyException#getFailedLineNumber()} 가 {@code -1}이면
 * "oldLineNumber가 null이었음"을 의미한다.
 */
public final class HunkApplier {

    // DCI-667 진단: 새 fix가 빌드에 포함되었는지 한 번만 확인하기 위한 마커
    private static volatile boolean LOADED_MARKER_PRINTED = false;

    private HunkApplier() {}

    public static void apply(String filePath, StringBuilder buffer, HunkInfo hunk) {
        if (!LOADED_MARKER_PRINTED) {
            LOADED_MARKER_PRINTED = true;
            System.out.println("[HunkApplier-DCI667] CRLF-fix v2 loaded (build " + System.currentTimeMillis() + ")");
        }

        List<String> lines = splitLines(buffer);

        // [1단계: 검증]
        try {
            validate(filePath, hunk, lines);
        } catch (HunkApplyException ex) {
            // [DCI-667 진단] 어떤 라인이 어떻게 mismatch 났는지 raw 바이트까지 출력
            System.out.println("[HunkApplier-DCI667] VALIDATION FAILED: " + ex.getMessage());
            int failLine = ex.getFailedLineNumber();
            if (failLine >= 1 && failLine <= lines.size()) {
                String actual = lines.get(failLine - 1);
                System.out.println("[HunkApplier-DCI667]   buffer line[" + failLine + "] (len=" + actual.length() + ") = "
                    + escapeForLog(actual));
                String expected = ex.getExpectedContent();
                System.out.println("[HunkApplier-DCI667]   expected         (len=" + (expected == null ? -1 : expected.length()) + ") = "
                    + escapeForLog(expected));
            }
            throw ex;
        }

        // [2단계: 적용]
        List<String> result = applyValidated(hunk, lines);

        // 버퍼 전체 갱신
        buffer.setLength(0);
        buffer.append(joinLines(result));
    }

    /**
     * [DCI-667 진단용] 라인 내용을 가시화 (CRLF/탭/공백 끝 등 보이지 않는 문자 표시)
     */
    private static String escapeForLog(String s) {
        if (s == null) return "<null>";
        StringBuilder sb = new StringBuilder();
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '\r') sb.append("\\r");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\t') sb.append("\\t");
            else sb.append(c);
        }
        sb.append('"');
        return sb.toString();
    }

    private static void validate(String filePath, HunkInfo hunk, List<String> lines) {
        List<ChangeInfo> changes = hunk.getChanges();
        for (ChangeInfo ch : changes) {
            String type = ch.getType();
            if ("insert".equals(type)) continue;  // insert는 내용 검증 대상 아님

            Integer oldLine = ch.getOldLineNumber();
            if (oldLine == null || oldLine < 1 || oldLine > lines.size()) {
                throw new HunkApplyException(filePath, hunk.getId(),
                    oldLine == null ? -1 : oldLine,
                    ch.getContent(), null,
                    "out-of-range");
            }
            String actual = lines.get(oldLine - 1);
            // DCI-667: ChangeInfo.content는 Runtime이 CRLF 디프 텍스트를 split할 때
            // \r을 떼지 않고 보낼 수 있음. 양쪽 다 \r 제거 후 비교한다.
            String expected = stripCr(ch.getContent() == null ? "" : ch.getContent());
            if (!expected.equals(actual)) {
                throw new HunkApplyException(filePath, hunk.getId(),
                    oldLine, expected, actual,
                    "content-mismatch");
            }
        }
    }

    private static List<String> applyValidated(HunkInfo hunk, List<String> lines) {
        List<String> result = new ArrayList<>();
        List<ChangeInfo> changes = hunk.getChanges();

        int oldIdx = 0;  // 0-based

        // hunk가 다루는 최소 oldLineNumber 이전 라인은 그대로 복사
        int minOldLine = Integer.MAX_VALUE;
        for (ChangeInfo ch : changes) {
            Integer n = ch.getOldLineNumber();
            if (n != null && n < minOldLine) minOldLine = n;
        }
        while (oldIdx < minOldLine - 1 && oldIdx < lines.size()) {
            result.add(lines.get(oldIdx));
            oldIdx++;
        }

        // hunk 내 변경 적용
        // DCI-667: ChangeInfo.content에 \r이 묻어 있을 수 있으므로 stripCr 후 저장 → workingBuffer LF 일관성 유지
        for (ChangeInfo ch : changes) {
            String type = ch.getType();
            if ("context".equals(type)) {
                result.add(stripCr(ch.getContent() == null ? "" : ch.getContent()));
                oldIdx++;
            } else if ("delete".equals(type)) {
                oldIdx++;  // skip (삭제)
            } else if ("insert".equals(type)) {
                result.add(stripCr(ch.getContent() == null ? "" : ch.getContent()));
            }
        }

        // hunk 이후 남은 라인은 그대로 복사
        while (oldIdx < lines.size()) {
            result.add(lines.get(oldIdx));
            oldIdx++;
        }

        return result;
    }

    /**
     * 개행 문자로 라인을 분리. 마지막 trailing newline은 빈 라인으로 취급하지 않는다.
     */
    private static List<String> splitLines(StringBuilder buffer) {
        List<String> result = new ArrayList<>();
        if (buffer.length() == 0) return result;
        String text = buffer.toString();
        int start = 0;
        for (int i = 0; i < text.length(); i++) {
            if (text.charAt(i) == '\n') {
                result.add(stripCr(text.substring(start, i)));
                start = i + 1;
            }
        }
        if (start <= text.length()) {
            String last = stripCr(text.substring(start));
            if (!last.isEmpty()) result.add(last);
        }
        return result;
    }

    /**
     * DCI-667: 라인 끝 공백류(\r, space, \t) 제거.
     *
     * <p>비교/저장 모두에 사용되며, 다음 케이스를 매칭시키기 위함:
     * <ul>
     *   <li>CRLF 파일에서 \r이 라인 끝에 남는 경우</li>
     *   <li>LLM이 trailing space/tab을 제거하거나 추가한 경우</li>
     *   <li>빈 줄에 들여쓰기 공백이 있는지 없는지 차이</li>
     * </ul>
     *
     * <p>들여쓰기(leading whitespace)는 보존하므로 다른 라인을 잘못 매칭할 위험은 거의 없다.
     * 라인 끝에 의미 있는 공백이 있는 코드는 매우 드물다 (Markdown 강제 줄바꿈 외 거의 없음).
     */
    private static String stripCr(String line) {
        if (line == null || line.isEmpty()) return line == null ? "" : line;
        int end = line.length();
        while (end > 0) {
            char c = line.charAt(end - 1);
            if (c == '\r' || c == ' ' || c == '\t') {
                end--;
            } else {
                break;
            }
        }
        return end == line.length() ? line : line.substring(0, end);
    }

    private static String joinLines(List<String> lines) {
        if (lines.isEmpty()) return "";
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < lines.size(); i++) {
            if (i > 0) sb.append('\n');
            sb.append(lines.get(i));
        }
        return sb.toString();
    }

    /**
     * DCI-667: 텍스트 정규화 — CRLF→LF 변환 + 각 라인 끝 공백류 제거.
     *
     * <p>DiffMergeEngine이 originalCode 저장 시 사용한다. workingBuffer는 HunkApplier.apply가
     * splitLines를 거치며 자동으로 같은 형태로 정규화되므로, 양쪽 비교가 일관된다.
     *
     * @param text 원본 텍스트 (null 허용)
     * @return 정규화된 텍스트 (null 입력은 빈 문자열로 변환)
     */
    public static String normalizeForCompare(String text) {
        if (text == null || text.isEmpty()) return "";
        // CRLF/CR → LF
        String lf = text;
        if (lf.indexOf('\r') >= 0) {
            lf = lf.replace("\r\n", "\n").replace("\r", "\n");
        }
        // splitLines + joinLines로 trailing whitespace 정규화
        StringBuilder buf = new StringBuilder(lf);
        List<String> lines = splitLines(buf);
        return joinLines(lines);
    }
}
