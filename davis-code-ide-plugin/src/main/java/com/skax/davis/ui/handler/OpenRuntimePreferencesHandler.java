package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class OpenRuntimePreferencesHandler extends AbstractHandler {

	private static final Logger logger = LoggerFactory.getLogger(OpenRuntimePreferencesHandler.class);
	private static final String RUNTIME_PREFERENCE_PAGE_ID = "com.skax.davis.ui.preference.DavisRuntimePreferencePage";

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		Shell shell = HandlerUtil.getActiveShell(event);
		logger.debug("Opening Runtime preferences page");

		PreferenceDialog dialog = new PreferenceDialog(shell, PlatformUI.getWorkbench().getPreferenceManager());
		dialog.setSelectedNode(RUNTIME_PREFERENCE_PAGE_ID);
		dialog.open();

		return null;
	}
}
