package com.skax.davis.ui.chat.util;

import java.util.Arrays;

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

    private final Parser parser;
    private final HtmlRenderer renderer;

    public FlexmarkParser() {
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

            return html;
        } catch (Exception e) {
            // Fallback to escaped plain text if parsing fails
            logger.warn("FlexmarkParser error: " + e.getMessage());
            e.printStackTrace();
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

        // Count the number of code fence markers (```)
        long fenceCount = markdownText.chars()
                .mapToObj(c -> String.valueOf((char) c))
                .collect(StringBuilder::new, StringBuilder::append, StringBuilder::append)
                .toString()
                .split("```", -1).length - 1;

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

        // Parse the complete part normally
        String completeHtml = parseToHtml(completePart);

        // Handle incomplete part as pre-formatted text with a visual indicator
        String incompleteHtml = "<div class=\"incomplete-code-block\">" +
                               "<pre><code>" +
                               escapeHtml(incompletePart) +
                               "<span class=\"typing-cursor\">|</span>" +
                               "</code></pre></div>";

        return completeHtml + incompleteHtml;
    }

    private String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                   .replace("<", "&lt;")
                   .replace(">", "&gt;")
                   .replace("\"", "&quot;")
                   .replace("'", "&#39;");
    }
}