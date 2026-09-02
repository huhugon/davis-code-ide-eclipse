package com.skax.davis.commands;

import java.io.File;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.FrameworkUtil;
import org.osgi.framework.ServiceReference;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 코드 블록 "Run in Terminal" 실행기.
 *
 * <p>Eclipse 터미널은 <b>두 네임스페이스</b>로 존재한다. TM Terminal 이 Eclipse Platform 으로
 * 이관되면서 심볼릭명에서 {@code tm.} 이 빠졌고, 2025-12 릴리스부터 구 ID 는 배포본에서 사라졌다.
 *
 * <pre>
 *   ~ 2025-09   org.eclipse.tm.terminal.view.ui   (구 — 내부 TerminalService 경유)
 *   2025-09     둘 다 존재하는 전환 릴리스
 *   2025-12 ~   org.eclipse.terminal.view.ui      (신 — 공개 OSGi 서비스 경유)
 * </pre>
 *
 * <p>구 ID 만 찾으면 신규 Eclipse 에서 터미널이 멀쩡히 설치돼 있는데도 {@code null} 이 나와
 * 네이티브 폴백으로 조용히 강등된다. 그래서 <b>구 → 신 순으로 해석</b>한다.
 *
 * <p>어느 쪽도 컴파일 의존이 아니다 — 전부 리플렉션이므로 {@code MANIFEST.MF} 의
 * {@code Require-Bundle} / {@code Import-Package} 에 추가되는 것이 없고, 빌드 타깃(2023-12)에
 * 신 번들이 없어도 무관하다. feature.xml 에 터미널을 넣으면 Tycho 가 빌드 시점 버전으로 고정해
 * 다른 Eclipse 에서 설치 자체가 막힌다(DC-450 / DC-884 전례) — 그래서 런타임 해석만 한다.
 */
public class EclipseCommandExecutor {
    private static final Logger logger = LoggerFactory.getLogger(EclipseCommandExecutor.class);

    private static final String TERMINAL_TITLE = "AXGentic Code";
    private static final String ENCODING = "UTF-8";

    // ── 구 네임스페이스 (TM Terminal, ~ 2025-09) ──────────────────────────────
    private static final String LEGACY_VIEW_ID = "org.eclipse.tm.terminal.view.ui.TerminalsView";
    private static final String LEGACY_UI_BUNDLE = "org.eclipse.tm.terminal.view.ui";
    private static final String LEGACY_TERMINAL_SERVICE = "org.eclipse.tm.terminal.view.ui.services.TerminalService";
    private static final String LEGACY_CONSOLE_MANAGER = "org.eclipse.tm.terminal.view.ui.manager.ConsoleManager";
    private static final String LEGACY_DELEGATE = "org.eclipse.tm.terminal.connector.local.launcher.local";
    private static final String[] LEGACY_BUNDLES = {
        "org.eclipse.tm.terminal.control",
        "org.eclipse.tm.terminal.connector.process",
        "org.eclipse.tm.terminal.connector.local",
        "org.eclipse.tm.terminal.view.core",
        LEGACY_UI_BUNDLE
    };

    // ── 신 네임스페이스 (Platform Terminal, 2025-09 ~) ────────────────────────
    private static final String PLATFORM_UI_BUNDLE = "org.eclipse.terminal.view.ui";
    private static final String PLATFORM_VIEW_ID_CLASS = "org.eclipse.terminal.view.ui.TerminalViewId";
    private static final String PLATFORM_LAUNCHER_MANAGER = "org.eclipse.terminal.view.ui.launcher.ILauncherDelegateManager";
    private static final String PLATFORM_CONSOLE_MANAGER = "org.eclipse.terminal.view.ui.launcher.ITerminalConsoleViewManager";
    private static final String PLATFORM_DELEGATE = "org.eclipse.terminal.connector.local.launcher.local";
    private static final String[] PLATFORM_BUNDLES = {
        "org.eclipse.terminal.control",
        "org.eclipse.terminal.connector.process",
        "org.eclipse.terminal.connector.local",
        "org.eclipse.terminal.view.core",
        PLATFORM_UI_BUNDLE
    };

