package com.skax.davis.ui;

import org.eclipse.ui.IPerspectiveDescriptor;
import org.eclipse.ui.IStartup;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PerspectiveAdapter;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.ui.chat.view.ChatViewInitialLayout;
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

		// 자동 업데이트 스케줄러는 비활성화. 사용자가 메뉴(CheckForUpdatesHandler) 또는
		// 채팅 UI(StartUpdateFunction)에서 명시적으로 트리거할 때만 동작한다.
		// 자동 트리거가 About 등 사용자 modal 위로 올라가 팝업이 중첩되는 문제를 회피한다.
		logger.debug("✅ DAVIS Code plugin startup completed (Runtime will start on-demand; auto update disabled)");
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
				ChatViewInitialLayout.apply(window);
			}
			window.addPerspectiveListener(new PerspectiveAdapter() {
				@Override
				public void perspectiveActivated(IWorkbenchPage activePage, IPerspectiveDescriptor perspective) {
					ChatViewInitialLayout.apply(window);
				}

				@Override
				public void perspectiveChanged(IWorkbenchPage changedPage, IPerspectiveDescriptor perspective,
						String changeId) {
					if (IWorkbenchPage.CHANGE_RESET_COMPLETE.equals(changeId)) {
						ChatViewInitialLayout.apply(window);
					}
				}
			});
		}
	}
}
