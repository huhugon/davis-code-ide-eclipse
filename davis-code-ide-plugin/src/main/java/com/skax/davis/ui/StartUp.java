package com.skax.davis.ui;

import org.eclipse.ui.IStartup;
import com.skax.davis.util.ProjectChangeMonitor;

public class StartUp implements IStartup {
	
	public void earlyStartup() {

		// 프로젝트 변경 모니터링 시작
		try {
			ProjectChangeMonitor.getInstance().startMonitoring();
			System.out.println("✅ Project change monitoring started successfully");
		} catch (Exception e) {
			System.err.println("❌ Failed to start project change monitoring: " + e.getMessage());
			e.printStackTrace();
		}

	}
}
