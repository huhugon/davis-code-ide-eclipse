package com.skax.davis.runtime.update;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.swt.widgets.Display;

import com.skax.davis.runtime.update.VersionChecker.VersionInfo;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * 주기적으로 Runtime 업데이트를 확인하는 스케줄러
 *
 * IDE 주도 업데이트 아키텍처:
 * - Eclipse 시작 시 초기 체크 (지연 실행)
 * - 설정된 주기(기본 1시간)마다 자동 체크
 * - 업데이트 발견 시 리스너에게 알림
 */
public class UpdateScheduler {

    private static final Logger logger = LoggerFactory.getLogger(UpdateScheduler.class);

    private static UpdateScheduler instance;

    // 기본 체크 주기: 1시간
    private static final long DEFAULT_CHECK_INTERVAL_MINUTES = 60;
    // 초기 체크 지연: 0초 (start 직후 즉시 첫 체크, 이후 1시간 주기)
    private static final long INITIAL_DELAY_SECONDS = 0;

    private final ScheduledExecutorService scheduler;
    private final VersionChecker versionChecker;
    private final AtomicBoolean isRunning;

    private ScheduledFuture<?> scheduledTask;
    private long checkIntervalMinutes;

    // 마지막 확인된 업데이트 정보
    private VersionInfo latestVersion;
    private VersionInfo currentVersion;
    private boolean updateAvailable;

    // 업데이트 알림 리스너
    private UpdateListener updateListener;

    /**
     * 업데이트 알림을 받을 리스너 인터페이스
     */
    public interface UpdateListener {
        /**
         * 설치 버전이 서버 지정 버전과 다를 때 호출
         * @param currentVersion 현재 버전
         * @param latestVersion 서버 지정 버전
         */
        void onUpdateAvailable(VersionInfo currentVersion, VersionInfo latestVersion);

        /**
         * 업데이트 체크가 완료되었을 때 호출 (업데이트 없음)
         * @param currentVersion 현재 버전
         */
        void onNoUpdateAvailable(VersionInfo currentVersion);

        /**
         * 업데이트 체크 실패 시 호출
         * @param error 에러 메시지
         */
        void onUpdateCheckFailed(String error);
    }

