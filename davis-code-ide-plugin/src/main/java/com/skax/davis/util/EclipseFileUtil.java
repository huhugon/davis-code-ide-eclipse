package com.skax.davis.util;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.part.FileEditorInput;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Utility class for Eclipse file and folder operations.
 * Provides methods for creating folders, reading files, and path manipulation.
 */
public class EclipseFileUtil {

	private static final Logger logger = LoggerFactory.getLogger(EclipseFileUtil.class);

	/**
	 * Create parent folders recursively if they don't exist.
	 *
	 * @param folder the folder to create (along with all missing parents)
	 * @throws CoreException if folder creation fails
	 */
	public static void createParentFolders(IFolder folder) throws CoreException {
		if (!folder.exists()) {
			IResource parent = folder.getParent();
			if (parent instanceof IFolder) {
				createParentFolders((IFolder) parent);
			}
			folder.create(true, true, null);
			logger.debug("Created folder: {}", folder.getFullPath());
		}
	}

	/**
	 * Read content from an Eclipse IFile.
	 *
	 * @param file the file to read
	 * @return the file content as a string, or empty string if file is null or doesn't exist
	 * @throws Exception if reading fails
	 */
	public static String readFileContent(IFile file) throws Exception {
		if (file == null) {
			logger.warn("readFileContent called with null file");
			return "";
		}

		if (!file.exists()) {
			logger.warn("readFileContent: file does not exist: {}", file.getFullPath());
			return "";
		}

		StringBuilder content = new StringBuilder();
		try (InputStream is = file.getContents();
			 BufferedReader reader = new BufferedReader(new InputStreamReader(is, file.getCharset()))) {
			String line;
			while ((line = reader.readLine()) != null) {
				content.append(line).append("\n");
			}
		}
		return content.toString();
	}

	/**
	 * Get display path for file (project-relative or workspace-relative).
	 *
	 * @param file the file to get display path for
	 * @return formatted display path, or "Unknown" if file is null
	 */
	public static String getDisplayPath(IFile file) {
		if (file == null) {
			return "Unknown";
		}

		try {
			String basePath;

			// Try to get project-relative path first
			IProject project = file.getProject();
			if (project != null && project.exists()) {
				// Get project-relative path
				String projectRelativePath = file.getProjectRelativePath().toString();
				// Include project name for clarity
				basePath = project.getName() + "/" + projectRelativePath;
			} else {
				// Fall back to workspace-relative path
				String workspacePath = file.getFullPath().toString();
				if (workspacePath.startsWith("/")) {
					workspacePath = workspacePath.substring(1);
				}
				basePath = workspacePath;
			}

			return basePath;

		} catch (Exception e) {
			logger.warn("Error getting display path for file: {}", e.getMessage());
			return file.getFullPath().toString();
		}
	}

	/**
	 * Find an IFile from an absolute file system path.
	 *
	 * @param absolutePath the absolute path to search for
	 * @return the IFile if found in workspace, or null if not found
	 */
	public static IFile findFileFromAbsolutePath(String absolutePath) {
		try {
			// Normalize the path (handle different separators)
			String normalizedPath = absolutePath.replace('\\', '/');

			// Get all projects in workspace
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IProject[] projects = root.getProjects();

			for (IProject project : projects) {
				if (!project.isOpen()) {
					continue;
				}

				try {
					// Get project location
					String projectLocation = project.getLocation().toString().replace('\\', '/');

					// Check if the absolute path is within this project
					if (normalizedPath.startsWith(projectLocation)) {
						// Calculate relative path within project
						String relativePath = normalizedPath.substring(projectLocation.length());
						if (relativePath.startsWith("/")) {
							relativePath = relativePath.substring(1);
						}

						// Get the file within project
						IFile file = project.getFile(relativePath);
						if (file.exists()) {
							logger.debug("Found file in project {}: {}", project.getName(), relativePath);
							return file;
						}
					}
				} catch (Exception e) {
					logger.warn("Error checking project {}: {}", project.getName(), e.getMessage());
				}
			}

			logger.warn("No matching file found in workspace for path: {}", absolutePath);
			return null;

		} catch (Exception e) {
			logger.error("Error finding file from absolute path: " + absolutePath, e);
			return null;
		}
	}

