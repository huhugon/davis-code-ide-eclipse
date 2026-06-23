package com.skax.davis.ui.chat.interrupt;

import java.util.Map;
import java.util.Set;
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
 * DC-631/DC-632: HIL interrupt lifecycle — tool_approval_request and user_question.
 *
 * user_question / tool_approval_request both route through ChatContentView after
 * isHistoryLoading guard, then InterruptManager for duplicate/session auto-approve.
 *
 * 31-second safety-net per kind is scheduled when the widget/modal is shown
 * (DC-723 FIFO queue — not at arrival). The webview carries the 30-second UX countdown
 * (ADR-010 §5). Ported from VSCode HilPendingRegistry (both kinds).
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

    private final Map<String, ScheduledFuture<?>> pendingApprovalTimeouts = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> pendingQuestionTimeouts = new ConcurrentHashMap<>();
    private final Map<String, ScheduledFuture<?>> pendingPlanTimeouts = new ConcurrentHashMap<>();

    /** IDs accepted at arrival, cleared on response or safety-net timeout. */
    private final Set<String> activeRequestIds =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> activeQuestionIds =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> activePlanIds =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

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
     * tool_approval_request 수신 처리 — 세션 자동 승인·중복 검사만 수행.
     * ChatContentView에서 history 가드 이후 호출 (user_question 과 동일 패턴, DC-866).
     * 31초 안전망은 모달 표시 시 {@link #scheduleSafetyTimeout}에서 등록 (DC-723).
     *
     * @return true  — 사용자 확인 필요 (위젯 표시)
     *         false — 세션 자동 승인 처리됨 또는 무시
     */
    public boolean handleToolApprovalIncoming(
            String requestId, String toolName, String chatId, String turnReqId) {
        if (requestId == null || requestId.isEmpty()) {
            logger.warn("tool_approval_request missing requestId — ignored");
            return false;
        }
        if (!activeRequestIds.add(requestId)) {
            logger.warn("Duplicate tool_approval_request id={} — ignored", requestId);
            return false;
        }

        if (toolName != null && sessionAutoApproveTools.contains(toolName)) {
            activeRequestIds.remove(requestId);
            logger.info("tool_approval id={} tool={} — 세션 자동 승인 적용", requestId, toolName);
            // DC-966: autoApprove=true → Runtime SessionToolAutoApproveStore에도 등록
            wsManager.sendToolApprovalResponse(requestId, true, "세션 자동 승인", chatId, turnReqId, true);
            return false;
        }

        logger.debug("tool_approval id={} queued for display", requestId);
        return true;
    }

    /**
     * 모달 표시 시 31초 안전망 등록 — JS 위젯이 응답하지 않을 경우 자동 거부.
     */
    public void scheduleSafetyTimeout(String requestId, String chatId, String turnReqId) {
        if (requestId == null || requestId.isEmpty()) {
            logger.warn("scheduleSafetyTimeout: requestId missing");
            return;
        }
        if (!activeRequestIds.contains(requestId)) {
            logger.warn("scheduleSafetyTimeout: unknown or resolved id={}", requestId);
            return;
        }
        if (pendingApprovalTimeouts.containsKey(requestId)) {
            logger.debug("scheduleSafetyTimeout: already scheduled id={}", requestId);
            return;
        }

        ScheduledFuture<?> timeoutFuture = timeoutScheduler.schedule(() -> {
            if (pendingApprovalTimeouts.remove(requestId) != null) {
                activeRequestIds.remove(requestId);
                logger.info("tool_approval id={} safety-net timeout — auto-denying", requestId);
                wsManager.sendToolApprovalResponse(requestId, false, "자동 거부 (타임아웃)", chatId, turnReqId);
            }
        }, SAFETY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        pendingApprovalTimeouts.put(requestId, timeoutFuture);
        logger.debug("tool_approval id={} safety-net scheduled on display ({}s)", requestId, SAFETY_TIMEOUT_SECONDS);
    }

    /**
     * user_question 수신 처리 — 중복 검사만 수행.
     * 안전망은 위젯 표시 시 {@link #scheduleUserQuestionSafetyTimeout}에서 등록 (DC-723).
     *
     * @return true — 위젯 표시 진행, false — 중복·무시
     */
    public boolean handleUserQuestionIncoming(String questionId) {
        if (questionId == null || questionId.isEmpty()) {
            logger.warn("user_question missing questionId — ignored");
            return false;
        }
        if (!activeQuestionIds.add(questionId)) {
            logger.warn("Duplicate user_question id={} — ignored", questionId);
            return false;
        }
        logger.debug("user_question id={} queued for display", questionId);
        return true;
    }

    /** 위젯 표시 시 31초 안전망 등록 — JS가 응답하지 않을 경우 빈 답변 전송. */
    public void scheduleUserQuestionSafetyTimeout(String questionId, String chatId, String turnReqId) {
        if (questionId == null || questionId.isEmpty()) {
            logger.warn("scheduleUserQuestionSafetyTimeout: questionId missing");
            return;
        }
        if (!activeQuestionIds.contains(questionId)) {
            logger.warn("scheduleUserQuestionSafetyTimeout: unknown or resolved id={}", questionId);
            return;
        }
        if (pendingQuestionTimeouts.containsKey(questionId)) {
            logger.debug("scheduleUserQuestionSafetyTimeout: already scheduled id={}", questionId);
            return;
        }

        ScheduledFuture<?> timeoutFuture = timeoutScheduler.schedule(() -> {
            if (pendingQuestionTimeouts.remove(questionId) != null) {
                activeQuestionIds.remove(questionId);
                logger.info("user_question id={} safety-net timeout — cancel", questionId);
                wsManager.sendUserAnswer(questionId, "", chatId, turnReqId);
            }
        }, SAFETY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        pendingQuestionTimeouts.put(questionId, timeoutFuture);
        logger.debug("user_question id={} safety-net scheduled on display ({}s)", questionId, SAFETY_TIMEOUT_SECONDS);
    }

    /** JS 위젯에서 tool_approval 응답 시 타임아웃 취소. */
    public void cancelTimeout(String requestId) {
        activeRequestIds.remove(requestId);
        ScheduledFuture<?> future = pendingApprovalTimeouts.remove(requestId);
        if (future != null) {
            future.cancel(false);
            logger.debug("tool_approval id={} timeout cancelled", requestId);
        }
    }

    /** JS 위젯에서 user_question 응답 시 타임아웃 취소. */
    public void cancelUserQuestionTimeout(String questionId) {
        activeQuestionIds.remove(questionId);
        ScheduledFuture<?> future = pendingQuestionTimeouts.remove(questionId);
        if (future != null) {
            future.cancel(false);
            logger.debug("user_question id={} timeout cancelled", questionId);
        }
    }

    // ── DC-776: plan_approval lifecycle ───────────────────────────────────

    /**
     * plan_approval 수신 처리 — 중복 검사.
     * @return true — 모달 표시 진행, false — 중복·무시
     */
    public boolean handlePlanApprovalIncoming(String planId) {
        if (planId == null || planId.isEmpty()) {
            logger.warn("plan_approval missing planId — ignored");
            return false;
        }
        if (!activePlanIds.add(planId)) {
            logger.warn("Duplicate plan_approval id={} — ignored", planId);
            return false;
        }
        logger.debug("plan_approval id={} queued for display", planId);
        return true;
    }

    /** 모달 표시 시 31초 안전망 등록. */
    public void schedulePlanSafetyTimeout(String planId, String chatId, String turnReqId) {
        if (planId == null || planId.isEmpty() || !activePlanIds.contains(planId)) return;
        if (pendingPlanTimeouts.containsKey(planId)) return;
        ScheduledFuture<?> future = timeoutScheduler.schedule(() -> {
            if (pendingPlanTimeouts.remove(planId) != null) {
                activePlanIds.remove(planId);
                logger.info("plan_approval id={} safety-net timeout — auto-reject", planId);
                wsManager.sendPlanApprovalResponse(planId, false, "자동 거부 (타임아웃)", chatId, turnReqId);
            }
        }, SAFETY_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        pendingPlanTimeouts.put(planId, future);
        logger.debug("plan_approval id={} safety-net scheduled ({}s)", planId, SAFETY_TIMEOUT_SECONDS);
    }

    /** JS 위젯에서 plan_approval 응답 시 타임아웃 취소. */
    public void cancelPlanTimeout(String planId) {
        activePlanIds.remove(planId);
        ScheduledFuture<?> future = pendingPlanTimeouts.remove(planId);
        if (future != null) {
            future.cancel(false);
            logger.debug("plan_approval id={} timeout cancelled", planId);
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
        pendingApprovalTimeouts.clear();
        pendingQuestionTimeouts.clear();
        pendingPlanTimeouts.clear();
        activeRequestIds.clear();
        activeQuestionIds.clear();
        activePlanIds.clear();
    }

    private String getStringData(WebSocketMessage msg, String key) {
        if (msg.getData() == null) return null;
        Object val = msg.getData().get(key);
        return val != null ? val.toString() : null;
    }

}
