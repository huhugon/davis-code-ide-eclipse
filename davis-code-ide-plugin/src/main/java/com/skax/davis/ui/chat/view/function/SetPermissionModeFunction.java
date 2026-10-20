package com.skax.davis.ui.chat.view.function;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import org.eclipse.swt.SWTException;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.jface.dialogs.MessageDialog;

import com.skax.davis.ui.chat.view.ChatContentView;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Handle permission mode changes coming from JavaScript (BrowserFunction).
 *
 * <p>This is the only path through which the webview can change the permission mode, so
 * the checks are done on the Java side. The webview alone cannot be trusted as the
 * authority — arbitrary HTML originating from the model's response can invoke
 * BrowserFunction:
 * <ul>
 * <li>allowlist: only forward mode strings that the runtime accepts</li>
 * <li>administrator permission: bypass is rejected unless the runtime said it is allowed
 *     (default off)</li>
 * <li>entry confirmation: asked once per process (IDE session) via a native dialog on
 *     first enable</li>
 * </ul>
 *
 * Modes: "default", "plan", "acceptEdits", "bypassPermissions"
 */
public class SetPermissionModeFunction extends BrowserFunction {

    private static final Logger logger = createLogger();

    /**
     * Unit tests (Eclipse Platform absent) would crash static init on Platform.getLog —
     * fall back to a no-op logger there. In production (Eclipse) the real logger is always
     * created.
     */
    private static Logger createLogger() {
        try {
            return LoggerFactory.getLogger(SetPermissionModeFunction.class);
        } catch (Throwable t) {
            return new NoOpLogger();
        }
    }

    /** Mode strings the runtime accepts. */
    private static final Set<String> ALLOWED_MODES = Collections.unmodifiableSet(
        new HashSet<>(Arrays.asList("default", "plan", "acceptEdits", "bypassPermissions")));

    private static final String MODE_BYPASS = "bypassPermissions";

    /** Rejection reasons — the webview decides which way to revert from these. */
    static final String REASON_INVALID_MODE = "invalid_mode";
    static final String REASON_NOT_ALLOWED = "bypass_not_allowed";
    static final String REASON_CONFIRM_DECLINED = "bypass_confirm_declined";

    /**
     * Bypass entry acknowledgement per IDE process (session).
     * Asked once on first enable, and kept for the lifetime of the process.
     */
    private static volatile boolean sessionBypassAcknowledged = false;

    private final ChatContentView chatView;

    public SetPermissionModeFunction(Browser browser, String name, ChatContentView chatView) {
        super(browser, name);
        this.chatView = chatView;
    }

    /**
     * Verdict for a transition. When ASK_CONFIRM, the caller asks the user and
     * proceeds as ACCEPT if confirmed.
     */
    public enum Verdict { ACCEPT, ASK_CONFIRM, REJECT }

    /**
     * @return the verdict for the mode. A mode outside the allowlist, and a bypass the
     *         administrator did not allow, are REJECT; a bypass whose entry confirmation
     *         has not happened yet in this process is ASK_CONFIRM.
     */
    static Verdict verdict(String mode, boolean bypassAllowed, boolean sessionAcknowledged) {
        if (mode == null || !ALLOWED_MODES.contains(mode)) {
            return Verdict.REJECT;
        }
        if (MODE_BYPASS.equals(mode)) {
            if (!bypassAllowed) {
                return Verdict.REJECT;
            }
            if (!sessionAcknowledged) {
                return Verdict.ASK_CONFIRM;
            }
        }
        return Verdict.ACCEPT;
    }

    /** Rejection reason for a mode that {@link #verdict} decided REJECT. */
    static String rejectReason(String mode, boolean bypassAllowed) {
        if (mode == null || !ALLOWED_MODES.contains(mode)) {
            return REASON_INVALID_MODE;
        }
        return REASON_NOT_ALLOWED;
    }

