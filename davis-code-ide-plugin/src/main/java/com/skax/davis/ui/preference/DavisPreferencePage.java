package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.skax.davis.ui.DavisCodeUI;

public class DavisPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	private StringFieldEditor licenseKeyEditor;

	/** 사용자 지정 LLM 섹션 (DC-895: 단독 페이지 → 메인 페이지 통합) */
	private PersonalLlmSection personalLlmSection;

	public DavisPreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("Davis Code IDE 설정");
	}

	@Override
	protected Control createContents(Composite parent) {
		// FieldEditorPreferencePage가 만든 필드 에디터 컨테이너 아래에 섹션을 붙인다
		Composite fieldEditorParent = (Composite) super.createContents(parent);

		personalLlmSection = new PersonalLlmSection(getPreferenceStore());
		Control section = personalLlmSection.create(fieldEditorParent);
		GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
		gd.horizontalSpan = ((GridLayout) fieldEditorParent.getLayout()).numColumns;
		section.setLayoutData(gd);

		return fieldEditorParent;
	}

	@Override
	public void createFieldEditors() {
		// License 키 필드 (DC-450: OS 보안 저장소 백킹 — 평문 .prefs에 저장되지 않음)
		licenseKeyEditor = new SecureLicenseKeyFieldEditor("License Key:", getFieldEditorParent());
		addField(licenseKeyEditor);

		addSpacing(getFieldEditorParent());

		// 채팅 패널 타이틀 (사용자 지정, 비우면 '채팅' — DC-1043)
		addField(new StringFieldEditor(
				DavisPreferenceConstants.CHAT_TITLE,
				"채팅 패널 타이틀 (비우면 기본값 '채팅'):",
				getFieldEditorParent()));

		addSpacing(getFieldEditorParent());

		// Dark Theme 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DAVIS_DARK_THEME,
				"Dark Theme (AXGentic Code 뷰 재실행 필요)",
				getFieldEditorParent()));

		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DEBUG_LOG_ENABLED,
				"Debug로그 기록",
				getFieldEditorParent()));

		addSpacing(getFieldEditorParent());

		// 자동 컨텍스트 수집 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.AUTO_CONTEXT_ENABLED,
				"자동 컨텍스트 수집 (최근 수정 파일을 채팅 컨텍스트에 자동 포함)",
				getFieldEditorParent()));

		addSpacing(getFieldEditorParent());

		// 공지사항 푸시 알림 수신 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.ANNOUNCEMENT_PUSH_ENABLED,
				"공지사항 푸시 알림 수신 (체크 해제 시 공지사항 팝업을 표시하지 않습니다)",
				getFieldEditorParent()));

		addSpacing(getFieldEditorParent());
	}

	@Override
	public void init(IWorkbench workbench) {
	}

	@Override
	public boolean performOk() {
		// 필드 에디터 저장 후 섹션 저장 — 섹션 검증 실패 시 페이지를 닫지 않는다
		boolean ok = super.performOk();
		if (personalLlmSection != null) {
			ok = personalLlmSection.performOk() && ok;
		}
		return ok;
	}

	@Override
	protected void performDefaults() {
		super.performDefaults();
		if (personalLlmSection != null) {
			personalLlmSection.performDefaults();
		}
	}

	@Override
	public void dispose() {
		if (personalLlmSection != null) {
			personalLlmSection.dispose();
			personalLlmSection = null;
		}
		super.dispose();
	}

	private void addSpacing(Composite parent) {
		Label spacer = new Label(parent, SWT.NONE);
		GridData gd = new GridData();
		gd.horizontalSpan = 2;
		gd.heightHint = 5;
		spacer.setLayoutData(gd);
	}
}
