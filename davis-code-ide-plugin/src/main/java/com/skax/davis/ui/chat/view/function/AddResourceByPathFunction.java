package com.skax.davis.ui.chat.view.function;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.model.ChatTargetResourceItem;
import com.skax.davis.ui.chat.service.ChatTargetResourceRepository;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction to add a resource to the chat context by its path.
 * This function accepts a workspace-relative path and adds the corresponding resource.
 */
public class AddResourceByPathFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(AddResourceByPathFunction.class);
	private final ChatContentView view;

	public AddResourceByPathFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String resourcePath = (String) arguments[0];

			Display.getDefault().asyncExec(() -> {
				try {
					// Find the resource by path
					IWorkspaceRoot root = org.eclipse.core.resources.ResourcesPlugin.getWorkspace().getRoot();
					IResource resource = root.findMember(resourcePath);

					if (resource != null) {
						// Skip projects
						if (resource instanceof org.eclipse.core.resources.IProject) {
							logger.debug("Cannot add project to resource list: " + resourcePath);
							return;
						}

						if (resource instanceof IFile) {
							IFile file = (IFile) resource;

							// Create ChatTargetResourceItem for file
							ChatTargetResourceItem resourceItem = new ChatTargetResourceItem(
								file.getName(),
								file.getProjectRelativePath().toString(),
								file.getLocation().toString(),
								file.getProject(),
								ChatTargetResourceItem.ResourceType.FILE,
								null, // No selection start
								null  // No selection end
							);

							// Add to repository
							view.getResourceRepository().addResource(resourceItem);
							logger.debug("Added file resource from path: " + resourcePath);

						} else if (resource instanceof org.eclipse.core.resources.IFolder) {
							org.eclipse.core.resources.IFolder folder = (org.eclipse.core.resources.IFolder) resource;

							// Create ChatTargetResourceItem for folder
							ChatTargetResourceItem resourceItem = new ChatTargetResourceItem(
								folder.getName(),
								folder.getProjectRelativePath().toString(),
								folder.getLocation().toString(),
								folder.getProject(),
								ChatTargetResourceItem.ResourceType.DIRECTORY,
								null, // No selection start
								null  // No selection end
							);

							// Add to repository
							view.getResourceRepository().addResource(resourceItem);
							logger.debug("Added folder resource from path: " + resourcePath);
						} else {
							logger.warn("Resource type not supported: " + resourcePath);
						}
					} else {
						logger.warn("Resource not found: " + resourcePath);
					}
				} catch (Exception e) {
					logger.error("Error adding resource by path: " + resourcePath, e);
				}
			});
		}
		return null;
	}
}
