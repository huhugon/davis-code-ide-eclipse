package com.skax.davis.ui.chat.protocol;

public class ChatRequest {

	private String type = null;
	private String query = null;
	private Config config = null;

	private String chatId = "";
	
	public ChatRequest(String query) {
		this.type = "chat_message";
		this.query = query;
		this.config = new Config(true);
	}
	
	public String getChatId() {
		return chatId;
	}

	public void setChatId(String chatId) {
		this.chatId = chatId;
	}

	public static class Config {
		
		private boolean streaming = false;
		
		public Config(boolean streaming) {
			this.streaming = streaming;
		}
	}
	
}
