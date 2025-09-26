package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.handlers.HandlerUtil;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.model.ChatTargetResourceItem.ResourceType;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;

/**
 * Handler for adding resources to chat target repository
 */
public class AddToChatResourceHandler extends AbstractHandler {

    private static final Logger logger = LoggerFactory.getLogger(AddToChatResourceHandler.class);

    @Override
    public Object execute(ExecutionEvent event) throws ExecutionException {
        ISelection selection = HandlerUtil.getCurrentSelection(event);

        if (!(selection instanceof IStructuredSelection)) {
            return null;
        }

        IStructuredSelection structuredSelection = (IStructuredSelection) selection;
        int addedCount = 0;
        int skippedCount = 0;

        // Process all selected elements
        for (Object element : structuredSelection.toArray()) {
            IResource resource = null;
            if (element instanceof IResource) {
                resource = (IResource) element;
            } else if (element instanceof IAdaptable) {
                resource = ((IAdaptable) element).getAdapter(IResource.class);
            }

            if (resource != null) {
                boolean added = addResourceToChat(resource);
                if (added) {
                    addedCount++;
                } else {
                    skippedCount++;
                }
            } else {
                logger.warn("Could not extract resource from selection: {}", element);
                skippedCount++;
            }
        }

        // Log summary
        if (addedCount > 0 || skippedCount > 0) {
        	logger.debug("Resource addition summary - Added: {}, Skipped: {}", addedCount, skippedCount);
        }

        return null;
    }

    private boolean addResourceToChat(IResource resource) {
        try {
            ChatTargetResourceItem item = createResourceItem(resource);
            if (item != null) {
                ChatTargetResourceRepository repository = ChatTargetResourceRepository.getInstance();

                // Check if resource already exists
                if (repository.containsResource(item.getAbsolutePath())) {
                    logger.debug("Resource already exists, skipping: {}", item.getDisplayName());
                    return false;
                }

                repository.addResource(item);
                logger.debug("Added resource to chat: {}", item.getDisplayName());
                return true;
            }
        } catch (Exception e) {
            logger.error("Error adding resource to chat", e);
        }
        return false;
    }

    private ChatTargetResourceItem createResourceItem(IResource resource) {
        if (resource == null) {
            return null;
        }

        // Skip projects
        if (resource instanceof IProject) {
        	logger.debug("Skipping project resource: {}", resource.getName());
            return null;
        }

        String name = resource.getName();
        String relativePath = resource.getProjectRelativePath().toString();
        String absolutePath = resource.getLocation().toString();
        IProject project = resource.getProject();

        ResourceType type;
        if (resource instanceof IFile) {
            type = ResourceType.FILE;
        } else if (resource instanceof IFolder) {
            type = ResourceType.DIRECTORY;
        } else {
            // For unknown resource types
            logger.warn("Unknown resource type, treating as directory: {}", resource.getClass().getName());
            type = ResourceType.DIRECTORY;
        }

        return new ChatTargetResourceItem(name, relativePath, absolutePath, project, type);
    }
}