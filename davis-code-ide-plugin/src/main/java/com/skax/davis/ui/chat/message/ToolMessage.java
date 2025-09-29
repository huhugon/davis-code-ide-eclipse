package com.skax.davis.ui.chat.message;

import java.util.ArrayList;
import java.util.List;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * ToolMessage class for tool execution results in the chat UI
 */
public class ToolMessage {

    public enum Status {
        RUNNING("running"),
        SUCCESS("success"),
        ERROR("error");

        private final String value;

        Status(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }
    }

    public enum SectionType {
        TEXT("text"),
        JSON("json"),
        CODE("code"),
        METRIC("metric");

        private final String value;

        SectionType(String value) {
            this.value = value;
        }

        public String getValue() {
            return value;
        }
    }

    private String id;
    private String toolName;
    private Status status;
    private boolean expanded;
    private List<Section> sections;

    public static class Section {
        private String label;
        private Object content;
        private SectionType type;
        private String language; // for code type

        public Section(String label, Object content, SectionType type) {
            this.label = label;
            this.content = content;
            this.type = type;
        }

        public Section(String label, Object content, SectionType type, String language) {
            this.label = label;
            this.content = content;
            this.type = type;
            this.language = language;
        }

        // Getters and setters
        public String getLabel() {
            return label;
        }

        public void setLabel(String label) {
            this.label = label;
        }

        public Object getContent() {
            return content;
        }

        public void setContent(Object content) {
            this.content = content;
        }

        public SectionType getType() {
            return type;
        }

        public void setType(SectionType type) {
            this.type = type;
        }

        public String getLanguage() {
            return language;
        }

        public void setLanguage(String language) {
            this.language = language;
        }
    }

    // Builder pattern for easy construction
    public static class Builder {
        private ToolMessage message = new ToolMessage();

        public Builder() {
            message.id = "tool-" + System.currentTimeMillis() + "-" + (int)(Math.random() * 10000);
            message.status = Status.RUNNING;
            message.expanded = false;
            message.sections = new ArrayList<>();
        }

        public Builder id(String id) {
            message.id = id;
            return this;
        }

        public Builder toolName(String toolName) {
            message.toolName = toolName;
            return this;
        }

        public Builder status(Status status) {
            message.status = status;
            return this;
        }

        public Builder expanded(boolean expanded) {
            message.expanded = expanded;
            return this;
        }

        public Builder addSection(String label, Object content, SectionType type) {
            message.sections.add(new Section(label, content, type));
            return this;
        }

        public Builder addSection(String label, Object content, SectionType type, String language) {
            message.sections.add(new Section(label, content, type, language));
            return this;
        }

        public Builder addTextSection(String label, String content) {
            return addSection(label, content, SectionType.TEXT);
        }

        public Builder addJsonSection(String label, Object content) {
            return addSection(label, content, SectionType.JSON);
        }

        public Builder addCodeSection(String label, String content, String language) {
            return addSection(label, content, SectionType.CODE, language);
        }

        public Builder addMetricSection(String label, Object content) {
            return addSection(label, content, SectionType.METRIC);
        }

        public ToolMessage build() {
            return message;
        }
    }

    public static Builder builder() {
        return new Builder();
    }

    // Simple constructor for basic tool messages
    public ToolMessage(String toolName) {
        this.id = "tool-" + System.currentTimeMillis() + "-" + (int)(Math.random() * 10000);
        this.toolName = toolName;
        this.status = Status.RUNNING;
        this.expanded = false;
        this.sections = new ArrayList<>();
    }

    // Default constructor
    public ToolMessage() {
        this.sections = new ArrayList<>();
    }

    // Convert to JSON
    public String toJson() {
        ObjectMapper objectMapper = new ObjectMapper();
        // Convert enums to strings for JSON
        ToolMessageJson jsonMessage = new ToolMessageJson();
        jsonMessage.id = this.id;
        jsonMessage.toolName = this.toolName;
        jsonMessage.status = this.status.getValue();
        jsonMessage.expanded = this.expanded;
        jsonMessage.sections = new ArrayList<>();

        for (Section section : this.sections) {
            SectionJson sectionJson = new SectionJson();
            sectionJson.label = section.label;
            sectionJson.content = section.content;
            sectionJson.type = section.type.getValue();
            sectionJson.language = section.language;
            jsonMessage.sections.add(sectionJson);
        }

        try {
            return objectMapper.writeValueAsString(jsonMessage);
        } catch (JsonProcessingException e) {
            return "{}";
        }
    }

    // Inner classes for JSON serialization
    private static class ToolMessageJson {
        String id;
        String toolName;
        String status;
        boolean expanded;
        List<SectionJson> sections;
    }

    private static class SectionJson {
        String label;
        Object content;
        String type;
        String language;
    }

    // Helper methods for managing sections
    public void addSection(String label, Object content, SectionType type) {
        this.sections.add(new Section(label, content, type));
    }

    public void addSection(String label, Object content, SectionType type, String language) {
        this.sections.add(new Section(label, content, type, language));
    }

    public void updateStatus(Status status) {
        this.status = status;
    }

    public void setExpanded(boolean expanded) {
        this.expanded = expanded;
    }

    // Getters and setters
    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getToolName() {
        return toolName;
    }

    public void setToolName(String toolName) {
        this.toolName = toolName;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }

    public boolean isExpanded() {
        return expanded;
    }

    public List<Section> getSections() {
        return sections;
    }

    public void setSections(List<Section> sections) {
        this.sections = sections;
    }
}