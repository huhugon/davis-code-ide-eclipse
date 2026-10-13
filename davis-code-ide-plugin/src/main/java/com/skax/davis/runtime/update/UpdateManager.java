package com.skax.davis.runtime.update;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import java.lang.reflect.InvocationTargetException;
import java.util.List;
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

import com.skax.davis.runtime.ForeignRuntimeInstance;
import com.skax.davis.runtime.ForeignRuntimeScanner;
import com.skax.davis.runtime.ForeignRuntimeShutdownDeclined;
import com.skax.davis.runtime.InstallSequence;
import com.skax.davis.runtime.RuntimeDownloader;
import com.skax.davis.runtime.RuntimeLayout;
import com.skax.davis.runtime.RuntimeManager;
import com.skax.davis.runtime.RuntimeVersionInstall;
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

    /**
     * 다른 IDE의 Runtime 이 graceful shutdown 후 포트를 놓을 때까지 기다리는 시간.
     *
     * <p>자기 런타임을 끌 때 {@code RuntimeManager.stopProcess()} 가 graceful 요청 후
     * {@code destroy()} 로 넘어가기까지 기다리는 10초와 같은 값이다 — 같은 런타임을 상대로
     * 하는 대기이므로 기준을 맞춘다. 정상 흐름에서는 쓰이지 않는 상한이다: 런타임은
     * shutdown 요청에 202 를 즉시 반환하고 0.5초 뒤 스스로 SIGTERM 하므로 보통 1초 안팎에
     * 포트가 풀리고, 폴링이 그 즉시 다음 단계로 넘어간다.</p>
     */
    public static final int FOREIGN_SHUTDOWN_TIMEOUT_SECONDS = 10;

    private final VersionChecker versionChecker;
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
            String platform = versionChecker.getCurrentPlatform();
            VersionInfo currentVersion = versionChecker.getCurrentVersion();
            VersionInfo latestVersion = versionChecker.getLatestVersion(platform);

            if (latestVersion == null) {
                MessageDialog.openWarning(shell, "업데이트 확인 실패",
                    "업데이트를 확인하지 못했습니다.\n\n" +
                    "네트워크 연결과 Admin Backend 설정을 확인해 주세요.");
                return;
            }

            String currentVersionStr = currentVersion != null ? currentVersion.version : "unknown";

            // 2. 업데이트 필요 여부 확인
            boolean updateNeeded = VersionChecker.compareVersions(latestVersion.version, currentVersionStr) != 0;

            if (!updateNeeded) {
                MessageDialog.openInformation(shell, VersionLabels.NO_CHANGE_TITLE,
                    VersionLabels.upToDate(currentVersionStr));
                return;
            }

            // 3. 사용자 확인. 목표는 현재보다 낮을 수도 있으므로(관리자 되돌리기 등) 방향 없이 "현재 A → B 로 변경" 으로 묻는다
            boolean confirmed = VersionLabels.isConfirmed(new MessageDialog(shell, VersionLabels.CHANGE_TITLE, null,
                VersionLabels.versionChange(currentVersionStr, latestVersion.version),
                MessageDialog.QUESTION, VersionLabels.changeButtons(), VersionLabels.CONFIRM_BUTTON_INDEX).open());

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
                MessageDialog.openError(shell, VersionLabels.FAILED_TITLE,
                    VersionLabels.updateFailed(e.getCause().getMessage()));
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
        RuntimeLayout layout = runtimeManager.getLayout();
        // 선택은 기동 전에 바뀐다 — 새 버전으로 기동하지 못하고 끝나면 이 버전으로 되돌린다
        String previousVersion = runtimeManager.getInstalledVersion();
        boolean started = false;

        try {
            monitor.beginTask(VersionLabels.UPDATING_TASK, 100);

            // 1~6. 설치할 버전이 이미 완전한 설치본이면 내려받지 않고 다른 클라이언트 런타임의 종료도 묻지 않는다 — 그
            //    디렉터리를 지우거나 덮어쓰지 않으므로 그 설치본으로 돌고 있는 런타임을 멈출 이유가 없다. 자기 런타임만 멈추고
            //    그 설치본을 쓰게 한다. 아니면 내려받아 검증한 뒤, 설치할 버전의 디렉터리를 잡고 있는 다른 클라이언트 런타임의
            //    종료 동의를 자기 런타임을 끄기 전에 묻는다 — 취소해도 아무것도 망가지지 않는 시점이다.
            Files.createDirectories(layout.getVersionsDir());
            Path downloadFile = layout.getVersionsDir().resolve("davis-runtime.download.eclipse");
            Path targetDir = layout.versionDir(updateInfo.version);
            try {
                InstallSequence.runOrReuse(
                    () -> layout.isCompleteInstall(targetDir),
                    () -> downloadVerified(updateInfo, downloadFile, monitor),
                    () -> {
                        monitor.subTask("실행 중인 다른 Runtime 확인 중...");
                        return runtimeManager.findForeignLiveInstances(updateInfo.version);
                    },
                    foreign -> confirmForeignShutdown(shell, foreign),
                    () -> Files.deleteIfExists(downloadFile),
                    () -> {
                        // 다른 클라이언트 연결·진행 중인 작업이 있으면 자기 런타임을 끄기 전에 묻는다 (ADR-063)
                        if (runtimeManager.getStatus() == RuntimeManager.RuntimeStatus.RUNNING
                                && !runtimeManager.confirmStopIfShared()) {
                            Files.deleteIfExists(downloadFile);
                            throw new ForeignRuntimeShutdownDeclined("다른 연결·진행 중인 작업이 있어 업데이트를 취소했습니다.");
                        }
                        monitor.subTask("Runtime 종료 중...");
                        logger.info("Stopping Runtime for update...");
                        runtimeManager.stop();
                    },
                    // graceful shutdown 만 쓴다 — 남의 클라이언트 세션을 kill 로 끊지 않는다
                    instance -> {
                        monitor.subTask(instance.getDisplayName() + "의 Runtime 종료 중...");
                        logger.info("Stopping foreign runtime: " + instance);
                        return runtimeManager.shutdownForeignInstance(instance, FOREIGN_SHUTDOWN_TIMEOUT_SECONDS);
                    },
                    () -> {
                        // 프로세스 완전 종료 대기
                        Thread.sleep(2000);
                        monitor.worked(10);
                        // 설치 — runtime-versions/<version>/. 다운로드 설치·파일 설치와 같은 함수다: 스테이징에 풀고, CLI 와
                        // 같은 설치 잠금(runtime/.lock) 안에서 들이며, 같은 버전의 완전한 설치본은 지우지 않는다.
                        monitor.subTask("Runtime 설치 중...");
                        logger.info("Installing new Runtime version...");
                        runtimeManager.installArchive(downloadFile, updateInfo.version, monitor);
                    },
                    () -> {
                        logger.info("Runtime " + updateInfo.version + " 이 이미 설치돼 있어 내려받지 않고 그 설치본을 씁니다");
                        RuntimeVersionInstall.reuseExisting(layout, updateInfo.version, monitor::isCanceled);
                    });
            } catch (ForeignRuntimeShutdownDeclined e) {
                logger.info("User cancelled update: " + e.getMessage());
                return Status.CANCEL_STATUS;
            }
            monitor.worked(10);

            // 8. 다운로드 파일 삭제
            Files.deleteIfExists(downloadFile);

            // 9. Runtime 시작
            monitor.subTask("Runtime 시작 중...");
            logger.info("Starting updated Runtime...");
            runtimeManager.start();
            started = true;
            monitor.worked(20);

            // 10. 완료 알림 및 재연결
            final String version = updateInfo.version;
            Display.getDefault().asyncExec(() -> {
                MessageDialog.openInformation(shell, VersionLabels.COMPLETED_TITLE,
                    VersionLabels.updateCompleted(version));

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
            if (!started) {
                restoreSelection(layout, previousVersion, monitor);
            }
            monitor.done();
        }
    }

    /** 바꾼 선택을 되돌린다 — 그대로 두면 꺼진 런타임의 현재 버전이 목표 버전으로 보여 배너로 다시 시도할 수 없다. */
    private void restoreSelection(RuntimeLayout layout, String previousVersion, IProgressMonitor monitor) {
        try {
            if (RuntimeVersionInstall.restoreSelection(layout, previousVersion, monitor::isCanceled)) {
                logger.info("Runtime 을 시작하지 못해 선택을 " + previousVersion + " 으로 되돌렸습니다");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            logger.warn("선택을 " + previousVersion + " 으로 되돌리지 못했습니다: " + e.getMessage());
        }
    }

    /** 런타임을 내려받아 체크섬을 확인한다. 맞지 않으면 내려받은 파일을 지우고 실패한다. */
    private void downloadVerified(VersionInfo updateInfo, Path downloadFile, IProgressMonitor monitor) throws IOException {
        monitor.subTask(VersionLabels.downloading(updateInfo.version));
        RuntimeDownloader downloader = RuntimeDownloader.getInstance(getAdminApiUrl());
        if (downloader == null) {
            throw new IOException("RuntimeDownloader를 사용할 수 없습니다 (standalone 모드)");
        }
        downloader.download(updateInfo.downloadUrl, downloadFile, updateInfo.fileSize, monitor);
        monitor.worked(50);

        monitor.subTask("다운로드 검증 중...");
        if (!downloader.verifyChecksum(downloadFile, updateInfo.sha256)) {
            Files.deleteIfExists(downloadFile);
            throw new IOException("체크섬 검증에 실패했습니다");
        }
        monitor.worked(10);
    }

    /**
     * 다른 IDE의 Runtime 을 종료해도 되는지 사용자에게 묻는다.
     *
     * <p>VSCode 처럼 {@code taskkill /IM} 으로 이름 기준 일괄 kill 하지 않는 이유가 여기 있다 —
     * 그 방식은 다른 IDE에서 작업 중인 세션을 예고 없이 끊는다. 어떤 IDE가 종료되는지 밝히고
     * 동의를 받은 뒤에만 진행한다.</p>
     *
     * <p>종료된 런타임이 자동으로 되살아나지 않는다는 점까지 알린다. Eclipse 는 외부 사망을
     * {@code manuallyStopped} 로 기록해(`RuntimeManager.isProcessRunning()`) 자동 시작
     * 경로를 막으므로, 상대 IDE 에서 사용자가 직접 다시 시작해야 한다.</p>
     *
     * <p>{@code performUpdate} 는 {@code ProgressMonitorDialog.run(fork=true, ...)} 안에서
     * 워커 스레드로 돌기 때문에 다이얼로그는 UI 스레드로 넘겨야 한다. 부모 셸도 워크벤치가
     * 아니라 활성 셸(= 떠 있는 modal 진행 다이얼로그)로 잡는다 — 워크벤치를 부모로 주면
     * 확인창이 modal 진행 다이얼로그 뒤에 가려 사용자가 응답할 수 없다.</p>
     *
     * @return 사용자가 진행에 동의하면 true
     */
    public boolean confirmForeignShutdown(Shell shell, List<ForeignRuntimeInstance> foreign) {
        final String message = ForeignRuntimeScanner.shutdownPrompt(foreign, org.eclipse.core.runtime.Platform.OS_WIN32.equals(org.eclipse.core.runtime.Platform.getOS()))
            + "\n\n종료하고 계속할까요?";

        final boolean[] confirmed = new boolean[1];
        Display.getDefault().syncExec(() -> {
            Shell parent = Display.getDefault().getActiveShell();
            confirmed[0] = VersionLabels.isConfirmed(new MessageDialog(
                parent != null ? parent : shell, "다른 Runtime이 실행 중입니다", null, message,
                MessageDialog.QUESTION, VersionLabels.shutdownButtons(), VersionLabels.CONFIRM_BUTTON_INDEX).open());
        });
        return confirmed[0];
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
            boolean updateNeeded = VersionChecker.compareVersions(latestVersion.version, currentVersionStr) != 0;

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
