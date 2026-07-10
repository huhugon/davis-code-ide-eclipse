package com.skax.davis.ui.preference;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.ScrolledComposite;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.view.ChatView;

public class DavisPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	private StringFieldEditor licenseKeyEditor;
	private StringFieldEditor portEditor;
	private IPropertyChangeListener portChangeListener;

	private String originalAdminUrl;
	private String originalPort;

	/** 사용자 지정 LLM 섹션 (DC-895: 단독 페이지 → 메인 페이지 통합) */
	private PersonalLlmSection personalLlmSection;

	/** 개인 MCP 자격 섹션 (DC-1225) */
	private PersonalMcpSection personalMcpSection;

	public DavisPreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("Davis Code IDE 설정");
	}

	@Override
	protected Control createContents(Composite parent) {
		// 페이지 콘텐츠(특히 개인 MCP처럼 서버 수·자격 필드에 따라 세로로 늘어나는 섹션)가
		// Preferences 창 높이를 넘으면 하단이 잘려 접근 불가능했던 문제 수정 — 전체를
		// ScrolledComposite로 감싸 창이 짧아도 스크롤로 모든 필드에 닿을 수 있게 한다.
		ScrolledComposite scrolled = new ScrolledComposite(parent, SWT.V_SCROLL);
		scrolled.setExpandHorizontal(true);
		scrolled.setExpandVertical(true);

		// FieldEditorPreferencePage가 만든 필드 에디터 컨테이너 아래에 섹션을 붙인다
		Composite fieldEditorParent = (Composite) super.createContents(scrolled);

		personalLlmSection = new PersonalLlmSection(getPreferenceStore());
		Control section = personalLlmSection.create(fieldEditorParent);
		GridData gd = new GridData(SWT.FILL, SWT.TOP, true, false);
		gd.horizontalSpan = ((GridLayout) fieldEditorParent.getLayout()).numColumns;
		section.setLayoutData(gd);

		personalMcpSection = new PersonalMcpSection(getPreferenceStore());
		Control mcpSection = personalMcpSection.create(fieldEditorParent);
		GridData mcpGd = new GridData(SWT.FILL, SWT.TOP, true, false);
		mcpGd.horizontalSpan = ((GridLayout) fieldEditorParent.getLayout()).numColumns;
		mcpSection.setLayoutData(mcpGd);

		scrolled.setContent(fieldEditorParent);
		scrolled.setMinSize(fieldEditorParent.computeSize(SWT.DEFAULT, SWT.DEFAULT));

		return scrolled;
	}

	@Override
	protected void createFieldEditors() {
		Composite parent = getFieldEditorParent();

		// License 키 필드 (DC-450: OS 보안 저장소 백킹 — 평문 .prefs에 저장되지 않음)
		licenseKeyEditor = new SecureLicenseKeyFieldEditor("License Key:", parent);
		addField(licenseKeyEditor);

		addSpacing(parent);

		// Dark Theme 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DAVIS_DARK_THEME,
				"Dark Theme (AXGentic Code 뷰 재실행 필요)",
				parent));

		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.DEBUG_LOG_ENABLED,
				"Debug 로그 기록",
				parent));

		addSpacing(parent);

		// 자동 컨텍스트 수집 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.AUTO_CONTEXT_ENABLED,
				"자동 컨텍스트 수집 (최근 수정 파일을 채팅 컨텍스트에 자동 포함)",
				parent));

		addSpacing(parent);

		// 공지사항 푸시 알림 수신 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.ANNOUNCEMENT_PUSH_ENABLED,
				"공지사항 푸시 알림 수신 (체크 해제 시 공지사항 팝업을 표시하지 않습니다)",
				parent));

		addSpacing(parent);

		// ===== Runtime 설정 =====
		addSectionHeader(parent, "Runtime");

		// Admin Backend URL — 빈 값 허용: 미설정 상태에서도 라이선스 키 등 다른 설정을
		// 저장할 수 있어야 한다 (설치/업데이트 액션이 빈 URL을 별도 안내로 처리)
		StringFieldEditor adminUrlEditor = new StringFieldEditor(
				DavisPreferenceConstants.ADMIN_BACKEND_URL,
				"Admin Backend URL:",
				parent);
		addField(adminUrlEditor);
		addDescription(parent, "Runtime 배포 및 업데이트를 위한 Admin Backend 서버 URL");

		addSpacing(parent);

		// Runtime 포트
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

		addSpacing(parent);

		// "외부 Runtime 사용" 토글 UI는 숨김 상태를 유지한다 (DC-622). 기능 자체는 유지하므로
		// preference key(davis.runtime.external)와 isRuntimeExternal() 호출 경로는 그대로 둔다 (default false).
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

		// 필드 에디터 저장 후 섹션 저장 — 섹션 검증 실패 시 페이지를 닫지 않는다
		boolean fieldsOk = super.performOk();
		boolean ok = fieldsOk;
		if (personalLlmSection != null) {
			ok = personalLlmSection.performOk() && ok;
		}
		if (personalMcpSection != null) {
			ok = personalMcpSection.performOk() && ok;
		}

		// Runtime 설정 변경 시 재시작 확인 — 필드 저장(super.performOk) 결과 기준.
		// 섹션 검증 실패로 페이지가 열려 있어도 Runtime 값은 이미 저장된 상태이기 때문.
		if (fieldsOk && getPreferenceStore() != null) {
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

		return ok;
	}

	@Override
	protected void performDefaults() {
		super.performDefaults();
		if (personalLlmSection != null) {
			personalLlmSection.performDefaults();
		}
		if (personalMcpSection != null) {
			personalMcpSection.performDefaults();
		}
	}

	@Override
	public void setVisible(boolean visible) {
		super.setVisible(visible);
		// 포트는 store 값만 다시 로드한다 — 현재 런타임 포트로 store를 덮어쓰지 않아
		// 사용자가 적용한 값(예: 8001)이 다음 재시작에 그대로 사용된다.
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
		if (personalLlmSection != null) {
			personalLlmSection.dispose();
			personalLlmSection = null;
		}
		if (personalMcpSection != null) {
			personalMcpSection.dispose();
			personalMcpSection = null;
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

	private void addDescription(Composite parent, String text) {
		Label desc = new Label(parent, SWT.WRAP);
		desc.setText(text);
		desc.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
		GridData gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		gd.widthHint = 400;
		desc.setLayoutData(gd);
	}

	private void addSectionHeader(Composite parent, String text) {
		Label separator = new Label(parent, SWT.SEPARATOR | SWT.HORIZONTAL);
		GridData sepGd = new GridData(GridData.FILL_HORIZONTAL);
		sepGd.horizontalSpan = 2;
		separator.setLayoutData(sepGd);

		Label header = new Label(parent, SWT.NONE);
		header.setText(text);
		header.setFont(JFaceResources.getFontRegistry().getBold(JFaceResources.DEFAULT_FONT));
		GridData gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		header.setLayoutData(gd);
	}
}
