package com.skax.davis.ui;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.PreferenceDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.dialogs.PreferencesUtil;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

import com.skax.davis.runtime.RuntimeManager;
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
		super.start(context);

		logger.info("Start DavisCode UI plugin...");

		// 개발 모드 여부 초기화 (getInstance() 호출 시 자동 초기화됨)
		DevelopmentMode devMode = DevelopmentMode.getInstance();
		logger.info("Development mode: " + devMode.isInDevelopmentMode());

		// ResourceSelectionManager는 StartUp.earlyStartup()에서 자동으로 시작됨
		this.resourceSelectionManager = ResourceSelectionManager.getInstance();

		// Initialize new registry for managing multiple WebSocket connections
		this.websocketManagerRegistry = ChatWebSocketManagerRegistry.getInstance();

		// ChatView HTML 템플릿 캐시 초기화 (운영 모드에서만 실행됨)
		ChatViewHtmlLoader.initializeCache();

		// Runtime 자동 시작 (백그라운드)
		startRuntimeInBackground();
	}
	
	@Override
	public void stop(BundleContext context) throws Exception {
		logger.info("Shutting down DavisCode UI plugin...");

		// Runtime 종료 (설정에 따라)
		try {
			boolean stopOnExit = com.skax.davis.ui.preference.DavisPreferenceUtil.isStopRuntimeOnExit();
			logger.info("Stop Runtime on exit preference: " + stopOnExit);

			// RuntimeManager에 최신 preference 값 반영 (Shutdown Hook이 사용할 수 있도록)
			RuntimeManager.getInstance().setStopOnExit(stopOnExit);

			if (stopOnExit) {
				logger.info("Stopping Runtime (preference: stop on exit enabled)");
				stopRuntime();
			} else {
				logger.info("Keeping Runtime running (preference: stop on exit disabled)");
			}
		} catch (Exception e) {
			logger.error("❌ Failed to stop Runtime", e);
		}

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

		// 싱글턴 해제 (재시작/업데이트 시 플러그인 고착 방지)
		DAVISCODE_UI_PLUGIN = null;

		// 부모 클래스의 stop 호출 (OSGi 정리)
		super.stop(context);

		logger.info("✅ DavisCode UI plugin stopped successfully");
	}

	/**
	 * Get the WebSocket manager registry for managing multiple connections
	 * @return ChatWebSocketManagerRegistry instance
	 */
	public ChatWebSocketManagerRegistry getWebsocketManagerRegistry() {
		return websocketManagerRegistry;
	}


	public ResourceSelectionManager getResourceSelectionManager() {
		return resourceSelectionManager;
	}

	/**
	 * Runtime 백그라운드 시작
	 */
	private void startRuntimeInBackground() {
		Thread runtimeThread = new Thread(() -> {
			try {
				logger.info("Starting DAVIS Runtime in background...");
				RuntimeManager manager = RuntimeManager.getInstance();

				// 이미 설치되어 있으면 바로 시작만
				if (manager.isInstalled()) {
					logger.info("Runtime already installed, starting...");
					manager.start();
					logger.info("✅ DAVIS Runtime is ready at: " + manager.getRuntimeUrl());
				} else {
					// 설치되지 않은 경우: 사용자에게 안내
					logger.warn("Runtime not installed. User configuration required.");
					Display.getDefault().asyncExec(() -> {
						showRuntimeNotInstalledDialog();
					});
				}

			} catch (Exception e) {
				logger.error("❌ Failed to start DAVIS Runtime", e);

				// UI 스레드에서 다이얼로그 표시
				Display.getDefault().asyncExec(() -> {
					showRuntimeErrorDialog(e);
				});
			}
		});

		runtimeThread.setName("Runtime-Starter");
		runtimeThread.setDaemon(true);
		runtimeThread.start();
	}

	/**
	 * Runtime 미설치 다이얼로그
	 */
	private void showRuntimeNotInstalledDialog() {
		String message = "DAVIS Runtime이 설치되지 않았습니다.\n\n" +
						"Runtime을 사용하려면 먼저 설치가 필요합니다.\n\n" +
						"환경설정에서 Admin Backend URL을 설정하고\n" +
						"'Runtime 다운로드' 버튼을 클릭하세요.";

		String[] buttons = {"환경설정 열기", "나중에"};
		MessageDialog dialog = new MessageDialog(
			null,
			"Runtime 설치 필요",
			null,
			message,
			MessageDialog.INFORMATION,
			buttons,
			0
		);

		if (dialog.open() == 0) {
			openPreferences();
		}
	}

	/**
	 * Runtime 시작 실패 다이얼로그
	 */
	private void showRuntimeErrorDialog(Exception e) {
		String message = "DAVIS Runtime을 시작할 수 없습니다.\n\n" +
						"오류: " + e.getMessage() + "\n\n" +
						"가능한 원인:\n" +
						"- Runtime 파일 손상\n" +
						"- 포트 충돌 (8000번 포트 사용 중)\n" +
						"- 권한 문제\n\n" +
						"해결 방법:\n" +
						"1. Window → Preferences → DAVIS Code에서 Runtime 재설치\n" +
						"2. 포트 설정 확인\n" +
						"3. IT 지원팀에 문의";

		String[] buttons = {"환경설정 열기", "나중에"};
		MessageDialog dialog = new MessageDialog(
			null,
			"Runtime 시작 실패",
			null,
			message,
			MessageDialog.ERROR,
			buttons,
			0
		);

		if (dialog.open() == 0) {
			openPreferences();
		}
	}

	/**
	 * Preferences 다이얼로그 열기
	 */
	private void openPreferences() {
		PreferenceDialog prefDialog = PreferencesUtil.createPreferenceDialogOn(
			null,
			"com.skax.davis.ui.preferences.DavisPreferencePage",
			null,
			null
		);
		if (prefDialog != null) {
			prefDialog.open();
		}
	}

	/**
	 * Runtime 종료
	 * Eclipse 종료 시에는 graceful shutdown만 요청하고 바로 리턴 (Shutdown Hook이 실제 종료 처리)
	 */
	private void stopRuntime() {
		try {
			RuntimeManager manager = RuntimeManager.getInstance();
			// Eclipse 종료 시에는 빠른 종료를 위해 graceful shutdown만 요청
			// 실제 프로세스 종료는 JVM Shutdown Hook이 처리
			manager.requestShutdown();
			logger.info("✅ DAVIS Runtime shutdown requested (actual termination will be handled by shutdown hook)");
		} catch (Exception e) {
			logger.error("Failed to request DAVIS Runtime shutdown", e);
		}
	}

}