    @Override
    public Object function(Object[] arguments) {
        if (arguments.length < 1) return null;

        String mode = String.valueOf(arguments[0]);
        boolean bypassAllowed = chatView.isBypassAllowed();

        Verdict verdict = verdict(mode, bypassAllowed, sessionBypassAcknowledged);
        if (verdict == Verdict.ASK_CONFIRM) {
            if (!askBypassConfirmation()) {
                logger.info("bypass permission mode rejected: entry confirmation not given");
                chatView.handlePermissionModeRejected(REASON_CONFIRM_DECLINED, "bypass 사용을 확인하지 않았습니다.");
                return "rejected";
            }
            sessionBypassAcknowledged = true;
        }
        if (verdict == Verdict.REJECT) {
            String reason = rejectReason(mode, bypassAllowed);
            logger.warn("Permission mode change not forwarded: {} (reason={})", mode, reason);
            chatView.handlePermissionModeRejected(reason,
                REASON_NOT_ALLOWED.equals(reason)
                    ? "관리자가 허용하지 않은 bypass 모드입니다."
                    : "요청한 권한 모드는 사용할 수 없습니다.");
            return "rejected";
        }

        logger.info("Permission mode change requested: {}", mode);
        chatView.sendPermissionModeToRuntime(mode);
        return "accepted";
    }

    /**
     * Ask for the bypass entry confirmation on the UI thread and return whether it was
     * confirmed. A native dialog (not the webview) is used — web content cannot click it.
     */
    private boolean askBypassConfirmation() {
        final boolean[] confirmed = new boolean[1];
        try {
            if (Display.getCurrent() != null) {
                confirmed[0] = showBypassConfirmationDialog();
            } else {
                Display.getDefault().syncExec(() -> confirmed[0] = showBypassConfirmationDialog());
            }
        } catch (SWTException e) {
            logger.warn("Could not open the bypass entry confirmation dialog", e);
        }
        return confirmed[0];
    }

    private boolean showBypassConfirmationDialog() {
        Browser browser = getBrowser();
        Shell parent = (browser != null && !browser.isDisposed()) ? browser.getShell() : null;
        if (parent == null || parent.isDisposed()) {
            parent = Display.getDefault().getActiveShell();
        }
        return MessageDialog.openQuestion(parent, "bypass 모드 켜기",
            "승인 창 없이 도구가 실행됩니다. 실행한 결과에 대한 책임은 사용자에게 있습니다.\n"
                + "관리자가 정한 경계(작업 폴더 밖 쓰기, 보호 브랜치, 되돌릴 수 없는 git, 권한 상승, "
                + "자기가 띄우지 않은 프로세스 종료)와 안전망은 이 모드에서도 그대로 적용됩니다.\n"
                + "보호 브랜치 가드는 실수 방지용입니다. 실제 보호는 서버의 브랜치 보호와 관리자 거부 규칙이 맡습니다.");
    }

    /** Logger used in environments without Eclipse Platform (unit tests). */
    private static final class NoOpLogger implements Logger {
        @Override public void debug(String message) {}
        @Override public void debug(String format, Object arg) {}
        @Override public void debug(String format, Object arg1, Object arg2) {}
        @Override public void debug(String format, Object... arguments) {}
        @Override public void debug(String message, Throwable t) {}
        @Override public void info(String message) {}
        @Override public void info(String format, Object arg) {}
        @Override public void info(String format, Object arg1, Object arg2) {}
        @Override public void info(String format, Object... arguments) {}
        @Override public void info(String message, Throwable t) {}
        @Override public void warn(String message) {}
        @Override public void warn(String format, Object arg) {}
        @Override public void warn(String format, Object arg1, Object arg2) {}
        @Override public void warn(String format, Object... arguments) {}
        @Override public void warn(String message, Throwable t) {}
        @Override public void error(String message) {}
        @Override public void error(String format, Object arg) {}
        @Override public void error(String format, Object arg1, Object arg2) {}
        @Override public void error(String format, Object... arguments) {}
        @Override public void error(String message, Throwable t) {}
        @Override public boolean isDebugEnabled() { return false; }
        @Override public boolean isInfoEnabled() { return false; }
        @Override public boolean isWarnEnabled() { return false; }
        @Override public boolean isErrorEnabled() { return false; }
    }
}
