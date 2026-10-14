package com.skax.davis.ui.chat.view.function;

import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.skax.davis.ui.feedback.FeedbackErrorCodeUtil;
import com.skax.davis.ui.feedback.FeedbackEnvInfoUtil;
import com.skax.davis.ui.feedback.FeedbackService;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * BrowserFunction to submit bug reports to Admin backend.
 * Called from JavaScript: davisSubmitBugReport(type, title, desc, priority, metadataJson)
 */
public class BugReportFunction extends BrowserFunction {

	private static final Logger logger = LoggerFactory.getLogger(BugReportFunction.class);
	private static final ObjectMapper mapper = new ObjectMapper();

	public BugReportFunction(Browser browser, String name) {
		super(browser, name);
	}

	@Override
	public Object function(Object[] arguments) {
		if (arguments.length < 5) return "missing arguments";

		String type = String.valueOf(arguments[0]);
		String title = String.valueOf(arguments[1]);
		String description = String.valueOf(arguments[2]);
		String priority = String.valueOf(arguments[3]);
		String metadataJson = String.valueOf(arguments[4]);

		String adminUrl = DavisPreferenceUtil.getAdminBackendUrl();
		if (adminUrl == null || adminUrl.isEmpty()) {
			return "Admin URL not configured";
		}

		try {
			ObjectNode body = mapper.createObjectNode();
			body.put("type", type);
			body.put("title", title);
			body.put("description", description);
			body.put("priority", priority);
			body.put("metadata_json", metadataJson);

			String errorCode = FeedbackErrorCodeUtil.extractFromJsonString(metadataJson);
			if (errorCode != null) {
				body.put("errorCode", errorCode);
			}

			// Add system info
			body.put("os_info", FeedbackEnvInfoUtil.buildOsInfo());
			body.put("plugin_version", getPluginVersion());
			body.put("runtime_status", "");

			String jsonBody = mapper.writeValueAsString(body);

			URL url = new URL(FeedbackService.normalizeAdminUrl(adminUrl) + "/feedback/");
			HttpURLConnection conn = (HttpURLConnection) url.openConnection();
			conn.setRequestMethod("POST");
			conn.setDoOutput(true);
			conn.setConnectTimeout(10000);
			conn.setReadTimeout(10000);
			conn.setRequestProperty("Content-Type", "application/json");
			conn.setRequestProperty("Accept", "application/json");
			conn.setRequestProperty("X-Project-Id", "1");

			String licenseKey = DavisPreferenceUtil.getLicenseKey();
			if (licenseKey != null && !licenseKey.isEmpty()) {
				conn.setRequestProperty("X-License-Key", licenseKey);
			}

			try (OutputStream os = conn.getOutputStream()) {
				os.write(jsonBody.getBytes(StandardCharsets.UTF_8));
			}

			int responseCode = conn.getResponseCode();
			conn.disconnect();

			if (responseCode == 201 || responseCode == 200) {
				logger.info("Bug report submitted: {} - {}", type, title);
				return "ok";
			} else {
				logger.warn("Bug report failed with status: {}", responseCode);
				return "HTTP " + responseCode;
			}

		} catch (Exception e) {
			logger.error("Failed to submit bug report", e);
			return e.getMessage();
		}
	}

	private String getPluginVersion() {
		try {
			var bundle = org.osgi.framework.FrameworkUtil.getBundle(getClass());
			if (bundle != null) {
				return bundle.getVersion().toString();
			}
		} catch (Exception e) {
			// ignore
		}
		return "unknown";
	}
}
