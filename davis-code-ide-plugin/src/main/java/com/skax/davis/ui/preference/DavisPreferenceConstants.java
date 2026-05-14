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
	public static final String DEFAULT_ADMIN_BACKEND_URL = "";  // 빈 값 = Standalone 모드
	// STOP_RUNTIME_ON_EXIT 제거됨 - 서브프로세스로 실행되므로 Eclipse 종료 시 항상 함께 종료됨

	// Runtime 콘솔 창 표시 여부 (Windows에서만 유효)
	public static final String RUNTIME_SHOW_CONSOLE = "davis.runtime.show.console";

	// Runtime 업데이트 설정
	public static final String RUNTIME_STABLE_ONLY = "davis.runtime.stable.only";
	public static final String RUNTIME_AUTO_UPDATE_CHECK = "davis.runtime.auto.update.check";

	// 자동 컨텍스트 수집 (열린 에디터 탭 + 최근 수정 파일)
	public static final String AUTO_CONTEXT_ENABLED = "davis.auto.context.enabled";

	// Diff Engine 설정
	public static final String DIFF_AUTO_APPLY = "davis.diff.auto.apply";

	// External Runtime 설정
	public static final String RUNTIME_EXTERNAL = "davis.runtime.external";

	// 공지사항 푸시 알림 수신 여부
	public static final String ANNOUNCEMENT_PUSH_ENABLED = "davis.announcement.push.enabled";

}