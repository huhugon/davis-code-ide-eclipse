package com.skax.davis.ui.chat.view.function;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.DiffUtil;

/**
 * BrowserFunction that auto-saves code blocks to files.
 * If the file doesn't exist, it creates a new file and saves directly.
 * If the file exists, it shows a compare dialog.
 */
public class DiffCodeAutoSaveFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(DiffCodeAutoSaveFunction.class);
	private final ChatContentView view;

	public DiffCodeAutoSaveFunction(Browser browser, String name, ChatContentView view) {
		super(browser, name);
		this.view = view;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length >= 2 && arguments[0] instanceof String && arguments[1] instanceof String) {
			String editType = (String) arguments[0];
			String codeBlock = (String) arguments[1];
			String resourcePath = arguments.length >= 3 && arguments[2] instanceof String ? (String) arguments[2] : null;

			Display.getDefault().asyncExec(() -> {
				try {

					FileInfo fileInfo;
					if (resourcePath == null || resourcePath.trim().isEmpty()) {
						MessageDialog.openError(
								PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
								"자동 저장 오류",
								"저장 경로가 지정되지 않았습니다."
						);
						return;
					}

					// Check if file already exists
					fileInfo = DiffUtil.getFileInfoFromResourcePath(resourcePath);

					if(fileInfo == null || fileInfo.file == null || !fileInfo.file.exists()) {
						// File doesn't exist - create new file and save directly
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

						// Save codeBlock to new file
						try {
							InputStream inputStream = new ByteArrayInputStream(codeBlock.getBytes(StandardCharsets.UTF_8));
							newFile.setContents(inputStream, true, true, null);
							logger.debug("Saved code to new file: {}", newFile.getFullPath());

							// Open file in editor
							try {
								IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
								IDE.openEditor(page, newFile);
							} catch (Exception e) {
								logger.warn("Could not open file in editor: {}", e.getMessage());
							}
						} catch (CoreException e) {
							logger.error("Failed to save code to file: {}", e.getMessage(), e);
							MessageDialog.openError(
								PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
								"파일 저장 실패",
								"파일 저장 중 오류가 발생했습니다: " + e.getMessage()
							);
							return;
						}

					} else {
						// File exists - show compare dialog (risky to auto-save)
						DiffUtil.codeDiffExecute(editType, false, codeBlock, fileInfo, true, resourcePath);
					}

				} catch (Exception e) {
					logger.error("Error generating diff for code", e);
				}
			});
		}
		return null;
	}
}
