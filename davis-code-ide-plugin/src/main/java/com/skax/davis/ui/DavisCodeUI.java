package com.skax.davis.ui;

import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

import com.skax.davis.ui.chat.service.ChatServiceManager;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.selection.ResourceSelectionManager;
import com.skax.davis.util.ProjectChangeMonitor;

public class DavisCodeUI extends AbstractUIPlugin {
	
	public static final String PLUGIN_ID = "com.skax.davis.ui";

	private static DavisCodeUI DAVISCODE_UI_PLUGIN;
	
	private ChatServiceManager chatServiceManager;
	
	private ChatWebSocketManager websocketManager;

	private ResourceSelectionManager resourceSelectionManager;

	private static final Logger logger = LoggerFactory.getLogger(DavisCodeUI.class);

	public DavisCodeUI() {
		DAVISCODE_UI_PLUGIN = this;
	}

	public static DavisCodeUI getPlugin() {
		return DAVISCODE_UI_PLUGIN;
	}

	public static DavisCodeUI getDefault() {
		return DAVISCODE_UI_PLUGIN;
	}
	
	@Override
	public void start(BundleContext context) throws Exception {
		logger.info("Start DavisCode UI plugin...");

		// ResourceSelectionManager 시작
		this.resourceSelectionManager = ResourceSelectionManager.getInstance();
		this.resourceSelectionManager.start();

		this.websocketManager = ChatWebSocketManager.getInstance();
		this.websocketManager.connect();
		this.chatServiceManager = new ChatServiceManager();
	}
	
	@Override
	public void stop(BundleContext context) throws Exception {
		logger.info("Shutting down DavisCode UI plugin...");

		// ResourceSelectionManager 중지
		try {
			if (this.resourceSelectionManager != null && this.resourceSelectionManager.isStarted()) {
				this.resourceSelectionManager.stop();
				logger.info("✅ ResourceSelectionManager stopped");
			}
		} catch (Exception e) {
			logger.error("❌ Failed to stop ResourceSelectionManager", e);
		}

		// 프로젝트 변경 모니터링 중지
		try {
			ProjectChangeMonitor monitor = ProjectChangeMonitor.getInstance();
			if (monitor.isMonitoring()) {
				monitor.stopMonitoring();
				System.out.println("✅ Project change monitoring stopped");
			}
		} catch (Exception e) {
			logger.warn("❌ Failed to stop project change monitoring: " + e.getMessage());
		}

		if(this.chatServiceManager != null) {
			this.chatServiceManager.dispose();
			this.websocketManager.disconnect();
		}
	}
	
	public ChatServiceManager getChatServiceManager() {
		return this.chatServiceManager;
	}

	public ChatWebSocketManager getWebsocketManager() {
		return websocketManager;
	}

	public ResourceSelectionManager getResourceSelectionManager() {
		return resourceSelectionManager;
	}

}
