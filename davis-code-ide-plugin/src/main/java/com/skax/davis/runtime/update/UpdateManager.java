package com.skax.davis.runtime.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import java.lang.reflect.InvocationTargetException;
import java.util.concurrent.atomic.AtomicBoolean;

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
    private final AtomicBoolean updateInProgress = new AtomicBoolean(false);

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
        // 중복 진입 가드. 이미 한 번의 업데이트 플로우(다이얼로그·다운로드·설치)가 진행 중이면
        // 신규 트리거는 무시한다. 메뉴/채팅/스케줄러 어느 경로든 동시에 진입해도 modal 중첩을 만들지 않는다.
        if (!updateInProgress.compareAndSet(false, true)) {
            logger.info("Update already in progress; ignoring duplicate trigger");
            return;
        }
        try {
            logger.info("User requested update check");

            // 1. 먼저 버전 체크 (빠른 작업이므로 동기적으로)
            //    매니페스트는 다운로드 URL·sha256 때문에 어차피 필요하다 (설치 아티팩트 출처)
            String platform = versionChecker.getCurrentPlatform();
            VersionInfo currentVersion = versionChecker.getCurrentVersion();
            VersionInfo latestVersion = versionChecker.getLatestVersion(platform);

            if (latestVersion == null) {
                MessageDialog.openWarning(shell, "Version Check Failed",
                    "Failed to check the designated Runtime version.\n\n" +
                    "Please check your network connection and Admin Backend settings.");
                return;
            }

            String currentVersionStr = currentVersion != null ? currentVersion.version : "unknown";

            // 2. 설치 필요 여부는 서버 판정을 따른다 (클라이언트가 버전 크기를 비교하지 않는다)
            boolean updateNeeded = versionChecker.isUpdateNeeded(
                currentVersionStr, platform, latestVersion.version);

            if (!updateNeeded) {
                MessageDialog.openInformation(shell, "Runtime Version Matches",
                    "Runtime matches the version designated by the server.\n\n" +
                    "Current version: " + currentVersionStr);
                return;
            }

            // 3. 사용자 확인
            boolean confirmed = MessageDialog.openQuestion(shell, "Runtime Version Change",
                "The server designates a different Runtime version.\n\n" +
                "Current version: " + currentVersionStr + "\n" +
                "Designated version: " + latestVersion.version + "\n\n" +
                "Do you want to apply it now?\n" +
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
                MessageDialog.openError(shell, "Version Change Failed",
                    "Failed to apply the designated Runtime version:\n" + e.getCause().getMessage());
            } catch (InterruptedException e) {
                logger.info("Update cancelled by user");
                Thread.currentThread().interrupt();
            }
        } finally {
            updateInProgress.set(false);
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
            monitor.beginTask("Applying the designated AXGentic Runtime version", 100);

            // 1. 다운로드
            monitor.subTask("Downloading Runtime " + updateInfo.version + "...");
            Path downloadFile = runtimeHome.resolve("davis-runtime.download.eclipse");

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
                MessageDialog.openInformation(shell, "Version Applied",
                    "Runtime is now on version " + version + ".");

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
     * 사용자 확인 없이 서버 지정 버전과 다른지만 확인하고,
     * 다르면 StatusLine에 표시
     *
     * @return VersionInfo if the designated version differs, null otherwise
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
            boolean updateNeeded = versionChecker.isUpdateNeeded(
                currentVersionStr, platform, latestVersion.version);

            if (updateNeeded) {
                logger.info("Designated version differs: " + currentVersionStr + " -> " + latestVersion.version);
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
     * Runtime 자동 업데이트 직후 ChatView를 새 Runtime 프로세스에 리바인딩한다.
     *
     * <p>DC-608: 기존엔 의도적으로 자동 reconnect를 막고 사용자가 Reconnect 버튼을
     * 눌러야 했다(VS Code parity). 그러나 사용자 입장에서는 업데이트 직후 상태 아이콘이
     * 초록색이 되지 않고 새 채팅 버튼을 눌러야만 연결되는 상황으로, 결함처럼 인지되었다.
     * {@link ChatView#reconnectAfterRuntimeRefresh()}는 이미 수동 설치 경로
     * ({@code InstallFromFileHandler})에서 검증된 강제 재연결 + 상태 폴러 즉시 갱신
     * 절차를 수행한다. 동일 절차를 자동 업데이트 경로에서도 호출해 일관된 UX를 제공한다.</p>
     */
    private void triggerChatViewReconnect() {
        logger.info("Runtime update complete; triggering ChatView reconnect (DC-608).");
        ChatView.reconnectAfterRuntimeRefresh();
    }
}
