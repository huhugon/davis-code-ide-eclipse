package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class DavisPreferenceUtil {

	private static final Logger logger = LoggerFactory.getLogger(DavisPreferenceUtil.class);
	private static final String SYSTEM_PROPERTY_PORT = "davis.runtime.port";
	private static final String ENV_RUNTIME_PORT = "DAVIS_RUNTIME_PORT";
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
	 * Runtime 포트. 우선순위: eclipse.ini(-Ddavis.runtime.port) > env(DAVIS_RUNTIME_PORT) > 저장된 설정 > 기본값(8000).
	 * 자동 모드면 선호 포트 8000 이고, 실제 포트는 시작 시 달라질 수 있다 — 고른 포트는 저장하지 않는다.
	 */
	public static int getRuntimePort() {
		return getRuntimePortSetting().getPort();
	}

	/** 포트가 고정 모드인가 — 고정이면 충돌 시 다른 포트로 바꾸지 않고 중단한다. */
	public static boolean isRuntimePortFixed() {
		return getRuntimePortSetting().isFixed();
	}

	/** 포트와 포트 모드 판정 — {@link RuntimePortSetting}. */
	public static RuntimePortSetting getRuntimePortSetting() {
		RuntimePortSetting setting = resolvePortSetting(System.getProperty(SYSTEM_PROPERTY_PORT), System.getenv(ENV_RUNTIME_PORT));
		logger.debug("Runtime port resolved: {} ({}, source={})", setting.getPort(),
				setting.isFixed() ? RuntimePortSetting.MODE_FIXED : RuntimePortSetting.MODE_AUTO, setting.getSource());
		return setting;
	}

	/** 저장된 설정만으로 판정한 포트 모드 — 설정 화면 표시용(-D·환경 변수 지정은 제외). */
	public static boolean isStoredRuntimePortFixed() {
		return resolvePortSetting(null, null).isFixed();
	}

	private static RuntimePortSetting resolvePortSetting(String sysProp, String env) {
		IPreferenceStore s = getStore();
		// 기본값(8000)과 같은 값은 저장소에 키가 남지 않는다 — 저장된 값만 넘긴다
		String storedPort = s.isDefault(DavisPreferenceConstants.DAVIS_RUNTIME_PORT)
				? null : s.getString(DavisPreferenceConstants.DAVIS_RUNTIME_PORT);
		return RuntimePortSetting.resolve(sysProp, env,
				s.getString(DavisPreferenceConstants.DAVIS_RUNTIME_PORT_MODE), storedPort);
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

	// isStopRuntimeOnExit() 제거됨 - 종료 시 정지 여부는 RuntimeManager 가 다른 연결·작업 수로 판정한다 (ADR-063)

	/**
	 * Check if only stable versions should be downloaded
	 * @return true if stable only, false for all versions including pre-release (default: true)
	 */
	public static boolean isRuntimeStableOnly() {
		return getStore().getBoolean(DavisPreferenceConstants.RUNTIME_STABLE_ONLY);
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
