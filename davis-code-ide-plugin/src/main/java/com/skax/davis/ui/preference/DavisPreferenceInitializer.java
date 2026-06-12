package com.skax.davis.ui.preference;

import org.eclipse.core.runtime.preferences.AbstractPreferenceInitializer;
import org.eclipse.jface.preference.IPreferenceStore;

import com.skax.davis.ui.DavisCodeUI;

/**
 * Class used to initialize default preference values.
 */
public class DavisPreferenceInitializer extends AbstractPreferenceInitializer {

	@Override
	public void initializeDefaultPreferences() {
		IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
		store.setDefault(DavisPreferenceConstants.DAVIS_RUNTIME_PORT, "8000");
		// DC-450: 라이선스 키는 OS 보안 저장소(DavisSecureStorageUtil)에서 관리하므로
		// IPreferenceStore 기본값을 두지 않는다. (DAVIS_API_KEY는 본 티켓 범위 외 — 유지)
		store.setDefault(DavisPreferenceConstants.DAVIS_API_KEY, "");
		store.setDefault(DavisPreferenceConstants.ADMIN_BACKEND_URL, "");  // 빈 문자열로 기본값 설정
		store.setDefault(DavisPreferenceConstants.DEBUG_LOG_ENABLED, false);
		store.setDefault(DavisPreferenceConstants.RUNTIME_IF_LOG_ENABLED, false);
		store.setDefault(DavisPreferenceConstants.RUNTIME_IF_LOG_SYSOUT_ENABLED, false);
		store.setDefault(DavisPreferenceConstants.TMP_USE_SERVER_SESSION, true);
		store.setDefault(DavisPreferenceConstants.TMP_USE_API_KEY, true);
		store.setDefault(DavisPreferenceConstants.DAVIS_DARK_THEME, true);
		// STOP_RUNTIME_ON_EXIT 제거됨 - 서브프로세스로 실행되므로 Eclipse 종료 시 항상 함께 종료됨

		// Runtime 업데이트 설정
		store.setDefault(DavisPreferenceConstants.RUNTIME_STABLE_ONLY, true);  // 기본값: stable 버전만
		store.setDefault(DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK, false);  // 기본값: 자동 체크 비활성 (모달 중첩 회피)
		store.setDefault(DavisPreferenceConstants.RUNTIME_SHOW_CONSOLE, false);  // 기본값: 콘솔 숨김

		// 자동 컨텍스트 수집 (기본 활성화)
		store.setDefault(DavisPreferenceConstants.AUTO_CONTEXT_ENABLED, true);

		// Diff Engine & External Runtime
		store.setDefault(DavisPreferenceConstants.DIFF_AUTO_APPLY, false);
		store.setDefault(DavisPreferenceConstants.RUNTIME_EXTERNAL, false);

		// 공지사항 푸시 알림 수신 (기본 활성화)
		store.setDefault(DavisPreferenceConstants.ANNOUNCEMENT_PUSH_ENABLED, true);

		// Personal LLM 설정 (기본 비활성화)
		store.setDefault("personalLlm.enabled", false);
		store.setDefault("personalLlm.provider_type", "");
		store.setDefault("personalLlm.model", "");
		store.setDefault("personalLlm.base_url", "");

		// Personal LLM 정책 (기본 비활성화)
		store.setDefault("llm.policy.enabled", false);
		store.setDefault("llm.policy.allowed_providers", "");
	}
}