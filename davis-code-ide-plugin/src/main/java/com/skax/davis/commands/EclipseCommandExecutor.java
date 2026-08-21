package com.skax.davis.commands;

import java.io.File;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import org.eclipse.core.runtime.Platform;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.PlatformUI;
import org.osgi.framework.Bundle;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

public class EclipseCommandExecutor {
    private static final Logger logger = LoggerFactory.getLogger(EclipseCommandExecutor.class);

    private static final String TERMINAL_VIEW_ID  = "org.eclipse.tm.terminal.view.ui.TerminalsView";
    private static final String TM_UI_BUNDLE      = "org.eclipse.tm.terminal.view.ui";
    private static final String TERMINAL_SERVICE  = "org.eclipse.tm.terminal.view.ui.services.TerminalService";

    // TM Terminal property keys (TerminalService.createTerminalConnector bytecode confirmed)
    // createTerminalConnector reads props.get("delegateId") to look up LauncherDelegate
    private static final String TM_DELEGATE_KEY   = "delegateId";
    private static final String TM_TITLE_KEY      = "title";
    private static final String TM_ENCODING_KEY   = "encoding";
    private static final String TM_WORKING_DIR    = "process.working_dir";
    // Launcher delegate ID from plugin.xml launcherDelegates extension
    private static final String LOCAL_DELEGATE    = "org.eclipse.tm.terminal.connector.local.launcher.local";

