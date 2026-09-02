package com.skax.davis.ui.preference;

public class DavisPreferenceConstants {
	public static final String DAVIS_SERVER_URL = "davis.server.url";

	public static final String DAVIS_LICENSE_KEY = "davis.license.key";
	public static final String DAVIS_API_KEY = "davis.api.key";
	
	public static final String DEBUG_LOG_ENABLED = "davis.debug.log.enabled";

	public static final String TMP_USE_SERVER_SESSION = "davis.use.server.session.20251113";
	public static final String TMP_USE_API_KEY = "tmp.davis.use.api.key.20251113";
	public static final String DAVIS_DARK_THEME = "davis.dark.theme";

	public static final String DAVIS_RUNTIME_PORT = "davis.runtime.port";
	public static final String ADMIN_BACKEND_URL = "admin.backend.url";
	public static final String DEFAULT_ADMIN_BACKEND_URL = "";  // 빈 값 = Standalone 모드
	// STOP_RUNTIME_ON_EXIT 제거됨 - 서브프로세스로 실행되므로 Eclipse 종료 시 항상 함께 종료됨

	// Runtime 업데이트 설정
	// RUNTIME_STABLE_ONLY: DC-1558로 설정 UI에서는 내려갔지만 키는 그대로 둔다 —
	// 채널 미설정 상태의 요청이 이 값으로 옛 어휘를 만들고(동작 불변), 채팅 뷰의
	// 업데이트 확인 경로(ChatContentView.RuntimePreferencesBrowserFunction)도 이 값을 읽는다.
	public static final String RUNTIME_STABLE_ONLY = "davis.runtime.stable.only";
	public static final String RUNTIME_AUTO_UPDATE_CHECK = "davis.runtime.auto.update.check";

	/**
	 * 업데이트 채널 (DC-1558). Admin 서버별로 갈라 담는 JSON 객체 문자열.
	 * 예: {@code {"http://dev-server:8001":"dev"}}. 빈 값 = 아직 고르지 않음.
	 */
	public static final String RUNTIME_UPDATE_CHANNEL = "davis.runtime.update.channel";

	// 자동 컨텍스트 수집 (열린 에디터 탭 + 최근 수정 파일)
	public static final String AUTO_CONTEXT_ENABLED = "davis.auto.context.enabled";

	// Diff Engine 설정
	public static final String DIFF_AUTO_APPLY = "davis.diff.auto.apply";

	// External Runtime 설정
	public static final String RUNTIME_EXTERNAL = "davis.runtime.external";

	// 공지사항 푸시 알림 수신 여부
	public static final String ANNOUNCEMENT_PUSH_ENABLED = "davis.announcement.push.enabled";

}