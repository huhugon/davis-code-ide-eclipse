package com.skax.davis.ui.chat.view.function;

import java.nio.file.Path;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.util.JobOutputPathGuard;

/**
 * BrowserFunction — 백그라운드 잡 카드의 [출력 열기] 클릭 시 잡 출력(.out) 파일을 텍스트 편집기로 연다.
 *
 * <p>JS: {@code davisJobOpenOutput(outputPath)}. 경로는 런타임이 잡 상태에 실어 보낸 값이지만 웹뷰를
 * 거쳐 오므로 {@link JobOutputPathGuard} 로 {@code ~/.davis-code} 아래 {@code .out} 파일인지 확인한
 * 뒤에만 연다. {@code .out} 은 연결된 편집기가 없어 OS 외부 프로그램으로 열릴 수 있으므로 기본
 * 텍스트 편집기를 지정한다.</p>
 */
public class JobOutputOpenFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(JobOutputOpenFunction.class);
	private static final String TEXT_EDITOR_ID = "org.eclipse.ui.DefaultTextEditor";

	public JobOutputOpenFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments == null || arguments.length < 1 || !(arguments[0] instanceof String)) {
			logger.warn("davisJobOpenOutput called without path");
			return null;
		}
		final String rawPath = (String) arguments[0];
		final Path path = JobOutputPathGuard.resolveOpenable(rawPath);
		if (path == null) {
			logger.warn("[job] 출력 열기 거부: ~/.davis-code 아래 .out 파일이 아님 path={}", rawPath);
			return null;
		}
		// 브라우저 콜백 안에서 편집기를 열지 않고 UI 스레드 다음 순서로 미룬다.
		Display.getDefault().asyncExec(() -> {
			try {
				IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
				IWorkbenchPage page = window != null ? window.getActivePage() : null;
				if (page == null) {
					logger.warn("[job] 출력 열기: 활성 워크벤치 페이지 없음");
					return;
				}
				IDE.openEditor(page, path.toUri(), TEXT_EDITOR_ID, true);
			} catch (Exception e) {
				logger.error("Failed to open job output: " + path, e);
			}
		});
		return null;
	}
}
