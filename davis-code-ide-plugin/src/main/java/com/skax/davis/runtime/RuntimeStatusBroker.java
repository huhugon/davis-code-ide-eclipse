package com.skax.davis.runtime;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CopyOnWriteArrayList;

import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.ui.statusline.StatusLineRuntimeContribution.RuntimeStatus;

/**
 * IDE 전역 Runtime 상태 polling broker.
 *
 * <p>DC-607: 기존엔 각 IWorkbenchWindow의 {@code StatusLineRuntimeContribution}이 자체 polling
 * thread를 띄워 다중 창 환경에서 동일 {@code /health} endpoint를 N배로 호출하던 문제가 있었다.
 * 이 broker는 IDE 전역 singleton으로 polling을 1개만 유지하고, 모든 listener에게 결과를
 * broadcast해 VS Code의 single status bar 패턴과 동등한 동작을 만든다.</p>
 *
 * <p>현재 1차 통합은 {@code StatusLineRuntimeContribution}만 listener로 등록한다.
 * 2차에서 {@code ChatContentView.RuntimeStatusPoller}도 동일 broker를 구독하도록 통합 예정.</p>
 *
 * <p>Lifecycle: 첫 listener 등록 시 lazy start, 마지막 listener 해제 시 자동 stop.</p>
 */
public class RuntimeStatusBroker {

    private static final Logger logger = LoggerFactory.getLogger(RuntimeStatusBroker.class);

    private static final int UPDATE_INTERVAL_MS = 5000;
    private static final RuntimeStatusBroker INSTANCE = new RuntimeStatusBroker();

    public static RuntimeStatusBroker getInstance() {
        return INSTANCE;
    }

    /** Immutable status snapshot delivered to listeners. */
    public static final class Snapshot {
        public final RuntimeStatus status;
        public final String llmProvider;
        public final String llmModel;
        public final String llmError;
        public final String llmStatusMessage;
        public final String llmSetupGuide;
        public final String compatibilityWarning;
        public final String runtimeVersion;
        /**
         * WebSocket 연결 시점의 통신 규약(프로토콜) 호환 경고.
         * {@link #compatibilityWarning}(런타임 바이너리 버전 경고)과 별개 슬롯 — 동시에 뜰 수 있다.
         */
        public final String protocolWarning;

        public Snapshot(RuntimeStatus status, String llmProvider, String llmModel, String llmError,
                        String llmStatusMessage, String llmSetupGuide, String compatibilityWarning,
                        String runtimeVersion, String protocolWarning) {
            this.status = status;
            this.llmProvider = llmProvider;
            this.llmModel = llmModel;
            this.llmError = llmError;
            this.llmStatusMessage = llmStatusMessage;
            this.llmSetupGuide = llmSetupGuide;
            this.compatibilityWarning = compatibilityWarning;
            this.runtimeVersion = runtimeVersion;
            this.protocolWarning = protocolWarning;
        }
    }

    public interface Listener {
        void onStatusChanged(Snapshot snapshot);
    }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile Snapshot currentSnapshot = new Snapshot(RuntimeStatus.UNKNOWN, null, null, null,
        null, null, null, null, null);
    /** 마지막 system/connected 판정 결과. polling과 무관하게 push로만 갱신된다. */
    private volatile String protocolWarning = null;
    private volatile boolean started = false;
    private volatile boolean disposed = false;
    private Runnable pollRunnable;

    private RuntimeStatusBroker() {
        // Singleton
    }

    public synchronized void addListener(Listener listener) {
        if (listener == null) return;
        listeners.add(listener);

        // 즉시 현재 snapshot 전달 (지연 없이 UI 동기화)
        Snapshot snapshot = currentSnapshot;
        try {
            listener.onStatusChanged(snapshot);
        } catch (Exception e) {
            logger.warn("Listener immediate notify failed: {}", e.getMessage());
        }

        // Lazy start
        if (!started) {
            start();
        }
    }

    public synchronized void removeListener(Listener listener) {
        if (listener == null) return;
        listeners.remove(listener);

        // 마지막 listener 해제 시 polling 중단 (resource 절약)
        if (listeners.isEmpty() && started) {
            stop();
        }
    }

