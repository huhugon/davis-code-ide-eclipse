package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class DavisPreferenceUtil {

	private static final Logger logger = LoggerFactory.getLogger(DavisPreferenceUtil.class);
	private static final String SYSTEM_PROPERTY_PORT = "davis.runtime.port";
	private static final String ENV_RUNTIME_PORT = "DAVIS_RUNTIME_PORT";
	private static final int DEFAULT_RUNTIME_PORT = 8000;

	private static IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();

	/**
	 * Resolve runtime port.
	 * Priority: eclipse.ini(-Ddavis.runtime.port) > env(DAVIS_RUNTIME_PORT) > default(8000)
	 * Note: Legacy preference store is no longer used
	 */
	public static int getRuntimePort() {
		String portStr = System.getProperty(SYSTEM_PROPERTY_PORT);
		String source = "system property";

		if (portStr == null || portStr.isBlank()) {
			portStr = System.getenv(ENV_RUNTIME_PORT);
			source = "environment variable";
		}

		// Legacy preference store 읽기 제거됨
		// 기존에 저장된 preference 값은 무시됨

		if (portStr == null || portStr.isBlank()) {
			logger.debug("Using default runtime port {}", DEFAULT_RUNTIME_PORT);
			return DEFAULT_RUNTIME_PORT;
		}

		try {
			int port = Integer.parseInt(portStr.trim());
			logger.debug("Runtime port resolved from {}: {}", source, port);
			return port;
		} catch (NumberFormatException e) {
			logger.warn("Invalid runtime port value '{}' from {}, falling back to {}", portStr, source, DEFAULT_RUNTIME_PORT);
			return DEFAULT_RUNTIME_PORT;
		}
	}

	public static String getLicenseKey() {
		return store.getString(DavisPreferenceConstants.DAVIS_LICENSE_KEY);
	}
	
	public static String getApiKey() {
		return store.getString(DavisPreferenceConstants.DAVIS_API_KEY);
	}
	
	public static boolean isDebugLogEnabled() {
		return store.getBoolean(DavisPreferenceConstants.DEBUG_LOG_ENABLED);
	}

	public static boolean isRuntimeIfLogEnabled() {
		return store.getBoolean(DavisPreferenceConstants.RUNTIME_IF_LOG_ENABLED);
	}
	
	public static boolean isRuntimeIfLogSysoutEnabled() {
		return store.getBoolean(DavisPreferenceConstants.RUNTIME_IF_LOG_SYSOUT_ENABLED);
	}

	/**
	 * Check if server-side chat session management is enabled
	 * @return true if server session is enabled, false otherwise (default: false)
	 */
	public static boolean isUseServerSession() {
		return store.getBoolean(DavisPreferenceConstants.TMP_USE_SERVER_SESSION);
	}
	
	
	/**
	 * Check if use of api key is enabled
	 * @return true if use api key is enabled, false otherwise (default: false)
	 */
	public static boolean isTmpUseApiKey() {
		return store.getBoolean(DavisPreferenceConstants.TMP_USE_API_KEY);
	}

	/**
	 * Check if use of license key is enabled (alias for isTmpUseApiKey)
	 * @return true if use license key is enabled, false otherwise (default: false)
	 */
	public static boolean isTmpUseLicenseKey() {
		return isTmpUseApiKey();
	}
	
	public static boolean isDarkTheme() {
		return store.getBoolean(DavisPreferenceConstants.DAVIS_DARK_THEME);
	}

	/**
	 * Get Admin Backend URL from preference store (사용자가 실제로 설정한 값만 반환)
	 * @return Admin Backend URL or null if not set
	 */
	public static String getAdminBackendUrl() {
		// 기본값과 다른 경우에만 사용자가 설정한 것으로 간주
		String url = store.getString(DavisPreferenceConstants.ADMIN_BACKEND_URL);
		String defaultValue = store.getDefaultString(DavisPreferenceConstants.ADMIN_BACKEND_URL);

		// 기본값과 같거나 빈 문자열이면 설정되지 않은 것으로 간주
		if (url == null || url.isBlank() || url.equals(defaultValue)) {
			return null;
		}

		return url.trim();
	}

	/**
	 * Check if Runtime should be stopped when Eclipse exits
	 * @return true if Runtime should be stopped on exit (default: true)
	 */
	public static boolean isStopRuntimeOnExit() {
		return store.getBoolean(DavisPreferenceConstants.STOP_RUNTIME_ON_EXIT);
	}

}