package com.skax.davis.ui.chat.state;

import java.util.ArrayList;
import java.util.List;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Manages all chat-related state in a centralized, thread-safe manner.
 *
 * <p>This class follows the Single Responsibility Principle by separating
 * state management from the ChatContentView, making the code more testable
 * and maintainable.</p>
 *
 * <p>Thread Safety: All state-modifying methods are synchronized to prevent
 * race conditions in the SWT Display thread environment.</p>
 *
 * @since 2.0.0
 */
public class ChatStateManager {

	// Current AI message being streamed
	private StringBuilder currentAiMessage = new StringBuilder();

	// Current request ID
	private String currentReqId;

	// Current stream ID
	private String currentStreamId;

	// Input enabled state
	private boolean inputEnabled = true;

	// State change listeners (for future extensibility)
	private final List<ChatStateListener> listeners = new ArrayList<>();

	private static final Logger logger = LoggerFactory.getLogger(ChatStateManager.class);

	/**
	 * Gets the current AI message being accumulated during streaming.
	 *
	 * @return the current AI message StringBuilder
	 */
	public synchronized StringBuilder getCurrentAiMessage() {
		return currentAiMessage;
	}

	/**
	 * Clears the current AI message.
	 * Creates a new StringBuilder instance to ensure clean state.
	 */
	public synchronized void clearCurrentAiMessage() {
		currentAiMessage = new StringBuilder();
		notifyStateChanged("currentAiMessage", null);
	}

	/**
	 * Gets the current request ID.
	 *
	 * @return the current request ID, or null if not set
	 */
	public synchronized String getCurrentReqId() {
		return currentReqId;
	}

	/**
	 * Sets the current request ID.
	 *
	 * @param reqId the request ID to set
	 */
	public synchronized void setCurrentReqId(String reqId) {
		this.currentReqId = reqId;
		notifyStateChanged("currentReqId", reqId);
	}

	/**
	 * Clears the current request ID.
	 */
	public synchronized void clearCurrentReqId() {
		this.currentReqId = null;
		notifyStateChanged("currentReqId", null);
	}

	/**
	 * Gets the current stream ID.
	 *
	 * @return the current stream ID, or null if not set
	 */
	public synchronized String getCurrentStreamId() {
		return currentStreamId;
	}

	/**
	 * Sets the current stream ID.
	 *
	 * @param streamId the stream ID to set
	 */
	public synchronized void setCurrentStreamId(String streamId) {
		this.currentStreamId = streamId;
		notifyStateChanged("currentStreamId", streamId);
	}

	/**
	 * Clears the current stream ID.
	 */
	public synchronized void clearCurrentStreamId() {
		this.currentStreamId = null;
		notifyStateChanged("currentStreamId", null);
	}

	/**
	 * Checks if input is currently enabled.
	 *
	 * @return true if input is enabled, false otherwise
	 */
	public synchronized boolean isInputEnabled() {
		return inputEnabled;
	}

	/**
	 * Sets the input enabled state.
	 *
	 * @param enabled true to enable input, false to disable
	 */
	public synchronized void setInputEnabled(boolean enabled) {
		this.inputEnabled = enabled;
		notifyStateChanged("inputEnabled", enabled);
	}

	/**
	 * Clears all state to initial values.
	 * Useful when starting a new chat session.
	 */
	public synchronized void clearAll() {
		currentAiMessage = new StringBuilder();
		currentReqId = null;
		currentStreamId = null;
		// Note: inputEnabled is not reset as it's controlled by connection state
		notifyStateChanged("all", null);
	}

	/**
	 * Adds a state change listener.
	 *
	 * @param listener the listener to add
	 */
	public void addListener(ChatStateListener listener) {
		if (listener != null && !listeners.contains(listener)) {
			listeners.add(listener);
		}
	}

	/**
	 * Removes a state change listener.
	 *
	 * @param listener the listener to remove
	 */
	public void removeListener(ChatStateListener listener) {
		listeners.remove(listener);
	}

	/**
	 * Notifies all registered listeners of a state change.
	 *
	 * @param propertyName the name of the changed property
	 * @param newValue the new value (may be null)
	 */
	private void notifyStateChanged(String propertyName, Object newValue) {
		for (ChatStateListener listener : listeners) {
			try {
				listener.onStateChanged(propertyName, newValue);
			} catch (Exception e) {
				// Prevent listener exceptions from affecting state management
				logger.warn("Error notifying state listener: {}", e.getMessage(), e);
			}
		}
	}

	/**
	 * Gets a snapshot of current state for debugging.
	 *
	 * @return a string representation of current state
	 */
	@Override
	public synchronized String toString() {
		return "ChatStateManager{" +
				"currentAiMessage.length=" + currentAiMessage.length() +
				", currentReqId='" + currentReqId + '\'' +
				", currentStreamId='" + currentStreamId + '\'' +
				", inputEnabled=" + inputEnabled +
				'}';
	}
}
