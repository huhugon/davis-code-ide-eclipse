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

	private StringFieldEditor apiKeyEditor;
	private StringFieldEditor licenseKeyEditor;

	public DavisPreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("Davis Code IDE 설정");
	}

	@Override
	public void createFieldEditors() {
		// Runtime 서비스 URL
		addField(new StringFieldEditor(DavisPreferenceConstants.DAVIS_RUNTIME_URI, "런타임 URL:", getFieldEditorParent()));

		/*
		// LICENSE 키 필드
		licenseKeyEditor = new StringFieldEditor(DavisPreferenceConstants.DAVIS_LICENSE_KEY, "LICENSE 키:", -1,
				StringFieldEditor.VALIDATE_ON_KEY_STROKE, getFieldEditorParent()) {

			@Override
			protected void doFillIntoGrid(Composite parent, int numColumns) {
				super.doFillIntoGrid(parent, numColumns);
				// LICENSE 키를 별표로 마스킹
				getTextControl().setEchoChar('*');
			}
		};
		addField(licenseKeyEditor);
		*/
		
		// API 키 필드
		apiKeyEditor = new StringFieldEditor(DavisPreferenceConstants.DAVIS_API_KEY, "API Key:", -1,
				StringFieldEditor.VALIDATE_ON_KEY_STROKE, getFieldEditorParent()) {

			@Override
			protected void doFillIntoGrid(Composite parent, int numColumns) {
				super.doFillIntoGrid(parent, numColumns);
				// API 키를 별표로 마스킹
				getTextControl().setEchoChar('*');
			}
		};
		addField(apiKeyEditor);

		addSpacing(getFieldEditorParent());

		// Dark Theme 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DAVIS_DARK_THEME,
				"Dark Theme (DAVIS Code 뷰 재실행 필요)",
				getFieldEditorParent()));
		
		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DEBUG_LOG_ENABLED,
				"Debug로그 기록",
				getFieldEditorParent()));
		
		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_IF_LOG_ENABLED,
				"Runtime-I/F로그 기록 (Debug로그 기록이 활성화된 경우만 해당)",
				getFieldEditorParent()));

		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_IF_LOG_SYSOUT_ENABLED,
				"Runtime-I/F로그 기록 (Sysout) - 미사용",
				getFieldEditorParent()));

		// Server session 사용 여부 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.TMP_USE_SERVER_SESSION,
				"[임시] 채팅 히스토리 목록/재연결 기능 (채팅 히스토리 관리 기능이 적용된 Runtime버전 필요)",
				getFieldEditorParent()));

		// Server session 사용 여부 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.TMP_USE_API_KEY,
				"[임시] API KEY 사용 (Auth 적용된 Runtime버전 필요)",
				getFieldEditorParent()));
		
		
		/*

		// 서버 URL 필드
		addField(new StringFieldEditor(DavisPreferenceConstants.DAVIS_SERVER_URL, "서버 URL:",
				getFieldEditorParent()));
		 */
		
	}

	@Override
	public void init(IWorkbench workbench) {
		// 초기화 로직이 필요한 경우 여기에 구현
	}

	/**
	 * Add vertical spacing to the preference page.
	 *
	 * @param parent the parent composite
	 */
	private void addSpacing(Composite parent) {
		Label spacer = new Label(parent, SWT.NONE);
		GridData gd = new GridData();
		gd.horizontalSpan = 2;
		gd.heightHint = 5; // 15 pixels of vertical space
		spacer.setLayoutData(gd);
	}
}