package com.skax.davis.ui.chat.protocol;

import java.util.Map;
import java.util.UUID;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.util.EditorInfoExtractor;

/**
 * Factory for WebSocket message serialization/deserialization
 */
public class MessageFactory {

    private static final ObjectMapper objectMapper = new ObjectMapper();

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
     */
    public static ChatResponse toLegacyChatResponse(WebSocketMessage message) {
        String messageType = message.getMessageType();
        ChatResponse response = null;

        switch (messageType) {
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
            return new ChatResponse(ChatResponse.Type.CHAT_MESSAGE, message.getDataString("message"));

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

        } else if ("loading_start".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.LOADING_START, message.getDataString("message"));
            response.setLoadingId(message.getDataString("loading_id"));
            return response;

        } else if ("loading_end".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.LOADING_END, message.getDataString("message"));
            response.setLoadingId(message.getDataString("loading_id"));
            return response;

        } else if ("code_diff".equals(messageType)) {
            ChatResponse response = new ChatResponse(ChatResponse.Type.CODE_DIFF, "");
            response.setNew_content(message.getDataString("new_content"));
            response.setResource_absolute_path(message.getDataString("resource_absolute_path"));
            return response;

        } else {
            return new ChatResponse(ChatResponse.Type.CHAT_MESSAGE, message.getDataString("message"));
        }
    }

    private static ChatResponse convertCodeDiff(WebSocketMessage message) {
        ChatResponse response = new ChatResponse(ChatResponse.Type.CODE_DIFF, "");
        response.setNew_content(message.getDataString("new_content"));
        response.setResource_absolute_path(message.getDataString("resource_absolute_path"));
        return response;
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