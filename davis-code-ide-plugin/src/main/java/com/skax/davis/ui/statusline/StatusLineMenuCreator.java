package com.skax.davis.ui.statusline;

import java.awt.Desktop;
import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;

import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.filesystem.IFileStore;
import org.eclipse.jface.dialogs.InputDialog;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.preference.IPreferenceStore;
import org.eclipse.jface.window.Window;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.ui.DavisCodeUI;
import com.skax.davis.ui.preference.DavisPreferenceConstants;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;

/**
 * Creates the dropdown menu for Status Line Runtime indicator.
 * Shows status details, logs access, settings, and runtime control actions.
 */
public class StatusLineMenuCreator {

	private static final Logger logger = LoggerFactory.getLogger(StatusLineMenuCreator.class);
	private static final String SETTINGS_FILENAME = "settings.json";
	private static final String DAVIS_CONFIG_DIR = ".davis-code";

	/**
	 * Create the status dropdown menu
	 */
	public static Menu createMenu(Shell shell, RuntimeStatus status,
			String llmProvider, String llmModel, String llmError) {

		Menu menu = new Menu(shell, SWT.POP_UP);
		RuntimeManager manager = RuntimeManager.getInstance();

		// Header with visual emphasis
		MenuItem headerItem = new MenuItem(menu, SWT.PUSH);
		headerItem.setText("══════ DAVIS Runtime ══════");
		headerItem.setEnabled(false);

		// Status info
		MenuItem statusItem = new MenuItem(menu, SWT.PUSH);
		statusItem.setText(getStatusIcon(status) + " Status: " + status.getDisplayText());
		statusItem.setEnabled(false);

		// LLM info
		if (llmProvider != null || llmModel != null) {
			if (llmProvider != null) {
				MenuItem providerItem = new MenuItem(menu, SWT.PUSH);
				providerItem.setText("    LLM: " + llmProvider);
				providerItem.setEnabled(false);
			}
			if (llmModel != null) {
				MenuItem modelItem = new MenuItem(menu, SWT.PUSH);
				modelItem.setText("    Model: " + llmModel);
				modelItem.setEnabled(false);
			}
		}

		// Error message for degraded status
		if (status == RuntimeStatus.DEGRADED && llmError != null) {
			MenuItem errorItem = new MenuItem(menu, SWT.PUSH);
			String errorText = llmError.length() > 35
				? llmError.substring(0, 35) + "..."
				: llmError;
			errorItem.setText("    ⚠ " + errorText);
			errorItem.setEnabled(false);
		}

		// Version compatibility warning for incompatible status
		if (status == RuntimeStatus.INCOMPATIBLE) {
			RuntimeManager.CompatibilityResult compat = manager.checkCompatibility();
			MenuItem warnItem = new MenuItem(menu, SWT.PUSH);
			warnItem.setText("    ⬆ Runtime 업데이트 필요");
			warnItem.setEnabled(false);

			MenuItem minVersionItem = new MenuItem(menu, SWT.PUSH);
			minVersionItem.setText("    최소 버전: " + compat.minRequiredVersion);
			minVersionItem.setEnabled(false);
		}

		// Port and version
		MenuItem portItem = new MenuItem(menu, SWT.PUSH);
		portItem.setText("    Port: " + manager.getRuntimePort());
		portItem.setEnabled(false);

		String version = manager.getInstalledVersion();
		if (version != null) {
			MenuItem versionItem = new MenuItem(menu, SWT.PUSH);
			// Truncate long version strings
			String versionText = version.length() > 20
				? version.substring(0, 20) + "..."
				: version;
			versionItem.setText("    Version: " + versionText);
			versionItem.setEnabled(false);
		}

		new MenuItem(menu, SWT.SEPARATOR);

		// View Logs action
		MenuItem logsItem = new MenuItem(menu, SWT.PUSH);
		logsItem.setText("📋 View Logs");
		logsItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				openLogs(shell, manager);
			}
		});

		// LLM Configuration
		MenuItem llmConfigItem = new MenuItem(menu, SWT.PUSH);
		llmConfigItem.setText("🔧 LLM Configuration");
		llmConfigItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				openLlmConfiguration(shell);
			}
		});

		// Reload Settings
		MenuItem reloadItem = new MenuItem(menu, SWT.PUSH);
		reloadItem.setText("↻ Reload Settings");
		reloadItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				reloadSettings(shell, manager);
			}
		});

		// Open Config Folder
		MenuItem folderItem = new MenuItem(menu, SWT.PUSH);
		folderItem.setText("📁 Open Config Folder");
		folderItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				openConfigFolder(shell);
			}
		});

		new MenuItem(menu, SWT.SEPARATOR);

		// Install/Update Runtime
		MenuItem installUpdateItem = new MenuItem(menu, SWT.PUSH);
		if (manager.isInstalled()) {
			installUpdateItem.setText("⬆ Check for Updates");
			installUpdateItem.addSelectionListener(new SelectionAdapter() {
				@Override
				public void widgetSelected(SelectionEvent e) {
					checkForUpdates(shell, manager);
				}
			});
		} else {
			installUpdateItem.setText("⬇ Install Runtime");
			installUpdateItem.addSelectionListener(new SelectionAdapter() {
				@Override
				public void widgetSelected(SelectionEvent e) {
					installRuntime(shell, manager);
				}
			});
		}

		// Install from File (로컬 아카이브 파일에서 설치)
		MenuItem installFromFileItem = new MenuItem(menu, SWT.PUSH);
		installFromFileItem.setText("📦 Install from File...");
		installFromFileItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				installFromFile(shell, manager);
			}
		});

		// Admin Backend URL
		MenuItem adminUrlItem = new MenuItem(menu, SWT.PUSH);
		adminUrlItem.setText("🌐 Admin Backend URL...");
		adminUrlItem.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				configureAdminBackendUrl(shell);
			}
		});

		new MenuItem(menu, SWT.SEPARATOR);

		// Runtime control actions
		if (status == RuntimeStatus.RUNNING || status == RuntimeStatus.DEGRADED) {
			MenuItem stopItem = new MenuItem(menu, SWT.PUSH);
			stopItem.setText("■ Stop Runtime");
			stopItem.addSelectionListener(new SelectionAdapter() {
				@Override
				public void widgetSelected(SelectionEvent e) {
					stopRuntime(shell);
				}
			});

			MenuItem restartItem = new MenuItem(menu, SWT.PUSH);
			restartItem.setText("↻ Restart Runtime");
			restartItem.addSelectionListener(new SelectionAdapter() {
				@Override
				public void widgetSelected(SelectionEvent e) {
					restartRuntime(shell);
				}
			});
		} else if (status == RuntimeStatus.STOPPED || status == RuntimeStatus.ERROR) {
			MenuItem startItem = new MenuItem(menu, SWT.PUSH);
			startItem.setText("▶ Start Runtime");
			startItem.addSelectionListener(new SelectionAdapter() {
				@Override
				public void widgetSelected(SelectionEvent e) {
					startRuntime(shell);
				}
			});
		} else {
			// Starting/Stopping state
			MenuItem waitItem = new MenuItem(menu, SWT.PUSH);
			waitItem.setText("    " + status.getDisplayText());
			waitItem.setEnabled(false);
		}

		return menu;
	}

	private static String getStatusIcon(RuntimeStatus status) {
		switch (status) {
			case RUNNING: return "●";
			case DEGRADED: return "⚠";
			case INCOMPATIBLE: return "⬆";  // 업데이트 필요
			case STOPPED: return "○";
			case STARTING: return "◐";
			case STOPPING: return "◑";
			case ERROR: return "✕";
			default: return "?";
		}
	}

	private static void openLogs(Shell shell, RuntimeManager manager) {
		Path logPath = manager.getInstanceDir()
			.resolve("logs")
			.resolve("davis-runtime.log");

		logger.debug("Opening log file: {}", logPath);

		if (!Files.exists(logPath)) {
			MessageDialog.openInformation(shell, "로그 없음",
				"로그 파일이 아직 생성되지 않았습니다.\n\n" +
				"Runtime을 시작하면 로그 파일이 생성됩니다.\n\n" +
				"경로: " + logPath);
			return;
		}

		try {
			IFileStore fileStore = EFS.getLocalFileSystem().getStore(logPath.toUri());
			IWorkbenchPage page = PlatformUI.getWorkbench()
				.getActiveWorkbenchWindow()
				.getActivePage();
			IDE.openEditorOnFileStore(page, fileStore);
			logger.debug("Successfully opened log file");
		} catch (Exception e) {
			logger.error("Failed to open log file", e);
			MessageDialog.openError(shell, "오류",
				"로그 파일을 열 수 없습니다:\n" + e.getMessage());
		}
	}

	private static void openLlmConfiguration(Shell shell) {
		Path settingsPath = getSettingsPath();
		logger.debug("Opening LLM configuration: {}", settingsPath);

		// Create file with default template if not exists
		if (!Files.exists(settingsPath)) {
			createDefaultSettings(settingsPath);
		} else {
			// Check if LLM settings are missing and add them
			ensureLlmSettingsExist(settingsPath);
		}

		try {
			IFileStore fileStore = EFS.getLocalFileSystem().getStore(settingsPath.toUri());
			IWorkbenchPage page = PlatformUI.getWorkbench()
				.getActiveWorkbenchWindow()
				.getActivePage();
			IDE.openEditorOnFileStore(page, fileStore);
			logger.debug("Successfully opened settings file");
		} catch (Exception e) {
			logger.error("Failed to open settings file", e);
			MessageDialog.openError(shell, "오류",
				"설정 파일을 열 수 없습니다:\n" + e.getMessage());
		}
	}

	/**
	 * Ensure LLM settings exist in the settings file.
	 * If openrouter_api_key is missing, add a template for user to fill in.
	 */
	private static void ensureLlmSettingsExist(Path settingsPath) {
		try {
			String content = Files.readString(settingsPath);

			// Check if openrouter_api_key already exists
			if (content.contains("\"openrouter_api_key\"")) {
				logger.debug("LLM API key setting already exists in settings file");
				return;
			}

			// Add API key template to existing file
			logger.debug("Adding LLM API key template to existing settings file");

			// 사용자가 API 키만 입력하면 되도록 간단한 템플릿
			String llmSettings =
				"  \"openrouter_api_key\": \"\",\n";

			// Insert after the opening brace
			int insertPos = content.indexOf('{');
			if (insertPos >= 0) {
				String newContent = content.substring(0, insertPos + 1) + "\n" +
					llmSettings +
					content.substring(insertPos + 1);
				Files.writeString(settingsPath, newContent);
				logger.debug("LLM API key template added to settings file");
			}
		} catch (IOException e) {
			logger.error("Failed to ensure LLM settings exist", e);
		}
	}

	private static void createDefaultSettings(Path path) {
		// 최소한의 템플릿 - API 키만 입력하면 됨
		// llm_provider, model은 .env 기본값(openrouter, gpt-oss-120b) 사용
		String template = "{\n" +
			"  \"openrouter_api_key\": \"\"\n" +
			"}\n";

		try {
			Files.createDirectories(path.getParent());
			Files.writeString(path, template);
			logger.debug("Created default settings file: {}", path);
		} catch (IOException e) {
			logger.error("Failed to create default settings", e);
		}
	}

	private static void reloadSettings(Shell shell, RuntimeManager manager) {
		logger.debug("Reloading settings");

		if (manager.getStatus() != RuntimeManager.RuntimeStatus.RUNNING) {
			MessageDialog.openWarning(shell, "설정 리로드",
				"Runtime이 실행 중이 아닙니다.\n" +
				"Runtime을 먼저 시작해주세요.");
			return;
		}

		Thread thread = new Thread(() -> {
			HttpURLConnection conn = null;
			try {
				URL url = new URL(manager.getRuntimeUrl() + "/api/settings/reload");
				conn = (HttpURLConnection) url.openConnection();
				conn.setRequestMethod("POST");
				conn.setConnectTimeout(5000);
				conn.setReadTimeout(5000);

				int responseCode = conn.getResponseCode();

				Display.getDefault().asyncExec(() -> {
					if (responseCode == 200) {
						MessageDialog.openInformation(shell, "설정 리로드",
							"설정이 성공적으로 리로드되었습니다.");
					} else if (responseCode == 404) {
						MessageDialog.openWarning(shell, "설정 리로드",
							"설정 리로드 API가 지원되지 않습니다.\n" +
							"Runtime 버전을 확인해주세요.");
					} else {
						MessageDialog.openWarning(shell, "설정 리로드",
							"설정 리로드 실패: HTTP " + responseCode);
					}
				});

			} catch (Exception e) {
				logger.error("Failed to reload settings", e);
				Display.getDefault().asyncExec(() -> {
					MessageDialog.openError(shell, "설정 리로드 실패",
						"설정 리로드에 실패했습니다:\n" + e.getMessage());
				});
			} finally {
				if (conn != null) {
					conn.disconnect();
				}
			}
		}, "Settings-Reload");
		thread.start();
	}

	private static void openConfigFolder(Shell shell) {
		Path configFolder = Paths.get(
			System.getProperty("user.home"),
			DAVIS_CONFIG_DIR
		);

		logger.debug("Opening config folder: {}", configFolder);

		try {
			// Create folder if not exists
			if (!Files.exists(configFolder)) {
				Files.createDirectories(configFolder);
			}

			if (Desktop.isDesktopSupported()) {
				Desktop.getDesktop().open(configFolder.toFile());
			} else {
				// Fallback: show path in dialog
				MessageDialog.openInformation(shell, "Config Folder",
					"Config folder 경로:\n\n" + configFolder.toString());
			}
		} catch (Exception e) {
			logger.error("Failed to open config folder", e);
			MessageDialog.openError(shell, "오류",
				"폴더를 열 수 없습니다:\n" + e.getMessage());
		}
	}

	private static Path getSettingsPath() {
		return Paths.get(
			System.getProperty("user.home"),
			DAVIS_CONFIG_DIR,
			SETTINGS_FILENAME
		);
	}

	private static void startRuntime(Shell shell) {
		logger.debug("Starting runtime from status menu");

		Thread thread = new Thread(() -> {
			try {
				RuntimeManager.getInstance().start();
				Display.getDefault().asyncExec(() -> {
					MessageDialog.openInformation(shell, "Runtime",
						"Runtime이 시작되었습니다.");
				});
			} catch (Exception e) {
				logger.error("Failed to start runtime", e);
				Display.getDefault().asyncExec(() -> {
					MessageDialog.openError(shell, "Runtime 시작 실패",
						"Runtime 시작에 실패했습니다:\n" + e.getMessage());
				});
			}
		}, "Runtime-Start");
		thread.start();
	}

	private static void stopRuntime(Shell shell) {
		logger.debug("Stopping runtime from status menu");

		Thread thread = new Thread(() -> {
			try {
				RuntimeManager.getInstance().stop();
				Display.getDefault().asyncExec(() -> {
					MessageDialog.openInformation(shell, "Runtime",
						"Runtime이 중지되었습니다.");
				});
			} catch (Exception e) {
				logger.error("Failed to stop runtime", e);
				Display.getDefault().asyncExec(() -> {
					MessageDialog.openError(shell, "Runtime 중지 실패",
						"Runtime 중지에 실패했습니다:\n" + e.getMessage());
				});
			}
		}, "Runtime-Stop");
		thread.start();
	}

	private static void restartRuntime(Shell shell) {
		logger.debug("Restarting runtime from status menu");

		Thread thread = new Thread(() -> {
			try {
				RuntimeManager.getInstance().restart();
				Display.getDefault().asyncExec(() -> {
					MessageDialog.openInformation(shell, "Runtime",
						"Runtime이 재시작되었습니다.");
				});
			} catch (Exception e) {
				logger.error("Failed to restart runtime", e);
				Display.getDefault().asyncExec(() -> {
					MessageDialog.openError(shell, "Runtime 재시작 실패",
						"Runtime 재시작에 실패했습니다:\n" + e.getMessage());
				});
			}
		}, "Runtime-Restart");
		thread.start();
	}

	private static void checkForUpdates(Shell shell, RuntimeManager manager) {
		logger.debug("Checking for updates from status menu");

		Thread thread = new Thread(() -> {
			try {
				String installedVersion = manager.getInstalledVersion();
				String availableVersion = manager.getAvailableVersion();

				Display.getDefault().asyncExec(() -> {
					if (availableVersion == null) {
						MessageDialog.openError(shell, "업데이트 확인 실패",
							"서버에서 최신 버전 정보를 가져올 수 없습니다.\n\n" +
							"Admin Backend URL 설정을 확인해주세요.");
						return;
					}

					if (installedVersion != null && installedVersion.equals(availableVersion)) {
						MessageDialog.openInformation(shell, "업데이트 확인",
							"최신 버전을 사용 중입니다.\n\n" +
							"현재 버전: " + installedVersion);
					} else {
						boolean update = MessageDialog.openQuestion(shell, "업데이트 가능",
							"새로운 버전이 있습니다.\n\n" +
							"현재 버전: " + (installedVersion != null ? installedVersion : "알 수 없음") + "\n" +
							"최신 버전: " + availableVersion + "\n\n" +
							"지금 업데이트하시겠습니까?");

						if (update) {
							performDownload(shell, manager, true);
						}
					}
				});
			} catch (Exception e) {
				logger.error("Failed to check for updates", e);
				Display.getDefault().asyncExec(() -> {
					MessageDialog.openError(shell, "업데이트 확인 실패",
						"업데이트 확인에 실패했습니다:\n" + e.getMessage());
				});
			}
		}, "Update-Check");
		thread.start();
	}

	private static void installRuntime(Shell shell, RuntimeManager manager) {
		logger.debug("Installing runtime from status menu");

		boolean confirm = MessageDialog.openQuestion(shell, "Runtime 설치",
			"DAVIS Runtime을 설치하시겠습니까?\n\n" +
			"Admin Backend 서버에서 Runtime을 다운로드합니다.");

		if (confirm) {
			performDownload(shell, manager, false);
		}
	}

	private static void performDownload(Shell shell, RuntimeManager runtimeManager, boolean isUpdate) {
		String jobTitle = isUpdate ? "Runtime 업데이트" : "Runtime 설치";

		Job downloadJob = new Job(jobTitle) {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					monitor.beginTask(jobTitle + " 중...", IProgressMonitor.UNKNOWN);

					// Stop runtime if running
					if (runtimeManager.getStatus() == RuntimeManager.RuntimeStatus.RUNNING) {
						monitor.subTask("Runtime 중지 중...");
						runtimeManager.stop();
					}

					// Download
					monitor.subTask("다운로드 중...");
					runtimeManager.downloadOnly(monitor);

					// Start runtime after download
					monitor.subTask("Runtime 시작 중...");
					runtimeManager.start();

					Display.getDefault().asyncExec(() -> {
						try {
							String version = Files.readString(
								runtimeManager.getRuntimeHome().resolve(".version")).trim();
							MessageDialog.openInformation(shell, jobTitle + " 완료",
								"Runtime이 " + (isUpdate ? "업데이트" : "설치") + "되어 실행 중입니다.\n\n" +
								"버전: " + version);
						} catch (Exception e) {
							MessageDialog.openInformation(shell, jobTitle + " 완료",
								"Runtime이 " + (isUpdate ? "업데이트" : "설치") + "되어 실행 중입니다.");
						}
					});

					return Status.OK_STATUS;
				} catch (Exception e) {
					logger.error("Failed to " + (isUpdate ? "update" : "install") + " runtime", e);
					Display.getDefault().asyncExec(() -> {
						MessageDialog.openError(shell, jobTitle + " 실패",
							jobTitle + "에 실패했습니다:\n" + e.getMessage());
					});
					return Status.CANCEL_STATUS;
				} finally {
					monitor.done();
				}
			}
		};

		downloadJob.setUser(true);
		downloadJob.schedule();
	}

	private static void configureAdminBackendUrl(Shell shell) {
		IPreferenceStore store = DavisCodeUI.getDefault().getPreferenceStore();
		String currentUrl = store.getString(DavisPreferenceConstants.ADMIN_BACKEND_URL);

		if (currentUrl == null || currentUrl.isEmpty()) {
			currentUrl = DavisPreferenceConstants.DEFAULT_ADMIN_BACKEND_URL;
		}

		InputDialog dialog = new InputDialog(
			shell,
			"Admin Backend URL",
			"Runtime 설치/업데이트를 위한 Admin Backend URL을 입력하세요:\n\n" +
			"예: http://10.250.121.100:8080",
			currentUrl,
			newValue -> {
				if (newValue == null || newValue.trim().isEmpty()) {
					return "URL을 입력해주세요.";
				}
				if (!newValue.startsWith("http://") && !newValue.startsWith("https://")) {
					return "URL은 http:// 또는 https://로 시작해야 합니다.";
				}
				return null;
			}
		);

		if (dialog.open() == Window.OK) {
			String newUrl = dialog.getValue().trim();
			// Remove trailing slash if present
			if (newUrl.endsWith("/")) {
				newUrl = newUrl.substring(0, newUrl.length() - 1);
			}
			store.setValue(DavisPreferenceConstants.ADMIN_BACKEND_URL, newUrl);
			logger.debug("Admin Backend URL updated to: {}", newUrl);
			MessageDialog.openInformation(shell, "Admin Backend URL",
				"Admin Backend URL이 저장되었습니다.\n\n" + newUrl);
		}
	}

	/**
	 * 로컬 아카이브 파일에서 Runtime 설치
	 * Admin Backend 없이 수동으로 Runtime을 설치할 때 사용
	 */
	private static void installFromFile(Shell shell, RuntimeManager manager) {
		logger.debug("Opening file dialog for local Runtime installation");

		// FileDialog로 아카이브 파일 선택
		FileDialog fileDialog = new FileDialog(shell, SWT.OPEN);
		fileDialog.setText("Runtime 아카이브 파일 선택");

		// OS에 따라 필터 설정
		String os = System.getProperty("os.name").toLowerCase();
		if (os.contains("win")) {
			fileDialog.setFilterNames(new String[] { "ZIP Archives (*.zip)", "All Files (*.*)" });
			fileDialog.setFilterExtensions(new String[] { "*.zip", "*.*" });
		} else {
			fileDialog.setFilterNames(new String[] {
				"TAR.GZ Archives (*.tar.gz)",
				"ZIP Archives (*.zip)",
				"All Files (*.*)"
			});
			fileDialog.setFilterExtensions(new String[] { "*.tar.gz", "*.zip", "*.*" });
		}

		String selectedFile = fileDialog.open();
		if (selectedFile == null) {
			// 사용자가 취소함
			return;
		}

		Path archiveFile = Paths.get(selectedFile);
		logger.info("Selected archive file for installation: {}", archiveFile);

		// 확인 대화상자
		boolean confirm = MessageDialog.openQuestion(shell, "Runtime 설치",
			"선택한 파일에서 Runtime을 설치하시겠습니까?\n\n" +
			"파일: " + archiveFile.getFileName() + "\n\n" +
			"기존 Runtime이 있으면 덮어씁니다.");

		if (!confirm) {
			return;
		}

		// Job 내부에서 사용할 final 변수
		final RuntimeManager runtimeManager = manager;

		// Job으로 설치 실행
		Job installJob = new Job("로컬 파일에서 Runtime 설치") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				try {
					// Runtime이 실행 중이면 먼저 중지
					if (runtimeManager.getStatus() == RuntimeManager.RuntimeStatus.RUNNING) {
						monitor.subTask("Runtime 중지 중...");
						runtimeManager.stop();
					}

					// 파일에서 설치
					runtimeManager.installFromFile(archiveFile, monitor);

					// 설치 완료 후 Runtime 시작
					monitor.subTask("Runtime 시작 중...");
					runtimeManager.start();

					Display.getDefault().asyncExec(() -> {
						try {
							String version = Files.readString(
								runtimeManager.getRuntimeHome().resolve(".version")).trim();
							MessageDialog.openInformation(shell, "설치 완료",
								"Runtime이 설치되어 실행 중입니다.\n\n" +
								"버전: " + version);
						} catch (Exception e) {
							MessageDialog.openInformation(shell, "설치 완료",
								"Runtime이 설치되어 실행 중입니다.");
						}
					});

					return Status.OK_STATUS;
				} catch (Exception e) {
					logger.error("Failed to install runtime from file", e);
					Display.getDefault().asyncExec(() -> {
						MessageDialog.openError(shell, "설치 실패",
							"Runtime 설치에 실패했습니다:\n" + e.getMessage());
					});
					return Status.CANCEL_STATUS;
				} finally {
					monitor.done();
				}
			}
		};

		installJob.setUser(true);
		installJob.schedule();
	}
}
