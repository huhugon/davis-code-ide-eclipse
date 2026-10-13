package com.skax.davis.ui.chat.message;

import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.annotation.JsonValue;

/**
 * NotifyMessage class for system notifications in the chat UI
 */
public class NotifyMessage {

    public enum Type {
        INFO("info"),
        WARNING("warning"),
        ERROR("error"),
        SUCCESS("success");

        private final String value;

        Type(String value) {
            this.value = value;
        }

        @JsonValue
        public String getValue() {
            return value;
        }
    }

    private String id;
    private Type type;
    private String title;
    private String message;
    private String errorCode;
    private String rawMessage;
    private String additionalErrorMessage;
    /** 오류 출처 — "llm_server" | "runtime" | "auth". 웹뷰가 AI 모델 서버 오류를 다른 카드로 그린다. */
    private String source;
    /** 같은 요청을 그대로 다시 보내면 풀릴 수 있는 일시 오류 — 재시도 버튼의 근거. */
    private boolean retryable;
    /** 스트리밍 도중 끊겨 앞선 응답 본문이 미완료로 남은 오류. */
    private boolean partialResponse;
    private String timestamp;
    private List<Action> actions;

    public static class Action {
        private String label;
        private String action;

        public Action(String label, String action) {
            this.label = label;
            this.action = action;
        }

        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public String getAction() {
            return action;
        }

        public void setAction(String action) {
            this.action = action;
        }
    }

    // Builder pattern for easy construction
    public static class Builder {
        private NotifyMessage message = new NotifyMessage();

        public Builder() {
            message.id = "notify-" + System.currentTimeMillis() + "-" + (int)(Math.random() * 10000);
            message.type = Type.INFO;
            message.timestamp = java.time.Instant.now().toString();
            message.actions = new ArrayList<>();
        }

        public Builder id(String id) {
            message.id = id;
            return this;
        }

        public Builder type(Type type) {
            message.type = type;
            return this;
        }

        public Builder title(String title) {
            message.title = title;
            return this;
        }

        public Builder message(String msg) {
            message.message = msg;
            return this;
        }

        public Builder errorCode(String errorCode) {
            message.errorCode = errorCode;
            return this;
        }

        public Builder rawMessage(String rawMessage) {
            message.rawMessage = rawMessage;
            return this;
        }

        public Builder additionalErrorMessage(String additionalErrorMessage) {
            message.additionalErrorMessage = additionalErrorMessage;
            return this;
        }

        public Builder source(String source) {
            message.source = source;
            return this;
        }
        public Builder retryable(boolean retryable) {
            message.retryable = retryable;
            return this;
        }
        public Builder partialResponse(boolean partialResponse) {
            message.partialResponse = partialResponse;
            return this;
        }
        public Builder addAction(String label, String action) {
            message.actions.add(new Action(label, action));
            return this;
        }

        public NotifyMessage build() {
            return message;
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    // Simple constructor for basic messages
    public NotifyMessage(String message) {
        this.id = "notify-" + System.currentTimeMillis() + "-" + (int)(Math.random() * 10000);
        this.type = Type.INFO;
        this.message = message;
        this.timestamp = java.time.Instant.now().toString();
        this.actions = new ArrayList<>();
    }

    // Default constructor
    public NotifyMessage() {
        this.actions = new ArrayList<>();
    }

    // Convert to JSON
    public String toJson() {
        ObjectMapper objectMapper = new ObjectMapper();
        try {
            return objectMapper.writeValueAsString(this);
        } catch (JsonProcessingException e) {
            e.printStackTrace(); // 디버깅을 위해 스택트레이스 출력
            return "{}";
        }
    }

    // Inner class for JSON serialization
    private static class NotifyMessageJson {
        String id;
        String type;
        String title;
        String message;
        String timestamp;
        List<Action> actions;
    }

    // Getters and setters
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public Type getType() {
        return type;
    }

    public void setType(Type type) {
        this.type = type;
    }

    public String getTitle() {
        return title;
    }

    public void setTitle(String title) {
        this.title = title;
    }

    public String getMessage() {
        return message;
    }

    public void setMessage(String message) {
        this.message = message;
    }

    public String getErrorCode() {
        return errorCode;
    }

    public void setErrorCode(String errorCode) {
        this.errorCode = errorCode;
    }

    public String getSource() {
        return source;
    }

    public void setSource(String source) {
        this.source = source;
    }

    public boolean isRetryable() {
        return retryable;
    }

    public void setRetryable(boolean retryable) {
        this.retryable = retryable;
    }

    public boolean isPartialResponse() {
        return partialResponse;
    }

    public void setPartialResponse(boolean partialResponse) {
        this.partialResponse = partialResponse;
    }

    public String getRawMessage() {
        return rawMessage;
    }

    public void setRawMessage(String rawMessage) {
        this.rawMessage = rawMessage;
    }

    public String getAdditionalErrorMessage() {
        return additionalErrorMessage;
    }

    public void setAdditionalErrorMessage(String additionalErrorMessage) {
        this.additionalErrorMessage = additionalErrorMessage;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public List<Action> getActions() {
        return actions;
    }

    public void setActions(List<Action> actions) {
        this.actions = actions;
    }
}