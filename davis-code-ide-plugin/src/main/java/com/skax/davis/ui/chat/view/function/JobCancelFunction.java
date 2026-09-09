package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * BrowserFunction — 백그라운드 잡 패널의 [중지] 클릭 시 job_cancel 을 발신한다 (ADR-051 결정 7).
 *
 * <p>JS: {@code davisJobCancel(jobId)}. 잡 목록은 webview 가 공통 모듈(AxgenticJobs) 리듀서로
 * 들고 있으며, 취소 결과는 kind=job 응답이 같은 리듀서를 거쳐 패널을 재렌더한다. 생성은
 * 이 경로가 아니다 — run_command(background=true) 도구 호출이 유일한 생성 경로다.</p>
 */
public class JobCancelFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(JobCancelFunction.class);
	private final ChatContentView chatView;

	public JobCancelFunction(Browser browser, String name, ChatContentView chatView) {
		super(browser, name);
		this.chatView = chatView;
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments == null || arguments.length < 1 || !(arguments[0] instanceof String)) {
			logger.warn("davisJobCancel called without jobId");
			return null;
		}
		final String jobId = (String) arguments[0];
		logger.info("[job] davisJobCancel invoked: jobId={}", jobId);
		Display.getDefault().asyncExec(() -> {
			try {
				chatView.cancelJobById(jobId);
			} catch (Exception e) {
				logger.error("Error cancelling job", e);
			}
		});
		return null;
	}
}
