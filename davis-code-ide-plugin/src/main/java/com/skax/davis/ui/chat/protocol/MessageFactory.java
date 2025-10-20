package com.skax.davis.ui.chat.protocol;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.util.EditorInfoExtractor;

/**
 * Factory for WebSocket message serialization/deserialization
 */
public class MessageFactory {

    private static final ObjectMapper objectMapper = new ObjectMapper();

    /**
     * Thread-safe thinking 상태 관리
     * 각 WebSocket 연결은 보통 별도 스레드에서 처리되므로 ThreadLocal 사용
     */
    private static final ThreadLocal<Boolean> isThinkingMode = ThreadLocal.withInitial(() -> false);

    /**
     * Parse JSON string to WebSocketMessage
     */
    public static WebSocketMessage parse(String jsonString) {
        try {
            return objectMapper.readValue(jsonString, WebSocketMessage.class);
        } catch (Exception e) {
            throw new MessageParseException("Failed to parse WebSocket message: " + jsonString, e);
        }
    }

    /**
     * Serialize WebSocketMessage to JSON string
     */
    public static String serialize(WebSocketMessage message) {
        try {
            return objectMapper.writeValueAsString(message);
        } catch (Exception e) {
            throw new MessageSerializeException("Failed to serialize WebSocket message: " + message, e);
        }
    }


    /**
     * Convert new WebSocketMessage to legacy ChatResponse for backward compatibility
     *
     * @param message WebSocket message to convert
     * @return ChatResponse or null if message should be filtered (e.g., thinking mode chunks)
     */
    public static ChatResponse toLegacyChatResponse(WebSocketMessage message) {
        String messageType = message.getMessageType();
        ChatResponse response = null;

        switch (messageType) {
            case "chat/chat_request":
                // 사용자 메시지 복원용
                response = new ChatResponse(ChatResponse.Type.CHAT_REQUEST, message.getDataString("query"));
                break;

            case "chat/stream_start":
                response = new ChatResponse(ChatResponse.Type.STREAM_START, "");
                break;

            case "chat/stream_end":
                response = new ChatResponse(ChatResponse.Type.STREAM_END, "");
                break;

            case "chat/stream_chunk":
                response = convertStreamChunk(message);
                break;

            case "chat/error":
            case "workspace/error":
            case "system/error":
                response = convertError(message);
                break;
            case "system/connected":
            case "system/disconnected":
            case "workspace/workspace_state":
            case "workspace/ack":
            case "chat/ack":
            	// do-nothing...
            	break;
            default:
                // Handle system and workspace messages as info messages
                if (message.getKind().equals(MessageKind.SYSTEM) || message.getKind().equals(MessageKind.WORKSPACE)) {
                    response = new ChatResponse(ChatResponse.Type.CHAT_MESSAGE,
                        String.format("[%s] %s", message.getAction(), message.getDataString("message")));
                } else {
                    response = new ChatResponse(ChatResponse.Type.ERROR, "Unknown message type: " + messageType);
                }
                break;
        }

        // Set replyTo and streamId information for all responses
        if (response != null) {
            if (message.getReplyTo() != null) {
                response.setReplyTo(message.getReplyTo());
            }
            if (message.getStreamId() != null) {
                response.setStreamId(message.getStreamId());
            }
        }

        return response;
    }

