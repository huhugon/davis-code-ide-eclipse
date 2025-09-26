package com.skax.davis.util;

import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.ISelectionService;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.part.FileEditorInput;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Utility class for project-related operations
 */
public class ProjectUtil {

    private static final Logger logger = LoggerFactory.getLogger(ProjectUtil.class);

    /**
     * Get the current project based on priority:
     * 1. Project containing the resource active in the editor
     * 2. Project containing the resource selected in explorer
     *
     * @return Current project or null if none found
     */
    public static IProject getCurrentProject() {
        try {
            IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
            if (window == null) {
                logger.debug("No active workbench window found");
                return null;
            }

            // Priority 1: Check active editor
            IProject editorProject = getProjectFromActiveEditor(window);
            if (editorProject != null) {
                logger.debug("Found project from active editor: {}", editorProject.getName());
                return editorProject;
            }

            // Priority 2: Check explorer selection
            IProject explorerProject = getProjectFromExplorerSelection(window);
            if (explorerProject != null) {
                logger.debug("Found project from explorer selection: {}", explorerProject.getName());
                return explorerProject;
            }

            logger.debug("No current project found");
            return null;

        } catch (Exception e) {
            logger.error("Error getting current project", e);
            return null;
        }
    }

    /**
     * Get project from the resource active in the editor
     *
     * @param window Workbench window
     * @return Project or null if none found
     */
    private static IProject getProjectFromActiveEditor(IWorkbenchWindow window) {
        try {

        	IResource resource = ResourceUtil.getResourceFromActiveEditor(window);
        	if(resource != null) return resource.getProject();

            return null;

        } catch (Exception e) {
            logger.debug("Error getting project from active editor", e);
            return null;
        }
    }

    /**
     * Get project from the resource selected in explorer
     *
     * @param window Workbench window
     * @return Project or null if none found
     */
    public static IProject getProjectFromExplorerSelection(IWorkbenchWindow window) {
        try {
            
        	IResource resource = ResourceUtil.getResourceFromExplorerSelection(window);
        	if(resource != null) return resource.getProject();

            return null;

        } catch (Exception e) {
            logger.debug("Error getting project from explorer selection", e);
            return null;
        }
    }
}