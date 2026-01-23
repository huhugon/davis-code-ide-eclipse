package com.skax.davis.ui.handler;

import java.awt.Desktop;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class OpenConfigFolderHandler extends AbstractHandler {

	private static final Logger logger = LoggerFactory.getLogger(OpenConfigFolderHandler.class);
	private static final String DAVIS_CONFIG_DIR = ".davis-code";

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		Shell shell = HandlerUtil.getActiveShell(event);

		Path configFolder = Paths.get(
			System.getProperty("user.home"),
			DAVIS_CONFIG_DIR
		);

		logger.debug("Opening config folder: {}", configFolder);

		try {
			if (!Files.exists(configFolder)) {
				Files.createDirectories(configFolder);
			}

			if (Desktop.isDesktopSupported()) {
				Desktop.getDesktop().open(configFolder.toFile());
			} else {
				MessageDialog.openInformation(shell, "Config Folder",
					"Config folder 경로:\n\n" + configFolder.toString());
			}
		} catch (Exception e) {
			logger.error("Failed to open config folder", e);
			MessageDialog.openError(shell, "오류",
				"폴더를 열 수 없습니다:\n" + e.getMessage());
		}

		return null;
	}
}
