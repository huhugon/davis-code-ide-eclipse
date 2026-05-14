package com.skax.davis.ui;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.update.UpdateManager;
import com.skax.davis.runtime.update.UpdateScheduler;
import com.skax.davis.runtime.update.VersionChecker.VersionInfo;
import com.skax.davis.ui.feedback.PluginFileLogger;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.selection.ResourceSelectionManager;
import com.skax.davis.util.PluginUniqueId;
import com.skax.davis.util.ProjectChangeMonitor;

public class StartUp implements IStartup {

	private static final Logger logger = LoggerFactory.getLogger(StartUp.class);
	private static final String CHAT_VIEW_ID = "com.skax.davis.ui.chat.view.ChatView";

	public void earlyStartup() {

		// 플러그인 파일 로거 초기화 (피드백 plugin_log 수집용)
		PluginFileLogger.getInstance().info("AXGentic Code plugin activated");

		// 플러그인 고유 ID 초기화
		try {
			PluginUniqueId.getInstance();
			logger.debug("✅ Plugin unique ID initialized successfully");
		} catch (Exception e) {
			logger.error("❌ Failed to initialize plugin unique ID: {}", e.getMessage(), e);
		}

		// 프로젝트 변경 모니터링 시작
		try {
			ProjectChangeMonitor.getInstance().startMonitoring();
			logger.debug("✅ Project change monitoring started successfully");
		} catch (Exception e) {
			logger.error("❌ Failed to start project change monitoring: {}", e.getMessage(), e);
		}

		// ResourceSelectionManager 지연 시작 (workbench가 준비된 후)
		PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
			try {
				ResourceSelectionManager manager = ResourceSelectionManager.getInstance();
				if (!manager.isStarted()) {
					manager.start();
					logger.debug("✅ ResourceSelectionManager started successfully from StartUp");
				}
			} catch (Exception e) {
				logger.error("❌ Failed to start ResourceSelectionManager: {}", e.getMessage(), e);
			}
		});

		// 채팅창만 열기 (Runtime은 수동 시작 또는 WebSocket 연결 실패 시 안내)
		PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
			try {
				openChatView();
				logger.debug("✅ Chat view opened successfully");
			} catch (Exception e) {
				logger.error("❌ Failed to open chat view: {}", e.getMessage(), e);
			}
		});

		// UpdateScheduler 시작 (주기적 업데이트 체크)
		// preference store가 초기화된 후에 시작하도록 지연 실행
		PlatformUI.getWorkbench().getDisplay().asyncExec(() -> {
			try {
				UpdateScheduler scheduler = UpdateScheduler.getInstance();
				scheduler.setUpdateListener(new UpdateScheduler.UpdateListener() {
					@Override
					public void onUpdateAvailable(VersionInfo currentVersion, VersionInfo latestVersion) {
						logger.info("Auto update check: update available (current={}, latest={}), opening dialog",
							currentVersion != null ? currentVersion.version : "unknown",
							latestVersion != null ? latestVersion.version : "unknown");
						Shell shell = resolveActiveShell();
						UpdateManager.getInstance().checkAndPerformUpdate(shell);
					}

					@Override
					public void onNoUpdateAvailable(VersionInfo currentVersion) {
						logger.info("Auto update check: up to date (current={})",
							currentVersion != null ? currentVersion.version : "unknown");
					}

					@Override
					public void onUpdateCheckFailed(String error) {
						logger.warn("Auto update check failed: {}", error);
					}
				});
				logger.info("Registering UpdateScheduler listener and starting scheduler");
				scheduler.start();
			} catch (Exception e) {
				logger.error("❌ Failed to start UpdateScheduler: {}", e.getMessage(), e);
			}
		});

		logger.debug("✅ DAVIS Code plugin startup completed (Runtime will start on-demand)");
	}

	/**
	 * 자동 업데이트 다이얼로그용 Shell 획득. 활성 workbench window가 일시적으로 null일 때를
	 * 대비해 active shell, 등록된 shell 순으로 fallback.
	 */
	private static Shell resolveActiveShell() {
		IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		if (window != null) {
			Shell s = window.getShell();
			if (s != null && !s.isDisposed()) return s;
		}
		Shell active = Display.getDefault().getActiveShell();
		if (active != null && !active.isDisposed()) return active;
		Shell[] shells = Display.getDefault().getShells();
		for (Shell s : shells) {
			if (s != null && !s.isDisposed()) return s;
		}
		return null;
	}

	/**
	 * 채팅창 열기
	 */
	private void openChatView() throws PartInitException {
		IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
		if (window != null) {
			IWorkbenchPage page = window.getActivePage();
			if (page != null) {
				page.showView(CHAT_VIEW_ID);
				logger.debug("Chat view shown");
			}
		}
	}
}
