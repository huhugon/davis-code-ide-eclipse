package com.skax.davis.ui.preference;

public class DavisPreferenceConstants {
	public static final String DAVIS_SERVER_URL = "davis.server.url";

	public static final String DAVIS_LICENSE_KEY = "davis.license.key";
	public static final String DAVIS_API_KEY = "davis.api.key";
	/** 위젯 식별자 전용 — 값은 IPreferenceStore에 저장되지 않는다({@link WorkspaceScopeFieldEditor} 참고). */
	public static final String DAVIS_LICENSE_KEY_WORKSPACE_SCOPE = "davis.license.key.workspace.scope";
	
	public static final String DEBUG_LOG_ENABLED = "davis.debug.log.enabled";

	public static final String TMP_USE_SERVER_SESSION = "davis.use.server.session.20251113";
	public static final String TMP_USE_API_KEY = "tmp.davis.use.api.key.20251113";
	public static final String DAVIS_DARK_THEME = "davis.dark.theme";

	public static final String DAVIS_RUNTIME_PORT = "davis.runtime.port";
	/**
	 * 포트 모드 "auto" | "fixed" ({@link RuntimePortSetting}). 기본값을 두지 않는다 — 기본값과 같은 값은
	 * 저장소에 남지 않아 "모드 없음(이전 설정)" 과 구분되지 않는다.
	 */
	public static final String DAVIS_RUNTIME_PORT_MODE = "davis.runtime.port.mode";
	public static final String ADMIN_BACKEND_URL = "admin.backend.url";
	public static final String DEFAULT_ADMIN_BACKEND_URL = "";  // 빈 값 = Standalone 모드
	/**
	 * 업데이트 사이트 주소로 서버 주소를 채울지 이 작업 공간에서 이미 판정했는가({@link UpdateSiteServerUrlAutofill}).
	 * 서버 주소 기본값이 빈 문자열이라 사용자가 일부러 비운 값도 저장소에 남지 않는다 — 이 표식이 없으면
	 * "설정된 적 없음" 과 "사용자가 비움" 을 구분하지 못해 비운 값을 다시 채운다.
	 */
	public static final String ADMIN_BACKEND_URL_AUTOFILL_CHECKED = "admin.backend.url.autofill.checked";
	// STOP_RUNTIME_ON_EXIT 제거됨 - 종료 시 정지 여부는 RuntimeManager 가 다른 연결·작업 수로 판정한다 (ADR-063)

	// Runtime 업데이트 설정
	public static final String RUNTIME_STABLE_ONLY = "davis.runtime.stable.only";
	public static final String RUNTIME_AUTO_UPDATE_CHECK = "davis.runtime.auto.update.check";

	// 자동 컨텍스트 수집 (열린 에디터 탭 + 최근 수정 파일)
	public static final String AUTO_CONTEXT_ENABLED = "davis.auto.context.enabled";

	// Diff Engine 설정

	// External Runtime 설정
	public static final String RUNTIME_EXTERNAL = "davis.runtime.external";

	// 공지사항 푸시 알림 수신 여부
	public static final String ANNOUNCEMENT_PUSH_ENABLED = "davis.announcement.push.enabled";

}