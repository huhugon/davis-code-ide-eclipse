package com.skax.davis.util;

/**
 * Utility class for escaping strings for various contexts.
 * Provides methods to escape strings for JavaScript, JSON, and other formats.
 */
public class StringEscapeUtil {

	/**
	 * Escape string for JavaScript context.
	 * Escapes backslash, single quote, double quote, newline, carriage return, and tab.
	 *
	 * @param text the text to escape
	 * @return the escaped text, or null if input is null
	 */
	public static String escapeJavaScript(String text) {
		if (text == null) {
			return null;
		}
		return text.replace("\\", "\\\\")
				   .replace("'", "\\'")
				   .replace("\"", "\\\"")
				   .replace("\n", "\\n")
				   .replace("\r", "\\r")
				   .replace("\t", "\\t")
				   // U+2028/U+2029 (JS line terminator) — char code 로 안전 escape
				   .replace(String.valueOf((char) 0x2028), "\\u2028")
				   .replace(String.valueOf((char) 0x2029), "\\u2029");
	}

	/**
	 * Escape string for JSON context (RFC 8259).
	 * Delegates to the bundled Jackson escaper so every control character
	 * (U+0000..U+001F) is escaped, not just backslash/quote/\n/\r/\t —
	 * a hand-rolled escaper repeatedly misses characters (DC-1602).
	 * Output is the escaped content only, without surrounding quotes.
	 * Returns empty string if input is null.
	 *
	 * @param text the text to escape
	 * @return the escaped text, or empty string if input is null
	 */
	public static String escapeJson(String text) {
		if (text == null) {
			return "";
		}
		return new String(com.fasterxml.jackson.core.io.JsonStringEncoder.getInstance().quoteAsString(text));
	}

	/**
	 * Escape string for HTML context.
	 * Escapes HTML special characters.
	 *
	 * @param text the text to escape
	 * @return the escaped text, or null if input is null
	 */
	public static String escapeHtml(String text) {
		if (text == null) {
			return null;
		}
		return text.replace("&", "&amp;")
				   .replace("<", "&lt;")
				   .replace(">", "&gt;")
				   .replace("\"", "&quot;")
				   .replace("'", "&#39;");
	}
}