    private UpdateScheduler() {
        this.scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "UpdateScheduler");
            t.setDaemon(true);
            return t;
        });
        this.versionChecker = new VersionChecker();
        this.isRunning = new AtomicBoolean(false);
        this.checkIntervalMinutes = DEFAULT_CHECK_INTERVAL_MINUTES;
        this.updateAvailable = false;
    }

    /**
     * 싱글톤 인스턴스 반환
     */
    public static synchronized UpdateScheduler getInstance() {
        if (instance == null) {
            instance = new UpdateScheduler();
        }
        return instance;
    }

    /**
     * 업데이트 리스너 설정
     */
    public void setUpdateListener(UpdateListener listener) {
        this.updateListener = listener;
    }

    /**
     * 스케줄러 시작
     * 자동 업데이트 체크 설정이 비활성화되어 있으면 시작하지 않음
     */
    public void start() {
        // 자동 업데이트 체크 설정 확인
        if (!DavisPreferenceUtil.isRuntimeAutoUpdateCheck()) {
            logger.info("UpdateScheduler not started: auto update check is disabled in preferences");
            return;
        }

        if (isRunning.compareAndSet(false, true)) {
            logger.info("Starting UpdateScheduler (interval: " + checkIntervalMinutes + " minutes)");

            scheduledTask = scheduler.scheduleAtFixedRate(
                this::checkForUpdates,
                INITIAL_DELAY_SECONDS,
                checkIntervalMinutes * 60,
                TimeUnit.SECONDS
            );
        }
    }

    /**
     * 스케줄러 중지
     */
    public void stop() {
        if (isRunning.compareAndSet(true, false)) {
            logger.info("Stopping UpdateScheduler");

            if (scheduledTask != null) {
                scheduledTask.cancel(false);
                scheduledTask = null;
            }
        }
    }

    /**
     * 스케줄러 종료 (리소스 해제)
     */
    public void shutdown() {
        stop();
        scheduler.shutdown();
        try {
            if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                scheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            scheduler.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }

    /**
     * 즉시 업데이트 체크 수행
     */
    public void checkNow() {
        scheduler.execute(this::checkForUpdates);
    }

    /**
     * 체크 주기 변경
     */
    public void setCheckInterval(long minutes) {
        if (minutes < 1) {
            minutes = 1;
        }
        this.checkIntervalMinutes = minutes;

        // 실행 중이면 재시작
        if (isRunning.get()) {
            stop();
            start();
        }
    }

    /**
     * 업데이트 체크 수행
     */
    private void checkForUpdates() {
        logger.debug("Checking for updates...");

        try {
            // 현재 버전 조회
            currentVersion = versionChecker.getCurrentVersion();
            if (currentVersion == null) {
                logger.debug("Cannot determine current version, skipping update check");
                notifyCheckFailed("현재 버전을 확인할 수 없습니다");
                return;
            }

            // 서버 지정 버전 조회 (다운로드 정보 포함 — 설치 아티팩트 출처)
            String platform = versionChecker.getCurrentPlatform();
            latestVersion = versionChecker.getLatestVersion(platform);
            if (latestVersion == null) {
                logger.debug("Cannot determine designated version, skipping update check");
                notifyCheckFailed("서버 지정 버전을 확인할 수 없습니다");
                return;
            }

            // 설치 필요 여부는 서버 판정을 따른다 (클라이언트가 버전 크기를 비교하지 않는다)
            updateAvailable = versionChecker.isUpdateNeeded(
                    currentVersion.version, platform, latestVersion.version);

            logger.info("Update check complete: current=" + currentVersion.version +
                       ", designated=" + latestVersion.version +
                       ", updateAvailable=" + updateAvailable);

            // 리스너에게 알림
            if (updateAvailable) {
                notifyUpdateAvailable();
            } else {
                notifyNoUpdate();
            }

        } catch (Exception e) {
            logger.warn("Update check failed: " + e.getMessage());
            notifyCheckFailed(e.getMessage());
        }
    }

    /**
     * 서버 지정과 다름 알림
     */
    private void notifyUpdateAvailable() {
        if (updateListener != null) {
            Display.getDefault().asyncExec(() -> {
                try {
                    updateListener.onUpdateAvailable(currentVersion, latestVersion);
                } catch (Exception e) {
                    logger.warn("Error notifying update listener: " + e.getMessage());
                }
            });
        }
    }

    /**
     * 업데이트 없음 알림
     */
    private void notifyNoUpdate() {
        if (updateListener != null) {
            Display.getDefault().asyncExec(() -> {
                try {
                    updateListener.onNoUpdateAvailable(currentVersion);
                } catch (Exception e) {
                    logger.warn("Error notifying update listener: " + e.getMessage());
                }
            });
        }
    }

    /**
     * 체크 실패 알림
     */
    private void notifyCheckFailed(String error) {
        if (updateListener != null) {
            Display.getDefault().asyncExec(() -> {
                try {
                    updateListener.onUpdateCheckFailed(error);
                } catch (Exception e) {
                    logger.warn("Error notifying update listener: " + e.getMessage());
                }
            });
        }
    }

    // Getters

    public boolean isUpdateAvailable() {
        return updateAvailable;
    }

    public VersionInfo getLatestVersion() {
        return latestVersion;
    }

    public VersionInfo getCurrentVersion() {
        return currentVersion;
    }

    public boolean isRunning() {
        return isRunning.get();
    }

    /**
     * 업데이트 정보를 JSON 문자열로 반환
     */
    public String getUpdateInfoAsJson() {
        StringBuilder json = new StringBuilder("{");
        json.append("\"update_available\":").append(updateAvailable);

        if (currentVersion != null) {
            json.append(",\"current\":{");
            json.append("\"version\":\"").append(escapeJson(currentVersion.version)).append("\"");
            if (currentVersion.platform != null) {
                json.append(",\"platform\":\"").append(escapeJson(currentVersion.platform)).append("\"");
            }
            json.append("}");
        }

        if (latestVersion != null) {
            json.append(",\"latest\":{");
            json.append("\"version\":\"").append(escapeJson(latestVersion.version)).append("\"");
            if (latestVersion.platform != null) {
                json.append(",\"platform\":\"").append(escapeJson(latestVersion.platform)).append("\"");
            }
            if (latestVersion.downloadUrl != null) {
                json.append(",\"download_url\":\"").append(escapeJson(latestVersion.downloadUrl)).append("\"");
            }
            json.append(",\"file_size\":").append(latestVersion.fileSize);
            json.append("}");
        }

        json.append("}");
        return json.toString();
    }

    private String escapeJson(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "\\r")
                .replace("\t", "\\t");
    }
}
