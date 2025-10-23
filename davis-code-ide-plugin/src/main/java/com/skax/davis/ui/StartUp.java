package com.skax.davis.ui;

import org.eclipse.ui.IStartup;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.selection.ResourceSelectionManager;
import com.skax.davis.util.PluginUniqueId;
import com.skax.davis.util.ProjectChangeMonitor;

public class StartUp implements IStartup {

	private static final Logger logger = LoggerFactory.getLogger(StartUp.class);

	public void earlyStartup() {

		// 플러그인 고유 ID 초기화
		try {
			PluginUniqueId.getInstance();
			logger.info("✅ Plugin unique ID initialized successfully");
		} catch (Exception e) {
			logger.error("❌ Failed to initialize plugin unique ID: {}", e.getMessage(), e);
		}

		// 프로젝트 변경 모니터링 시작
		try {
			ProjectChangeMonitor.getInstance().startMonitoring();
			logger.info("✅ Project change monitoring started successfully");
		} catch (Exception e) {
			logger.error("❌ Failed to start project change monitoring: {}", e.getMessage(), e);
		}

		// ResourceSelectionManager 지연 시작 (workbench가 준비된 후)
		PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
			try {
				ResourceSelectionManager manager = ResourceSelectionManager.getInstance();
				if (!manager.isStarted()) {
					manager.start();
					logger.info("✅ ResourceSelectionManager started successfully from StartUp");
				}
			} catch (Exception e) {
				logger.error("❌ Failed to start ResourceSelectionManager: {}", e.getMessage(), e);
			}
		});
		
		//ChatWebSocketManager websocketManager = ChatWebSocketManager.getInstance();
		//websocketManager.connect();

	}
}
