package com.skax.davis.runtime.status;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;

/**
 * 내부 상태와 /health 응답을 바탕으로 사용자 표시용 Runtime 상태를 계산.
 * ChatContentView, StatusLineRuntimeContribution, AboutDialogHandler에서 사용되는 로직을 캡슐화하여 중복 제거 및 일관성 유지.
 */
public class RuntimeStatusEvaluator {

	public RuntimeHealthSnapshot determineStatus(RuntimeManager manager) {
		// External Runtime mode: ignore internal state and use health only.
		if (DavisPreferenceUtil.isRuntimeExternal()) {
			RuntimeHealthSnapshot health = checkHealthStatus(manager);
			RuntimeStatus status = health.getStatus();
			if (status == RuntimeStatus.RUNNING ||
				status == RuntimeStatus.DEGRADED ||
				status == RuntimeStatus.INCOMPATIBLE) {
				return health;
			}
			return withStatus(health, RuntimeStatus.STOPPED);
		}

		// 설치본이 없으면 포트가 응답해도 다른 IDE·홈의 런타임이다. RUNNING 으로 보면 접속은
		// ensureOwnRuntimeBeforeConnect 가 막지만 "재연결 중" 과 5초 재연결이 끝없이 반복되고 설치 안내가
		// 보이지 않는다. 밖에서 띄운 런타임을 쓰려면 외부 런타임 모드(위 분기)를 켠다.
		if (!manager.isInstalled()) {
			return new RuntimeHealthSnapshot(RuntimeStatus.NOT_INSTALLED, null, null, null, null, null, null, null);
		}

		RuntimeManager.RuntimeStatus internalStatus = manager.getStatus();
		switch (internalStatus) {
			case STARTING:
				RuntimeHealthSnapshot startingHealth = checkHealthStatus(manager);
				if (isHealthyStatus(startingHealth.getStatus())) {
					manager.syncStatusFromHealth(true);
					return startingHealth;
				}
				return new RuntimeHealthSnapshot(RuntimeStatus.STARTING, null, null, null, null, null, null, null);
			case RESTARTING:
				RuntimeHealthSnapshot restartingHealth = checkHealthStatus(manager);
				if (isHealthyStatus(restartingHealth.getStatus())) {
					manager.syncStatusFromHealth(true);
					return restartingHealth;
				}
				return new RuntimeHealthSnapshot(RuntimeStatus.RESTARTING, null, null, null, null, null, null, null);
			case STOPPING:
				return new RuntimeHealthSnapshot(RuntimeStatus.STOPPING, null, null, null, null, null, null, null);
			case STOPPED:
				if (manager.isStartedByThisSession()) {
					RuntimeHealthSnapshot stoppedHealth = checkHealthStatus(manager);
					if (isHealthyStatus(stoppedHealth.getStatus())) {
						manager.syncStatusFromHealth(true);
						return stoppedHealth;
					}
				}
				return new RuntimeHealthSnapshot(RuntimeStatus.STOPPED, null, null, null, null, null, null, null);
			case RUNNING:
				return checkHealthStatus(manager);
			default:
				return new RuntimeHealthSnapshot(RuntimeStatus.UNKNOWN, null, null, null, null, null, null, null);
		}
	}

	public RuntimeHealthSnapshot checkHealthStatus(RuntimeManager manager) {
		HttpURLConnection conn = null;
		try {
			URL url = new URL(manager.getRuntimeUrl() + "/health");
			conn = (HttpURLConnection) url.openConnection();
			conn.setConnectTimeout(2000);
			conn.setReadTimeout(2000);
			conn.setRequestMethod("GET");

			int responseCode = conn.getResponseCode();
			if (responseCode == 200) {
				String response = readResponse(conn);
				String llmProvider = extractJsonValue(response, "provider");
				String llmModel = extractJsonValue(response, "model");
				String llmError = extractJsonValue(response, "error");
				String llmStatusMessage = extractJsonValue(response, "status_message");
				String llmSetupGuide = extractJsonValue(response, "setup_guide");

				RuntimeManager.CompatibilityResult compat = manager.checkCompatibility();
				String runtimeVersion = compat.runtimeVersion;
				if (!compat.compatible) {
					return new RuntimeHealthSnapshot(
						RuntimeStatus.INCOMPATIBLE,
						llmProvider,
						llmModel,
						llmError,
						llmStatusMessage,
						llmSetupGuide,
						compat.message,
						runtimeVersion
					);
				}

				if (response.contains("\"status\":\"degraded\"") ||
					response.contains("\"status\": \"degraded\"")) {
					return new RuntimeHealthSnapshot(
						RuntimeStatus.DEGRADED,
						llmProvider,
						llmModel,
						llmError,
						llmStatusMessage,
						llmSetupGuide,
						null,
						runtimeVersion
					);
				}

				return new RuntimeHealthSnapshot(
					RuntimeStatus.RUNNING,
					llmProvider,
					llmModel,
					llmError,
					llmStatusMessage,
					llmSetupGuide,
					null,
					runtimeVersion
				);
			}
		} catch (Exception e) {
			// Ignore and return ERROR below.
		} finally {
			if (conn != null) {
				conn.disconnect();
			}
		}
		return new RuntimeHealthSnapshot(RuntimeStatus.ERROR, null, null, null, null, null, null, null);
	}

	private boolean isHealthyStatus(RuntimeStatus status) {
		return status == RuntimeStatus.RUNNING ||
			status == RuntimeStatus.DEGRADED ||
			status == RuntimeStatus.INCOMPATIBLE;
	}

	private RuntimeHealthSnapshot withStatus(RuntimeHealthSnapshot snapshot, RuntimeStatus status) {
		return new RuntimeHealthSnapshot(
			status,
			snapshot.getLlmProvider(),
			snapshot.getLlmModel(),
			snapshot.getLlmError(),
			snapshot.getLlmStatusMessage(),
			snapshot.getLlmSetupGuide(),
			snapshot.getCompatibilityWarning(),
			snapshot.getRuntimeVersion()
		);
	}

	private String readResponse(HttpURLConnection conn) {
		try (BufferedReader reader = new BufferedReader(
				new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
			StringBuilder response = new StringBuilder();
			String line;
			while ((line = reader.readLine()) != null) {
				response.append(line);
			}
			return response.toString();
		} catch (Exception e) {
			return "";
		}
	}

	private String extractJsonValue(String json, String key) {
		try {
			String pattern = "\"" + key + "\"\\s*:\\s*\"([^\"]+)\"";
			java.util.regex.Pattern p = java.util.regex.Pattern.compile(pattern);
			java.util.regex.Matcher m = p.matcher(json);
			if (m.find()) {
				return m.group(1);
			}
		} catch (Exception e) {
			// Ignore
		}
		return null;
	}
}
