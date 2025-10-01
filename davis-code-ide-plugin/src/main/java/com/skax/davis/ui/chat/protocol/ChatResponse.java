package com.skax.davis.ui.chat.protocol;

import com.fasterxml.jackson.annotation.JsonProperty;

public class ChatResponse {

    private String type;
    private String message;

    // Tool-related fields
    @JsonProperty("tool_name")
    private String tool_name;
    private String status;
    private String query;
    private Object result;
    @JsonProperty("tool_call_id")
    private String tool_call_id;
    private Object success;
    private Object error;

    // Message routing fields
    @JsonProperty("reply_to")
    private String reply_to;
    @JsonProperty("stream_id")
    private String stream_id;
    
    // error-related fields
    private String additionalErrorMessage;
    
    
    // code_diff-related fields
    @JsonProperty("new_content")
    private String new_content;
    @JsonProperty("resource_absolute_path")
	private String resource_absolute_path;

    // loading-related fields
    @JsonProperty("loading_id")
    private String loading_id;

	// 기본 생성자 (Jackson 역직렬화용)
	public ChatResponse() {
	}

	public ChatResponse(String type, String message) {
        this.type = type;
        this.message = message;
    }
    
    public String getType() {
        return type;
    }
    
    public String getMessage() {
        return message;
    }
    
    public void setType(String type) {
        this.type = type;
    }
    
    public void setMessage(String message) {
        this.message = message;
    }

    // Tool-related getters and setters
    public String getToolName() {
        return tool_name;
    }

    public void setToolName(String tool_name) {
        this.tool_name = tool_name;
    }

    public String getStatus() {
        return status;
    }

    public void setStatus(String status) {
        this.status = status;
    }

    public String getQuery() {
        return query;
    }

    public void setQuery(String query) {
        this.query = query;
    }

    public Object getResult() {
        return result;
    }

    public void setResult(Object result) {
        this.result = result;
    }

    public String getToolCallId() {
        return tool_call_id;
    }

    public void setToolCallId(String tool_call_id) {
        this.tool_call_id = tool_call_id;
    }

    public Object getSuccess() {
        return success;
    }

    public void setSuccess(Object success) {
        this.success = success;
    }

    public Object getError() {
        return error;
    }

    public void setError(Object error) {
        this.error = error;
    }

    public String getReplyTo() {
        return reply_to;
    }

    public void setReplyTo(String reply_to) {
        this.reply_to = reply_to;
    }

	public String getAdditionalErrorMessage() {
		return additionalErrorMessage;
	}

	public void setAdditionalErrorMessage(String additionalErrorMessage) {
		this.additionalErrorMessage = additionalErrorMessage;
	}
	
	public String getNew_content() {
		return new_content;
	}

	public void setNew_content(String new_content) {
		this.new_content = new_content;
	}

    public String getResource_absolute_path() {
		return resource_absolute_path;
	}

	public void setResource_absolute_path(String resource_absolute_path) {
		this.resource_absolute_path = resource_absolute_path;
	}

	public String getStreamId() {
		return stream_id;
	}

	public void setStreamId(String stream_id) {
		this.stream_id = stream_id;
	}

	public String getLoadingId() {
		return loading_id;
	}

	public void setLoadingId(String loading_id) {
		this.loading_id = loading_id;
	}

	public static class Type {
        public static final String CHAT_MESSAGE = "chat_message";
        public static final String STREAM_START = "stream_start";
        public static final String STREAM_END = "stream_end";
        public static final String TOOL_CALL = "tool_call";
        public static final String ERROR = "error";

        public static final String CODE_DIFF = "code_diff";
        public static final String LOADING_START = "loading_start";
        public static final String LOADING_END = "loading_end";
    }
    
}
