package com.skax.davis.ui.chat.service;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

import com.skax.davis.ui.chat.model.ChatTargetResourceItem;

/**
 * Singleton repository for managing chat target resources
 */
public class ChatTargetResourceRepository {

    private static final Logger logger = LoggerFactory.getLogger(ChatTargetResourceRepository.class);
    private static ChatTargetResourceRepository instance;

    private final List<ChatTargetResourceItem> resources;
    private final List<ChatTargetResourceRepositoryListener> listeners;

    private ChatTargetResourceRepository() {
        this.resources = new CopyOnWriteArrayList<>();
        this.listeners = new CopyOnWriteArrayList<>();
    }

    public static synchronized ChatTargetResourceRepository getInstance() {
        if (instance == null) {
            instance = new ChatTargetResourceRepository();
        }
        return instance;
    }

    /**
     * Add a resource to the repository
     */
    public void addResource(ChatTargetResourceItem resource) {
        if (resource == null) {
            logger.warn("Attempted to add null resource");
            return;
        }

        // Check if a resource with the same absolute path already exists
        ChatTargetResourceItem existingResource = resources.stream()
                .filter(r -> resource.getAbsolutePath() != null && resource.getAbsolutePath().equals(r.getAbsolutePath()))
                .findFirst()
                .orElse(null);

        if (existingResource != null) {
            // Update existing resource with new selection information
            existingResource.setSelectionStart(resource.getSelectionStart());
            existingResource.setSelectionEnd(resource.getSelectionEnd());

            String selectionInfo = (resource.getSelectionStart() != null && resource.getSelectionEnd() != null)
                ? String.format(" (selection updated: %d-%d)", resource.getSelectionStart(), resource.getSelectionEnd())
                : " (selection cleared)";
            logger.debug("Updated resource: {}{}", existingResource.getDisplayName(), selectionInfo);
            notifyResourceAdded(existingResource); // 업데이트도 추가 이벤트로 처리
        } else {
            // Add new resource
            resources.add(resource);
            String selectionInfo = (resource.getSelectionStart() != null && resource.getSelectionEnd() != null)
                ? String.format(" (selection: %d-%d)", resource.getSelectionStart(), resource.getSelectionEnd())
                : "";
            logger.debug("Added new resource: {}{}", resource.getDisplayName(), selectionInfo);
            notifyResourceAdded(resource);
        }
    }

    /**
     * Remove a resource from the repository
     */
    public boolean removeResource(ChatTargetResourceItem resource) {
        if (resource == null) {
            return false;
        }

        boolean removed = resources.remove(resource);
        if (removed) {
            logger.debug("Removed resource: {}", resource.getDisplayName());
            notifyResourceRemoved(resource);
        }
        return removed;
    }

    /**
     * Remove resource by absolute path
     */
    public boolean removeResourceByPath(String absolutePath) {
        if (absolutePath == null) {
            return false;
        }

        ChatTargetResourceItem toRemove = resources.stream()
                .filter(r -> absolutePath.equals(r.getAbsolutePath()))
                .findFirst()
                .orElse(null);

        if (toRemove != null) {
            return removeResource(toRemove);
        }
        return false;
    }

    /**
     * Get all resources
     */
    public List<ChatTargetResourceItem> getAllResources() {
        return new ArrayList<>(resources);
    }

    /**
     * Check if resource exists
     */
    public boolean containsResource(String absolutePath) {
        if (absolutePath == null) {
            return false;
        }
        return resources.stream().anyMatch(r -> absolutePath.equals(r.getAbsolutePath()));
    }

    /**
     * Clear all resources
     */
    public void clearAllResources() {
        int count = resources.size();
        resources.clear();
        logger.debug("Cleared {} resources", count);
        notifyResourcesCleared();
    }

    /**
     * Get resource count
     */
    public int getResourceCount() {
        return resources.size();
    }

    /**
     * Add listener for repository changes
     */
    public void addListener(ChatTargetResourceRepositoryListener listener) {
        if (listener != null && !listeners.contains(listener)) {
            listeners.add(listener);
        }
    }

    /**
     * Remove listener
     */
    public void removeListener(ChatTargetResourceRepositoryListener listener) {
        listeners.remove(listener);
    }

    private void notifyResourceAdded(ChatTargetResourceItem resource) {
        for (ChatTargetResourceRepositoryListener listener : listeners) {
            try {
                listener.onResourceAdded(resource);
            } catch (Exception e) {
                logger.error("Error notifying listener of resource addition", e);
            }
        }
    }

    private void notifyResourceRemoved(ChatTargetResourceItem resource) {
        for (ChatTargetResourceRepositoryListener listener : listeners) {
            try {
                listener.onResourceRemoved(resource);
            } catch (Exception e) {
                logger.error("Error notifying listener of resource removal", e);
            }
        }
    }

    private void notifyResourcesCleared() {
        for (ChatTargetResourceRepositoryListener listener : listeners) {
            try {
                listener.onResourcesCleared();
            } catch (Exception e) {
                logger.error("Error notifying listener of resources cleared", e);
            }
        }
    }

    /**
     * Listener interface for repository changes
     */
    public interface ChatTargetResourceRepositoryListener {
        default void onResourceAdded(ChatTargetResourceItem resource) {}
        default void onResourceRemoved(ChatTargetResourceItem resource) {}
        default void onResourcesCleared() {}
    }
}