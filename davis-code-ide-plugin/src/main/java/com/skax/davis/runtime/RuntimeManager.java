package com.skax.davis.runtime;

import java.io.BufferedReader;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.GZIPInputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

import org.apache.commons.compress.archivers.tar.TarArchiveEntry;
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream;

import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.Platform;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;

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
        RUNNING("실행 중"),
        STOPPING("종료 중...");

        private final String displayName;

        RuntimeStatus(String displayName) {
            this.displayName = displayName;
        }

        public String getDisplayName() {
            return displayName;
        }
    }

    // Admin API URL 상수 (반드시 /api/ 경로 포함)
    private static final String DEFAULT_ADMIN_API_URL = "http://localhost:8001/api/";
    private static final int DEFAULT_RUNTIME_PORT = 8000;

    private Process runtimeProcess;
    private Path runtimeHome;
    private int runtimePort = DEFAULT_RUNTIME_PORT;  // 기본값 8000 (필요 시 eclipse.ini에서 override)
    private boolean isRunning = false;
    private String runtimePid = null;  // 외부에서 시작된 Runtime의 PID (트레이 아이콘 등)
    private RuntimeStatus status = RuntimeStatus.STOPPED;  // 현재 상태
    private volatile boolean stopOnExit = true;  // Eclipse 종료 시 Runtime 종료 여부 (기본값: true)
    private volatile boolean manuallyStopped = false;  // 사용자가 수동으로 중지했는지 여부

    private final AtomicInteger startSequence = new AtomicInteger(0);
    private final AtomicInteger stopSequence = new AtomicInteger(0);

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
        // 런타임 홈 디렉토리: ~/.davis-code/runtime/
        String userHome = System.getProperty("user.home");
        this.runtimeHome = Paths.get(userHome, ".davis-code", "runtime");

        this.runtimePort = DavisPreferenceUtil.getRuntimePort();

        // Eclipse 종료 시 Runtime 종료 여부 preference 읽기
        try {
            this.stopOnExit = DavisPreferenceUtil.isStopRuntimeOnExit();
            logger.debug("Stop on exit preference loaded: " + this.stopOnExit);
        } catch (Exception e) {
            logger.warn("Failed to load stop on exit preference, using default: true", e);
            this.stopOnExit = true;
        }

        logger.debug("RuntimeManager initialized. Home: " + runtimeHome + ", Port: " + runtimePort);

        // JVM Shutdown Hook 등록 (Eclipse 비정상 종료 시에도 Runtime 프로세스 종료)
        registerShutdownHook();
    }

    /**
     * Get Admin Backend URL from preference store or default
     * Priority: preference store > default (http://localhost:8001)
     *
     * 이 메서드는 매번 preference store에서 최신 값을 읽어옴 (캐싱 없음)
     * 이를 통해 preference 변경 시 별도 동기화 없이도 항상 최신 값 사용
     */
    private String getAdminApiUrl() {
        String url = DavisPreferenceUtil.getAdminBackendUrl();
        if (url == null || url.isBlank()) {
            return DEFAULT_ADMIN_API_URL;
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
     * Get base URL without /api path (e.g., http://localhost:8001)
     * Used for URL path manipulation
     */
    private String getBaseUrl() {
        String apiUrl = getAdminApiUrl();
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
            // 1. 설치 디렉토리 생성
            logger.debug("Creating runtime directory...");
            Files.createDirectories(runtimeHome);
            monitor.worked(1);

            // 2. 다운로드 및 설치
            logger.debug("Downloading runtime...");
            monitor.subTask("Runtime 다운로드 중...");
            downloadAndInstall(monitor);
            monitor.worked(2);

            monitor.done();
            logger.debug("Runtime download completed");

        } catch (Exception e) {
            monitor.done();
            logger.error("Runtime download failed", e);
            throw e;
        }
    }

    /**
     * JVM Shutdown Hook 등록
     * Eclipse가 비정상 종료되어도 Runtime 프로세스가 orphan으로 남지 않도록 보장
     *
     * 사용자 설정에 따라 Runtime 종료 여부 결정:
     * - stop on exit = true: Runtime 종료 (기본값)
     * - stop on exit = false: Runtime 유지
     *
     * 주의: Shutdown Hook 실행 시점에는 OSGi가 종료되어 Preference Service를 사용할 수 없으므로
     * RuntimeManager 생성자에서 미리 읽어둔 stopOnExit 필드 값을 사용
     */
    private void registerShutdownHook() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            // stopOnExit 필드 사용 (OSGi 종료 후에도 접근 가능)
            logger.debug("Shutdown hook: Stop on exit = " + stopOnExit);

            if (!stopOnExit) {
                logger.debug("Shutdown hook: Keeping runtime running (stop on exit disabled)");
                return;
            }

            // Eclipse가 시작한 프로세스 종료
            if (runtimeProcess != null && runtimeProcess.isAlive()) {
                logger.debug("Shutdown hook: Stopping Eclipse-managed runtime process (stop on exit enabled)...");
                try {
                    stopProcess("[HOOK]", true); // graceful shutdown already requested
                } catch (Exception e) {
                    logger.error("Shutdown hook: Failed to stop Eclipse-managed runtime", e);
                }
            }

            // 외부에서 시작한 프로세스 종료 (트레이 아이콘 등)
            // runtimePid가 없으면 runtime.json 파일에서 직접 읽기
            String pidToKill = runtimePid;
            if (pidToKill == null) {
                try {
                    String userHome = System.getProperty("user.home");
                    Path runtimeConfigFile = Paths.get(userHome, ".davis-code", "runtime.json");

                    if (Files.exists(runtimeConfigFile)) {
                        logger.debug("Shutdown hook: Reading PID from runtime.json...");
                        String jsonContent = Files.readString(runtimeConfigFile);

                        if (jsonContent == null || jsonContent.isBlank()) {
                            logger.warn("Shutdown hook: runtime.json exists but is empty");
                        } else {
                            pidToKill = extractJsonValue(jsonContent, "pid");

                            if (pidToKill != null && !pidToKill.isBlank()) {
                                logger.debug("Shutdown hook: Read PID from runtime.json: " + pidToKill);
                            } else {
                                logger.warn("Shutdown hook: runtime.json exists but PID field is empty or null");
                            }
                        }
                    } else {
                        logger.debug("Shutdown hook: runtime.json does not exist, no external runtime to stop");
                    }
                } catch (Exception e) {
                    logger.warn("Shutdown hook: Failed to read runtime.json: " + e.getClass().getSimpleName() + " - " + e.getMessage());
                }
            }

            if (pidToKill != null && !pidToKill.isBlank()) {
                logger.debug("Shutdown hook: Stopping externally-managed runtime (PID: " + pidToKill + ", stop on exit enabled)...");
                try {
                    // PID 문자열을 숫자로 변환 (유효성 검증)
                    long pid = Long.parseLong(pidToKill.trim());

                    if (pid <= 0) {
                        logger.error("Shutdown hook: Invalid PID value: " + pid + " (must be positive)");
                        return;
                    }

                    if (isProcessRunning(pid)) {
                        // graceful shutdown은 requestShutdown()에서 이미 요청했으므로
                        // 여기서는 프로세스가 아직 살아있는지만 확인하고 종료
                        logger.debug("Shutdown hook: Waiting 3s for external runtime to exit gracefully...");
                        boolean exited = waitForExternalProcess(pid, 3);
                        if (!exited) {
                            logger.debug("Shutdown hook: External runtime still running, issuing kill command");
                            killProcess(pidToKill);
                        } else {
                            logger.debug("Shutdown hook: External runtime exited gracefully");
                        }
                    } else {
                        logger.debug("Shutdown hook: External runtime already exited (PID: " + pid + " not found)");
                    }
                } catch (NumberFormatException e) {
                    logger.error("Shutdown hook: Invalid PID format in runtime.json: '" + pidToKill + "' (not a number)");
                } catch (Exception e) {
                    logger.error("Shutdown hook: Failed to stop externally-managed runtime: " + e.getClass().getSimpleName() + " - " + e.getMessage());
                }
            }

            if (runtimeProcess == null && pidToKill == null) {
                logger.debug("Shutdown hook: No runtime process to stop");
            }
        }, "Runtime-Shutdown-Hook"));
        logger.debug("JVM Shutdown Hook registered for Runtime cleanup");
    }

    /**
     * Eclipse 종료 시 Runtime 종료 여부 설정
     * DavisCodeUI.stop()에서 호출하여 최신 preference 값 반영
     *
     * @param stopOnExit true면 Eclipse 종료 시 Runtime도 종료, false면 유지
     */
    public void setStopOnExit(boolean stopOnExit) {
        this.stopOnExit = stopOnExit;
        logger.debug("Stop on exit preference updated: " + stopOnExit);
    }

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
            // 1. 설치 디렉토리 생성
            logger.debug("Creating runtime directory...");
            Files.createDirectories(runtimeHome);
            monitor.worked(1);

            // 2. 설치 확인 및 다운로드 (Fallback 로직 포함)
            boolean runtimeReady = ensureRuntimeAvailable(monitor);

            if (!runtimeReady) {
                // Runtime이 없고 서버에서 다운로드도 불가능한 경우
                // 예외를 던지지 않고 조용히 스킵 - 기존 방식처럼 WebSocket 연결 실패로 처리됨
                logger.warn("Runtime not available - skipping initialization");
                logger.debug("Chat will show connection error when WebSocket fails to connect");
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
            } catch (Exception e) {
                logger.error("Failed to download Runtime: " + e.getMessage());
                logger.debug("Checking for manually installed Runtime...");

                // 다운로드 실패 후 수동 설치 확인 (downloadAndInstall이 부분적으로 성공했을 수 있음)
                if (isInstalled()) {
                    logger.debug("Found manually installed or partially downloaded Runtime, using it");
                    monitor.worked(2);
                    return true;
                }

                // 완전히 실패
                logger.error("No Runtime available - download failed and no manual installation found");
                return false;
            }
        }

        // Case 2: 이미 설치됨 - 업데이트 시도 (실패해도 기존 버전 사용)
        logger.debug("Runtime already installed, checking for updates...");

        if (needsUpdate()) {
            logger.debug("Update available, attempting download...");
            monitor.subTask("Runtime 업데이트 중...");

            try {
                downloadAndInstall(monitor);
                logger.debug("Runtime updated successfully");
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
     * RuntimeDownloader 초기화 (매번 새로 생성)
     * Admin API URL은 preference store에서 최신 값을 읽어 사용
     *
     * downloader를 캐싱하지 않고 매번 새로 생성하여 preference 변경이 즉시 반영되도록 함
     */
    private RuntimeDownloader getDownloader() {
        String adminApiUrl = getAdminApiUrl();
        RuntimeDownloader newDownloader = new RuntimeDownloader(adminApiUrl);
        logger.debug("RuntimeDownloader created with URL: " + adminApiUrl);
        return newDownloader;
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
     */
    private void downloadAndInstall(IProgressMonitor monitor) throws Exception {
        monitor.beginTask("Runtime 다운로드 및 설치", 100);

        try {
            // 1. Manifest 조회 (최신 버전 확인)
            monitor.subTask("버전 정보 확인 중...");
            logger.debug("Fetching runtime manifest...");
            RuntimeManifest manifest = getDownloader().fetchManifest();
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

            logger.debug("Downloading runtime for platform: " + platform);
            logger.debug("Download URL from manifest: " + platformInfo.url);
            logger.debug("File size: " + formatBytes(platformInfo.size));

            // 3. 다운로드 URL 수정 (baseUrl로 교체)
            String downloadUrl = fixDownloadUrl(platformInfo.url);
            logger.debug("Corrected download URL: " + downloadUrl);

            // 다운로드 파일 (형식은 나중에 감지)
            Path downloadFile = runtimeHome.resolve("davis-runtime.download");
            monitor.subTask(String.format(
                "Runtime 다운로드 중... (%s)",
                formatBytes(platformInfo.size)
            ));

            getDownloader().download(
                downloadUrl,
                downloadFile,
                platformInfo.size,
                monitor
            );

            // 4. 파일 체크섬 검증
            monitor.subTask("파일 무결성 확인 중...");
            logger.debug("Verifying file checksum...");
            boolean valid = getDownloader().verifyChecksum(downloadFile, platformInfo.sha256);
            if (!valid) {
                Files.deleteIfExists(downloadFile);
                throw new IOException("다운로드한 파일의 체크섬이 일치하지 않습니다");
            }
            monitor.worked(10);
            logger.debug("Checksum verification passed");

            // 5. 파일 형식 감지 및 압축 해제
            monitor.subTask("압축 해제 중...");
            String archiveType = detectArchiveType(downloadFile);
            logger.debug("Detected archive type: " + archiveType);

            if ("tar.gz".equals(archiveType) || "gzip".equals(archiveType)) {
                logger.debug("Extracting tar.gz file...");
                extractTarGz(downloadFile, runtimeHome);
            } else if ("zip".equals(archiveType)) {
                logger.debug("Extracting ZIP file...");
                extractZip(downloadFile, runtimeHome);
            } else {
                // 단일 실행 파일인 경우 (압축 없음)
                logger.debug("Single executable file detected, moving to target...");
                Path executable = runtimeHome.resolve("davis-runtime");
                Files.move(downloadFile, executable);
            }
            monitor.worked(10);

            // 다운로드 파일 삭제
            Files.deleteIfExists(downloadFile);
            logger.debug("Archive extraction completed");

            // 6. 실행 권한 부여 (Unix/Mac)
            Path executable = getRuntimeExecutable();
            if (!Platform.OS_WIN32.equals(platform)) {
                logger.debug("Setting executable permission...");
                executable.toFile().setExecutable(true, false);
            }

            // 7. 버전 정보 저장
            Files.writeString(runtimeHome.resolve(".version"), manifest.version);

            // 8. .env 파일 생성 (런타임이 현재 디렉토리의 .env를 읽음)
            createDefaultEnvFile();

            monitor.worked(5);
            monitor.done();

            logger.debug("Runtime v" + manifest.version + " 설치 완료");

        } catch (Exception e) {
            monitor.done();
            logger.error("Runtime download failed", e);
            throw e;  // 원본 Exception을 그대로 throw
        }
    }

    /**
     * 설치 여부 확인
     */
    public boolean isInstalled() {
        Path executable = getRuntimeExecutable();
        boolean installed = Files.exists(executable) && Files.isExecutable(executable);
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
            // 로컬 버전 확인
            Path versionFile = runtimeHome.resolve(".version");
            if (!Files.exists(versionFile)) {
                // .version 파일이 없으면 수동 설치로 간주
                // 수동 설치된 Runtime은 자동 업데이트하지 않음
                logger.debug("Version file not found - assuming manual installation, skipping update");
                return false;
            }
            String localVersion = Files.readString(versionFile).trim();

            // 서버 버전 확인
            RuntimeManifest manifest = getDownloader().fetchManifest();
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
     * 현재 설치된 Runtime 버전 반환
     * @return 설치된 버전 문자열, 수동 설치인 경우 "manual", 설치되지 않았으면 null
     */
    public String getInstalledVersion() {
        try {
            Path versionFile = runtimeHome.resolve(".version");
            if (!Files.exists(versionFile)) {
                // .version 파일이 없지만 실행 파일이 있으면 수동 설치
                if (isInstalled()) {
                    return "manual";
                }
                return null;
            }
            return Files.readString(versionFile).trim();
        } catch (Exception e) {
            logger.warn("Failed to read installed version: " + e.getMessage());
            return null;
        }
    }

    /**
     * 서버에서 사용 가능한 최신 Runtime 버전 반환
     * @return 사용 가능한 최신 버전 문자열, 가져오기 실패 시 null
     */
    public String getAvailableVersion() {
        try {
            RuntimeManifest manifest = getDownloader().fetchManifest();
            return manifest.version;
        } catch (Exception e) {
            logger.warn("Failed to fetch available version: " + e.getMessage());
            return null;
        }
    }

    /**
     * OS별 실행 파일 경로
     * 새 구조: runtimeHome/davis-runtime (또는 davis-runtime.exe)
     * 레거시 구조: runtimeHome/dist/davis-runtime (하위 호환성)
     */
    private Path getRuntimeExecutable() {
        String os = Platform.getOS();

        if (Platform.OS_WIN32.equals(os)) {
            // Windows: davis-runtime.exe
            // 새 구조 먼저 확인
            Path newPath = runtimeHome.resolve("davis-runtime.exe");
            if (Files.exists(newPath)) {
                return newPath;
            }
            // 레거시 구조 (dist/ 폴더)
            return runtimeHome.resolve("dist/davis-runtime.exe");
        } else if (Platform.OS_MACOSX.equals(os)) {
            // macOS: 새 구조 먼저 확인 (단일 실행 파일)
            Path newPath = runtimeHome.resolve("davis-runtime");
            if (Files.exists(newPath)) {
                return newPath;
            }
            // 레거시 구조: .app 번들 확인
            Path appBundle = runtimeHome.resolve("dist/davis-runtime.app/Contents/MacOS/davis-runtime");
            if (Files.exists(appBundle)) {
                return appBundle;
            }
            // 레거시 구조: 단일 실행 파일 (onefile 모드)
            return runtimeHome.resolve("dist/davis-runtime");
        } else {
            // Linux: davis-runtime
            // 새 구조 먼저 확인
            Path newPath = runtimeHome.resolve("davis-runtime");
            if (Files.exists(newPath)) {
                return newPath;
            }
            // 레거시 구조
            return runtimeHome.resolve("dist/davis-runtime");
        }
    }

    /**
     * Runtime 시작 (Thread-safe with synchronized)
     */
    public synchronized void start() throws Exception {
        String startContext = buildContextId("START", startSequence.incrementAndGet());
        logLifecycle(startContext, "Start requested (installed=" + isInstalled() + ", runtimeHome=" + runtimeHome + ", port=" + runtimePort + ")");
        logLifecycle(startContext, "State before start: " + buildStateSnapshot());

        // 이미 실행 중이면 즉시 반환
        if (isRunning) {
            logLifecycle(startContext, "Runtime already running, skipping start");
            return;
        }

        // 수동 중지 플래그 해제 (사용자가 명시적으로 시작 요청)
        manuallyStopped = false;

        // 상태를 STARTING으로 변경
        status = RuntimeStatus.STARTING;
        logLifecycle(startContext, "Runtime status changed to STARTING");

        try {
            Path executable = getRuntimeExecutable();
            if (!Files.exists(executable)) {
                throw new FileNotFoundException("Runtime이 설치되지 않았습니다: " + executable);
            }

            // Runtime이 이미 실행 중인지 확인 (트레이 아이콘으로 독립 실행 중일 수 있음)
            checkExistingRuntime();
            logLifecycle(startContext, "After existing runtime check: " + buildStateSnapshot());

            // checkExistingRuntime()이 기존 Runtime을 발견하면 isRunning = true로 설정됨
            // 이 경우 새 프로세스를 시작하지 않고 기존 Runtime 사용
            if (isRunning) {
                logLifecycle(startContext, "Using existing runtime on port " + runtimePort + ", skipping process start");
                status = RuntimeStatus.RUNNING;
                return;
            }

            logLifecycle(startContext, "Starting DAVIS Runtime executable " + executable + " on port " + runtimePort + "…");

            ProcessBuilder pb = new ProcessBuilder(executable.toString());
            pb.directory(runtimeHome.toFile());
            pb.redirectErrorStream(true);

            // 기본 환경 변수
            pb.environment().put("PYTHONUNBUFFERED", "1");
            pb.environment().put("PYTHONIOENCODING", "utf-8");

            // Runtime 설정을 환경 변수로 전달 (Eclipse Preferences가 단일 소스)
            pb.environment().put("PORT", String.valueOf(runtimePort));
            pb.environment().put("HOST", "127.0.0.1");

            // Admin API URL 환경 변수 전달
            String adminApiUrl = getAdminApiUrl();
            if (adminApiUrl != null && !adminApiUrl.isEmpty()) {
                pb.environment().put("ADMIN_API_URL", adminApiUrl);
                logger.debug("ADMIN_API_URL set to: " + adminApiUrl);
            }

            // 프로세스 시작
            runtimeProcess = pb.start();
            isRunning = true; // 프로세스 시작 직후 플래그 설정하여 중복 시작 방지
            logLifecycle(startContext, "Runtime process spawned (pid=" + runtimeProcess.pid() + ")");

            // 출력 캡처
            startOutputCapture();

            // 헬스 체크 (60초 타임아웃: CSV 다운로드 등 초기화 시간 고려)
            long healthStart = System.currentTimeMillis();
            if (waitForHealthy(60)) {
                long elapsed = System.currentTimeMillis() - healthStart;
                logLifecycle(startContext, "Runtime reported healthy in " + elapsed + " ms on port " + runtimePort);
                status = RuntimeStatus.RUNNING;
            } else {
                logLifecycle(startContext, "Runtime failed to report healthy within timeout, invoking stop()");
                isRunning = false; // 헬스 체크 실패 시 플래그 해제
                status = RuntimeStatus.STOPPED;
                stop();
                throw new Exception("Runtime 시작 시간 초과 (60초)");
            }
        } catch (Exception e) {
            logLifecycle(startContext, "Start failed: " + e.getMessage());
            status = RuntimeStatus.STOPPED;
            throw e;
        }
    }

    /**
     * Runtime 출력 캡처
     */
    private void startOutputCapture() {
        Thread outputThread = new Thread(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(runtimeProcess.getInputStream()))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    logger.debug("[Runtime] " + line);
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
     * 헬스 체크
     */
    /**
     * 외부에서 런타임 상태를 확인할 수 있도록 공개된 헬스 체크 대기 API.
     *
     * @param timeoutSeconds 최대 대기 시간(초)
     * @return 헬스 체크 성공 여부
     */
    public boolean waitForHealthy(int timeoutSeconds) {
        return internalWaitForHealthy(timeoutSeconds);
    }

    /**
     * 헬스 체크
     */
    private boolean internalWaitForHealthy(int timeoutSeconds) {
        long startTime = System.currentTimeMillis();
        long timeout = timeoutSeconds * 1000;
        int attempt = 0;

        logger.debug("Waiting for runtime to be healthy (timeout: " + timeoutSeconds + "s)");

        while (System.currentTimeMillis() - startTime < timeout) {
            attempt++;
            long attemptStart = System.currentTimeMillis();
            try {
                URL healthUrl = new URL("http://127.0.0.1:" + runtimePort + "/health");
                HttpURLConnection conn = (HttpURLConnection) healthUrl.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(1000);
                conn.setReadTimeout(1000);

                int responseCode = conn.getResponseCode();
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

            try {
                Thread.sleep(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return false;
            }
        }

        logger.error("Runtime health check timeout after " + attempt + " attempts");
        return false;
    }

    /**
     * Runtime 종료 (Thread-safe with synchronized)
     */
    public synchronized void stop() {
        String stopContext = buildContextId("STOP", stopSequence.incrementAndGet());
        logLifecycle(stopContext, "Stop requested. Current state: " + buildStateSnapshot());

        if (!isRunning) {
            logLifecycle(stopContext, "Runtime not running (isRunning=false), nothing to stop");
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
            // 외부에서 시작한 프로세스인 경우 (트레이 아이콘 등)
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
            status = RuntimeStatus.STOPPED;
            logLifecycle(stopContext, "✅ Runtime stopped successfully. Final state: " + buildStateSnapshot());
        } catch (Exception e) {
            logger.error("Error during stop", e);
            status = RuntimeStatus.STOPPED;
            isRunning = false;
        }
    }

    /**
     * Runtime에게 graceful shutdown만 요청하고 즉시 리턴
     * Eclipse 종료 시 빠른 종료를 위해 사용
     * 실제 프로세스 종료는 JVM Shutdown Hook이 처리
     */
    public synchronized void requestShutdown() {
        String context = buildContextId("SHUTDOWN_REQ", stopSequence.incrementAndGet());
        logLifecycle(context, "Graceful shutdown requested (fast mode for Eclipse exit)");

        if (!isRunning) {
            logLifecycle(context, "Runtime not running, nothing to shutdown");
            return;
        }

        // HTTP API로 graceful shutdown 요청만 보내고 즉시 리턴
        requestGracefulShutdown(context);
        logLifecycle(context, "Graceful shutdown signal sent, Eclipse will exit immediately");
        logLifecycle(context, "Shutdown Hook will handle actual process termination");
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
     * 기존 Runtime 프로세스 확인
     * runtime.json 파일을 읽어서 이미 Runtime이 실행 중인지 확인
     * 실행 중이면 Eclipse는 새 프로세스를 시작하지 않고 기존 것을 사용
     */
    private void checkExistingRuntime() throws Exception {
        try {
            // 1. ~/.davis-code/runtime.json 파일 읽기
            String userHome = System.getProperty("user.home");
            Path runtimeConfigFile = Paths.get(userHome, ".davis-code", "runtime.json");

            if (!Files.exists(runtimeConfigFile)) {
                logger.debug("No runtime.json found, will start new runtime");
                return;
            }

            // 2. JSON 파일 읽기
            String jsonContent = Files.readString(runtimeConfigFile);

            // 3. PID와 Port 추출
            String pidStr = extractJsonValue(jsonContent, "pid");
            String portStr = extractJsonValue(jsonContent, "port");

            if (pidStr == null || pidStr.isEmpty()) {
                logger.warn("PID not found in runtime.json, cleaning up stale config");
                Files.deleteIfExists(runtimeConfigFile);
                return;
            }

            long pid = Long.parseLong(pidStr);
            logger.debug("Found existing runtime in config - PID: " + pid + ", Port: " + portStr);

            // 4. 프로세스가 실제로 실행 중인지 확인
            if (isProcessRunning(pid)) {
                // Runtime이 이미 실행 중 - 트레이 아이콘으로 실행 중일 가능성
                logger.debug("Runtime is already running (PID: " + pid + "), Eclipse will use existing instance");

                // PID 저장 (Eclipse에서 종료할 수 있도록)
                this.runtimePid = pidStr;
                this.isRunning = true;

                // 포트가 다르면 기존 Runtime 종료 후 새 포트로 재시작
                if (portStr != null && !portStr.isEmpty()) {
                    int existingPort = Integer.parseInt(portStr);
                    if (existingPort != runtimePort) {
                        logger.warn("Port mismatch - existing: " + existingPort + ", configured: " + runtimePort);
                        logger.debug("Stopping existing runtime to restart on new port: " + runtimePort);

                        // 기존 Runtime 프로세스 종료
                        killProcess(String.valueOf(pid));
                        this.runtimePid = null;
                        this.isRunning = false;

                        // runtime.json 파일 삭제
                        Files.deleteIfExists(runtimeConfigFile);

                        // 잠시 대기 (프로세스 종료 완료 대기)
                        try {
                            Thread.sleep(1000);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }

                        logger.debug("Existing runtime stopped, will start new instance on port: " + runtimePort);
                        return; // 새 프로세스 시작을 위해 리턴
                    }
                }

                // 포트가 같으면 기존 Runtime 사용
                this.isRunning = true;
                logger.debug("Eclipse will connect to existing runtime on port: " + runtimePort);
                return; // 정상 종료 - 예외 던지지 않음
            } else {
                // 프로세스는 종료되었지만 config 파일이 남아있는 경우 (비정상 종료)
                logger.debug("Runtime process (PID: " + pid + ") not running, cleaning up stale config file");
                Files.deleteIfExists(runtimeConfigFile);
            }

        } catch (NumberFormatException e) {
            logger.warn("Invalid PID in runtime.json: " + e.getMessage());
        } catch (Exception e) {
            logger.warn("Failed to check for existing runtime: " + e.getMessage());
        }
    }

    /**
     * JSON 문자열에서 값 추출 (간단한 파싱)
     * 숫자 또는 문자열 값 모두 지원
     */
    private String extractJsonValue(String json, String key) {
        try {
            // 숫자 값 매칭: "key": 123
            String numberPattern = "\"" + key + "\"\\s*:\\s*(\\d+)";
            java.util.regex.Pattern p = java.util.regex.Pattern.compile(numberPattern);
            java.util.regex.Matcher m = p.matcher(json);
            if (m.find()) {
                return m.group(1);
            }

            // 문자열 값 매칭: "key": "value"
            String stringPattern = "\"" + key + "\"\\s*:\\s*\"([^\"]+)\"";
            p = java.util.regex.Pattern.compile(stringPattern);
            m = p.matcher(json);
            if (m.find()) {
                return m.group(1);
            }
        } catch (Exception e) {
            logger.warn("Failed to extract JSON value for key: " + key, e);
        }
        return null;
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
        start();
    }

    /**
     * 기본 .env 파일 생성
     * Eclipse 환경설정에서 설정한 Admin Backend URL을 사용 (최신 값)
     */
    private void createDefaultEnvFile() throws IOException {
        Path envFile = runtimeHome.resolve(".env");

        String adminApiUrl = getAdminApiUrl();  // 최신 preference 값 읽기
        String defaultEnv = String.format(
            "HOST=127.0.0.1\n" +
            "PORT=%d\n" +
            "LOG_LEVEL=INFO\n" +
            "RELOAD=false\n" +
            "LLM_PROVIDER=openai\n" +
            "OPENAI_API_KEY=\n" +
            "OPENAI_MODEL=gpt-4o\n" +
            "OPENROUTER_API_KEY=\n" +
            "OPENROUTER_MODEL=anthropic/claude-3.5-sonnet\n" +
            "OPENROUTER_BASE_URL=https://openrouter.ai/api/v1\n" +
            "OLLAMA_MODEL=llama3\n" +
            "OLLAMA_BASE_URL=http://localhost:11434\n" +
            "VLLM_MODEL=\n" +
            "VLLM_BASE_URL=http://localhost:8000/v1\n" +
            "ADMIN_API_URL=%s\n" +
            "ADMIN_USERNAME=\n" +
            "ADMIN_PASSWORD=\n" +
            "USE_PROMPT_MANAGER=false\n",
            runtimePort,
            adminApiUrl  // Eclipse 환경설정에서 가져온 Admin Backend URL 사용
        );

        Files.writeString(envFile, defaultEnv);
        logger.debug("Default .env file created with Admin API URL: " + adminApiUrl);
    }

    /**
     * ZIP 파일 압축 해제
     */
    private void extractZip(Path zipFile, Path targetDir) throws IOException {
        logger.debug("Extracting ZIP: " + zipFile + " to " + targetDir);

        try (ZipInputStream zis = new ZipInputStream(new FileInputStream(zipFile.toFile()))) {
            ZipEntry entry;
            byte[] buffer = new byte[8192];

            while ((entry = zis.getNextEntry()) != null) {
                Path entryPath = targetDir.resolve(entry.getName());

                // 디렉토리 생성
                if (entry.isDirectory()) {
                    Files.createDirectories(entryPath);
                    logger.debug("Created directory: " + entryPath);
                } else {
                    // 부모 디렉토리 생성
                    Files.createDirectories(entryPath.getParent());

                    // 파일 추출
                    try (FileOutputStream fos = new FileOutputStream(entryPath.toFile())) {
                        int bytesRead;
                        while ((bytesRead = zis.read(buffer)) != -1) {
                            fos.write(buffer, 0, bytesRead);
                        }
                    }
                    logger.debug("Extracted file: " + entryPath);
                }

                zis.closeEntry();
            }
        }

        logger.debug("ZIP extraction completed");
    }

    /**
     * tar.gz 파일 압축 해제
     */
    private void extractTarGz(Path tarGzFile, Path targetDir) throws IOException {
        logger.debug("Extracting tar.gz: " + tarGzFile + " to " + targetDir);

        try (FileInputStream fis = new FileInputStream(tarGzFile.toFile());
             GZIPInputStream gzis = new GZIPInputStream(fis);
             TarArchiveInputStream tais = new TarArchiveInputStream(gzis)) {

            TarArchiveEntry entry;
            byte[] buffer = new byte[8192];

            while ((entry = tais.getNextEntry()) != null) {
                Path entryPath = targetDir.resolve(entry.getName());

                // 디렉토리 생성
                if (entry.isDirectory()) {
                    Files.createDirectories(entryPath);
                    logger.debug("Created directory: " + entryPath);
                } else {
                    // 부모 디렉토리 생성
                    Files.createDirectories(entryPath.getParent());

                    // 파일 추출
                    try (FileOutputStream fos = new FileOutputStream(entryPath.toFile())) {
                        int bytesRead;
                        while ((bytesRead = tais.read(buffer)) != -1) {
                            fos.write(buffer, 0, bytesRead);
                        }
                    }

                    // 실행 권한 복원 (Unix/Mac)
                    if ((entry.getMode() & 0111) != 0) {
                        entryPath.toFile().setExecutable(true, false);
                    }

                    logger.debug("Extracted file: " + entryPath);
                }
            }
        }

        logger.debug("tar.gz extraction completed");
    }

    /**
     * 파일 형식 감지 (magic bytes 기반)
     * @return "zip", "gzip", "tar.gz", 또는 "unknown"
     */
    private String detectArchiveType(Path file) throws IOException {
        byte[] header = new byte[4];
        try (FileInputStream fis = new FileInputStream(file.toFile())) {
            int bytesRead = fis.read(header);
            if (bytesRead < 2) {
                return "unknown";
            }
        }

        // ZIP magic: 0x50 0x4B (PK)
        if (header[0] == 0x50 && header[1] == 0x4B) {
            return "zip";
        }

        // GZIP magic: 0x1F 0x8B
        if ((header[0] & 0xFF) == 0x1F && (header[1] & 0xFF) == 0x8B) {
            return "tar.gz";
        }

        return "unknown";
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
            // Process was terminated externally (e.g., tray icon)
            logger.debug("Runtime process terminated externally, updating status to STOPPED");
            isRunning = false;
            status = RuntimeStatus.STOPPED;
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

    public Path getRuntimeHome() {
        return runtimeHome;
    }

    public int getRuntimePort() {
        return runtimePort;
    }

    private boolean requestGracefulShutdown(String contextId) {
        try {
            URL url = new URL("http://127.0.0.1:" + runtimePort + "/_internal/shutdown");
            HttpURLConnection conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(1500);
            conn.setReadTimeout(1500);
            conn.setDoOutput(true);
            conn.connect();
            int responseCode = conn.getResponseCode();
            logLifecycle(contextId, "Graceful shutdown request responded with HTTP " + responseCode);
            return responseCode >= 200 && responseCode < 300;
        } catch (IOException e) {
            logLifecycle(contextId, "Graceful shutdown request failed: " + e.getMessage());
            return false;
        }
    }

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
        if (status == RuntimeStatus.RUNNING) {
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
}
