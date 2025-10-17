package com.skax.davis.ui.chat.view.function;

import org.eclipse.core.resources.IFile;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.CodeFileUtil;
import com.skax.davis.util.EclipseFileUtil;

/**
 * BrowserFunction to handle New File creation wizard.
 * This function opens either the New File Wizard or New Class Wizard depending on
 * the file type and configuration settings.
 */
public class ShowNewFileWizardFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(ShowNewFileWizardFunction.class);
	private final ChatContentView chatView;

	public ShowNewFileWizardFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length > 0 && arguments[0] instanceof String) {
			String codeContent = (String) arguments[0];
			String language = null;

			// Check if language parameter is provided
			if (arguments.length > 1 && arguments[1] instanceof String) {
				language = (String) arguments[1];
			}
			final String langType = language;
			Display.getDefault().asyncExec(() -> {
				try {
					// Get charset from current file if available, otherwise project charset
					IFile currentFile = EclipseFileUtil.getCurrentFile();
					String charset = EclipseFileUtil.getCharsetForFile(currentFile);

					// Determine file extension from language or use .source as fallback
					String extension = CodeFileUtil.getExtensionFromLanguage(langType);

					// Java 파일이고 USE_NEW_CLASS_WIZARD가 true이면 New Class Wizard 사용
					if (chatView.shouldUseNewClassWizard() && ".java".equals(extension)) {
						chatView.showNewClassWizard(codeContent, charset);
						return;
					}

					// 기존 방식: New File Wizard 사용
					// Create a custom new file wizard that can access the created file
					chatView.showCustomNewFileWizard(codeContent, charset, extension);

				} catch (Exception e) {
					logger.error("Error showing new file wizard", e);
					MessageDialog.openError(
						PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
						"New File Wizard Error",
						"Failed to open new file wizard: " + e.getMessage()
					);
				}
			});
		}
		return null;
	}
}
