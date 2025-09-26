package com.skax.davis.ui;

import org.eclipse.ui.IStartup;
import com.skax.davis.util.ProjectChangeMonitor;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class StartUp implements IStartup {

	private static final Logger logger = LoggerFactory.getLogger(StartUp.class);

	public void earlyStartup() {

		// 프로젝트 변경 모니터링 시작
		try {
			ProjectChangeMonitor.getInstance().startMonitoring();
			logger.info("✅ Project change monitoring started successfully");
		} catch (Exception e) {
			logger.error("❌ Failed to start project change monitoring: {}", e.getMessage(), e);
		}

	}
}
