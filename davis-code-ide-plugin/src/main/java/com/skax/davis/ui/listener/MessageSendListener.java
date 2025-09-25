package com.skax.davis.ui.listener;

public interface MessageSendListener {
	
	void onMessageSend(String workDoneToken, String message);
	
	void onMessageCancel();
}
