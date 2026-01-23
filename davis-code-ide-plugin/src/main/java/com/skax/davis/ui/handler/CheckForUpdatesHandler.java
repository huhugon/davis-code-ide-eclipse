package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.skax.davis.runtime.update.UpdateManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class CheckForUpdatesHandler extends AbstractHandler {

	private static final Logger logger = LoggerFactory.getLogger(CheckForUpdatesHandler.class);

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		Shell shell = HandlerUtil.getActiveShell(event);
		logger.info("User requested check for updates from menu");
		UpdateManager.getInstance().checkAndPerformUpdate(shell);
		return null;
	}
}
