package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.skax.davis.ui.feedback.FeedbackService;
import com.skax.davis.ui.feedback.FeedbackService.FeedbackResult;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * JS → Java: 피드백 폼 전송.
 * 호출: davisSubmitFeedback(feedbackJson)  — feedbackJson은 스펙 payload 구조
 * 반환: JSON 문자열 { ok: true } 또는 { ok: false, error: "..." }
 * 처리는 백그라운드 Job에서 수행하고, 결과를 browser.execute()로 JS에 콜백.
 */
public class SubmitFeedbackFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(SubmitFeedbackFunction.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    public SubmitFeedbackFunction(Browser browser, String name) {
        super(browser, name);
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments.length < 1 || arguments[0] == null) {
            return buildResultJson(false, "인수 없음");
        }
        String feedbackJson = String.valueOf(arguments[0]);

        // 백그라운드에서 HTTP 호출, 완료 후 JS 콜백
        org.eclipse.core.runtime.jobs.Job.create("피드백 전송", monitor -> {
            String resultJson;
            try {
                FeedbackResult result = FeedbackService.submit(feedbackJson);
                resultJson = buildResultJson(result.ok, result.error);
            } catch (Exception e) {
                logger.error("피드백 전송 중 예상치 못한 오류", e);
                resultJson = buildResultJson(false, "전송 중 오류 발생: " + e.getMessage());
            }

            final String finalResultJson = resultJson;
            String js = "if (typeof window.__onFeedbackSubmitResult === 'function') { window.__onFeedbackSubmitResult(" + finalResultJson + "); }";

            Display display = PlatformUI.getWorkbench().getDisplay();
            if (!display.isDisposed()) {
                display.asyncExec(() -> {
                    Browser b = getBrowser();
                    if (b != null && !b.isDisposed()) {
                        b.execute(js);
                    }
                });
            }
            return org.eclipse.core.runtime.Status.OK_STATUS;
        }).schedule();

        // 동기 반환값은 JS에서 사용하지 않음 (콜백 방식)
        return "pending";
    }

    private static String buildResultJson(boolean ok, String error) {
        try {
            ObjectNode node = mapper.createObjectNode();
            node.put("ok", ok);
            if (error != null) node.put("error", error);
            return mapper.writeValueAsString(node);
        } catch (Exception e) {
            return ok ? "{\"ok\":true}" : "{\"ok\":false,\"error\":\"unknown\"}";
        }
    }
}
