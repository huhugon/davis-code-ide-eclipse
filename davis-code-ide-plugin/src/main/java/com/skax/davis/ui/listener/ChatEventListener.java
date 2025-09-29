package com.skax.davis.ui.listener;

import com.skax.davis.ui.chat.protocol.ChatResponse;

public interface ChatEventListener {

	public void onMessageReceived(ChatResponse chatResponse);

	public void onConnectionStatusChanged(boolean isConnected);

	public void onConnectionError(Exception ex);

	public void onReconnectFailed(int attemptCount);

	public void onInitAfterConnected();

}
