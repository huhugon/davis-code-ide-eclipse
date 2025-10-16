package com.skax.davis.ui.wizard;

import java.io.ByteArrayInputStream;
import java.nio.charset.Charset;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IPath;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.wizards.newresource.BasicNewFileResourceWizard;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Custom New File Wizard that automatically writes content to the created file.
 * <p>
 * This wizard extends the standard Eclipse New File Resource Wizard to automatically
 * populate the newly created file with AI-generated code content. It also sets the
 * appropriate file extension based on the detected language and pre-selects the
 * filename (without extension) for easy renaming.
 * </p>
 *
 * @since 1.0
 */
public class CustomNewFileWizard extends BasicNewFileResourceWizard {
	private static final Logger logger = LoggerFactory.getLogger(CustomNewFileWizard.class);

	private final ChatContentView chatView;
	private final String codeContent;
	private final String charset;
	private final String extension;
	private IFile createdFile;

	/**
	 * Creates a new Custom New File Wizard.
	 *
	 * @param codeContent the AI-generated code content
	 * @param charset the character encoding for the file
	 * @param extension the file extension (e.g., ".java", ".py")
	 * @param chatView the ChatView instance to access helper methods
	 */
	public CustomNewFileWizard(String codeContent, String charset, String extension, ChatContentView chatView) {
		this.codeContent = codeContent;
		this.charset = charset;
		this.extension = extension;
		this.chatView = chatView;
	}

	@Override
	public void addPages() {
		super.addPages();

		// Set default filename with appropriate extension based on code content
		try {
			java.lang.reflect.Field mainPageField = BasicNewFileResourceWizard.class.getDeclaredField("mainPage");
			mainPageField.setAccessible(true);
			Object mainPage = mainPageField.get(this);

			if (mainPage != null) {
				// Use extension determined from language tag (or .source fallback)
				String defaultFileName = "NewFile" + this.extension;

				// Set the default filename
				java.lang.reflect.Method setFileNameMethod = mainPage.getClass().getMethod("setFileName", String.class);
				setFileNameMethod.invoke(mainPage, defaultFileName);

				logger.debug("Set default filename with extension from language: {}", defaultFileName);

				// Schedule text selection after the page is shown
				Display.getDefault().asyncExec(() -> {
					try {
						selectFileNameText(mainPage, "NewFile");
					} catch (Exception e) {
						logger.debug("Could not select filename text: {}", e.getMessage());
					}
				});
			}
		} catch (Exception e) {
			logger.debug("Could not set default filename: {}", e.getMessage());
		}
	}

	/**
	 * Select the filename part (without extension) in the text field
	 */
	private void selectFileNameText(Object mainPage, String baseFileName) throws Exception {
		// Access the filename text widget
		java.lang.reflect.Field resourceGroupField = mainPage.getClass().getDeclaredField("resourceGroup");
		resourceGroupField.setAccessible(true);
		Object resourceGroup = resourceGroupField.get(mainPage);

		if (resourceGroup != null) {
			// Get the text widget from resource group
			java.lang.reflect.Method getTextMethod = resourceGroup.getClass().getMethod("getText");
			Object textWidget = getTextMethod.invoke(resourceGroup);

			if (textWidget instanceof org.eclipse.swt.widgets.Text) {
				org.eclipse.swt.widgets.Text text = (org.eclipse.swt.widgets.Text) textWidget;

				// Select only the filename part (excluding extension)
				text.setSelection(0, baseFileName.length());
				text.setFocus();

				logger.debug("Selected filename text: {}", baseFileName);
			}
		}
	}

	@Override
	public boolean performFinish() {
		boolean result = super.performFinish();
		if (result) {
			// Try to get the created file and write content to it
			try {
				// Access the main page to get the created file
				java.lang.reflect.Field mainPageField = BasicNewFileResourceWizard.class.getDeclaredField("mainPage");
				mainPageField.setAccessible(true);
				Object mainPage = mainPageField.get(this);

				if (mainPage != null && mainPage instanceof org.eclipse.ui.dialogs.WizardNewFileCreationPage) {
					org.eclipse.ui.dialogs.WizardNewFileCreationPage page = (org.eclipse.ui.dialogs.WizardNewFileCreationPage) mainPage;

					// Try multiple methods to get the created file
					createdFile = tryGetCreatedFile(page);

					if (createdFile != null) {
						// Write content to the file
						if (codeContent != null && !codeContent.trim().isEmpty()) {
							ByteArrayInputStream inputStream = new ByteArrayInputStream(
								codeContent.getBytes(Charset.forName(charset))
							);

							if (createdFile.exists()) {
								createdFile.setContents(inputStream, true, true, null);
							} else {
								createdFile.create(inputStream, true, null);
							}

							// Set the file's charset to match what we used for encoding
							try {
								createdFile.setCharset(charset, null);
								logger.debug("Set charset {} for newly created file: {}", charset, createdFile.getFullPath());
							} catch (CoreException e) {
								logger.debug("Could not set charset for file, will use project default: {}", e.getMessage());
							}
						}
					}
				}
			} catch (Exception e) {
				// If reflection fails, try alternative method or just continue
				logger.debug("Could not write content to file via reflection: {}", e.getMessage());
			}
		}
		return result;
	}

	/**
	 * Try multiple methods to get the created file from WizardNewFileCreationPage
	 */
	private IFile tryGetCreatedFile(org.eclipse.ui.dialogs.WizardNewFileCreationPage page) {
		// Method 1: Try to construct file path manually (most reliable)
		try {
			// Get container path and filename from the page
			org.eclipse.core.runtime.IPath containerPath = page.getContainerFullPath();
			String fileName = page.getFileName();

			if (containerPath != null && fileName != null) {
				IPath filePath = containerPath.append(fileName);
				IFile file = ResourcesPlugin.getWorkspace().getRoot().getFile(filePath);

				if (file != null) {
					logger.debug("Constructed file path: {}", file.getFullPath());
					return file;
				}
			}
		} catch (Exception e) {
			logger.debug("Could not construct file path: {}", e.getMessage());
		}

		// Method 2: Try to access internal file handle field
		try {
			java.lang.reflect.Field fileField = org.eclipse.ui.dialogs.WizardNewFileCreationPage.class.getDeclaredField("newFileHandle");
			fileField.setAccessible(true);
			Object fileHandle = fileField.get(page);

			if (fileHandle instanceof IFile) {
				logger.debug("Got file via newFileHandle field: {}", ((IFile) fileHandle).getFullPath());
				return (IFile) fileHandle;
			}
		} catch (Exception e) {
			logger.debug("Could not access newFileHandle field: {}", e.getMessage());
		}

		logger.warn("Could not get created file from WizardNewFileCreationPage using any method");
		return null;
	}

	/**
	 * Gets the file that was created by this wizard.
	 *
	 * @return the created IFile, or null if no file was created
	 */
	public IFile getCreatedFile() {
		return createdFile;
	}
}
