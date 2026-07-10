package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.HashMap;
import java.util.Map;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * DC-1206: envelope 최상위 chatId를 ChatResponse에 보존하는 테스트.
 * 활성 스트림 응답(stream_start, stream_chunk, tool_call, agent_task,
 * code_diff, user_question, tool_approval_request, plan_approval 등)에서
 * envelope의 chatId를 ChatResponse에 담아야 한다.
 */
class MessageFactoryChatIdPreservationTest {

    @Test
    @DisplayName("stream_start response preserves envelope chatId in ChatResponse")
    void streamStart_preservesChatId() {
        String testChatId = "chat-session-abc123";
        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_START)
            .chatId(testChatId)
            .reqId("req-001")
            .data(new HashMap<>())
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.STREAM_START, response.getType());
        assertEquals(testChatId, response.getChatId());
    }

    @Test
    @DisplayName("stream_chunk text response preserves envelope chatId")
    void streamChunkText_preservesChatId() {
        String testChatId = "chat-session-def456";
        Map<String, Object> data = new HashMap<>();
        data.put("messageType", "text");
        data.put("message", "Hello world");

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_CHUNK)
            .chatId(testChatId)
            .reqId("req-002")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.CHAT_MESSAGE, response.getType());
        assertEquals(testChatId, response.getChatId());
    }

    @Test
    @DisplayName("stream_chunk tool_call response preserves envelope chatId")
    void streamChunkToolCall_preservesChatId() {
        String testChatId = "chat-session-ghi789";
        Map<String, Object> data = new HashMap<>();
        data.put("messageType", "tool_call");
        data.put("message", "Calling tool");
        data.put("toolName", "bash");
        data.put("toolArgs", "{\"cmd\": \"ls\"}");
        data.put("toolCallId", "tool-call-001");

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_CHUNK)
            .chatId(testChatId)
            .reqId("req-003")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.TOOL_CALL, response.getType());
        assertEquals(testChatId, response.getChatId());
    }

    @Test
    @DisplayName("stream_chunk agent_task_start response preserves envelope chatId")
    void streamChunkAgentTaskStart_preservesChatId() {
        String testChatId = "chat-session-jkl012";
        Map<String, Object> data = new HashMap<>();
        data.put("messageType", "agent_task_start");
        data.put("message", "Starting agent task");
        data.put("taskId", "task-001");
        data.put("agentName", "planner");

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_CHUNK)
            .chatId(testChatId)
            .reqId("req-004")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.AGENT_TASK_START, response.getType());
        assertEquals(testChatId, response.getChatId());
    }

    @Test
    @DisplayName("stream_end response preserves envelope chatId")
    void streamEnd_preservesChatId() {
        String testChatId = "chat-session-mno345";
        Map<String, Object> data = new HashMap<>();

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_END)
            .chatId(testChatId)
            .reqId("req-005")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.STREAM_END, response.getType());
        assertEquals(testChatId, response.getChatId());
    }

    @Test
    @DisplayName("stream_chunk user_question response preserves envelope chatId")
    void streamChunkUserQuestion_preservesChatId() {
        String testChatId = "chat-session-pqr678";
        Map<String, Object> data = new HashMap<>();
        data.put("messageType", "user_question");
        data.put("question", "Continue?");

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_CHUNK)
            .chatId(testChatId)
            .reqId("req-006")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.USER_QUESTION, response.getType());
        assertEquals(testChatId, response.getChatId());
    }

    @Test
    @DisplayName("stream_chunk code_diff response preserves envelope chatId")
    void streamChunkCodeDiff_preservesChatId() {
        String testChatId = "chat-session-stu901";
        Map<String, Object> data = new HashMap<>();
        data.put("messageType", "code_diff");
        data.put("message", "Code changes");
        data.put("filePath", "/src/main.java");
        data.put("originalCode", "int a = 1;");
        data.put("modifiedCode", "int a = 2;");

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_CHUNK)
            .chatId(testChatId)
            .reqId("req-007")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.CODE_DIFF, response.getType());
        assertEquals(testChatId, response.getChatId());
    }

    @Test
    @DisplayName("stream_chunk turn_start response preserves envelope chatId")
    void streamChunkTurnStart_preservesChatId() {
        String testChatId = "chat-session-vwx234";
        Map<String, Object> data = new HashMap<>();
        data.put("messageType", "turn_start");
        data.put("turnId", "turn-001");
        data.put("startedAt", 1700000000000L);

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_CHUNK)
            .chatId(testChatId)
            .reqId("req-008")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        assertEquals(ChatResponse.Type.TURN_START, response.getType());
        assertEquals(testChatId, response.getChatId());
    }

    @Test
    @DisplayName("Control messages (chat_history_add, error, auth) do NOT preserve envelope chatId")
    void controlMessages_doNotPreserveChatId() {
        String testChatId = "chat-session-xyz567";
        Map<String, Object> data = new HashMap<>();
        data.put("chat_id", "override-value");

        WebSocketMessage message = WebSocketMessage.builder()
            .kind(MessageKind.CHAT_HISTORY)
            .action(ChatAction.CHAT_HISTORY_ADD)
            .chatId(testChatId)  // envelope chatId should be ignored
            .reqId("req-009")
            .data(data)
            .build();

        ChatResponse response = MessageFactory.toLegacyChatResponse(null, message);

        assertNotNull(response);
        // chat_history_add must use data.chat_id, not envelope chatId
        assertEquals("override-value", response.getChatId());
    }
}
