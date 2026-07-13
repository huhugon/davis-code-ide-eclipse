package com.skax.davis.ui.chat.view;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

import com.fasterxml.jackson.databind.ObjectMapper;

/** DC-425/DC-1059: error-messages.json 기반 에러 코드 → 사용자 친화적 메시지 매핑 (ChatContentView 와 동일 규칙 단위 검증용 분리). */
public final class ErrorMessageResolver {

	public static final class ErrorInfo {
		public final String title;
		public final String message;
		public final String severity;

		public ErrorInfo(String title, String message, String severity) {
			this.title = title;
			this.message = message;
			this.severity = severity;
		}
	}

	private static Map<String, Map<String, String>> errorMessages;
	private static Map<String, String> defaultErrorMessage;

	static {
		loadErrorMessages();
	}

	private ErrorMessageResolver() {
	}

	@SuppressWarnings("unchecked")
	private static void loadErrorMessages() {
		try {
			InputStream is = ErrorMessageResolver.class.getClassLoader()
				.getResourceAsStream("web/config/error-messages.json");
			if (is == null) {
				// Tycho-surefire 는 plain JVM(OSGi 밖)에서 돌아 번들 클래스패스가 없다 —
				// working directory(=module basedir) 기준 상대경로로 폴백 (테스트 전용 경로, 실제 번들 실행에는 영향 없음)
				java.io.File fallback = new java.io.File("web/config/error-messages.json");
				if (fallback.isFile()) {
					is = new java.io.FileInputStream(fallback);
				}
			}
			if (is != null) {
				ObjectMapper om = new ObjectMapper();
				Map<String, Object> root = om.readValue(is, Map.class);
				errorMessages = (Map<String, Map<String, String>>) root.get("errors");
				defaultErrorMessage = (Map<String, String>) root.get("default");
				is.close();
			}
		} catch (Exception e) {
			// 로드 실패 시 빈 맵
		}
		if (errorMessages == null) errorMessages = new HashMap<>();
		if (defaultErrorMessage == null) {
			defaultErrorMessage = new HashMap<>();
			defaultErrorMessage.put("title", "오류가 발생했습니다");
			defaultErrorMessage.put("message", "알 수 없는 오류가 발생했습니다.\n다시 시도해주세요.");
			defaultErrorMessage.put("severity", "error");
		}
	}

	public static String getTitle(String errorCode) {
		if (errorCode != null && errorMessages.containsKey(errorCode)) {
			return errorMessages.get(errorCode).getOrDefault("title", defaultErrorMessage.get("title"));
		}
		return defaultErrorMessage.get("title");
	}

	public static String getMessage(String errorCode) {
		if (errorCode != null && errorMessages.containsKey(errorCode)) {
			return errorMessages.get(errorCode).getOrDefault("message", defaultErrorMessage.get("message"));
		}
		return defaultErrorMessage.get("message");
	}

	public static String getSeverity(String errorCode) {
		String severity = defaultErrorMessage.get("severity");
		if (errorCode != null && errorMessages.containsKey(errorCode)) {
			severity = errorMessages.get(errorCode).getOrDefault("severity", severity);
		}
		return severity;
	}

	/** ChatContentView 등 UI 계층에서 한 번에 조회할 때 사용. */
	public static ErrorInfo resolve(String errorCode) {
		return new ErrorInfo(getTitle(errorCode), getMessage(errorCode), getSeverity(errorCode));
	}
}
