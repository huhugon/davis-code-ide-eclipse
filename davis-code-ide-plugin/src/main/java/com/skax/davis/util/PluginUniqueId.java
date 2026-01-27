package com.skax.davis.util;

import java.util.UUID;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Manages a unique identifier for the plugin instance.
 * <p>
 * This class generates and maintains a single unique ID for the entire plugin lifecycle.
 * The ID is generated once when {@link #getInstance()} is first called (typically during plugin startup)
 * and remains constant throughout the plugin's runtime.
 * </p>
 * <p>
 * Thread-safe singleton implementation using Bill Pugh Singleton pattern.
 * </p>
 *
 * @author DAVIS Code Plugin Team
 */
public final class PluginUniqueId {

	private static final Logger logger = LoggerFactory.getLogger(PluginUniqueId.class);

	private final String uniqueId;

	/**
	 * Private constructor to prevent external instantiation.
	 * Generates a unique ID using UUID when the instance is created.
	 */
	private PluginUniqueId() {
		this.uniqueId = UUID.randomUUID().toString();
		logger.debug("Plugin unique ID generated: {}", uniqueId);
	}

	/**
	 * Bill Pugh Singleton implementation using holder pattern.
	 * This ensures thread-safe lazy initialization without synchronization overhead.
	 */
	private static class InstanceHolder {
		private static final PluginUniqueId INSTANCE = new PluginUniqueId();
	}

	/**
	 * Returns the singleton instance of PluginUniqueId.
	 * <p>
	 * The first call to this method initializes the instance and generates the unique ID.
	 * Subsequent calls return the same instance with the same ID.
	 * </p>
	 *
	 * @return the singleton instance
	 */
	public static PluginUniqueId getInstance() {
		return InstanceHolder.INSTANCE;
	}

	/**
	 * Returns the plugin's unique identifier.
	 * <p>
	 * This ID is generated once during initialization and remains constant
	 * throughout the plugin's lifecycle.
	 * </p>
	 *
	 * @return the unique identifier string in UUID format
	 */
	public String getId() {
		return uniqueId;
	}

	/**
	 * Prevents cloning of the singleton instance.
	 *
	 * @throws CloneNotSupportedException always
	 */
	@Override
	protected Object clone() throws CloneNotSupportedException {
		throw new CloneNotSupportedException("Singleton instance cannot be cloned");
	}
	
	public static String createReqId() {
		return "req-"+UUID.randomUUID().toString();
	}
}
