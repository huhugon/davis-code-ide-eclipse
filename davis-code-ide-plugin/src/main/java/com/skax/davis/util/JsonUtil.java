package com.skax.davis.util;

import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Utility class for JSON operations.
 * Provides methods to convert objects to JSON strings.
 */
public class JsonUtil {

	private static final Logger logger = LoggerFactory.getLogger(JsonUtil.class);
	private static final ObjectMapper mapper = new ObjectMapper();

	/**
	 * Convert any object to JSON string using Jackson ObjectMapper.
	 *
	 * @param obj the object to convert
	 * @return JSON string representation, or null if input is null
	 */
	public static String toJsonString(Object obj) {
		if (obj == null) {
			return null;
		}
		try {
			return mapper.writeValueAsString(obj);
		} catch (Exception e) {
			logger.warn("Failed to convert object to JSON string: {}", e.getMessage());
			return obj.toString();
		}
	}

	/**
	 * Convert a list to JSON array string.
	 *
	 * @param list the list to convert
	 * @return JSON array string, or "[]" if input is null
	 */
	public static String listToJson(List<?> list) {
		if (list == null) {
			return "[]";
		}
		try {
			return mapper.writeValueAsString(list);
		} catch (Exception e) {
			logger.warn("Failed to convert list to JSON: {}", e.getMessage());
			return "[]";
		}
	}

	/**
	 * Convert a map to JSON object string.
	 *
	 * @param map the map to convert
	 * @return JSON object string, or "{}" if input is null
	 */
	public static String mapToJson(Map<?, ?> map) {
		if (map == null) {
			return "{}";
		}
		try {
			return mapper.writeValueAsString(map);
		} catch (Exception e) {
			logger.warn("Failed to convert map to JSON: {}", e.getMessage());
			return "{}";
		}
	}

	/**
	 * Build a JSON array from a list of strings with custom escaping.
	 * This is useful when you need more control over the JSON generation.
	 *
	 * @param items the list of items
	 * @param escapeFunction function to escape each item
	 * @return JSON array string
	 */
	public static String buildJsonArray(List<String> items, java.util.function.Function<String, String> escapeFunction) {
		if (items == null || items.isEmpty()) {
			return "[]";
		}

		StringBuilder json = new StringBuilder("[");
		for (int i = 0; i < items.size(); i++) {
			if (i > 0) {
				json.append(",");
			}
			String escaped = escapeFunction.apply(items.get(i));
			json.append("\"").append(escaped).append("\"");
		}
		json.append("]");
		return json.toString();
	}
	
	public static String extractJsonValue(String json, String key) {
		String keyPattern = "\"" + key + "\":\"";
		int startIndex = json.indexOf(keyPattern);
		if (startIndex == -1) return "";

		startIndex += keyPattern.length();
		int endIndex = json.indexOf("\"", startIndex);
		if (endIndex == -1) return "";

		return json.substring(startIndex, endIndex);
	}
	
}
