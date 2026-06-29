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
}
