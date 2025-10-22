package com.skax.davis.ui.chat.facade;

import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;

/**
 * Interface for chat resource operations.
 *
 * <p>This interface defines operations for managing chat target resources
 * (files, folders, etc.) in the chat context.</p>
 *
 * @since 2.0.0
 */
public interface ChatResourceOperations {

	/**
	 * Gets the resource repository.
	 *
	 * @return the chat target resource repository
	 */
	ChatTargetResourceRepository getResourceRepository();

	/**
	 * Gets the resource list as JSON string.
	 *
	 * @return JSON string representing the resource list
	 */
	String getResourceListAsJson();

	/**
	 * Removes a resource by its path.
	 *
	 * @param resourcePath the path of the resource to remove
	 */
	void removeResourceByPath(String resourcePath);

	/**
	 * Clears all resources.
	 */
	void clearAllResources();
}
