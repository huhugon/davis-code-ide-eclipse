package com.skax.davis.ui.feedback;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

/**
 * VSCode 플러그인과 동일한 오류 코드 추출·정규화 (DC-1009).
 * errorCode → code 순, 빈 값은 미전송(null).
 */
public final class FeedbackErrorCodeUtil {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private FeedbackErrorCodeUtil() {
    }

    public static String extractFromObject(ObjectNode node) {
        if (node == null) {
            return null;
        }
        String code = textOrNull(node.get("errorCode"));
        if (code == null) {
            code = textOrNull(node.get("code"));
        }
        return code;
    }

    public static String extractFromJsonString(String json) {
        if (json == null || json.isBlank()) {
            return null;
        }
        try {
            JsonNode root = MAPPER.readTree(json);
            if (root instanceof ObjectNode) {
                return extractFromObject((ObjectNode) root);
            }
        } catch (Exception ignored) {
            // ignore malformed metadata
        }
        return null;
    }

    /** 피드백 POST 직전 payload에서 빈 errorCode 필드를 제거한다. */
    public static void normalizeFeedbackPayload(ObjectNode data) {
        if (data == null || !data.has("errorCode")) {
            return;
        }
        JsonNode node = data.get("errorCode");
        String value = node == null || node.isNull() ? "" : node.asText("").trim();
        if (value.isEmpty()) {
            data.remove("errorCode");
        } else {
            data.put("errorCode", value);
        }
    }

    private static String textOrNull(JsonNode node) {
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asText("").trim();
        return value.isEmpty() ? null : value;
    }
}
