package com.skax.davis.ui.chat.view.function;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.skax.davis.ui.feedback.FeedbackService;
import com.skax.davis.ui.feedback.FeedbackService.EnvInfo;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * JS → Java: 피드백 오버레이 열릴 때 환경 정보 요청.
 * 호출: davisGetFeedbackEnvInfo()
 * 반환: JSON 문자열 { hostname, os, ideVersion, pluginVersion, runtimeVersion }
 */
public class FeedbackEnvInfoFunction extends BrowserFunction {

    private static final Logger logger = LoggerFactory.getLogger(FeedbackEnvInfoFunction.class);
    private static final ObjectMapper mapper = new ObjectMapper();

    public FeedbackEnvInfoFunction(Browser browser, String name) {
        super(browser, name);
    }

    @Override
    public Object function(Object[] arguments) {
        try {
            EnvInfo env = FeedbackService.collectEnvInfo();
            ObjectNode node = mapper.createObjectNode();
            node.put("hostname", env.hostname);
            node.put("os", env.os);
            node.put("ideVersion", env.ideVersion);
            node.put("pluginVersion", env.pluginVersion);
            node.put("runtimeVersion", env.runtimeVersion != null ? env.runtimeVersion : "");
            return mapper.writeValueAsString(node);
        } catch (Exception e) {
            logger.error("환경 정보 수집 실패", e);
            return "{}";
        }
    }
}
