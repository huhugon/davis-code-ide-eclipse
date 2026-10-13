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
		/** 오류 출처 — "llm_server"(AI 모델 서버) | "runtime" | "auth". 카드 모양을 가른다. */
		public final String source;
		/** 같은 요청을 그대로 다시 보내면 풀릴 수 있는 일시 오류인지. 재시도 버튼의 근거다. */
		public final boolean retryable;

		public ErrorInfo(String title, String message, String severity) {
			this(title, message, severity, SOURCE_RUNTIME, false);
		}

		public ErrorInfo(String title, String message, String severity, String source, boolean retryable) {
			this.title = title;
			this.message = message;
			this.severity = severity;
			this.source = source;
			this.retryable = retryable;
		}
	}

	public static final String SOURCE_LLM_SERVER = "llm_server";
	public static final String SOURCE_RUNTIME = "runtime";
	/** 런타임이 내는 LLM 쪽 오류 코드는 전부 이 접두다(runtime: config/constants.py). 표에 없는 코드의 출처 추정에 쓴다. */
	private static final String LLM_CODE_PREFIX = "OPENAI_";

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

	/** 오류 출처. 표의 source 가 우선이고, 표에 없으면 OPENAI_ 접두로 AI 모델 서버 오류를 알아본다. */
	public static String getSource(String errorCode) {
		if (errorCode != null && errorMessages.containsKey(errorCode)) {
			Object v = errorMessages.get(errorCode).get("source");
			if (v != null && !String.valueOf(v).isEmpty()) {
				return String.valueOf(v);
			}
		}
		if (errorCode != null && errorCode.toUpperCase().startsWith(LLM_CODE_PREFIX)) {
			return SOURCE_LLM_SERVER;
		}
		Object d = defaultErrorMessage.get("source");
		return d != null ? String.valueOf(d) : SOURCE_RUNTIME;
	}

	/** 재시도 가능 여부. JSON 의 boolean 이 Map<String,String> 선언과 달리 Boolean 으로 들어오므로 문자열로 대조한다. */
	public static boolean isRetryable(String errorCode) {
		if (errorCode != null && errorMessages.containsKey(errorCode)) {
			Object v = errorMessages.get(errorCode).get("retryable");
			return v != null && "true".equalsIgnoreCase(String.valueOf(v));
		}
		return false;
	}

	/** ChatContentView 등 UI 계층에서 한 번에 조회할 때 사용. */
	public static ErrorInfo resolve(String errorCode) {
		return new ErrorInfo(getTitle(errorCode), getMessage(errorCode), getSeverity(errorCode),
			getSource(errorCode), isRetryable(errorCode));
	}
}