    /** Snapshot 즉시 갱신 트리거. Runtime 재시작/재연결 등 외부 이벤트 후 호출. */
    public void forceUpdate() {
        new Thread(this::poll, "RuntimeStatusBroker-Force").start();
    }

    public Snapshot getCurrentSnapshot() {
        return currentSnapshot;
    }

    /**
     * 통신 규약 호환 경고 설정. 호환이면 {@code null}로 해제한다.
     *
     * <p>ChatWebSocketManager가 system/connected 판정 직후 호출한다. polling을 기다리지 않도록
     * 현재 snapshot을 즉시 갱신해 listener에 알린다.</p>
     */
    public void setProtocolWarning(String warning) {
        String previous = this.protocolWarning;
        if (previous == null ? warning == null : previous.equals(warning)) {
            return;
        }
        this.protocolWarning = warning;

        Snapshot base = currentSnapshot;
        Snapshot updated = new Snapshot(base.status, base.llmProvider, base.llmModel, base.llmError,
            base.llmStatusMessage, base.llmSetupGuide, base.compatibilityWarning, base.runtimeVersion,
            warning);
        currentSnapshot = updated;
        notifyListeners(updated);
    }

    private synchronized void start() {
        if (started || disposed) return;
        started = true;
        logger.debug("RuntimeStatusBroker starting");

        // Initial poll (off UI thread, network IO)
        new Thread(this::poll, "RuntimeStatusBroker-Init").start();

        // Schedule periodic
        schedulePoll();
    }

    private synchronized void stop() {
        if (!started) return;
        started = false;
        logger.debug("RuntimeStatusBroker stopping (no active listeners)");

        if (pollRunnable != null) {
            try {
                Display display = Display.getDefault();
                if (display != null && !display.isDisposed()) {
                    display.timerExec(-1, pollRunnable);
                }
            } catch (Exception e) {
                logger.debug("Failed to cancel pollRunnable: {}", e.getMessage());
            }
            pollRunnable = null;
        }
    }

    private void schedulePoll() {
        if (!started || disposed) return;

        pollRunnable = new Runnable() {
            @Override
            public void run() {
                if (!started || disposed) return;
                new Thread(RuntimeStatusBroker.this::poll, "RuntimeStatusBroker-Poll").start();
                if (started && !disposed) {
                    Display.getDefault().timerExec(UPDATE_INTERVAL_MS, this);
                }
            }
        };

        Display.getDefault().timerExec(UPDATE_INTERVAL_MS, pollRunnable);
    }

    private void poll() {
        if (disposed) return;

        RuntimeManager manager = RuntimeManager.getInstance();
        Snapshot newSnapshot = computeSnapshot(manager);
        currentSnapshot = newSnapshot;
        notifyListeners(newSnapshot);
    }

    private void notifyListeners(Snapshot snapshot) {
        for (Listener listener : listeners) {
            try {
                listener.onStatusChanged(snapshot);
            } catch (Exception e) {
                logger.warn("Listener notify failed: {}", e.getMessage());
            }
        }
    }

    // ===== status computation (StatusLineRuntimeContribution에서 이관) =====

    private Snapshot computeSnapshot(RuntimeManager manager) {
        // 호출 중 누적되는 LLM/version 정보용 holder
        String[] llmInfo = new String[] { null, null, null, null, null }; // provider, model, error, statusMsg, setupGuide
        String[] compatInfo = new String[] { null, null }; // warning, version

        RuntimeStatus status = determineStatus(manager, llmInfo, compatInfo);

        return new Snapshot(
            status,
            llmInfo[0], llmInfo[1], llmInfo[2], llmInfo[3], llmInfo[4],
            compatInfo[0], compatInfo[1],
            protocolWarning
        );
    }

