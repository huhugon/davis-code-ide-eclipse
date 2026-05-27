package com.skax.davis.ui.chat.interrupt;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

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
     * 타임아웃 안전망 등록 — JS 위젯이 응답하지 않을 경우 31초 후 자동 거부.
     * 실제 UI는 ChatContentView → browser.execute("showToolApproval(...)") 로 처리.
     *
     * @return true  — 사용자 확인 필요 (위젯 표시)
     *         false — 세션 자동 승인 처리됨 (위젯 표시 불필요)
     */
    public boolean scheduleTimeout(WebSocketMessage msg) {
        String chatId    = msg.getChatId();
        String requestId = getStringData(msg, "requestId");
        String turnReqId = msg.getReplyTo() != null ? msg.getReplyTo() : "";
        
        if (requestId == null || requestId.isEmpty()) {
            logger.warn("tool_approval_request missing requestId — timeout not scheduled");
            return false;
        }
        if (pendingTimeouts.containsKey(requestId)) {
            logger.warn("Duplicate tool_approval_request id={} — ignored", requestId);
            return false;
        }

        String toolName = getStringData(msg, "toolName");

        // 세션 자동 승인 도구인지 먼저 확인
        if (toolName != null && sessionAutoApproveTools.contains(toolName)) {
            logger.info("tool_approval id={} tool={} — 세션 자동 승인 적용", requestId, toolName);
            wsManager.sendToolApprovalResponse(requestId, true, "세션 자동 승인", chatId, turnReqId);
            return false;  // 위젯 표시 불필요
        }

        ScheduledFuture<?> timeoutFuture = timeoutScheduler.schedule(() -> {
            if (pendingTimeouts.remove(requestId) != null) {
                logger.info("tool_approval id={} safety-net timeout — auto-denying", requestId);
                wsManager.sendToolApprovalResponse(requestId, false, "자동 거부 (타임아웃)", chatId, turnReqId);
            }
        }, SAFETY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        pendingTimeouts.put(requestId, timeoutFuture);
        logger.debug("tool_approval id={} safety-net scheduled ({}s)", requestId, SAFETY_TIMEOUT_SECONDS);
        return true;  // 사용자 확인 필요
    }

    /** JS 위젯에서 응답 시 타임아웃 취소. */
    public void cancelTimeout(String requestId) {
        ScheduledFuture<?> future = pendingTimeouts.remove(requestId);
        if (future != null) {
            future.cancel(false);
            logger.debug("tool_approval id={} timeout cancelled", requestId);
        }
    }

    /** 새 대화 세션 시작 시 자동 승인 목록 초기화. */
    public void clearSessionAutoApprove() {
        sessionAutoApproveTools.clear();
        logger.debug("세션 자동 승인 목록 초기화");
    }

    /** 세션 자동 승인 도구 등록. */
    public void registerSessionAutoApprove(String toolName) {
        if (toolName != null && !toolName.isEmpty()) {
            sessionAutoApproveTools.add(toolName);
            logger.info("tool={} 이 세션 동안 자동 승인 등록", toolName);
        }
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

}
