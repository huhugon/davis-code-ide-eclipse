package com.skax.davis.ui.preference;

import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import org.eclipse.jface.dialogs.MessageDialog;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.view.ChatView;

/**
 * Runtime 관련 설정 페이지
 *
 * DAVIS Code > Runtime 하위 페이지로 표시됩니다.
 */
public class DavisRuntimePreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	private StringFieldEditor portEditor;
	private IPropertyChangeListener portChangeListener;

	private String originalAdminUrl;
	private String originalPort;

	public DavisRuntimePreferencePage() {
		super(GRID);
		if (DavisCodeUI.getDefault() != null) {
			setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		}
		setDescription("Runtime 서버 및 업데이트 설정");
	}

	@Override
	public void createFieldEditors() {
		if (getPreferenceStore() == null && DavisCodeUI.getDefault() != null) {
			setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		}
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

		// Runtime 포트 (refreshed when auto-allocated port is persisted)
		portEditor = new StringFieldEditor(
				DavisPreferenceConstants.DAVIS_RUNTIME_PORT,
				"Runtime 포트:",
				parent);
		addField(portEditor);

		try {
			portChangeListener = new IPropertyChangeListener() {
				@Override
				public void propertyChange(PropertyChangeEvent event) {
					if (DavisPreferenceConstants.DAVIS_RUNTIME_PORT.equals(event.getProperty())) {
						Display.getDefault().asyncExec(new Runnable() {
							@Override
							public void run() {
								if (portEditor != null) {
									portEditor.load();
								}
							}
						});
					}
				}
			};
			org.eclipse.jface.preference.IPreferenceStore store = getPreferenceStore();
			if (store != null) {
				store.addPropertyChangeListener(portChangeListener);
			}
		} catch (Throwable t) {
			portChangeListener = null;
		}

		addDescription(parent, "Runtime 서버가 사용할 포트 (기본값: 8000)");

		addSpacing(parent);

		// Diff Engine 설정
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DIFF_AUTO_APPLY,
				"코드 변경 자동 적용 (Ctrl+Z로 되돌리기 가능)",
				parent));

		addDescription(parent, "체크하면 AI 코드 변경이 파일에 즉시 반영됩니다. 해제하면 비교 화면에서 Hunk별로 결정합니다.");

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

		// DC-622: "외부 Runtime 사용" 환경설정 UI 임시 숨김. 기능 자체는 유지하므로 preference key
		// (davis.runtime.external)와 isRuntimeExternal() 호출 경로는 그대로 둔다 (default false).
		// 필요 시 별도 설정 경로로 enable. 부활하려면 아래 블록 주석 해제.
		//
		// addSpacing(parent);
		//
		// Label separator = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
		// GridData sepGd = new GridData(GridData.FILL_HORIZONTAL);
		// sepGd.horizontalSpan = 2;
		// separator.setLayoutData(sepGd);
		//
		// addSpacing(parent);
		//
		// addField(new BooleanFieldEditor(
		//         DavisPreferenceConstants.RUNTIME_EXTERNAL,
		//         "외부 Runtime 사용",
		//         parent));
		//
		// addDescription(parent, "외부에서 실행 중인 Runtime에 직접 접속합니다. (위 포트 번호 사용)");
	}

	@Override
	public void init(IWorkbench workbench) {
		if (getPreferenceStore() != null) {
			originalAdminUrl = getPreferenceStore().getString(DavisPreferenceConstants.ADMIN_BACKEND_URL);
			originalPort = getPreferenceStore().getString(DavisPreferenceConstants.DAVIS_RUNTIME_PORT);
		}
	}

	@Override
	public boolean performOk() {
		// 포트 유효성 검증 (8000~8099)
		if (portEditor != null) {
			String portStr = portEditor.getStringValue().trim();
			try {
				int port = Integer.parseInt(portStr);
				if (port < 8000 || port > 8099) {
					MessageDialog.openError(getShell(), "포트 오류",
						"포트는 8000~8099 범위로 입력해주세요.");
					return false;
				}
			} catch (NumberFormatException e) {
				MessageDialog.openError(getShell(), "포트 오류",
					"포트는 숫자만 입력 가능합니다.");
				return false;
			}
		}

		boolean result = super.performOk();
		if (result && getPreferenceStore() != null) {
			String newAdminUrl = getPreferenceStore().getString(DavisPreferenceConstants.ADMIN_BACKEND_URL);
			String newPort = getPreferenceStore().getString(DavisPreferenceConstants.DAVIS_RUNTIME_PORT);

			boolean adminUrlChanged = originalAdminUrl != null && !originalAdminUrl.equals(newAdminUrl);
			boolean portChanged = originalPort != null && !originalPort.equals(newPort);

			if (adminUrlChanged || portChanged) {
				// 원래 값 갱신 (Apply 후 OK 시 중복 질문 방지)
				originalAdminUrl = newAdminUrl;
				originalPort = newPort;

				final boolean external = DavisPreferenceUtil.isRuntimeExternal();
				final String dialogTitle = external ? "Runtime 재연결" : "Runtime 재시작";
				final String dialogMessage = external
					? "설정이 변경되었습니다. 외부 Runtime에 새 설정으로 다시 연결하시겠습니까?"
					: "설정이 변경되었습니다. Runtime을 재시작하시겠습니까?";

				Display.getDefault().asyncExec(() -> {
					boolean confirmed = MessageDialog.openQuestion(
						Display.getDefault().getActiveShell(),
						dialogTitle,
						dialogMessage);
					if (confirmed) {
						ChatView.restartRuntimeAndReconnect();
					}
				});
			}
		}
		return result;
	}

	@Override
	public void setVisible(boolean visible) {
		super.setVisible(visible);
		// Load port from store only; do not overwrite store with current runtime port,
		// so the user's applied value (e.g. 8001) is preserved and used on next restart.
		if (visible && portEditor != null && getPreferenceStore() != null) {
			portEditor.load();
		}
	}

	@Override
	public void dispose() {
		if (portChangeListener != null && getPreferenceStore() != null) {
			getPreferenceStore().removePropertyChangeListener(portChangeListener);
			portChangeListener = null;
		}
		super.dispose();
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
