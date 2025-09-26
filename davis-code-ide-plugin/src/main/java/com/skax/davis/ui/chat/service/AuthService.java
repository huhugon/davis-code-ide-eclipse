package com.skax.davis.ui.chat.service;

import java.util.Iterator;
import java.util.LinkedHashSet;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.listener.AuthStatusListener;

public class AuthService {

//	private IEventBroker eventBroker = (IEventBroker) PlatformUI.getWorkbench().getService(IEventBroker.class);
	
	private AuthStatus authStatus = AuthStatus.LOADING;
	private String user = null;
	
	private LinkedHashSet<AuthStatusListener> listeners = new LinkedHashSet<>();
	
	private static final Logger logger = LoggerFactory.getLogger(AuthService.class);

	public AuthService() {
		
	}
	
	public void changeAuthStatus(AuthStatus authStatus) {
		logger.debug("changeAuthStatus : before=" + this.authStatus.getValue() + ", after=" + authStatus.getValue());
		this.authStatus = authStatus;
		
		Iterator<AuthStatusListener> iterator = this.listeners.iterator();
		while (iterator.hasNext()) {
			iterator.next().onAuthStatus(this.authStatus);
		}
	}
	
	public void addListener(AuthStatusListener listener) {
		this.listeners.add(listener);
	}

	public void removeListener(AuthStatusListener listener) {
		this.listeners.remove(listener);
	}

	public AuthStatus getAuthStatus() {
		return this.authStatus;
	}

	public String getUser() {
		return this.user;
	}

	public void dispose() {

	}
}
