package com.skax.davis.util;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.util.Optional;

import org.eclipse.compare.CompareUI;
import org.eclipse.compare.ITypedElement;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IProject;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.IWorkspaceRoot;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IEditorReference;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.part.FileEditorInput;
import org.eclipse.ui.texteditor.ITextEditor;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.function.FileInfo;
import com.skax.davis.ui.diff.editor.CodeCompareEditorInput;
import com.skax.davis.ui.diff.model.CompareEditorTask;
import com.skax.davis.ui.diff.model.CompareItem;
import com.skax.davis.ui.diff.model.EditableCompareItem;
import com.skax.davis.ui.diff.model.FileBasedEditableCompareItem;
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
	
	
	
	// Diff mode options
	private static final int DIFF_MODE_CREATE_FILE_FIRST = 1;  // 옵션 1: 파일 먼저 생성
	private static final int DIFF_MODE_CREATE_ON_SAVE = 2;     // 옵션 2: 저장 시 생성
	private static final int DIFF_MODE = DIFF_MODE_CREATE_ON_SAVE;  // 현재 모드 설정
	

	// Queue for managing compare editor operations to prevent handler conflicts
	private static final java.util.Queue<CompareEditorTask> compareEditorQueue = new java.util.concurrent.ConcurrentLinkedQueue<>();
	private static volatile boolean isProcessingCompareQueue = false;
	private static final int COMPARE_EDITOR_DELAY_MS = 100; // 0.1 seconds between operations

	public static void codeDiffExecute(String editType, boolean needActiveEdit, String codeBlock, FileInfo fileInfo, boolean createNewFileIfNotExists, String resourcePath) {
		if (fileInfo == null) {
			
			if(createNewFileIfNotExists && resourcePath != null && resourcePath.trim().length() > 0) {
				if (DIFF_MODE == DIFF_MODE_CREATE_FILE_FIRST) {
					// 옵션 1: Create actual file before diff
					IFile newFile = DiffUtil.createFileForDiff(resourcePath);
					if (newFile == null) {
						// Show error if file cannot be created at the specified path
						MessageDialog.openError(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							"파일 생성 실패",
							"지정된 경로에 파일을 생성할 수 없습니다: " + resourcePath + "\n" +
							"경로가 올바른지 확인해주세요."
						);
						return;
					}
					// Create FileInfo for the new file
					fileInfo = new FileInfo(newFile, "", null);
				} else if(DIFF_MODE == DIFF_MODE_CREATE_ON_SAVE) {
					// 옵션 2: Create virtual file reference (file will be created on save)
					IFile virtualFile = DiffUtil.getVirtualFileReference(resourcePath);
					if (virtualFile == null) {
						MessageDialog.openError(
							PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
							"경로 오류",
							"유효하지 않은 파일 경로입니다: " + resourcePath
						);
						return;
					}
					// Create FileInfo with virtual file (not yet created)
					fileInfo = new FileInfo(virtualFile, "", null);
				}
				
			} else {
				
				if(needActiveEdit) {
					MessageDialog.openInformation(
						PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
						"파일 선택 필요",
						"비교할 파일을 에디터에 오픈하여 주세요."
					);
				} else {
					// Show message dialog when no file available
					MessageDialog.openInformation(
						PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
						"파일 선택 필요",
						//"비교할 파일을 에디터에 열거나 탐색기에서 파일을 선택해 주세요."
						"비교할 파일이 존재하지 않습니다."
					);
				}
				
				return;
			}
		}

		String fileName = fileInfo.file != null ? fileInfo.file.getName() : "new_file.txt";
		String displayPath = fileInfo.file != null ? DiffUtil.getDisplayPath(fileInfo.file) : resourcePath;

		// Create compare items - make current file editable
		// displayPath already includes [새파일] tag if file doesn't exist (from getDisplayPath)
		// Only add "Current: " prefix for existing files
		boolean isNewFile = (fileInfo.file == null || !fileInfo.file.exists());
		String fileLabel = isNewFile ? displayPath : "Current: " + displayPath;

		ITypedElement currentFile;
		if (fileInfo.editor != null) {
			// If we have an active editor, use EditableCompareItem
			currentFile = new EditableCompareItem(fileLabel, fileInfo.content, fileInfo.editor);
		} else {
			// If no editor (selected from explorer), create a pseudo-editable item
			currentFile = new FileBasedEditableCompareItem(fileLabel, fileInfo.content, fileInfo.file);
		}

		// Use the file's charset if available, otherwise fallback to project charset
		String charset = EclipseFileUtil.getCharsetForFile(fileInfo.file);

		if("dialog".equals(editType)) {
			openSingleCompareDialog(currentFile, codeBlock, charset, displayPath);
		//} else if("multi-dialog".equals(editType)) {
			// Use custom multi-file diff dialog
			//openCustomMultiDiffDialog(fileInfo, codeBlock, charset, displayPath);
		} else if("editor".equals(editType)) {
			// Keep editor mode using Eclipse Compare (for now)
			CompareItem newCode = new CompareItem("AI Code", codeBlock, false, charset);
			CodeCompareEditorInput compareInput = new CodeCompareEditorInput("AI 코드 비교 - " + displayPath, currentFile, newCode);
			// Add to queue for sequential processing
			CompareEditorTask task = new CompareEditorTask(compareInput, displayPath, editType);
			compareEditorQueue.offer(task);
			logger.info("Added compare editor task to queue for file: " + displayPath + " (Queue size: " + compareEditorQueue.size() + ")");

			// Process the queue
			processCompareEditorQueue();
		}
	}

	/**
	 * Open multi-file compare editor using Eclipse standard framework
	 */
	private static void openCustomMultiDiffDialog(FileInfo fileInfo, String codeBlock, String charset, String displayPath) {
		try {
			logger.info("[COMPARE] Starting multi-file compare for: " + displayPath);

			// Create DiffItem for actual file
			com.skax.davis.ui.diff.model.DiffItem diffItem1 = new com.skax.davis.ui.diff.model.DiffItem(
				displayPath,
				fileInfo.file,
				fileInfo.content != null ? fileInfo.content : "",
				codeBlock,
				charset
			);
			logger.debug("[COMPARE] Created DiffItem 1: " + displayPath);

			// TODO: TEMPORARY TEST - Create additional test items
			com.skax.davis.ui.diff.model.DiffItem diffItem2 = new com.skax.davis.ui.diff.model.DiffItem(
				"test/file2.txt",
				null, // No actual file
				"Original content of file 2\nLine 2\nLine 3",
				"Modified content of file 2\nNew Line 2\nNew Line 3",
				charset
			);
			logger.debug("[COMPARE] Created test DiffItem 2: test/file2.txt");

			com.skax.davis.ui.diff.model.DiffItem diffItem3 = new com.skax.davis.ui.diff.model.DiffItem(
				"test/file3.txt",
				null, // No actual file
				"Original file 3",
				"Modified file 3 with changes",
				charset
			);
			logger.debug("[COMPARE] Created test DiffItem 3: test/file3.txt");

			// Create list with multiple items for testing
			java.util.List<com.skax.davis.ui.diff.model.DiffItem> diffItems = new java.util.ArrayList<>();
			diffItems.add(diffItem1);
			diffItems.add(diffItem2);
			diffItems.add(diffItem3);

			logger.info("[COMPARE] Total diff items: " + diffItems.size());

			// Create compare configuration
			org.eclipse.compare.CompareConfiguration config = new org.eclipse.compare.CompareConfiguration();
			config.setLeftEditable(true);
			config.setRightEditable(false);
			config.setLeftLabel("Current");
			config.setRightLabel("AI Generated");
			logger.debug("[COMPARE] CompareConfiguration created");

			// Create and open compare dialog
			com.skax.davis.ui.diff.editor.MultiFileCompareEditorInput input =
				new com.skax.davis.ui.diff.editor.MultiFileCompareEditorInput(config, diffItems);
			logger.info("[COMPARE] MultiFileCompareEditorInput created, opening compare dialog...");

			// Always use dialog (works for both single and multi-file)
			org.eclipse.compare.CompareUI.openCompareDialog(input);
			logger.info("[COMPARE] Compare dialog opened successfully for " + diffItems.size() + " file(s)");
		} catch (Exception e) {
			logger.error("[COMPARE] Failed to open compare editor", e);
			MessageDialog.openError(
					PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
					"Diff Dialog Error",
					e.getMessage()
			);
			return;
		}
	}

	/**
	 * Fallback to Eclipse Compare dialog
	 */
	private static void openSingleCompareDialog(ITypedElement currentFile, String codeBlock, String charset, String displayPath) {
		try {
			CompareItem newCode = new CompareItem("AI Code", codeBlock, false, charset);
			CodeCompareEditorInput compareInput = new CodeCompareEditorInput("AI 코드 비교 - " + displayPath, currentFile, newCode);

			CompareUI.openCompareDialog(compareInput);
			logger.info("Fallback: Eclipse compare dialog opened for file: " + displayPath);
		} catch (Exception e) {
			logger.error("Failed to open fallback compare dialog", e);
		}
	}

	// Process the compare editor queue sequentially with delays
	private static void processCompareEditorQueue() {
		// If already processing, return
		if (isProcessingCompareQueue) {
			logger.debug("Compare editor queue is already being processed");
			return;
		}

		// Check if queue has items
		if (compareEditorQueue.isEmpty()) {
			logger.debug("Compare editor queue is empty");
			return;
		}

		isProcessingCompareQueue = true;

		Display.getDefault().asyncExec(() -> {
			CompareEditorTask task = compareEditorQueue.poll();
			if (task == null) {
				isProcessingCompareQueue = false;
				return;
			}

			logger.info("Processing compare editor task for file: " + task.fileName);

			try {
				IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();

				// Don't close existing editors - just open sequentially with delay
				// This allows multiple compare editors to coexist

				Display.getDefault().timerExec(100, () -> {
					try {
						// Use MATCH_NONE to force creation of new editor instance
						// This prevents reusing existing compare editors
						page.openEditor(task.compareInput, "org.eclipse.compare.CompareEditor",
								true, IWorkbenchPage.MATCH_NONE);
						logger.info("Successfully opened NEW compare editor for: " + task.fileName);
					} catch (Exception ex) {
						logger.error("Failed to open compare editor for: " + task.fileName, ex);
						// Fallback to dialog
						Display.getDefault().asyncExec(() -> {
							CompareUI.openCompareDialog(task.compareInput);
							logger.info("Opened compare dialog as fallback for: " + task.fileName);
						});
					} finally {
						// Schedule next item processing after delay
						Display.getDefault().timerExec(COMPARE_EDITOR_DELAY_MS, () -> {
							isProcessingCompareQueue = false;
							// Process next item in queue
							if (!compareEditorQueue.isEmpty()) {
								logger.debug("Processing next item in queue (remaining: " + compareEditorQueue.size() + ")");
								processCompareEditorQueue();
							}
						});
					}
				});

			} catch (Exception e) {
				logger.error("Error processing compare editor task for: " + task.fileName, e);
				// Try dialog as fallback
				CompareUI.openCompareDialog(task.compareInput);

				// Continue processing queue after delay
				Display.getDefault().timerExec(COMPARE_EDITOR_DELAY_MS, () -> {
					isProcessingCompareQueue = false;
					processCompareEditorQueue();
				});
			}
		});
	}
	
	
}
