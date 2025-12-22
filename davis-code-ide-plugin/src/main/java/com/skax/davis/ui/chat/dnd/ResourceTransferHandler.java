package com.skax.davis.ui.chat.dnd;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.ui.part.ResourceTransfer;

import com.skax.davis.ui.chat.facade.ChatResourceOperations;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Handles drag and drop of direct resource transfers.
 *
 * <p>This handler processes {@link ResourceTransfer} which contains
 * an array of {@link IResource} objects.</p>
 *
 * <p>This transfer type is used when dragging resources directly
 * from Eclipse views, and provides direct access to IResource objects
 * without needing adapter lookups.</p>
 *
 * <p>Excluded resources:</p>
 * <ul>
 *   <li>Projects (IProject) - too large</li>
 * </ul>
 *
 * @since 2.1.0
 */
public class ResourceTransferHandler implements ITransferHandler {

	private static final Logger logger = LoggerFactory.getLogger(ResourceTransferHandler.class);

	private final ChatResourceOperations resourceOperations;

	/**
	 * Creates a new ResourceTransferHandler.
	 *
	 * @param resourceOperations the resource operations interface for adding resources
	 */
	public ResourceTransferHandler(ChatResourceOperations resourceOperations) {
		this.resourceOperations = resourceOperations;
	}

	@Override
	public DropResult handleTransfer(Object data) {
		if (!(data instanceof IResource[])) {
			logger.warn("Invalid data type for ResourceTransfer: {}",
				data != null ? data.getClass().getName() : "null");
			return DropResult.empty();
		}

		IResource[] resources = (IResource[]) data;
		logger.debug("Processing ResourceTransfer with {} resources", resources.length);

		DropResult result = DropResult.empty();

		for (IResource resource : resources) {
			if (resource != null && isResourceSupported(resource)) {
				boolean added = resourceOperations.addResourceToChat(resource);
				result = result.combine(added ? DropResult.added() : DropResult.skipped());
			} else {
				result = result.combine(DropResult.skipped());
				if (resource instanceof IProject) {
					logger.debug("Skipped project: {}", ((IProject) resource).getName());
				}
			}
		}

		if (result.hasProcessed()) {
			logger.debug("ResourceTransfer processed - Added: {}, Skipped: {}",
				result.addedCount(), result.skippedCount());
		}

		return result;
	}

	@Override
	public Transfer getTransferType() {
		return ResourceTransfer.getInstance();
	}

	/**
	 * Check if resource is supported for drag and drop.
	 *
	 * <p>Resources are supported if they are:</p>
	 * <ul>
	 *   <li>Not null</li>
	 *   <li>Not a project (projects are too large)</li>
	 * </ul>
	 *
	 * @param resource the resource to check
	 * @return true if supported
	 */
	private boolean isResourceSupported(IResource resource) {
		if (resource == null) {
			return false;
		}

		// Exclude projects
		if (resource instanceof IProject) {
			return false;
		}

		return true;
	}
}
