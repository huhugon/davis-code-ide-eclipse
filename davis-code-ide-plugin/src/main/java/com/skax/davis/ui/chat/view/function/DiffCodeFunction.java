package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.DiffUtil;

/**
 * BrowserFunction that generates diff comparison for code blocks.
 */
public class DiffCodeFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(DiffCodeFunction.class);
	private final ChatContentView view;

	public DiffCodeFunction(Browser browser, String name, ChatContentView view) {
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
					boolean needActiveEdit = false;
					// If resourcePath is provided, use it to find the file
					if (resourcePath != null && !resourcePath.trim().isEmpty()) {
						fileInfo = DiffUtil.getFileInfoFromResourcePath(resourcePath);

						// Validate that the path is within workspace and project exists
						if (fileInfo == null || fileInfo.file == null) {
							org.eclipse.jface.dialogs.MessageDialog.openError(
								org.eclipse.ui.PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell(),
								"경로 오류",
								"지정된 경로가 workspace 내에 없거나 프로젝트가 열려있지 않습니다: " + resourcePath + "\n" +
								"경로가 올바른지 확인해주세요."
							);
							return;
						}
					} else {
						// Fallback to existing logic
						fileInfo = DiffUtil.getFileForDiff();
						needActiveEdit = true;
					}

					DiffUtil.codeDiffExecute(editType, needActiveEdit, codeBlock, fileInfo, true, resourcePath);

				} catch (Exception e) {
					logger.error("Error generating diff for code", e);
				}
			});
		}
		return null;
	}
}
