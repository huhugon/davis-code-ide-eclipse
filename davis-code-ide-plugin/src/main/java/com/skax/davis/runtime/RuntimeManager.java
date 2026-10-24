package com.skax.davis.runtime;

import java.io.BufferedReader;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;


import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Platform;

import com.skax.davis.runtime.status.AdoptedRuntimeDownSyncPolicy;
import com.skax.davis.runtime.status.HealthSyncHandlePolicy;
import com.skax.davis.runtime.update.VersionLabels;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceConstants;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.ui.preference.RuntimePortSetting;

/**
 * DAVIS Runtime 생명주기 관리
 * - 설치: 다운로드 및 실행 파일 배치
 * - 시작: 프로세스 시작 및 헬스 체크
 * - 종료: 정상 종료 및 강제 종료
 * - 업데이트: 버전 확인 및 자동 업데이트
 */
public class RuntimeManager {

    private static final Logger logger = LoggerFactory.getLogger(RuntimeManager.class);
    private static RuntimeManager INSTANCE;

    /**
     * Runtime 상태
     */
    public enum RuntimeStatus {
        STOPPED("중지됨"),
        STARTING("시작 중..."),
        RUNNING("연결됨"),
        STOPPING("종료 중..."),
        RESTARTING("리로드 중...");

        private final String displayName;

