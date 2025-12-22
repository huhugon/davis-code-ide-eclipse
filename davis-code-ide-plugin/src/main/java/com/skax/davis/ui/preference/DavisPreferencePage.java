package com.skax.davis.ui.preference;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.filesystem.IFileStore;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.BooleanFieldEditor;
import org.eclipse.jface.preference.FieldEditorPreferencePage;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.preference.StringFieldEditor;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.ProgressBar;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPreferencePage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.widgets.Display;

public class DavisPreferencePage extends FieldEditorPreferencePage implements IWorkbenchPreferencePage {

	private static final Logger logger = LoggerFactory.getLogger(DavisPreferencePage.class);

	private StringFieldEditor licenseKeyEditor;

	// Runtime 관리 UI 컴포넌트
	private Label runtimeStatusLabel;
	private Label runtimeVersionLabel;
	private Label adminBackendUrlLabel;
	private org.eclipse.swt.widgets.Link adminBackendUrlLink;
	private Button startButton;
	private Button downloadButton;
	private ProgressBar progressBar;

	// 상태 업데이트 타이머
	private Runnable statusUpdateRunnable;
	private boolean isPageActive = false;

	public DavisPreferencePage() {
		super(GRID);
		setPreferenceStore(DavisCodeUI.getDefault().getPreferenceStore());
		setDescription("Davis Code IDE 설정");
	}

	@Override
	public void createFieldEditors() {
		// License 키 필드
		licenseKeyEditor = new StringFieldEditor(DavisPreferenceConstants.DAVIS_LICENSE_KEY, "License Key:", -1,
				StringFieldEditor.VALIDATE_ON_KEY_STROKE, getFieldEditorParent()) {

			@Override
			protected void doFillIntoGrid(Composite parent, int numColumns) {
				super.doFillIntoGrid(parent, numColumns);
				// License 키를 별표로 마스킹
				getTextControl().setEchoChar('*');
			}
		};
		addField(licenseKeyEditor);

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
		/*
		// Debug 로그 활성화 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.RUNTIME_IF_LOG_SYSOUT_ENABLED,
				"Runtime-I/F로그 기록 (Sysout) - 미사용",
				getFieldEditorParent()));
		*/
		/*
		// Server session 사용 여부 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.TMP_USE_SERVER_SESSION,
				"[임시] 채팅 히스토리 목록/재연결 기능 (채팅 히스토리 관리 기능이 적용된 Runtime버전 필요)",
				getFieldEditorParent()));
		*/
		/*
		// Server session 사용 여부 체크박스
		addField(new BooleanFieldEditor(
				DavisPreferenceConstants.TMP_USE_API_KEY,
				"[임시] API KEY 사용 (Auth 적용된 Runtime버전 필요)",
				getFieldEditorParent()));

		*/
		/*

		// 서버 URL 필드
		addField(new StringFieldEditor(DavisPreferenceConstants.DAVIS_SERVER_URL, "서버 URL:",
				getFieldEditorParent()));
		 */

		addSpacing(getFieldEditorParent());

		// Runtime 관리 섹션 추가
		createRuntimeManagementSection(getFieldEditorParent());

		addSpacing(getFieldEditorParent());

		// MCP 서버 관리 섹션 추가
		createMcpServerSection(getFieldEditorParent());
	}

	@Override
	public void init(IWorkbench workbench) {
		// RuntimeManager는 이제 매번 preference store에서 Admin Backend URL을 직접 읽으므로
		// 별도로 reload 호출 불필요
	}

