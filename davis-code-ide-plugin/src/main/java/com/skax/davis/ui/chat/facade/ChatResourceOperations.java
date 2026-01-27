package com.skax.davis.ui.chat.facade;

import org.eclipse.core.resources.IResource;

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

	/**
	 * Adds a resource to the chat context.
	 *
	 * <p>This method is used by drag and drop handlers to add resources
	 * that have been dropped onto the chat input area.</p>
	 *
	 * @param resource the resource to add
	 * @return true if the resource was added, false if it was skipped (e.g., already exists)
	 * @since 2.1.0
	 */
	boolean addResourceToChat(IResource resource);
}
