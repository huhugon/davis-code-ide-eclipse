package com.skax.davis.ui.chat.view.function;

import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.util.StringEscapeUtil;

/**
 * BrowserFunction to start the DAVIS Runtime from connection failure overlay.
 *
 * Allows users to start the Runtime directly from the chat view when
 * WebSocket connection fails.
 */
public class StartRuntimeFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(StartRuntimeFunction.class);
	private final ChatContentView chatView;

	public StartRuntimeFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		Display.getDefault().asyncExec(() -> {
			try {
				// External Runtime 모드: 프로세스 시작 없이 연결만 시도
				if (DavisPreferenceUtil.isRuntimeExternal()) {
					logger.debug("External Runtime mode — attempting connection only (no process start)");
					String connectingMsg = "외부 Runtime에 연결하는 중입니다...<br>잠시만 기다려주세요.";
					this.getBrowser().execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(connectingMsg) + "');");
					this.getBrowser().execute("hideConnectionFailedOverlay();");
					Display.getDefault().timerExec(500, () -> {
						try {
							chatView.getChatViewFacade().retryConnection();
						} catch (Exception e) {
							logger.error("Failed to connect to external Runtime", e);
						}
					});
					return;
				}

				RuntimeManager manager = RuntimeManager.getInstance();

				// Check if already running
				if (manager.isRunning()) {
					logger.debug("Runtime is already running");
					String msg = "Runtime이 이미 실행 중입니다.<br>잠시 후 다시 연결을 시도해주세요.";
					this.getBrowser().execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(msg) + "');");
					return;
				}

				// Check if installed
				if (!manager.isInstalled()) {
					logger.warn("Runtime is not installed");
					String msg = "Runtime이 설치되지 않았습니다.<br>설정 페이지에서 Runtime을 다운로드해주세요.";
					this.getBrowser().execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(msg) + "');");
					return;
				}

				// Show starting message
				String startingMsg = "Runtime을 시작하는 중입니다...<br>잠시만 기다려주세요.";
				this.getBrowser().execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(startingMsg) + "');");

				// Start Runtime in background job
				Job.create("Starting AXGentic Runtime", monitor -> {
					try {
						logger.debug("Starting Runtime from chat view overlay");
						manager.start();

						// Wait for health check
						// DC-2150: manager.start() 가 이미 최대 180초(RuntimeManager.HEALTH_CHECK_TIMEOUT_SECONDS)를
						// 기다린 뒤라 이 두 번째 대기는 사실상 즉시 통과하지만, 한도 자체는 같은 값으로 맞춘다.
						if (manager.waitForHealthy(180)) {
							Display.getDefault().asyncExec(() -> {
								logger.debug("✅ Runtime started successfully from chat view");

								// Hide overlay and retry connection
								this.getBrowser().execute("hideConnectionFailedOverlay();");

								// Trigger automatic reconnection after a short delay
								Display.getDefault().timerExec(1000, () -> {
									try {
										chatView.getChatViewFacade().retryConnection();
										logger.debug("Automatic reconnection initiated after Runtime startup");
									} catch (Exception e) {
										logger.error("Failed to reconnect after Runtime startup", e);
									}
								});
							});
						} else {
							Display.getDefault().asyncExec(() -> {
								logger.error("Runtime health check failed");
								String errorMsg = "Runtime 시작에 실패했습니다.<br>설정 페이지에서 상태를 확인해주세요.";
								this.getBrowser().execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(errorMsg) + "');");
							});
						}
					} catch (Exception e) {
						Display.getDefault().asyncExec(() -> {
							logger.error("Failed to start Runtime from chat view", e);
							String errorMsg = "Runtime 시작 중 오류가 발생했습니다:<br>" + e.getMessage();
							this.getBrowser().execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(errorMsg) + "');");
						});
					}
				}).schedule();

			} catch (Exception e) {
				logger.error("Error starting Runtime from overlay", e);
				String errorMsg = "Runtime 시작 중 오류가 발생했습니다.";
				this.getBrowser().execute("updateOverlayMessage('" + StringEscapeUtil.escapeJavaScript(errorMsg) + "');");
			}
		});
		return null;
	}
}
