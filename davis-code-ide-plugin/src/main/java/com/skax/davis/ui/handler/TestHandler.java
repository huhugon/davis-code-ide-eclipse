package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.service.AuthStatus;

public class TestHandler extends AbstractHandler {
	
	private static final Logger logger = LoggerFactory.getLogger(TestHandler.class);

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		try {
			String name = event.getCommand().getName();
			AuthStatus status = AuthStatus.fromValue(name);
			//DavisCodeUI.getPlugin().getChatServiceManager().getAuthService().changeAuthStatus(status);
			
		} catch (Exception e) {
			logger.error("TestHandler error", e);
		}
		
		return null;
	}

}
