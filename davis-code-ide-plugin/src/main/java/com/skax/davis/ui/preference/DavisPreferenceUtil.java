package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class DavisPreferenceUtil {

	private static final Logger logger = LoggerFactory.getLogger(DavisPreferenceUtil.class);
	private static IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();

	/*
	 * Check if DAVIS runtime is configured
	 * @param serverName Server name
	 * @return true if configured, false otherwise
	 */
	public static String getRuntimeUri() {
		return store.getString(DavisPreferenceConstants.DAVIS_RUNTIME_URI);
	}

	public static String getLicenseKey() {
		return store.getString(DavisPreferenceConstants.DAVIS_LICENSE_KEY);
	}
	
//	public static String getApiKey() {
//		return store.getString(DavisPreferenceConstants.DAVIS_API_KEY);
//	}
	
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
	
	public static boolean isDarkTheme() {
		return store.getBoolean(DavisPreferenceConstants.DAVIS_DARK_THEME);
	}
	

}