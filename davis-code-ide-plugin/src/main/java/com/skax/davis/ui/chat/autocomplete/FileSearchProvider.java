package com.skax.davis.ui.chat.autocomplete;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.runtime.CoreException;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.ProjectUtil;

/**
 * Searches files in the active Eclipse project for @ mention autocomplete.
 * Uses IProject.accept() to traverse the project tree.
 */
public class FileSearchProvider {

	private static final Logger logger = LoggerFactory.getLogger(FileSearchProvider.class);
	private static final int MAX_RESULTS = 30;

	// Directories to skip during traversal
	private static final String[] SKIP_DIRS = {
		".git", ".svn", ".hg", "node_modules", ".settings", ".metadata",
		"bin", "target", "build", ".gradle", ".idea", ".vscode"
	};

	/**
	 * Search files in the active project matching the given query.
	 * Returns up to MAX_RESULTS items with fuzzy name matching.
	 */
	public List<AutocompleteItem> search(String query) {
		List<AutocompleteItem> results = new ArrayList<>();

		IProject project = null;
		try {
			project = ProjectUtil.getCurrentProject();
		} catch (Exception e) {
			logger.debug("Error getting current project: {}", e.getMessage());
		}
		if (project == null || !project.isOpen()) {
			logger.debug("No active project found for file search, searching all open projects");
			// Fallback: search all open projects
			try {
				org.eclipse.core.resources.IProject[] allProjects =
					org.eclipse.core.resources.ResourcesPlugin.getWorkspace().getRoot().getProjects();
				for (org.eclipse.core.resources.IProject p : allProjects) {
					if (p.isOpen()) {
						project = p;
						break;
					}
				}
			} catch (Exception e) {
				logger.debug("Error getting workspace projects: {}", e.getMessage());
			}
			if (project == null) {
				logger.debug("No open projects found at all");
				return results;
			}
		}
		logger.debug("Searching files in project: {}", project.getName());

		String lowerQuery = query.toLowerCase();

		try {
			project.accept(new IResourceVisitor() {
				@Override
				public boolean visit(IResource resource) throws CoreException {
					if (results.size() >= MAX_RESULTS) return false;

					// Skip hidden and build directories
					if (resource instanceof IContainer && shouldSkipDir(resource.getName())) {
						return false;
					}

					// Skip the project root itself
					if (resource instanceof IProject) return true;

					String name = resource.getName();

					// Match if query is empty (show all) or name contains query
					if (lowerQuery.isEmpty() || name.toLowerCase().contains(lowerQuery)) {
						AutocompleteItem.ItemType type = (resource instanceof IFile)
							? AutocompleteItem.ItemType.FILE
							: AutocompleteItem.ItemType.DIRECTORY;

						String relativePath = resource.getProjectRelativePath().toString();
						String absolutePath = resource.getLocation() != null
							? resource.getLocation().toOSString()
							: relativePath;

						results.add(new AutocompleteItem(
							name,
							relativePath,
							"@" + name,
							absolutePath,
							type
						));
					}

					return true; // Continue visiting children
				}
			});
		} catch (CoreException e) {
			logger.error("Error searching files in project", e);
		}

		// Sort: exact prefix match first, then contains match
		results.sort((a, b) -> {
			boolean aPrefix = a.getDisplayName().toLowerCase().startsWith(lowerQuery);
			boolean bPrefix = b.getDisplayName().toLowerCase().startsWith(lowerQuery);
			if (aPrefix != bPrefix) return aPrefix ? -1 : 1;

			// Files before directories
			if (a.getType() != b.getType()) {
				return a.getType() == AutocompleteItem.ItemType.FILE ? -1 : 1;
			}

			return a.getDisplayName().compareToIgnoreCase(b.getDisplayName());
		});

		return results;
	}

	private boolean shouldSkipDir(String name) {
		if (name.startsWith(".")) return true;
		for (String skip : SKIP_DIRS) {
			if (skip.equals(name)) return true;
		}
		return false;
	}
}
