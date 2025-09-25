package com.skax.davis.ui.chat.service;

public class ChatServiceManager {
	
	private AuthService authService = null;
	
	public ChatServiceManager() {
		this.authService = new AuthService();
	}
	
	public AuthService getAuthService() {
		return this.authService;
	}
	
	public void dispose() {
		this.authService.dispose();
	}
}
