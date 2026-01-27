package com.skax.davis.ui.chat.state;

/**
 * Listener interface for chat state changes.
 *
 * <p>Implementations of this interface can be registered with {@link ChatStateManager}
 * to receive notifications when chat state changes occur.</p>
 *
 * <p>This follows the Observer pattern, allowing loose coupling between
 * state management and UI updates.</p>
 *
 * @since 2.0.0
 */
@FunctionalInterface
public interface ChatStateListener {

	/**
	 * Called when a state property changes.
	 *
	 * @param propertyName the name of the changed property
	 *                     (e.g., "currentStreamId", "inputEnabled", "all")
	 * @param newValue the new value of the property, or null if cleared/not applicable
	 */
	void onStateChanged(String propertyName, Object newValue);
}