    // 프로퍼티 키는 두 네임스페이스가 동일하다 (ITerminalsConnectorConstants 실측 확인).
    private static final String PROP_DELEGATE_ID = "delegateId";
    private static final String PROP_TITLE = "title";
    private static final String PROP_ENCODING = "encoding";
    private static final String PROP_WORKING_DIR = "process.working_dir";
    private static final String PROP_FORCE_NEW = "terminal.forceNew";

    // VSCode-like terminal reuse: cache the tab widget instead of creating a new connector every time.
    // ConsoleManager.findConsole identifies terminals by connector object identity,
    // so a new connector always opens a new tab. Caching the tab widget bypasses this.
    private volatile Object cachedTabItem = null;

    public void runInTerminal(String command, ActiveProjectInfo projectInfo) {
        if (command == null || command.trim().isEmpty()) {
            throw new IllegalArgumentException("Command is empty");
        }
        if (projectInfo == null || projectInfo.getPath() == null || projectInfo.getPath().trim().isEmpty()) {
            throw new IllegalArgumentException("Project path is empty");
        }
        String workDir = projectInfo.getPath();
        Display.getDefault().asyncExec(() -> {
            if (!tryOpenEclipseTerminal(command, workDir)) {
                openNativeTerminalFallback(command, workDir);
            }
        });
    }

