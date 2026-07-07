package com.skax.davis.ui.feedback;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;

public class FeedbackErrorCodeUtilTest {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    @Test
    public void extract_prefersErrorCodeOverCode() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("errorCode", "UNAUTHORIZED");
        node.put("code", "OTHER");

        assertEquals("UNAUTHORIZED", FeedbackErrorCodeUtil.extractFromObject(node));
    }

    @Test
    public void extract_fallsBackToCode() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("code", "BAD_REQUEST");

        assertEquals("BAD_REQUEST", FeedbackErrorCodeUtil.extractFromObject(node));
    }

    @Test
    public void extract_returnsNullForBlankValues() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("errorCode", "   ");
        node.put("code", "");

        assertNull(FeedbackErrorCodeUtil.extractFromObject(node));
    }

    @Test
    public void extract_doesNotUseIdFallback() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("id", "notify-123");

        assertNull(FeedbackErrorCodeUtil.extractFromObject(node));
    }

    @Test
    public void normalizeFeedbackPayload_removesBlankErrorCode() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("errorCode", "  ");

        FeedbackErrorCodeUtil.normalizeFeedbackPayload(node);

        assertFalse(node.has("errorCode"));
    }

    @Test
    public void normalizeFeedbackPayload_trimsNonBlankErrorCode() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("errorCode", "  TIMEOUT  ");

        FeedbackErrorCodeUtil.normalizeFeedbackPayload(node);

        assertTrue(node.has("errorCode"));
        assertEquals("TIMEOUT", node.get("errorCode").asText());
    }

    @Test
    public void extractFromObject_withNullNode_returnsNull() {
        assertNull(FeedbackErrorCodeUtil.extractFromObject(null));
    }

    @Test
    public void extractFromObject_withNullErrorCodeField_returnsNull() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.putNull("errorCode");

        assertNull(FeedbackErrorCodeUtil.extractFromObject(node));
    }

    @Test
    public void extractFromJsonString_nullInput_returnsNull() {
        assertNull(FeedbackErrorCodeUtil.extractFromJsonString(null));
    }

    @Test
    public void extractFromJsonString_blankInput_returnsNull() {
        assertNull(FeedbackErrorCodeUtil.extractFromJsonString(""));
        assertNull(FeedbackErrorCodeUtil.extractFromJsonString("   "));
    }

    @Test
    public void extractFromJsonString_withValidJson_extractsErrorCode() {
        String json = "{\"errorCode\": \"NOT_FOUND\"}";
        assertEquals("NOT_FOUND", FeedbackErrorCodeUtil.extractFromJsonString(json));
    }

    @Test
    public void extractFromJsonString_withCodeField_extractsCode() {
        String json = "{\"code\": \"INTERNAL_ERROR\"}";
        assertEquals("INTERNAL_ERROR", FeedbackErrorCodeUtil.extractFromJsonString(json));
    }

    @Test
    public void extractFromJsonString_malformedJson_returnsNull() {
        String json = "{invalid json}";
        assertNull(FeedbackErrorCodeUtil.extractFromJsonString(json));
    }

    @Test
    public void extractFromJsonString_nonObjectJson_returnsNull() {
        String json = "[\"array\", \"not\", \"object\"]";
        assertNull(FeedbackErrorCodeUtil.extractFromJsonString(json));
    }

    @Test
    public void normalizeFeedbackPayload_withNullNode_doesNotThrow() {
        FeedbackErrorCodeUtil.normalizeFeedbackPayload(null);
        // Should not throw
    }

    @Test
    public void normalizeFeedbackPayload_withoutErrorCodeField_doesNotThrow() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.put("other", "field");

        FeedbackErrorCodeUtil.normalizeFeedbackPayload(node);

        assertTrue(node.has("other"));
        assertFalse(node.has("errorCode"));
    }

    @Test
    public void normalizeFeedbackPayload_withNullErrorCodeField_removesIt() throws Exception {
        ObjectNode node = MAPPER.createObjectNode();
        node.putNull("errorCode");

        FeedbackErrorCodeUtil.normalizeFeedbackPayload(node);

        assertFalse(node.has("errorCode"));
    }
}
