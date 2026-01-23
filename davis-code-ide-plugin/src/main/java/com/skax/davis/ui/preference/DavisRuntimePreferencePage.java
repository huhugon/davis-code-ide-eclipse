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

/**
 * Runtime 관련 설정 페이지
 *
 * DAVIS Code > Runtime 하위 페이지로 표시됩니다.
 */
public class DavisRuntimePreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	public DavisRuntimePreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("Runtime 서버 및 업데이트 설정");
	}

	@Override
	public void createFieldEditors() {
		Composite parent = getFieldEditorParent();

		// Admin Backend URL
		StringFieldEditor adminUrlEditor = new StringFieldEditor(
				DavisPreferenceConstants.ADMIN_BACKEND_URL,
				"Admin Backend URL:",
				parent);
		adminUrlEditor.setEmptyStringAllowed(false);
		addField(adminUrlEditor);

		addDescription(parent, "Runtime 배포 및 업데이트를 위한 Admin Backend 서버 URL");

		addSpacing(parent);

		// Runtime 포트
		StringFieldEditor portEditor = new StringFieldEditor(
				DavisPreferenceConstants.DAVIS_RUNTIME_PORT,
				"Runtime 포트:",
				parent);
		addField(portEditor);

		addDescription(parent, "Runtime 서버가 사용할 포트 (기본값: 8000)");

		addSpacing(parent);

		// Stable 버전만 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_STABLE_ONLY,
				"Stable 버전만 업데이트",
				parent));

		addDescription(parent, "체크하면 안정화된 버전만 업데이트합니다. 해제하면 최신 버전(테스트 포함)을 받습니다.");

		addSpacing(parent);

		// 자동 업데이트 체크
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK,
				"시작 시 자동 업데이트 확인",
				parent));

		addDescription(parent, "Eclipse 시작 시 Runtime 업데이트를 자동으로 확인합니다.");

		addSpacing(parent);

		// Runtime 콘솔 표시 (Windows만)
		if (System.getProperty("os.name").toLowerCase().contains("win")) {
			addField(new BooleanFieldEditor(
					DavisPreferenceConstants.RUNTIME_SHOW_CONSOLE,
					"Runtime 콘솔 창 표시 (Windows)",
					parent));

			addDescription(parent, "디버깅용으로 Runtime 콘솔 창을 표시합니다.");
		}
	}

	@Override
	public void init(IWorkbench workbench) {
	}

	private void addSpacing(Composite parent) {
		Label spacer = new Label(parent, SWT.NONE);
		GridData gd = new GridData();
		gd.horizontalSpan = 2;
		gd.heightHint = 10;
		spacer.setLayoutData(gd);
	}

	private void addDescription(Composite parent, String text) {
		Label desc = new Label(parent, SWT.WRAP);
		desc.setText(text);
		desc.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
		GridData gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		gd.widthHint = 400;
		desc.setLayoutData(gd);
	}
}
