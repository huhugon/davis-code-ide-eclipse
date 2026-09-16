package com.skax.davis.ui.chat.protocol;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.skax.davis.ui.chat.model.ImageAttachmentItem;
import com.skax.davis.util.EditorInfoExtractor;
import com.skax.davis.util.PluginUniqueId;

/**
 * New WebSocket message structure according to updated specification
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class WebSocketMessage {

    private String kind;        // chat|workspace|system|ui
    private String action;      // specific action within kind
    private String reqId;       // request UUID (client to server)
    private String replyTo;     // reply to reqId (server to client)
    private String streamId;    // streaming session ID
    private String timestamp;   // ISO8601 timestamp
    private Map<String, Object> data;  // payload data

    private String chatId;       // request UUID (client to server)
    
	public WebSocketMessage() {
        this.data = new HashMap<>();
    }

    public WebSocketMessage(String kind, String action) {
        this();
        this.kind = kind;
        this.action = action;
        this.timestamp = Instant.now().toString();
    }

    // Builder pattern
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private WebSocketMessage message = new WebSocketMessage();

        public Builder kind(String kind) {
            message.kind = kind;
            return this;
        }

        public Builder action(String action) {
            message.action = action;
            return this;
        }

        public Builder reqId(String reqId) {
            message.reqId = reqId;
            return this;
        }

        public Builder replyTo(String replyTo) {
            message.replyTo = replyTo;
            return this;
        }

        public Builder streamId(String streamId) {
            message.streamId = streamId;
            return this;
        }

        public Builder timestamp(String timestamp) {
            message.timestamp = timestamp;
            return this;
        }

        public Builder data(Map<String, Object> data) {
            message.data = new HashMap<>(data);
            return this;
        }

        public Builder addData(String key, Object value) {
            message.data.put(key, value);
            return this;
        }
        
        public Builder chatId(String chatId) {
        	message.chatId = chatId;
        	return this;
        }

        public WebSocketMessage build() {
            if (message.timestamp == null) {
                message.timestamp = Instant.now().toString();
            }
            return message;
        }
    }

 // Static factory methods for common message types
    public static WebSocketMessage createRequest(String kind, String action, String query) {
        return builder()
            .kind(kind)
            .action(action)
            .reqId(PluginUniqueId.createReqId())
            .addData("query", query)
            .build();
    }
    
    // Static factory methods for common message types
    public static WebSocketMessage createRequest(String kind, String action, String query, String chatId) {
        return builder()
            .kind(kind)
            .action(action)
            .reqId(PluginUniqueId.createReqId())
            .chatId(chatId)
            .addData("query", query)
            .build();
    }
    
    
    // Static factory methods for common message types
    public static WebSocketMessage createChatHistoryAdd(String kind, String action) {
        return builder()
            .kind(kind)
            .action(action)
            .reqId(PluginUniqueId.createReqId())
            .build();
    }
    
    
    // Static factory methods for common message types
    public static WebSocketMessage createChatHistoryAdd(String kind, String action, String chatId) {
        return builder()
            .kind(kind)
            .action(action)
            .reqId(PluginUniqueId.createReqId())
            .chatId(chatId)
            .build();
    }
    
    
    public static WebSocketMessage createChatRequest(String query) {
        return createRequest(MessageKind.CHAT, ChatAction.CHAT_REQUEST, query);
    }

    public static WebSocketMessage createChatRequestWithEditorInfo(String query, String chatId, EditorInfoExtractor.EditorInfo editorInfo) {
        Builder builder = builder()
            .kind(MessageKind.CHAT)
            .action(ChatAction.CHAT_REQUEST)
            .reqId(PluginUniqueId.createReqId())
            .chatId(chatId)
            .addData("query", query)
            .addData("retryStatusVersion", 1);

        // activeEditor 추가 (optional)
        if (editorInfo.activeEditor != null) {
            Map<String, Object> activeEditorData = new HashMap<>();
            activeEditorData.put("filePath", editorInfo.activeEditor.filePath);
            if (editorInfo.activeEditor.selection != null) {
                Map<String, Integer> selectionData = new HashMap<>();
                selectionData.put("start_offset", editorInfo.activeEditor.selection.start_offset);
                //selectionData.put("startOffset", editorInfo.activeEditor.selection.start_offset);	  // TODO 임시 제거대상 (2025.09.24)
                selectionData.put("end_offset", editorInfo.activeEditor.selection.end_offset);
                //selectionData.put("endOffset", editorInfo.activeEditor.selection.end_offset);	  // TODO 임시 제거대상 (2025.09.24)
                activeEditorData.put("selection", selectionData);
            }
            //activeEditorData.put("uri", "");	// TODO 임시 제거대상 (2025.09.24)
            builder.addData("activeEditor", activeEditorData);
        }

        // openEditors 추가 (optional)
        if (editorInfo.openEditors != null && !editorInfo.openEditors.isEmpty()) {
            List<Map<String, Object>> openEditorsData = new ArrayList<>();
            for (EditorInfoExtractor.OpenEditor editor : editorInfo.openEditors) {
                Map<String, Object> editorData = new HashMap<>();
                editorData.put("filePath", editor.filePath);
                //editorData.put("uri", "");  // TODO 임시 제거대상 (2025.09.24)
                openEditorsData.add(editorData);
            }
            builder.addData("openEditors", openEditorsData);
        }

        // activeProject 추가 (optional)
        if (editorInfo.activeProject != null && !editorInfo.activeProject.trim().isEmpty()) {
            builder.addData("activeProject", editorInfo.activeProject);
        } else if (editorInfo.activeEditor != null && editorInfo.activeEditor.project != null) {
            // activeProject가 없을 때 activeEditor의 project를 대체로 사용
            builder.addData("activeProject", editorInfo.activeEditor.project.getName());
        }

        // openProjects 추가 (optional)
        if (editorInfo.openProjects != null && !editorInfo.openProjects.isEmpty()) {
            builder.addData("openProjects", editorInfo.openProjects);
        }

        // contextFiles 추가 (optional)
        if (editorInfo.contextFiles != null && !editorInfo.contextFiles.isEmpty()) {
            List<Map<String, Object>> contextFilesData = new ArrayList<>();
            for (EditorInfoExtractor.ContextFile contextFile : editorInfo.contextFiles) {
                Map<String, Object> fileData = new HashMap<>();
                fileData.put("filePath", contextFile.filePath);
                fileData.put("type", contextFile.type);
                contextFilesData.add(fileData);
            }
            builder.addData("contextFiles", contextFilesData);
        }

        // autoContext 추가 (optional) - 자동 수집된 최근 수정 파일
        if (editorInfo.autoContext != null && !editorInfo.autoContext.isEmpty()) {
            List<Map<String, Object>> autoContextData = new ArrayList<>();
            for (EditorInfoExtractor.ContextFile contextFile : editorInfo.autoContext) {
                Map<String, Object> fileData = new HashMap<>();
                fileData.put("filePath", contextFile.filePath);
                fileData.put("type", contextFile.type);
                autoContextData.add(fileData);
            }
            builder.addData("autoContext", autoContextData);
        }

        // dirtyFiles 추가 (DC-603 V2 dirty editor guard).
        // 항상 직렬화 — 빈 배열은 "dirty 파일 없음"을 명시적으로 의미한다.
        // Runtime이 V2 미지원 버전이면 이 필드는 무시되므로 V1 호환에 영향 없음.
        List<String> dirtyFilesData = new ArrayList<>();
        if (editorInfo.dirtyFiles != null) {
            dirtyFilesData.addAll(editorInfo.dirtyFiles);
        }
        builder.addData("dirtyFiles", dirtyFilesData);

        return builder.build();
    }

    public static WebSocketMessage createChatRequestWithEditorInfo(String query, String chatId, EditorInfoExtractor.EditorInfo editorInfo, List<ImageAttachmentItem> images) {
        WebSocketMessage msg = createChatRequestWithEditorInfo(query, chatId, editorInfo);

        // images 배열 추가 (비어 있지 않은 경우만)
        if (images != null && !images.isEmpty()) {
            List<Map<String, Object>> imagesData = new ArrayList<>();
            for (ImageAttachmentItem image : images) {
                Map<String, Object> imageMap = new HashMap<>();
                imageMap.put("data", image.getBase64Data());
                imageMap.put("mediaType", image.getMediaType());
                imagesData.add(imageMap);
            }
            msg.putData("images", imagesData);
        }

        return msg;
    }

    public static WebSocketMessage createWorkspaceSync(Map<String, Object> workspaceData) {
        return builder()
            .kind(MessageKind.WORKSPACE)
            .action(WorkspaceAction.WORKSPACE_SYNC)
            .reqId(PluginUniqueId.createReqId())
            .data(workspaceData)
            .build();
    }

    // Getters and Setters
    public String getKind() {
        return kind;
    }

    public void setKind(String kind) {
        this.kind = kind;
    }

    public String getAction() {
        return action;
    }

    public void setAction(String action) {
        this.action = action;
    }

    public String getReqId() {
        return reqId;
    }

    public void setReqId(String reqId) {
        this.reqId = reqId;
    }

    public String getReplyTo() {
        return replyTo;
    }

    public void setReplyTo(String replyTo) {
        this.replyTo = replyTo;
    }

    public String getStreamId() {
        return streamId;
    }

    public void setStreamId(String streamId) {
        this.streamId = streamId;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    public Map<String, Object> getData() {
        return data;
    }

    public void setData(Map<String, Object> data) {
        this.data = data != null ? data : new HashMap<>();
    }

    // Convenience methods for data access
    public Object getDataValue(String key) {
        return data != null ? data.get(key) : null;
    }

    public String getDataString(String key) {
        Object value = getDataValue(key);
        return value != null ? value.toString() : null;
    }

    public void putData(String key, Object value) {
        if (data == null) {
            data = new HashMap<>();
        }
        data.put(key, value);
    }

    public String getChatId() {
		return chatId;
	}

	public void setChatId(String chatId) {
		this.chatId = chatId;
	}
    
    // Helper method to generate message type string for legacy compatibility
    public String getMessageType() {
        return kind + "/" + action;
    }

    @Override
    public String toString() {
        return String.format("WebSocketMessage{kind='%s', action='%s', reqId='%s', replyTo='%s', streamId='%s', timestamp='%s', data=%s}",
                kind, action, reqId, replyTo, streamId, timestamp, data);
    }
}