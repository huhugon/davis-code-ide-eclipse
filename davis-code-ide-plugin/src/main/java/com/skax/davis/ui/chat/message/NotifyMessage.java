package com.skax.davis.ui.chat.message;

import java.util.ArrayList;
import java.util.List;
import com.google.gson.Gson;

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

        public String getValue() {
            return value;
        }
    }

    private String id;
    private Type type;
    private String title;
    private String message;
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
        Gson gson = new Gson();
        // Convert enum to string for JSON
        NotifyMessageJson jsonMessage = new NotifyMessageJson();
        jsonMessage.id = this.id;
        jsonMessage.type = this.type.getValue();
        jsonMessage.title = this.title;
        jsonMessage.message = this.message;
        jsonMessage.timestamp = this.timestamp;
        jsonMessage.actions = this.actions;

        return gson.toJson(jsonMessage);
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