    private static ChatResponse convertStreamChunk(WebSocketMessage message) {
        String messageType = message.getDataString("messageType");

        if ("text".equals(messageType)) {
            String textMessage = message.getDataString("message");

            // Think 태그 감지 - THINKING_START/END ChatResponse 생성 및 상태 관리
            if (textMessage != null) {
                if (textMessage.contains("<think>") || textMessage.contains("<thinking>")) {
                    isThinkingMode.set(true);
                    return new ChatResponse(ChatResponse.Type.THINKING_START, "");
                } else if (textMessage.contains("</think>") || textMessage.contains("</thinking>")) {
                    isThinkingMode.set(false);
                    return new ChatResponse(ChatResponse.Type.THINKING_END, "");
                }
            }

            // Thinking 모드 중이면 null 반환 (중간 chunk 필터링)
            if (isThinkingMode.get()) {
                return null;
            }

            return new ChatResponse(ChatResponse.Type.CHAT_MESSAGE, textMessage);

        } else if ("tool_call".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.TOOL_CALL, message.getDataString("message"));
            response.setToolName(message.getDataString("toolName"));
            response.setStatus("start");
            response.setQuery(objectToString(message.getDataValue("toolArgs")));
            response.setToolCallId(message.getDataString("toolCallId"));
            return response;

        } else if ("tool_result".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.TOOL_CALL, message.getDataString("message"));
            response.setToolName(message.getDataString("toolName"));
            response.setStatus("end");
            response.setResult(message.getDataValue("result"));
            response.setToolCallId(message.getDataString("toolCallId"));
            response.setSuccess(message.getDataValue("success"));
            response.setError(message.getDataValue("error"));
            return response;

        } else if ("agent_task_start".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.AGENT_TASK_START, message.getDataString("message"));
            response.setTaskId(message.getDataString("taskId"));
            response.setAgentName(message.getDataString("agentName"));
            response.setTaskDescription(message.getDataString("taskDescription"));
            response.setTaskParams(message.getDataValue("taskParams"));
            return response;

        } else if ("agent_task_end".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.AGENT_TASK_END, message.getDataString("message"));
            response.setTaskId(message.getDataString("taskId"));
            response.setAgentName(message.getDataString("agentName"));
            response.setTaskResult(message.getDataValue("result"));

            // Safe type conversion for success
            Object successObj = message.getDataValue("success");
            if (successObj instanceof Boolean) {
                response.setTaskSuccess((Boolean) successObj);
            } else if (successObj != null) {
                response.setTaskSuccess(Boolean.valueOf(successObj.toString()));
            }

            response.setTaskError(message.getDataString("error"));

            // Safe type conversion for duration
            Object durationObj = message.getDataValue("duration");
            if (durationObj instanceof Double) {
                response.setDuration((Double) durationObj);
            } else if (durationObj instanceof Number) {
                response.setDuration(((Number) durationObj).doubleValue());
            }

            return response;

        } else if ("code_diff".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.CODE_DIFF, message.getDataString("message"));
            response.setFilePath(message.getDataString("filePath"));
            response.setModifiedCode(message.getDataString("modifiedCode"));
            response.setOriginalCode(message.getDataString("originalCode"));
            response.setDiff(message.getDataString("diff"));
            return response;

        } else {
            return new ChatResponse(ChatResponse.Type.CHAT_MESSAGE, message.getDataString("message"));
        }
    }


    private static ChatResponse convertError(WebSocketMessage message) {
        ChatResponse response = new ChatResponse(ChatResponse.Type.ERROR, message.getDataString("message"));

        // Convert details to additionalErrorMessage
        Object details = message.getDataValue("details");
        if (details != null) {
            response.setAdditionalErrorMessage(objectToString(details));
        }

        return response;
    }

    private static String objectToString(Object obj) {
        if (obj == null) {
            return "";
        }
        if (obj instanceof String) {
            return (String) obj;
        }
        try {
            return objectMapper.writeValueAsString(obj);
        } catch (Exception e) {
            return obj.toString();
        }
    }

    /**
     * Create chat request message
     */
    public static WebSocketMessage createChatRequest(String query) {
        return WebSocketMessage.createChatRequest(query);
    }

    /**
     * Create chat request message with editor info
     */
    public static WebSocketMessage createChatRequestWithEditorInfo(String query, EditorInfoExtractor.EditorInfo editorInfo) {
        return WebSocketMessage.createChatRequestWithEditorInfo(query, editorInfo);
    }

    /**
     * Create workspace sync message
     */
    public static WebSocketMessage createWorkspaceSync(Map<String, Object> workspaceData) {
        return WebSocketMessage.createWorkspaceSync(workspaceData);
    }

    /**
     * Create stream cancel message
     */
    public static WebSocketMessage createStreamCancel(String streamId) {
        return WebSocketMessage.builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.STREAM_CANCEL)
            .reqId(UUID.randomUUID().toString())
            .streamId(streamId)
            .build();
    }

    /**
     * Create UI action message
     */
    public static WebSocketMessage createUIAction(String action, Map<String, Object> data) {
        return WebSocketMessage.builder()
            .kind(MessageKind.UI)
            .action(action)
            .data(data)
            .build();
    }

    // Exception classes
    public static class MessageParseException extends RuntimeException {
        public MessageParseException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public static class MessageSerializeException extends RuntimeException {
        public MessageSerializeException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}