        RuntimeStatus(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    /**
     * 포트 충돌 예외.
     * 고정 포트를 다른 프로세스가 쓰고 있거나, 자동 모드에서 8000-8099 에 빈 포트가 없을 때 발생한다.
     * 메시지는 사용자에게 그대로 보여 줄 안내문이다.
     */
    public static class PortConflictException extends Exception {
        private static final long serialVersionUID = 1L;
        private final int port;
        private final String conflictingPid;

        public PortConflictException(String message, int port, String conflictingPid) {
            super(message);
            this.port = port;
            this.conflictingPid = conflictingPid;
        }

        public int getPort() {
            return port;
        }

        public String getConflictingPid() {
            return conflictingPid;
        }
    }

    /**
     * Result of ensureOwnRuntimeBeforeConnect: whether port changed and the port to use.
     * VS Code parity: when user clicks Reconnect, ensure we connect to our own runtime (start on free port if configured port is in use by another process).
     */
    public static class EnsureOwnResult {
        public final boolean portChanged;
        public final int newPort;

        public EnsureOwnResult(boolean portChanged, int newPort) {
            this.portChanged = portChanged;
            this.newPort = newPort;
        }
    }

    // Admin API URL 상수 (반드시 /api/ 경로 포함)
    // 기본값: Dell 개발서버 (localhost:8001은 개발용)
    private static final String DEFAULT_ADMIN_API_URL = DavisPreferenceConstants.DEFAULT_ADMIN_BACKEND_URL + "/api/";
    private static final int DEFAULT_RUNTIME_PORT = 8000;
    /** 런타임에 DAVIS_CONTROLLER 로 넘기고 인스턴스 기록의 controller 로 돌려받는 이 클라이언트의 값. */
    private static final String CONTROLLER_ID = "eclipse";
    /** 현재 설치본·실행 중인 버전 외에 남겨 두는 옛 런타임 버전 개수 (CLI 와 동일). */
    private static final int KEEP_OLD_RUNTIME_VERSIONS = 2;
    /**
     * 새 프로세스가 /health 를 응답할 때까지 기다리는 상한(초). 새 버전 설치 직후 첫 기동은
     * macOS/Windows 서명 검사로 최대 1분 가까이 걸릴 수 있어(DC-2150, CLI 쪽 동일 결함 DC-2146)
     * 여유를 두고 180으로 잡는다. 죽은 프로세스는 이 한도와 무관하게 waitForHealthy 내부의
     * isAlive() 폴링이 한 주기(~1초) 안에 즉시 감지한다.
     */
    private static final int HEALTH_CHECK_TIMEOUT_SECONDS = 180;
    /** 종료 경로에서 자기 연결이 Runtime 에서 빠지길 기다리는 전체 상한(ms) — 조회 1회는 fetchHealth 의 1초 타임아웃. */
    private static final long EXIT_LOAD_BUDGET_MILLIS = 1500;
    /** 핸들 없는 런타임을 끝낸 뒤 포트가 풀리기를 기다리는 상한 — 넘기면 이어지는 기동이 포트 충돌로 안내한다. */
    private static final long PORT_RELEASE_WAIT_MILLIS = 10_000;
    /** 종료 경로의 /health 재조회 간격(ms). */
    private static final long EXIT_LOAD_INTERVAL_MILLIS = 200;

    private Process runtimeProcess;
    private final RuntimeLayout layout;  // 설치 위치 해석 (~/.davis-code/runtime-versions/<ver>, 폴백 ~/.davis-code/runtime)
    private Path instanceDir;  // 인스턴스별 디렉토리 (~/.davis-code/instances/{port}/)
    private int runtimePort = DEFAULT_RUNTIME_PORT;  // 기본값 8000 (필요 시 eclipse.ini에서 override)
    private boolean isRunning = false;
    private String runtimePid = null;  // 외부에서 시작된 Runtime의 PID (트레이 아이콘 등)
    private RuntimeStatus status = RuntimeStatus.STOPPED;  // 현재 상태
    // stopOnExit 제거됨 - 종료 시 정지 여부는 RuntimeManager 가 다른 연결·작업 수로 판정한다 (ADR-063)
    private volatile boolean manuallyStopped = false;  // 사용자가 수동으로 중지했는지 여부
    private volatile boolean startedByThisSession = false;  // start()가 이번 세션에서 성공했는지
    private Integer projectId = null;  // 인증 후 설정되는 프로젝트 ID

    private final AtomicInteger startSequence = new AtomicInteger(0);
    private final AtomicInteger stopSequence = new AtomicInteger(0);
    /** 종료 경로에서 판정을 마치고 종료 요청을 보냈는지 — JVM 종료 훅이 다시 판정하지 않게 한다. */
    private volatile boolean exitShutdownRequested = false;

    /**
     * 싱글톤 인스턴스 반환
     */
    public static RuntimeManager getInstance() {
        if (INSTANCE == null) {
            INSTANCE = new RuntimeManager();
        }
        return INSTANCE;
    }

    private RuntimeManager() {
        String userHome = System.getProperty("user.home");
        this.layout = new RuntimeLayout(Paths.get(userHome), Platform.OS_WIN32.equals(Platform.getOS()));

        this.runtimePort = DavisPreferenceUtil.getRuntimePort();

        // 인스턴스별 디렉토리 설정 (~/.davis-code/instances/{port}/)
        this.instanceDir = Paths.get(userHome, ".davis-code", "instances", String.valueOf(runtimePort));

        // stopOnExit preference 읽기 제거됨 - 종료 시 정지 여부는 RuntimeManager 가 다른 연결·작업 수로 판정한다 (ADR-063)

        logger.debug("RuntimeManager initialized. DataPath: " + layout.getDataPath() + ", Port: " + runtimePort + ", InstanceDir: " + instanceDir);

        // JVM Shutdown Hook 등록 (Eclipse 비정상 종료 시에도 Runtime 프로세스 종료)
        registerShutdownHook();
    }

    /**
     * Get Admin Backend URL from preference store
     * Returns null if not configured (Standalone mode)
     *
     * 이 메서드는 매번 preference store에서 최신 값을 읽어옴 (캐싱 없음)
     * 이를 통해 preference 변경 시 별도 동기화 없이도 항상 최신 값 사용
     */
    private String getAdminApiUrl() {
        String url = DavisPreferenceUtil.getAdminBackendUrl();
        if (url == null || url.isBlank()) {
            return null;  // Standalone 모드 - Admin 서버 미설정
        }

        // Remove trailing slash for consistent processing
        url = url.replaceAll("/+$", "");

        // Ensure /api path is included (user may enter just host:port)
        if (!url.endsWith("/api")) {
            url = url + "/api";
        }

        // Add trailing slash for proper URL concatenation
        return url + "/";
    }

    /**
     * Check if running in standalone mode (no Admin server configured)
     */
    private boolean isStandaloneMode() {
        return getAdminApiUrl() == null;
    }

    /** runtime.json 기록의 launch 객체를 문자열 Map으로 읽는다. 없으면 null. */
    private java.util.Map<String, String> readLaunch(java.util.Map<String, Object> json) {
        Object launch = json.get("launch");
        if (!(launch instanceof java.util.Map)) {
            return null;
        }
        @SuppressWarnings("unchecked")
        java.util.Map<String, Object> raw = (java.util.Map<String, Object>) launch;
        java.util.Map<String, String> result = new java.util.HashMap<>();
        for (String key : new String[] {
                "admin_api_url", "davis_runtime_profile", "total_tool_call_limit",
                "agent_max_model_calls", "chat_recursion_limit"}) {
            if (raw.containsKey(key)) {
                result.put(key, String.valueOf(raw.get(key)));
            }
        }
        return result;
    }

    /** 이 플러그인이 런타임에 주는 기동 설정. null 값은 비교에서 걸러진다. */
    private java.util.Map<String, String> expectedLaunch() {
        java.util.Map<String, String> m = new java.util.HashMap<>();
        // Standalone(Admin URL 미설정)은 명시적 빈 값으로 취급 — null 은 비교에서 빠져
        // 다른 백엔드로 기동한 런타임이 재사용 대상이 된다.
        m.put("admin_api_url", getAdminApiUrl() == null ? "" : getAdminApiUrl());
        m.put("davis_runtime_profile", System.getenv("DAVIS_RUNTIME_PROFILE"));
        m.put("total_tool_call_limit", System.getenv("TOTAL_TOOL_CALL_LIMIT"));
        m.put("agent_max_model_calls", System.getenv("AGENT_MAX_MODEL_CALLS"));
        m.put("chat_recursion_limit", System.getenv("CHAT_RECURSION_LIMIT"));
        return m;
    }

    /**
     * Get base URL without /api path (e.g., http://localhost:8001)
     * Used for URL path manipulation
     * @return Base URL or null if in standalone mode
     */
    private String getBaseUrl() {
        String apiUrl = getAdminApiUrl();
        if (apiUrl == null) {
            return null;  // Standalone 모드
        }
        // Remove trailing slash and /api suffix
        String baseUrl = apiUrl.replaceAll("/+$", "");
        if (baseUrl.endsWith("/api")) {
            baseUrl = baseUrl.substring(0, baseUrl.length() - 4);
        }
        return baseUrl;
    }

    /**
     * Runtime 다운로드만 수행 (자동 시작하지 않음)
     * @param monitor Progress monitor
     * @throws Exception 다운로드 실패 시
     */
    public void downloadOnly(IProgressMonitor monitor) throws Exception {
        monitor.beginTask("Runtime 다운로드 중...", 3);

        try {
            // 1. 데이터 디렉토리 생성
            logger.debug("Creating runtime data directory...");
            Files.createDirectories(layout.getDataPath());
            monitor.worked(1);

            // 2. 다운로드 및 설치
            logger.debug("Downloading runtime...");
            monitor.subTask("Runtime 다운로드 중...");
            downloadAndInstall(monitor);
            monitor.worked(2);

            monitor.done();
            logger.debug("Runtime download completed");

        } catch (ForeignRuntimeShutdownDeclined e) {
            // 실패가 아니라 취소다 — 오류로 기록하지 않고 호출자에게 넘긴다
            monitor.done();
            throw e;
        } catch (Exception e) {
            monitor.done();
            logger.error("Runtime download failed", e);
            throw e;
        }
    }

    /**
     * JVM Shutdown Hook 등록 — Eclipse 가 비정상 종료돼도 이 Eclipse 가 띄운 Runtime 이 남지 않게 한다.
     *
     * <p>종료 대상은 프로세스 핸들이 있는 런타임뿐이다. 핸들이 없는 런타임(다른 창·다른 IDE 가 띄워 채택한
     * 것)은 PID 파일이나 포트로 찾아 죽이지 않는다 — 다른 클라이언트가 쓰고 있을 수 있다. 붙은 연결이
     * 없는 런타임은 런타임의 연결 유휴 감시가 정리한다 (ADR-063 종료 계약).
     *
     * <p>핸들이 있어도 다른 클라이언트 연결이나 백그라운드 잡이 있으면 멈추지 않고 핸들만 놓는다
     * ({@link SharedRuntimeStopPolicy}). 플러그인 정지가 이미 판정해 종료 요청을 보냈으면 다시 판정하지 않는다.
     */
    private void registerShutdownHook() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            logger.debug("Shutdown hook: Checking for Runtime to stop...");

            if (runtimeProcess == null || !runtimeProcess.isAlive()) {
                logger.debug("Shutdown hook: No runtime launched by this Eclipse — leaving port "
                    + runtimePort + " untouched");
                return;
            }
            try {
                if (exitShutdownRequested) {
                    logger.debug("Shutdown hook: Stopping Eclipse-managed runtime process (pid=" + runtimeProcess.pid() + ")...");
                    stopProcess("[HOOK]", true);
                    return;
                }
                // 플러그인 정지를 거치지 않은 종료(신호 등) — 자기 연결이 아직 열려 있을 수 있으니 그 수를 빼고 판정한다
                SharedRuntimeStopPolicy.runExit(this::fetchOwnRuntimeLoad, ownConnectedCount(),
                    EXIT_LOAD_BUDGET_MILLIS, EXIT_LOAD_INTERVAL_MILLIS,
                    () -> stopProcess("[HOOK]", true),
                    load -> detachSharedRuntime("[HOOK]", load));
            } catch (Exception e) {
                logger.error("Shutdown hook: Failed to stop Eclipse-managed runtime", e);
            }
        }, "Runtime-Shutdown-Hook"));
        logger.debug("JVM Shutdown Hook registered for Runtime cleanup");
    }

    // setStopOnExit() 제거됨 - 종료 시 정지 여부는 RuntimeManager 가 다른 연결·작업 수로 판정한다 (ADR-063)

    /**
     * Runtime 초기화 및 시작
     *
     * Fallback 동작:
     * 1. 서버에서 다운로드 시도
     * 2. 다운로드 실패 시 기존 설치된 Runtime 사용
     * 3. 수동 설치된 Runtime도 지원 (.version 파일 없어도 실행 가능)
     * 4. Runtime이 없고 서버도 없으면 → 조용히 스킵 (WebSocket 연결 실패로 처리)
     *
     * @param monitor 진행률 모니터
     * @throws Exception 초기화 실패 시 (Runtime 시작 실패 등)
     */
    public void initialize(IProgressMonitor monitor) throws Exception {
        monitor.beginTask("Runtime 초기화 중...", 4);

        try {
            // 0. 좀비 Runtime 정리 및 기존 Runtime 재사용
            // 고정 모드는 다른 포트의 인스턴스를 채택하지 않는다 — 그 포트의 재접속 여부는 start() 가 판정한다
            int reusablePort = cleanupStaleRuntimes();
            RuntimePortSetting portSetting = DavisPreferenceUtil.getRuntimePortSetting();
            if (reusablePort > 0 && portSetting.isFixed() && reusablePort != portSetting.getPort()) {
                logger.info("Fixed port " + portSetting.getPort() + " — not adopting eclipse runtime on port " + reusablePort);
                reusablePort = -1;
            }
            if (reusablePort > 0) {
                this.runtimePort = reusablePort;
                this.instanceDir = Paths.get(System.getProperty("user.home"), ".davis-code", "instances", String.valueOf(reusablePort));
                if (isHealthy()) {
                    logger.info("Reusing existing eclipse runtime on port " + reusablePort);
                    this.isRunning = true;
                    this.startedByThisSession = true;
                    this.runtimeProcess = null;
                    this.status = RuntimeStatus.RUNNING;
                    monitor.done();
                    return;
                }
            }

            // 1. 데이터 디렉토리 생성
            logger.debug("Creating runtime data directory...");
            Files.createDirectories(layout.getDataPath());
            monitor.worked(1);

            // 2. 설치 확인 및 다운로드 (Fallback 로직 포함)
            boolean runtimeReady = ensureRuntimeAvailable(monitor);

            if (!runtimeReady) {
                // Runtime이 없고 서버에서 다운로드도 불가능한 경우
                // 사용자에게 명확한 안내 제공
                logger.warn("Runtime not available - AI 채팅 기능을 사용할 수 없습니다");
                logger.warn("StatusLine 메뉴에서 'Runtime 로컬 파일로 설치'를 선택하거나,");
                logger.warn("Admin Backend 서버 연결을 확인한 후 Eclipse를 재시작하세요.");
                monitor.done();
                return;
            }

            // 3. 시작
            monitor.subTask("Runtime 시작 중...");
            start();
            monitor.worked(1);

            monitor.done();
            logger.debug("Runtime initialization completed");

        } catch (Exception e) {
            monitor.done();
            logger.error("Runtime initialization failed", e);
            throw e;
        }
    }

    /**
     * Runtime 사용 가능 상태 확보 (Fallback 로직 포함)
     *
     * 우선순위:
     * 1. 서버에서 최신 버전 다운로드 시도
     * 2. 다운로드 실패 시 기존 설치된 Runtime 사용
     * 3. 수동 설치된 Runtime 지원 (.version 파일 없어도 OK)
     *
     * @param monitor 진행률 모니터
     * @return true if Runtime is available, false otherwise
     */
    private boolean ensureRuntimeAvailable(IProgressMonitor monitor) {
        boolean alreadyInstalled = isInstalled();

        // Case 1: 설치되지 않은 경우 - 반드시 다운로드 필요
        if (!alreadyInstalled) {
            logger.debug("Runtime not installed, attempting download...");
            monitor.subTask("Runtime 다운로드 중...");

            try {
                downloadAndInstall(monitor);
                logger.debug("Runtime downloaded and installed successfully");
                return true;
            } catch (ForeignRuntimeShutdownDeclined e) {
                // 실패가 아니라 취소다 — 오류로 기록하지 않는다
                logger.info("Runtime install cancelled: " + e.getMessage());
                return isInstalled();
            } catch (Exception e) {
                logger.error("Failed to download Runtime: " + e.getMessage());
                logger.debug("Checking for manually installed Runtime...");

                // 다운로드 실패 후 수동 설치 확인 (downloadAndInstall이 부분적으로 성공했을 수 있음)
                if (isInstalled()) {
                    logger.debug("Found manually installed or partially downloaded Runtime, using it");
                    monitor.worked(2);
                    return true;
                }

                // 완전히 실패 - 수동 설치 안내 메시지 출력
                logger.error("No Runtime available - download failed and no manual installation found");
                logManualInstallInstructions();
                return false;
            }
        }

        // Case 2: 이미 설치됨 - 업데이트 시도 (실패해도 기존 버전 사용)
        logger.debug("Runtime already installed, checking for updates...");

        if (needsUpdate()) {
            logger.debug("Update available, attempting download...");
            monitor.subTask(VersionLabels.UPDATING_TASK + "...");

            try {
                // 기존 Runtime 종료는 downloadAndInstall 이 다른 IDE 런타임 동의 뒤에 한다
                downloadAndInstall(monitor);
                logger.debug("Runtime updated successfully");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                logger.warn("Update interrupted: " + e.getMessage());
                monitor.worked(2);
            } catch (Exception e) {
                // 업데이트 실패 시 기존 버전 사용 (Graceful degradation)
                logger.warn("Failed to update Runtime: " + e.getMessage());
                logger.debug("Continuing with existing Runtime installation");
                monitor.worked(2);
            }
        } else {
            logger.debug("Runtime is up to date (or update check skipped)");
            monitor.worked(2);
        }

        return true;
    }

    /**
     * Get RuntimeDownloader instance (singleton, cached by URL)
     *
     * URL이 변경되지 않는 한 동일한 인스턴스를 재사용하여 성능 최적화
     * Preference 변경 시 resetInstance()를 호출하여 새 인스턴스 생성 가능
     * 
     * @return RuntimeDownloader or null if in standalone mode
     */
    private RuntimeDownloader getDownloader() {
        String adminApiUrl = getAdminApiUrl();
        if (adminApiUrl == null) {
            logger.debug("Standalone mode - RuntimeDownloader not available");
            return null;
        }
        return RuntimeDownloader.getInstance(adminApiUrl);
    }

    /**
     * Manifest의 다운로드 URL을 현재 설정된 Admin Backend URL로 교체
     *
     * Manifest에 저장된 URL의 host:port가 현재 설정과 다를 수 있으므로
     * path와 query만 추출하여 현재 baseUrl과 조합
     *
     * @param manifestUrl Manifest에서 받은 URL (예: http://localhost:8001/api/...)
     * @return 수정된 URL (예: http://10.250.121.100:8001/api/...)
     */
    private String fixDownloadUrl(String manifestUrl) {
        try {
            java.net.URL url = new java.net.URL(manifestUrl);
            String path = url.getPath();
            String query = url.getQuery();

            // 현재 설정된 base URL 사용
            String fixedUrl = getBaseUrl() + path;
            if (query != null && !query.isEmpty()) {
                fixedUrl += "?" + query;
            }

            logger.debug("Fixed download URL: " + manifestUrl + " -> " + fixedUrl);
            return fixedUrl;
        } catch (Exception e) {
            logger.warn("Failed to fix download URL, using original: " + e.getMessage());
            return manifestUrl;
        }
    }

    /**
     * Eclipse 플랫폼 이름을 배포 시스템 플랫폼 이름으로 매핑
     */
    private String mapPlatformName() {
        String osName = Platform.getOS();
        String osArch = Platform.getOSArch();

        logger.debug("Detected OS: " + osName + ", Arch: " + osArch);

        // Eclipse 플랫폼 → 배포 시스템 플랫폼 매핑
        if (Platform.OS_MACOSX.equals(osName)) {
            if (Platform.ARCH_AARCH64.equals(osArch)) {
                return "macos-arm64";  // Apple Silicon
            } else {
                return "macos-x64";    // Intel Mac
            }
        } else if (Platform.OS_WIN32.equals(osName)) {
            return "windows-x64";
        } else if (Platform.OS_LINUX.equals(osName)) {
            return "linux-x64";
        }

        // 지원하지 않는 플랫폼
        return null;
    }

    /**
     * Runtime 다운로드 및 설치
     * @throws Exception Standalone 모드에서는 Admin 서버 미설정 예외 발생
     */
    private void downloadAndInstall(IProgressMonitor monitor) throws Exception {
        // Standalone 모드 체크
        if (isStandaloneMode()) {
            throw new Exception("Runtime 다운로드 불가: Admin 서버가 설정되지 않았습니다.\n" +
                "Eclipse 설정 > AXGentic Code > Admin Backend URL을 설정해주세요.");
        }

        monitor.beginTask("Runtime 다운로드 및 설치", 100);

        try {
            // 1. Manifest 조회 (최신 버전 확인)
            monitor.subTask("버전 정보 확인 중...");
            boolean stableOnly = isStableOnly();
            logger.debug("Fetching runtime manifest (stableOnly=" + stableOnly + ")...");
            RuntimeManifest manifest = getDownloader().fetchManifest(stableOnly);
            monitor.worked(5);

            // 2. 현재 플랫폼 감지
            String platform = mapPlatformName();
            if (platform == null) {
                throw new IOException("지원하지 않는 플랫폼입니다: " + Platform.getOS() + "/" + Platform.getOSArch());
            }

            RuntimeManifest.PlatformInfo platformInfo = manifest.platforms.get(platform);
            if (platformInfo == null) {
                throw new IOException("플랫폼 " + platform + "에 대한 Runtime이 배포되지 않았습니다.");
            }

            // 3. 설치 — 설치할 버전이 이미 완전한 설치본이면 내려받지 않고 다른 클라이언트 런타임의 종료도 묻지 않는다.
            //    아니면 내려받아 검증한 뒤, 설치 버전 디렉터리를 잡고 있는 다른 클라이언트 런타임의 종료 동의를 자기 런타임을
            //    끄기 전에 받는다. 메뉴의 업데이트(UpdateManager)와 같은 순서다. 거절하면 아무것도 멈추지 않는다.
            Files.createDirectories(layout.getVersionsDir());
            Path downloadFile = layout.getVersionsDir().resolve("davis-runtime.download.eclipse");
            Path targetDir = layout.versionDir(manifest.version);
            InstallSequence.runOrReuse(
                () -> layout.isCompleteInstall(targetDir),
                () -> downloadVerified(platform, platformInfo, downloadFile, monitor),
                () -> {
                    monitor.subTask("실행 중인 다른 Runtime 확인 중...");
                    return findForeignLiveInstances(manifest.version);
                },
                foreign -> com.skax.davis.runtime.update.UpdateManager.getInstance().confirmForeignShutdown(null, foreign),
                () -> Files.deleteIfExists(downloadFile),
                () -> {
                    if (isRunning && !confirmStopIfShared()) {
                        Files.deleteIfExists(downloadFile);
                        throw new ForeignRuntimeShutdownDeclined("다른 연결·진행 중인 작업이 있어 설치를 취소했습니다.");
                    }
                    stopForInstall();
                },
                instance -> shutdownForeignInstance(instance,
                    com.skax.davis.runtime.update.UpdateManager.FOREIGN_SHUTDOWN_TIMEOUT_SECONDS),
                () -> installVerifiedDownload(downloadFile, manifest.version, monitor),
                () -> {
                    logger.info("Runtime " + manifest.version + " 이 이미 설치돼 있어 내려받지 않고 그 설치본을 씁니다");
                    RuntimeVersionInstall.reuseExisting(layout, manifest.version, monitor::isCanceled);
                });

            // .env 파일 생성은 Runtime이 자체적으로 처리 (run.py에서 .env.example 복사)
            // IDE는 환경변수로만 설정을 전달하고, Runtime은 settings.json으로 오버라이드 관리

            monitor.worked(5);
            monitor.done();

            logger.debug("Runtime v" + manifest.version + " 설치 완료");

        } catch (ForeignRuntimeShutdownDeclined e) {
            // 실패가 아니라 취소다 — 오류로 기록하지 않고 호출자에게 넘긴다
            monitor.done();
            throw e;
        } catch (Exception e) {
            monitor.done();
            logger.error("Runtime download failed", e);
            throw e;  // 원본 Exception을 그대로 throw
        }
    }

    /** 런타임을 내려받아 체크섬을 확인한다. 맞지 않으면 내려받은 파일을 지우고 실패한다. */
    private void downloadVerified(String platform, RuntimeManifest.PlatformInfo platformInfo, Path downloadFile,
            IProgressMonitor monitor) throws Exception {
        logger.debug("Downloading runtime for platform: " + platform);
        logger.debug("Download URL from manifest: " + platformInfo.url);
        logger.debug("File size: " + formatBytes(platformInfo.size));

        // 다운로드 URL 수정 (baseUrl로 교체)
        String downloadUrl = fixDownloadUrl(platformInfo.url);
        logger.debug("Corrected download URL: " + downloadUrl);
        monitor.subTask(String.format("Runtime 다운로드 중... (%s)", formatBytes(platformInfo.size)));
        getDownloader().download(downloadUrl, downloadFile, platformInfo.size, monitor);

        monitor.subTask("파일 무결성 확인 중...");
        logger.debug("Verifying file checksum...");
        if (!getDownloader().verifyChecksum(downloadFile, platformInfo.sha256)) {
            Files.deleteIfExists(downloadFile);
            throw new IOException("다운로드한 파일의 체크섬이 일치하지 않습니다");
        }
        monitor.worked(10);
        logger.debug("Checksum verification passed");
    }

    /** 설치 직전에 자기 런타임을 멈춘다 — 실행 중일 때만. 파일 잠금이 풀리도록 잠시 기다린다. */
    private void stopForInstall() throws InterruptedException {
        if (!isRunning) {
            return;
        }
        logger.debug("Stopping existing runtime before install...");
        // 종전 업데이트 경로와 같은 stop() — 핸들 없이 채택한 런타임을 끌지는 명시적 정지 경로 정리에서 정한다
        stop();
        Thread.sleep(2000);
    }

    /** 검증을 마친 내려받은 파일을 runtime-versions/&lt;version&gt;/ 에 들이고 내려받은 파일을 지운다. */
    private void installVerifiedDownload(Path downloadFile, String version, IProgressMonitor monitor) throws Exception {
        try {
            installArchive(downloadFile, version, monitor);
        } finally {
            Files.deleteIfExists(downloadFile);
        }
    }

    /**
     * 아카이브(또는 압축 없는 실행 파일)를 {@code runtime-versions/<version>/} 에 설치한다 — 다운로드 설치·파일 설치·메뉴
     * 업데이트가 모두 이 함수를 거친다.
     *
     * <p>이 설치만 쓰는 스테이징에 풀고 실행 준비를 마친 뒤, 설치 잠금 안에서 버전 디렉터리로 들인다. 같은 버전의 완전한
     * 설치본이 이미 있으면 지우지 않고 그것을 쓰게 한다 — 그 파일로 돌고 있는 런타임(다른 IDE·CLI 포함)이 있을 수 있다.
     * 원본 파일은 건드리지 않는다.
     */
    public RuntimeVersionInstall.Outcome installArchive(Path archive, String version, IProgressMonitor monitor) throws Exception {
        Path staging = RuntimeVersionInstall.createStaging(layout.getVersionsDir());
        try {
            monitor.subTask("압축 해제 중...");
            Path unpacked = staging.resolve("unpacked");
            // 형식은 이름이 아니라 내용(magic bytes)으로 본다 — 브라우저가 name.tar (1).gz 처럼 이름을 바꿔도 설치된다
            String archiveType = ArchiveExtractor.detectType(archive);
            logger.debug("Detected archive type: " + archiveType);
            if (ArchiveExtractor.TYPE_TAR_GZ.equals(archiveType)) {
                extractTarGz(archive, unpacked);
            } else if (ArchiveExtractor.TYPE_ZIP.equals(archiveType)) {
                extractZip(archive, unpacked);
            } else {
                // 압축 없는 단일 실행 파일
                Files.createDirectories(unpacked);
                Files.copy(archive, unpacked.resolve(layout.executableName()));
            }

            Path executable = layout.installedExecutable(unpacked);
            if (executable == null) {
                throw new IOException("압축 해제 후 실행 파일을 찾을 수 없습니다: " + archive.getFileName());
            }
            if (!Platform.OS_WIN32.equals(Platform.getOS())) {
                executable.toFile().setExecutable(true, false);
            }
            // 운영체제 보안 검사는 해제하지 않는다 — 산출물은 서명된 채 나오고, ArchiveExtractor 는 격리 속성을 옮기지 않는다

            // 설치 잠금(commit) 전에 예열한다 — 새 버전 첫 실행의 운영체제 보안 검사를 기동이 아니라 설치 단계에서 치르고,
            // 오래 걸려도 다른 클라이언트의 설치를 막지 않는다. 판정이 아니라서 실패해도 설치를 이어 간다. 검사 결과는
            // 파일 단위라 같은 볼륨 안의 이동 뒤에도 남는다.
            monitor.subTask("런타임 준비 중... 첫 실행 보안 검사로 1분가량 걸릴 수 있습니다.");
            RuntimeWarmUp.Result warmUp = RuntimeWarmUp.warmUp(executable, RuntimeWarmUp.TIMEOUT);
            if (warmUp.isOk()) {
                logger.info("Runtime warm-up finished (" + warmUp.getDetail() + ")");
            } else {
                logger.warn("Runtime warm-up did not finish; keeping the install: " + warmUp.getDetail());
            }

            monitor.subTask("설치 중...");
            RuntimeVersionInstall.Outcome outcome = RuntimeVersionInstall.commit(
                    layout, version, unpacked, monitor::isCanceled, this::pruneOldRuntimeVersions);
            if (outcome == RuntimeVersionInstall.Outcome.KEPT_EXISTING) {
                logger.info("Runtime " + version + " 이 이미 설치돼 있어 지우지 않고 그 설치본을 씁니다");
            }
            return outcome;
        } finally {
            RuntimeVersionInstall.deleteStaging(staging);
        }
    }

    /**
     * 로컬 파일에서 Runtime 설치
     * Admin Backend 없이 수동으로 Runtime을 설치할 때 사용
     * Admin 서버가 설정돼 있으면 풀기 전에 배포된 같은 버전의 체크섬과 대조한다 (조회할 수 없으면 건너뛴다)
     *
     * @param archiveFile tar.gz 또는 zip 아카이브 파일 경로
     * @param monitor 진행률 모니터
     * @throws Exception 설치 실패 시
     */
    public void installFromFile(Path archiveFile, IProgressMonitor monitor) throws Exception {
        monitor.beginTask("로컬 파일에서 Runtime 설치 중...", 100);

        try {
            // 1. 파일 존재 확인
            if (!Files.exists(archiveFile)) {
                throw new Exception("파일을 찾을 수 없습니다: " + archiveFile);
            }
            monitor.worked(5);

            // 2. 파일명에서 버전 추출 — 디렉터리 이름으로 쓸 수 없는 버전이면 여기서 중단한다
            String filename = archiveFile.getFileName().toString();
            String version = RuntimeArchiveName.versionOf(filename);
            logger.debug("Extracted version from filename: " + version);
            monitor.worked(5);

            // 2-1. 배포된 같은 버전의 체크섬과 대조 — 설치 디렉토리를 비우기 전에 한다
            monitor.subTask("파일 무결성 확인 중...");
            verifyAgainstPublishedChecksum(archiveFile, version);

            // 3. 형식 확인 — 압축본은 내용(magic bytes)으로 보고, 압축이 아니면 확장자 없는 실행 파일만 받는다
            String archiveType = ArchiveExtractor.detectType(archiveFile);
            if (!ArchiveExtractor.TYPE_TAR_GZ.equals(archiveType) && !ArchiveExtractor.TYPE_ZIP.equals(archiveType)
                    && filename.contains(".")) {
                throw new Exception("지원하지 않는 파일 형식입니다. tar.gz, zip 또는 실행 파일만 지원됩니다.");
            }
            monitor.worked(10);

            // 4. 설치 — 같은 버전의 완전한 설치본이 있으면 지우지 않는다(실행 중인 런타임이 쓰고 있을 수 있다)
            monitor.subTask("아카이브 추출 중...");
            installArchive(archiveFile, version, monitor);
            monitor.worked(60);

            // 5. 설치 확인
            if (!isInstalled()) {
                throw new Exception("설치 후 실행 파일을 찾을 수 없습니다: " + getRuntimeExecutable());
            }
            monitor.worked(10);

            monitor.done();
            logger.debug("Runtime v" + version + " 로컬 파일에서 설치 완료");

        } catch (Exception e) {
            monitor.done();
            logger.error("Local file installation failed", e);
            throw e;
        }
    }

    /**
     * 선택한 파일을 배포된 같은 버전 Runtime 의 sha256 과 대조한다. 일치하지 않으면 예외를 던진다.
     * Admin 서버 미설정·버전 미상·미지원 플랫폼·매니페스트 조회 실패면 대조를 건너뛰고 사유를 로그에 남긴다 —
     * 에어갭 환경의 수동 설치는 계속 되어야 한다.
     */
    private void verifyAgainstPublishedChecksum(Path archiveFile, String version) throws Exception {
        String adminApiUrl = getAdminApiUrl();
        if (adminApiUrl == null) {
            logger.info("체크섬 대조 건너뜀: Admin 서버가 설정되지 않았습니다 (Standalone)");
            return;
        }
        if (RuntimeArchiveName.LOCAL_VERSION.equals(version)) {
            logger.info("체크섬 대조 건너뜀: 파일명에서 버전을 알 수 없습니다");
            return;
        }
        String platform = mapPlatformName();
        if (platform == null) {
            logger.warn("체크섬 대조 건너뜀: 지원하지 않는 플랫폼입니다: " + Platform.getOS() + "/" + Platform.getOSArch());
            return;
        }
        StringBuilder failureReason = new StringBuilder();
        String expectedSha256 =
                ManifestChecksumLookup.expectedSha256(adminApiUrl, version, platform, failureReason::append);
        if (expectedSha256.isBlank()) {
            logger.warn("체크섬 대조 건너뜀: 배포 매니페스트에서 Runtime " + version + " (" + platform
                    + ") 의 체크섬을 확인하지 못했습니다 — " + failureReason);
            return;
        }
        if (!getDownloader().verifyChecksum(archiveFile, expectedSha256)) {
            throw new Exception("선택한 파일이 배포된 Runtime " + version
                    + " 과(와) 일치하지 않습니다 (체크섬 불일치). 설치하지 않았습니다.");
        }
        logger.info("체크섬 대조 통과: Runtime " + version + " (" + platform + ")");
    }

    /**
     * 설치 성공 직후 옛 버전의 설치 산출물을 정리한다. 실행 중인 런타임이 쓰는 버전은 인스턴스 기록의
     * 실행 파일 경로로 알아내 남긴다. 정리 실패는 설치 결과에 영향을 주지 않는다.
     */
    public void pruneOldRuntimeVersions() {
        try {
            RuntimeLayout.PruneResult result =
                    layout.pruneOldVersions(KEEP_OLD_RUNTIME_VERSIONS, collectInUseRuntimeDirs());
            if (!result.removed.isEmpty()) {
                logger.info("옛 Runtime 버전 삭제: " + String.join(", ", result.removed));
            }
            if (!result.trimmed.isEmpty()) {
                // 지우지 않은 것을 지웠다고 적으면 디스크를 보는 사람이 원인을 다른 데서 찾는다.
                logger.info("사용자 데이터가 있어 설치 산출물만 지우고 남긴 옛 Runtime 버전: "
                        + String.join(", ", result.trimmed));
            }
        } catch (RuntimeException e) {
            logger.warn("옛 Runtime 버전 정리 실패: " + e.getMessage());
        }
    }

    /**
     * 실행 중인 런타임의 실행 파일 디렉터리 목록. {@code instances/<port>/runtime.json} 의 {@code executable}
     * 필드를 읽는다. 읽지 못하거나 필드가 없으면 그 인스턴스는 제외하고, 인스턴스 디렉터리가 없으면 빈 목록이다.
     */
    private static List<Path> collectInUseRuntimeDirs() {
        Set<Path> dirs = new LinkedHashSet<>();
        Path instancesDir = Paths.get(System.getProperty("user.home"), ".davis-code", "instances");
        try (DirectoryStream<Path> ports = Files.newDirectoryStream(instancesDir, Files::isDirectory)) {
            for (Path port : ports) {
                try {
                    @SuppressWarnings("unchecked")
                    Map<String, Object> json = new com.fasterxml.jackson.databind.ObjectMapper()
                            .readValue(Files.readString(port.resolve("runtime.json")), Map.class);
                    Object executable = json.get("executable");
                    if (executable instanceof String && !((String) executable).isEmpty()) {
                        Path parent = Paths.get((String) executable).getParent();
                        if (parent != null) {
                            dirs.add(parent);
                        }
                    }
                } catch (IOException | RuntimeException e) {
                    // 이 인스턴스는 판단에서 제외한다.
                }
            }
        } catch (IOException | RuntimeException e) {
            // 인스턴스 디렉터리가 없으면 실행 중인 것도 없다.
        }
        return new ArrayList<>(dirs);
    }

    /**
     * 설치 여부 확인
     */
    public boolean isInstalled() {
        RuntimeLayout.Installation installation = layout.resolve();
        boolean installed = installation != null && Files.isExecutable(installation.executable);
        logger.debug("Runtime installed: " + installed);
        return installed;
    }

    /**
     * 업데이트 필요 여부 확인
     *
     * 동작:
     * - .version 파일이 없으면: 수동 설치로 간주하고 업데이트 불필요 (false)
     * - 서버 연결 실패 시: 업데이트 불필요로 간주 (false)
     * - 버전 비교 후 다르면: 업데이트 필요 (true)
     */
    public boolean needsUpdate() {
        try {
            // Standalone 모드에서는 업데이트 체크 불가
            if (isStandaloneMode()) {
                logger.debug("Standalone mode - update check skipped");
                return false;
            }

            // 로컬 버전 확인
            String localVersion = getInstalledVersion();
            if (localVersion == null || RuntimeLayout.MANUAL_VERSION.equals(localVersion)) {
                // .version 파일이 없으면 수동 설치로 간주
                // 수동 설치된 Runtime은 자동 업데이트하지 않음
                logger.debug("Version file not found - assuming manual installation, skipping update");
                return false;
            }

            // 서버 버전 확인 (stable_only 설정 적용)
            boolean stableOnly = isStableOnly();
            RuntimeManifest manifest = getDownloader().fetchManifest(stableOnly);
            String remoteVersion = manifest.version;

            boolean updateNeeded = !localVersion.equals(remoteVersion);
            logger.debug("Version check - Local: " + localVersion + ", Remote: " + remoteVersion + ", Update needed: " + updateNeeded);

            return updateNeeded;

        } catch (Exception e) {
            // 네트워크 오류 시 업데이트 불필요로 간주
            logger.warn("Failed to check for updates: " + e.getMessage());
            return false;
        }
    }

    /**
     * 수동 설치 안내 메시지 출력
     * Admin Backend에 접근할 수 없는 환경에서 Runtime을 수동으로 설치하는 방법 안내
     */
    private void logManualInstallInstructions() {
        String platform = mapPlatformName();
        String platformDisplay = platform != null ? platform : Platform.getOS() + "/" + Platform.getOSArch();
        String fileExtension = Platform.OS_WIN32.equals(Platform.getOS()) ? ".zip" : ".tar.gz";

        logger.warn("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        logger.warn("⚠️ Runtime 다운로드 실패 - 수동 설치 필요");
        logger.warn("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        logger.warn("");
        logger.warn("Admin Backend 서버에 접근할 수 없습니다.");
        logger.warn("네트워크 연결을 확인하거나, 아래 방법으로 Runtime을 수동 설치하세요:");
        logger.warn("");
        logger.warn("【 수동 설치 방법 】");
        logger.warn("");
        logger.warn("1. Runtime 파일 다운로드");
        logger.warn("   - 다운로드 파일: davis-runtime-<버전>-" + platformDisplay + fileExtension);
        logger.warn("   - 다운로드 경로: Admin Backend 또는 내부 배포 서버에서 다운로드");
        logger.warn("");
        logger.warn("2. 파일 압축 해제");
        logger.warn("   - 압축 해제 위치: " + layout.getDataPath());
        logger.warn("   - 해제 후 davis-runtime" + (Platform.OS_WIN32.equals(Platform.getOS()) ? ".exe" : "") + " 파일이 있어야 합니다");
        logger.warn("");
        logger.warn("3. Eclipse 재시작");
        logger.warn("   - Eclipse를 재시작하면 Runtime이 자동으로 감지됩니다");
        logger.warn("");
        logger.warn("【 StatusLine 메뉴 사용 】");
        logger.warn("");
        logger.warn("Eclipse 하단 StatusLine에서 DAVIS 아이콘을 클릭하여:");
        logger.warn("   - 'Runtime 로컬 파일로 설치' 메뉴를 선택");
        logger.warn("   - 다운로드한 " + fileExtension + " 파일을 선택");
        logger.warn("");
        logger.warn("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
    }

    /**
     * 현재 설치된 Runtime 버전 반환
     * @return 설치된 버전 문자열, 수동 설치인 경우 "manual", 설치되지 않았으면 null
     */
    public String getInstalledVersion() {
        RuntimeLayout.Installation installation = layout.resolve();
        return installation != null ? installation.version : null;
    }

    /**
     * 서버에서 사용 가능한 최신 Runtime 버전 반환
     * @return 사용 가능한 최신 버전 문자열, Standalone 모드이거나 가져오기 실패 시 null
     */
    public String getAvailableVersion() {
        // Standalone 모드에서는 버전 확인 불가
        if (isStandaloneMode()) {
            logger.debug("Standalone mode - available version check skipped");
            return null;
        }

        try {
            boolean stableOnly = isStableOnly();
            RuntimeManifest manifest = getDownloader().fetchManifest(stableOnly);
            return manifest.version;
        } catch (Exception e) {
            logger.warn("Failed to fetch available version: " + e.getMessage());
            return null;
        }
    }

    // ========== 버전 호환성 체크 ==========

    /**
     * 호환성 체크 결과
     */
    public static class CompatibilityResult {
        public final boolean compatible;
        public final String runtimeVersion;
        public final String minRequiredVersion;
        public final String message;

        public CompatibilityResult(boolean compatible, String runtimeVersion,
                                   String minRequiredVersion, String message) {
            this.compatible = compatible;
            this.runtimeVersion = runtimeVersion;
            this.minRequiredVersion = minRequiredVersion;
            this.message = message;
        }
    }

    /**
     * Runtime /info 엔드포인트에서 버전 정보 조회
     * @return Runtime 버전 문자열, 조회 실패 시 null
     */
    public String getRuntimeVersionFromInfo() {
        String json = readInfoBody(runtimePort);
        if (json == null) {
            return null;
        }
        // 간단한 JSON 파싱 ("version": "2.0.0")
        int versionIdx = json.indexOf("\"version\"");
        if (versionIdx >= 0) {
            int colonIdx = json.indexOf(":", versionIdx);
            int startQuote = json.indexOf("\"", colonIdx);
            int endQuote = json.indexOf("\"", startQuote + 1);
            if (startQuote >= 0 && endQuote > startQuote) {
                return json.substring(startQuote + 1, endQuote);
            }
        }
        return null;
    }

    /**
     * 그 포트의 Runtime /info 를 한 번 조회해 기능 플래그(턴 도중 입력, ADR-071)와 통신 규약 버전을 함께 해석한다.
     * 조회 실패는 {@link RuntimeFeatures#NONE} — 기능 없음, 규약 판정 UNKNOWN. 네트워크 호출이므로 UI 스레드 금지.
     */
    public RuntimeFeatures fetchRuntimeFeatures(int port) {
        return RuntimeFeatures.parse(readInfoBody(port));
    }

    /** 그 포트의 /info 응답 본문(200 일 때만). 실패 시 null — 호출자는 예외를 받지 않는다. */
    private String readInfoBody(int port) {
        try {
            URL url = new URL("http://127.0.0.1:" + port + "/info");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setConnectTimeout(3000);
            conn.setReadTimeout(3000);
            conn.setRequestMethod("GET");

            if (conn.getResponseCode() == 200) {
                try (BufferedReader reader = new BufferedReader(
                        new InputStreamReader(conn.getInputStream()))) {
                    StringBuilder response = new StringBuilder();
                    String line;
                    while ((line = reader.readLine()) != null) {
                        response.append(line);
                    }
                    return response.toString();
                }
            }
        } catch (Exception e) {
            logger.debug("Failed to read runtime /info: " + e.getMessage());
        }
        return null;
    }

    /**
     * 현재 Runtime이 플러그인과 호환되는지 확인
     *
     * @return 호환성 체크 결과
     */
    public CompatibilityResult checkCompatibility() {
        String minRequired = com.skax.davis.DavisPluginConstants.MIN_RUNTIME_VERSION;

        // Runtime이 실행 중이 아니면 체크 불가
        if (status != RuntimeStatus.RUNNING) {
            return new CompatibilityResult(true, null, minRequired,
                "Runtime이 실행 중이 아닙니다.");
        }

        // Runtime 버전 조회
        String runtimeVersion = getRuntimeVersionFromInfo();
        if (runtimeVersion == null) {
            // 버전 조회 실패 - 일단 호환으로 처리 (구버전 Runtime일 수 있음)
            logger.warn("Could not retrieve Runtime version - assuming compatible");
            return new CompatibilityResult(true, "unknown", minRequired,
                VersionLabels.VERSION_UNKNOWN);
        }

        // 버전 비교
        int comparison = compareVersions(runtimeVersion, minRequired);
        if (comparison < 0) {
            // Runtime 버전이 최소 요구 버전보다 낮음
            String message = VersionLabels.tooOld(runtimeVersion, minRequired);
            logger.warn("Runtime version " + runtimeVersion + " is below minimum required " + minRequired);
            return new CompatibilityResult(false, runtimeVersion, minRequired, message);
        }

        logger.debug("Runtime version " + runtimeVersion + " is compatible (min: " + minRequired + ")");
        return new CompatibilityResult(true, runtimeVersion, minRequired, "호환됩니다.");
    }

    /**
     * 두 버전 문자열 비교
     *
     * 지원하는 형식:
     * - 표준 SemVer: "2.0.0", "2.1.0"
     * - 타임스탬프 빌드: "2.0.0.202601090946"
     * - 프리릴리스: "2.0.0-SNAPSHOT", "2.0.0-rc1"
     *
     * @param v1 첫 번째 버전
     * @param v2 두 번째 버전
     * @return v1 < v2이면 음수, v1 == v2이면 0, v1 > v2이면 양수
     */
    public static int compareVersions(String v1, String v2) {
        if (v1 == null && v2 == null) return 0;
        if (v1 == null) return -1;
        if (v2 == null) return 1;

        // 특수 버전 처리
        if ("manual".equals(v1) || "local".equals(v1)) {
            // 수동/로컬 설치는 항상 호환으로 처리
            return 0;
        }

        // 프리릴리스 접미사 분리 (-SNAPSHOT, -rc1 등)
        String[] parts1 = v1.split("-", 2);
        String[] parts2 = v2.split("-", 2);
        String base1 = parts1[0];
        String base2 = parts2[0];
        String suffix1 = parts1.length > 1 ? parts1[1] : null;
        String suffix2 = parts2.length > 1 ? parts2[1] : null;

        // 기본 버전 비교 (숫자 부분)
        String[] nums1 = base1.split("\\.");
        String[] nums2 = base2.split("\\.");
        int maxLen = Math.max(nums1.length, nums2.length);

        for (int i = 0; i < maxLen; i++) {
            long n1 = i < nums1.length ? parseLong(nums1[i]) : 0;
            long n2 = i < nums2.length ? parseLong(nums2[i]) : 0;
            if (n1 != n2) {
                return Long.compare(n1, n2);
            }
        }

        // 기본 버전이 같으면 접미사 비교
        // 접미사가 없는 버전이 프리릴리스보다 높음 (2.0.0 > 2.0.0-SNAPSHOT)
        if (suffix1 == null && suffix2 != null) return 1;
        if (suffix1 != null && suffix2 == null) return -1;
        if (suffix1 != null && suffix2 != null) {
            return suffix1.compareTo(suffix2);
        }

        return 0;
    }

    private static long parseLong(String s) {
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * 현재 쓸 실행 파일. 설치 위치 해석은 {@link RuntimeLayout#resolve()} 한 곳에서 한다.
     * 설치본이 없으면 null.
     */
    private Path getRuntimeExecutable() {
        RuntimeLayout.Installation installation = layout.resolve();
        return installation != null ? installation.executable : null;
    }

    /**
     * Runtime 시작 (Thread-safe with synchronized)
     */
    public synchronized void start() throws Exception {
        // External Runtime 모드: IDE가 프로세스를 시작하지 않음
        if (DavisPreferenceUtil.isRuntimeExternal()) {
            logger.info("External Runtime mode — skipping start");
            return;
        }

        String startContext = buildContextId("START", startSequence.incrementAndGet());
        logLifecycle(startContext, "Start requested (installed=" + isInstalled() + ", executable=" + getRuntimeExecutable() + ", port=" + runtimePort + ")");
        logLifecycle(startContext, "State before start: " + buildStateSnapshot());

        boolean haveProcessHandle = (runtimeProcess != null || runtimePid != null);
        if (isRunning && haveProcessHandle) {
            logLifecycle(startContext, "Runtime already running, skipping start");
            return;
        }
        if (isRunning && !haveProcessHandle) {
            isRunning = false;
            status = RuntimeStatus.STOPPED;
        }

        manuallyStopped = false;
        status = RuntimeStatus.STARTING;
        logLifecycle(startContext, "Runtime status changed to STARTING");

        // Use port from preferences so restart after "Apply" with new port uses that port
        int preferredPort = DavisPreferenceUtil.getRuntimePort();
        this.runtimePort = preferredPort;
        this.instanceDir = Paths.get(System.getProperty("user.home"), ".davis-code", "instances", String.valueOf(preferredPort));
        logLifecycle(startContext, "Using port from preferences: " + preferredPort);

        try {
            Path executable = getRuntimeExecutable();
            if (executable == null || !Files.exists(executable)) {
                throw new FileNotFoundException("Runtime이 설치되지 않았습니다: " + layout.getVersionsDir() + " 또는 " + layout.getDataPath());
            }

            // STEP 1: Port conflict resolution (before any health check).
            // 자동 모드는 빈 포트를 고르고(고른 포트는 저장하지 않는다), 고정 모드는 그 포트만 쓴다 — StartPortDecision
            boolean portFixed = DavisPreferenceUtil.isRuntimePortFixed();
            boolean hasProcessHandle = (runtimeProcess != null || runtimePid != null);
            final int configuredPort = runtimePort;
            boolean portInUse = isPortInUse(configuredPort);
            Map<String, Object> record = null;
            StartPortDecision.Occupant occupant = null;
            if (portFixed && portInUse && !hasProcessHandle) {
                record = readInstanceRecord(configuredPort);
                occupant = StartPortDecision.identify(record, CONTROLLER_ID, getInstalledVersion(),
                        record != null && SharedRuntimeReusePolicy.launchMatches(readLaunch(record), expectedLaunch()),
                        (pid, rec) -> recordMatchesPortProcess(configuredPort, pid, rec));
                // 이 HOME 에 기록이 없어도 AXGentic Runtime 이 응답하면 다른 HOME·다른 IDE 의 Runtime 이다 — 다른 프로그램으로 안내하지 않는다
                if (occupant == StartPortDecision.Occupant.NO_RECORD
                        && StartPortDecision.isRuntimeHealth(fetchHealth(configuredPort))) {
                    occupant = StartPortDecision.Occupant.FOREIGN_RUNTIME;
                }
            }
            StartPortDecision.Action action = StartPortDecision.decide(portFixed, portInUse, hasProcessHandle, occupant);
            // 이전 Eclipse 가 띄운 런타임이 다른 버전·기동 설정으로 남아 있으면 이 Eclipse 의 것으로 보고 교체한다
            if (action == StartPortDecision.Action.CONFLICT && occupant == StartPortDecision.Occupant.INCOMPATIBLE
                    && isOrphanedOwnRuntime(configuredPort, record)) {
                action = replaceOrphanedRuntime(startContext, configuredPort);
            }

            if (action == StartPortDecision.Action.ADOPT) {
                logLifecycle(startContext, "Fixed port " + configuredPort
                        + " is used by this Eclipse's compatible runtime (pid=" + PortRuntimeStopGuard.recordPid(record)
                        + "), reconnecting without launching");
                isRunning = true;
                startedByThisSession = true;
                status = RuntimeStatus.RUNNING;
                return;
            }
            if (action == StartPortDecision.Action.CONFLICT) {
                Object controller = record != null ? record.get("controller") : null;
                logLifecycle(startContext, "Fixed port " + configuredPort + " is in use (" + occupant
                        + ", controller=" + controller + "); not switching port, not killing the occupant");
                status = RuntimeStatus.STOPPED;
                throw new PortConflictException(
                    StartPortDecision.conflictMessage(configuredPort, occupant,
                            controller instanceof String ? (String) controller : null),
                    configuredPort, null
                );
            }
            if (action == StartPortDecision.Action.PICK_FREE_PORT) {
                logLifecycle(startContext, "Port " + runtimePort + " is in use and no process handle, finding free port...");
                int freePort = findFreePort();
                if (freePort < 0) {
                    status = RuntimeStatus.STOPPED;
                    throw new PortConflictException(
                        "8000-8099 범위에서 사용 가능한 포트를 찾을 수 없습니다.\n" +
                        "다른 프로세스가 포트를 사용 중인지 확인하세요.",
                        runtimePort, null
                    );
                }
                logger.info("Automatic port allocation: {} -> {}", runtimePort, freePort);
                this.runtimePort = freePort;
                this.instanceDir = Paths.get(System.getProperty("user.home"), ".davis-code", "instances", String.valueOf(freePort));
                logLifecycle(startContext, "Switched to free port " + freePort);
            }

            logLifecycle(startContext, "Starting DAVIS Runtime executable " + executable + " on port " + runtimePort + "…");

            // CLI 인자로 포트, 인스턴스 디렉토리 전달
            // --workspace 인자는 Runtime DC-305 머지 후 활성화 예정
            // DC-1402: 전 플랫폼 공통으로 인자 배열을 직접 전달한다(셸 미경유).
            // macOS도 /bin/sh -c 문자열 조합을 쓰지 않는다 — 경로에 작은따옴표/공백/한글이 있어도
            // 셸 해석 없이 리터럴로 넘어가 명령 깨짐·주입이 없다. 런타임 산출물은 서명된 채 나오고
            // 설치가 격리 속성을 풀린 파일로 옮기지 않으므로 실행 시 셸 우회가 필요하지 않다.
            // String workspacePath = getWorkspacePath(); // DC-305 머지 후 활성화
            ProcessBuilder pb = new ProcessBuilder(
                RuntimeLaunchCommand.build(executable.toString(), runtimePort, instanceDir.toString())
            );
            // 작업 디렉토리는 항상 데이터 디렉토리 — 상대 경로 쓰기가 설치 디렉토리로 들어가지 않게 한다
            Files.createDirectories(layout.getDataPath());
            pb.directory(layout.getDataPath().toFile());
            pb.redirectErrorStream(true);

            // 기본 환경 변수
            pb.environment().put("PYTHONUNBUFFERED", "1");
            pb.environment().put("PYTHONIOENCODING", "utf-8");

            // Multi-instance 지원을 위한 환경 변수
            pb.environment().put("DAVIS_CONTROLLER", CONTROLLER_ID);
            pb.environment().put("DAVIS_INSTANCE_DIR", instanceDir.toString());

            // DC-436: Runtime의 ParentWatchdog가 Eclipse 생존을 감시할 수 있도록 IDE PID 전달
            pb.environment().put("DAVIS_PARENT_PID", String.valueOf(ProcessHandle.current().pid()));

            // Eclipse 를 띄운 터미널의 Ctrl+C·닫기에 Runtime 이 함께 끝나지 않게 새 세션으로 옮기도록 요청한다
            RuntimeLaunchCommand.requestNewSession(pb.environment());

            // Runtime 설정을 환경 변수로 전달 (Eclipse Preferences가 단일 소스)
            pb.environment().put("PORT", String.valueOf(runtimePort));
            pb.environment().put("HOST", "127.0.0.1");

            // Standalone 모드 및 Admin API URL 환경 변수 전달
            String adminApiUrl = getAdminApiUrl();
            if (adminApiUrl != null && !adminApiUrl.isEmpty()) {
                // Connected 모드: Admin 서버 연결
                pb.environment().put("STANDALONE_MODE", "false");
                pb.environment().put("ADMIN_API_URL", adminApiUrl);
                logger.debug("Connected mode - ADMIN_API_URL: " + adminApiUrl);
            } else {
                // Standalone 모드: Admin 서버 없이 독립 실행
                pb.environment().put("STANDALONE_MODE", "true");
                logger.debug("Standalone mode - No Admin server configured");
            }

            // DC-878: 사용자 지정 LLM 설정을 환경 변수로 전달
            injectPersonalLlmEnvVars(pb);

            // 프로세스 시작
            runtimeProcess = pb.start();
            isRunning = true; // 프로세스 시작 직후 플래그 설정하여 중복 시작 방지
            logLifecycle(startContext, "Runtime process spawned (pid=" + runtimeProcess.pid() + ")");

            // 출력 캡처
            startOutputCapture();

            // 헬스 체크 (DC-2150: 새 버전 첫 기동의 서명 검사 지연을 고려해 180초 타임아웃)
            // waitForHealthy()는 실패 시 상세 에러 메시지와 함께 예외를 던짐
            long healthStart = System.currentTimeMillis();
            try {
                if (waitForHealthy(HEALTH_CHECK_TIMEOUT_SECONDS)) {
                    long elapsed = System.currentTimeMillis() - healthStart;
                    logLifecycle(startContext, "Runtime reported healthy in " + elapsed + " ms on port " + runtimePort);
                    status = RuntimeStatus.RUNNING;
                    startedByThisSession = true;
                } else {
                    logLifecycle(startContext, "Runtime failed to report healthy within timeout, invoking stop()");
                    isRunning = false;
                    status = RuntimeStatus.STOPPED;
                    stop();
                    throw new Exception("Runtime 시작 시간 초과 (" + HEALTH_CHECK_TIMEOUT_SECONDS + "초)");
                }
            } catch (Exception healthEx) {
                logLifecycle(startContext, "Health check failed: " + healthEx.getMessage());
                isRunning = false;
                status = RuntimeStatus.STOPPED;
                // 프로세스 정리
                if (runtimeProcess != null && runtimeProcess.isAlive()) {
                    runtimeProcess.destroyForcibly();
                }
                throw healthEx;  // 상세 에러 메시지 포함된 예외 전파
            }
        } catch (Exception e) {
            logLifecycle(startContext, "Start failed: " + e.getMessage());
            status = RuntimeStatus.STOPPED;
            throw e;
        }
    }

    /**
     * Runtime 출력 캡처
     * Runtime 프로세스의 출력에서 로그 레벨을 파싱하여 적절한 레벨로 재로깅
     */
    private void startOutputCapture() {
        Thread outputThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(runtimeProcess.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    logRuntimeOutput(line);
                }
            } catch (IOException e) {
                logger.error("Error capturing runtime output", e);
            }
        });
        outputThread.setDaemon(true);
        outputThread.setName("Runtime-Output-Capture");
        outputThread.start();
    }

    /**
     * Runtime 출력 라인의 로그 레벨을 파싱하여 적절한 레벨로 로깅
     *
     * 감지 패턴:
     * - ERROR, Error, error, Traceback, Exception, ValidationError → error 레벨
     * - WARN, Warning, warning → warn 레벨
     * - INFO → info 레벨
     * - 그 외 → debug 레벨
     */
    private void logRuntimeOutput(String line) {
        String prefix = "[Runtime] ";

        // 에러 레벨 패턴 감지
        if (line.contains("ERROR") || line.contains("Error") || line.contains("error") ||
            line.contains("Traceback") || line.contains("Exception") ||
            line.contains("ValidationError") || line.contains("CRITICAL") ||
            line.contains("Failed") || line.contains("failed")) {
            logger.error(prefix + line);
        }
        // 경고 레벨 패턴 감지
        else if (line.contains("WARN") || line.contains("Warning") || line.contains("warning")) {
            logger.warn(prefix + line);
        }
        // INFO 레벨 패턴 감지
        else if (line.contains("INFO") || line.contains("Info")) {
            logger.info(prefix + line);
        }
        // 기본: DEBUG 레벨
        else {
            logger.debug(prefix + line);
        }
    }

    /**
     * 헬스 체크 (HTTP /health 엔드포인트 사용)
     *
     * @param timeoutSeconds 최대 대기 시간(초)
     * @return 헬스 체크 성공 여부
     * @throws Exception 시작 실패 시 에러 메시지 포함
     */
    public boolean waitForHealthy(int timeoutSeconds) throws Exception {
        long startTime = System.currentTimeMillis();
        long timeout = timeoutSeconds * 1000L;
        int attempt = 0;

        logger.debug("Waiting for runtime to be healthy (timeout: " + timeoutSeconds + "s, port: " + runtimePort + ")");

        while (System.currentTimeMillis() - startTime < timeout) {
            attempt++;
            long attemptStart = System.currentTimeMillis();

            // HTTP 헬스 체크
            try {
                URL healthUrl = new URL("http://127.0.0.1:" + runtimePort + "/health");
                HttpURLConnection conn = (HttpURLConnection) healthUrl.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(1000);
                conn.setReadTimeout(1000);

                int responseCode = conn.getResponseCode();
                conn.disconnect();

                if (responseCode == 200) {
                    long elapsed = System.currentTimeMillis() - attemptStart;
                    logger.debug("Runtime health check passed (attempt " + attempt + ", " + elapsed + " ms)");
                    return true;
                } else {
                    logger.debug("Runtime health check attempt " + attempt + " returned HTTP " + responseCode);
                }
            } catch (IOException e) {
                logger.debug("Runtime health check attempt " + attempt + " failed: " + e.getMessage());
            }

            // 프로세스가 종료되었는지 확인
            if (runtimeProcess != null && !runtimeProcess.isAlive()) {
                int exitCode = runtimeProcess.exitValue();
                logger.error("Runtime process terminated unexpectedly (exit code: " + exitCode + ")");
                throw new Exception("Runtime 프로세스가 예기치 않게 종료되었습니다 (exit code: " + exitCode + ")");
            }

            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        // 타임아웃
        logger.error("Runtime health check timeout after " + attempt + " attempts (" + timeoutSeconds + "s)");
        return false;
    }

    /**
     * Runtime 종료 (Thread-safe with synchronized)
     */
    public synchronized void stop() {
        stop(false);
    }

    /**
     * Runtime 종료 (Thread-safe with synchronized)
     *
     * @param force true이면 핸들 없는 Runtime도 강제 종료 — 그 포트의 인스턴스 기록으로 이 Eclipse 의 런타임임이
     *              확인된 경우에만 ({@link PortRuntimeStopGuard})
     */
    public synchronized void stop(boolean force) {
        // External Runtime 모드: IDE가 프로세스를 종료하지 않음
        if (DavisPreferenceUtil.isRuntimeExternal()) {
            logger.info("External Runtime mode — skipping stop");
            return;
        }

        String stopContext = buildContextId("STOP", stopSequence.incrementAndGet());
        logLifecycle(stopContext, "Stop requested (force=" + force + "). Current state: " + buildStateSnapshot());

        if (!isRunning && !force) {
            logLifecycle(stopContext, "Runtime not running (isRunning=false), nothing to stop");
            return;
        }

        // 프로세스 핸들이 없는 경우 (이전 세션에서 시작된 Runtime 등)
        if (runtimeProcess == null && runtimePid == null) {
            // 이전 Eclipse 가 띄우고 남긴 고아는 이 Eclipse 의 런타임으로 보고 종료한다 — 종료 확인(confirmStopIfShared)은 호출자가 한다.
            // 정지 대상(띄웠거나 이어받았거나 접속함)이 아니면 강제 정지여도 끄지 않는다 — 다른 Eclipse 의 런타임도 기록 확인은 통과한다
            boolean stopTarget = isStopTarget();
            boolean orphan = !force && isOrphanedOwnRuntime(runtimePort, readInstanceRecord(runtimePort));
            if (!OrphanRuntimePolicy.terminatesWithoutHandle(stopTarget, force, orphan)) {
                logLifecycle(stopContext, "No process reference" + (stopTarget ? "" : " and not this Eclipse's runtime")
                        + ", clearing state only");
                markStoppedWithoutProcess();
                return;
            }
            if (orphan) {
                logLifecycle(stopContext, "Runtime on port " + runtimePort
                        + " was started by an Eclipse that has exited; stopping it as this Eclipse's runtime");
            }
            // RUNNING 으로 두면 정지 요청 전에 닫은 자기 연결을 채팅 뷰가 다시 붙여 정지가 거부된다
            status = RuntimeStatus.STOPPING;
            forceStopByInstanceRecord(stopContext);
            markStoppedWithoutProcess();
            return;
        }

        // 수동 중지 플래그 설정 (자동 재시작 방지)
        manuallyStopped = true;

        // 상태를 STOPPING으로 변경
        status = RuntimeStatus.STOPPING;
        logLifecycle(stopContext, "Stopping DAVIS Runtime... (status changed to STOPPING)");

        try {
            boolean gracefulRequested = requestGracefulShutdown(stopContext);

            // Eclipse가 시작한 프로세스인 경우
            if (runtimeProcess != null) {
                logLifecycle(stopContext, "Stopping Eclipse-managed runtime process pid=" + runtimeProcess.pid());
                stopProcess(stopContext, gracefulRequested);
                runtimeProcess = null;
            }
            // 외부에서 시작한 프로세스인 경우 (트레이 아이콘 등 - PID 알고 있는 경우)
            else if (runtimePid != null) {
                logLifecycle(stopContext, "Stopping externally-managed runtime (PID: " + runtimePid + ")...");
                boolean exited = false;
                if (gracefulRequested) {
                    logLifecycle(stopContext, "Waiting up to 10s for externally-managed runtime to exit after graceful shutdown request...");
                    exited = waitForExternalProcess(Long.parseLong(runtimePid), 10);
                    if (exited) {
                        logLifecycle(stopContext, "External runtime exited gracefully after shutdown request");
                    } else {
                        logLifecycle(stopContext, "External runtime still running after graceful wait; issuing OS-level kill command");
                    }
                }

                if (!exited) {
                    killProcess(runtimePid);
                }
                runtimePid = null;
            }

            isRunning = false;
            startedByThisSession = false;
            status = RuntimeStatus.STOPPED;
            logLifecycle(stopContext, "✅ Runtime stopped successfully. Final state: " + buildStateSnapshot());
        } catch (Exception e) {
            logger.error("Error during stop", e);
            status = RuntimeStatus.STOPPED;
            isRunning = false;
            startedByThisSession = false;
        }
    }

    /** 프로세스 핸들 없는 정지 — 로컬 상태만 정지로 맞춘다. */
    private void markStoppedWithoutProcess() {
        isRunning = false;
        startedByThisSession = false;
        status = RuntimeStatus.STOPPED;
        manuallyStopped = true;
    }

    /**
     * 핸들 없이 포트로만 알고 있는 런타임을 강제 정지한다 — {@link PortRuntimeStopGuard}.
     *
     * <p>그 포트의 인스턴스 기록이 Eclipse 것이고 기록의 pid 가 포트를 잡고 있을 때만 종료 요청과 kill 을 한다.
     * 확인되지 않으면 아무것도 보내지 않는다 — 같은 포트에 다른 클라이언트(VS Code·IntelliJ·CLI)의 런타임이
     * 작업 중일 수 있다. kill 은 포트 점유자가 아니라 기록의 pid 에 하고, 직전에 다시 확인한다.</p>
     */
    private void forceStopByInstanceRecord(String stopContext) {
        forceStopByInstanceRecord(stopContext, false);
    }

    /**
     * @param recheckLoadBeforeKill 사용자 확인 없이 끝내는 경로 — kill 직전에 연결·작업을 다시 보고 생겼으면 kill 하지 않는다
     *                              ({@link OrphanRuntimePolicy#killAllowedAfterRecheck})
     */
    private void forceStopByInstanceRecord(String stopContext, boolean recheckLoadBeforeKill) {
        int port = runtimePort;
        Map<String, Object> record = readInstanceRecord(port);
        PortRuntimeStopGuard.Verdict verdict = PortRuntimeStopGuard.decide(record, CONTROLLER_ID,
                (pid, rec) -> recordMatchesPortProcess(port, pid, rec));
        if (verdict != PortRuntimeStopGuard.Verdict.ALLOWED) {
            logLifecycle(stopContext, "Refusing to force stop runtime on port " + port + " (" + verdict
                    + "): the process on that port is not identified as this Eclipse's runtime."
                    + " No shutdown request or kill sent; clearing local state only");
            return;
        }
        long pid = PortRuntimeStopGuard.recordPid(record);
        logLifecycle(stopContext, "Force stopping Eclipse runtime pid=" + pid + " on port " + port + "...");
        requestGracefulShutdown(stopContext, port);
        try {
            Thread.sleep(2000);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (isPortInUse(port) && recordMatchesPortProcess(port, pid, record)) {
            RuntimeLoad load = recheckLoadBeforeKill ? RuntimeLoad.fromHealth(fetchHealth(port)) : null;
            if (recheckLoadBeforeKill && !OrphanRuntimePolicy.killAllowedAfterRecheck(load)) {
                logLifecycle(stopContext, "Not killing runtime pid=" + pid + " on port " + port
                        + ": a client connected before termination (" + load + ")");
                return;
            }
            killProcess(String.valueOf(pid));
            // kill 은 종료를 기다리지 않는다 — 포트가 비기 전에 돌아가면 바로 이어지는 start()(업데이트·재시작)가 포트 충돌로 실패한다
            try {
                if (!waitForPortRelease(port)) {
                    logLifecycle(stopContext, "Port " + port + " still in use " + PORT_RELEASE_WAIT_MILLIS
                            + "ms after killing pid=" + pid);
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        logLifecycle(stopContext, "Runtime force stopped on port " + port);
    }

    /** 포트가 빌 때까지 {@link #PORT_RELEASE_WAIT_MILLIS} 안에서 기다린다. 비었으면 true. */
    private boolean waitForPortRelease(int port) throws InterruptedException {
        long deadline = System.currentTimeMillis() + PORT_RELEASE_WAIT_MILLIS;
        boolean released = !isPortInUse(port);
        while (!released && System.currentTimeMillis() < deadline) {
            Thread.sleep(500);
            released = !isPortInUse(port);
        }
        return released;
    }

    /**
     * 그 포트의 런타임이 이 Eclipse 와 같은 종류 클라이언트가 띄웠고 부모가 끝난 고아인가 — 부모 생존({@link OrphanRuntimePolicy})과
     * 기록의 pid 가 포트를 잡고 있는지({@link PortRuntimeStopGuard})를 함께 본다.
     */
    private boolean isOrphanedOwnRuntime(int port, Map<String, Object> record) {
        return OrphanRuntimePolicy.isOrphan(record, CONTROLLER_ID, OrphanRuntimePolicy.LOCAL)
                && PortRuntimeStopGuard.decide(record, CONTROLLER_ID,
                        (pid, rec) -> recordMatchesPortProcess(port, pid, rec)) == PortRuntimeStopGuard.Verdict.ALLOWED;
    }

    /**
     * 시작 시 고정 포트에서 찾은 고아 런타임(버전·기동 설정이 다른 이전 Eclipse 의 런타임)을 처리한다.
     *
     * <p>시작 경로에는 사용자 확인이 없다. 다른 연결이나 진행 중 작업이 있거나 그 여부를 모르면 끝내지 않고 재접속한다 —
     * 재시작·업데이트가 확인을 받은 뒤 교체한다. 아무도 쓰지 않으면 끝내고 새로 띄운다.</p>
     */
    private StartPortDecision.Action replaceOrphanedRuntime(String context, int port) {
        RuntimeLoad load = RuntimeLoad.fromHealth(fetchHealth(port));
        if (OrphanRuntimePolicy.keepWithoutConsent(load)) {
            logLifecycle(context, "Orphaned Eclipse runtime on port " + port + " is in use ("
                    + (load != null ? load : "load unknown") + "); reconnecting instead of replacing it");
            return StartPortDecision.Action.ADOPT;
        }
        logLifecycle(context, "Replacing orphaned Eclipse runtime on port " + port + " (no connections)");
        // 연결 0 을 본 뒤 종료 사이에 다른 클라이언트가 붙을 수 있다 — kill 직전에 다시 본다
        // kill 했으면 forceStopByInstanceRecord 가 포트 해제까지 기다렸다 — 지금도 사용 중이면 끝내지 않았거나 기다려도 안 풀린 것이다
        forceStopByInstanceRecord(context, true);
        boolean released = !isPortInUse(port);
        StartPortDecision.Action action = OrphanRuntimePolicy.afterReplaceAttempt(released,
                released ? null : RuntimeLoad.fromHealth(fetchHealth(port)));
        logLifecycle(context, "Orphaned runtime on port " + port + (released ? " stopped" : " still running") + " -> " + action);
        return action;
    }

    /** {@code instances/<port>/runtime.json} 을 읽는다. 없거나 못 읽으면 null. */
    @SuppressWarnings("unchecked")
    private Map<String, Object> readInstanceRecord(int port) {
        Path recordPath = Paths.get(System.getProperty("user.home"), ".davis-code", "instances",
                String.valueOf(port), "runtime.json");
        if (!Files.isRegularFile(recordPath)) {
            return null;
        }
        try {
            return new com.fasterxml.jackson.databind.ObjectMapper().readValue(
                    Files.readString(recordPath), Map.class);
        } catch (Exception e) {
            logger.debug("Failed to read instance record " + recordPath + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * Runtime에게 graceful shutdown만 요청하고 즉시 리턴
     * Eclipse 종료 시 빠른 종료를 위해 사용
     * 실제 프로세스 종료는 JVM Shutdown Hook이 처리
     *
     * Note: Eclipse가 시작한 프로세스만 종료 요청 (외부 Runtime은 보존)
     */
    public synchronized void requestShutdown() {
        String context = buildContextId("SHUTDOWN_REQ", stopSequence.incrementAndGet());
        logLifecycle(context, "Graceful shutdown requested (fast mode for Eclipse exit)");

        if (!isRunning) {
            logLifecycle(context, "Runtime not running, nothing to shutdown");
            return;
        }

        // 외부 Runtime은 종료하지 않음 (Eclipse가 시작한 프로세스만 종료)
        if (runtimeProcess == null) {
            logLifecycle(context, "External Runtime detected (runtimeProcess=null), preserving it");
            return;
        }

        // 자기 WebSocket 은 호출자(DavisCodeUI.stop)가 먼저 닫았다. 다른 클라이언트가 쓰고 있으면 멈추지 않는다(ADR-063)
        SharedRuntimeStopPolicy.runExit(this::fetchOwnRuntimeLoad, ownConnectedCount(),
            EXIT_LOAD_BUDGET_MILLIS, EXIT_LOAD_INTERVAL_MILLIS,
            () -> {
                // HTTP API로 graceful shutdown 요청만 보내고 즉시 리턴
                requestGracefulShutdown(context);
                exitShutdownRequested = true;
                logLifecycle(context, "Graceful shutdown signal sent, Eclipse will exit immediately");
                logLifecycle(context, "Shutdown Hook will handle actual process termination");
            },
            load -> detachSharedRuntime(context, load));
    }

    /**
     * 다른 클라이언트가 쓰는 런타임을 멈추지 않고 프로세스 핸들만 놓는다 — 종료 훅이 이 프로세스를 죽이지 않게 된다.
     * 출력 읽기 스레드는 그대로 두어 Eclipse 가 끝날 때까지 파이프를 비운다(읽기를 멈추면 파이프가 차서 런타임
     * 쓰기가 막힌다). 남은 정리는 런타임의 연결 유휴 종료가 맡는다.
     */
    private void detachSharedRuntime(String context, RuntimeLoad load) {
        Process process = runtimeProcess;
        logLifecycle(context, "Leaving runtime running (pid=" + (process != null ? process.pid() : "?")
            + "): in use by other clients (" + load + ", own open connections=" + ownConnectedCount()
            + "). Releasing process handle; runtime idle shutdown will clean up");
        runtimeProcess = null;
        isRunning = false;
        status = RuntimeStatus.STOPPED;
    }

    /** 이 Eclipse 가 쓰는 포트의 /health load. 모르면 null. */
    private RuntimeLoad fetchOwnRuntimeLoad() {
        return RuntimeLoad.fromHealth(fetchHealth(runtimePort));
    }

    /** 이 Eclipse 가 지금 이 포트의 런타임에 붙어 있는 WebSocket 연결 수. 알 수 없으면 0. */
    private int ownConnectedCount() {
        try {
            return com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry.getInstance().getConnectedCount(runtimePort);
        } catch (Exception | LinkageError e) {
            // 종료 중 레지스트리를 못 쓰면 0 으로 본다 — 자기 연결이 다른 연결로 세여 멈추지 않는 쪽으로 기운다
            logger.debug("Failed to count own WebSocket connections: " + e.getMessage());
            return 0;
        }
    }

    /**
     * 명시적 정지·재시작·업데이트 전 확인 (ADR-063). 다른 클라이언트 연결이나 진행 중인 작업이 있으면 그 수를
     * 보여 주고 묻는다. load 를 모르면(옛 Runtime·무응답) 종전처럼 묻지 않는다.
     *
     * <p>UI 스레드 동기 대화상자이므로 이 객체의 락(synchronized 메서드)을 잡은 채 부르지 않는다.
     *
     * @return 계속하면 true, 취소하면 false (취소하면 호출자는 아무것도 멈추지 않는다)
     */
    public boolean confirmStopIfShared() {
        if (DavisPreferenceUtil.isRuntimeExternal()) {
            return true;
        }
        // 이 Eclipse 의 런타임이 아니면 묻지 않는다 — 호출자의 stop() 도 대상이 아니면 끄지 않고 로컬 상태만 정리한다
        // (OrphanRuntimePolicy.terminatesWithoutHandle)
        if (!isStopTarget()) {
            logger.info("Not asking to stop runtime on port " + runtimePort
                + ": not started, adopted or connected by this Eclipse");
            return true;
        }
        final String message = SharedRuntimeStopPolicy.confirmation(fetchOwnRuntimeLoad(), ownConnectedCount());
        if (message == null) {
            return true;
        }
        final boolean[] confirmed = new boolean[1];
        org.eclipse.swt.widgets.Display.getDefault().syncExec(() ->
            confirmed[0] = org.eclipse.jface.dialogs.MessageDialog.openQuestion(
                org.eclipse.swt.widgets.Display.getDefault().getActiveShell(), "Runtime 정지 확인", message));
        logger.info("Stop confirmation for shared runtime: " + message + " -> " + (confirmed[0] ? "continue" : "cancel"));
        return confirmed[0];
    }

    /** 지금 포트의 런타임이 이 Eclipse 의 정지 대상인가 — 정지·재시작·업데이트 확인이 모두 이 판정을 쓴다 ({@link SharedRuntimeStopPolicy#isStopTarget}). */
    private boolean isStopTarget() {
        return SharedRuntimeStopPolicy.isStopTarget(runtimeProcess != null || runtimePid != null,
            startedByThisSession, ownConnectedCount());
    }

    /**
     * 프로세스 종료 (내부용)
     * Shutdown Hook에서도 사용
     */
    private void stopProcess(String contextId, boolean gracefulAlreadyRequested) {
        if (runtimeProcess == null) {
            return;
        }

        if (!gracefulAlreadyRequested) {
            gracefulAlreadyRequested = requestGracefulShutdown(contextId);
        }

        if (gracefulAlreadyRequested) {
            logLifecycle(contextId, "Waiting up to 10s for runtime process to exit after graceful shutdown request...");
            try {
                boolean exitedGracefully = runtimeProcess.waitFor(10, TimeUnit.SECONDS);
                if (exitedGracefully) {
                    logLifecycle(contextId, "Runtime process exited gracefully after shutdown request");
                    return;
                }
                logLifecycle(contextId, "Runtime still alive after graceful wait; falling back to destroy()");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                logger.error("Interrupted while waiting for graceful shutdown", e);
            }
        }

        // 1. 정상 종료 시도 (SIGTERM)
        logger.debug("Sending destroy() to runtime process pid=" + runtimeProcess.pid());
        runtimeProcess.destroy();

        try {
            // 5초 대기
            boolean exited = runtimeProcess.waitFor(5, TimeUnit.SECONDS);

            if (!exited) {
                // 2. 강제 종료 (SIGKILL)
                logger.warn("Force stopping runtime...");
                runtimeProcess.destroyForcibly();
                runtimeProcess.waitFor(2, TimeUnit.SECONDS);
            } else {
                logger.debug("Runtime process exited after destroy()");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            logger.error("Interrupted while stopping runtime", e);
        }
    }

    /**
     * 현재 포트에서 Runtime이 응답하는지 확인 (한 번 시도)
     * runtime.json 없이도 외부에서 실행된 Runtime을 감지할 수 있음
     *
     * @return true if health check succeeds, false otherwise
     */
    private boolean isHealthy() {
        try {
            URL healthUrl = new URL("http://127.0.0.1:" + runtimePort + "/health");
            HttpURLConnection conn = (HttpURLConnection) healthUrl.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(2000);
            conn.setReadTimeout(2000);

            int responseCode = conn.getResponseCode();
            conn.disconnect();

            if (responseCode == 200) {
                logger.debug("Health check succeeded on port " + runtimePort);
                return true;
            }
            logger.debug("Health check returned HTTP " + responseCode);
        } catch (IOException e) {
            logger.debug("Health check failed: " + e.getMessage());
        }
        return false;
    }

    /**
     * 프로세스가 실행 중인지 확인
     */
    private boolean isProcessRunning(long pid) {
        try {
            String os = Platform.getOS();
            ProcessBuilder pb;

            if (Platform.OS_WIN32.equals(os)) {
                // Windows: tasklist로 PID 확인
                pb = new ProcessBuilder("tasklist", "/FI", "PID eq " + pid);
            } else {
                // macOS/Linux: kill -0으로 프로세스 존재 확인 (시그널 보내지 않음)
                pb = new ProcessBuilder("kill", "-0", String.valueOf(pid));
            }

            Process process = pb.start();
            boolean finished = process.waitFor(2, TimeUnit.SECONDS);

            return finished && process.exitValue() == 0;
        } catch (Exception e) {
            logger.warn("Failed to check if process is running: " + e.getMessage());
            return false;
        }
    }

    /**
     * Eclipse 워크스페이스 경로를 가져온다.
     * @return 워크스페이스 절대 경로, 실패 시 빈 문자열
     */
    private String getWorkspacePath() {
        try {
            return ResourcesPlugin.getWorkspace().getRoot().getLocation().toOSString();
        } catch (Exception e) {
            logger.warn("Failed to get workspace path: " + e.getMessage());
            return "";
        }
    }

    /**
     * 포트가 사용 중인지 확인 (runtime.json과 무관하게 실제 포트 상태 확인)
     * @param port 확인할 포트 번호
     * @return 포트가 사용 중이면 true
     */
    private boolean isPortInUse(int port) {
        try (java.net.Socket socket = new java.net.Socket()) {
            socket.connect(new java.net.InetSocketAddress("127.0.0.1", port), 1000);
            return true;
        } catch (IOException e) {
            // Connection failed; try bind to detect port reserved but not accepting yet
        }
        try (java.net.ServerSocket ss = new java.net.ServerSocket(port, 1, java.net.InetAddress.getByName("127.0.0.1"))) {
            ss.close();
            return false;
        } catch (IOException e) {
            return true;
        }
    }

    /**
     * 인스턴스 기록의 포트 연결 상태를 탐침한다.
     *
     * <p>연결 성공 → {@link InstanceRecordAbandonment.PortProbe#IN_USE},
     * 연결 거부(ConnectException 또는 "Connection refused" SocketException) →
     * {@link InstanceRecordAbandonment.PortProbe#FREE},
     * 그 밖의 IOException(SocketTimeoutException 포함) →
     * {@link InstanceRecordAbandonment.PortProbe#UNKNOWN}.</p>
     *
     * <p>타임아웃은 Windows 2000ms, 그 밖 500ms — Windows 는 연결 거부가 1초 가량 늦게 온다.</p>
     *
     * @param port 확인할 포트 번호
     * @return 포트 연결 상태
     */
    private InstanceRecordAbandonment.PortProbe probeRecordPort(int port) {
        try (java.net.Socket socket = new java.net.Socket()) {
            String osName = System.getProperty("os.name", "");
            int timeoutMs = osName.toLowerCase().contains("win") ? 2000 : 500;
            socket.connect(new java.net.InetSocketAddress("127.0.0.1", port), timeoutMs);
            return InstanceRecordAbandonment.PortProbe.IN_USE;
        } catch (java.net.ConnectException e) {
            return InstanceRecordAbandonment.PortProbe.FREE;
        } catch (java.net.SocketException e) {
            // 플랫폼/JDK 의존: 연결 거부가 ConnectException 대신
            // SocketException("Connection refused")으로 오는 경우가 있다.
            if (e.getMessage() != null && e.getMessage().toLowerCase().contains("connection refused")) {
                return InstanceRecordAbandonment.PortProbe.FREE;
            }
            return InstanceRecordAbandonment.PortProbe.UNKNOWN;
        } catch (IOException e) {
            return InstanceRecordAbandonment.PortProbe.UNKNOWN;
        }
    }

    /**
     * 8000-8099 범위에서 사용 가능한 포트를 순차 탐색합니다.
     * @return 사용 가능한 포트 번호, 없으면 -1
     */
    private int findFreePort() {
        for (int port = 8000; port <= 8099; port++) {
            if (!isPortInUse(port)) {
                return port;
            }
        }
        return -1;
    }

    /**
     * 좀비 Runtime 정리: eclipse 소유의 stale runtime.json을 스캔하여 정리합니다.
     * 프로세스가 살아있으면 해당 포트를 재사용하고, 죽었으면 runtime.json을 삭제합니다.
     * 버림 판정은 재사용 자격보다 먼저 한다 — 다른 IDE·버전의 죽은 기록도 치운다.
     * @return 재사용할 포트 번호, 없으면 -1
     */
    public int cleanupStaleRuntimes() {
        // DC-436: Runtime DEFAULT_STALE_THRESHOLD_SECONDS와 일치 (120초)
        final long STALE_THRESHOLD_MS = 120L * 1000L;
        Path instancesDir = Paths.get(System.getProperty("user.home"), ".davis-code", "instances");
        if (!Files.exists(instancesDir)) { return -1; }
        try {
            for (Path dir : Files.newDirectoryStream(instancesDir)) {
                if (!Files.isDirectory(dir)) { continue; }
                Path rjPath = dir.resolve("runtime.json");
                if (!Files.exists(rjPath)) { continue; }
                try {
                    String raw = new String(Files.readAllBytes(rjPath), java.nio.charset.StandardCharsets.UTF_8);
                    @SuppressWarnings("unchecked")
                    java.util.Map<String, Object> json = new com.fasterxml.jackson.databind.ObjectMapper().readValue(raw, java.util.Map.class);
                    String controller = String.valueOf(json.getOrDefault("controller", ""));
                    String version = String.valueOf(json.getOrDefault("version", ""));
                    int pid =json.containsKey("pid") ? ((Number) json.get("pid")).intValue() : -1;
                    boolean pidAlive = pid > 0 && isProcessRunning((long) pid);

                    // DC-436: heartbeat_at 기반 stale 판정 (없으면 legacy config)
                    // 파싱 로직은 TimestampUtil로 분리 — 단위 테스트 가능한 독립 유틸
                    Long heartbeatAgeMs = null;
                    Object heartbeatObj = json.get("heartbeat_at");
                    if (heartbeatObj instanceof String) {
                        Long heartbeatEpoch = com.skax.davis.runtime.protocol.TimestampUtil
                                .parseIsoToEpochMillis((String) heartbeatObj);
                        if (heartbeatEpoch != null) {
                            heartbeatAgeMs = System.currentTimeMillis() - heartbeatEpoch;
                        }
                    }
                    boolean heartbeatFresh = heartbeatAgeMs != null && heartbeatAgeMs <= STALE_THRESHOLD_MS;

                    // 버림 판정 — 재사용 자격과 무관하게 먼저 한다 (다른 IDE·버전의 죽은 기록도 정리)
                    // pid가 죽은 기록은 heartbeat와 무관하게 항상 판정 대상이다 —
                    // heartbeat_at이 fresh(≤120초)여도 죽은 프로세스의 기록은 버림 후보다.
                    if (!pidAlive || heartbeatAgeMs == null || !heartbeatFresh) {
                        int recordPort;
                        try {
                            recordPort = Integer.parseInt(dir.getFileName().toString());
                        } catch (NumberFormatException e) {
                            recordPort = -1;
                        }
                        InstanceRecordAbandonment.PortProbe probe =
                                recordPort > 0 ? probeRecordPort(recordPort)
                                        : InstanceRecordAbandonment.PortProbe.UNKNOWN;
                        boolean heartbeatStale = heartbeatAgeMs == null || !heartbeatFresh;
                        boolean ownController = "eclipse".equals(controller);
                        String updatedAt = json.get("updated_at") instanceof String
                                ? (String) json.get("updated_at") : null;
                        String startedAt = json.get("started_at") instanceof String
                                ? (String) json.get("started_at") : null;
                        Long recordAgeMs = InstanceRecordAbandonment.recordAgeMs(
                                updatedAt, startedAt, System.currentTimeMillis());
                        if (InstanceRecordAbandonment.isAbandoned(
                                pidAlive, probe, heartbeatStale, recordAgeMs, ownController)) {
                            logger.info("Abandoned instance record on port " + dir.getFileName()
                                    + " (pid=" + pid + ", pidAlive=" + pidAlive
                                    + ", controller=" + controller
                                    + ", probe=" + probe
                                    + ", heartbeatStale=" + heartbeatStale
                                    + ", recordAgeMs=" + recordAgeMs + ") — deleting.");
                            Files.deleteIfExists(rjPath);
                            continue;
                        }
                    }

                    if (!SharedRuntimeReusePolicy.launchMatches(readLaunch(json), expectedLaunch())) {
                        continue;
                    }
                    if (!SharedRuntimeReusePolicy.isReusableRecord(
                            controller, version,
                            Boolean.getBoolean("davis.runtime.shared"), "eclipse", getInstalledVersion())) {
                        continue;
                    }

                    if (pidAlive && (heartbeatAgeMs == null || heartbeatFresh)) {
                        // Process alive + heartbeat fresh (or legacy) — reuse
                        try {
                            int port = Integer.parseInt(dir.getFileName().toString());
                            if (!recordMatchesPortProcess(port, pid, json)) {
                                logger.info("Skipping port " + port
                                        + ": record does not match the process on that port (pid=" + pid + ")");
                                continue;
                            }
                            String hbInfo = heartbeatAgeMs != null
                                    ? "hb=" + (heartbeatAgeMs / 1000) + "s" : "legacy";
                            logger.info("Found alive eclipse runtime on port " + port
                                    + " (pid=" + pid + ", " + hbInfo + "), reusing.");
                            return port;
                        } catch (NumberFormatException ignored) {}
                    } else if (!pidAlive) {
                        // Process dead but record not confirmed abandoned (port in use or undetermined) — leaving it
                        String hbInfo = heartbeatAgeMs != null
                                ? "hb age=" + (heartbeatAgeMs / 1000) + "s" : "no heartbeat";
                        logger.info("pid dead but record not confirmed abandoned (port in use or undetermined) — leaving it"
                                + " for port " + dir.getFileName() + " (pid=" + pid + ", " + hbInfo + ")");
                    } else {
                        // Process alive but heartbeat stale — skip reuse, leave for davis-cli cleanup
                        logger.warn("Skipping port " + dir.getFileName() + ": pid " + pid
                                + " alive but heartbeat stale (age="
                                + (heartbeatAgeMs / 1000) + "s). Leaving config for davis-cli cleanup.");
                    }
                } catch (Exception e) {
                    logger.debug("Failed to parse runtime.json in " + dir + ": " + e.getMessage());
                }
            }
        } catch (IOException e) {
            logger.debug("Failed to scan instances directory: " + e.getMessage());
        }
        return -1;
    }

    /**
     * 이 세션이 소유하지 않은(포트가 다른) 살아있는 Runtime 인스턴스 목록.
     *
     * <p>Runtime 설치 디렉토리는 모든 IDE가 공유하므로, 다른 IDE가 띄운 런타임이 살아 있으면
     * 그 프로세스가 <code>davis-runtime.exe</code>를 잠가 설치(교체)가 거부된다. 업데이트 전에
     * 이 목록으로 사용자에게 알리고 동의를 받는다.</p>
     *
     * <p>{@link #cleanupStaleRuntimes()} 와 달리 controller 로 거르지 않는다 — 다른 Eclipse
     * 인스턴스가 띄운 런타임도 똑같이 exe 를 잠그기 때문이다.</p>
     */
    public List<ForeignRuntimeInstance> findForeignLiveInstances() {
        return findForeignLiveInstances(null);
    }

    /**
     * 이 세션이 소유하지 않은 살아있는 Runtime 인스턴스 목록.
     *
     * <p>{@code targetVersion} 을 주면 <b>그 버전 디렉터리를 잡고 있는 인스턴스만</b>
     * 돌려준다. 설치는 버전별 디렉터리에 들어가므로 다른 버전을 실행 중인 런타임은 이번에
     * 교체할 파일을 잠그지 않는다 — 종료를 요구할 이유가 없다.
     *
     * <p>버전을 모르는 호출자는 {@code null} 을 준다. 그때는 살아 있는 인스턴스를 전부
     * 돌려준다 — 무엇을 설치할지 모르면 좁힐 근거가 없다.
     */
    public List<ForeignRuntimeInstance> findForeignLiveInstances(String targetVersion) {
        Path instancesDir = Paths.get(System.getProperty("user.home"), ".davis-code", "instances");
        List<ForeignRuntimeInstance> alive =
                ForeignRuntimeScanner.scan(instancesDir, runtimePort, this::isProcessRunning);
        List<ForeignRuntimeInstance> found;
        if (targetVersion == null || targetVersion.isEmpty()) {
            found = alive;
        } else {
            // versionDir 이 이름을 검증한다 — '../' 같은 값이 versionsDir 밖을 가리키면
            // 모든 인스턴스가 "다른 버전" 으로 분류돼 종료 요구가 통째로 사라진다.
            Path targetDir = layout.versionDir(targetVersion);
            found = new java.util.ArrayList<>();
            for (ForeignRuntimeInstance i : alive) {
                if (i.locksInstallDir(targetDir)) {
                    found.add(i);
                }
            }
            if (alive.size() != found.size()) {
                logger.info((alive.size() - found.size())
                        + " live instance(s) run a different version; not asking to stop them.");
            }
        }
        if (!found.isEmpty()) {
            logger.info("Found " + found.size() + " foreign runtime instance(s): " + found);
        }
        return found;
    }

    /**
     * 다른 IDE가 띄운 Runtime 에 graceful shutdown 을 요청하고 종료를 기다린다.
     *
     * <p>강제 종료로 승격하지 않는다. 남의 IDE 세션을 kill 로 끊지 않는다는 것이 이 경로의
     * 전제이며, 실패는 호출자가 사용자에게 안내한다.</p>
     *
     * <p>종료한 런타임을 대신 재시작해 주지 않고, 상대 IDE 가 자동으로 되살리지도 못한다 —
     * Eclipse 는 외부 사망을 {@link #isProcessRunning()} 에서 {@code manuallyStopped=true}
     * 로 기록하고 자동 시작 경로가 그 플래그에서 막힌다. 그래서 사용자가 상대 IDE 에서 직접
     * 다시 시작해야 하며, 확인 다이얼로그가 그 점을 미리 알린다.</p>
     *
     * @param instance 종료 대상
     * @param timeoutSeconds 포트 해제를 기다릴 최대 시간
     * @return 시간 안에 포트가 해제되면 true
     */
    public boolean shutdownForeignInstance(ForeignRuntimeInstance instance, int timeoutSeconds) {
        int port = instance.getPort();
        String contextId = buildContextId("FOREIGN-STOP", stopSequence.incrementAndGet());
        logLifecycle(contextId, "Requesting graceful shutdown of " + instance);

        requestGracefulShutdown(contextId, port);

        long deadline = System.currentTimeMillis() + timeoutSeconds * 1000L;
        while (System.currentTimeMillis() < deadline) {
            if (!isPortInUse(port)) {
                logLifecycle(contextId, "Foreign runtime on port " + port + " stopped");
                return true;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        logLifecycle(contextId, "Foreign runtime on port " + port
            + " still alive after " + timeoutSeconds + "s");
        return false;
    }

    /**
     * 특정 포트에서 대기 중인 프로세스의 PID 조회
     *
     * <p>명령 출력은 임시 파일로 받고 종료를 기다린 뒤 읽는다. 파이프로 받으면서 종료부터 기다리면, 출력이 파이프
     * 버퍼를 넘을 때 명령이 쓰기에서 막혀 시간 초과로 끝난다 — 그 포트의 연결 줄(TIME_WAIT 등)이 많으면 넘는다.</p>
     *
     * @param port 포트 번호
     * @return PID 문자열, 찾지 못하거나 조회하지 못하면 null
     */
    private String findProcessUsingPort(int port) {
        boolean windows = Platform.OS_WIN32.equals(Platform.getOS());
        ProcessBuilder pb = windows
                // Windows: findstr 는 부분 일치다 — 줄 선택은 PortListeners 가 한다
                ? new ProcessBuilder("cmd", "/c", "netstat -ano | findstr :" + port)
                // macOS/Linux: -sTCP:LISTEN 없이 실행하면 클라이언트(Eclipse WebSocket)도 포함되어 Eclipse가 kill될 수 있음
                : new ProcessBuilder("lsof", "-i", ":" + port, "-sTCP:LISTEN", "-t");
        Path output = null;
        try {
            output = Files.createTempFile("davis-port-query-", ".txt");
            Process process = pb.redirectOutput(output.toFile())
                    .redirectError(ProcessBuilder.Redirect.DISCARD)
                    .start();
            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();
                logger.warn("Port query timed out for port " + port);
                return null;
            }
            if (process.exitValue() != 0) {
                return null;
            }
            String text = new String(Files.readAllBytes(output));
            if (windows) {
                List<String> pids = PortListeners.fromNetstat(text, port);
                return pids.isEmpty() ? null : pids.get(0);
            }
            String first = text.trim().split("\\r?\\n")[0].trim(); // lsof -t 는 PID 만 출력한다
            return first.isEmpty() ? null : first;
        } catch (Exception e) {
            logger.warn("Failed to find process using port " + port + ": " + e.getMessage());
            return null;
        } finally {
            if (output != null) {
                try {
                    Files.deleteIfExists(output);
                } catch (IOException ignored) {
                    // 시간 초과로 명령이 아직 파일을 잡고 있으면 임시 디렉터리에 남는다
                }
            }
        }
    }

    /**
     * 재사용 후보 기록이 그 포트를 잡고 있는 프로세스의 것인지 확인한다 — {@link RecordPortBinding}.
     *
     * <p>{@link #findProcessUsingPort} 의 null 은 "점유자 없음" 과 "조회 도구 없음" 을 가르지 못하므로
     * 점유자 미확인으로 다루고 /health 에 묻는다.</p>
     */
    private boolean recordMatchesPortProcess(int port, long recordPid, Map<String, Object> record) {
        String ownerPid = findProcessUsingPort(port);
        Map<String, Object> health = ownerPid != null ? null : fetchHealth(port);
        Object admin = health != null ? health.get("admin") : null;
        Object launch = record.get("launch");
        return RecordPortBinding.matches(recordPid,
                nonEmptyString(record.get("version")),
                launch instanceof Map ? nonEmptyString(((Map<?, ?>) launch).get("davis_runtime_profile")) : null,
                ownerPid != null, ownerPid,
                health != null,
                health != null && health.get("pid") instanceof Number ? ((Number) health.get("pid")).longValue() : null,
                health != null ? nonEmptyString(health.get("version")) : null,
                admin instanceof Map ? nonEmptyString(((Map<?, ?>) admin).get("profile")) : null);
    }

    private static String nonEmptyString(Object value) {
        return value instanceof String && !((String) value).isEmpty() ? (String) value : null;
    }

    /**
     * 포트의 /health 응답 본문을 Map 으로 돌려준다. 200 이 아니거나 실패하면 null.
     */
    @SuppressWarnings("unchecked")
    private Map<String, Object> fetchHealth(int port) {
        try {
            URL healthUrl = new URL("http://127.0.0.1:" + port + "/health");
            HttpURLConnection conn = (HttpURLConnection) healthUrl.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(1000);
            conn.setReadTimeout(1000);
            try {
                if (conn.getResponseCode() != 200) {
                    return null;
                }
                try (java.io.InputStream body = conn.getInputStream()) {
                    return new com.fasterxml.jackson.databind.ObjectMapper().readValue(body, Map.class);
                }
            } finally {
                conn.disconnect();
            }
        } catch (Exception e) {
            logger.debug("Health fetch failed on port " + port + ": " + e.getMessage());
            return null;
        }
    }

    /**
     * PID로 프로세스 종료
     *
     * macOS에서 SIGTERM이 pystray 이벤트 루프에 막혀 작동하지 않으므로,
     * HTTP API (/_internal/shutdown)가 먼저 호출되어야 합니다.
     * 이 메서드는 HTTP API 호출 후에도 프로세스가 종료되지 않은 경우 사용됩니다.
     */
    private void killProcess(String pid) {
        logger.debug("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");
        logger.debug("📤 killProcess() called with PID: " + pid);
        logger.debug("━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━━");

        try {
            String os = Platform.getOS();
            ProcessBuilder pb;

            // macOS/Linux에서는 SIGTERM을 건너뛰고 바로 SIGKILL 사용
            // 이유: pystray 이벤트 루프가 SIGTERM을 차단하므로 효과가 없음
            // HTTP API (/_internal/shutdown)가 이미 graceful shutdown을 시도했음
            if (Platform.OS_WIN32.equals(os)) {
                // Windows: 먼저 정상 종료 시도
                logger.debug("Windows: Attempting graceful termination with taskkill");
                pb = new ProcessBuilder("taskkill", "/PID", pid);
                Process process = pb.start();
                boolean finished = process.waitFor(2, TimeUnit.SECONDS);

                if (finished && process.exitValue() == 0) {
                    logger.debug("Taskkill sent successfully, waiting for process to exit...");
                    Thread.sleep(3000);

                    if (!isProcessRunning(Long.parseLong(pid))) {
                        logger.debug("Process " + pid + " stopped gracefully");
                        return;
                    }
                }

                // Windows 강제 종료
                logger.warn("Process did not respond to taskkill, using /F flag");
                pb = new ProcessBuilder("taskkill", "/F", "/PID", pid);
            } else {
                // macOS/Linux: SIGTERM 건너뛰고 바로 SIGKILL
                logger.debug("Unix: Using SIGKILL (SIGTERM skipped due to pystray event loop)");
                pb = new ProcessBuilder("kill", "-9", pid);
            }

            Process process = pb.start();
            boolean finished = process.waitFor(3, TimeUnit.SECONDS);

            if (finished && process.exitValue() == 0) {
                logger.debug("Successfully killed process " + pid);
            } else {
                logger.warn("Failed to kill process " + pid);
            }
        } catch (Exception e) {
            logger.warn("Error killing process " + pid + ": " + e.getMessage());
        }
    }

    /**
     * Runtime 재시작 (Thread-safe with synchronized)
     */
    public synchronized void restart() throws Exception {
        logger.debug("Restarting runtime...");
        stop();
        Thread.sleep(1000);
        // 사용자가 포트 변경 후 재시작한 경우 새 포트로 기동
        int newPort = DavisPreferenceUtil.getRuntimePort();
        this.runtimePort = newPort;
        this.instanceDir = Paths.get(System.getProperty("user.home"), ".davis-code", "instances", String.valueOf(newPort));
        start();
    }


    /**
     * ZIP 파일 압축 해제 — 설치 디렉토리 밖을 가리키는 항목이 하나라도 있으면 아무것도 쓰지 않는다
     */
    private void extractZip(Path zipFile, Path targetDir) throws IOException {
        logger.debug("Extracting ZIP: " + zipFile + " to " + targetDir);
        ArchiveExtractor.extractZip(zipFile, targetDir);
        logger.debug("ZIP extraction completed");
    }

    /**
     * tar.gz 파일 압축 해제 — 설치 디렉토리 밖에 쓰지 않고(링크를 이어 붙인 이탈 포함) 실패하면 아무것도 남기지 않는다
     */
    private void extractTarGz(Path tarGzFile, Path targetDir) throws IOException {
        logger.debug("Extracting tar.gz: " + tarGzFile + " to " + targetDir);
        ArchiveExtractor.extractTarGz(tarGzFile, targetDir);
        logger.debug("tar.gz extraction completed");
    }

    private String formatBytes(long bytes) {
        if (bytes < 1024 * 1024) {
            return String.format("%.1f KB", bytes / 1024.0);
        } else {
            return String.format("%.1f MB", bytes / (1024.0 * 1024.0));
        }
    }

    // Getters

    /**
     * Check if Runtime is running (process-based check)
     * @return true if the runtime process is alive
     */
    private boolean isProcessRunning() {
        if (!isRunning || runtimeProcess == null) {
            return false;
        }

        if (!runtimeProcess.isAlive()) {
            logger.debug("Runtime process terminated externally, updating status to STOPPED");
            isRunning = false;
            status = RuntimeStatus.STOPPED;
            manuallyStopped = true;
            startedByThisSession = false;
            runtimeProcess = null;
            return false;
        }

        return true;
    }

    /**
     * Check if Runtime is running based on WebSocket connection state
     * This is more accurate than process check as it verifies actual connectivity
     * @return true if any WebSocket connection is active
     */
    public boolean isRunning() {
        // First check if process is running
        boolean processRunning = isProcessRunning();

        // If we have WebSocket managers, also check connection state
        try {
            com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry registry =
                com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry.getInstance();

            // If at least one WebSocket is connected, Runtime is definitely running
            if (registry.hasActiveConnection()) {
                return true;
            }

            // If no WebSocket connected but process is running, return process state
            // (Runtime might be starting up or no chat windows open yet)
            return processRunning;

        } catch (Exception e) {
            // Fallback to process check if WebSocket check fails
            logger.warn("Failed to check WebSocket state, falling back to process check", e);
            return processRunning;
        }
    }

    public String getRuntimeUrl() {
        return "http://127.0.0.1:" + runtimePort;
    }

    public void setProjectId(Integer projectId) {
        this.projectId = projectId;
    }

    public Integer getProjectId() {
        return projectId;
    }

    public RuntimeLayout getLayout() {
        return layout;
    }

    public int getRuntimePort() {
        return runtimePort;
    }

    /**
     * When reconnecting/connecting: if configured port is in use by another process (e.g. other IDE),
     * start() decides by port mode — auto picks a free port (not saved to preferences), fixed reconnects only to
     * this Eclipse's compatible runtime on that port and otherwise throws {@link PortConflictException}.
     * Call this before connect when user clicks Reconnect (VS Code ensureOwnRuntimeBeforeConnect parity).
     *
     * @return EnsureOwnResult with portChanged and newPort
     */
    public synchronized EnsureOwnResult ensureOwnRuntimeBeforeConnect() throws Exception {
        // External Runtime 모드: 포트 변경/프로세스 시작 없이 설정 포트를 그대로 사용
        if (DavisPreferenceUtil.isRuntimeExternal()) {
            int configuredPort = DavisPreferenceUtil.getRuntimePort();
            this.runtimePort = configuredPort;
            logger.info("External Runtime mode — using configured port {} without ownership check", configuredPort);
            return new EnsureOwnResult(false, configuredPort);
        }

        // 우리 Runtime이 살아 있으면 현재 포트 유지 (임시 포트 보호: 설정 8000인데 8001에서 돌고 있을 때 리셋 방지)
        if (runtimeProcess != null && runtimeProcess.isAlive()) {
            return new EnsureOwnResult(false, runtimePort);
        }

        // 우리 프로세스가 없을 때만 Preference에서 읽기
        int configuredPort = DavisPreferenceUtil.getRuntimePort();
        this.runtimePort = configuredPort;
        this.instanceDir = Paths.get(System.getProperty("user.home"), ".davis-code", "instances", String.valueOf(configuredPort));

        if (!isPortInUse(runtimePort)) {
            return new EnsureOwnResult(false, runtimePort);
        }

        // 포트가 사용 중이고 우리 프로세스가 없음 → 다른 IDE(VSCode 등)가 점유 중일 수 있음
        // isHealthy()만으로 "우리 것"이라 판단하면 다른 IDE Runtime에 연결되는 버그 발생
        // start()가 포트 모드에 따라 판정한다 — 자동: 빈 포트 할당, 고정: 이 Eclipse 런타임이면 재접속, 아니면 충돌
        logger.info("Port {} in use but no process handle, starting own runtime...", configuredPort);
        start();
        return new EnsureOwnResult(this.runtimePort != configuredPort, this.runtimePort);
    }

    /**
     * Whether the runtime process was started by the IDE (internal). If false, runtime was started externally (e.g. tray).
     */
    public boolean isInternalMode() {
        return runtimeProcess != null;
    }

    /**
     * Get instance directory path
     * @return Instance directory path (~/.davis-code/instances/{port}/)
     */
    public Path getInstanceDir() {
        return instanceDir;
    }

    private boolean requestGracefulShutdown(String contextId) {
        return requestGracefulShutdown(contextId, runtimePort);
    }

    /**
     * 정지를 요청하기 전에 그 포트에 붙은 이 Eclipse 의 연결을 닫고 런타임에서 빠질 때까지 잠깐 기다린다. 붙은 채로 요청하면
     * 런타임이 연결 수를 보고 정지를 거부해, 직접 띄운 런타임은 10초 대기 뒤 SIGTERM 으로, 핸들 없는 런타임은 kill 로 끝난다.
     * 다른 클라이언트 연결은 닫지 않으므로 그때는 지금처럼 거부된다(ADR-063). 다시 연결하는 일은 정지 뒤 흐름(업데이트·재시작)이 한다.
     */
    private void closeOwnConnections(String contextId, int port) {
        int closed;
        try {
            closed = com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry.getInstance().closeConnections(port);
        } catch (Exception | LinkageError e) {
            logger.debug("Failed to close own WebSocket connections: " + e.getMessage());
            return;
        }
        if (closed == 0) {
            return;
        }
        RuntimeLoad load = SharedRuntimeStopPolicy.awaitOwnDisconnect(() -> RuntimeLoad.fromHealth(fetchHealth(port)), 0,
                EXIT_LOAD_BUDGET_MILLIS, EXIT_LOAD_INTERVAL_MILLIS);
        logLifecycle(contextId, "Closed " + closed + " own connection(s) to port " + port
                + " before the shutdown request (load=" + load + ")");
    }

    /**
     * 지정한 포트의 Runtime 에 graceful shutdown 을 요청한다.
     *
     * <p>자기 포트가 아닌 인스턴스(다른 IDE 가 띄운 런타임)에도 쓰이므로 포트를 인자로 받는다.
     * 강제 종료는 하지 않는다 — 남의 IDE 세션을 kill 로 끊지 않기 위함이다.</p>
     */
    private boolean requestGracefulShutdown(String contextId, int port) {
        closeOwnConnections(contextId, port);
        try {
            URL url = new URL("http://127.0.0.1:" + port + "/api/shutdown");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(1500);
            conn.setReadTimeout(1500);
            conn.setDoOutput(true);
            conn.connect();
            int responseCode = conn.getResponseCode();
            logLifecycle(contextId, "Graceful shutdown request to port " + port
                + " responded with HTTP " + responseCode);
            return responseCode >= 200 && responseCode < 300;
        } catch (IOException e) {
            logLifecycle(contextId, "Graceful shutdown request to port " + port
                + " failed: " + e.getMessage());
            return false;
        }
    }

    /**
     * Runtime 재시작 요청 (설정 변경 후 적용용)
     *
     * IDE 주도 아키텍처: stop(true)로 종료 후 start()로 재시작합니다.
     * start()가 Preference에서 포트를 읽고 충돌 시 free port를 할당합니다.
     *
     * @return 재시작 성공 여부
     */
    public boolean requestRestart() {
        String contextId = buildContextId("RESTART", restartCounter.incrementAndGet());

        // 지금 포트에 /health 가 응답해도 이 Eclipse 의 런타임이라는 근거가 아니다(ADR-063). 남의 런타임이면 멈추지도 묻지도
        // 않는다 — 호출자의 재연결(ensureOwnRuntimeBeforeConnect)이 새 설정 포트로 자기 런타임을 준비하거나 미설치를 안내한다
        if (!isStopTarget()) {
            logger.info(contextId + " Not restarting runtime on port " + runtimePort
                + ": not started, adopted or connected by this Eclipse; leaving it running");
            return false;
        }
        if (status != RuntimeStatus.RUNNING && !isHealthy()) {
            logLifecycle(contextId, "Runtime not running, cannot request restart");
            return false;
        }
        if (!confirmStopIfShared()) {
            logLifecycle(contextId, "Restart cancelled: runtime is in use by other clients");
            return false;
        }

        try {
            logLifecycle(contextId, "Restarting Runtime (stop + start)...");
            status = RuntimeStatus.RESTARTING;

            // 1. 강제 종료 — 핸들이 없으면 이 Eclipse 의 기록으로 확인된 런타임만 멈춘다
            stop(true);
            manuallyStopped = false;  // stop()이 true로 설정하므로 재시작 시 다시 해제

            // 2. 재시작: start()가 Preference에서 포트를 읽고 충돌 처리까지 수행
            start();

            logLifecycle(contextId, "Runtime restart completed successfully");
            return true;
        } catch (Exception e) {
            logLifecycle(contextId, "Restart failed: " + e.getMessage());
            logger.error("Restart failed", e);
            status = RuntimeStatus.STOPPED;
            return false;
        }
    }

    private static final java.util.concurrent.atomic.AtomicInteger restartCounter =
        new java.util.concurrent.atomic.AtomicInteger(0);

    private boolean waitForExternalProcess(long pid, int timeoutSeconds) {
        long start = System.currentTimeMillis();
        long timeout = timeoutSeconds * 1000L;
        while (System.currentTimeMillis() - start < timeout) {
            if (!isProcessRunning(pid)) {
                return true;
            }
            try {
                Thread.sleep(500);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return false;
    }

    private String buildContextId(String prefix, int seq) {
        return "[" + prefix + "#" + seq + "]";
    }

    private void logLifecycle(String contextId, String message) {
        if (contextId == null || contextId.isEmpty()) {
            logger.debug(message);
        } else {
            logger.debug(contextId + " " + message);
        }
    }

    private String buildStateSnapshot() {
        String processInfo;
        if (runtimeProcess != null) {
            processInfo = "pid=" + runtimeProcess.pid() + ", alive=" + runtimeProcess.isAlive();
        } else {
            processInfo = "pid=<none>";
        }
        return "status=" + status +
            ", isRunning=" + isRunning +
            ", runtimePid=" + (runtimePid != null ? runtimePid : "<none>") +
            ", process=" + processInfo;
    }

    /**
     * Get current runtime status
     * @return Current RuntimeStatus
     */
    public RuntimeStatus getStatus() {
        // Check if process was terminated externally before returning status
        // Only check if we have a process reference (Eclipse-managed process)
        // External processes (runtimeProcess == null) are checked via health check in StatusLine
        if (status == RuntimeStatus.RUNNING && runtimeProcess != null) {
            isProcessRunning(); // This will update status to STOPPED if process died
        }
        return status;
    }

    /**
     * Get status display name (한글)
     * @return Status display name
     */
    public String getStatusDisplayName() {
        return status.getDisplayName();
    }

    /**
     * 사용자가 수동으로 Runtime을 중지했는지 여부
     * @return true if manually stopped by user
     */
    public boolean isManuallyStopped() {
        return manuallyStopped;
    }

    /**
     * 수동 중지 플래그를 해제합니다.
     * 사용자가 재연결 버튼을 클릭할 때 호출됩니다.
     */
    public void clearManuallyStopped() {
        manuallyStopped = false;
        logger.debug("Manual stop flag cleared by user request");
    }

    /**
     * Whether this Eclipse session started (or reused) the runtime.
     * Used by RuntimeStatusPoller to avoid showing GREEN status for foreign runtimes.
     */
    public boolean isStartedByThisSession() {
        return startedByThisSession;
    }

    /**
     * Health 체크 결과로 상태를 동기화합니다.
     * StatusLine에서 STOPPED 상태인데 실제로 Runtime이 실행 중인 경우 호출됩니다.
     * (예: self-restart API로 재시작된 경우)
     *
     * @param isHealthy health 체크 결과 (true = Runtime 실행 중)
     */
    public void syncStatusFromHealth(boolean isHealthy) {
        if (isHealthy && (status == RuntimeStatus.STOPPED || status == RuntimeStatus.STARTING || status == RuntimeStatus.RESTARTING)) {
            if (!startedByThisSession) {
                return;
            }
            logger.debug("Detected running Runtime via health check (was {}), syncing to RUNNING on port {}", status, runtimePort);
            status = RuntimeStatus.RUNNING;
            isRunning = true;
            // 막 띄운 프로세스의 핸들을 지우면 Eclipse 종료 때 채택 런타임으로 보고 끄지 않는다 (DC-3090)
            runtimeProcess = HealthSyncHandlePolicy.handleAfterHealthSync(runtimeProcess);
            if (runtimeProcess == null) {
                runtimePid = null;
            }
        }
    }

    /**
     * 채택(adopted) 런타임 사망 down-sync.
     * 프로세스 핸들 없이 붙은 런타임(runtimeProcess=null — 창 리로드 후 재접속,
     * 이전 세션 기동 런타임 등)이 죽으면 isProcessRunning() 경로가 동작하지 않아
     * 내부 status가 RUNNING에 잔류한다. 이 경우 status를 STOPPED로 리셋한다.
     * (VSCode maybeMarkStoppedWhenRunningButHealthDown 패리티)
     *
     * 호출자 책임: health 사망을 재확인(이중 확인)한 뒤에만 호출할 것 —
     * 일시적 health 블립을 STOPPED로 오판하면 up-sync(syncStatusFromHealth)가
     * startedByThisSession인 경우에만 복원되므로 오판 비용이 크다.
     *
     * startedByThisSession·manuallyStopped는 건드리지 않는다 — 오판 시
     * evaluator STOPPED 분기의 health 재확인 → syncStatusFromHealth(true) 복원
     * 경로를 보존하기 위함.
     *
     * @return status를 STOPPED로 리셋했으면 true
     */
    public synchronized boolean maybeMarkStoppedWhenRunningButHealthDown() {
        boolean hasLiveManagedHandle = runtimeProcess != null && runtimeProcess.isAlive();
        if (!AdoptedRuntimeDownSyncPolicy.isDownSyncCandidate(status, hasLiveManagedHandle)) {
            return false;
        }
        logger.debug("Adopted runtime down-sync: RUNNING with no live managed handle and health confirmed down → STOPPED ("
            + buildStateSnapshot() + ")");
        status = RuntimeStatus.STOPPED;
        isRunning = false;
        runtimeProcess = null;
        runtimePid = null;
        return true;
    }

    /**
     * settings.json에서 stable_only 설정 읽기
     * 기본값: true (stable 버전만)
     *
     * @return stable_only 설정값
     */
    public boolean isStableOnly() {
        boolean result = DavisPreferenceUtil.isRuntimeStableOnly();
        logger.debug("isStableOnly: " + result + " (from Eclipse Preferences)");
        return result;
    }

    /**
     * DC-878: 사용자 지정 LLM 설정을 ProcessBuilder 환경 변수에 주입
     * enabled=false 또는 필수 필드 누락이면 해제(env 변수 미설정)
     *
     * @param pb ProcessBuilder 인스턴스
     */
    private void injectPersonalLlmEnvVars(ProcessBuilder pb) {
        try {
            com.skax.davis.ui.preference.PersonalLlmConfig config =
                com.skax.davis.ui.preference.PersonalLlmManager.loadConfig();

            if (!config.isValid()) {
                logger.debug("Personal LLM disabled or invalid - not injecting env vars");
                return;
            }

            // enabled + provider + model + base_url이 모두 유효함
            pb.environment().put("DAVIS_PERSONAL_LLM_ENABLED", "true");
            pb.environment().put("DAVIS_PERSONAL_LLM_PROVIDER", config.providerType());
            pb.environment().put("DAVIS_PERSONAL_LLM_MODEL", config.model());
            pb.environment().put("DAVIS_PERSONAL_LLM_BASE_URL", config.baseUrl());

            // API 키 (저장되어 있을 경우만)
            String apiKey = com.skax.davis.ui.preference.PersonalLlmManager.getApiKey();
            if (apiKey != null && !apiKey.isEmpty()) {
                pb.environment().put("DAVIS_PERSONAL_LLM_API_KEY", apiKey);
            }

            logger.debug("Personal LLM env vars injected: provider=" + config.providerType() +
                         ", model=" + config.model() + ", baseUrl=" + config.baseUrl());
        } catch (Exception e) {
            logger.warn("Failed to inject personal LLM env vars: " + e.getMessage());
        }
    }
}
