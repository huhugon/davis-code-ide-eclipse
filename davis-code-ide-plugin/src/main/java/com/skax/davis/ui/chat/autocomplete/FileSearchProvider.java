package com.skax.davis.ui.chat.autocomplete;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.core.resources.IContainer;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IResourceVisitor;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.Path;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.ProjectUtil;

/**
 * Searches files in the active Eclipse project for @ mention autocomplete.
 * Supports path traversal: @src/main/ will list contents of src/main/.
 */
public class FileSearchProvider {

	private static final Logger logger = LoggerFactory.getLogger(FileSearchProvider.class);
	private static final int MAX_RESULTS = 20;

	private static final String[] SKIP_DIRS = {
		".git", ".svn", ".hg", "node_modules", ".settings", ".metadata",
		"bin", "target", "build", ".gradle", ".idea", ".vscode"
	};

	/**
	 * Search files matching query. Supports path traversal:
	 * - "" → root files/folders
	 * - "src/" → contents of src/
	 * - "src/main/j" → items in src/main/ matching "j"
	 * - "Chat" → all files containing "Chat" (flat search)
	 */
	public List<AutocompleteItem> search(String query) {
		List<AutocompleteItem> results = new ArrayList<>();

		IProject project = getProject();
		if (project == null) return results;

		logger.debug("File search: query='{}', project='{}'", query, project.getName());

		// Determine if this is a path-based search
		if (query.contains("/")) {
			// Path traversal mode: @src/main/...
			int lastSlash = query.lastIndexOf('/');
			String dirPath = query.substring(0, lastSlash);
			String nameFilter = query.substring(lastSlash + 1).toLowerCase();

			searchInDirectory(project, dirPath, nameFilter, results);
		} else {
			// Flat search mode: search by name across project
			if (query.isEmpty()) {
				// Show root-level items
				searchInDirectory(project, "", "", results);
			} else {
				searchByName(project, query.toLowerCase(), results);
			}
		}

		return results;
	}

	/**
	 * List contents of a specific directory, filtered by name.
	 */
	private void searchInDirectory(IProject project, String dirPath, String nameFilter, List<AutocompleteItem> results) {
		try {
			IContainer container;
			if (dirPath.isEmpty()) {
				container = project;
			} else {
				IFolder folder = project.getFolder(new Path(dirPath));
				if (!folder.exists()) {
					logger.debug("Directory not found: {}", dirPath);
					return;
				}
				container = folder;
			}

			IResource[] members = container.members();
			for (IResource member : members) {
				if (results.size() >= MAX_RESULTS) break;
				if (shouldSkipDir(member.getName())) continue;

				String name = member.getName();
				if (!nameFilter.isEmpty() && !name.toLowerCase().contains(nameFilter)) continue;

				boolean isDir = member instanceof IContainer;
				String relativePath = member.getProjectRelativePath().toString();
				String absolutePath = member.getLocation() != null ? member.getLocation().toOSString() : relativePath;

				// For directories, insertText ends with / to allow further traversal
				String insertText = isDir ? ("@" + relativePath + "/") : ("@" + relativePath);

				results.add(new AutocompleteItem(
					name,
					relativePath,
					insertText,
					absolutePath,
					isDir ? AutocompleteItem.ItemType.DIRECTORY : AutocompleteItem.ItemType.FILE
				));
			}

			// Sort: directories first, then files, alphabetical
			results.sort((a, b) -> {
				if (a.getType() != b.getType()) {
					return a.getType() == AutocompleteItem.ItemType.DIRECTORY ? -1 : 1;
				}
				return a.getDisplayName().compareToIgnoreCase(b.getDisplayName());
			});

		} catch (CoreException e) {
			logger.error("Error listing directory contents", e);
		}
	}

	/**
	 * Search by filename across the entire project tree (fuzzy match).
	 */
	private void searchByName(IProject project, String lowerQuery, List<AutocompleteItem> results) {
		try {
			project.accept(new IResourceVisitor() {
				@Override
				public boolean visit(IResource resource) throws CoreException {
					if (results.size() >= MAX_RESULTS) return false;
					if (resource instanceof IContainer && shouldSkipDir(resource.getName())) return false;
					if (resource instanceof IProject) return true;

					String name = resource.getName();
					if (name.toLowerCase().contains(lowerQuery)) {
						boolean isDir = resource instanceof IContainer;
						String relativePath = resource.getProjectRelativePath().toString();
						String absolutePath = resource.getLocation() != null
							? resource.getLocation().toOSString() : relativePath;
						String insertText = isDir ? ("@" + relativePath + "/") : ("@" + relativePath);

						results.add(new AutocompleteItem(
							name, relativePath, insertText, absolutePath,
							isDir ? AutocompleteItem.ItemType.DIRECTORY : AutocompleteItem.ItemType.FILE
						));
					}
					return true;
				}
			});
		} catch (CoreException e) {
			logger.error("Error searching files by name", e);
		}

		// Sort: prefix match first, then files before dirs
		results.sort((a, b) -> {
			boolean aPrefix = a.getDisplayName().toLowerCase().startsWith(lowerQuery);
			boolean bPrefix = b.getDisplayName().toLowerCase().startsWith(lowerQuery);
			if (aPrefix != bPrefix) return aPrefix ? -1 : 1;
			if (a.getType() != b.getType()) {
				return a.getType() == AutocompleteItem.ItemType.FILE ? -1 : 1;
			}
			return a.getDisplayName().compareToIgnoreCase(b.getDisplayName());
		});
	}

	private IProject getProject() {
		IProject project = null;
		try {
			project = ProjectUtil.getCurrentProject();
		} catch (Exception e) {
			logger.debug("Error getting current project: {}", e.getMessage());
		}
		if (project == null || !project.isOpen()) {
			try {
				IProject[] allProjects = ResourcesPlugin.getWorkspace().getRoot().getProjects();
				for (IProject p : allProjects) {
					if (p.isOpen()) { project = p; break; }
				}
			} catch (Exception e) {
				logger.debug("Error getting workspace projects: {}", e.getMessage());
			}
		}
		return (project != null && project.isOpen()) ? project : null;
	}

	private boolean shouldSkipDir(String name) {
		if (name.startsWith(".")) return true;
		for (String skip : SKIP_DIRS) {
			if (skip.equals(name)) return true;
		}
		return false;
	}
}
