package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.runtime.update.UpdateChannelStore;
import com.skax.davis.runtime.update.UpdateChannels;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class DavisPreferenceUtil {

	private static final Logger logger = LoggerFactory.getLogger(DavisPreferenceUtil.class);
	private static final String SYSTEM_PROPERTY_PORT = "davis.runtime.port";
	private static final String ENV_RUNTIME_PORT = "DAVIS_RUNTIME_PORT";
	private static final int DEFAULT_RUNTIME_PORT = 8000;
	private static final String SYSTEM_PROPERTY_RUNTIME_EXTERNAL = "davis.runtime.external";
	private static final String ENV_RUNTIME_EXTERNAL = "DAVIS_RUNTIME_EXTERNAL";

	// Lazy initialization to ensure DavisCodeUI is ready
	private static IPreferenceStore store;

	private static IPreferenceStore getStore() {
		if (store == null) {
			store = DavisCodeUI.getDefault().getPreferenceStore();
		}
		return store;
	}

	/**
	 * Resolve runtime port.
	 * Priority: eclipse.ini(-Ddavis.runtime.port) > env(DAVIS_RUNTIME_PORT) > preference store > default(8000)
	 * Preference store is updated when auto-selected port is used (findFreePort), so UI and next session use the same port.
	 */
	public static int getRuntimePort() {
		String portStr = System.getProperty(SYSTEM_PROPERTY_PORT);
		String source = "system property";

		if (portStr == null || portStr.isBlank()) {
			portStr = System.getenv(ENV_RUNTIME_PORT);
			source = "environment variable";
		}

		if (portStr == null || portStr.isBlank()) {
			String pref = getStore().getString(DavisPreferenceConstants.DAVIS_RUNTIME_PORT);
			if (pref != null && !pref.isBlank()) {
				portStr = pref.trim();
				source = "preference store";
			}
		}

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

	/**
	 * Persist runtime port to preference store (e.g. when auto-selected via findFreePort).
	 * Ensures UI and next session use the same port.
	 */
	public static void setRuntimePort(int port) {
		getStore().setValue(DavisPreferenceConstants.DAVIS_RUNTIME_PORT, String.valueOf(port));
	}

	public static String getLicenseKey() {
		// DC-450: 라이선스 키는 OS 보안 저장소에서 조회 (평문 .prefs → secure storage 이전)
		return DavisSecureStorageUtil.getLicenseKey();
	}

	public static String getApiKey() {
		return getStore().getString(DavisPreferenceConstants.DAVIS_API_KEY);
	}

	public static boolean isDebugLogEnabled() {
		return getStore().getBoolean(DavisPreferenceConstants.DEBUG_LOG_ENABLED);
	}

	/**
	 * Check if server-side chat session management is enabled
	 * @return true if server session is enabled, false otherwise (default: false)
	 */
	public static boolean isUseServerSession() {
		return getStore().getBoolean(DavisPreferenceConstants.TMP_USE_SERVER_SESSION);
	}


	/**
	 * Check if use of api key is enabled
	 * @return true if use api key is enabled, false otherwise (default: false)
	 */
	public static boolean isTmpUseApiKey() {
		return getStore().getBoolean(DavisPreferenceConstants.TMP_USE_API_KEY);
	}

	/**
	 * Check if use of license key is enabled (alias for isTmpUseApiKey)
	 * @return true if use license key is enabled, false otherwise (default: false)
	 */
	public static boolean isTmpUseLicenseKey() {
		return isTmpUseApiKey();
	}

	public static boolean isDarkTheme() {
		return getStore().getBoolean(DavisPreferenceConstants.DAVIS_DARK_THEME);
	}

	/**
	 * Get Admin Backend URL from preference store (사용자가 실제로 설정한 값만 반환)
	 * @return Admin Backend URL or null if not set
	 */
	public static String getAdminBackendUrl() {
		// 기본값과 다른 경우에만 사용자가 설정한 것으로 간주
		String url = getStore().getString(DavisPreferenceConstants.ADMIN_BACKEND_URL);
		String defaultValue = getStore().getDefaultString(DavisPreferenceConstants.ADMIN_BACKEND_URL);

		// 기본값과 같거나 빈 문자열이면 설정되지 않은 것으로 간주
		if (url == null || url.isBlank() || url.equals(defaultValue)) {
			return null;
		}

		return url.trim();
	}

	// isStopRuntimeOnExit() 제거됨 - 서브프로세스로 실행되므로 Eclipse 종료 시 항상 함께 종료됨

	/**
	 * Check if only stable versions should be downloaded
	 * @return true if stable only, false for all versions including pre-release (default: true)
	 */
	public static boolean isRuntimeStableOnly() {
		return getStore().getBoolean(DavisPreferenceConstants.RUNTIME_STABLE_ONLY);
	}

	/**
	 * DC-1558: 지금 붙어 있는 Admin 서버에 대해 사용자가 고른 업데이트 채널.
	 *
	 * <p>채널은 서버에 매인 값이라 Admin URL별로 갈라 담는다. 처음 가보는 서버는
	 * 미설정이므로 null이 되고, 호출자는 옛 어휘로 요청해 서버가 번역하게 둔다.
	 *
	 * @return 고른 채널, 아직 고르지 않았으면 null
	 */
	public static String getUpdateChannel() {
		return UpdateChannelStore.read(getUpdateChannelRaw(), getAdminBackendUrl());
	}

	/**
	 * DC-1558: Runtime 업데이트 요청에 실을 채널 값.
	 *
	 * <p>아직 고르지 않았으면 옛 어휘({@code stable}/{@code dev})를 그대로 돌려준다 —
	 * 이 기능 도입 이전과 완전히 같은 요청이 나가고, 번역은 서버가 한다.
	 */
	public static String getRuntimeUpdateChannel() {
		String channel = getUpdateChannel();
		if (channel != null) {
			return channel;
		}
		return UpdateChannels.legacyRuntimeToken(isRuntimeStableOnly());
	}

	/** DC-1558: 서버별 채널 맵 원본 문자열 (설정 화면 저장 경로 전용). */
	public static String getUpdateChannelRaw() {
		return getStore().getString(DavisPreferenceConstants.RUNTIME_UPDATE_CHANNEL);
	}

	/** DC-1558: 서버별 채널 맵 원본 문자열 저장 (설정 화면 저장 경로 전용). */
	public static void setUpdateChannelRaw(String value) {
		getStore().setValue(DavisPreferenceConstants.RUNTIME_UPDATE_CHANNEL, value == null ? "" : value);
	}

	/**
	 * Check if auto update check is enabled on startup
	 * @return true if auto update check is enabled (default: true)
	 */
	public static boolean isRuntimeAutoUpdateCheck() {
		return getStore().getBoolean(DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK);
	}

	/**
	 * Check if auto context collection is enabled
	 * When enabled, recently modified files are automatically included in chat context
	 * @return true if auto context is enabled (default: true)
	 */
	public static boolean isAutoContextEnabled() {
		return getStore().getBoolean(DavisPreferenceConstants.AUTO_CONTEXT_ENABLED);
	}

	/**
	 * Check if auto-apply mode is enabled for Diff Engine
	 * @return true if changes should be auto-applied, false for Compare view (default: false)
	 */
	public static boolean isDiffAutoApply() {
		return getStore().getBoolean(DavisPreferenceConstants.DIFF_AUTO_APPLY);
	}

	/**
	 * Check if external Runtime mode is enabled.
	 * Priority: eclipse.ini(-Ddavis.runtime.external) > env(DAVIS_RUNTIME_EXTERNAL) > preference store > default(false)
	 *
	 * 일반 사용자 UI 노출은 의도적으로 차단되어 있으나 (DC-622/DCI-674), 내부 인력이
	 * 디버깅·설치 점검 시 임시로 외부 Runtime에 연결해야 하는 경우를 위해 시스템 프로퍼티와
	 * 환경 변수로 override 가능하다. preference store는 영구 적용용.
	 *
	 * @return true if using external Runtime, false for internal (default: false)
	 */
	public static boolean isRuntimeExternal() {
		String sys = System.getProperty(SYSTEM_PROPERTY_RUNTIME_EXTERNAL);
		if (sys != null && !sys.isBlank()) {
			return Boolean.parseBoolean(sys.trim());
		}
		String env = System.getenv(ENV_RUNTIME_EXTERNAL);
		if (env != null && !env.isBlank()) {
			return Boolean.parseBoolean(env.trim());
		}
		return getStore().getBoolean(DavisPreferenceConstants.RUNTIME_EXTERNAL);
	}

	/**
	 * Check if announcement push notifications are enabled
	 * @return true if announcement popups should be shown (default: true)
	 */
	public static boolean isAnnouncementPushEnabled() {
		return getStore().getBoolean(DavisPreferenceConstants.ANNOUNCEMENT_PUSH_ENABLED);
	}

}
