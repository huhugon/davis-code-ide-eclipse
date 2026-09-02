package com.skax.davis.ui;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.plugin.AbstractUIPlugin;
import org.osgi.framework.BundleContext;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.update.UpdateChannels;
import com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry;
import com.skax.davis.ui.chat.view.ChatViewHtmlLoader;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.ui.selection.ResourceSelectionManager;
import com.skax.davis.util.DevelopmentMode;
import com.skax.davis.util.ProjectChangeMonitor;

public class DavisCodeUI extends AbstractUIPlugin {

	public static final String PLUGIN_ID = "com.skax.davis.ui";

	private static DavisCodeUI DAVISCODE_UI_PLUGIN;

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

		logger.debug("Start DavisCode UI plugin...");

		// DC-450: 평문으로 저장된 라이선스 키를 OS 보안 저장소로 일회성 이전
		com.skax.davis.ui.preference.DavisSecureStorageUtil.migrateLegacyLicenseKey();

		// 개발 모드 여부 초기화 (getInstance() 호출 시 자동 초기화됨)
		DevelopmentMode devMode = DevelopmentMode.getInstance();
		logger.debug("Development mode: " + devMode.isInDevelopmentMode());

		// ResourceSelectionManager는 StartUp.earlyStartup()에서 자동으로 시작됨
		this.resourceSelectionManager = ResourceSelectionManager.getInstance();

		// Initialize new registry for managing multiple WebSocket connections
		this.websocketManagerRegistry = ChatWebSocketManagerRegistry.getInstance();

		// ChatView HTML 템플릿 캐시 초기화 (운영 모드에서만 실행됨)
		ChatViewHtmlLoader.initializeCache();

		// 최근 수정 파일 트래커 시작
		com.skax.davis.util.RecentFileTracker.getInstance().start();

		// DC-1558: 고른 채널에 목표가 없어 서버가 다른 갈래 빌드를 내려주면 알린다.
		// 설치는 막지 않는다 (ADR-054 결정 1) — 막으면 그 채널을 고른 사용자는 런타임을
		// 아예 설치하지 못한다. RuntimeManager는 UI-free 모듈이라 훅으로 받는다.
		RuntimeManager.setChannelFallbackNotifier((requested, served) ->
			Display.getDefault().asyncExec(() -> MessageDialog.openWarning(null,
				"업데이트 채널",
				UpdateChannels.displayName(requested) + " 빌드가 이 서버에 지정돼 있지 않아 "
					+ UpdateChannels.displayName(served) + " 빌드를 설치합니다.\n\n"
					+ "계속 " + UpdateChannels.displayName(requested)
					+ " 빌드를 받으려면 관리자에게 지정을 요청하세요.")));

