package com.skax.davis.ui.chat.markdown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Document;
import com.vladsch.flexmark.util.data.MutableDataSet;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class FlexmarkParser {

    private static final Logger logger = LoggerFactory.getLogger(FlexmarkParser.class);

    // Marker placeholder constants
    // Using a format that won't be interpreted by markdown parser
    private static final String MARKER_PREFIX = "XMARKERX";
    private static final String MARKER_SUFFIX = "XENDX";

    // Cached Pattern instances for performance
    private static final Pattern AGENT_TASK_PATTERN = Pattern.compile(
        Pattern.quote(MARKER_PREFIX) + "AGENT_TASK:(.*?)" + Pattern.quote(MARKER_SUFFIX)
    );
    private static final Pattern TOOL_PATTERN = Pattern.compile(
        Pattern.quote(MARKER_PREFIX) + "TOOL:(.*?)" + Pattern.quote(MARKER_SUFFIX)
    );
    private static final Pattern CODE_DIFF_PATTERN = Pattern.compile(
        Pattern.quote(MARKER_PREFIX) + "CODE_DIFF:(.*?)" + Pattern.quote(MARKER_SUFFIX)
    );
    private static final Pattern TEMP_MARKER_PATTERN = Pattern.compile(
        Pattern.quote(MARKER_PREFIX) + "(AGENT_TASK|TOOL|CODE_DIFF):(.*?)" + Pattern.quote(MARKER_SUFFIX)
    );
    private static final Pattern TEMP_MARKER_RESTORE_PATTERN = Pattern.compile(
        "&lt;!##TEMP_MARKER##(AGENT_TASK|TOOL|CODE_DIFF)##(.*?)##&gt;"
    );

    private final Parser parser;
    private final HtmlRenderer renderer;

    /**
     * Singleton holder pattern - thread-safe and lazy initialization
     */
    private static class Holder {
        private static final FlexmarkParser INSTANCE = new FlexmarkParser();
    }

    /**
     * Get the singleton instance of FlexmarkParser
     * @return the singleton instance
     */
    public static FlexmarkParser getInstance() {
        return Holder.INSTANCE;
    }

    private FlexmarkParser() {
        MutableDataSet options = new MutableDataSet();

        // Configure flexmark extensions
        options.set(Parser.EXTENSIONS, Arrays.asList(
                TablesExtension.create(),
                StrikethroughExtension.create()
        ));

        // Table configuration
        options.set(TablesExtension.COLUMN_SPANS, false);
        options.set(TablesExtension.APPEND_MISSING_COLUMNS, true);
        options.set(TablesExtension.DISCARD_EXTRA_COLUMNS, true);
        options.set(TablesExtension.HEADER_SEPARATOR_COLUMN_MATCH, true);

        // Enable GitHub Flavored Markdown features
        options.set(HtmlRenderer.SOFT_BREAK, "<br />\n");
        options.set(HtmlRenderer.HARD_BREAK, "<br />\n");

        // Code block options
        options.set(HtmlRenderer.FENCED_CODE_LANGUAGE_CLASS_PREFIX, "language-");
        options.set(HtmlRenderer.CODE_STYLE_HTML_OPEN, "<code>");
        options.set(HtmlRenderer.CODE_STYLE_HTML_CLOSE, "</code>");

        this.parser = Parser.builder(options).build();
        this.renderer = HtmlRenderer.builder(options).build();
    }

    public String parseToHtml(String markdownText) {
        if (markdownText == null || markdownText.trim().isEmpty()) {
            return "";
        }

        try {
            Document document = parser.parse(markdownText);
            String html = renderer.render(document);

            // Apply code block styling for consistency with existing UI
            html = html.replace("<pre><code class=\"language-", "<div class=\"codeBlock\"><pre><code class=\"language-");
            html = html.replace("</code></pre>", "</code></pre></div>");

            // Restore marker placeholders to HTML comments
            html = restoreMarkers(html);

            return html;
        } catch (Exception e) {
            // Fallback to escaped plain text if parsing fails
            logger.error("FlexmarkParser error", e);
            return "<p>" + escapeHtml(markdownText) + "</p>";
        }
    }

    /**
     * Check if the markdown text contains incomplete code blocks
     * Useful for streaming scenarios
     */
    public boolean hasIncompleteCodeBlock(String markdownText) {
        if (markdownText == null) {
            return false;
        }

        // Count the number of code fence markers (```) using efficient indexing
        int fenceCount = 0;
        int index = 0;

        while ((index = markdownText.indexOf("```", index)) != -1) {
            fenceCount++;
            index += 3; // Skip past the current fence
        }

        // If odd number of fences, there's an incomplete code block
        return fenceCount % 2 != 0;
    }

    /**
     * Parse markdown with special handling for incomplete code blocks
     * This is useful for streaming content
     */
    public String parseStreamingToHtml(String markdownText) {
        if (markdownText == null || markdownText.trim().isEmpty()) {
            return "";
        }

        // If there's an incomplete code block, handle it specially
        if (hasIncompleteCodeBlock(markdownText)) {
            return parseWithIncompleteCodeBlock(markdownText);
        }

        return parseToHtml(markdownText);
    }

    private String parseWithIncompleteCodeBlock(String markdownText) {
        int lastFenceIndex = markdownText.lastIndexOf("```");
        if (lastFenceIndex == -1) {
            return parseToHtml(markdownText);
        }

        // Split into complete part and incomplete part
        String completePart = markdownText.substring(0, lastFenceIndex);
        String incompletePart = markdownText.substring(lastFenceIndex);

        // Parse the complete part normally (includes marker restoration)
        String completeHtml = parseToHtml(completePart);

        // For incomplete part: First restore markers, then escape HTML, then restore markers again
        // This ensures markers outside code blocks are preserved as HTML comments
        String incompletWithMarkers = incompletePart;

        // Temporarily replace markers with a safe placeholder before escaping (use cached Pattern)
        incompletWithMarkers = TEMP_MARKER_PATTERN.matcher(incompletWithMarkers)
            .replaceAll("<!##TEMP_MARKER##$1##$2##>");

        // Escape HTML
        String escapedIncomplete = escapeHtml(incompletWithMarkers);

        // Restore temporary markers to HTML comments (use cached Pattern)
        escapedIncomplete = TEMP_MARKER_RESTORE_PATTERN.matcher(escapedIncomplete)
            .replaceAll("<!--$1:$2-->");

        // Handle incomplete part as pre-formatted text with a visual indicator
        String incompleteHtml = "<div class=\"incomplete-code-block\">" +
                               "<pre><code>" +
                               escapedIncomplete +
                               "<span class=\"typing-cursor\">|</span>" +
                               "</code></pre></div>";

        return completeHtml + incompleteHtml;
    }

    /**
     * Restore marker placeholders to HTML comments
     * This converts safe placeholders back to HTML comments after markdown parsing
     *
     * @param html The HTML content with marker placeholders
     * @return HTML content with HTML comment markers
     */
    private String restoreMarkers(String html) {
        // Use cached Pattern instances for performance
        html = AGENT_TASK_PATTERN.matcher(html).replaceAll("<!--AGENT_TASK:$1-->");
        html = TOOL_PATTERN.matcher(html).replaceAll("<!--TOOL:$1-->");
        html = CODE_DIFF_PATTERN.matcher(html).replaceAll("<!--CODE_DIFF:$1-->");

        logger.debug("Markers restored in HTML output");
        return html;
    }

    private String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;")
                   .replace("'", "&#39;");
    }

    /**
     * 스트리밍 텍스트를 단락별로 파싱하여 HTML 리스트를 반환합니다.
     *
     * <p><strong>처리 순서:</strong>
     * <ol>
     *   <li>원본 마크다운 텍스트를 {@code ```\n\n} 패턴으로 분리 (ParagraphSplitter)</li>
     *   <li>각 분리된 마크다운 단락을 HTML로 변환 (parseToHtml/parseStreamingToHtml)</li>
     *   <li>변환된 HTML 리스트 반환</li>
     * </ol>
     *
     * <p><strong>주의:</strong> 반드시 마크다운 상태에서 분리해야 합니다.
     *
     * <p><strong>증분 렌더링:</strong> {@code lastRenderedParagraphCount}를 사용하여
     * 이미 렌더링된 단락은 건너뛰고 새로운 단락만 반환하여 성능 개선.
     *
     * @param markdownText 전체 누적 마크다운 텍스트 (HTML 아님!)
     * @param lastRenderedParagraphCount 이미 렌더링된 단락 수
     * @return 새로운 단락들의 HTML 리스트 (증분만 반환, null 아님)
     */
    public List<String> parseStreamingToHtmlWithParagraphs(
        String markdownText,
        int lastRenderedParagraphCount
    ) {
        if (markdownText == null || markdownText.trim().isEmpty()) {
            logger.debug("Empty markdown text, returning empty list");
            return new ArrayList<>();
        }

        logger.debug("Parsing streaming markdown with paragraphs: textLength={}, lastRenderedCount={}",
            markdownText.length(), lastRenderedParagraphCount);

        // 1. 마크다운 상태에서 단락 분리 (중요!)
        ParagraphSplitter splitter = new ParagraphSplitter();
        List<ParagraphSegment> segments = splitter.split(markdownText, true);

        logger.debug("Split into {} paragraphs", segments.size());

        // 2. 이미 렌더링된 단락 스킵
        List<String> newHtmlParagraphs = new ArrayList<>();

        for (int i = lastRenderedParagraphCount; i < segments.size(); i++) {
            ParagraphSegment segment = segments.get(i);

            logger.debug("Processing paragraph {}: isComplete={}, length={}",
                i, segment.isComplete(), segment.getContent().length());

            // 3. 각 마크다운 단락을 HTML로 변환
            String markdownContent = segment.getContent();  // ← 여전히 마크다운
            String htmlContent;

            if (segment.isComplete()) {
                // 완성된 단락: 전체 파싱
                htmlContent = parseToHtml(markdownContent);
            } else {
                // 진행 중인 단락: 스트리밍 파싱 (불완전 코드블록 처리)
                htmlContent = parseStreamingToHtml(markdownContent);
            }

            newHtmlParagraphs.add(htmlContent);
        }

        logger.debug("Returning {} new HTML paragraphs", newHtmlParagraphs.size());
        return newHtmlParagraphs;
    }
}