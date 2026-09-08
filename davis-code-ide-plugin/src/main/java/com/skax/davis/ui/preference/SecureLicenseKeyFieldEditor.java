package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.swt.widgets.Composite;

/**
 * 라이선스 키 입력 필드 에디터 (DC-450).
 *
 * <p>JFace {@link StringFieldEditor}의 Text 위젯 UI는 재사용하되, 값의 로드/저장은
 * IPreferenceStore(평문 .prefs) 대신 {@link DavisSecureStorageUtil}(OS 보안 저장소)로
 * 우회한다. 따라서 라이선스 키는 평문 preference 파일에 절대 기록되지 않는다.
 *
 * <p>저장 시 키가 실제로 변경된 경우에만 {@code DAVIS_LICENSE_KEY} property change
 * 시그널을 IPreferenceStore에 발사한다. 보안 저장소는 변경 이벤트를 발생시키지 않으므로,
 * 기존 {@code ChatWebSocketManager}의 "키 변경 → 세션 리셋 + 재연결" 동작을
 * 무수정으로 유지하기 위한 parity 장치다 (값 자체는 영구 저장되지 않음).
 *
 * <p><b>스코프 인식 저장(DC-1628)</b>: {@code doStore()}는 항상 전역 노드가 아니라
 * {@link DavisSecureStorageUtil#isWorkspaceScoped()}가 가리키는 현재 스코프에 저장한다.
 * {@code DavisPreferencePage}에서 {@code WorkspaceScopeFieldEditor}가 이 필드보다 먼저
 * {@code doStore()}되므로(순서 제약, 클래스 문서 참고), 이 시점의 {@code isWorkspaceScoped()}는
 * 이번 Apply에서 사용자가 고른 최종 스코프를 정확히 반영한다. 이걸 빼먹으면 체크박스를 켜고
 * 새 키를 입력해도 실제 값은 전역 노드에 저장돼, 워크스페이스 스코프가 사실상 동작하지 않는다
 * (실기기 검증 중 발견 — 두 창 모두 체크박스를 켰는데도 전역 파일을 공유해 Secure Storage
 * 충돌 다이얼로그가 뜨는 원인이었다).
 */
public class SecureLicenseKeyFieldEditor extends StringFieldEditor {

	public SecureLicenseKeyFieldEditor(String labelText, Composite parent) {
		super(DavisPreferenceConstants.DAVIS_LICENSE_KEY, labelText, parent);
	}

	@Override
	protected void doLoad() {
		if (getTextControl() != null) {
			String value = DavisSecureStorageUtil.getLicenseKey();
			getTextControl().setText(value);
			// 초기 로드 시 변경 감지를 위해 valueChanged 호출
			valueChanged();
		}
	}

	@Override
	protected void doLoadDefault() {
		if (getTextControl() != null) {
			getTextControl().setText("");
		}
		valueChanged();
	}

	@Override
	protected void doStore() {
		String newValue = getStringValue();
		String oldValue = DavisSecureStorageUtil.getLicenseKey();
		if (newValue.equals(oldValue)) {
			return; // 변경 없음
		}
		DavisSecureStorageUtil.setLicenseKey(newValue, DavisSecureStorageUtil.isWorkspaceScoped());
		// 시그널 발사 → ChatWebSocketManager 재연결 parity (값은 영구 저장 안 됨)
		getPreferenceStore().firePropertyChangeEvent(
				DavisPreferenceConstants.DAVIS_LICENSE_KEY, oldValue, newValue);
	}
}
