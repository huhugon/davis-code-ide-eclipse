package com.skax.davis.ui.chat.markdown;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 마크다운 텍스트를 단락으로 분리하는 유틸리티 클래스입니다.
 *
 * <p><strong>분리 규칙:</strong>
 * <ul>
 *   <li>코드블록 종료 후 빈 줄: {@code ```\n\n}</li>
 *   <li>마커 패턴: {@code XMARKERX(AGENT_TASK|TOOL|CODE_DIFF):...\nXENDX\n\n}</li>
 * </ul>
 *
 * <p><strong>스트리밍 지원:</strong>
 * <ul>
 *   <li>불완전 패턴 감지 ({@code ```\n}까지만 도착한 경우)</li>
 *   <li>마지막 단락은 스트리밍 모드에서 항상 {@code isComplete=false}</li>
 * </ul>
 *
 * <p><strong>중요:</strong> 반드시 마크다운 원본 텍스트를 전달해야 합니다.
 * HTML 변환 후에는 {@code ```} 패턴이 사라져서 분리가 불가능합니다.
 *
 * <p>사용 예시:
 * <pre>{@code
 * ParagraphSplitter splitter = new ParagraphSplitter();
 * List<ParagraphSegment> segments = splitter.split(markdownText, true);
 * for (ParagraphSegment segment : segments) {
 *     String html = parseToHtml(segment.getContent());
 *     // ... 렌더링
 * }
 * }</pre>
 *
 * @author Davis Code IDE Team
 * @since 1.0
 */
public class ParagraphSplitter {

    private static final Logger logger = LoggerFactory.getLogger(ParagraphSplitter.class);

    /**
     * 코드블록 종료 후 빈 줄 패턴 (마크다운에서만 존재)
     * 예: ```\n\n
     */
    private static final Pattern CODE_BLOCK_END_WITH_BREAK = Pattern.compile("```\\n\\n");

    /**
     * 마커 패턴 (단락 분리 필요)
     * 예: XMARKERXTOOL:abc123XENDX\n\n
     * 마커 자체는 다음 단락의 시작으로 처리
     */
    private static final Pattern MARKER_WITH_BREAK = Pattern.compile(
        "\\n\\nXMARKERX(AGENT_TASK|TOOL|CODE_DIFF):[^\\n]+XENDX\\n\\n"
    );

    /**
     * 마크다운 텍스트를 단락으로 분리합니다.
     *
     * <p>분리 과정:
     * <ol>
     *   <li>코드블록 종료 패턴({@code ```\n\n}) 찾기</li>
     *   <li>마커 패턴 찾기</li>
     *   <li>모든 분리점을 정렬하여 순차 처리</li>
     *   <li>각 구간을 {@link ParagraphSegment}로 변환</li>
     * </ol>
     *
     * @param markdownText 마크다운 원본 텍스트 (HTML 아님!)
     * @param isStreaming 스트리밍 모드 여부
     * @return 분리된 마크다운 단락 리스트 (최소 1개 이상, null 아님)
     */
    public List<ParagraphSegment> split(String markdownText, boolean isStreaming) {
        if (markdownText == null || markdownText.isEmpty()) {
            return Collections.emptyList();
        }

        logger.debug("Splitting markdown text: length={}, streaming={}",
            markdownText.length(), isStreaming);

        // 모든 분리점 수집
        List<Integer> splitPoints = new ArrayList<>();

        // 1. 코드블록 종료 + 빈 줄 패턴
        Matcher codeBlockMatcher = CODE_BLOCK_END_WITH_BREAK.matcher(markdownText);
        while (codeBlockMatcher.find()) {
            splitPoints.add(codeBlockMatcher.end());
            logger.debug("Found code block end at index: {}", codeBlockMatcher.end());
        }

        // 2. 마커 패턴 (마커 시작 위치를 분리점으로)
        Matcher markerMatcher = MARKER_WITH_BREAK.matcher(markdownText);
        while (markerMatcher.find()) {
            // 마커 전의 \n\n 직후 위치를 분리점으로
            splitPoints.add(markerMatcher.start() + 2); // "\n\n" 건너뛰기
            logger.debug("Found marker at index: {}", markerMatcher.start() + 2);
        }

        // 분리점 정렬
        Collections.sort(splitPoints);

        // 중복 제거
        splitPoints = removeDuplicates(splitPoints);

        logger.debug("Total split points: {}", splitPoints.size());

        // 세그먼트 생성
        List<ParagraphSegment> segments = new ArrayList<>();
        int lastEnd = 0;

        for (Integer splitPoint : splitPoints) {
            if (splitPoint > lastEnd) {
                String paragraphContent = markdownText.substring(lastEnd, splitPoint);
                segments.add(new ParagraphSegment(
                    paragraphContent,
                    true,  // 완성된 단락
                    lastEnd,
                    splitPoint
                ));
                lastEnd = splitPoint;
            }
        }

        // 나머지 텍스트 (마지막 단락)
        if (lastEnd < markdownText.length()) {
            String lastParagraph = markdownText.substring(lastEnd);

            // 스트리밍 중에는 마지막 단락이 진행 중일 수 있음
            boolean isLastComplete = !isStreaming;

            segments.add(new ParagraphSegment(
                lastParagraph,
                isLastComplete,
                lastEnd,
                markdownText.length()
            ));
        }

        // 최소 1개 단락 보장
        if (segments.isEmpty()) {
            segments.add(new ParagraphSegment(
                markdownText,
                !isStreaming,
                0,
                markdownText.length()
            ));
        }

        logger.debug("Split into {} paragraphs", segments.size());
        return segments;
    }

    /**
     * 리스트에서 중복된 값을 제거합니다.
     *
     * @param list 정렬된 정수 리스트
     * @return 중복이 제거된 새 리스트
     */
    private List<Integer> removeDuplicates(List<Integer> list) {
        if (list.size() <= 1) {
            return list;
        }

        List<Integer> result = new ArrayList<>();
        Integer prev = null;

        for (Integer current : list) {
            if (!current.equals(prev)) {
                result.add(current);
                prev = current;
            }
        }

        return result;
    }

    /**
     * 불완전한 분리 패턴이 텍스트 끝에 있는지 확인합니다.
     * 예: {@code ```\n} (아직 두 번째 {@code \n}이 안 온 상태)
     *
     * <p>이 메서드는 스트리밍 환경에서 단락 완성 여부를 판단하는 데 사용됩니다.
     *
     * @param text 검사할 텍스트
     * @return 불완전한 패턴이 있으면 {@code true}
     */
    public boolean hasIncompleteSplitPattern(String text) {
        if (text == null || text.length() < 4) {
            return false;
        }

        // ```\n으로 끝나지만 ```\n\n으로 끝나지 않는 경우
        if (text.endsWith("```\n") && !text.endsWith("```\n\n")) {
            return true;
        }

        // 마커가 불완전한 경우 (향후 확장 가능)
        // 예: XMARKERXTOOL:abc 로 끝나지만 XENDX가 없는 경우

        return false;
    }
}
