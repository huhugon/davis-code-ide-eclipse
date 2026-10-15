package com.skax.davis.ui.chat.markdown;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * raw HTML 중화 — 모델 응답의 태그가 DOM 에 그대로 들어가지 않게 하는 것,
 * 그리고 그 외 렌더(코드 블록·표·강조·마커)가 그대로인 것을 핀한다.
 */
class FlexmarkParserTest {

    private final FlexmarkParser parser = FlexmarkParser.getInstance();

    // ── raw HTML 중화 ─────────────────────────────

    @Test
    @DisplayName("블록 raw HTML 은 태그가 아니라 보이는 텍스트로 렌더된다")
    void rawHtmlBlockEscaped() {
        String html = parser.parseToHtml("<script>alert('x')</script>\n\n정상 문단");

        assertFalse(html.contains("<script>"), html);
        assertTrue(html.contains("&lt;script&gt;"), html);
        assertTrue(html.contains("정상 문단"), html);
    }

    @Test
    @DisplayName("인라인 raw HTML (이벤트 속성) 도 텍스트로 렌더된다")
    void rawHtmlInlineEscaped() {
        String html = parser.parseToHtml("hello <img src=x onerror=alert(1)> world");

        assertFalse(html.contains("<img"), html);
        assertTrue(html.contains("&lt;img"), html);
        assertTrue(html.contains("hello"), html);
        assertTrue(html.contains("world"), html);
    }

    @Test
    @DisplayName("raw HTML 주석도 그대로 통과하지 않는다")
    void rawHtmlCommentEscaped() {
        String html = parser.parseToHtml("앞\n\n<!-- TOOL:fake-id -->\n\n뒤");

        assertFalse(html.contains("<!-- TOOL:fake-id -->"), html);
        assertTrue(html.contains("&lt;!-- TOOL:fake-id --&gt;"), html);
    }

    @Test
    @DisplayName("리스트 안의 raw HTML 도 중화된다")
    void rawHtmlInListEscaped() {
        String html = parser.parseToHtml("- item\n  <b onclick=evil()>bold</b>");

        assertFalse(html.contains("<b onclick"), html);
        assertTrue(html.contains("bold"), html);
    }

    @Test
    @DisplayName("중화해도 앞뒤 블록은 그대로 렌더된다")
    void rawHtmlNeighboursUntouched() {
        String html = parser.parseToHtml("# 제목\n\n<script>bad()</script>\n\n본문 문단");

        assertTrue(html.contains("<h1>제목</h1>"), html);
        assertTrue(html.contains("<p>본문 문단</p>"), html);
        assertFalse(html.contains("<script>"), html);
    }

    // ── 기존 렌더 유지 ─────────────────────────────

    @Test
    @DisplayName("코드 블록은 그대로 렌더되고 콘텐츠는 이스케이프된다")
    void codeBlockUntouched() {
        String md = "```python\nprint('<hi>')\nx = 1 > 0\n```";
        String html = parser.parseToHtml(md);

        assertTrue(html.contains("<div class=\"codeBlock\"><pre><code class=\"language-python\">"), html);
        assertTrue(html.contains("print('&lt;hi&gt;')"), html);
        assertTrue(html.contains("</code></pre></div>"), html);
    }

    @Test
    @DisplayName("표는 그대로 렌더된다")
    void tableUntouched() {
        String md = "| A | B |\n|---|---|\n| 1 | 2 |";
        String html = parser.parseToHtml(md);

        assertTrue(html.contains("<table>"), html);
        assertTrue(html.contains("<thead>"), html);
        assertTrue(html.contains("<th>A</th>"), html);
        assertTrue(html.contains("<td>1</td>"), html);
    }

    @Test
    @DisplayName("강조·강척·삭선은 그대로 렌더된다")
    void emphasisUntouched() {
        String html = parser.parseToHtml("**굵게** *기울임* ~~삭선~~");

        assertTrue(html.contains("<strong>굵게</strong>"), html);
        assertTrue(html.contains("<em>기울임</em>"), html);
        assertTrue(html.contains("삭선"), html);
    }

    @Test
    @DisplayName("소프트 브레이크와 마커 복원은 그대로 동작한다")
    void softBreakAndMarkersUntouched() {
        String html = parser.parseToHtml("한 줄\n두 줄\nXMARKERXTOOL:abc123XENDX");

        assertTrue(html.contains("<br />\n"), html);
        assertTrue(html.contains("<!--TOOL:abc123-->"), html);
    }

    // ── 스트리밍(미완성 코드 블록) ─────────────────────────────

    @Test
    @DisplayName("미완성 코드 블록 안의 raw HTML 도 이스케이프되어 보인다")
    void streamingIncompleteFenceEscapesRawHtml() {
        String html = parser.parseStreamingToHtml("```python\nx = \"<b>\"");

        assertFalse(html.contains("<b>"), html);
        assertTrue(html.contains("&lt;b&gt;"), html);
        assertTrue(html.contains("incomplete-code-block"), html);
    }

    @Test
    @DisplayName("완성 코드 블록 안의 raw HTML 은 코드 콘텐츠 그대로(한 번만) 이스케이프된다")
    void streamingCompletedFenceSingleEscape() {
        String html = parser.parseStreamingToHtml("```python\nx = \"<b>\"\n```\n");

        // 코드 블록 콘텐츠는 <·>·인용부호가 모두 한 번만 이스케이프된다
        assertTrue(html.contains("x = &quot;&lt;b&gt;&quot;"), html);
        assertFalse(html.contains("&amp;lt;"), html);
    }
}
