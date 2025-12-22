package com.skax.davis.ui.chat.dnd;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.jdt.core.IJavaElement;
import org.eclipse.jface.util.LocalSelectionTransfer;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.swt.dnd.Transfer;

import com.skax.davis.ui.chat.facade.ChatResourceOperations;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Handles drag and drop from Eclipse workspace explorers (Package Explorer, Navigator, etc.).
 *
 * <p>This handler processes {@link LocalSelectionTransfer} which contains
 * {@link IStructuredSelection} of workspace elements.</p>
 *
 * <p>Supported elements:</p>
 * <ul>
 *   <li>Files and folders (IFile, IFolder)</li>
 *   <li>Java elements (ICompilationUnit, IType, etc.) - converted to IResource</li>
 *   <li>Any IAdaptable that can adapt to IResource</li>
 * </ul>
 *
 * <p>Excluded elements:</p>
 * <ul>
 *   <li>Projects (IProject) - too large</li>
 * </ul>
 *
 * @since 2.1.0
 */
public class LocalSelectionTransferHandler implements ITransferHandler {

	private static final Logger logger = LoggerFactory.getLogger(LocalSelectionTransferHandler.class);

	private final ChatResourceOperations resourceOperations;

	/**
	 * Creates a new LocalSelectionTransferHandler.
	 *
	 * @param resourceOperations the resource operations interface for adding resources
	 */
	public LocalSelectionTransferHandler(ChatResourceOperations resourceOperations) {
		this.resourceOperations = resourceOperations;
	}

	@Override
	public DropResult handleTransfer(Object data) {
		if (!(data instanceof IStructuredSelection)) {
			logger.warn("Invalid data type for LocalSelectionTransfer: {}",
				data != null ? data.getClass().getName() : "null");
			return DropResult.empty();
		}

		IStructuredSelection selection = (IStructuredSelection) data;
		logger.debug("Processing LocalSelectionTransfer with {} elements", selection.size());

		DropResult result = DropResult.empty();

		for (Object element : selection.toArray()) {
			IResource resource = extractResource(element);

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
			logger.debug("LocalSelectionTransfer processed - Added: {}, Skipped: {}",
				result.addedCount(), result.skippedCount());
		}

		return result;
	}

	@Override
	public Transfer getTransferType() {
		return LocalSelectionTransfer.getTransfer();
	}

	/**
	 * Extract IResource from various Eclipse element types.
	 *
	 * <p>This method handles:</p>
	 * <ul>
	 *   <li>Direct IResource instances</li>
	 *   <li>IAdaptable objects that can adapt to IResource</li>
	 *   <li>IJavaElement objects (converts to corresponding resource)</li>
	 * </ul>
	 *
	 * @param element the element to extract from
	 * @return IResource or null if extraction failed
	 */
	private IResource extractResource(Object element) {
		if (element == null) {
			return null;
		}

		// Direct IResource
		if (element instanceof IResource) {
			return (IResource) element;
		}

		// IAdaptable (most Eclipse objects)
		if (element instanceof IAdaptable) {
			IAdaptable adaptable = (IAdaptable) element;

			// Try to adapt to IResource
			IResource resource = adaptable.getAdapter(IResource.class);
			if (resource != null) {
				return resource;
			}

			// Try to adapt to IJavaElement, then get resource
			IJavaElement javaElement = adaptable.getAdapter(IJavaElement.class);
			if (javaElement != null) {
				try {
					return javaElement.getCorrespondingResource();
				} catch (Exception e) {
					logger.warn("Failed to get resource from IJavaElement: {}",
						javaElement.getElementName(), e);
				}
			}
		}

		logger.debug("Could not extract resource from element: {}",
			element.getClass().getName());
		return null;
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
