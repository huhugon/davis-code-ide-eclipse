package com.skax.davis.ui.chat.service;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.ProjectChangeMonitor;

/**
 * Registry for managing multiple ChatWebSocketManager instances.
 * Each chat tab (ChatContentView) has its own WebSocket connection
 * identified by csid.
 *
 * Also manages registration of ProjectEventListeners to ProjectChangeMonitor.
 */
public class ChatWebSocketManagerRegistry {

	private static final Logger logger = LoggerFactory.getLogger(ChatWebSocketManagerRegistry.class);

	private static ChatWebSocketManagerRegistry instance;
	private Map<String, ChatWebSocketManager> managers = new ConcurrentHashMap<>();
	private ProjectChangeMonitor projectChangeMonitor;

	private ChatWebSocketManagerRegistry() {
		logger.debug("ChatWebSocketManagerRegistry initialized");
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
	 * Get or create a ChatWebSocketManager for the given chat connection ID
	 * @param csid unique identifier for the chat connection
	 * @return ChatWebSocketManager instance for this connection
	 */
	public ChatWebSocketManager getOrCreate(String csid) {
		return managers.computeIfAbsent(csid, id -> {
			logger.debug("Creating new ChatWebSocketManager for session: {}", id);
			ChatWebSocketManager manager = new ChatWebSocketManager(id);

			// Register ProjectEventListener to ProjectChangeMonitor
			projectChangeMonitor.addProjectEventListener(manager.getProjectEventListener());
			logger.debug("ProjectEventListener registered for session: {}", id);

			return manager;
		});
	}

	/**
	 * Get an existing ChatWebSocketManager for the given chat session ID
	 * @param csid unique identifier for the chat session
	 * @return ChatWebSocketManager instance or null if not found
	 */
	public ChatWebSocketManager get(String csid) {
		return managers.get(csid);
	}

	/**
	 * Remove and disconnect a ChatWebSocketManager for the given chat session ID
	 * @param csid unique identifier for the chat session
	 */
	public void remove(String csid) {
		ChatWebSocketManager manager = managers.remove(csid);
		if (manager != null) {
			logger.debug("Removing and disconnecting ChatWebSocketManager for connection: {}", csid);

			// Unregister ProjectEventListener from ProjectChangeMonitor
			projectChangeMonitor.removeProjectEventListener(manager.getProjectEventListener());
			logger.debug("ProjectEventListener unregistered for connection: {}", csid);

			// Disconnect WebSocket
			manager.disconnect();
		}
	}

	/**
	 * Check if a manager exists for the given chat session ID
	 * @param csid unique identifier for the chat connection
	 * @return true if manager exists
	 */
	public boolean contains(String csid) {
		return managers.containsKey(csid);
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
		logger.debug("Disposing all ChatWebSocketManager instances ({})", managers.size());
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
		logger.debug("All ChatWebSocketManager instances disposed and listeners unregistered");
	}

	/**
	 * Check if any WebSocket manager is currently connected
	 * @return true if at least one WebSocket connection is active
	 */
	public boolean hasActiveConnection() {
		return managers.values().stream()
				.anyMatch(ChatWebSocketManager::isConnected);
	}

	/**
	 * 그 포트의 Runtime 에 붙어 있는 이 Eclipse 의 WebSocket 연결 수 — 공유 Runtime 정지 판정에서 자기 연결을 빼고,
	 * 그 Runtime 이 이 Eclipse 가 접속한 것인지(정지 대상) 볼 때 쓴다. 다른 포트에 붙은 연결은 세지 않는다.
	 */
	public int getConnectedCount(int port) {
		return (int) managers.values().stream()
				.filter(manager -> manager.getConnectedPort() == port)
				.count();
	}

	/**
	 * 그 포트의 Runtime 에 붙은 이 Eclipse 의 연결을 닫는다 — 정지를 요청하기 전에 자기 연결을 빼서 런타임이 정지를 거부하지 않게
	 * 한다. 매니저는 남겨 정지 뒤 다시 연결한다. 실제로 닫은 열린 연결 수를 돌려준다 — 0 이면 호출자가 빠지길 기다리지 않는다.
	 */
	public int closeConnections(int port) {
		int closed = 0;
		for (ChatWebSocketManager manager : managers.values()) {
			if (manager.getConnectedPort() == port && manager.closeConnection()) {
				closed++;
			}
		}
		return closed;
	}

	/**
	 * Return any currently connected manager (DC-878: 설정 UI의 llm_config 송신용).
	 * @return connected manager, or null if none
	 */
	public ChatWebSocketManager getFirstConnectedManager() {
		return managers.values().stream()
				.filter(ChatWebSocketManager::isConnected)
				.findFirst()
				.orElse(null);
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
