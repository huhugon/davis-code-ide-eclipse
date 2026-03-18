package com.skax.davis.ui.listener;

import com.skax.davis.ui.chat.protocol.ChatResponse;

public interface ChatEventListener {

	public void onMessageReceived(ChatResponse chatResponse);

	public void onConnectionStatusChanged(boolean isConnected);

	public void onConnectionError(Exception ex);

	public void onReconnectFailed(int attemptCount);

	public void onInitAfterConnected();

	/**
	 * Called when a reconnection attempt is about to start.
	 * @param attemptNumber current attempt number (1-based)
	 * @param maxAttempts maximum number of attempts
	 * @param delaySeconds delay before the attempt starts
	 */
	default void onReconnectAttempt(int attemptNumber, int maxAttempts, int delaySeconds) {
		// Default empty implementation for backward compatibility
	}

	/**
	 * Called on the UI thread before WebSocket disconnect/reconnect when the license key changes.
	 * Implementations should clear chat session id and UI (VS Code parity with reset session for license change).
	 */
	default void onLicenseKeyChangeBeforeReconnect() {
		// Default empty for backward compatibility
	}

}