		// Runtime 자동 시작 (백그라운드)
		startRuntimeInBackground();
	}
	
	@Override
	public void stop(BundleContext context) throws Exception {
		logger.debug("Shutting down DavisCode UI plugin...");

		// 최근 수정 파일 트래커 중지
		com.skax.davis.util.RecentFileTracker.getInstance().stop();

		// Runtime 종료 (서브프로세스로 실행되므로 Eclipse 종료 시 항상 함께 종료됨)
		try {
			logger.debug("Stopping Runtime (subprocess mode - always stop on exit)");
			stopRuntime();
		} catch (Exception e) {
			logger.error("❌ Failed to stop Runtime", e);
		}

		// Dispose all WebSocket managers
		try {
			if (this.websocketManagerRegistry != null) {
				this.websocketManagerRegistry.disposeAll();
				logger.debug("✅ All WebSocket managers disposed");
			}
		} catch (Exception e) {
			logger.error("❌ Failed to dispose WebSocket managers", e);
		}

		// 공지 게시판 loopback 프록시 종료 (DC-993, macOS ATS 우회용 — 미기동이면 no-op)
		try {
			com.skax.davis.ui.board.LoopbackBoardProxy.getInstance().stop();
		} catch (Exception e) {
			logger.warn("❌ Failed to stop loopback board proxy: " + e.getMessage());
		}

		// ResourceSelectionManager 중지
		try {
			if (this.resourceSelectionManager != null && this.resourceSelectionManager.isStarted()) {
				this.resourceSelectionManager.stop();
				logger.debug("✅ ResourceSelectionManager stopped");
			}
		} catch (Exception e) {
			logger.error("❌ Failed to stop ResourceSelectionManager", e);
		}

		// 프로젝트 변경 모니터링 중지
		try {
			ProjectChangeMonitor monitor = ProjectChangeMonitor.getInstance();
			if (monitor.isMonitoring()) {
				monitor.stopMonitoring();
				logger.debug("✅ Project change monitoring stopped");
			}
		} catch (Exception e) {
			logger.warn("❌ Failed to stop project change monitoring: " + e.getMessage());
		}

		// 싱글턴 해제 (재시작/업데이트 시 플러그인 고착 방지)
		DAVISCODE_UI_PLUGIN = null;

		// 부모 클래스의 stop 호출 (OSGi 정리)
		super.stop(context);

		logger.debug("✅ DavisCode UI plugin stopped successfully");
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
	 * Runtime 백그라운드 시작 (Eclipse Job 사용)
	 * 수동 실행과 자동 실행 모두 동일하게 Job으로 실행
	 */
	private void startRuntimeInBackground() {
		// External Runtime 모드: IDE가 프로세스를 시작하지 않음
		if (DavisPreferenceUtil.isRuntimeExternal()) {
			logger.debug("External Runtime mode — skipping auto-start. WebSocket will connect directly.");
			return;
		}

		Job job = new Job("AXGentic Runtime 시작") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					monitor.beginTask("AXGentic Runtime을 시작하는 중...", IProgressMonitor.UNKNOWN);
					logger.debug("Starting AXGentic Runtime in background (via Job)...");

					RuntimeManager runtimeManager = RuntimeManager.getInstance();

					// Do not auto-start when user manually stopped (VS Code parity: require user to click Start or Reconnect).
					if (runtimeManager.isManuallyStopped()) {
						logger.debug("Runtime was manually stopped; skipping auto-start. User can start from status bar or chat.");
						monitor.done();
						return Status.OK_STATUS;
					}

					// 이미 설치되어 있으면 바로 시작만
					if (runtimeManager.isInstalled()) {
						logger.debug("Runtime already installed, starting...");
						runtimeManager.start();
						logger.debug("✅ AXGentic Runtime is ready at: " + runtimeManager.getRuntimeUrl());
					} else {
						// 설치되지 않은 경우: 로그만 남김
						// ChatWebSocketManager에서 채팅 연결 시 다이얼로그를 표시하므로 여기서는 중복 표시하지 않음
						logger.debug("Runtime not installed. Dialog will be shown when user opens chat.");
					}

					monitor.done();
					return Status.OK_STATUS;

				} catch (Exception e) {
					logger.error("❌ Failed to start AXGentic Runtime", e);

					// UI 스레드에서 다이얼로그 표시
					Display.getDefault().asyncExec(() -> {
						showRuntimeErrorDialog(e);
					});

					return new Status(IStatus.ERROR, PLUGIN_ID,
						"Runtime 시작 실패: " + e.getMessage(), e);
				}
			}
		};

		job.setUser(false);  // Progress Bar에만 표시, 모달 다이얼로그 표시 안함
		job.schedule();
	}

	/**
	 * Runtime 시작 실패 다이얼로그
	 * Status Line 메뉴를 안내 (Preferences에서 Runtime 관리 기능 제거됨)
	 */
	private void showRuntimeErrorDialog(Exception e) {
		String title;
		String message;

		// 포트 충돌 예외는 별도 처리
		if (e instanceof RuntimeManager.PortConflictException) {
			title = "포트 충돌";
			message = e.getMessage();
		} else {
			title = "Runtime 시작 실패";
			message = "AXGentic Runtime을 시작할 수 없습니다.\n\n" +
							"오류: " + e.getMessage() + "\n\n" +
							"가능한 원인:\n" +
							"- Runtime 파일 손상\n" +
							"- 포트 충돌 (8000번 포트 사용 중)\n" +
							"- 권한 문제\n\n" +
							"해결 방법:\n" +
							"1. 하단 Status Line의 'AXGentic: Stopped' 클릭\n" +
							"2. 메뉴에서 'Install Runtime' 또는 'Restart' 선택\n" +
							"3. IT 지원팀에 문의";
		}

		MessageDialog.openWarning(null, title, message);
	}

	/**
	 * Runtime 종료
	 * Eclipse 종료 시에는 graceful shutdown만 요청하고 바로 리턴 (Shutdown Hook이 실제 종료 처리)
	 */
	private void stopRuntime() {
		// External Runtime 모드: IDE가 프로세스를 종료하지 않음
		if (DavisPreferenceUtil.isRuntimeExternal()) {
			logger.debug("External Runtime mode — skipping shutdown");
			return;
		}

		try {
			RuntimeManager manager = RuntimeManager.getInstance();
			// Eclipse 종료 시에는 빠른 종료를 위해 graceful shutdown만 요청
			// 실제 프로세스 종료는 JVM Shutdown Hook이 처리
			manager.requestShutdown();
			logger.debug("✅ AXGentic Runtime shutdown requested (actual termination will be handled by shutdown hook)");
		} catch (Exception e) {
			logger.error("Failed to request AXGentic Runtime shutdown", e);
		}
	}
}
