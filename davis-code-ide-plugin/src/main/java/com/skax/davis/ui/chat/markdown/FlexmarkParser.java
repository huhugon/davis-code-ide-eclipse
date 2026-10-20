package com.skax.davis.ui.chat.markdown;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.regex.Pattern;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.vladsch.flexmark.ast.HtmlBlockBase;
import com.vladsch.flexmark.ast.HtmlInlineBase;
import com.vladsch.flexmark.ast.Paragraph;
import com.vladsch.flexmark.ast.Text;
import com.vladsch.flexmark.ext.gfm.strikethrough.StrikethroughExtension;
import com.vladsch.flexmark.ext.tables.TablesExtension;
import com.vladsch.flexmark.html.HtmlRenderer;
import com.vladsch.flexmark.parser.Parser;
import com.vladsch.flexmark.util.ast.Document;
import com.vladsch.flexmark.util.ast.Node;
import com.vladsch.flexmark.util.data.MutableDataSet;

public class FlexmarkParser {

    private static final Logger logger = createLogger();

    /**
     * 단위 테스트(Eclipse Platform 부재)에서 static init 이 Platform.getLog 로 깨지지 않도록
     * 감싼다. 프로덕션(에클립스)에서는 언제나 정상 로거가 생긴다.
     */
    private static Logger createLogger() {
        try {
            return LoggerFactory.getLogger(FlexmarkParser.class);
        } catch (Throwable t) {
            return new NoOpLogger();
        }
    }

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
    private static final Pattern TEMP_MARKER_PATTERN = Pattern.compile(
        Pattern.quote(MARKER_PREFIX) + "(AGENT_TASK|TOOL):(.*?)" + Pattern.quote(MARKER_SUFFIX)
    );
    private static final Pattern TEMP_MARKER_RESTORE_PATTERN = Pattern.compile(
        "&lt;!##TEMP_MARKER##(AGENT_TASK|TOOL)##(.*?)##&gt;"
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

        // Enable emphasis processing (bold, italic) explicitly
        options.set(Parser.STRONG_WRAPS_EMPHASIS, true);
        options.set(Parser.PARSE_INNER_HTML_COMMENTS, false);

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
            //logger.debug("Parsing markdown: " + markdownText);
            Document document = parser.parse(markdownText);
            neutralizeRawHtml(document);
            String html = renderer.render(document);
            //logger.debug("Rendered HTML: " + html);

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
     * Render the raw HTML in the markdown as escaped text instead of passing it through as-is.
     *
     * <p>Since the render result gets injected into the DOM (innerHTML) as-is,
     * any tag originating from the model response (script, event attributes, etc.) executes as-is.
     * By neutralizing it at the parse tree level, we don't touch code blocks, tables, emphasis, etc.
     * and can display the raw HTML on screen as plain text.
     */
    private void neutralizeRawHtml(Document document) {
        // Since the tree gets modified, collect first and then replace (can't modify while traversing)
        List<Node> rawNodes = new ArrayList<>();
        for (Node node : document.getDescendants()) {
            if (node instanceof HtmlBlockBase || node instanceof HtmlInlineBase) {
                rawNodes.add(node);
            }
        }
        for (Node node : rawNodes) {
            Node replacement;
            if (node instanceof HtmlBlockBase) {
                // Wrap block level in Paragraph so it doesn't leak out as text without a block structure
                Paragraph block = new Paragraph();
                block.appendChild(new Text(node.getChars().toString()));
                replacement = block;
            } else {
                replacement = new Text(node.getChars().toString());
            }
            // insertBefore(node): node 이 전방에 replacement 를 끼운다 — this(node)는 이미 트리에 있어야 한다
            node.insertBefore(replacement);
            node.unlink();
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

    /** Eclipse Platform 없는 환경(단위 테스트)에서 쓰는 로거. */
    private static final class NoOpLogger implements Logger {
        @Override public void debug(String message) {}
        @Override public void debug(String format, Object arg) {}
        @Override public void debug(String format, Object arg1, Object arg2) {}
        @Override public void debug(String format, Object... arguments) {}
        @Override public void debug(String message, Throwable t) {}
        @Override public void info(String message) {}
        @Override public void info(String format, Object arg) {}
        @Override public void info(String format, Object arg1, Object arg2) {}
        @Override public void info(String format, Object... arguments) {}
        @Override public void info(String message, Throwable t) {}
        @Override public void warn(String message) {}
        @Override public void warn(String format, Object arg) {}
        @Override public void warn(String format, Object arg1, Object arg2) {}
        @Override public void warn(String format, Object... arguments) {}
        @Override public void warn(String message, Throwable t) {}
        @Override public void error(String message) {}
        @Override public void error(String format, Object arg) {}
        @Override public void error(String format, Object arg1, Object arg2) {}
        @Override public void error(String format, Object... arguments) {}
        @Override public void error(String message, Throwable t) {}
        @Override public boolean isDebugEnabled() { return false; }
        @Override public boolean isInfoEnabled() { return false; }
        @Override public boolean isWarnEnabled() { return false; }
        @Override public boolean isErrorEnabled() { return false; }
    }
}