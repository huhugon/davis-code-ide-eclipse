package com.skax.davis.ui.chat.facade;

/**
 * Interface defining UI operations for chat view.
 *
 * <p>This interface separates UI-related operations from other concerns,
 * following the Interface Segregation Principle (ISP).</p>
 *
 * @since 2.0.0
 */
public interface ChatUIOperations {

	/**
	 * Clears the input area.
	 */
	void clearInputArea();

	/**
	 * Resets the current chat session and requests a new server-issued chat ID.
	 */
	void startNewChatSession();

	/**
	 * Gets the text from the input area.
	 *
	 * @return the input text
	 */
	String getInputAreaText();

	/**
	 * Checks if input is currently enabled.
	 *
	 * @return true if input is enabled
	 */
	boolean isInputEnabled();

	/**
	 * Cancels the cancel button timer.
	 */
	void cancelButtonTimerCancel();

	/**
	 * Hides the cancel button.
	 */
	void hideCancelButton();

	/**
	 * DC-836: 관측된 모든 활성 streamId에 stream_cancel 전송 (VS Code cancel fan-out).
	 */
	void broadcastStreamCancel();

	/**
	 * Notifies the view of a connection status change.
	 *
	 * @param isConnected true if connected, false otherwise
	 */
	void onConnectionStatusChanged(boolean isConnected);

	/**
	 * Shows a new class wizard dialog.
	 *
	 * @param codeContent the code content to populate
	 * @param charset the character set
	 */
	void showNewClassWizard(String codeContent, String charset);

	/**
	 * Shows a custom new file wizard dialog.
	 *
	 * @param codeContent the code content to populate
	 * @param charset the character set
	 * @param extension the file extension
	 */
	void showCustomNewFileWizard(String codeContent, String charset, String extension);

	/**
	 * Checks if new class wizard should be used for Java files.
	 *
	 * @return true if new class wizard should be used
	 */
	boolean shouldUseNewClassWizard();

	void setHistoryLoading(boolean b);
}
