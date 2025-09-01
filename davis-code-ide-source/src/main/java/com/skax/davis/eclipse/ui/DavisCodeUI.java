package com.skax.davis.eclipse.ui;

import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

import com.skax.davis.eclipse.ui.chat.service.ChatServiceManager;
import com.skax.davis.eclipse.ui.logger.DavisLogger;

public class DavisCodeUI extends AbstractUIPlugin {
	
	public static final String PLUGIN_ID = "com.skax.davis.eclipse.ui";

	private static DavisCodeUI DAVISCODE_UI_PLUGIN;
	
	public static final DavisLogger LOGGER = new DavisLogger(DavisCodeUI.class.getName());

	private ChatServiceManager chatServiceManager;

	public DavisCodeUI() {
		DAVISCODE_UI_PLUGIN = this;
	}

	public static DavisCodeUI getPlugin() {
		return DAVISCODE_UI_PLUGIN;
	}
	
	@Override
	public void start(BundleContext context) throws Exception {
		LOGGER.info("Start DavisCode UI plugin...");
		
		this.chatServiceManager = new ChatServiceManager();
	}
	
	@Override
	public void stop(BundleContext context) throws Exception {
		LOGGER.info("Shutting down DavisCode UI plugin...");
		
		if(this.chatServiceManager != null) {
			this.chatServiceManager.dispose();
		}
	}
	
	public ChatServiceManager getChatServiceManager() {
		return this.chatServiceManager;
	}

}
