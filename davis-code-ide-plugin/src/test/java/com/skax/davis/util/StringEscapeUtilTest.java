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

    // === escapeJson — RFC 8259 제어문자 (DC-1602) ===
    //
    // escapeJson 결과를 JSON 문자열 리터럴로 감싸 실제 파서(Jackson)로 파싱한다.
    // RFC 8259는 문자열 안에 U+0000~U+001F가 raw로 오는 것을 금지하는데, 현재 구현은
    // \t \n \r 외의 제어문자를 escape하지 않아 파싱이 실패한다 — RED 재현 테스트.
    // 수정 후에는 \\uXXXX escape로 GREEN 전환되어야 한다.

    private static String parseAsJsonString(String escaped) throws Exception {
        return new com.fasterxml.jackson.databind.ObjectMapper()
                .readValue("\"" + escaped + "\"", String.class);
    }

    @Test
    public void escapeJson_controlChars_produceParseableJson() {
        // 티켓 실측 재현표의 다섯 문자 (U+0001 SOH, U+0008 BS, U+000B VT, U+000C FF, U+001F US)
        char[] controls = { 0x01, 0x08, 0x0B, 0x0C, 0x1F };
        for (char c : controls) {
            String input = "a" + c + "b";
            String escaped = StringEscapeUtil.escapeJson(input);
            assertDoesNotThrow(() -> parseAsJsonString(escaped),
                    String.format("DC-1602: U+%04X가 escape되지 않아 JSON 파싱 실패", (int) c));
        }
    }

    @Test
    public void escapeJson_controlChars_roundTrip() {
        // 파싱을 넘어 원문 복원까지 — escape 방식(\\uXXXX)이 값을 보존해야 한다
        String input = "a" + (char) 0x01 + "b" + (char) 0x08 + "c" + (char) 0x0B
                + "d" + (char) 0x0C + "e" + (char) 0x1F + "f";
        String escaped = StringEscapeUtil.escapeJson(input);
        String parsed = assertDoesNotThrow(() -> parseAsJsonString(escaped),
                "DC-1602: 제어문자 혼합 입력이 JSON 파싱 실패");
        assertEquals(input, parsed, "DC-1602: 제어문자 round-trip 불일치");
    }

    @Test
    public void escapeJson_existingEscapes_stillWork() {
        // 기존 5종(\ " \n \r \t) 처리 회귀 가드 — 수정 후에도 유지되어야 한다
        String input = "quote\" back\\ nl\n cr\r tab\t";
        String parsed = assertDoesNotThrow(() -> parseAsJsonString(StringEscapeUtil.escapeJson(input)));
        assertEquals(input, parsed);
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
