package com.skax.davis.ui.handler;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.chat.view.ChatView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class InstallFromFileHandler extends AbstractHandler {

	private static final Logger logger = LoggerFactory.getLogger(InstallFromFileHandler.class);

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		Shell shell = HandlerUtil.getActiveShell(event);
		RuntimeManager manager = RuntimeManager.getInstance();

		logger.debug("Opening file dialog for local Runtime installation");

		FileDialog fileDialog = new FileDialog(shell, SWT.OPEN);
		fileDialog.setText("Runtime 아카이브 파일 선택");

		String os = System.getProperty("os.name").toLowerCase();
		if (os.contains("win")) {
			fileDialog.setFilterNames(new String[] { "ZIP Archives (*.zip)", "All Files (*.*)" });
			fileDialog.setFilterExtensions(new String[] { "*.zip", "*.*" });
		} else {
			fileDialog.setFilterNames(new String[] {
				"TAR.GZ Archives (*.tar.gz)",
				"ZIP Archives (*.zip)",
				"All Files (*.*)"
			});
			fileDialog.setFilterExtensions(new String[] { "*.tar.gz", "*.zip", "*.*" });
		}

		String selectedFile = fileDialog.open();
		if (selectedFile == null) {
			return null;
		}

		Path archiveFile = Paths.get(selectedFile);
		logger.info("Selected archive file for installation: {}", archiveFile);

		boolean confirm = MessageDialog.openQuestion(shell, "Runtime 설치",
			"선택한 파일에서 Runtime을 설치하시겠습니까?\n\n" +
			"파일: " + archiveFile.getFileName() + "\n\n" +
			"기존 Runtime이 있으면 덮어씁니다.");

		if (!confirm) {
			return null;
		}

		final RuntimeManager runtimeManager = manager;

		Job installJob = new Job("로컬 파일에서 Runtime 설치") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					if (runtimeManager.getStatus() == RuntimeManager.RuntimeStatus.RUNNING) {
						monitor.subTask("Runtime 중지 중...");
						runtimeManager.stop();
					}

					runtimeManager.installFromFile(archiveFile, monitor);

					monitor.subTask("Runtime 시작 중...");
					runtimeManager.start();

					// 새 Runtime 프로세스에 ChatView 리바인딩 — stale WebSocket·상태폴러를 즉시 갱신.
					// 호출하지 않으면 챗뷰 하단 연결 표시가 노란색으로 남고 첫 메시지가 전송되지 않는다.
					ChatView.reconnectAfterRuntimeRefresh();

					// 설치 완료 팝업에 표시할 버전.
					// 1순위: Runtime이 /info로 보고한 실제 버전 (가장 정확)
					// 2순위: 설치 시 기록한 .version 파일 (파일명에서 추출됨, 미상이면 "local")
					String resolvedVersion = runtimeManager.getRuntimeVersionFromInfo();
					if (resolvedVersion == null || resolvedVersion.isBlank()) {
						try {
							resolvedVersion = Files.readString(
								runtimeManager.getRuntimeHome().resolve(".version")).trim();
						} catch (Exception readEx) {
							resolvedVersion = null;
						}
					}
					final String displayVersion = resolvedVersion;

					Display.getDefault().asyncExec(() -> {
						if (displayVersion != null && !displayVersion.isBlank()) {
							MessageDialog.openInformation(shell, "설치 완료",
								"Runtime이 설치되어 실행 중입니다.\n\n" +
								"버전: " + displayVersion);
						} else {
							MessageDialog.openInformation(shell, "설치 완료",
								"Runtime이 설치되어 실행 중입니다.");
						}
					});

					return Status.OK_STATUS;
				} catch (Exception e) {
					logger.error("Failed to install runtime from file", e);
					Display.getDefault().asyncExec(() -> {
						MessageDialog.openError(shell, "설치 실패",
							"Runtime 설치에 실패했습니다:\n" + e.getMessage());
					});
					return Status.CANCEL_STATUS;
				} finally {
					monitor.done();
				}
			}
		};

		installJob.setUser(true);
		installJob.schedule();

		return null;
	}
}
