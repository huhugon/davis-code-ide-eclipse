package com.skax.davis.ui.preference;

import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.jface.util.IPropertyChangeListener;
import org.eclipse.jface.util.PropertyChangeEvent;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.FocusAdapter;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import com.skax.davis.runtime.update.ChannelCatalog;
import com.skax.davis.runtime.update.ChannelCatalogClient;
import com.skax.davis.runtime.update.UpdateChannelStore;
import com.skax.davis.runtime.update.UpdateChannelView;
import com.skax.davis.runtime.update.UpdateManager;
import com.skax.davis.runtime.update.VersionChecker.VersionInfo;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.view.ChatView;

public class DavisPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	private StringFieldEditor licenseKeyEditor;
	private StringFieldEditor adminUrlEditor;
	private StringFieldEditor portEditor;
	private IPropertyChangeListener portChangeListener;

	private String originalAdminUrl;
	private String originalPort;

	// ===== 업데이트 채널 (DC-1558) =====
	private Combo updateChannelCombo;
	/** 채널을 확정하지 못했을 때만 문구가 채워지는 안내 라벨. */
	private Label updateChannelNotice;
	/** 드롭다운 항목의 원시 채널 값 (표시 이름과 같은 순서). */
	private List<String> updateChannelOptions = Collections.emptyList();
	/** 지금 화면의 목록·표시값을 만들어 준 서버 — 저장 키가 된다. */
	private String updateChannelSourceUrl;
	/** 표시값이 근거 있는 값인가 (서버가 알려줬거나 이미 저장돼 있다). */
	private boolean updateChannelKnown;
	/** 사용자가 이 화면에서 직접 골랐는가. */
	private boolean updateChannelPicked;
	/** 같은 서버를 거듭 조회하지 않기 위한 직전 조회 대상. */
	private String lastChannelFetchUrl;
	/** 늦게 도착한 옛 서버 응답을 버리기 위한 요청 일련번호. */
	private final AtomicInteger channelFetchSeq = new AtomicInteger();

	/** 사용자 지정 LLM 섹션 (DC-895: 단독 페이지 → 메인 페이지 통합) */
	private PersonalLlmSection personalLlmSection;

	/** 개인 MCP 자격 섹션 (DC-1225) */
	private PersonalMcpSection personalMcpSection;

	/** 이 PC에 저장된 도구 허용 설정 조회·해제 섹션 (DC-1502) */
	private PersonalToolPermissionSection personalToolPermissionSection;

	public DavisPreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("Davis Code IDE 설정");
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
		adminUrlEditor = new StringFieldEditor(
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

		// DC-1388: 코드 변경은 항상 즉시 반영(turn 단위 즉시쓰기, ADR-052)되므로 자동 적용 토글 UI 제거.
		// DIFF_AUTO_APPLY preference·DavisPreferenceUtil.isDiffAutoApply()는 V1 ChangeSet/hunk
		// 경로(DiffController.handleLLMResponse/onChangeSetParsed)가 참조 중이라 남아있음 —
		// 해당 경로 자체의 정리는 DC-1385에서 처리.

		// DC-1558: "Stable 버전만 업데이트" 체크박스는 업데이트 채널 드롭다운으로 대체됐다.
		// preference key(RUNTIME_STABLE_ONLY)와 isRuntimeStableOnly()는 그대로 둔다 —
		// 채널 미설정 상태의 요청이 이 값으로 옛 어휘를 만들고(동작 불변), 채팅 뷰의
		// 업데이트 확인 경로도 이 값을 읽는다.

		// 자동 업데이트 체크
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_AUTO_UPDATE_CHECK,
				"시작 시 자동 업데이트 확인",
				parent));

		addDescription(parent, "Eclipse 시작 시 Runtime 업데이트를 자동으로 확인합니다.");

		addSpacing(parent);

		// 업데이트 채널 (DC-1558)
		createUpdateChannelControls(parent);

		addSpacing(parent);

		// "외부 Runtime 사용" 토글 UI는 숨김 상태를 유지한다 (DC-622). 기능 자체는 유지하므로
		// preference key(davis.runtime.external)와 isRuntimeExternal() 호출 경로는 그대로 둔다 (default false).
	}

	// ===== 업데이트 채널 (DC-1558) =====

	/**
	 * 업데이트 채널 드롭다운을 만든다.
	 *
	 * <p>목록은 이 Admin 서버가 "목표가 지정돼 있다"고 알려준 채널만 담는다. 확정할 수
	 * 없으면(조회 실패·구버전 서버·목표 0건) {@code release} 하나만 보여준다 — 서버가 갖고
	 * 있다고 말한 적 없는 채널을 고를 수 있는 것처럼 보이면 안 된다.
	 *
	 * <p>컨트롤은 PersonalLlmSection의 provider 드롭다운과 같은
	 * {@code Label + Combo(SWT.READ_ONLY | SWT.DROP_DOWN)} 조합이다. 값이 단일 preference
	 * 키가 아니라 서버별 맵이라 FieldEditor로 묶지 않고 performOk에서 직접 저장한다.
	 */
	private void createUpdateChannelControls(Composite parent) {
		Label channelLabel = new Label(parent, SWT.NONE);
		channelLabel.setText("업데이트 채널:");

		updateChannelCombo = new Combo(parent, SWT.READ_ONLY | SWT.DROP_DOWN);
		updateChannelCombo.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
		updateChannelCombo.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				updateChannelPicked = true;
			}
		});

		// 문구는 Eclipse의 사실에 맞춘다: 이 설정이 지배하는 것은 Runtime 뿐이다.
		// 플러그인 업데이트는 클라이언트 코드가 아니라 p2가 사용자가 등록한 업데이트
		// 사이트 주소를 직접 읽어 수행하고, 그 주소가 채널별로 갈려 있다.
		addDescription(parent,
				"이 Admin 서버에 올라와 있는 갈래만 보입니다. Runtime 업데이트에 적용됩니다.");
		addDescription(parent,
				"플러그인 업데이트 채널은 이 설정이 아니라 Eclipse에 등록한 업데이트 사이트 주소가 정합니다"
				+ " (도움말 > 새 소프트웨어 설치 > 사용 가능한 소프트웨어 사이트).");

		updateChannelNotice = createDescriptionLabel(parent, "");

		// 최초 표시: 저장된 값이 있으면 그것, 없으면 보수적 기본값. 서버 응답이 오면 갈아끼운다.
		updateChannelSourceUrl = UpdateChannelStore.normalizeAdminUrl(
				getPreferenceStore().getString(DavisPreferenceConstants.ADMIN_BACKEND_URL));
		applyChannelView(UpdateChannelView.of(null, DavisPreferenceUtil.isRuntimeStableOnly(),
				UpdateChannelStore.read(DavisPreferenceUtil.getUpdateChannelRaw(), updateChannelSourceUrl)),
				updateChannelSourceUrl, false);

		// Admin URL 칸에서 포커스를 빼면 그 서버의 목록으로 다시 채운다. 저장하기 전에
		// 목록이 바뀌어야 사용자가 새 서버의 채널을 고를 수 있다. 타이핑 중에는 부르지 않는다.
		if (adminUrlEditor != null) {
			adminUrlEditor.getTextControl(parent).addFocusListener(new FocusAdapter() {
				@Override
				public void focusLost(FocusEvent e) {
					fetchUpdateChannels(adminUrlEditor.getStringValue(), true);
				}
			});
		}

		fetchUpdateChannels(getPreferenceStore().getString(DavisPreferenceConstants.ADMIN_BACKEND_URL), false);
	}

	/**
	 * 채널 목록을 백그라운드에서 조회해 드롭다운에 반영한다.
	 *
	 * @param adminUrl        조회할 서버 (저장값이 아니라 지금 입력칸에 있는 값)
	 * @param onlyWhenChanged 직전 조회와 같은 서버면 건너뛴다
	 */
	private void fetchUpdateChannels(String adminUrl, boolean onlyWhenChanged) {
		final String target = UpdateChannelStore.normalizeAdminUrl(adminUrl);
		if (target.isEmpty()) {
			// 서버가 없으면 조회하지 않는다. 직전 목록을 그대로 둔다 (비우거나 깜빡이지 않는다).
			return;
		}
		if (onlyWhenChanged && target.equals(lastChannelFetchUrl)) {
			return;
		}
		lastChannelFetchUrl = target;

		final int seq = channelFetchSeq.incrementAndGet();
		Job job = new Job("AXGentic 업데이트 채널 조회") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				final ChannelCatalog catalog = ChannelCatalogClient.fetch(target);
				Display.getDefault().asyncExec(() -> {
					// 늦게 도착한 옛 서버 응답이 새 목록을 덮지 않게 한다
					if (seq != channelFetchSeq.get()) {
						return;
					}
					if (updateChannelCombo == null || updateChannelCombo.isDisposed()) {
						return;
					}
					boolean keepPick = updateChannelPicked && target.equals(updateChannelSourceUrl);
					String pick = keepPick ? selectedUpdateChannel() : null;
					String stored = UpdateChannelStore.read(DavisPreferenceUtil.getUpdateChannelRaw(), target);
					UpdateChannelView view = UpdateChannelView.of(
							catalog, DavisPreferenceUtil.isRuntimeStableOnly(),
							pick != null ? pick : stored);
					applyChannelView(view, target, keepPick);
				});
				return Status.OK_STATUS;
			}
		};
		job.setSystem(true);
		job.schedule();
	}

	/** 조회 결과를 드롭다운에 반영한다. */
	private void applyChannelView(UpdateChannelView view, String sourceUrl, boolean keepPick) {
		if (updateChannelCombo == null || updateChannelCombo.isDisposed()) {
			return;
		}
		updateChannelOptions = view.options();
		updateChannelSourceUrl = sourceUrl;
		updateChannelKnown = view.isKnown();
		updateChannelPicked = keepPick;

		// 라벨에는 "이 서버에 없음" 꼬리표가 붙을 수 있다. 저장할 값은 라벨을 역매핑하지 않고
		// updateChannelOptions 의 같은 인덱스에서 가져온다 (selectedUpdateChannel 참조).
		String[] labels = new String[updateChannelOptions.size()];
		for (int i = 0; i < updateChannelOptions.size(); i++) {
			labels[i] = view.label(updateChannelOptions.get(i));
		}
		updateChannelCombo.setItems(labels);
		int index = updateChannelOptions.indexOf(view.selected());
		updateChannelCombo.select(index >= 0 ? index : 0);

		if (updateChannelNotice != null && !updateChannelNotice.isDisposed()) {
			updateChannelNotice.setText(view.isResolved() ? ""
					: "서버에서 채널 목록을 가져오지 못해 release만 표시합니다."
					+ " 이미 골라 둔 채널이 있으면 그대로 유지됩니다.");
			updateChannelNotice.requestLayout();
		}
	}

	/** 지금 드롭다운에서 선택된 채널의 원시 값. 선택이 없으면 null. */
	private String selectedUpdateChannel() {
		if (updateChannelCombo == null || updateChannelCombo.isDisposed()) {
			return null;
		}
		int index = updateChannelCombo.getSelectionIndex();
		if (index < 0 || index >= updateChannelOptions.size()) {
			return null;
		}
		return updateChannelOptions.get(index);
	}

	/**
	 * 고른 채널을 저장한다.
	 *
	 * <p><b>추정값으로 저장이 굳지 않게</b> 한다. 사용자가 직접 고르지도 않았고 서버가
	 * 현재 유효 채널을 알려주지도 않았으며 이미 저장된 값도 없으면, 화면에 보이는 값은
	 * 우리가 정한 보수적 기본값일 뿐이라 쓰지 않는다. 그래야 다른 항목만 바꿔 저장하는
	 * 흔한 동작으로 채널이 굳지 않는다.
	 *
	 * <p>저장 키는 <b>그 표시값을 만들어 준 서버</b>다. 사용자가 Admin URL을 바꿔도 화면의
	 * 채널은 목록을 받아 온 서버의 것이므로, 새 URL에 그 값을 매면 옛 서버의 답이 새 서버
	 * 항목에 굳는다.
	 */
	private void saveUpdateChannel() {
		if (!updateChannelPicked && !updateChannelKnown) {
			return;
		}
		String channel = selectedUpdateChannel();
		if (channel == null || updateChannelSourceUrl == null || updateChannelSourceUrl.isEmpty()) {
			return;
		}
		String next = UpdateChannelStore.write(
				DavisPreferenceUtil.getUpdateChannelRaw(), updateChannelSourceUrl, channel);
		DavisPreferenceUtil.setUpdateChannelRaw(next);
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
		} finally {
			if (suppressLicenseReconnect) {
				ChatWebSocketManager.setLicenseKeyReconnectSuppressed(false);
			}
		}
		// DC-1558: 업데이트 채널은 단일 preference 키가 아니라 서버별 맵이라 FieldEditor가
		// 아니다. 필드 저장 직후, 아직 originalAdminUrl로 이전 값을 판단할 수 있을 때 쓴다.
		saveUpdateChannel();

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
			boolean portChanged = originalPort != null && !originalPort.equals(newPort);

			if (adminUrlChanged || portChanged) {
				// 원래 값 갱신 (Apply 후 OK 시 중복 질문 방지)
				originalAdminUrl = newAdminUrl;
				originalPort = newPort;

				final boolean external = DavisPreferenceUtil.isRuntimeExternal();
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
				final boolean checkUpdateAfterRestart = adminUrlChanged;

				Display.getDefault().asyncExec(() -> {
					boolean confirmed = MessageDialog.openQuestion(
						Display.getDefault().getActiveShell(),
						dialogTitle,
						dialogMessage);
					if (confirmed) {
						ChatView.restartRuntimeAndReconnect();
					}
					// 업데이트 확인은 재시작 다이얼로그가 닫힌 뒤에 시작한다 — modal이 겹치지 않도록.
					// 재시작 여부와 무관하게, 새 Admin Backend 기준으로 확인한다.
					if (checkUpdateAfterRestart) {
						scheduleRuntimeUpdateCheck();
					}
				});
			}
		}

		return ok;
	}

	/**
	 * Admin Backend URL이 바뀐 직후 Runtime 업데이트 확인을 이어서 수행한다.
	 *
	 * <p>백그라운드 Job에서 silent 체크를 먼저 하고, 새 버전이 있을 때만 UI 스레드에서
	 * 대화형 업데이트 플로우로 진입한다. 새 버전이 없거나 확인에 실패하면 아무 다이얼로그도
	 * 띄우지 않는다 — 자동 트리거가 사용자 modal 위로 겹치지 않게 하기 위함이다.</p>
	 */
	private void scheduleRuntimeUpdateCheck() {
		Job job = new Job("AXGentic Runtime 업데이트 확인") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				VersionInfo available = UpdateManager.getInstance().checkForUpdateSilently();
				if (available != null) {
					Display.getDefault().asyncExec(() ->
						UpdateManager.getInstance().checkAndPerformUpdate(
							Display.getDefault().getActiveShell()));
				}
				return Status.OK_STATUS;
			}
		};
		job.setSystem(true);
		job.schedule();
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
		createDescriptionLabel(parent, text);
	}

	private Label createDescriptionLabel(Composite parent, String text) {
		Label desc = new Label(parent, SWT.WRAP);
		desc.setText(text);
		desc.setForeground(parent.getDisplay().getSystemColor(SWT.COLOR_DARK_GRAY));
		GridData gd = new GridData(GridData.FILL_HORIZONTAL);
		gd.horizontalSpan = 2;
		gd.widthHint = 400;
		desc.setLayoutData(gd);
		return desc;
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
