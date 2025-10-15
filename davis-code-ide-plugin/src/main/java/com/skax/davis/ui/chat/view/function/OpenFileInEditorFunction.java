package com.skax.davis.ui.chat.view.function;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to open a file in the Eclipse editor.
 * This function accepts a workspace-relative path and opens the corresponding file.
 */
public class OpenFileInEditorFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(OpenFileInEditorFunction.class);

	public OpenFileInEditorFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String resourcePath = (String) arguments[0];

			Display.getDefault().asyncExec(() -> {
				try {
					// Find the resource by path
					IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
					IResource resource = root.findMember(resourcePath);

					if (resource != null) {
						// Skip projects
						if (resource instanceof org.eclipse.core.resources.IProject) {
							logger.debug("Cannot open project in editor: " + resourcePath);
							return;
						}

						if (resource instanceof IFile) {
							IFile file = (IFile) resource;

							// Open file in editor
							IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
							IDE.openEditor(page, file);

							logger.debug("Opened file in editor: " + resourcePath);
						} else if (resource instanceof org.eclipse.core.resources.IFolder) {
							logger.debug("Cannot open folder in editor, skipping: " + resourcePath);
						} else {
							logger.warn("Resource type not supported for editing: " + resourcePath);
						}
					} else {
						logger.warn("Resource not found: " + resourcePath);
					}
				} catch (Exception e) {
					logger.error("Error opening file in editor: " + resourcePath, e);
				}
			});
		}
		return null;
	}
}
