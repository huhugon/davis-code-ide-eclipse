package com.skax.davis.ui.chat.interrupt;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;

import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-631: Manages interrupt request lifecycle for tool_approval_request.
 *
 * HIL (user_question) lifecycle flows through the normal ChatResponse listener
 * pipeline — this class only handles tool_approval_request routing.
 *
 * Tracks pending request_ids to prevent duplicate handling.
 * Safety-net 31-second timeout fires auto-deny if the dialog is unreachable.
 * The dialog itself carries the canonical 30-second countdown (ADR-010 §5).
 */
public class InterruptManager {

    private static final Logger logger = LoggerFactory.getLogger(InterruptManager.class);

    /** Safety-net fires 1 second after the dialog's own 30-second countdown. */
    private static final long SAFETY_TIMEOUT_SECONDS = 31;

    private final ScheduledExecutorService timeoutScheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "InterruptManager-timeout");
                t.setDaemon(true);
                return t;
            });

    private final Map<String, ScheduledFuture<?>> pendingTimeouts = new ConcurrentHashMap<>();

    /** DC-631 ADR-011 §5 MVP: 이 세션 동안 자동 승인할 도구명 집합 (in-memory) */
    private final java.util.Set<String> sessionAutoApproveTools =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

    private final ChatWebSocketManager wsManager;

    public InterruptManager(ChatWebSocketManager wsManager) {
        this.wsManager = wsManager;
    }

    /**
     * Webview davis-progress의 HIL lifecycle hook (DC-726 후속).
     * tool_approval_request로 ToolApprovalDialog가 모달로 떠 있는 동안 webview의
     * davis-progress가 사라지지 않도록 enter, dialog 종료 후 leave를 호출한다.
     * ChatContentView가 init에서 등록한다.
     */
    private static volatile Runnable hilEnterHook;
    private static volatile Runnable hilLeaveHook;

    public static void setHilLifecycleHooks(Runnable onEnter, Runnable onLeave) {
        hilEnterHook = onEnter;
        hilLeaveHook = onLeave;
    }

    private static void notifyHilEnter() {
        Runnable r = hilEnterHook;
        if (r != null) {
            try { r.run(); } catch (Throwable t) {
                logger.warn("HIL enter hook failed", t);
            }
        }
    }

    private static void notifyHilLeave() {
        Runnable r = hilLeaveHook;
        if (r != null) {
            try { r.run(); } catch (Throwable t) {
                logger.warn("HIL leave hook failed", t);
            }
        }
    }

    /**
     * Handles an incoming tool_approval_request message.
     * Schedules a safety-net timeout and opens ToolApprovalDialog on the SWT thread.
     */
    public void handleToolApproval(WebSocketMessage msg) {
        String requestId = getStringData(msg, "request_id");
        if (requestId == null || requestId.isEmpty()) {
            logger.warn("tool_approval_request missing request_id — ignored");
            return;
        }
        if (pendingTimeouts.containsKey(requestId)) {
            logger.warn("Duplicate tool_approval_request id={} — ignored", requestId);
            return;
        }

        AtomicBoolean responded = new AtomicBoolean(false);

        ScheduledFuture<?> timeoutFuture = timeoutScheduler.schedule(() -> {
            if (responded.compareAndSet(false, true)) {
                pendingTimeouts.remove(requestId);
                logger.info("tool_approval id={} safety-net timeout — auto-denying", requestId);
                wsManager.sendToolApprovalResponse(requestId, false, "자동 거부 (타임아웃)");
            }
        }, SAFETY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        pendingTimeouts.put(requestId, timeoutFuture);

        String toolName     = getStringData(msg, "tool_name");
        Object argsObj      = msg.getData() != null ? msg.getData().get("args") : null;
        String reasonMsg    = getStringData(msg, "reason_message");
        Object reasonObj    = msg.getData() != null ? msg.getData().get("reason") : null;
        String reasonSource = extractReasonSource(reasonObj);

        // 세션 자동 승인 도구인지 먼저 확인
        if (toolName != null && sessionAutoApproveTools.contains(toolName)) {
            logger.info("tool_approval id={} tool={} — 세션 자동 승인 적용", requestId, toolName);
            ScheduledFuture<?> pending = pendingTimeouts.remove(requestId);
            if (pending != null) pending.cancel(false);
            wsManager.sendToolApprovalResponse(requestId, true, "세션 자동 승인");
            return;
        }

        Display.getDefault().asyncExec(() -> {
            if (responded.get()) return;

            Shell parent = Display.getDefault().getActiveShell();
            ToolApprovalDialog dialog = new ToolApprovalDialog(
                    parent, toolName, argsObj, reasonMsg, reasonSource);
            // Webview davis-progress 유지: dialog 모달이 떠 있는 동안 indicator가
            // 사라지지 않도록 enter 신호. dialog 종료 후 leave 신호.
            notifyHilEnter();
            int result;
            try {
                result = dialog.open();
            } finally {
                notifyHilLeave();
            }

            if (responded.compareAndSet(false, true)) {
                ScheduledFuture<?> pending = pendingTimeouts.remove(requestId);
                if (pending != null) pending.cancel(false);
                boolean approved = (result == ToolApprovalDialog.APPROVED);

                // "이 세션 동안 자동 승인" 체크박스 처리
                if (approved && dialog.isSessionAutoApprove() && toolName != null) {
                    sessionAutoApproveTools.add(toolName);
                    logger.info("tool={} 이 세션 동안 자동 승인 등록", toolName);
                }

                wsManager.sendToolApprovalResponse(
                        requestId, approved, approved ? "사용자 승인" : "사용자 거부");
            }
        });
    }

    public void dispose() {
        timeoutScheduler.shutdownNow();
        pendingTimeouts.clear();
    }

    private String getStringData(WebSocketMessage msg, String key) {
        if (msg.getData() == null) return null;
        Object val = msg.getData().get(key);
        return val != null ? val.toString() : null;
    }

    private String extractReasonSource(Object reasonObj) {
        if (reasonObj instanceof Map) {
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) reasonObj;
            Object type = m.get("type");
            if ("policy".equals(type)) return "조직 정책";
            if ("user".equals(type))   return "사용자 설정";
            if ("safety".equals(type)) return "안전 가드";
        }
        return "조직 정책";
    }
}
