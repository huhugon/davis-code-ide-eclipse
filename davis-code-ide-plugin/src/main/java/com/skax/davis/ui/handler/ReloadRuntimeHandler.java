package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.handlers.HandlerUtil;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.ChatView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class ReloadRuntimeHandler extends AbstractHandler {

	private static final Logger logger = LoggerFactory.getLogger(ReloadRuntimeHandler.class);

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		Shell shell = HandlerUtil.getActiveShell(event);
		RuntimeManager manager = RuntimeManager.getInstance();

		if (!manager.isInstalled() || manager.getStatus() != RuntimeManager.RuntimeStatus.RUNNING) {
			MessageDialog.openWarning(shell, "Runtime 재시작",
				"Runtime이 설치되어 있지 않거나 실행 중이 아닙니다.");
			return null;
		}

		logger.info("User requested Runtime reload from menu");

		boolean confirm = MessageDialog.openQuestion(shell, "Runtime 재시작",
			"Runtime을 다시 시작하시겠습니까?\n\n" +
			"설정 파일(settings.json) 변경 사항이 적용됩니다.\n" +
			"진행 중인 작업이 있으면 중단됩니다.");

		if (!confirm) {
			return null;
		}

		final RuntimeManager runtimeManager = manager;

		Job reloadJob = new Job("Runtime 재시작") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					monitor.beginTask("Runtime 재시작 중...", 2);

					monitor.subTask("Runtime reload 요청 중...");
					boolean success = runtimeManager.requestRestart();
					monitor.worked(1);

					if (!success) {
						Display.getDefault().asyncExec(() -> {
							MessageDialog.openError(shell, "재시작 실패",
								"Runtime reload 요청에 실패했습니다.\n\n" +
								"Runtime이 실행 중인지 확인해주세요.");
						});
						return Status.CANCEL_STATUS;
					}

					monitor.subTask("Runtime 로드 대기 중...");
					Thread.sleep(3000);
					triggerChatViewReconnect();
					monitor.worked(1);

					Display.getDefault().asyncExec(() -> {
						MessageDialog.openInformation(shell, "재시작 완료",
							"Runtime이 다시 시작되었습니다.\n\n" +
							"설정 변경 사항이 적용되었습니다.");
					});

					return Status.OK_STATUS;
				} catch (InterruptedException e) {
					Thread.currentThread().interrupt();
					logger.warn("Runtime reload interrupted");
					return Status.CANCEL_STATUS;
				} catch (Exception e) {
					logger.error("Runtime reload failed", e);
					Display.getDefault().asyncExec(() -> {
						MessageDialog.openError(shell, "재시작 실패",
							"Runtime 재시작에 실패했습니다:\n" + e.getMessage());
					});
					return Status.CANCEL_STATUS;
				} finally {
					monitor.done();
				}
			}
		};

		reloadJob.setUser(true);
		reloadJob.schedule();

		return null;
	}

	private void triggerChatViewReconnect() {
		logger.info("[AUTO-RECONNECT] triggerChatViewReconnect called");

		Thread reconnectThread = new Thread(() -> {
			try {
				RuntimeManager runtimeManager = RuntimeManager.getInstance();
				logger.info("[AUTO-RECONNECT] Waiting for runtime to be healthy...");

				boolean healthy = runtimeManager.waitForHealthy(30);
				if (!healthy) {
					logger.warn("[AUTO-RECONNECT] Runtime did not become healthy within 30 seconds");
					return;
				}

				logger.info("[AUTO-RECONNECT] Runtime is healthy, triggering ChatView reconnect");

				Display display = Display.getDefault();
				if (display == null || display.isDisposed()) {
					logger.warn("[AUTO-RECONNECT] Display is null or disposed");
					return;
				}

				display.asyncExec(() -> {
					try {
						IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
						if (window == null) return;

						IWorkbenchPage page = window.getActivePage();
						if (page == null) return;

						IViewPart viewPart = page.findView(ChatView.ID);
						if (viewPart instanceof ChatView) {
							ChatView chatView = (ChatView) viewPart;
							ChatContentView contentView = chatView.getActiveContentView();

							if (contentView != null) {
								logger.info("[AUTO-RECONNECT] Forcing fresh WebSocket connection after restart");
								contentView.getChatViewFacade().getWebSocketFacade().resetReconnectAttempts();
								contentView.getChatViewFacade().getWebSocketFacade().reconnect();
							}
						}
					} catch (Exception e) {
						logger.error("[AUTO-RECONNECT] Failed: " + e.getMessage(), e);
					}
				});
			} catch (Exception e) {
				logger.error("[AUTO-RECONNECT] Thread error: " + e.getMessage(), e);
			}
		}, "ChatView-Reconnect-Trigger");

		reconnectThread.setDaemon(true);
		reconnectThread.start();
	}
}
