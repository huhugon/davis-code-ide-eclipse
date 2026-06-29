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
	 * Escape string for JSON context.
	 * Escapes backslash, double quote, newline, carriage return, and tab.
	 * Returns empty string if input is null.
	 *
	 * @param text the text to escape
	 * @return the escaped text, or empty string if input is null
	 */
	public static String escapeJson(String text) {
		if (text == null) {
			return "";
		}
		return text.replace("\\", "\\\\")
				   .replace("\"", "\\\"")
				   .replace("\n", "\\n")
				   .replace("\r", "\\r")
				   .replace("\t", "\\t");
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
