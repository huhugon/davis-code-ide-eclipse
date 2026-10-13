package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;

/**
 * "이 워크스페이스에만 적용" 체크박스 — 라이선스 키 저장 스코프 전환 (DC-1628).
 *
 * <p>JFace {@link BooleanFieldEditor}의 체크박스 UI는 재사용하되, 값의 로드/저장은
 * {@link DavisSecureStorageUtil}을 직접 다뤄 {@code IPreferenceStore}를 우회한다 — 스코프
 * 상태는 별도 preference로 저장하지 않고, "워크스페이스 전용 노드에 값이 있는지"로 파생시킨다
 * ({@link SecureLicenseKeyFieldEditor}와 동일한 우회 패턴).
 *
 * <p><b>필드 등록 순서 제약</b>: {@code DavisPreferencePage#createFieldEditors()}에서 이 필드는
 * {@code licenseKeyEditor}보다 <b>먼저</b> {@code addField()}되어야 한다.
 * {@code FieldEditorPreferencePage#performOk()}는 등록 순서대로 각 필드의 {@code doStore()}를
 * 호출하는데, 이 필드가 스코프를 먼저 옮겨야 그 뒤에 실행되는 라이선스 키 필드의 "현재 노드 값과
 * 비교해 저장" 로직이 올바른 노드를 기준으로 동작한다.
 */
public class WorkspaceScopeFieldEditor extends BooleanFieldEditor {

	private final Composite editorParent;

	public WorkspaceScopeFieldEditor(String name, String labelText, Composite parent) {
		super(name, labelText, parent);
		this.editorParent = parent;
	}

	/** {@link BooleanFieldEditor#checkBox}는 private라 직접 접근 불가 — 부모를 통해 재조회한다. */
	private Button checkbox() {
		return getChangeControl(editorParent);
	}

	@Override
	protected void doLoad() {
		Button box = checkbox();
		if (box != null) {
			box.setSelection(DavisSecureStorageUtil.isWorkspaceScoped());
		}
	}

	@Override
	protected void doLoadDefault() {
		Button box = checkbox();
		if (box != null) {
			box.setSelection(false);
		}
	}

	@Override
	protected void doStore() {
		Button box = checkbox();
		if (box == null) {
			return;
		}
		boolean newScope = box.getSelection();
		boolean oldScope = DavisSecureStorageUtil.isWorkspaceScoped();
		if (newScope == oldScope) {
			return; // 변경 없음
		}
		String currentValue = DavisSecureStorageUtil.getLicenseKey();
		if (newScope) {
			DavisSecureStorageUtil.setLicenseKey(currentValue, true);
		} else {
			DavisSecureStorageUtil.setLicenseKey(currentValue, false);
			DavisSecureStorageUtil.clearWorkspaceLicenseKey();
		}
		// 시그널 발사 → ChatWebSocketManager 재연결 parity (SecureLicenseKeyFieldEditor와 동일 목적).
		// 텍스트 값 자체는 안 바뀌었을 수 있지만, 스코프가 바뀌면 "이 창이 인증에 쓰는 실제 값의
		// 출처"가 바뀐 것이므로 재연결을 태워야 한다.
		getPreferenceStore().firePropertyChangeEvent(
				DavisPreferenceConstants.DAVIS_LICENSE_KEY, currentValue, currentValue);
	}
}