    // VSCode-like terminal reuse: cache CTabItem instead of creating a new connector every time.
    // ConsoleManager.findConsole identifies terminals by connector object identity,
    // so a new connector always opens a new tab. Caching CTabItem bypasses this.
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
            if (!tryOpenTmTerminal(command, workDir)) {
                openNativeTerminalFallback(command, workDir);
            }
        });
    }

    /**
     * Pastes command into Eclipse TM Terminal without Enter (VSCode terminal.sendText(cmd, false)).
     *
     * Reuse path (cachedTabItem valid): skip connector/openConsole, call pasteString directly.
     * First-run path: createTerminalConnector -> openConsole -> cache CTabItem -> timerExec(300ms) -> pasteString.
     */
    private boolean tryOpenTmTerminal(String command, String workDir) {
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

        try {
            // Ensure all required TM Terminal bundles are ACTIVE
            String[] requiredBundles = {
                "org.eclipse.tm.terminal.control",
                "org.eclipse.tm.terminal.connector.process",
                "org.eclipse.tm.terminal.connector.local",
                "org.eclipse.tm.terminal.view.core",
                TM_UI_BUNDLE
            };
            for (String bid : requiredBundles) {
                Bundle b = Platform.getBundle(bid);
                if (b != null && b.getState() != Bundle.ACTIVE) {
                    logger.info("[EclipseCommandExecutor] Starting bundle: {} (state={})", bid, b.getState());
                    try { b.start(); } catch (Exception ex) {
                        logger.warn("[EclipseCommandExecutor] Bundle start failed: {} - {}", bid, ex.getMessage());
                    }
                }
            }
            Bundle tmBundle = Platform.getBundle(TM_UI_BUNDLE);
            if (tmBundle == null) {
                logger.warn("[EclipseCommandExecutor] TM Terminal bundle '{}' not found", TM_UI_BUNDLE);
                return false;
            }

            // 1) TerminalService.createTerminalConnector(props) — protected, needs reflection
            Map<String, Object> props = new HashMap<>();
            props.put(TM_DELEGATE_KEY, LOCAL_DELEGATE);
            props.put(TM_TITLE_KEY, "AXGentic Code");
            props.put(TM_ENCODING_KEY, "UTF-8");
            props.put(TM_WORKING_DIR, workDir);

            Class<?> serviceClass = tmBundle.loadClass(TERMINAL_SERVICE);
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

            // 2) ConsoleManager.openConsole(...) -> CTabItem
            Class<?> cmClass = tmBundle.loadClass("org.eclipse.tm.terminal.view.ui.manager.ConsoleManager");
            Object cm = cmClass.getMethod("getInstance").invoke(null);

            // forceNew=true for first creation; subsequent runs use the cached tab
            Map<String, Boolean> openFlags = new HashMap<>();
            openFlags.put("terminal.forceNew", Boolean.TRUE);

            Object tabItem = null;
            for (Method m : cmClass.getMethods()) {
                if (!"openConsole".equals(m.getName())) continue;
                int pc = m.getParameterCount();
                try {
                    if (pc == 7) {
                        tabItem = m.invoke(cm, TERMINAL_VIEW_ID, null, "AXGentic Code", "UTF-8", connector, null, openFlags);
                    } else if (pc == 6) {
                        tabItem = m.invoke(cm, TERMINAL_VIEW_ID, null, "AXGentic Code", connector, null, openFlags);
                    }
                    if (tabItem != null) break;
                } catch (Exception ignored) {}
            }
            if (tabItem == null) {
                logger.warn("[EclipseCommandExecutor] ConsoleManager.openConsole returned null");
                return false;
            }

            // 3) Wait for terminal to initialize, then paste and cache for future reuse
            final Object finalTabItem = tabItem;
            Display.getDefault().timerExec(300, () -> {
                if (pasteToTabItem(finalTabItem, command)) {
                    cachedTabItem = finalTabItem;
                    logger.info("[EclipseCommandExecutor] Terminal created and cached");
                } else {
                    logger.warn("[EclipseCommandExecutor] First paste failed — terminal not cached");
                }
            });

            logger.info("[EclipseCommandExecutor] ConsoleManager.openConsole called: workDir={}", workDir);
            return true;
        } catch (Exception e) {
            logger.warn("[EclipseCommandExecutor] TM Terminal open failed: {} ({})", e.getMessage(), e.getClass().getSimpleName());
            return false;
        }
    }

    /** Pastes command to the terminal control in the given CTabItem. Must be called on the UI thread. */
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

    /**
     * Fallback when TM Terminal is not installed or initialization fails.
     * Puts the command in the SWT clipboard and opens cmd.exe so the user can paste with Ctrl+V.
     * (SWT clipboard avoids AWT clipboard, so no EGit URL error is triggered.)
     */
    private void openNativeTerminalFallback(String command, String workDir) {
        try {
            File dir = new File(workDir);
            if (isWindows()) {
                setSwtClipboard(command);
            }
            Thread launcher = new Thread(
                () -> launchNativeTerminal(command, dir),
                "AXGentic-Code-Terminal-Launcher"
            );
            launcher.setDaemon(true);
            launcher.start();
        } catch (Exception e) {
            logger.error("[EclipseCommandExecutor] Native terminal fallback failed: {}", e.getMessage(), e);
            showError("터미널을 열지 못했습니다.\n" + e.getMessage());
        }
    }

    private void launchNativeTerminal(String command, File dir) {
        try {
            if (isWindows()) {
                new ProcessBuilder("cmd.exe", "/c", "start", "AXGentic Code Terminal",
                                   "cmd.exe")
                    .directory(dir)
                    .start();
            } else if (isMac()) {
                new ProcessBuilder("open", "-a", "Terminal", dir.getAbsolutePath()).start();
            } else {
                openLinuxTerminal(command, dir);
            }
        } catch (Exception e) {
            logger.error("[EclipseCommandExecutor] Native terminal fallback failed: {}", e.getMessage(), e);
            Display.getDefault().asyncExec(() -> showError("터미널을 열지 못했습니다.\n" + e.getMessage()));
        }
    }

    private void openLinuxTerminal(String command, File dir) throws Exception {
        // ProcessBuilder does not go through a shell, so "-e"/"-x" must receive the command and its
        // arguments as separate argv elements (not one pre-quoted string) or the terminal's execvp
        // looks for a literal program named "bash -c '...'" and fails silently.
        String[][] candidates = {
            {"gnome-terminal", "--working-directory=" + dir.getAbsolutePath(), "--", "bash", "-c", command + "; exec bash"},
            {"konsole", "--workdir", dir.getAbsolutePath(), "-e", "bash", "-c", command + "; exec bash"},
            {"xfce4-terminal", "--working-directory=" + dir.getAbsolutePath(), "-e", "bash", "-c", command + "; exec bash"},
            {"xterm", "-e", "bash", "-c", command + "; exec bash"},
        };
        for (String[] cmd : candidates) {
            try { new ProcessBuilder(cmd).directory(dir).start(); return; }
            catch (Exception e) { logger.debug("Terminal not available: {}", cmd[0]); }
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

    private static String getShell() {
        String shell = System.getenv("SHELL");
        return (shell != null && !shell.isEmpty()) ? shell : "/bin/bash";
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
