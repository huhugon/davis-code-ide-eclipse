package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.Map;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

class MessageFactoryRetryStatusTest {
    private ChatResponse parse(String phase, String lane) throws Exception {
        String resource = "/protocol_fixtures/chat.retry_status_" + phase + "_" + lane + ".s2c.json";
        try (InputStream input = getClass().getResourceAsStream(resource)) {
            assertNotNull(input);
            WebSocketMessage message = new ObjectMapper().readValue(input, WebSocketMessage.class);
            return MessageFactory.toLegacyChatResponse(null, message);
        }
    }
    @Test void generatedLifecycleFixturesPreserveEnvelopeAndNeverBecomeText() throws Exception {
        for (String phase : new String[]{"waiting", "retrying", "recovered", "exhausted"}) {
            for (String lane : new String[]{"main", "sub"}) {
                ChatResponse response = parse(phase, lane);
                assertEquals(ChatResponse.Type.RETRY_STATUS, response.getType());
                assertEquals("", response.getMessage());
                assertEquals("req-fixture-0001", response.getReplyTo());
                assertEquals("stream-fixture-0001", response.getStreamId());
                assertEquals("chat-fixture-0001", response.getChatId());
                assertEquals(lane, response.getStreamRole());
                assertEquals(phase, ((Map<?, ?>) response.getData().get("retryStatus")).get("phase"));
                if ("sub".equals(lane)) assertNotNull(response.getTaskId());
            }
        }
    }
    @Test void malformedNonNullStatusIsConsumedButNullPreservesLegacySystem() {
        for (Object value : new Object[]{"bad", java.util.List.of(), Map.of(), Map.of("version", 2)}) {
            WebSocketMessage message = new WebSocketMessage();
            message.setKind("chat"); message.setAction("stream_chunk");
            Map<String, Object> data = new HashMap<>();
            data.put("messageType", "system"); data.put("message", "legacy"); data.put("retryStatus", value);
            message.setData(data);
            assertEquals(ChatResponse.Type.RETRY_STATUS, (MessageFactory.toLegacyChatResponse(null, message)).getType());
            data.put("retryStatus", null);
            assertEquals(ChatResponse.Type.CHAT_MESSAGE, (MessageFactory.toLegacyChatResponse(null, message)).getType());
            data.remove("retryStatus");
            assertEquals(ChatResponse.Type.CHAT_MESSAGE, (MessageFactory.toLegacyChatResponse(null, message)).getType());
        }
    }
}
