package com.skax.davis.runtime.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import java.lang.reflect.InvocationTargetException;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.Status;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.ProgressMonitorDialog;
import org.eclipse.jface.operation.IRunnableWithProgress;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.ui.IViewPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PlatformUI;

import com.skax.davis.runtime.RuntimeDownloader;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.update.VersionChecker.VersionInfo;
import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.chat.view.ChatView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * Runtime 업데이트 전체 플로우 관리
 *
 * IDE 주도 업데이트 아키텍처:
 * 1. Runtime 버전 체크 API 호출
 * 2. 업데이트 필요시 다운로드
 * 3. Runtime 정상 종료 요청
 * 4. 기존 바이너리 교체 (백업/롤백 지원)
 * 5. 새 Runtime 시작
 */
public class UpdateManager {

    private static final Logger logger = LoggerFactory.getLogger(UpdateManager.class);

    private final VersionChecker versionChecker;
    private final RuntimeInstaller installer;

    private static UpdateManager INSTANCE;

    /**
     * 싱글톤 인스턴스 반환
     */
    public static UpdateManager getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new UpdateManager();
        }
        return INSTANCE;
    }

    private UpdateManager() {
        this.versionChecker = new VersionChecker();
        this.installer = new RuntimeInstaller();
    }

    /**
     * 업데이트 확인 및 수행 (사용자 확인 포함)
     *
     * @param shell Parent shell for dialogs
     */
    public void checkAndPerformUpdate(Shell shell) {
        logger.info("User requested update check");

        // 1. 먼저 버전 체크 (빠른 작업이므로 동기적으로)
        String platform = versionChecker.getCurrentPlatform();
        VersionInfo currentVersion = versionChecker.getCurrentVersion();
        VersionInfo latestVersion = versionChecker.getLatestVersion(platform);

        if (latestVersion == null) {
            MessageDialog.openWarning(shell, "Update Check Failed",
                "Failed to check for updates.\n\n" +
                "Please check your network connection and Admin Backend settings.");
            return;
        }

        String currentVersionStr = currentVersion != null ? currentVersion.version : "unknown";

        // 2. 업데이트 필요 여부 확인
        boolean updateNeeded = VersionChecker.compareVersions(latestVersion.version, currentVersionStr) > 0;

        if (!updateNeeded) {
            MessageDialog.openInformation(shell, "No Update Available",
                "Runtime is up to date.\n\n" +
                "Current version: " + currentVersionStr);
            return;
        }

        // 3. 사용자 확인
        boolean confirmed = MessageDialog.openQuestion(shell, "Update Available",
            "A new Runtime version is available.\n\n" +
            "Current version: " + currentVersionStr + "\n" +
            "New version: " + latestVersion.version + "\n\n" +
            "Do you want to update now?\n" +
            "(The current session will be interrupted)");

        if (!confirmed) {
            logger.info("User cancelled update");
            return;
        }

        // 4. ProgressMonitorDialog로 업데이트 수행
        final VersionInfo updateInfo = latestVersion;
        try {
            new ProgressMonitorDialog(shell).run(true, true, new IRunnableWithProgress() {
                @Override
                public void run(IProgressMonitor monitor) throws InvocationTargetException, InterruptedException {
                    IStatus status = performUpdate(shell, updateInfo, monitor);
                    if (!status.isOK() && status.getSeverity() == IStatus.ERROR) {
                        throw new InvocationTargetException(status.getException());
                    }
                }
            });
        } catch (InvocationTargetException e) {
            logger.error("Update failed", e.getCause());
            MessageDialog.openError(shell, "Update Failed",
                "Runtime update failed:\n" + e.getCause().getMessage());
        } catch (InterruptedException e) {
            logger.info("Update cancelled by user");
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 업데이트 수행 (사용자 확인 없이)
     *
     * @param shell Parent shell
     * @param updateInfo 업데이트 정보
     * @param monitor Progress monitor
     * @return Status
     */
    private IStatus performUpdate(Shell shell, VersionInfo updateInfo, IProgressMonitor monitor) {
        RuntimeManager runtimeManager = RuntimeManager.getInstance();
        Path runtimeHome = runtimeManager.getRuntimeHome();

        try {
            monitor.beginTask("Updating DAVIS Runtime", 100);

            // 1. 다운로드
            monitor.subTask("Downloading Runtime " + updateInfo.version + "...");
            Path downloadFile = runtimeHome.resolve("davis-runtime.download");

            RuntimeDownloader downloader = RuntimeDownloader.getInstance(getAdminApiUrl());
            if (downloader == null) {
                throw new IOException("RuntimeDownloader not available (standalone mode)");
            }
            downloader.download(updateInfo.downloadUrl, downloadFile, updateInfo.fileSize, monitor);
            monitor.worked(50);

            // 2. 체크섬 검증
            monitor.subTask("Verifying download...");
            boolean valid = downloader.verifyChecksum(downloadFile, updateInfo.sha256);
            if (!valid) {
                Files.deleteIfExists(downloadFile);
                throw new IOException("Checksum verification failed");
            }
            monitor.worked(10);

            // 3. Runtime 종료
            monitor.subTask("Stopping Runtime...");
            logger.info("Stopping Runtime for update...");
            runtimeManager.stop();

            // 프로세스 완전 종료 대기
            Thread.sleep(2000);
            monitor.worked(10);

            // 4. 설치
            monitor.subTask("Installing Runtime...");
            logger.info("Installing new Runtime version...");
            installer.install(downloadFile, runtimeHome, monitor);

            // 5. 버전 정보 저장
            Files.writeString(runtimeHome.resolve(".version"), updateInfo.version);
            monitor.worked(10);

            // 6. 다운로드 파일 삭제
            Files.deleteIfExists(downloadFile);

            // 7. Runtime 시작
            monitor.subTask("Starting Runtime...");
            logger.info("Starting updated Runtime...");
            runtimeManager.start();
            monitor.worked(20);

            // 8. 완료 알림 및 재연결
            final String version = updateInfo.version;
            Display.getDefault().asyncExec(() -> {
                MessageDialog.openInformation(shell, "Update Complete",
                    "Runtime has been updated to version " + version + ".");

                // ChatView 재연결 트리거
                triggerChatViewReconnect();
            });

            logger.info("Runtime update completed successfully to version " + updateInfo.version);
            return Status.OK_STATUS;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.warn("Update interrupted");
            return Status.CANCEL_STATUS;
        } catch (Exception e) {
            logger.error("Update failed", e);
            // 에러는 호출자(checkAndPerformUpdate)에서 처리하도록 Status로 반환
            return new Status(IStatus.ERROR, "com.skax.davis", "Update failed: " + e.getMessage(), e);
        } finally {
            monitor.done();
        }
    }

    /**
     * 백그라운드 업데이트 체크 (Eclipse 시작 시)
     *
     * 사용자 확인 없이 업데이트 가능 여부만 확인하고,
     * 업데이트가 있으면 StatusLine에 표시
     *
     * @return VersionInfo if update available, null otherwise
     */
    public VersionInfo checkForUpdateSilently() {
        try {
            String platform = versionChecker.getCurrentPlatform();
            VersionInfo currentVersion = versionChecker.getCurrentVersion();
            VersionInfo latestVersion = versionChecker.getLatestVersion(platform);

            if (latestVersion == null) {
                return null;
            }

            String currentVersionStr = currentVersion != null ? currentVersion.version : "unknown";
            boolean updateNeeded = VersionChecker.compareVersions(latestVersion.version, currentVersionStr) > 0;

            if (updateNeeded) {
                logger.info("Update available: " + currentVersionStr + " -> " + latestVersion.version);
                return latestVersion;
            }

            return null;
        } catch (Exception e) {
            logger.debug("Silent update check failed: " + e.getMessage());
            return null;
        }
    }

    /**
     * Admin API URL 가져오기
     */
    private String getAdminApiUrl() {
        String url = DavisPreferenceUtil.getAdminBackendUrl();
        if (url == null || url.isBlank()) {
            return "http://localhost:8001/api";
        }

        url = url.replaceAll("/+$", "");
        if (!url.endsWith("/api")) {
            url = url + "/api";
        }

        return url;
    }

    /**
     * ChatView 재연결 트리거
     */
    private void triggerChatViewReconnect() {
        logger.info("[AUTO-RECONNECT] triggerChatViewReconnect called");

        Thread reconnectThread = new Thread(() -> {
            try {
                RuntimeManager runtimeManager = RuntimeManager.getInstance();
                logger.info("[AUTO-RECONNECT] Waiting for runtime to be healthy...");

                boolean healthy = runtimeManager.waitForHealthy(30);
                if (!healthy) {
                    logger.warn("[AUTO-RECONNECT] Runtime did not become healthy within 30 seconds");
                    return;
                }

                logger.info("[AUTO-RECONNECT] Runtime is healthy, triggering ChatView reconnect");

                Display display = Display.getDefault();
                if (display == null || display.isDisposed()) {
                    logger.warn("[AUTO-RECONNECT] Display is null or disposed");
                    return;
                }

                display.asyncExec(() -> {
                    try {
                        IWorkbenchWindow window = PlatformUI.getWorkbench().getActiveWorkbenchWindow();
                        if (window == null) {
                            logger.warn("[AUTO-RECONNECT] window is null");
                            return;
                        }

                        IWorkbenchPage page = window.getActivePage();
                        if (page == null) {
                            logger.warn("[AUTO-RECONNECT] page is null");
                            return;
                        }

                        IViewPart viewPart = page.findView(ChatView.ID);
                        logger.info("[AUTO-RECONNECT] findView result: {}",
                            viewPart != null ? viewPart.getClass().getSimpleName() : "null");

                        if (viewPart instanceof ChatView) {
                            ChatView chatView = (ChatView) viewPart;
                            ChatContentView contentView = chatView.getActiveContentView();

                            if (contentView != null) {
                                logger.info("[AUTO-RECONNECT] Forcing fresh WebSocket connection after update");
                                contentView.getChatViewFacade().getWebSocketFacade().resetReconnectAttempts();
                                boolean result = contentView.getChatViewFacade().getWebSocketFacade().reconnect();
                                logger.info("[AUTO-RECONNECT] reconnect() completed with result: {}", result);
                            } else {
                                logger.warn("[AUTO-RECONNECT] contentView is null");
                            }
                        } else {
                            logger.warn("[AUTO-RECONNECT] viewPart is not ChatView instance: {}",
                                viewPart != null ? viewPart.getClass().getName() : "null");
                        }
                    } catch (Exception e) {
                        logger.error("[AUTO-RECONNECT] Failed: " + e.getMessage(), e);
                    }
                });
            } catch (Exception e) {
                logger.error("[AUTO-RECONNECT] Thread error: " + e.getMessage(), e);
            }
        }, "ChatView-Reconnect-Trigger");

        reconnectThread.setDaemon(true);
        reconnectThread.start();
    }
}
