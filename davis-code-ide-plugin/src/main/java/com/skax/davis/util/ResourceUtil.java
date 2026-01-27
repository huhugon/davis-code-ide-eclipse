package com.skax.davis.util;

import org.eclipse.core.resources.IResource;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.ISelectionService;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.part.FileEditorInput;

import com.skax.davis.ui.chat.view.function.FileInfo;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class ResourceUtil {
	
	private static final Logger logger = LoggerFactory.getLogger(ResourceUtil.class);

	/**
	 * Get resource activated in the editor
	 *
	 * @param window Workbench window
	 * @return resource or null if none found
	 */
	public static IResource getResourceFromActiveEditor(IWorkbenchWindow window) {
		try {
			IEditorPart activeEditor = window.getActivePage().getActiveEditor();
			if (activeEditor == null) {
				return null;
			}

			IEditorInput editorInput = activeEditor.getEditorInput();
			if (editorInput instanceof FileEditorInput) {
				FileEditorInput fileInput = (FileEditorInput) editorInput;
				IResource resource = fileInput.getFile();
				return resource;
			}

			return null;

		} catch (Exception e) {
			logger.debug("Error getting resource from active editor", e);
			return null;
		}
	}
	
	/**
     * Get resource selected in explorer
     *
     * @param window Workbench window
     * @return resource or null if none found
     */
    public static IResource getResourceFromExplorerSelection(IWorkbenchWindow window) {
        try {
            ISelectionService selectionService = window.getSelectionService();
            if (selectionService == null) {
                return null;
            }

            ISelection selection = selectionService.getSelection();
            if (selection instanceof IStructuredSelection) {
                IStructuredSelection structuredSelection = (IStructuredSelection) selection;
                Object firstElement = structuredSelection.getFirstElement();

                if (firstElement instanceof IResource) {
                    IResource resource = (IResource) firstElement;
                    return resource;
                }
            }

            return null;

        } catch (Exception e) {
            logger.debug("Error getting resource from explorer selection", e);
            return null;
        }
    }
    
    public static boolean checkIsResourcePathExists(String resourcePath) {
    	if (resourcePath != null && !resourcePath.trim().isEmpty()) {
			FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(resourcePath);
			// Validate that the path is within workspace and project exists
			if (fileInfo == null || fileInfo.file == null) {
				return false;
			}
		}
    	return true;
    }
	
}