	/**
	 * Create a new file for diff comparison.
	 * The file will be created with empty content initially.
	 *
	 * @param resourcePath the path where to create the file (can be absolute or workspace-relative)
	 * @return the created IFile, or null if creation failed
	 */
	public static IFile createFile(String resourcePath) {
		try {
			logger.debug("Attempting to create new file: {}", resourcePath);

			// Normalize the path (handle different separators)
			String normalizedPath = resourcePath.replace('\\', '/');

			// Get workspace root
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IFile file = null;

			// Check if it's an absolute path (Windows or Unix style)
			if (normalizedPath.contains(":") || normalizedPath.startsWith("/")) {
				// It's an absolute path, need to convert to workspace-relative path
				IProject[] projects = root.getProjects();
				for (IProject project : projects) {
					if (!project.isOpen()) continue;

					String projectLocation = project.getLocation().toString().replace('\\', '/');
					logger.debug("Checking project: {} at location: {}", project.getName(), projectLocation);

					// Check if the absolute path is within this project
					if (normalizedPath.startsWith(projectLocation)) {
						// Calculate relative path within project
						String relativePath = normalizedPath.substring(projectLocation.length());
						if (relativePath.startsWith("/")) {
							relativePath = relativePath.substring(1);
						}

						logger.debug("Found matching project: {}, relative path: {}", project.getName(), relativePath);
						file = project.getFile(relativePath);
						break;
					}
				}

				// If no matching project found, try workspace location
				if (file == null) {
					String workspaceLocation = root.getLocation().toString().replace('\\', '/');
					logger.debug("Workspace location: {}", workspaceLocation);

					if (normalizedPath.startsWith(workspaceLocation)) {
						String workspaceRelativePath = normalizedPath.substring(workspaceLocation.length());
						if (workspaceRelativePath.startsWith("/")) {
							workspaceRelativePath = workspaceRelativePath.substring(1);
						}

						// First segment should be project name
						String[] segments = workspaceRelativePath.split("/");
						if (segments.length > 1) {
							IProject project = root.getProject(segments[0]);
							if (project.exists() && project.isOpen()) {
								StringBuilder projectRelativePath = new StringBuilder();
								for (int i = 1; i < segments.length; i++) {
									if (projectRelativePath.length() > 0) {
										projectRelativePath.append("/");
									}
									projectRelativePath.append(segments[i]);
								}
								file = project.getFile(projectRelativePath.toString());
								logger.debug("Created file reference in project: {} with path: {}",
									project.getName(), projectRelativePath.toString());
							}
						}
					}
				}
			} else {
				// It's already a workspace-relative path
				String[] segments = normalizedPath.split("/");
				if (segments.length > 1) {
					IProject project = root.getProject(segments[0]);
					if (project.exists() && project.isOpen()) {
						StringBuilder projectRelativePath = new StringBuilder();
						for (int i = 1; i < segments.length; i++) {
							if (projectRelativePath.length() > 0) {
								projectRelativePath.append("/");
							}
							projectRelativePath.append(segments[i]);
						}
						file = project.getFile(projectRelativePath.toString());
					}
				}
			}

			// Create the file if we found a valid location
			if (file != null) {
				// Create parent folders if they don't exist
				IResource parent = file.getParent();
				if (parent instanceof IFolder) {
					createParentFolders((IFolder) parent);
				}

				// Create the file with empty content
				if (!file.exists()) {
					file.create(new java.io.ByteArrayInputStream("".getBytes()), true, null);
					logger.debug("Created new empty file: {}", file.getFullPath());
				} else {
					logger.debug("File already exists: {}", file.getFullPath());
				}

				return file;
			}

			logger.warn("Could not create file at path: {}", resourcePath);
			return null;

		} catch (Exception e) {
			logger.error("Error creating file: " + resourcePath, e);
			return null;
		}
	}

