package com.skax.davis.eclipse.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;

import com.skax.davis.eclipse.ui.DavisCodeUI;
import com.skax.davis.eclipse.ui.chat.service.AuthStatus;

public class TestHandler extends AbstractHandler {

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		try {
			String name = event.getCommand().getName();
			AuthStatus status = AuthStatus.fromValue(name);
			DavisCodeUI.getPlugin().getChatServiceManager().getAuthService().changeAuthStatus(status);
			
		} catch (Exception e) {
			DavisCodeUI.LOGGER.error("TestHandler error", e);
		}
		
		return null;
	}

}
