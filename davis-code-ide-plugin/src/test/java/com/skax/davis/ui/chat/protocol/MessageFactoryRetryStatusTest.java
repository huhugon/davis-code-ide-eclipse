package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.*;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.InputStream;
import java.util.Map;
import java.util.HashMap;
import org.junit.jupiter.api.Test;

class MessageFactoryRetryStatusTest {
    private ChatResponse parse(String phase, String lane) throws Exception {
        return parseFixture("chat.retry_status_" + phase + "_" + lane + ".s2c.json");
    }
    private ChatResponse parseFixture(String fixtureName) throws Exception {
        try (InputStream input = getClass().getResourceAsStream("/protocol_fixtures/" + fixtureName)) {
            assertNotNull(input);
            WebSocketMessage message = new ObjectMapper().readValue(input, WebSocketMessage.class);
            return MessageFactory.toLegacyChatResponse(null, message);
        }
    }
    @Test void emptyMessageStatusChunksAreDroppedInsteadOfBecomingText() throws Exception {
        // 상태 전용 청크(표시 본문 없음)가 텍스트 메시지로 변환되면 채팅 뷰의 텍스트 렌더 경로가
        // 빈 렌더와 스로틀 기준 시각을 소비해, 직후에 오는 답변 청크가 화면에 나오지 않는다.
        for (String fixture : new String[]{"chat.context_status.usage.s2c.json", "chat.tool_call_progress.s2c.json"}) {
            assertNull(parseFixture(fixture), fixture);
        }
        // 대조군: 본문이 있는 text 청크는 텍스트 메시지다.
        ChatResponse text = parseFixture("chat.stream_chunk.s2c.json");
        assertEquals(ChatResponse.Type.CHAT_MESSAGE, text.getType());
        assertFalse(text.getMessage().isEmpty());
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
