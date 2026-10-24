package com.skax.davis.ui.preference;

import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.update.VersionLabels;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.view.ChatView;

public class DavisPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	private StringFieldEditor licenseKeyEditor;
	private WorkspaceScopeFieldEditor workspaceScopeEditor;
	private StringFieldEditor adminUrlEditor;
	private StringFieldEditor portEditor;
	/** 포트 고정 여부 — 모드는 DAVIS_RUNTIME_PORT_MODE 에 "auto"/"fixed" 로 저장한다(RuntimePortSetting). */
	private Button portFixedCheck;
	private IPropertyChangeListener portChangeListener;

	private String originalAdminUrl;
	private String originalPort;
	private boolean originalPortFixed;

	/** 사용자 지정 LLM 섹션 (DC-895: 단독 페이지 → 메인 페이지 통합) */
	private PersonalLlmSection personalLlmSection;

	/** 개인 MCP 자격 섹션 (DC-1225) */
	private PersonalMcpSection personalMcpSection;

	/** 이 PC에 저장된 도구 허용 설정 조회·해제 섹션 (DC-1502) */
	private PersonalToolPermissionSection personalToolPermissionSection;

	public DavisPreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("AXGentic Code IDE 설정");
	}

	@Override
	protected Control createContents(Composite parent) {
		// Eclipse preference dialog가 제공하는 바깥쪽 스크롤 영역을 사용한다.
		// 페이지 내부에 별도 스크롤 영역을 만들면 동적 섹션을 펼칠 때 스크롤바가 중복된다.
		// FieldEditorPreferencePage가 만든 필드 에디터 컨테이너 아래에 섹션을 붙인다
		Composite fieldEditorParent = (Composite) super.createContents(parent);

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

		personalToolPermissionSection = new PersonalToolPermissionSection();
		Control toolPermissionSection = personalToolPermissionSection.create(fieldEditorParent);
		GridData toolPermissionGd = new GridData(SWT.FILL, SWT.TOP, true, false);
		toolPermissionGd.horizontalSpan = ((GridLayout) fieldEditorParent.getLayout()).numColumns;
		toolPermissionSection.setLayoutData(toolPermissionGd);

		return fieldEditorParent;
	}

	@Override
	protected void createFieldEditors() {
		Composite parent = getFieldEditorParent();

		// 워크스페이스 스코프 체크박스 (DC-1628) — licenseKeyEditor보다 반드시 먼저 addField 한다.
		// WorkspaceScopeFieldEditor 클래스 주석의 "필드 등록 순서 제약" 참고.
		workspaceScopeEditor = new WorkspaceScopeFieldEditor(
				DavisPreferenceConstants.DAVIS_LICENSE_KEY_WORKSPACE_SCOPE,
				"이 워크스페이스에만 적용",
				parent);
		workspaceScopeEditor.setEnabled(DavisSecureStorageUtil.hasWorkspace(), parent);
		addField(workspaceScopeEditor);
		addDescription(parent, "체크하면 이 워크스페이스를 열 때만 이 라이선스 키를 사용합니다. 다른 워크스페이스에는 영향을 주지 않습니다.");

		addSpacing(parent);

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
		adminUrlEditor = new StringFieldEditor(
				DavisPreferenceConstants.ADMIN_BACKEND_URL,
				"Admin Backend URL:",
				parent);
		addField(adminUrlEditor);
		addDescription(parent, VersionLabels.ADMIN_URL_DESCRIPTION);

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

		// 포트 고정 — 체크하면 위 포트만 쓰고, 사용 중이면 다른 포트로 바꾸지 않고 충돌을 알린다.
		// 해제하면 8000 을 먼저 쓰고 사용 중이면 빈 포트를 자동으로 고른다(고른 포트는 저장하지 않는다).
		portFixedCheck = new Button(parent, SWT.CHECK);
		portFixedCheck.setText("포트 고정");
		GridData fixedGd = new GridData();
		fixedGd.horizontalSpan = 2;
		portFixedCheck.setLayoutData(fixedGd);
		portFixedCheck.setSelection(originalPortFixed);
		// 포트를 직접 입력하면 고정으로 본다
		portEditor.getTextControl(parent).addModifyListener(e -> {
			if (portFixedCheck != null && !portFixedCheck.isDisposed()
					&& !portEditor.getStringValue().trim().equals(originalPort)) {
				portFixedCheck.setSelection(true);
			}
		});

		addDescription(parent, "포트 고정을 체크하면 입력한 포트만 사용하고, 사용 중이면 시작하지 않고 알립니다. "
				+ "해제하면 8000을 우선 사용하고 사용 중이면 빈 포트를 자동으로 고릅니다.");

		addSpacing(parent);

		// DC-1388: 코드 변경은 항상 즉시 반영(turn 단위 즉시쓰기, ADR-052)되므로 자동 적용 토글 UI 없음.
		// DC-1385: V1 ChangeSet/hunk 경로 제거와 함께 DIFF_AUTO_APPLY preference 도 폐기됨.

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

		addDescription(parent, VersionLabels.AUTO_UPDATE_DESCRIPTION);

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
		// 저장된 모드(모드 없는 이전 설정은 이관 판정 결과). -D·환경 변수 지정은 저장하지 않으므로 제외한다
		originalPortFixed = DavisPreferenceUtil.isStoredRuntimePortFixed();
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

		// Admin Backend URL이 함께 바뀌는 저장이면, 라이선스 키 저장이 쏘는 즉시 재연결을 막는다.
		// 그 시점의 Runtime은 아직 이전 Admin URL(ADMIN_API_URL 환경변수)로 떠 있어서, 새 키를
		// 이전 서버가 검증하게 되어 "라이선스 키 오류"로 실패한다. 재연결은 아래 재시작 흐름
		// (ChatView.restartRuntimeAndReconnect)이 새 URL로 Runtime을 띄운 뒤 수행한다.
		// 외부 Runtime 모드는 IDE가 프로세스를 재시작하지 않으므로 위임이 성립하지 않아 제외한다.
		// 저장 순서상 라이선스 키가 URL보다 먼저 store되므로(필드 등록 순서), 리스너가 store의
		// URL을 읽어 판단할 수는 없다 — 저장 구간 전체를 감싸는 플래그로 신호한다.
		final boolean suppressLicenseReconnect = adminUrlEditor != null
				&& originalAdminUrl != null
				&& !originalAdminUrl.equals(adminUrlEditor.getStringValue())
				&& !DavisPreferenceUtil.isRuntimeExternal();

		// 필드 에디터 저장 후 섹션 저장 — 섹션 검증 실패 시 페이지를 닫지 않는다
		boolean fieldsOk;
		if (suppressLicenseReconnect) {
			ChatWebSocketManager.setLicenseKeyReconnectSuppressed(true);
		}
		try {
			fieldsOk = super.performOk();
			if (fieldsOk && portFixedCheck != null && getPreferenceStore() != null) {
				getPreferenceStore().setValue(DavisPreferenceConstants.DAVIS_RUNTIME_PORT_MODE,
						portFixedCheck.getSelection() ? RuntimePortSetting.MODE_FIXED : RuntimePortSetting.MODE_AUTO);
			}
		} finally {
			if (suppressLicenseReconnect) {
				ChatWebSocketManager.setLicenseKeyReconnectSuppressed(false);
			}
		}
		boolean ok = fieldsOk;
		if (personalLlmSection != null) {
			ok = personalLlmSection.performOk() && ok;
		}
		if (personalMcpSection != null) {
			ok = personalMcpSection.performOk() && ok;
		}
		if (personalToolPermissionSection != null) {
			ok = personalToolPermissionSection.performOk() && ok;
		}

		// Runtime 설정 변경 시 재시작 확인 — 필드 저장(super.performOk) 결과 기준.
		// 섹션 검증 실패로 페이지가 열려 있어도 Runtime 값은 이미 저장된 상태이기 때문.
		if (fieldsOk && getPreferenceStore() != null) {
			String newAdminUrl = getPreferenceStore().getString(DavisPreferenceConstants.ADMIN_BACKEND_URL);
			String newPort = getPreferenceStore().getString(DavisPreferenceConstants.DAVIS_RUNTIME_PORT);

			boolean adminUrlChanged = originalAdminUrl != null && !originalAdminUrl.equals(newAdminUrl);
			boolean newPortFixed = portFixedCheck != null ? portFixedCheck.getSelection() : originalPortFixed;
			boolean portChanged = (originalPort != null && !originalPort.equals(newPort))
					|| newPortFixed != originalPortFixed;

			if (adminUrlChanged || portChanged) {
				// 원래 값 갱신 (Apply 후 OK 시 중복 질문 방지)
				originalAdminUrl = newAdminUrl;
				originalPort = newPort;
				originalPortFixed = newPortFixed;

				final boolean external = DavisPreferenceUtil.isRuntimeExternal();
				// 끌 런타임이 없으면 묻지 않는다 — 런타임은 채팅 창의 "설치" 로 새 설정을 읽어 뜬다 (DC-3089)
				if (!external && !RuntimeManager.getInstance().isInstalled()) {
					return ok;
				}
				final String dialogTitle = external ? "Runtime 재연결" : "Runtime 재시작";
				String message = external
					? "설정이 변경되었습니다. 외부 Runtime에 새 설정으로 다시 연결하시겠습니까?"
					: "설정이 변경되었습니다. Runtime을 재시작하시겠습니까?";
				// Admin URL이 바뀐 경우 재시작 전까지는 Runtime이 이전 Admin 서버를 계속 바라본다.
				// 재시작을 거절하면 새 설정이 적용되지 않는다는 점을 선택 전에 알린다.
				if (!external && adminUrlChanged) {
					message += "\n\n재시작하지 않으면 Runtime이 이전 Admin Backend 서버로 계속 동작하여"
						+ " 변경한 설정(라이선스 키 포함)이 적용되지 않습니다.";
				}
				final String dialogMessage = message;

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
		if (portFixedCheck != null) {
			portFixedCheck.setSelection(false);
		}
		if (personalLlmSection != null) {
			personalLlmSection.performDefaults();
		}
		if (personalMcpSection != null) {
			personalMcpSection.performDefaults();
		}
		if (personalToolPermissionSection != null) {
			personalToolPermissionSection.performDefaults();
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
		if (personalToolPermissionSection != null) {
			personalToolPermissionSection.dispose();
			personalToolPermissionSection = null;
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
