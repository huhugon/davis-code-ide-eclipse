package com.skax.davis.eclipse.ui.chat.service;

import java.util.Iterator;
import java.util.LinkedHashSet;

import com.skax.davis.eclipse.ui.DavisCodeUI;

public class AuthService {

//	private IEventBroker eventBroker = (IEventBroker) PlatformUI.getWorkbench().getService(IEventBroker.class);
	
	private AuthStatus authStatus = AuthStatus.LOADING;
	private String user = null;
	
	private LinkedHashSet<AuthStatusListener> authStatusListeners = new LinkedHashSet<AuthStatusListener>();

	public AuthService() {
		
	}
	
	public void changeAuthStatus(AuthStatus authStatus) {
		DavisCodeUI.LOGGER.debug("changeAuthStatus : before=" + this.authStatus.getValue() + ", after=" + authStatus.getValue());
		this.authStatus = authStatus;
		
		Iterator<AuthStatusListener> iterator = this.authStatusListeners.iterator();
		while (iterator.hasNext()) {
			iterator.next().onAuthStatus(this.authStatus);
		}
	}
	
	public void registerAuthStatusListener(AuthStatusListener listener) {
		this.authStatusListeners.add(listener);
	}

	public void unregisterAuthStatusListener(AuthStatusListener listener) {
		this.authStatusListeners.remove(listener);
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
