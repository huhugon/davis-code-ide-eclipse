package com.skax.davis.ui.preference;

public class DavisPreferenceConstants {
	public static final String DAVIS_SERVER_URL = "davis.server.url";

	public static final String DAVIS_LICENSE_KEY = "davis.license.key";
	public static final String DAVIS_API_KEY = "davis.api.key";
	
	public static final String DEBUG_LOG_ENABLED = "davis.debug.log.enabled";
	public static final String RUNTIME_IF_LOG_ENABLED = "runtime.if.log.enabled";
	public static final String RUNTIME_IF_LOG_SYSOUT_ENABLED = "runtime.if.log.sysout.enabled.20251113";
	
	public static final String TMP_USE_SERVER_SESSION = "davis.use.server.session.20251113";
	public static final String TMP_USE_API_KEY = "tmp.davis.use.api.key.20251113";
	public static final String DAVIS_DARK_THEME = "davis.dark.theme";

	public static final String DAVIS_RUNTIME_PORT = "davis.runtime.port";
	public static final String ADMIN_BACKEND_URL = "admin.backend.url";
	public static final String DEFAULT_ADMIN_BACKEND_URL = "http://10.250.121.100:8080";
	// STOP_RUNTIME_ON_EXIT 제거됨 - 서브프로세스로 실행되므로 Eclipse 종료 시 항상 함께 종료됨

}