package com.skax.davis.util;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Optional;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.texteditor.ITextEditor;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.function.FileInfo;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class DiffUtil {
	
	private static final Logger logger = LoggerFactory.getLogger(DiffUtil.class);
	
	/**
	 * Create a new file for diff comparison
	 * The file will be created with empty content initially, and the diff editor will show the AI-generated code
	 */
	public static IFile createFileForDiff(String resourcePath) {
		try {
			logger.info("Attempting to create new file for diff: {}", resourcePath);

			// Normalize the path (handle different separators)
			String normalizedPath = resourcePath.replace('\\', '/');

			// Get workspace root
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IFile file = null;

			// Check if it's an absolute path (Windows or Unix style)
			if (normalizedPath.contains(":") || normalizedPath.startsWith("/")) {
				// It's an absolute path, need to convert to workspace-relative path

				// Get all projects and try to find which project this path belongs to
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

						// Get the file within project
						file = project.getFile(relativePath);
						break;
					}
				}

				// If no matching project found, try workspace location
				if (file == null) {
					String workspaceLocation = root.getLocation().toString().replace('\\', '/');
					logger.debug("Workspace location: {}", workspaceLocation);

					if (normalizedPath.startsWith(workspaceLocation)) {
						// Remove workspace location from path
						String workspaceRelativePath = normalizedPath.substring(workspaceLocation.length());
						if (workspaceRelativePath.startsWith("/")) {
							workspaceRelativePath = workspaceRelativePath.substring(1);
						}

						// First segment should be project name
						String[] segments = workspaceRelativePath.split("/");
						if (segments.length > 1) {
							IProject project = root.getProject(segments[0]);
							if (project.exists() && project.isOpen()) {
								// Build path within project (skip first segment which is project name)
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
				// Parse as workspace-relative path
				String[] segments = normalizedPath.split("/");
				if (segments.length > 1) {
					IProject project = root.getProject(segments[0]);
					if (project.exists() && project.isOpen()) {
						// Build path within project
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

				// Create the file with empty content (will be compared with AI-generated code)
				if (!file.exists()) {
					// Create empty file - the AI code will be shown in diff as additions
					file.create(new java.io.ByteArrayInputStream("".getBytes()), true, null);
					logger.debug("Created new empty file for diff: {}", file.getFullPath());
				} else {
					logger.debug("File already exists, will use for diff: {}", file.getFullPath());
				}

				return file;
			}

			logger.warn("Could not create file at path: {}", resourcePath);
			return null;

		} catch (Exception e) {
			logger.error("Error creating file for diff: " + resourcePath, e);
			return null;
		}
	}

	
	
	/**
	 * Get virtual file reference without creating actual file (for Option 2)
	 * Similar to createFileForDiff but doesn't create the actual file
	 */
	public static IFile getVirtualFileReference(String resourcePath) {
		try {
			logger.debug("Getting virtual file reference for: {}", resourcePath);

			// Normalize the path (handle different separators)
			String normalizedPath = resourcePath.replace('\\', '/');

			// Get workspace root
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IFile file = null;

			// Check if it's an absolute path (Windows or Unix style)
			if (normalizedPath.contains(":") || normalizedPath.startsWith("/")) {
				// Similar logic to createFileForDiff but without file.create()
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

			// Return file reference without creating it
			return file;

		} catch (Exception e) {
			logger.error("Error getting virtual file reference: " + resourcePath, e);
			return null;
		}
	}
	
	
	/**
	 * Convert Windows absolute path to workspace resource and create FileInfo
	 */
	public static FileInfo getFileInfoFromResourcePath(String resourcePath) {
		try {
			logger.debug("Attempting to find resource from path: {}", resourcePath);

			// Convert Windows path to workspace resource
			IFile file = findFileFromAbsolutePath(resourcePath);

			
			/******************
			
			/////////////////////////////////////////////////////////
			// resourcePath가 상대경로 (project하위의 상대경로의 케이스)
			/////////////////////////////////////////////////////////
			
			if (file == null || !file.exists()) {
				// 절대경로로 찾지 못한 경우, 상대경로로 시도
				IProject currentProject = resourceSelectionManager.getCurrentSelectedProject();

				if (currentProject == null) {
					logger.warn("No current project selected and file not found: {}", resourcePath);
					return null;
				}

				// 현재 project의 상대경로로 인식
				file = currentProject.getFile(resourcePath);
				//if (file == null || !file.exists()) {
				//	logger.warn("File not found in current project {}: {}", currentProject.getName(), resourcePath);
				//	return null;
				//}

				logger.debug("Found file in current project {} using relative path: {}", currentProject.getName(), resourcePath);
			}

			 *******************/
			
			/////////////////////////////////////////////////////////
			// resourcePath가 상대경로 (project를 포함한 상대경로의 케이스)
			/////////////////////////////////////////////////////////
			
			if (file == null || !file.exists()) {
				
				IWorkspaceRoot workspaceRoot = ResourcesPlugin.getWorkspace().getRoot();
				//String workspaceAbsolutePath = workspaceRoot.getLocation().toOSString();
				String workspaceAbsolutePath = workspaceRoot.getLocation().toString();
				
				file = findFileFromAbsolutePath(workspaceAbsolutePath + "/" + resourcePath);
			}
			
			/////////////////////////////////////////////////////////
			// If still not found, create virtual IFile reference for new file
			/////////////////////////////////////////////////////////
			if (file == null || !file.exists()) {
				logger.debug("File does not exist, creating virtual IFile reference: {}", resourcePath);
				file = DiffUtil.getVirtualFileReference(resourcePath);
			}

			/////////////////////////////////////////////////////////
			// case end.
			/////////////////////////////////////////////////////////

			// Read file content
			String content = readFileContentFromFile(file);

			// Check if file is open in a text editor
			ITextEditor textEditor = null;
			try {
				IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
				IEditorReference[] editorRefs = page.getEditorReferences();

				for (IEditorReference editorRef : editorRefs) {
					IEditorPart editorPart = editorRef.getEditor(false);
					if (editorPart != null) {
						IEditorInput editorInput = editorPart.getEditorInput();
						if (editorInput instanceof org.eclipse.ui.part.FileEditorInput) {
							org.eclipse.ui.part.FileEditorInput fileInput = (org.eclipse.ui.part.FileEditorInput) editorInput;
							if (file != null && file.equals(fileInput.getFile())) {
								// Try to get ITextEditor adapter
								textEditor = editorPart.getAdapter(ITextEditor.class);
								break;
							}
						}
					}
				}
			} catch (Exception e) {
				logger.debug("Could not find open text editor for file", e);
			}

			return new FileInfo(file, content, textEditor);

		} catch (Exception e) {
			logger.error("Error getting file info from resource path: " + resourcePath, e);
			return null;
		}
	}

	/**
	 * Find IFile from Windows absolute path
	 */
	private static IFile findFileFromAbsolutePath(String absolutePath) {
		try {
			// Normalize the path (handle different separators)
			String normalizedPath = absolutePath.replace('\\', '/');

			// Get all projects in workspace
			IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
			IProject[] projects = root.getProjects();

			for (org.eclipse.core.resources.IProject project : projects) {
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
	 * Get display path for file (project-relative or workspace-relative)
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

			// Check if file exists and add [새파일] tag if it doesn't
			if (!file.exists()) {
				basePath += " [새파일]";
			}

			return basePath;

		} catch (Exception e) {
			// If all else fails, return absolute path
			try {
				String absolutePath = file.getLocation().toString();
				// Check if file exists at absolute path
				java.io.File physicalFile = new java.io.File(absolutePath);
				if (!physicalFile.exists()) {
					absolutePath += " [새파일]";
				}
				return absolutePath;
			} catch (Exception e2) {
				return file.getName() + " [새파일]";
			}
		}
	}

	

	/**
	 * Read content from IFile
	 */
	private static String readFileContentFromFile(IFile file) throws Exception {
		if (file == null) {
			logger.warn("readFileContentFromFile called with null file");
			return "";
		}

		if (!file.exists()) {
			logger.warn("readFileContentFromFile: file does not exist: " + file.getFullPath());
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
	 * Recursively create parent folders if they don't exist
	 */
	private static void createParentFolders(org.eclipse.core.resources.IFolder folder) throws CoreException {
		if (!folder.exists()) {
			IResource parent = folder.getParent();
			if (parent instanceof org.eclipse.core.resources.IFolder) {
				createParentFolders((org.eclipse.core.resources.IFolder) parent);
			}
			folder.create(true, true, null);
			logger.debug("Created folder: {}", folder.getFullPath());
		}
	}
	
	
	public static FileInfo getFileForDiff() {

		// 1. Try to get active editor first
		Optional<ITextEditor> activeEditor = Optional.ofNullable(PlatformUI.getWorkbench())
			.map(workbench -> workbench.getActiveWorkbenchWindow())
			.map(window -> window.getActivePage())
			.map(page -> page.getActiveEditor())
			.flatMap(editor -> Optional.ofNullable(editor.getAdapter(ITextEditor.class)));

		if (activeEditor.isPresent()) {
			ITextEditor textEditor = activeEditor.get();
			if (textEditor.getEditorInput() instanceof FileEditorInput) {
				FileEditorInput fileInput = (FileEditorInput) textEditor.getEditorInput();
				org.eclipse.jface.text.IDocument document = textEditor.getDocumentProvider().getDocument(textEditor.getEditorInput());
				if (document != null) {
					String content = document.get();
					return new FileInfo(fileInput.getFile(), content, textEditor);
				}
			}
		}
		
		/*
		// 2. Try to use last selected file (stored before browser gained focus)
		if (lastSelectedFile != null) {
			try {
				// Read file content
				try (InputStream inputStream = lastSelectedFile.getContents()) {
					// Use file's charset or project default
					String charset = lastSelectedFile.getCharset();
					String content = new String(inputStream.readAllBytes(), Charset.forName(charset));
					return new FileInfo(lastSelectedFile, content, null);
				}
			} catch (Exception e) {
				logger.error("Failed to read last selected file content: " + lastSelectedFile.getName(), e);
			}
		}
		*/

		return null;
	}
	
	
	
	
	
	
	
	
	
	
	
	
	
}
