package com.skax.davis.ui;

import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.skax.davis.ui.service.ChatServiceManager;
import com.skax.davis.ui.service.ChatWebSocketManager;

public class DavisCodeUI extends AbstractUIPlugin {
	
	public static final String PLUGIN_ID = "com.skax.davis.ui";

	private static DavisCodeUI DAVISCODE_UI_PLUGIN;
	
	private ChatServiceManager chatServiceManager;
	
	private ChatWebSocketManager websocketManager;
	
	private static final Logger logger = LoggerFactory.getLogger(DavisCodeUI.class);

	public DavisCodeUI() {
		DAVISCODE_UI_PLUGIN = this;
	}

	public static DavisCodeUI getPlugin() {
		return DAVISCODE_UI_PLUGIN;
	}
	
	@Override
	public void start(BundleContext context) throws Exception {
		logger.info("Start DavisCode UI plugin...");

		this.websocketManager = ChatWebSocketManager.getInstance();
		this.websocketManager.connect();
		this.chatServiceManager = new ChatServiceManager();
	}
	
	@Override
	public void stop(BundleContext context) throws Exception {
		logger.info("Shutting down DavisCode UI plugin...");
		
		if(this.chatServiceManager != null) {
			this.chatServiceManager.dispose();
			this.websocketManager.connect();
		}
	}
	
	public ChatServiceManager getChatServiceManager() {
		return this.chatServiceManager;
	}

	public ChatWebSocketManager getWebsocketManager() {
		return websocketManager;
	}

}
