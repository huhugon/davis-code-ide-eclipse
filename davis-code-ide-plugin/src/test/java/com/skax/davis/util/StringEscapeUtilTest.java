package com.skax.davis.util;

import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class StringEscapeUtilTest {

    // === escapeJavaScript ===

    @Test
    public void escapeJavaScript_null() {
        assertNull(StringEscapeUtil.escapeJavaScript(null));
    }

    @Test
    public void escapeJavaScript_empty() {
        assertEquals("", StringEscapeUtil.escapeJavaScript(""));
    }

    @Test
    public void escapeJavaScript_noSpecialChars() {
        assertEquals("hello world", StringEscapeUtil.escapeJavaScript("hello world"));
    }

    @Test
    public void escapeJavaScript_quotes() {
        assertEquals("say \\'hi\\'", StringEscapeUtil.escapeJavaScript("say 'hi'"));
        assertEquals("say \\\"hi\\\"", StringEscapeUtil.escapeJavaScript("say \"hi\""));
    }

    @Test
    public void escapeJavaScript_controlChars() {
        assertEquals("line1\\nline2", StringEscapeUtil.escapeJavaScript("line1\nline2"));
        assertEquals("col1\\tcol2", StringEscapeUtil.escapeJavaScript("col1\tcol2"));
        assertEquals("cr\\r", StringEscapeUtil.escapeJavaScript("cr\r"));
    }

    @Test
    public void escapeJavaScript_backslash() {
        assertEquals("path\\\\to\\\\file", StringEscapeUtil.escapeJavaScript("path\\to\\file"));
    }

    @Test
    public void escapeJavaScript_lineSeparators() {
        assertEquals("a\\u2028b", StringEscapeUtil.escapeJavaScript("a" + (char) 0x2028 + "b"));
        assertEquals("a\\u2029b", StringEscapeUtil.escapeJavaScript("a" + (char) 0x2029 + "b"));
    }

    // === escapeJson ===

    @Test
    public void escapeJson_null() {
        assertEquals("", StringEscapeUtil.escapeJson(null));
    }

    @Test
    public void escapeJson_specialChars() {
        assertEquals("\\\"quoted\\\"", StringEscapeUtil.escapeJson("\"quoted\""));
        assertEquals("line1\\nline2", StringEscapeUtil.escapeJson("line1\nline2"));
    }

    // === escapeHtml ===

    @Test
    public void escapeHtml_null() {
        assertNull(StringEscapeUtil.escapeHtml(null));
    }

    @Test
    public void escapeHtml_specialChars() {
        assertEquals("&lt;div&gt;", StringEscapeUtil.escapeHtml("<div>"));
        assertEquals("a &amp; b", StringEscapeUtil.escapeHtml("a & b"));
        assertEquals("&quot;hi&quot;", StringEscapeUtil.escapeHtml("\"hi\""));
        assertEquals("it&#39;s", StringEscapeUtil.escapeHtml("it's"));
    }

    @Test
    public void escapeHtml_noSpecialChars() {
        assertEquals("hello", StringEscapeUtil.escapeHtml("hello"));
    }
}
