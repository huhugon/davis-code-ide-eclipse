package com.skax.davis.ui.chat.interrupt;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * DC-631/DC-632: HIL interrupt lifecycle — user_question / tool_approval_request / plan_approval.
 *
 * user_question / tool_approval_request both route through ChatContentView after
 * isHistoryLoading guard, then InterruptManager for duplicate detection.
 *
 * 모든 kind 가 자동 취소·거절 없이 대기한다 — 사용자가 답하거나(승인·거부·취소) 명시적으로
 * 닫을 때까지 카드를 유지한다(웹뷰 카운트다운·Java 안전망 모두 제거, 대기 정책을
 * user_question 과 통일). 자동 취소는 자리를 비운 사용자의 답변·승인 기회를 유실시킨다.
 * 히스토리 재생으로 받은 요청에는 응답하지 않고(DC-2648, ReplayedInterruptPolicy), 연결 유실 시
 * 정리는 Runtime 서버 워치독이 담당한다(연결이 살아 있는 동안은 서버도 만료시키지 않는다).
 * 예외로, Runtime 이 응답 없이 끝낸 요청(chat/interrupt_expired · INTERRUPT_NOT_PENDING)은 그 id 만
 * 응답 없이 지운다(expireInterrupts).
 *
 * schedule* 메서드는 웹뷰 표시 훅(davis*Displayed)과의 호환을 위해 유지하되 no-op 이다.
 */
public class InterruptManager {

    private static final Logger logger = LoggerFactory.getLogger(InterruptManager.class);

    /** IDs accepted at arrival, cleared on response. */
    private final Set<String> activeRequestIds =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> activeQuestionIds =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());
    private final Set<String> activePlanIds =
            java.util.Collections.newSetFromMap(new ConcurrentHashMap<>());

    /** wsManager 는 안전망 타이머 제거로 더 이상 쓰지 않는다 — 호출자 계약(생성자 시그니처)만 유지. */
    public InterruptManager(Object wsManager) {
    }

    /**
     * Webview davis-progress의 HIL lifecycle hook (DC-726 후속).
     * ChatContentView가 init에서 등록한다.
     */
    private static volatile Runnable hilEnterHook;
    private static volatile Runnable hilLeaveHook;

    public static void setHilLifecycleHooks(Runnable onEnter, Runnable onLeave) {
        hilEnterHook = onEnter;
        hilLeaveHook = onLeave;
    }

    static Runnable currentHilEnterHook() {
        return hilEnterHook;
    }

    static Runnable currentHilLeaveHook() {
        return hilLeaveHook;
    }

    /**
     * tool_approval_request 수신 처리 — 중복 검사만 수행.
     * ChatContentView에서 history 가드 이후 호출 (user_question 과 동일 패턴, DC-866).
     *
     * DC-660: 구 DC-966의 클라이언트 측 세션 자동 승인 fast-path(도구명 집합 캐시)는 제거됨 —
     * Runtime이 session_allow 룰을 chat_id 단위로 직접 억제하므로, 이미 session_allow가
     * 적용된 도구는 애초에 이 메서드로 다시 도달하지 않는다. 클라이언트 캐시는 새 대화에도
     * 새는(cross-chat 누수) 구조적 위험이 있어 재도입하지 않는다.
     *
     * @return true  — 사용자 확인 필요 (위젯 표시)
     *         false — 중복 요청으로 무시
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

        logger.debug("tool_approval id={} queued for display", requestId);
        return true;
    }

    /**
     * tool_approval 은 자동 거절 안전망을 등록하지 않는다 — 표시된 승인 카드는 사용자가
     * 승인·거부하거나 중단할 때까지 대기가 정상이다. (과거 31초 만료 시 자동 거부되어
     * 자리를 비운 사용자의 승인 기회가 유실됐다.) 웹뷰 표시 훅과의 호환을 위해 메서드는
     * 유지하되 no-op.
     */
    public void scheduleSafetyTimeout(String requestId, String chatId, String turnReqId) {
        logger.debug("tool_approval id={} displayed — no auto-deny safety-net (waits for user)", requestId);
    }

    /**
     * user_question 수신 처리 — 중복 검사만 수행.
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

    /**
     * user_question 은 자동 취소 안전망을 등록하지 않는다 — 표시된 질문은 사용자가
     * 답하거나 명시적으로 취소할 때까지 대기가 정상이다. 웹뷰 표시 훅과의 호환을 위해
     * 메서드는 유지하되 no-op.
     */
    public void scheduleUserQuestionSafetyTimeout(String questionId, String chatId, String turnReqId) {
        logger.debug("user_question id={} displayed — no auto-cancel safety-net (waits for user)", questionId);
    }

    /**
     * HIL 응답 대기 중인지 — 표시·대기 중인 interrupt 가 하나라도 있으면 true.
     * 스트림 중단 처리에서 "취소할 스트림 없음 + HIL 응답 대기 = 턴 유지" 판정에 쓴다.
     */
    public boolean hasActiveInterrupts() {
        return !activeQuestionIds.isEmpty() || !activeRequestIds.isEmpty() || !activePlanIds.isEmpty();
    }

    /** JS 위젯에서 tool_approval 응답 시 active 해제. */
    public void cancelTimeout(String requestId) {
        activeRequestIds.remove(requestId);
    }

    /** JS 위젯에서 user_question 응답 시 active 해제. */
    public void cancelUserQuestionTimeout(String questionId) {
        activeQuestionIds.remove(questionId);
    }

    // ── DC-776: plan_approval lifecycle ───────────────────────────────────

    /**
     * plan_approval 수신 처리 — 중복 검사.
     * @return true — 카드 표시 진행, false — 중복·무시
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

    /** plan_approval 도 자동 거부 안전망을 등록하지 않는다 — no-op (tool_approval 과 동일). */
    public void schedulePlanSafetyTimeout(String planId, String chatId, String turnReqId) {
        logger.debug("plan_approval id={} displayed — no auto-reject safety-net (waits for user)", planId);
    }

    /** JS 위젯에서 plan_approval 응답 시 active 해제. */
    public void cancelPlanTimeout(String planId) {
        activePlanIds.remove(planId);
    }

    /**
     * Runtime 이 응답 없이 끝낸 요청 id 를 kind 와 무관하게 지운다 — 응답은 보내지 않는다.
     * 남겨 두면 이후 중단(Stop)이 HIL 대기로 오인돼 무시되고 입력이 대기열에만 쌓인다.
     */
    public void expireInterrupts(java.util.Collection<String> ids) {
        activeRequestIds.removeAll(ids);
        activeQuestionIds.removeAll(ids);
        activePlanIds.removeAll(ids);
    }

    /**
     * 대기 기록을 응답 없이 모두 지운다 — 다른 대화를 불러올 때. 남기면 그 대화로 돌아왔을 때 Runtime 이
     * 다시 보낸 같은 id 의 대기 요청을 중복으로 버려 창이 뜨지 않는다 (DC-2648).
     */
    public void forgetAll() {
        activeRequestIds.clear();
        activeQuestionIds.clear();
        activePlanIds.clear();
    }

    public void dispose() {
        activeRequestIds.clear();
        activeQuestionIds.clear();
        activePlanIds.clear();
    }

}