	@Override
	public boolean performOk() {
		return super.performOk();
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

	/**
	 * 실제로 저장된 Admin Backend URL을 반환 (기본값 무시)
	 * @return 저장된 URL, 없으면 null
	 */
	private String getSavedAdminBackendUrl() {
		IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();

		// 기본값과 다른 경우에만 사용자가 설정한 것으로 간주
		String url = store.getString(DavisPreferenceConstants.ADMIN_BACKEND_URL);
		String defaultValue = store.getDefaultString(DavisPreferenceConstants.ADMIN_BACKEND_URL);

		// 기본값과 같거나 빈 문자열이면 설정되지 않은 것으로 간주
		if (url == null || url.isBlank() || url.equals(defaultValue)) {
			return null;
		}

		return url.trim();
	}

	/**
	 * Admin Backend URL 섹션 생성 (항상 표시, 클릭하여 수정/입력 가능)
	 */
	private void createAdminBackendUrlSection(Composite parent) {
		String currentUrl = getSavedAdminBackendUrl();

		// "Admin Backend:" 레이블
		Label titleLabel = new Label(parent, SWT.NONE);
		titleLabel.setText("Admin Backend:");

		// URL 링크 (클릭하면 수정/입력 다이얼로그)
		adminBackendUrlLink = new org.eclipse.swt.widgets.Link(parent, SWT.NONE);
		if (currentUrl != null) {
			adminBackendUrlLink.setText("<a>" + currentUrl + "</a>");
		} else {
			adminBackendUrlLink.setText("<a>클릭하여 설정</a>");
		}
		GridData linkData = new GridData();
		linkData.horizontalSpan = 2;
		adminBackendUrlLink.setLayoutData(linkData);

		adminBackendUrlLink.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				openAdminBackendUrlDialog(currentUrl != null);
			}
		});
	}

	/**
	 * Admin Backend URL 입력/수정 다이얼로그 열기
	 * @param isEdit true면 수정, false면 신규 입력
	 */
	private boolean openAdminBackendUrlDialog(boolean isEdit) {
		IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
		String currentUrl = getSavedAdminBackendUrl();

		String initialValue = isEdit && currentUrl != null
			? currentUrl
			: "http://davis-code-server:8001/api/";  // 신규 입력 시 기본값 제공 (반드시 /api/ 경로 포함)

		org.eclipse.jface.dialogs.InputDialog dialog = new org.eclipse.jface.dialogs.InputDialog(
			getShell(),
			isEdit ? "Admin Backend URL 수정" : "Admin Backend URL 설정",
			"Runtime을 다운로드할 Admin Backend 서버 URL을 입력하세요.\n예: http://davis-code-server:8001/api/\n주의: /api/ 경로를 반드시 포함해야 합니다.",
			initialValue,
			newText -> {
				// 유효성 검증
				if (newText == null || newText.isBlank()) {
					return "URL을 입력해주세요.";
				}

				// URL 프로토콜 검증
				if (!newText.startsWith("http://") && !newText.startsWith("https://")) {
					return "URL은 http:// 또는 https://로 시작해야 합니다.";
				}

				// 포트 번호 검증 (콜론이 있는 경우)
				int lastColonIndex = newText.lastIndexOf(":");
				if (lastColonIndex > 7) { // "http://" 또는 "https://" 이후에 콜론이 있는 경우
					String afterColon = newText.substring(lastColonIndex + 1);
					// 경로(/path)가 있는지 확인
					int slashIndex = afterColon.indexOf("/");
					String portStr = slashIndex != -1 ? afterColon.substring(0, slashIndex) : afterColon;

					if (!portStr.isEmpty()) {
						try {
							int port = Integer.parseInt(portStr);
							if (port < 1 || port > 65535) {
								return "포트 번호는 1-65535 범위여야 합니다.";
							}
							// 일반적이지 않은 포트 번호 경고 (80, 443, 8000-9000 범위 외)
							if (port != 80 && port != 443 && (port < 8000 || port > 9000)) {
								// 경고는 하지만 허용 (typo 가능성이 높은 경우만 차단)
							}
							// 80번 포트는 의도한 것인지 확인 (typo 가능성)
							if (port == 80 && !newText.contains("davis-code-server")) {
								return "포트 80은 일반적이지 않습니다. 8000, 8001 등을 의도하셨나요?";
							}
						} catch (NumberFormatException e) {
							return "잘못된 포트 번호입니다. 숫자를 입력해주세요.";
						}
					}
				}

				return null; // 유효함
			}
		);

		if (dialog.open() == org.eclipse.jface.window.Window.OK) {
			String url = dialog.getValue().trim();
			// Trailing slash 제거
			if (url.endsWith("/")) {
				url = url.substring(0, url.length() - 1);
			}
			// preference store에 즉시 저장
			store.setValue(DavisPreferenceConstants.ADMIN_BACKEND_URL, url);
			logger.debug("Admin Backend URL " + (isEdit ? "updated" : "set") + " to: " + url);

			// Preference store를 디스크에 저장
			try {
				if (store.needsSaving()) {
					((org.eclipse.jface.preference.IPersistentPreferenceStore) store).save();
					logger.debug("Preference store saved to disk");
				}
			} catch (Exception e) {
				logger.error("Failed to save preference store", e);
			}

			// RuntimeManager는 이제 매번 최신 값을 읽으므로 reload 불필요

			// UI 링크 업데이트 (있다면)
			if (adminBackendUrlLink != null && !adminBackendUrlLink.isDisposed()) {
				adminBackendUrlLink.setText("<a>" + url + "</a>");
				adminBackendUrlLink.getParent().layout(true);
			}

			return true;
		}

		return false; // 사용자가 취소
	}

	/**
	 * Create Runtime management section with group border.
	 *
	 * @param parent the parent composite
	 */
	private void createRuntimeManagementSection(Composite parent) {
		// Runtime 관리 그룹 생성
		Group runtimeGroup = new Group(parent, SWT.NONE);
		runtimeGroup.setText("Runtime 관리");
		GridData groupData = new GridData(GridData.FILL_HORIZONTAL);
		groupData.horizontalSpan = 2;
		runtimeGroup.setLayoutData(groupData);

		// 그룹 내부 레이아웃 설정
		GridLayout groupLayout = new GridLayout();
		groupLayout.numColumns = 3;
		groupLayout.marginWidth = 10;
		groupLayout.marginHeight = 10;
		runtimeGroup.setLayout(groupLayout);

		// Admin Backend URL 표시 (설정되어 있을 때만)
		createAdminBackendUrlSection(runtimeGroup);

		// 상태 표시
		Label statusTitleLabel = new Label(runtimeGroup, SWT.NONE);
		statusTitleLabel.setText("상태:");

		runtimeStatusLabel = new Label(runtimeGroup, SWT.NONE);
		GridData statusData = new GridData();
		statusData.horizontalSpan = 2;
		runtimeStatusLabel.setLayoutData(statusData);

		// 버전 표시
		Label versionTitleLabel = new Label(runtimeGroup, SWT.NONE);
		versionTitleLabel.setText("버전:");

		runtimeVersionLabel = new Label(runtimeGroup, SWT.NONE);
		GridData versionData = new GridData();
		versionData.horizontalSpan = 2;
		runtimeVersionLabel.setLayoutData(versionData);

		// 프로그레스바 추가 (초기에는 숨김)
		progressBar = new ProgressBar(runtimeGroup, SWT.HORIZONTAL | SWT.INDETERMINATE);
		GridData progressData = new GridData(GridData.FILL_HORIZONTAL);
		progressData.horizontalSpan = 3;
		progressData.exclude = true;  // 초기에는 숨김
		progressBar.setLayoutData(progressData);
		progressBar.setVisible(false);

		updateRuntimeStatus();

		// 버튼 컨테이너 (가로 배치)
		Composite buttonComposite = new Composite(runtimeGroup, SWT.NONE);
		GridLayout buttonLayout = new GridLayout();
		buttonLayout.numColumns = 2;
		buttonLayout.marginWidth = 0;
		buttonLayout.marginHeight = 0;
		buttonComposite.setLayout(buttonLayout);
		GridData buttonCompositeData = new GridData();
		buttonCompositeData.horizontalSpan = 3;
		buttonCompositeData.verticalIndent = 5;
		buttonComposite.setLayoutData(buttonCompositeData);

		// 시작/중지 토글 버튼
		startButton = new Button(buttonComposite, SWT.PUSH);
		startButton.setText("시작");
		GridData startData = new GridData();
		startData.widthHint = 80;
		startButton.setLayoutData(startData);
		startButton.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				toggleRuntime();
			}
		});

		// 다운로드 버튼
		downloadButton = new Button(buttonComposite, SWT.PUSH);
		downloadButton.setText("다운로드");
		GridData downloadData = new GridData();
		downloadData.widthHint = 100;
		downloadButton.setLayoutData(downloadData);
		downloadButton.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				downloadRuntime();
			}
		});

		// Eclipse 종료 시 Runtime 종료 옵션
		Label spacerLabel = new Label(runtimeGroup, SWT.NONE);
		GridData spacerData = new GridData();
		spacerData.horizontalSpan = 3;
		spacerData.heightHint = 10;
		spacerLabel.setLayoutData(spacerData);

		BooleanFieldEditor stopOnExitEditor = new BooleanFieldEditor(
			DavisPreferenceConstants.STOP_RUNTIME_ON_EXIT,
			"Eclipse 종료 시 Runtime도 같이 종료",
			runtimeGroup
		);
		addField(stopOnExitEditor);

		// 설치 위치
		Label locationLabel = new Label(runtimeGroup, SWT.NONE);
		locationLabel.setText("설치 위치:");
		GridData locationData = new GridData();
		locationData.horizontalSpan = 3;
		locationData.verticalIndent = 10;
		locationLabel.setLayoutData(locationData);

		Label pathLabel = new Label(runtimeGroup, SWT.NONE);
		pathLabel.setText(RuntimeManager.getInstance().getRuntimeHome().toString());
		pathLabel.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_DARK_GRAY));
		GridData pathData = new GridData();
		pathData.horizontalSpan = 3;
		pathLabel.setLayoutData(pathData);

		updateButtonStates();
	}

	/**
	 * Runtime 상태 업데이트
	 */
	private void updateRuntimeStatus() {
		RuntimeManager manager = RuntimeManager.getInstance();
		boolean installed = manager.isInstalled();
		boolean isRunning = manager.isRunning();  // 실제 실행 상태 확인
		RuntimeManager.RuntimeStatus runtimeStatus = manager.getStatus();

		String status;
		Color color;
		boolean showProgress = false;

		// 실제 실행 상태와 내부 상태가 불일치하면 실제 상태 우선
		if (runtimeStatus == RuntimeManager.RuntimeStatus.RUNNING && !isRunning) {
			// 외부에서 종료된 경우 (트레이 아이콘 등)
			runtimeStatus = RuntimeManager.RuntimeStatus.STOPPED;
		}

		// RuntimeStatus enum을 기반으로 상태 표시
		switch (runtimeStatus) {
			case RUNNING:
				status = "● 실행 중";
				color = Display.getDefault().getSystemColor(SWT.COLOR_DARK_GREEN);
				break;
			case STARTING:
				status = "◐ 시작 중...";
				color = Display.getDefault().getSystemColor(SWT.COLOR_DARK_BLUE);
				showProgress = true;
				break;
			case STOPPING:
				status = "◑ 종료 중...";
				color = Display.getDefault().getSystemColor(SWT.COLOR_DARK_MAGENTA);
				showProgress = true;
				break;
			case STOPPED:
			default:
				if (installed) {
					status = "○ 설치됨 (중지)";
					color = Display.getDefault().getSystemColor(SWT.COLOR_DARK_YELLOW);
				} else {
					status = "✗ 미설치";
					color = Display.getDefault().getSystemColor(SWT.COLOR_DARK_RED);
				}
				break;
		}

		runtimeStatusLabel.setText(status);
		runtimeStatusLabel.setForeground(color);

		// 프로그레스바 표시/숨김
		if (progressBar != null && !progressBar.isDisposed()) {
			GridData progressData = (GridData) progressBar.getLayoutData();
			progressData.exclude = !showProgress;
			progressBar.setVisible(showProgress);
			progressBar.getParent().layout(true);
		}
	}

	/**
	 * 버튼 상태 업데이트
	 */
	private void updateButtonStates() {
		RuntimeManager manager = RuntimeManager.getInstance();
		boolean installed = manager.isInstalled();
		RuntimeManager.RuntimeStatus status = manager.getStatus();

		// 버전 정보 업데이트
		updateVersionDisplay();

		// 시작/중지 토글 버튼 상태
		if (installed) {
			if (status == RuntimeManager.RuntimeStatus.RUNNING) {
				startButton.setText("중지");
				startButton.setEnabled(true);
			} else if (status == RuntimeManager.RuntimeStatus.STARTING) {
				startButton.setText("시작 중...");
				startButton.setEnabled(false);
			} else if (status == RuntimeManager.RuntimeStatus.STOPPING) {
				startButton.setText("중지 중...");
				startButton.setEnabled(false);
			} else {
				startButton.setText("시작");
				startButton.setEnabled(true);
			}
		} else {
			startButton.setText("시작");
			startButton.setEnabled(false);
		}

		// 다운로드 버튼 텍스트 및 상태 변경
		if (!installed) {
			downloadButton.setText("다운로드");
			downloadButton.setEnabled(true);
		} else {
			downloadButton.setText("업데이트 확인");
			downloadButton.setEnabled(true);
		}
	}

	/**
	 * 버전 정보 업데이트
	 */
	private void updateVersionDisplay() {
		RuntimeManager manager = RuntimeManager.getInstance();
		String installedVersion = manager.getInstalledVersion();

		if (installedVersion != null) {
			runtimeVersionLabel.setText(installedVersion);
			runtimeVersionLabel.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_DARK_BLUE));
		} else {
			runtimeVersionLabel.setText("설치되지 않음");
			runtimeVersionLabel.setForeground(Display.getDefault().getSystemColor(SWT.COLOR_DARK_GRAY));
		}
	}

	/**
	 * Runtime 시작/중지 토글
	 */
	private void toggleRuntime() {
		RuntimeManager manager = RuntimeManager.getInstance();

		if (!manager.isInstalled()) {
			MessageDialog.openError(getShell(), "Runtime 미설치",
				"Runtime이 설치되어 있지 않습니다. 먼저 다운로드해 주세요.");
			return;
		}

		RuntimeManager.RuntimeStatus currentStatus = manager.getStatus();

		if (currentStatus == RuntimeManager.RuntimeStatus.RUNNING) {
			// 중지
			stopRuntime();
		} else if (currentStatus == RuntimeManager.RuntimeStatus.STOPPED) {
			// 시작
			startRuntime();
		}
		// STARTING, STOPPING 상태에서는 버튼이 비활성화되어 있으므로 여기에 도달하지 않음
	}

	/**
	 * Runtime 시작
	 */
	private void startRuntime() {
		Job job = new Job("Starting Runtime") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					monitor.beginTask("DAVIS Runtime 시작 중...", IProgressMonitor.UNKNOWN);
					RuntimeManager.getInstance().start();

					Display.getDefault().asyncExec(() -> {
						updateRuntimeStatus();
						updateButtonStates();
					});

					monitor.done();
					return Status.OK_STATUS;
				} catch (Exception e) {
					logger.error("Failed to start runtime", e);
					Display.getDefault().asyncExec(() -> {
						MessageDialog.openError(getShell(), "시작 실패",
							"Runtime 시작에 실패했습니다:\n" + e.getMessage());
						updateRuntimeStatus();
						updateButtonStates();
					});
					return Status.OK_STATUS;
				}
			}
		};

		job.setUser(true);
		job.schedule();
	}

	/**
	 * Runtime 중지
	 */
	private void stopRuntime() {
		Job job = new Job("Stopping Runtime") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					monitor.beginTask("DAVIS Runtime 중지 중...", IProgressMonitor.UNKNOWN);
					RuntimeManager.getInstance().stop();

					Display.getDefault().asyncExec(() -> {
						updateRuntimeStatus();
						updateButtonStates();
					});

					monitor.done();
					return Status.OK_STATUS;
				} catch (Exception e) {
					logger.error("Failed to stop runtime", e);
					Display.getDefault().asyncExec(() -> {
						MessageDialog.openError(getShell(), "중지 실패",
							"Runtime 중지에 실패했습니다:\n" + e.getMessage());
						updateRuntimeStatus();
						updateButtonStates();
					});
					return Status.OK_STATUS;
				}
			}
		};

		job.setUser(true);
		job.schedule();
	}

	/**
	 * Runtime 다운로드/업데이트
	 */
	private void downloadRuntime() {
		String currentUrl = getSavedAdminBackendUrl();

		// Admin Backend URL 확인 및 설정
		if (currentUrl == null) {
			// 설정되지 않았으면 다이얼로그 열기
			if (!openAdminBackendUrlDialog(false)) {
				return; // 사용자가 취소
			}
		}

		RuntimeManager manager = RuntimeManager.getInstance();
		boolean installed = manager.isInstalled();

		// 이미 설치된 경우: 업데이트 확인
		if (installed) {
			checkForUpdates();
		} else {
			// 신규 설치
			performDownload();
		}
	}

	/**
	 * 업데이트 확인
	 */
	private void checkForUpdates() {
		RuntimeManager manager = RuntimeManager.getInstance();

		try {
			String installedVersion = manager.getInstalledVersion();
			String availableVersion = manager.getAvailableVersion();

			if (availableVersion == null) {
				MessageDialog.openError(getShell(),
					"업데이트 확인 실패",
					"서버에서 최신 버전 정보를 가져올 수 없습니다.");
				return;
			}

			if (installedVersion != null && installedVersion.equals(availableVersion)) {
				MessageDialog.openInformation(getShell(),
					"최신 버전",
					"현재 최신 버전입니다.\n\n현재 버전: " + installedVersion);
			} else {
				boolean update = MessageDialog.openQuestion(getShell(),
					"업데이트 가능",
					"새로운 버전이 있습니다.\n\n" +
					"현재 버전: " + (installedVersion != null ? installedVersion : "알 수 없음") + "\n" +
					"최신 버전: " + availableVersion + "\n\n" +
					"지금 업데이트하시겠습니까?");

				if (update) {
					performDownload();
				}
			}
		} catch (Exception e) {
			logger.error("Failed to check for updates", e);
			String userFriendlyMsg = getConnectionErrorMessage(e);
			MessageDialog.openError(getShell(),
				"업데이트 확인 실패",
				userFriendlyMsg);
		}
	}

	/**
	 * Runtime 다운로드 실행
	 */
	private void performDownload() {
		Job job = new Job("Downloading Runtime") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					RuntimeManager manager = RuntimeManager.getInstance();

					// 기존 런타임이 실행 중이면 먼저 중지
					if (manager.getStatus() == RuntimeManager.RuntimeStatus.RUNNING) {
						logger.debug("Stopping running runtime before download...");
						monitor.beginTask("기존 Runtime 중지 중...", IProgressMonitor.UNKNOWN);
						manager.stop();
						logger.debug("Runtime stopped successfully");
					}

					monitor.beginTask("Downloading DAVIS Runtime...", IProgressMonitor.UNKNOWN);
					manager.downloadOnly(monitor);

					// 다운로드 완료 후 자동으로 Runtime 시작
					logger.debug("Download complete, starting Runtime automatically...");
					manager.start();
					logger.debug("Runtime started successfully after download");

					// Update UI in UI thread
					Display.getDefault().asyncExec(() -> {
						updateRuntimeStatus();
						updateButtonStates();
						try {
							String version = java.nio.file.Files.readString(
								manager.getRuntimeHome().resolve(".version")).trim();
							MessageDialog.openInformation(getShell(),
								"다운로드 완료",
								"Runtime이 설치되어 실행 중입니다.\n\n버전: " + version);
						} catch (Exception e) {
							logger.error("Failed to read version", e);
							MessageDialog.openInformation(getShell(),
								"다운로드 완료",
								"Runtime이 설치되어 실행 중입니다.");
						}
					});

					monitor.done();
					return Status.OK_STATUS;
				} catch (Exception e) {
					logger.error("Failed to download runtime", e);

					// 사용자 친화적 에러 메시지 생성
					final String userFriendlyMsg = getConnectionErrorMessage(e);
					Display.getDefault().asyncExec(() -> {
						MessageDialog.openError(getShell(), "다운로드 실패", userFriendlyMsg);
					});

					// OK_STATUS 반환하여 Eclipse Job 시스템의 자동 에러 다이얼로그 방지
					// 이미 우리가 에러 다이얼로그를 표시했음
					return Status.OK_STATUS;
				}
			}
		};

		job.setUser(true);  // Show in progress dialog
		job.schedule();
	}

	/**
	 * Create MCP Server management section with group border.
	 *
	 * @param parent the parent composite
	 */
	private void createMcpServerSection(Composite parent) {
		// MCP 서버 그룹 생성
		Group mcpGroup = new Group(parent, SWT.NONE);
		mcpGroup.setText("MCP 서버");
		GridData groupData = new GridData(GridData.FILL_HORIZONTAL);
		groupData.horizontalSpan = 2;
		mcpGroup.setLayoutData(groupData);

		// 그룹 내부 레이아웃 설정
		GridLayout groupLayout = new GridLayout();
		groupLayout.numColumns = 1;
		groupLayout.marginWidth = 10;
		groupLayout.marginHeight = 10;
		mcpGroup.setLayout(groupLayout);

		// 설명 텍스트
		Label descriptionLabel = new Label(mcpGroup, SWT.NONE);
		descriptionLabel.setText("Model Context Protocol 서버를 관리합니다.");
		GridData descData = new GridData();
		descriptionLabel.setLayoutData(descData);

		// MCP 서버 관리 버튼
		Button mcpButton = new Button(mcpGroup, SWT.PUSH);
		mcpButton.setText("MCP 서버 관리");
		GridData buttonData = new GridData();
		buttonData.widthHint = 150;
		buttonData.verticalIndent = 5;
		mcpButton.setLayoutData(buttonData);

		// 버튼 클릭 이벤트
		mcpButton.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				openMcpConfigFile();
			}
		});
	}

	/**
	 * Open MCP configuration file in editor and close the preference dialog.
	 * Creates the configuration file and parent directories if they don't exist.
	 */
	private void openMcpConfigFile() {
		try {
			// Get user home directory
			String userHome = System.getProperty("user.home");
			Path mcpConfigPath = Paths.get(userHome, ".davis-code", "runtime", "mcp.json");
			File mcpConfigFile = mcpConfigPath.toFile();

			logger.debug("Attempting to open MCP config file: {}", mcpConfigPath);

			// Create parent directories if they don't exist
			File parentDir = mcpConfigFile.getParentFile();
			if (!parentDir.exists()) {
				boolean created = parentDir.mkdirs();
				if (created) {
					logger.debug("Created MCP config directory: {}", parentDir.getAbsolutePath());
				} else {
					logger.warn("Failed to create MCP config directory: {}", parentDir.getAbsolutePath());
				}
			}

			// Create file with default JSON content if it doesn't exist
			if (!mcpConfigFile.exists()) {
				try {
					boolean created = mcpConfigFile.createNewFile();
					if (created) {
						// Write default JSON content
						try (FileWriter writer = new FileWriter(mcpConfigFile)) {
							writer.write("{}");
						}
						logger.debug("Created MCP config file with default content: {}", mcpConfigPath);
					} else {
						logger.warn("Failed to create MCP config file: {}", mcpConfigPath);
					}
				} catch (IOException e) {
					logger.error("Error writing default content to MCP config file", e);
				}
			}

			// Open file in editor
			IFileStore fileStore = EFS.getLocalFileSystem().getStore(mcpConfigPath.toUri());
			IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
			IDE.openEditorOnFileStore(page, fileStore);

			logger.debug("Successfully opened MCP config file in editor");

			// Close preference dialog
			getShell().close();

		} catch (PartInitException e) {
			logger.error("Failed to open MCP config file in editor", e);
		} catch (Exception e) {
			logger.error("Unexpected error while opening MCP config file", e);
		}
	}

	@Override
	public void setVisible(boolean visible) {
		super.setVisible(visible);
		if (visible) {
			startStatusUpdates();
		} else {
			stopStatusUpdates();
		}
	}

	/**
	 * 주기적인 상태 업데이트 시작
	 */
	private void startStatusUpdates() {
		if (isPageActive) {
			return; // Already running
		}

		isPageActive = true;
		scheduleStatusUpdate();
		logger.debug("Runtime status updates started");
	}

	/**
	 * 주기적인 상태 업데이트 중지
	 */
	private void stopStatusUpdates() {
		isPageActive = false;
		if (statusUpdateRunnable != null && runtimeStatusLabel != null && !runtimeStatusLabel.isDisposed()) {
			Display.getDefault().timerExec(-1, statusUpdateRunnable); // Cancel timer
		}
		logger.debug("Runtime status updates stopped");
	}

	/**
	 * 다음 상태 업데이트 스케줄링
	 */
	private void scheduleStatusUpdate() {
		if (!isPageActive) {
			return;
		}

		statusUpdateRunnable = () -> {
			// Check if page is still active and widgets are not disposed
			if (!isPageActive || runtimeStatusLabel == null || runtimeStatusLabel.isDisposed()) {
				return;
			}

			try {
				// Update runtime status and button states
				updateRuntimeStatus();
				updateButtonStates();
			} catch (Exception e) {
				logger.error("Error updating runtime status", e);
			}

			// Schedule next update in 2 seconds
			if (isPageActive && !runtimeStatusLabel.isDisposed()) {
				Display.getDefault().timerExec(2000, statusUpdateRunnable);
			}
		};

		// Start the first update after 2 seconds
		Display.getDefault().timerExec(2000, statusUpdateRunnable);
	}

	@Override
	public void dispose() {
		stopStatusUpdates();
		super.dispose();
	}

	/**
	 * 연결 오류에 대한 사용자 친화적 메시지 생성
	 */
	private String getConnectionErrorMessage(Exception e) {
		String errorMsg = e.getMessage();
		String lowerMsg = errorMsg != null ? errorMsg.toLowerCase() : "";

		// 연결 관련 오류 감지
		if (lowerMsg.contains("connection refused") ||
			lowerMsg.contains("connect timed out") ||
			lowerMsg.contains("connection reset") ||
			lowerMsg.contains("unknownhostexception") ||
			lowerMsg.contains("no route to host") ||
			lowerMsg.contains("network is unreachable")) {

			String adminUrl = getSavedAdminBackendUrl();
			return "서버에 연결할 수 없습니다.\n\n" +
				   "현재 Admin URL: " + (adminUrl != null ? adminUrl : "(설정되지 않음)") + "\n\n" +
				   "다음 사항을 확인해주세요:\n" +
				   "• Admin Backend URL이 올바른지 확인\n" +
				   "• 서버가 실행 중인지 확인\n" +
				   "• 네트워크 연결 상태 확인";
		}

		// HTTP 오류 코드
		if (lowerMsg.contains("404") || lowerMsg.contains("not found")) {
			return "서버에서 다운로드 경로를 찾을 수 없습니다.\n\n" +
				   "Admin Backend URL이 올바른지 확인해주세요.";
		}

		if (lowerMsg.contains("401") || lowerMsg.contains("403") || lowerMsg.contains("unauthorized")) {
			return "서버 접근 권한이 없습니다.\n\n" +
				   "인증 정보를 확인해주세요.";
		}

		if (lowerMsg.contains("500") || lowerMsg.contains("internal server error")) {
			return "서버 내부 오류가 발생했습니다.\n\n" +
				   "잠시 후 다시 시도해주세요.";
		}

		// 기본 오류 메시지
		if (errorMsg == null || errorMsg.isBlank()) {
			return "알 수 없는 오류가 발생했습니다.";
		}

		return "오류가 발생했습니다:\n" + errorMsg;
	}

}