    private RuntimeStatus determineStatus(RuntimeManager manager, String[] llmInfo, String[] compatInfo) {
        // External Runtime 모드: 내부 상태 무시, health 체크로만 판단
        if (DavisPreferenceUtil.isRuntimeExternal()) {
            RuntimeStatus healthResult = checkHealthStatus(manager, llmInfo, compatInfo);
            if (healthResult == RuntimeStatus.RUNNING ||
                healthResult == RuntimeStatus.DEGRADED ||
                healthResult == RuntimeStatus.INCOMPATIBLE) {
                return healthResult;
            }
            return RuntimeStatus.STOPPED;
        }

        RuntimeManager.RuntimeStatus internalStatus = manager.getStatus();

        switch (internalStatus) {
            case STARTING: {
                RuntimeStatus startingHealthResult = checkHealthStatus(manager, llmInfo, compatInfo);
                if (startingHealthResult == RuntimeStatus.RUNNING ||
                    startingHealthResult == RuntimeStatus.DEGRADED ||
                    startingHealthResult == RuntimeStatus.INCOMPATIBLE) {
                    manager.syncStatusFromHealth(true);
                    return startingHealthResult;
                }
                return RuntimeStatus.STARTING;
            }
            case RESTARTING: {
                RuntimeStatus restartingHealthResult = checkHealthStatus(manager, llmInfo, compatInfo);
                if (restartingHealthResult == RuntimeStatus.RUNNING ||
                    restartingHealthResult == RuntimeStatus.DEGRADED ||
                    restartingHealthResult == RuntimeStatus.INCOMPATIBLE) {
                    manager.syncStatusFromHealth(true);
                    return restartingHealthResult;
                }
                return RuntimeStatus.RESTARTING;
            }
            case STOPPING:
                return RuntimeStatus.STOPPING;
            case STOPPED: {
                // foreign runtime을 GREEN으로 잘못 표시하지 않도록 self-restart 가드
                if (manager.isStartedByThisSession()) {
                    RuntimeStatus healthResult = checkHealthStatus(manager, llmInfo, compatInfo);
                    if (healthResult == RuntimeStatus.RUNNING ||
                        healthResult == RuntimeStatus.DEGRADED ||
                        healthResult == RuntimeStatus.INCOMPATIBLE) {
                        manager.syncStatusFromHealth(true);
                        return healthResult;
                    }
                }
                return RuntimeStatus.STOPPED;
            }
            case RUNNING:
                return checkHealthStatus(manager, llmInfo, compatInfo);
            default:
                return RuntimeStatus.UNKNOWN;
        }
    }

    private RuntimeStatus checkHealthStatus(RuntimeManager manager, String[] llmInfo, String[] compatInfo) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(manager.getRuntimeUrl() + "/health");
            conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(2000);
            conn.setReadTimeout(2000);
            conn.setRequestMethod("GET");

            int responseCode = conn.getResponseCode();
            if (responseCode == 200) {
                String response = readResponse(conn);
                parseLlmInfo(response, llmInfo);

                // 버전 호환성 체크
                RuntimeManager.CompatibilityResult compat = manager.checkCompatibility();
                compatInfo[1] = compat.runtimeVersion;
                if (!compat.compatible) {
                    compatInfo[0] = compat.message;
                    return RuntimeStatus.INCOMPATIBLE;
                }
                compatInfo[0] = null;

                if (response.contains("\"status\":\"degraded\"") ||
                    response.contains("\"status\": \"degraded\"")) {
                    return RuntimeStatus.DEGRADED;
                }
                return RuntimeStatus.RUNNING;
            }
        } catch (Exception e) {
            logger.debug("Health check failed: {}", e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return RuntimeStatus.ERROR;
    }

    private String readResponse(HttpURLConnection conn) {
        try (BufferedReader reader = new BufferedReader(
                new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            StringBuilder response = new StringBuilder();
            String line;
            while ((line = reader.readLine()) != null) {
                response.append(line);
            }
            return response.toString();
        } catch (Exception e) {
            return "";
        }
    }

    private void parseLlmInfo(String json, String[] llmInfo) {
        llmInfo[0] = extractJsonValue(json, "provider");
        llmInfo[1] = extractJsonValue(json, "model");
        llmInfo[2] = extractJsonValue(json, "error");
        llmInfo[3] = extractJsonValue(json, "status_message");
        llmInfo[4] = extractJsonValue(json, "setup_guide");
    }

    private String extractJsonValue(String json, String key) {
        try {
            String pattern = "\"" + key + "\"\\s*:\\s*\"([^\"]+)\"";
            java.util.regex.Pattern p = java.util.regex.Pattern.compile(pattern);
            java.util.regex.Matcher m = p.matcher(json);
            if (m.find()) {
                return m.group(1);
            }
        } catch (Exception e) {
            // ignore
        }
        return null;
    }
}
