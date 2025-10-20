package com.skax.davis.ui.chat.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.ProjectChangeMonitor;

/**
 * Registry for managing multiple ChatWebSocketManager instances.
 * Each chat tab (ChatContentView) has its own WebSocket connection
 * identified by chatSessionId.
 *
 * Also manages registration of ProjectEventListeners to ProjectChangeMonitor.
 */
public class ChatWebSocketManagerRegistry {

	private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketManagerRegistry.class);

	private static ChatWebSocketManagerRegistry instance;
	private Map<String, ChatWebSocketManager> managers = new ConcurrentHashMap<>();
	private ProjectChangeMonitor projectChangeMonitor;

	private ChatWebSocketManagerRegistry() {
		logger.info("ChatWebSocketManagerRegistry initialized");
		// Get singleton ProjectChangeMonitor instance
		this.projectChangeMonitor = ProjectChangeMonitor.getInstance();
	}

	public static synchronized ChatWebSocketManagerRegistry getInstance() {
		if (instance == null) {
			instance = new ChatWebSocketManagerRegistry();
		}
		return instance;
	}

	/**
	 * Get or create a ChatWebSocketManager for the given chat session ID
	 * @param chatSessionId unique identifier for the chat session
	 * @return ChatWebSocketManager instance for this session
	 */
	public ChatWebSocketManager getOrCreate(String chatSessionId) {
		return managers.computeIfAbsent(chatSessionId, id -> {
			logger.info("Creating new ChatWebSocketManager for session: {}", id);
			ChatWebSocketManager manager = new ChatWebSocketManager(id);

			// Register ProjectEventListener to ProjectChangeMonitor
			projectChangeMonitor.addProjectEventListener(manager.getProjectEventListener());
			logger.info("ProjectEventListener registered for session: {}", id);

			return manager;
		});
	}

	/**
	 * Get an existing ChatWebSocketManager for the given chat session ID
	 * @param chatSessionId unique identifier for the chat session
	 * @return ChatWebSocketManager instance or null if not found
	 */
	public ChatWebSocketManager get(String chatSessionId) {
		return managers.get(chatSessionId);
	}

	/**
	 * Remove and disconnect a ChatWebSocketManager for the given chat session ID
	 * @param chatSessionId unique identifier for the chat session
	 */
	public void remove(String chatSessionId) {
		ChatWebSocketManager manager = managers.remove(chatSessionId);
		if (manager != null) {
			logger.info("Removing and disconnecting ChatWebSocketManager for session: {}", chatSessionId);

			// Unregister ProjectEventListener from ProjectChangeMonitor
			projectChangeMonitor.removeProjectEventListener(manager.getProjectEventListener());
			logger.info("ProjectEventListener unregistered for session: {}", chatSessionId);

			// Disconnect WebSocket
			manager.disconnect();
		}
	}

	/**
	 * Check if a manager exists for the given chat session ID
	 * @param chatSessionId unique identifier for the chat session
	 * @return true if manager exists
	 */
	public boolean contains(String chatSessionId) {
		return managers.containsKey(chatSessionId);
	}

	/**
	 * Get the number of active managers
	 * @return number of active ChatWebSocketManager instances
	 */
	public int getActiveManagerCount() {
		return managers.size();
	}

	/**
	 * Dispose all managers and disconnect all connections
	 */
	public void disposeAll() {
		logger.info("Disposing all ChatWebSocketManager instances ({})", managers.size());
		managers.values().forEach(manager -> {
			try {
				// Unregister ProjectEventListener
				projectChangeMonitor.removeProjectEventListener(manager.getProjectEventListener());

				// Disconnect WebSocket
				manager.disconnect();
			} catch (Exception e) {
				logger.error("Error disposing manager", e);
			}
		});
		managers.clear();
		logger.info("All ChatWebSocketManager instances disposed and listeners unregistered");
	}

	/**
	 * Reset the singleton instance (for testing purposes)
	 */
	public static synchronized void resetInstance() {
		if (instance != null) {
			instance.disposeAll();
			instance = null;
		}
	}
}
