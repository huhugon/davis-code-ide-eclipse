package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.skax.davis.ui.DavisCodeUI;

public class DavisPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	private StringFieldEditor licenseKeyEditor;

	public DavisPreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("Davis Code IDE 설정");
	}

	@Override
	public void createFieldEditors() {
		// License 키 필드
		licenseKeyEditor = new StringFieldEditor(DavisPreferenceConstants.DAVIS_LICENSE_KEY, "License Key:", -1,
				StringFieldEditor.VALIDATE_ON_KEY_STROKE, getFieldEditorParent());
		addField(licenseKeyEditor);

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

		// Runtime I/F 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_IF_LOG_ENABLED,
				"Runtime-I/F로그 기록 (Debug로그 기록이 활성화된 경우만 해당)",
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
		return super.performOk();
	}

	private void addSpacing(Composite parent) {
		Label spacer = new Label(parent, SWT.NONE);
		GridData gd = new GridData();
		gd.horizontalSpan = 2;
		gd.heightHint = 5;
		spacer.setLayoutData(gd);
	}
}
