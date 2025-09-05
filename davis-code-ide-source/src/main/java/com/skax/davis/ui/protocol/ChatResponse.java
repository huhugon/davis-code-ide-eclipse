package com.skax.davis.ui.protocol;

public class ChatResponse {
	
    private String type;
    private String message;
    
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
    
    public static class Type {
        public static final String CHAT_MESSAGE = "chat_message";
        public static final String STREAM_START = "stream_start";
        public static final String STREAM_END = "stream_end";
        public static final String ERROR = "error";
    }
    
}
