package com.skax.davis.ui.handler;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.handlers.HandlerUtil;

import com.skax.davis.runtime.RuntimeManager;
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
			"설정 변경 사항이 적용됩니다.\n" +
			"진행 중인 작업이 있으면 중단됩니다.");

		if (!confirm) {
			return null;
		}

		ChatView.restartRuntimeAndReconnect();

		return null;
	}
}
