package com.skax.davis.ui.handler;

import java.nio.file.Files;
import java.nio.file.Path;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.filesystem.IFileStore;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.handlers.HandlerUtil;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class ViewLogsHandler extends AbstractHandler {

	private static final Logger logger = LoggerFactory.getLogger(ViewLogsHandler.class);

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		Shell shell = HandlerUtil.getActiveShell(event);
		RuntimeManager manager = RuntimeManager.getInstance();

		Path logPath = manager.getInstanceDir()
			.resolve("logs")
			.resolve("davis-runtime.log");

		logger.debug("Opening log file: {}", logPath);

		if (!Files.exists(logPath)) {
			MessageDialog.openInformation(shell, "로그 없음",
				"로그 파일이 아직 생성되지 않았습니다.\n\n" +
				"Runtime을 시작하면 로그 파일이 생성됩니다.\n\n" +
				"경로: " + logPath);
			return null;
		}

		try {
			IFileStore fileStore = EFS.getLocalFileSystem().getStore(logPath.toUri());
			IWorkbenchPage page = HandlerUtil.getActiveWorkbenchWindow(event).getActivePage();
			IDE.openEditorOnFileStore(page, fileStore);
			logger.debug("Successfully opened log file");
		} catch (Exception e) {
			logger.error("Failed to open log file", e);
			MessageDialog.openError(shell, "오류",
				"로그 파일을 열 수 없습니다:\n" + e.getMessage());
		}

		return null;
	}
}
