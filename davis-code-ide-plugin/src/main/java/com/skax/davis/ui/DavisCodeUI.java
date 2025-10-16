package com.skax.davis.ui;

import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry;
import com.skax.davis.ui.chat.view.ChatViewHtmlLoader;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.selection.ResourceSelectionManager;
import com.skax.davis.util.DevelopmentMode;
import com.skax.davis.util.ProjectChangeMonitor;

public class DavisCodeUI extends AbstractUIPlugin {

	public static final String PLUGIN_ID = "com.skax.davis.ui";

	private static DavisCodeUI DAVISCODE_UI_PLUGIN;

	//private ChatServiceManager chatServiceManager;

	// Legacy singleton manager - kept for backward compatibility
	@Deprecated
	private ChatWebSocketManager websocketManager;

	// New registry for managing multiple WebSocket managers (one per tab)
	private ChatWebSocketManagerRegistry websocketManagerRegistry;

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

		// 개발 모드 여부 초기화 (getInstance() 호출 시 자동 초기화됨)
		DevelopmentMode devMode = DevelopmentMode.getInstance();
		logger.info("Development mode: " + devMode.isInDevelopmentMode());

		// ResourceSelectionManager는 StartUp.earlyStartup()에서 자동으로 시작됨
		this.resourceSelectionManager = ResourceSelectionManager.getInstance();

		// Initialize new registry for managing multiple WebSocket connections
		this.websocketManagerRegistry = ChatWebSocketManagerRegistry.getInstance();

		// Legacy singleton manager - kept for backward compatibility
		this.websocketManager = ChatWebSocketManager.getInstance();

		// ChatView HTML 템플릿 캐시 초기화 (운영 모드에서만 실행됨)
		ChatViewHtmlLoader.initializeCache();
	}
	
	@Override
	public void stop(BundleContext context) throws Exception {
		logger.info("Shutting down DavisCode UI plugin...");

		// Dispose all WebSocket managers
		try {
			if (this.websocketManagerRegistry != null) {
				this.websocketManagerRegistry.disposeAll();
				logger.info("✅ All WebSocket managers disposed");
			}
		} catch (Exception e) {
			logger.error("❌ Failed to dispose WebSocket managers", e);
		}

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
				logger.info("✅ Project change monitoring stopped");
			}
		} catch (Exception e) {
			logger.warn("❌ Failed to stop project change monitoring: " + e.getMessage());
		}

	}

	/**
	 * Get the WebSocket manager registry for managing multiple connections
	 * @return ChatWebSocketManagerRegistry instance
	 */
	public ChatWebSocketManagerRegistry getWebsocketManagerRegistry() {
		return websocketManagerRegistry;
	}

	/**
	 * Legacy method - kept for backward compatibility
	 * @deprecated Use getWebsocketManagerRegistry() instead
	 */
	@Deprecated
	public ChatWebSocketManager getWebsocketManager() {
		return websocketManager;
	}

	public ResourceSelectionManager getResourceSelectionManager() {
		return resourceSelectionManager;
	}

}
