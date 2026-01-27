package com.skax.davis.ui.diff.model;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;

import org.eclipse.compare.IEditableContent;
import org.eclipse.compare.IStreamContentAccessor;
import org.eclipse.compare.ITypedElement;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IFolder;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Helper class for Eclipse Compare API that represents an editable compare item
 * backed by a file in the workspace.
 *
 * This class allows content to be compared and edited, with changes automatically
 * saved back to the associated file.
 *
 * @author Davis Code IDE
 */
public class FileBasedEditableCompareItem implements IStreamContentAccessor, ITypedElement, IEditableContent {
	private static final Logger logger = LoggerFactory.getLogger(FileBasedEditableCompareItem.class);

	// Diff mode options (duplicated from ChatView for independence)
	private static final int DIFF_MODE_CREATE_FILE_FIRST = 1;  // 옵션 1: 파일 먼저 생성
	private static final int DIFF_MODE_CREATE_ON_SAVE = 2;     // 옵션 2: 저장 시 생성
	private static final int DIFF_MODE = DIFF_MODE_CREATE_ON_SAVE;  // 현재 모드 설정

	private String content;
	private String name;
	private IFile file;

	/**
	 * Creates a new FileBasedEditableCompareItem with the specified properties.
	 *
	 * @param name the display name of this item
	 * @param content the text content to compare
	 * @param file the file associated with this content
	 */
	public FileBasedEditableCompareItem(String name, String content, IFile file) {
		this.name = name;
		this.content = content;
		this.file = file;
	}

	@Override
	public java.io.InputStream getContents() throws CoreException {
		return new ByteArrayInputStream(content.getBytes());
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public Image getImage() {
		return null;
	}

	@Override
	public String getType() {
		return ITypedElement.TEXT_TYPE;
	}

	@Override
	public boolean isEditable() {
		return true;
	}

	@Override
	public void setContent(byte[] newContent) {
		this.content = new String(newContent);

		// Save changes back to the file
		if (file != null) {
			Display.getDefault().asyncExec(() -> {
				try {
					// Use file's charset or fallback to UTF-8
					String charset = StandardCharsets.UTF_8.name();
					try {
						charset = file.getCharset();
					} catch (CoreException e) {
						// Use UTF-8 as fallback
						charset = StandardCharsets.UTF_8.name();
					}
					ByteArrayInputStream inputStream = new ByteArrayInputStream(this.content.getBytes(Charset.forName(charset)));

					if (DIFF_MODE == DIFF_MODE_CREATE_ON_SAVE && !file.exists()) {
						// 옵션 2: Create parent folders and file on first save
						IResource parent = file.getParent();
						if (parent instanceof IFolder && !parent.exists()) {
							// Recursively create parent folders
							createParentFolders((IFolder) parent);
						}
						file.create(inputStream, true, null);
						logger.debug("Created new file on save: {}", file.getFullPath());

						// Set the file's charset to match what we used for encoding
						try {
							file.setCharset(charset, null);
							logger.debug("Set charset {} for newly created file: {}", charset, file.getFullPath());
						} catch (CoreException e2) {
							logger.debug("Could not set charset for file, will use project default: {}", e2.getMessage());
						}
					} else {
						// 옵션 1 또는 파일이 이미 존재: Update existing file
						file.setContents(inputStream, true, true, null);
					}

					// Try to open the file in editor if not already open
					try {
						IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
						IDE.openEditor(page, file);
					} catch (Exception e) {
						// Don't fail if we can't open editor
						logger.warn("Could not open editor for file: " + e.getMessage());
					}
				} catch (Exception e) {
					logger.warn("Failed to update file content: " + e.getMessage());
				}
			});
		}
	}

	@Override
	public ITypedElement replace(ITypedElement dest, ITypedElement src) {
		return null;
	}

	/**
	 * Recursively creates parent folders if they don't exist.
	 *
	 * @param folder the folder to create
	 * @throws CoreException if folder creation fails
	 */
	private void createParentFolders(IFolder folder) throws CoreException {
		if (!folder.exists()) {
			IResource parent = folder.getParent();
			if (parent instanceof IFolder) {
				createParentFolders((IFolder) parent);
			}
			folder.create(true, true, null);
			logger.debug("Created folder: {}", folder.getFullPath());
		}
	}
}