	/**
	 * Get a virtual file reference without actually creating the file.
	 * Similar to createFile but doesn't create the actual file.
	 *
	 * @param resourcePath the path for the virtual file (can be absolute or workspace-relative)
	 * @return the IFile reference, or null if path is invalid
	 */
	public static IFile getVirtualFile(String resourcePath) {
		try {
			logger.debug("Getting virtual file reference for: {}", resourcePath);

			// Normalize the path (handle different separators)
			String normalizedPath = resourcePath.replace('\\', '/');

			// Get workspace root
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IFile file = null;

			// Check if it's an absolute path (Windows or Unix style)
			if (normalizedPath.contains(":") || normalizedPath.startsWith("/")) {
				IProject[] projects = root.getProjects();
				for (IProject project : projects) {
					if (!project.isOpen()) continue;

					String projectLocation = project.getLocation().toString().replace('\\', '/');
					if (normalizedPath.startsWith(projectLocation)) {
						String relativePath = normalizedPath.substring(projectLocation.length());
						if (relativePath.startsWith("/")) {
							relativePath = relativePath.substring(1);
						}
						file = project.getFile(relativePath);
						break;
					}
				}

				// If no matching project found, try workspace location
				if (file == null) {
					String workspaceLocation = root.getLocation().toString().replace('\\', '/');
					if (normalizedPath.startsWith(workspaceLocation)) {
						String workspaceRelativePath = normalizedPath.substring(workspaceLocation.length());
						if (workspaceRelativePath.startsWith("/")) {
							workspaceRelativePath = workspaceRelativePath.substring(1);
						}

						String[] segments = workspaceRelativePath.split("/");
						if (segments.length > 1) {
							IProject project = root.getProject(segments[0]);
							if (project.exists() && project.isOpen()) {
								StringBuilder projectRelativePath = new StringBuilder();
								for (int i = 1; i < segments.length; i++) {
									if (projectRelativePath.length() > 0) {
										projectRelativePath.append("/");
									}
									projectRelativePath.append(segments[i]);
								}
								file = project.getFile(projectRelativePath.toString());
							}
						}
					}
				}
			} else {
				// Workspace-relative path
				String[] segments = normalizedPath.split("/");
				if (segments.length > 1) {
					IProject project = root.getProject(segments[0]);
					if (project.exists() && project.isOpen()) {
						StringBuilder projectRelativePath = new StringBuilder();
						for (int i = 1; i < segments.length; i++) {
							if (projectRelativePath.length() > 0) {
								projectRelativePath.append("/");
							}
							projectRelativePath.append(segments[i]);
						}
						file = project.getFile(projectRelativePath.toString());
					}
				}
			}

			return file;

		} catch (Exception e) {
			logger.error("Error getting virtual file reference: " + resourcePath, e);
			return null;
		}
	}
	
	/**
	 * Get the best charset for a given file, with proper fallback hierarchy
	 */
	public static String getCharsetForFile(IFile file) {
		if (file != null) {
			try {
				// 1st priority: file's own charset
				return file.getCharset();
			} catch (CoreException e) {
				logger.debug("Could not get file charset, trying project: {}", e.getMessage());

				try {
					// 2nd priority: file's project charset
					return file.getProject().getDefaultCharset();
				} catch (CoreException e2) {
					logger.debug("Could not get project charset, using workspace: {}", e2.getMessage());
				}
			}
		}

		// 3rd priority: current project charset
		return getProjectCharset();
	}
	
	/**
	 * Get the charset of the current project or workspace default
	 */
	public static String getProjectCharset() {
		try {
			// Try to get charset from current active editor's project
			IWorkbenchPage activePage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			if (activePage != null) {
				IEditorPart activeEditor = activePage.getActiveEditor();
				if (activeEditor != null) {
					IEditorInput editorInput = activeEditor.getEditorInput();
					if (editorInput instanceof FileEditorInput) {
						FileEditorInput fileInput = (FileEditorInput) editorInput;
						IFile file = fileInput.getFile();
						IProject project = file.getProject();
						if (project != null && project.exists()) {
							return project.getDefaultCharset();
						}
					}
				}
			}

			// Fallback to workspace default charset
			return ResourcesPlugin.getWorkspace().getRoot().getDefaultCharset();
		} catch (CoreException e) {
			logger.debug("Failed to get project charset, using UTF-8: {}", e.getMessage());
			return StandardCharsets.UTF_8.name();
		}
	}
	
	/**
	 * Get the current file from active editor
	 */
	public static IFile getCurrentFile() {
		try {
			IWorkbenchPage activePage = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			if (activePage != null) {
				IEditorPart activeEditor = activePage.getActiveEditor();
				if (activeEditor != null) {
					IEditorInput editorInput = activeEditor.getEditorInput();
					if (editorInput instanceof FileEditorInput) {
						FileEditorInput fileInput = (FileEditorInput) editorInput;
						return fileInput.getFile();
					}
				}
			}
		} catch (Exception e) {
			logger.debug("Failed to get current file: {}", e.getMessage());
		}
		return null;
	}
}