    /**
     * Eclipse 통합 터미널에 명령을 붙여넣는다 — <b>Enter 없음</b>
     * (VSCode {@code terminal.sendText(cmd, false)} 와 동일).
     *
     * <p>Enter 를 붙이지 않는 것은 UX 취향이 아니라 정책의 전제다. Runtime 이 {@code ide_terminal}
     * 채널의 워크스페이스 경계를 완화하는 근거가 "엔터 없이 붙여넣기만 되므로 직접 실행이 아니다"
     * 이기 때문이다. 실행 여부는 사용자가 결정한다.
     *
     * <p>재사용 경로(캐시 유효): connector/openConsole 을 건너뛰고 바로 붙여넣는다.
     * 최초 경로: 커넥터 생성 → openConsole → 탭 캐시 → timerExec(300ms) → 붙여넣기.
     */
    private boolean tryOpenEclipseTerminal(String command, String workDir) {
        // Reuse cached terminal tab directly (no new connector needed)
        Object cached = cachedTabItem;
        if (cached != null) {
            if (pasteToTabItem(cached, command)) {
                logger.info("[EclipseCommandExecutor] Reused terminal, pasted (no Enter): {}", command);
                return true;
            }
            // Tab was closed or lost — fall through to create a new one
            logger.debug("[EclipseCommandExecutor] Cached tab invalid, creating new terminal");
            if (cachedTabItem == cached) {
                cachedTabItem = null;
            }
        }

        Bundle legacy = Platform.getBundle(LEGACY_UI_BUNDLE);
        if (legacy != null) {
            logger.debug("[EclipseCommandExecutor] Using legacy TM Terminal namespace");
            return openLegacyTerminal(legacy, command, workDir);
        }

        Bundle platform = Platform.getBundle(PLATFORM_UI_BUNDLE);
        if (platform != null) {
            logger.debug("[EclipseCommandExecutor] Using platform Terminal namespace");
            return openPlatformTerminal(platform, command, workDir);
        }

        logger.warn("[EclipseCommandExecutor] No terminal bundle found (tried '{}', '{}')",
            LEGACY_UI_BUNDLE, PLATFORM_UI_BUNDLE);
        return false;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 구 네임스페이스 (~ 2025-09)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * TM Terminal 경로. 운영에서 검증된 흐름이므로 형태를 바꾸지 않는다.
     * {@code TerminalService.createTerminalConnector} 는 protected 라 리플렉션이 필요하다.
     */
    private boolean openLegacyTerminal(Bundle tmBundle, String command, String workDir) {
        try {
            ensureBundlesActive(LEGACY_BUNDLES);

            Map<String, Object> props = buildConnectorProps(LEGACY_DELEGATE, workDir);

            Class<?> serviceClass = tmBundle.loadClass(LEGACY_TERMINAL_SERVICE);
            Object service = serviceClass.getDeclaredConstructor().newInstance();

            Method createConnector = findDeclaredMethodByName(service.getClass(), "createTerminalConnector");
            if (createConnector == null) {
                logger.warn("[EclipseCommandExecutor] createTerminalConnector not found");
                return false;
            }
            createConnector.setAccessible(true);
            Object connector = createConnector.invoke(service, props);
            if (connector == null) {
                logger.warn("[EclipseCommandExecutor] createTerminalConnector returned null");
                return false;
            }

            Class<?> cmClass = tmBundle.loadClass(LEGACY_CONSOLE_MANAGER);
            Object cm = cmClass.getMethod("getInstance").invoke(null);

            Map<String, Boolean> openFlags = forceNewFlags();

            Object tabItem = null;
            for (Method m : cmClass.getMethods()) {
                if (!"openConsole".equals(m.getName())) continue;
                int pc = m.getParameterCount();
                try {
                    if (pc == 7) {
                        tabItem = m.invoke(cm, LEGACY_VIEW_ID, null, TERMINAL_TITLE, ENCODING, connector, null, openFlags);
                    } else if (pc == 6) {
                        tabItem = m.invoke(cm, LEGACY_VIEW_ID, null, TERMINAL_TITLE, connector, null, openFlags);
                    }
                    if (tabItem != null) break;
                } catch (Exception ignored) { /* try the next overload */ }
            }
            if (tabItem == null) {
                logger.warn("[EclipseCommandExecutor] ConsoleManager.openConsole returned null");
                return false;
            }

            schedulePasteAndCache(tabItem, command);
            logger.info("[EclipseCommandExecutor] Legacy terminal opened: workDir={}", workDir);
            return true;
        } catch (Exception e) {
            logger.warn("[EclipseCommandExecutor] Legacy terminal open failed: {} ({})",
                e.getMessage(), e.getClass().getSimpleName());
            return false;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 신 네임스페이스 (2025-09 ~)
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Platform Terminal 경로. 구 버전과 달리 {@code ILauncherDelegate.createTerminalConnector} 와
     * {@code ITerminalConsoleViewManager.openConsole} 이 <b>공개 API</b> 이고, 매니저는
     * static {@code getInstance()} 가 아니라 OSGi DS 서비스로 등록된다.
     */
    private boolean openPlatformTerminal(Bundle uiBundle, String command, String workDir) {
        try {
            ensureBundlesActive(PLATFORM_BUNDLES);

            Class<?> launcherManagerIface = uiBundle.loadClass(PLATFORM_LAUNCHER_MANAGER);
            Object launcherManager = getTerminalService(uiBundle, launcherManagerIface);
            if (launcherManager == null) {
                logger.warn("[EclipseCommandExecutor] ILauncherDelegateManager service unavailable");
                return false;
            }

            Object found = launcherManagerIface
                .getMethod("findLauncherDelegate", String.class, boolean.class)
                .invoke(launcherManager, PLATFORM_DELEGATE, Boolean.FALSE);
            Object delegate = (found instanceof Optional) ? ((Optional<?>) found).orElse(null) : found;
            if (delegate == null) {
                logger.warn("[EclipseCommandExecutor] Launcher delegate not found: {}", PLATFORM_DELEGATE);
                return false;
            }

            Map<String, Object> props = buildConnectorProps(PLATFORM_DELEGATE, workDir);
            Object connector = delegate.getClass()
                .getMethod("createTerminalConnector", Map.class)
                .invoke(delegate, props);
            if (connector == null) {
                logger.warn("[EclipseCommandExecutor] createTerminalConnector returned null");
                return false;
            }

            Class<?> consoleManagerIface = uiBundle.loadClass(PLATFORM_CONSOLE_MANAGER);
            Object consoleManager = getTerminalService(uiBundle, consoleManagerIface);
            if (consoleManager == null) {
                logger.warn("[EclipseCommandExecutor] ITerminalConsoleViewManager service unavailable");
                return false;
            }

            // TerminalViewId 는 record 지만 무인자 생성자가 있어(primary = TerminalsView 뷰 ID)
            // 리플렉션으로 만들 수 있다. 플러그인은 JavaSE-11 타깃이므로 컴파일 의존은 두지 않는다.
            Object viewId = uiBundle.loadClass(PLATFORM_VIEW_ID_CLASS).getConstructor().newInstance();

            Method open = null;
            for (Method m : consoleManagerIface.getMethods()) {
                if ("openConsole".equals(m.getName()) && m.getParameterCount() == 6) {
                    open = m;
                    break;
                }
            }
            if (open == null) {
                logger.warn("[EclipseCommandExecutor] openConsole(6-arg) not found on {}", PLATFORM_CONSOLE_MANAGER);
                return false;
            }

            Object tabItem = open.invoke(consoleManager, viewId, TERMINAL_TITLE, ENCODING,
                connector, null, forceNewFlags());
            if (tabItem == null) {
                logger.warn("[EclipseCommandExecutor] openConsole returned null");
                return false;
            }

            schedulePasteAndCache(tabItem, command);
            logger.info("[EclipseCommandExecutor] Platform terminal opened: workDir={}", workDir);
            return true;
        } catch (Exception e) {
            logger.warn("[EclipseCommandExecutor] Platform terminal open failed: {} ({})",
                e.getMessage(), e.getClass().getSimpleName());
            return false;
        }
    }

    /**
     * 신 네임스페이스 매니저 획득 — OSGi 서비스 레지스트리 우선.
     *
     * <p>DS 가 아직 뜨지 않은 드문 경우를 대비해 내부 구현 클래스 직접 생성으로 폴백한다.
     * 두 컴포넌트({@code ConsoleManager}, {@code LauncherDelegateManager}) 모두 주입 참조가 없는
     * 순수 서비스라 직접 생성이 안전하다(OSGI-INF 컴포넌트 정의 실측 확인).
     */
    private Object getTerminalService(Bundle uiBundle, Class<?> serviceIface) {
        try {
            BundleContext ctx = ownBundleContext();
            if (ctx != null) {
                // ungetService 하지 않는다 — 싱글턴 DS 서비스이고, 조기 반납 시 컴포넌트가
                // 비활성화돼 다음 호출에서 재활성화 비용이 발생한다.
                ServiceReference<?> ref = ctx.getServiceReference(serviceIface.getName());
                if (ref != null) {
                    Object service = ctx.getService(ref);
                    if (service != null) {
                        return service;
                    }
                }
            }
        } catch (Exception e) {
            logger.debug("[EclipseCommandExecutor] Service lookup failed for {}: {}",
                serviceIface.getName(), e.getMessage());
        }

        String implName = internalImplementationOf(serviceIface);
        if (implName == null) {
            return null;
        }
        try {
            return uiBundle.loadClass(implName).getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            logger.debug("[EclipseCommandExecutor] Direct instantiation failed for {}: {}", implName, e.getMessage());
            return null;
        }
    }

    /** 서비스 인터페이스 → DS 구현 클래스명 (OSGI-INF 컴포넌트 정의 실측 기준). */
    private static String internalImplementationOf(Class<?> serviceIface) {
        String simple = serviceIface.getSimpleName();
        if ("ITerminalConsoleViewManager".equals(simple)) {
            return "org.eclipse.terminal.view.ui.internal.ConsoleManager";
        }
        if ("ILauncherDelegateManager".equals(simple)) {
            return "org.eclipse.terminal.view.ui.internal.LauncherDelegateManager";
        }
        return null;
    }

    private static BundleContext ownBundleContext() {
        Bundle self = FrameworkUtil.getBundle(EclipseCommandExecutor.class);
        return self != null ? self.getBundleContext() : null;
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 공통
    // ─────────────────────────────────────────────────────────────────────────

    private static Map<String, Object> buildConnectorProps(String delegateId, String workDir) {
        Map<String, Object> props = new HashMap<>();
        props.put(PROP_DELEGATE_ID, delegateId);
        props.put(PROP_TITLE, TERMINAL_TITLE);
        props.put(PROP_ENCODING, ENCODING);
        props.put(PROP_WORKING_DIR, workDir);
        return props;
    }

    private static Map<String, Boolean> forceNewFlags() {
        Map<String, Boolean> flags = new HashMap<>();
        flags.put(PROP_FORCE_NEW, Boolean.TRUE);
        return flags;
    }

    private static void ensureBundlesActive(String[] bundleIds) {
        for (String bid : bundleIds) {
            Bundle b = Platform.getBundle(bid);
            if (b != null && b.getState() != Bundle.ACTIVE) {
                logger.info("[EclipseCommandExecutor] Starting bundle: {} (state={})", bid, b.getState());
                try {
                    b.start();
                } catch (Exception ex) {
                    logger.warn("[EclipseCommandExecutor] Bundle start failed: {} - {}", bid, ex.getMessage());
                }
            }
        }
    }

    /** 터미널 초기화를 기다렸다가 붙여넣고, 성공한 탭만 재사용 대상으로 캐시한다. */
    private void schedulePasteAndCache(Object tabItem, String command) {
        Display.getDefault().timerExec(300, () -> {
            if (pasteToTabItem(tabItem, command)) {
                cachedTabItem = tabItem;
                logger.info("[EclipseCommandExecutor] Terminal created and cached");
            } else {
                logger.warn("[EclipseCommandExecutor] First paste failed — terminal not cached");
            }
        });
    }

    /**
     * 탭 위젯의 터미널 컨트롤에 명령을 붙여넣는다. UI 스레드에서 호출해야 한다.
     * 위젯 타입은 구 버전 {@code CTabItem} / 신 버전 {@code Widget} 으로 다르지만
     * {@code isDisposed()} / {@code getData()} 는 양쪽 다 있어 리플렉션으로 공통 처리된다.
     */
    private boolean pasteToTabItem(Object tabItem, String command) {
        try {
            Boolean disposed = (Boolean) tabItem.getClass().getMethod("isDisposed").invoke(tabItem);
            if (Boolean.TRUE.equals(disposed)) return false;

            Object control = tabItem.getClass().getMethod("getData").invoke(tabItem);
            if (control == null) return false;

            Method paste = findMethod(control, "pasteString", 1);
            if (paste == null) {
                logger.warn("[EclipseCommandExecutor] pasteString not found on {}", control.getClass().getName());
                return false;
            }
            paste.invoke(control, command);
            return true;
        } catch (Exception e) {
            logger.debug("[EclipseCommandExecutor] pasteToTabItem failed: {}", e.getMessage());
            return false;
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // 네이티브 터미널 폴백
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Eclipse 터미널을 못 쓸 때의 폴백.
     *
     * <p><b>세 플랫폼 모두 "클립보드 적재 + 빈 터미널 + 안내" 로 통일한다.</b> 폴백이라고 해서
     * 실행 계약이 달라지면 안 된다 — Runtime 이 {@code ide_terminal} 채널의 워크스페이스 경계를
     * 완화하는 근거가 "엔터 없이 붙여넣기만 되므로 직접 실행이 아니다" 이기 때문이다. 예전에는
     * Linux 만 {@code bash -c "<command>"} 로 <b>즉시 실행</b>했고 macOS 는 명령을 통째로 버렸다.
     * 전자는 정책 전제 위반, 후자는 무언의 기능 실패였다.
     */
    private void openNativeTerminalFallback(String command, String workDir) {
        try {
            File dir = new File(workDir);
            setSwtClipboard(command);
            Thread launcher = new Thread(
                () -> launchNativeTerminal(dir),
                "AXGentic-Code-Terminal-Launcher"
            );
            launcher.setDaemon(true);
            launcher.start();
            showClipboardNotice();
        } catch (Exception e) {
            logger.error("[EclipseCommandExecutor] Native terminal fallback failed: {}", e.getMessage(), e);
            showError("터미널을 열지 못했습니다.\n" + e.getMessage());
        }
    }

    /** 작업 디렉터리에서 OS 기본 터미널을 연다. 명령은 전달하지 않는다(클립보드로만 전달). */
    private void launchNativeTerminal(File dir) {
        try {
            if (isWindows()) {
                new ProcessBuilder(NativeTerminalCommands.windows()).directory(dir).start();
            } else if (isMac()) {
                new ProcessBuilder(NativeTerminalCommands.mac(dir.getAbsolutePath())).start();
            } else {
                openLinuxTerminal(dir);
            }
        } catch (Exception e) {
            logger.error("[EclipseCommandExecutor] Native terminal fallback failed: {}", e.getMessage(), e);
            Display.getDefault().asyncExec(() -> showError("터미널을 열지 못했습니다.\n" + e.getMessage()));
        }
    }

    private void openLinuxTerminal(File dir) throws Exception {
        for (String[] cmd : NativeTerminalCommands.linuxCandidates(dir.getAbsolutePath())) {
            try {
                new ProcessBuilder(cmd).directory(dir).start();
                return;
            } catch (Exception e) {
                logger.debug("Terminal not available: {}", cmd[0]);
            }
        }
        throw new RuntimeException("터미널 에뮬레이터를 찾을 수 없습니다.");
    }

    /** Walks class hierarchy to find a declared method by name (includes protected). */
    private static Method findDeclaredMethodByName(Class<?> clazz, String name) {
        for (Class<?> c = clazz; c != null; c = c.getSuperclass()) {
            for (Method m : c.getDeclaredMethods()) {
                if (m.getName().equals(name)) return m;
            }
        }
        return null;
    }

    /** Sets SWT clipboard text. Does not touch AWT clipboard, so EGit URL watcher is not triggered. */
    private static void setSwtClipboard(String text) {
        try {
            org.eclipse.swt.dnd.Clipboard cb = new org.eclipse.swt.dnd.Clipboard(Display.getDefault());
            cb.setContents(
                new Object[]{text},
                new org.eclipse.swt.dnd.Transfer[]{org.eclipse.swt.dnd.TextTransfer.getInstance()}
            );
            cb.dispose();
        } catch (Exception e) {
            logger.warn("[EclipseCommandExecutor] SWT clipboard failed: {}", e.getMessage());
        }
    }

    private static Method findMethod(Object target, String name, int paramCount) {
        for (Method m : target.getClass().getMethods()) {
            if (m.getName().equals(name) && m.getParameterCount() == paramCount) return m;
        }
        for (Class<?> iface : target.getClass().getInterfaces()) {
            for (Method m : iface.getMethods()) {
                if (m.getName().equals(name) && m.getParameterCount() == paramCount) return m;
            }
        }
        return null;
    }

    /**
     * 폴백은 명령을 실행하지 않으므로, 알리지 않으면 사용자는 왜 아무 일도 안 일어났는지 모른다.
     * Linux 에서는 예전에 자동 실행되던 것이 안 되므로 특히 필요하다.
     */
    private static void showClipboardNotice() {
        try {
            org.eclipse.swt.widgets.Shell shell =
                PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
            MessageDialog.openInformation(shell, "AXGentic Code",
                "Eclipse 통합 터미널을 사용할 수 없어 OS 터미널을 열었습니다.\n\n"
                + "명령을 클립보드에 복사했습니다. 터미널에 붙여넣은 뒤 Enter 로 실행하세요.");
        } catch (Exception ignored) { /* workbench not available */ }
    }

    private static void showError(String message) {
        try {
            org.eclipse.swt.widgets.Shell shell =
                PlatformUI.getWorkbench().getActiveWorkbenchWindow().getShell();
            MessageDialog.openError(shell, "터미널 오류", message);
        } catch (Exception ignored) { /* workbench not available */ }
    }

    private static boolean isWindows() {
        return System.getProperty("os.name", "").toLowerCase().contains("win");
    }

    private static boolean isMac() {
        return System.getProperty("os.name", "").toLowerCase().contains("mac");
    }
}
