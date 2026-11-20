package com.skax.davis.ui.chat.service;

import java.net.URI;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.jface.text.IDocument;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.texteditor.ITextEditor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.protocol.DiffAction;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.diff.model.CheckpointInfo;
import com.skax.davis.ui.diff.model.TurnReview;
import com.skax.davis.ui.diff.model.TurnStatusRenderPolicy;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 턴 단위 편집 리뷰 흐름을 오케스트레이션하는 컨트롤러 (ADR-038).
 *
 * Runtime이 turn_changes로 보낸 구조화 리뷰 페이로드를 받아 Turn Review 패널과
 * 에디터 inline diff를 렌더링하고, 사용자의 턴 accept/reject·파일 undo·되감기를
 * Runtime RPC로 전달한다. IDE는 디스크에 직접 write/restore 하지 않는다.
 */
public class DiffController implements DiffEngineListener {

    private static final Logger logger = LoggerFactory.getLogger(DiffController.class);

    private final DiffEngineClient client;
    private final ChatWebSocketManager wsManager;  // DC-810: 머지 판정 chat RPC 송신 경로
    private final Browser browser;  // chatview.js 호출용
    private final Display display;

    // 현재 활성 turn review. 턴 페이로드가 도착하면 활성화된다.
    // IDE는 디스크에 write/restore 하지 않고 reload/refresh만 한다.
    private volatile TurnReview activeTurnReview;
    private String activeTurnId;
    private String activeChatId;
    private String activeWorkspaceId;
    // 활성 turn에 대응하는 inline diff 시각화 manager. turn finalize 시 detach.
    private com.skax.davis.ui.chat.editor.v2.TurnInlineDiffManager activeTurnInlineDiff;
    // turnId → TurnReview 캐시. 확정된/과거 턴의 파일을 열 때도 변경 위치 이동 및
    // inline diff 표시를 위해 최근 수신한 turn_changes 를 turnId 별로 보관한다 (access-order LRU).
    // 히스토리 재전달(isReplay) 소비 시에도 이 캐시가 재구축된다. 저장하는 review 는 mutable —
    // onTurnStatus 의 in-place 갱신(finalized/status)이 캐시에도 반영되며 (확정 상태 표시 의도),
    // 표시 여부는 조회처의 shouldShowInlineDiffForOpen(files 유무)으로 검증한다.
    private final TurnReviewCache turnReviewCache = new TurnReviewCache();
    /**
     * DC-2861 — 되돌린 (턴, 파일). 되돌려도 캐시된 review 의 파일 목록은 그대로라, 과거 턴 줄 위치를
     * 옮길 때 이 파일의 변경은 디스크에 없으므로 빼야 한다.
     */
    private final java.util.Set<String> revertedTurnFiles = java.util.concurrent.ConcurrentHashMap.newKeySet();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private volatile List<CheckpointInfo> lastCheckpoints = java.util.Collections.emptyList();

    // ──────────────────────────────────────────────
    //  생성자
    // ──────────────────────────────────────────────

    public DiffController(ChatWebSocketManager wsManager, Browser browser) {
        this.client = new DiffEngineClient(wsManager);
        this.wsManager = wsManager;
        this.browser = browser;
        this.display = browser != null ? browser.getDisplay() : Display.getDefault();
        this.client.addListener(this);
    }

    // ──────────────────────────────────────────────
    //  메시지 위임
    // ──────────────────────────────────────────────

    /**
     * WebSocket 메시지를 DiffEngineClient에 위임한다.
     *
     * @param wsMessage 수신된 WebSocket 메시지
     * @return DIFF kind 메시지를 처리했으면 true, 아니면 false
     */
    public boolean handleMessage(WebSocketMessage wsMessage) {
        return client.handleMessage(wsMessage);
    }

    // ──────────────────────────────────────────────
    //  턴 리뷰 세션 초기화
    // ──────────────────────────────────────────────

    /**
     * 현재 턴 리뷰 세션의 에디터 시각화(inline diff)를 제거하고 상태를 초기화한다.
     * 새 채팅, 새 질문, 세션 종료 등에서 호출.
     */
    public void resetDiffSession() {
        resetTurnReviewSession();

        // 채팅 패널은 건드리지 않음 (이전 답변 기록으로 유지)
        // DOM 정리는 clearChat()이 담당
    }

    /**
     * 미결정 상태로 남은 턴 리뷰 세션을 정리한다. 새 질문 전송 전에 호출된다.
     *
     * <p>디스크 내용은 건드리지 않는다 — Runtime이 이미 write를 끝낸 상태이며,
     * 되돌리기는 turn/reject 로만 수행한다.</p>
     *
     * @return true: 정리할 활성 턴 리뷰가 있었음, false: 없었음
     */
    public boolean discardPendingDiffs() {
        boolean hadPending = activeTurnReview != null || activeTurnInlineDiff != null;
        if (hadPending) {
            resetTurnReviewSession();
        }
        logger.debug("Cleared turn review session (hadPending={})", hadPending);
        return hadPending;
    }

    // ──────────────────────────────────────────────
    //  리소스 정리
    // ──────────────────────────────────────────────

    public void dispose() {
        resetTurnReviewSession();
        client.dispose();
    }

    // ──────────────────────────────────────────────
    //  Turn Review Surface (ADR-038)
    // ──────────────────────────────────────────────
    //
    // Runtime은 디스크에 직접 write/restore를 완료한 상태로 IDE에 알린다.
    // IDE는 다음만 담당한다:
    //   1) TurnReviewPanel 렌더링 (preview + footer 턴 단위 버튼)
    //   2) affected file을 IFile.refreshLocal로 reload — 디스크 → editor buffer 동기화
    //   3) 사용자 선택을 turn RPC로 Runtime에 전달
    //
    // document.set / IFile.setContents / IFile.delete / IFile.create 호출 금지.

    private void resetTurnReviewSession() {
        if (activeTurnInlineDiff != null) {
            activeTurnInlineDiff.detachAll();
            activeTurnInlineDiff = null;
        }
        activeTurnReview = null;
        activeTurnId = null;
        activeChatId = null;
        activeWorkspaceId = null;
        lastCheckpoints = java.util.Collections.emptyList();
        publishRollbackCheckpoints(false);
    }

    /**
     * DC-614.b/c: 외부 IDE bound chat 시작 시 ChatContentView 가 호출하여 internalReqId 를 설정한다.
     * onTurnChanges 처리 시점에 ExternalChatBridge.cacheTurnFiles 호출 + reviewMode='external' 분기에 사용.
     * 다음 chat 시작 시 ChatContentView 가 reset 또는 갱신한다.
     */
    public void setCurrentExternalBinding(String internalReqId) {
        this.currentExternalReqId = internalReqId;
    }

    private volatile String currentExternalReqId;

    /**
     * DC-863: 현재 진행 중인 chat 이 외부 IDE bound 이면서 reviewMode='external' 인가.
     * true 면 davis 는 자체 턴 리뷰 UI(패널·inline)를 렌더하지 않고 외부 플러그인의
     * 자체 view + decideProposedDiff 에 검토를 위임한다.
     *
     * <p>currentExternalReqId 는 handleSendMessageFromExternal 에서 chat 발신 직후
     * 설정되므로 턴 페이로드 도착 시점에는 이미 바인딩돼 있다.</p>
     */
    private boolean isCurrentRequestExternalReviewMode() {
        String ext = this.currentExternalReqId;
        if (ext == null) {
            return false;
        }
        return com.skax.davis.ui.chat.bridge.ExternalChatBridge.getInstance().isReviewModeExternal(ext);
    }

    @Override
    public void onTurnChanges(TurnReview review) {
        if (review == null) return;

        // 히스토리 재전달(재시작 후 과거 turn 복원) — 캐시 재구축 + read-only 박스 렌더만 수행.
        // 활성 turn 전환/외부 브릿지 캐시/에디터 동기화·inline 부착은 모두 생략한다.
        // actions는 빈 배열, isFinalized=true로 내려오므로 패널 footer는 결과 라벨만 표시되고
        // 결정 버튼은 생기지 않는다. 파일 클릭 시 openTurnReviewFile 이 이 캐시로 read-only
        // inline diff 를 복원한다. (status가 아니라 isReplay 플래그로 분기)
        if (review.isReplay()) {
            turnReviewCache.put(review);
            logger.info("[TurnReview] replay cached: turn={} status={} files={}",
                review.getTurnId(), review.getStatus(), review.getFiles().size());
            renderTurnReviewPanel(review);
            return;
        }

        activeTurnReview = review;
        // turnId 별로 review(변경 파일 + diffText)를 캐시해, 다음 턴/세션으로 넘어간 뒤
        // 이 턴의 파일을 열어도 변경 위치 이동 + inline diff 를 복원할 수 있게 한다.
        turnReviewCache.put(review);
        activeTurnId = review.getTurnId();
        activeChatId = review.getChatId();
        activeWorkspaceId = review.getWorkspaceId();
        logger.warn("[DC-603-IDE] turn_changes received: turn={} status={} finalized={} files={} actions={}",
            review.getTurnId(), review.getStatus(), review.isFinalized(),
            review.getFiles().size(), review.getActions());
        for (com.skax.davis.ui.diff.model.TurnFileChange f : review.getFilesUnmodifiable()) {
            logger.warn("[DC-603-IDE] turn_changes file: turn={} path={} op={} +{} -{} diffLen={} originalPresent={} originalTruncated={} afterPresent={} diffId={} blocks={} baselineInline={} baselineRef={}",
                review.getTurnId(), f.getPath(), f.getOperation(), f.getAdditions(), f.getDeletions(),
                f.getDiffText() != null ? f.getDiffText().length() : -1,
                f.getOriginalContent() != null, f.isOriginalTruncated(),
                f.getAfterContent() != null, f.getDiffId(),
                f.getChangeBlocks() != null ? f.getChangeBlocks().size() : -1,
                f.getBaselineText() != null, f.getBaselineRef() != null);
        }

        // DC-614.b/c: 외부 IDE bound 라면 visible_changes 를 ExternalChatBridge 에 캐시한다.
        // notifyStreamEnd 시점에 ExternalChatResult.appliedDiffs (auto-apply) 또는
        // proposedDiffs (external) 를 이 캐시로 채운다.
        String externalReqId = this.currentExternalReqId;
        if (externalReqId != null) {
            com.skax.davis.ui.chat.bridge.ExternalChatBridge bridge =
                com.skax.davis.ui.chat.bridge.ExternalChatBridge.getInstance();
            if (bridge.isExternalBound(externalReqId)) {
                bridge.cacheTurnFiles(externalReqId, review.getFiles());

                // DC-810: 머지 판정 라우팅용 turn 식별자 + router 캐시. router 는 wsManager 를
                // 캡처해 apply→chat/apply_proposed_diff / reject→chat/reject_proposed_diff
                // (DC-809 RPC)로 보낸다. Runtime 은 externalRequestId(원 chat request reqId)로
                // turn 을 역참조하므로 ws/chat/turn 은 전송하지 않는다(로깅용으로만 보존).
                // Bridge 는 ChatWebSocketManager 를 모르게 유지(단방향·무영향). reviewMode='external'
                // 은 activeTurnReview 를 세팅하지 않으므로(아래 early return) 식별자를 별도 보존한다.
                bridge.cacheTurnIdentity(externalReqId,
                    review.getWorkspaceId(), review.getChatId(), review.getTurnId(),
                    new com.skax.davis.ui.chat.bridge.ExternalChatBridge.DecisionRouter() {
                        @Override
                        public java.util.concurrent.CompletableFuture<java.util.Map<String, Object>> apply(
                                String externalRequestId, String diffId, String expectedAfterHash) {
                            return wsManager.sendApplyProposedDiff(externalRequestId, diffId, expectedAfterHash);
                        }

                        @Override
                        public java.util.concurrent.CompletableFuture<java.util.Map<String, Object>> reject(
                                String externalRequestId, String diffId, String reason) {
                            return wsManager.sendRejectProposedDiff(externalRequestId, diffId, reason);
                        }
                    });

                // DC-614.c: reviewMode='external' 이면 ChatView inline diff render 생략.
                // 외부 IDE 가 자체 diff/after-source view 로 사용자 결정을 받는다.
                if (bridge.isReviewModeExternal(externalReqId)) {
                    logger.info("[DC-614.c] reviewMode=external — skip inline render, defer to external IDE: turn={}",
                        review.getTurnId());
                    publishRollbackCheckpoints("IN_PROGRESS".equals(review.getStatus()));
                    return;
                }
            }
        }

        renderTurnReviewPanel(review);
        publishRollbackCheckpoints(review != null && "IN_PROGRESS".equals(review.getStatus()));
        refreshAffectedFiles(review, new Runnable() {
            @Override
            public void run() {
                if (activeTurnReview != null
                        && review.getTurnId() != null
                        && review.getTurnId().equals(activeTurnReview.getTurnId())) {
                    // 구조화 페이로드의 대용량 ref(baseline)가 필요하면 해석을 마친 뒤 부착한다.
                    resolveStructuredRefsThen(review, new Runnable() {
                        @Override
                        public void run() {
                            attachInlineDiffsForReview(review);
                        }
                    });
                }
            }
        });
    }

    /**
     * 구조화 리뷰 페이로드의 baseline ref 해석이 필요하면 turn_fetch_content 로 해석을 마친 뒤
     * then 을 실행한다. 필요 없으면 즉시 실행. 해석 실패는 로그만 남기고 진행한다 — 해당
     * 파일의 시각화는 diffText 재파싱으로 자연 폴백된다.
     */
    private void resolveStructuredRefsThen(TurnReview review, Runnable then) {
        if (!TurnReviewRefResolver.needsResolution(review)) {
            then.run();
            return;
        }
        TurnReviewRefResolver.resolve(review, new TurnReviewRefResolver.ContentFetcher() {
            @Override
            public java.util.concurrent.CompletableFuture<Map<String, Object>> fetch(
                    String workspaceId, String chatId, String turnId, String ref) {
                return client.fetchTurnContent(workspaceId, chatId, turnId, ref);
            }
        }).whenComplete((result, ex) -> {
            if (ex != null) {
                logger.warn("[TurnReview] ref 해석 실패(전체): {}", ex.getMessage());
            } else if (result != null && !result.isFullyResolved()) {
                logger.warn("[TurnReview] ref 일부 미해석: requested={} resolved={} — diffText 폴백",
                    result.getRequested(), result.getResolved());
            }
            then.run();
        });
    }

    @Override
    public void onTurnStatus(TurnReview review) {
        if (review == null) return;
        // status notification은 files를 동봉하지 않을 수 있다. 활성 review의 status만 갱신.
        if (activeTurnReview != null
                && review.getTurnId() != null
                && review.getTurnId().equals(activeTurnReview.getTurnId())) {
            activeTurnReview.setStatus(review.getStatus());
            if (review.getCommitSha() != null) activeTurnReview.setCommitSha(review.getCommitSha());
            if (review.getResolution() != null) activeTurnReview.setResolution(review.getResolution());
            activeTurnReview.setFinalized(review.isFinalized());
            activeTurnReview.setDecisionCount(review.getDecisionCount());
            if (review.getActions() != null && !review.getActions().isEmpty()) {
                activeTurnReview.setActions(review.getActions());
            }
            if (review.getFiles() != null && !review.getFiles().isEmpty()) {
                activeTurnReview.setFiles(review.getFiles());
            }
        }
        logger.debug("[DiffCtrl] onTurnStatus: turnId={}, status={}", review.getTurnId(), review.getStatus());
        logger.info("[DC-603-IDE] turn_status received: turn={} status={} finalized={} decisionCount={} actions={} files={}",
            review.getTurnId(), review.getStatus(), review.isFinalized(), review.getDecisionCount(),
            review.getActions(), review.getFiles() != null ? review.getFiles().size() : -1);
        // VSCode 패리티: status-only 알림은 일치하는 활성 리뷰의 기존 패널 갱신 전용 —
        // 활성 리뷰가 없거나 다른 턴이면 패널을 만들지도 덮지도 않는다. 가드가 없으면
        // 열린 턴 경계(세션 루프 취소 직후 종료 요약 턴 등)의 turn_status 가 JS 의
        // "패널 없으면 전체 렌더" 폴백을 타고 파일 정보 없는 빈 "변경 사항 진행 중"
        // 박스를 채팅에 합성한다 (files 는 turn_changes 만 동봉).
        if (TurnStatusRenderPolicy.isForActiveTurn(activeTurnReview, review)) {
            updateTurnReviewStatusInPanel(activeTurnReview);
        } else {
            logger.info("[DC-603-IDE] turn_status without matching active review — panel render skip: turn={} status={}",
                review.getTurnId(), review.getStatus());
        }
        publishRollbackCheckpoints("IN_PROGRESS".equals(review.getStatus()));

        // 종료 상태로 진입했을 때 다시 한번 디스크 → 에디터 동기화.
        // Reject 후 Runtime이 snapshot으로 복원한 상태를 IDE 에디터가 따라가야 한다.
        if (review.isTerminal()) {
            refreshAffectedFiles(activeTurnReview != null ? activeTurnReview : review);
        }
        if (review.isFinalized()) {
            refreshCheckpoints();
        }

        // inline diff visibility는 결정 상태에 따라 토글한다:
        //  - is_finalized=true → 항상 detach (확정됨, 더 이상 변경 없음)
        //  - status=REJECTED → detach (디스크가 original로 복원됐으므로 highlight 무의미)
        //  - status=PENDING_DECISION / ACCEPTED → attach (디스크 = agent 상태이므로 표시)
        TurnReview cur = activeTurnReview != null ? activeTurnReview : review;
        if (cur != null) {
            String st = cur.getStatus();
            boolean shouldHide = cur.isFinalized()
                || "ACCEPTED".equals(st)
                || "ACCEPTING".equals(st)
                || "REJECTED".equals(st)
                || "REJECTING".equals(st);
            logger.info("[DC-603-IDE] inline visibility: turn={} status={} finalized={} shouldHide={} hasManager={} files={}",
                cur.getTurnId(), st, cur.isFinalized(), shouldHide, activeTurnInlineDiff != null,
                cur.getFiles() != null ? cur.getFiles().size() : -1);
            if (shouldHide) {
                detachActiveTurnInlineDiff();
            } else if (("PENDING_DECISION".equals(st) || "PENDING_USER_ACK".equals(st))
                       && cur.getFiles() != null && !cur.getFiles().isEmpty()) {
                // 디스크 reload 끝난 후 reattach. refreshAffectedFiles가 비동기로 IFile.refreshLocal
                // 호출 → editor reload는 SWT 이벤트 후. timerExec로 살짝 미룬다.
                final TurnReview snapshot = cur;
                Display.getDefault().timerExec(200, new Runnable() {
                    @Override
                    public void run() {
                        try {
                            if (activeTurnReview == null
                                || !snapshot.getTurnId().equals(activeTurnReview.getTurnId())) {
                                return;
                            }
                            if (activeTurnInlineDiff == null
                                || !snapshot.getTurnId().equals(activeTurnInlineDiff.getTurnId())) {
                                if (activeTurnInlineDiff != null) activeTurnInlineDiff.detachAll();
                                activeTurnInlineDiff = new com.skax.davis.ui.chat.editor.v2.TurnInlineDiffManager(snapshot.getTurnId());
                            }
                            activeTurnInlineDiff.attachAll(snapshot);
                        } catch (Exception e) {
                            logger.warn("[DiffCtrl] V2 inline diff reattach 실패: {}", e.getMessage());
                        }
                    }
                });
            }
        }
    }

    /**
     * ADR-0002 — chat/rewound broadcast 수신 핸들러.
     *
     * <p>Runtime이 chat/rewind를 처리한 뒤 같은 workspace 모든 세션 (호출자 포함)에
     * broadcast하는 notification. IDE는 다음을 수행한다:</p>
     * <ul>
     *   <li>활성 TurnReview를 닫고 inline diff detach</li>
     *   <li>filesRestored 절대 경로들을 Project Explorer + 에디터 refresh</li>
     *   <li>JS 측에 chat history rewind 알림 (target_turn_id 이후 메시지 UI 제거)</li>
     * </ul>
     *
     * <p>호출자 자신도 broadcast 대상이므로 RPC 응답과 본 콜백이 모두 도착할 수 있다.
     * idempotent하게 처리되어야 한다.</p>
     */
    @Override
    public void onChatRewound(com.skax.davis.ui.diff.model.ChatRewoundNotification notif) {
        if (notif == null) return;
        logger.warn("[ADR-0002-IDE] onChatRewound: target={} chat={} restoredFiles={} removedMsg={}",
            notif.getTargetTurnId(), notif.getChatId(),
            notif.getFilesRestored() != null ? notif.getFilesRestored().size() : 0,
            notif.getRewoundMessageCount());

        // DC-2861 — 되감기는 대상 턴 직전 상태로 복원한다. 대상 턴과 그 뒤 턴의 review 를 캐시에서 빼야
        // 남은 과거 턴을 다시 열 때 사라진 변경으로 줄 위치를 옮기지 않는다.
        turnReviewCache.removeFrom(notif.getTargetTurnId());

        // 활성 turn이 rewind 대상이거나 그 이후 turn이면 inline diff/패널 정리.
        if (activeTurnReview != null
                && notif.getChatId() != null
                && notif.getChatId().equals(activeChatId)) {
            detachActiveTurnInlineDiff();
            activeTurnReview = null;
            activeTurnId = null;
        }

        // 복원된 파일들을 IFile.refreshLocal로 Eclipse 리소스 동기화.
        if (notif.getFilesRestored() != null && !notif.getFilesRestored().isEmpty()) {
            final java.util.List<String> paths = notif.getFilesRestored();
            display.asyncExec(new Runnable() {
                @Override
                public void run() {
                    for (String abs : paths) {
                        try {
                            org.eclipse.core.resources.IFile f = resolveWorkspaceFile(abs);
                            if (f != null) {
                                f.refreshLocal(org.eclipse.core.resources.IResource.DEPTH_ZERO, null);
                            } else {
                                // 파일이 사라진 경우 부모 디렉토리 refresh.
                                org.eclipse.core.runtime.IPath p = new org.eclipse.core.runtime.Path(abs).removeLastSegments(1);
                                org.eclipse.core.resources.IContainer parent =
                                    org.eclipse.core.resources.ResourcesPlugin.getWorkspace()
                                        .getRoot().getContainerForLocation(p);
                                if (parent != null) {
                                    parent.refreshLocal(org.eclipse.core.resources.IResource.DEPTH_ONE, null);
                                } else {
                                    // 부모까지 워크스페이스 밖이면 리소스 갱신이 닿지 않는다.
                                    closeExternalEditorIfFileGone(abs);
                                }
                            }
                        } catch (Exception e) {
                            logger.warn("[ADR-0002-IDE] refresh failed: {}: {}", abs, e.getMessage());
                        }
                    }
                }
            });
        }

        // JS 측 history rewind 통보. ChatContentView가 BrowserFunction을 통해 수신.
        notifyChatHistoryRewind(notif);
        refreshCheckpoints();
    }

    /**
     * JS chatview에 history rewind 이벤트를 전달한다. webview의 davisChatRewound() 함수가
     * target_turn_id 이후 메시지를 DOM에서 제거한다.
     */
    protected void notifyChatHistoryRewind(com.skax.davis.ui.diff.model.ChatRewoundNotification notif) {
        if (notif == null || browser == null) return;
        final String chatId = notif.getChatId() != null ? notif.getChatId() : "";
        final String targetTurnId = notif.getTargetTurnId() != null ? notif.getTargetTurnId() : "";
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    if (browser == null || browser.isDisposed()) return;
                    String js = "if (typeof davisChatRewound === 'function') {"
                        + " davisChatRewound('" + jsEscape(chatId) + "', '" + jsEscape(targetTurnId) + "'); }";
                    browser.execute(js);
                } catch (Exception e) {
                    logger.warn("[ADR-0002-IDE] davisChatRewound dispatch failed: {}", e.getMessage());
                }
            }
        });
    }

    private static String jsEscape(String s) {
        if (s == null) return "";
        return s.replace("\\", "\\\\").replace("'", "\\'");
    }

    /**
     * 사용자가 turn-level 버튼을 누른 직후 호출.
     *
     * <ul>
     *   <li>{@code accept} → {@code turn/ack} (USER_ACKED 등가 확정)</li>
     *   <li>{@code reject} → {@code turn/reject} (Soft Reject — 디스크만 원복, 대화 유지)</li>
     * </ul>
     *
     * <p>DC-1694 로 재결정 단계가 폐지됐다. 충돌이 나도 되묻지 않고 확정한 뒤 사유만 알린다
     * (turn-decision-ide-parity.md §1). 파일을 되돌리는 UI 는 절대 {@code chat/rewind} 를
     * 쓰지 않는다 — 그것은 대화까지 되감으므로 되감기 아이콘 전용이다 (§3.3).</p>
     */
    public void handleTurnDecide(String turnId, String action) {
        if (turnId == null || action == null) return;
        TurnReview review = activeTurnReview;
        if (review == null || !turnId.equals(review.getTurnId())) {
            logger.warn("[DiffCtrl] handleTurnDecide ignored: turnId mismatch (active={}, requested={})",
                review != null ? review.getTurnId() : null, turnId);
            showIdeNotification("되돌리기 실패", "이미 다음 턴으로 넘어가 되돌릴 수 없습니다.");
            return;
        }
        String workspaceId = activeWorkspaceId != null ? activeWorkspaceId : review.getWorkspaceId();
        String chatId = activeChatId != null ? activeChatId : review.getChatId();

        // 표시 목록은 RPC 를 보내기 전에 캡처한다 — turn/status broadcast 가 응답보다 먼저
        // 도착해 활성 turn 을 정리하면 응답 시점엔 이미 비어 있다 (parity §4.6).
        final java.util.Set<String> visibleKeys = captureVisiblePathKeys(review);

        if (DiffAction.DECISION_ACCEPT.equals(action)) {
            logger.info("[ADR-0002-IDE] turn/ack send: workspace={} chat={} turn={}",
                workspaceId, chatId, turnId);
            client.ackTurn(workspaceId, chatId, turnId).thenAccept(result -> {
                String status = getStringValue(result, "status");
                logger.info("[ADR-0002-IDE] turn/ack result: turn={} status={}", turnId, status);
                notifyDecisionOutcome(result, visibleKeys);
                detachActiveTurnInlineDiff();
            }).exceptionally(ex -> {
                logger.error("[ADR-0002-IDE] turn/ack failed: {}", ex.getMessage());
                return null;
            });
            return;
        }

        if (DiffAction.DECISION_REJECT.equals(action)) {
            final String wsId = workspaceId;
            final String cId = chatId;
            logger.info("[ADR-0002-IDE] turn/reject send (soft): workspace={} chat={} turn={}",
                wsId, cId, turnId);
            client.rejectTurn(wsId, cId, turnId).thenAccept(result -> {
                // 충돌은 실패가 아니다 — ok=false 는 네트워크·서버 오류 전용 (parity §3.1).
                Boolean ok = (Boolean) result.get("ok");
                String error = getStringValue(result, "error");
                if (Boolean.FALSE.equals(ok)) {
                    logger.warn("[ADR-0002-IDE] turn/reject rejected: turn={} error={}", turnId, error);
                    return;
                }
                logger.info("[ADR-0002-IDE] turn/reject ok: turn={} restoredFiles={} toolMessagesPatched={}",
                    turnId, result.get("filesRestored"), result.get("toolMessagesPatched"));
                // 실제로 복원한 파일만 디스크와 동기화한다 (parity §3.2).
                Object filesObj = result.get("filesRestored");
                recordRevertedFiles(turnId, filesObj);
                if (filesObj instanceof java.util.List) {
                    for (Object f : (java.util.List<?>) filesObj) {
                        if (f instanceof String) {
                            refreshLocalFile((String) f);
                        }
                    }
                }
                notifyDecisionOutcome(result, visibleKeys);
                // 인라인 diff 카드만 떼고 activeTurnReview 는 유지한다.
                // 전체 거부가 아니라 부분 거부인 경우, 사용자가 남은 파일들을 계속 거부할 수 있어야
                // 하므로 active 참조를 비우면 안 된다. 전체 거부(turnFinalized=true)일 때만 정리.
                detachActiveTurnInlineDiff();
            }).exceptionally(ex -> {
                logger.error("[ADR-0002-IDE] turn/reject failed: {}", ex.getMessage());
                return null;
            });
            return;
        }

        logger.warn("[DiffCtrl] handleTurnDecide: 지원하지 않는 action={} (turn={})", action, turnId);
    }

    // ──────────────────────────────────────────────
    //  결정 결과 알림 (turn-decision-ide-parity.md §4)
    // ──────────────────────────────────────────────

    /** 알림 한 그룹에 이름으로 나열할 파일 수. 나머지는 "외 N개" 로 접는다. */
    private static final int MAX_NOTICE_NAMES = 1;

    /** 사용자 편집과 부딪혀 "그대로 처리하지 못한" 결과들. 이 outcome 은 박스에 없어도 알린다. */
    private static final java.util.Set<String> CONFLICT_OUTCOMES =
        new java.util.HashSet<>(java.util.Arrays.asList(
            "accepted_current", "kept_user_edit", "restore_failed"));

    /**
     * 변경 박스에 실제로 표시된 파일들의 정규화 키를 캡처한다. RPC 를 보내기 전에 호출한다.
     *
     * <p>결정 응답의 {@code fileResults} 는 턴이 건드린 모든 파일(스냅샷 기준)이라 박스에
     * 없던 파일까지 실려 온다 — 임시로 만들었다 지운 스크립트 같은 것. 그대로 세면 사용자가
     * 만지지도 않은 파일이 "외 N개"에 들어간다 (parity §4.4).</p>
     */
    private java.util.Set<String> captureVisiblePathKeys(TurnReview review) {
        java.util.Set<String> keys = new java.util.HashSet<>();
        if (review == null || review.getFiles() == null) return keys;
        for (com.skax.davis.ui.diff.model.TurnFileChange f : review.getFiles()) {
            if (f.getPath() != null) keys.add(normalizePathKey(f.getPath()));
        }
        return keys;
    }

    /**
     * 경로 비교용 키. 런타임이 같은 파일을 드라이브 문자 대소문자만 다르게, 또는 구분자를
     * 섞어 보내는 경우가 관측됐다 — 둘 다 정규화하지 않으면 한 파일이 두 건으로 세어진다
     * (parity §4.3).
     */
    private String normalizePathKey(String path) {
        if (path == null) return "";
        return path.replace('\\', '/').toLowerCase(java.util.Locale.ROOT);
    }

    private String baseName(String path) {
        if (path == null) return "";
        String norm = path.replace('\\', '/');
        int idx = norm.lastIndexOf('/');
        return idx >= 0 && idx < norm.length() - 1 ? norm.substring(idx + 1) : norm;
    }

    /** 결정 응답에서 알릴 내용을 만들어 띄운다. 충돌이 없으면 아무것도 하지 않는다. */
    private void notifyDecisionOutcome(Map<String, Object> result, java.util.Set<String> visibleKeys) {
        try {
            String notice = buildDecisionNotice(result, visibleKeys);
            if (notice != null && !notice.isEmpty()) {
                showIdeNotification("변경 처리 결과", notice);
            }
        } catch (Exception e) {
            logger.warn("[DecisionNotice] 알림 생성 실패: {}", e.getMessage());
        }
    }

    /**
     * IDE 네이티브 토스트로 알린다 (화면 우하단 팝업, 10초 후 자동 닫힘).
     *
     * <p>채팅 웹뷰 안의 토스트가 아니라 워크벤치 알림을 쓰는 이유는, 사용자가 결정 직후
     * 에디터로 시선을 옮기는 흐름이라 채팅창 안에 띄우면 놓치기 때문이다. VSCode 의
     * {@code showInformationMessage}, IntelliJ 의 Notification 과 같은 자리다.</p>
     *
     * <p>알림 센터 inbox 에는 넣지 않는다 — 서버 푸시 공지와 달리 나중에 다시 볼 성격이
     * 아니고, 쌓이면 공지함이 결정 로그로 채워진다.</p>
     */
    private void showIdeNotification(String title, String message) {
        if (message == null || message.isEmpty()) return;
        display.asyncExec(() -> {
            try {
                com.skax.davis.ui.notification.NotificationToast.show(
                    new com.skax.davis.ui.notification.NotificationPayload(
                        com.skax.davis.ui.notification.NotificationPayload.SOURCE_AGENT,
                        null,          // proactive 아님 → 자동 닫힘
                        message,
                        title,
                        null,
                        null));
            } catch (Exception e) {
                logger.warn("[DecisionNotice] IDE 알림 표시 실패: {}", e.getMessage());
            }
        });
    }

    /**
     * {@code fileResults} 를 사용자 문구로 조립한다. 알릴 게 없으면 null.
     *
     * <p>규칙 (parity §4):</p>
     * <ul>
     *   <li>알릴 사유가 하나도 없으면 알리지 않는다 — 정상 처리까지 알리면 소음이다.
     *       사유는 {@code conflicts} 또는 {@code fileResults} 의 {@link #CONFLICT_OUTCOMES}.
     *       {@code restore_failed}(원본 미상)는 {@code conflicts} 에 실리지 않으므로
     *       {@code conflicts} 만 보면 "되돌리지 못했다"를 통째로 놓친다 (DC-1694 후속)</li>
     *   <li>표시 항목은 {@code fileResults} 로만 만든다. {@code conflicts} 를 더하면 같은
     *       파일이 두 번 세어진다 (충돌 파일은 이미 fileResults 에 들어 있다)</li>
     *   <li>같은 문구끼리 묶고, 충돌 그룹을 앞에 둔다</li>
     *   <li>파일명은 basename 1개만 나열하고 나머지는 "외 N개"</li>
     * </ul>
     */
    /**
     * 사용자에게 알릴 사유가 있는지. 정상 처리(accepted_agent/restored_original)만 있으면 false.
     *
     * <p>{@code conflicts} 만 보면 안 된다 — Runtime 은 사용자 편집 충돌만 그 배열에 담고,
     * {@code restore_failed}(원본을 몰라 되돌리지 못함)는 {@code fileResults} 에만 싣는다.
     * 셸이 만든 미추적 파일을 거부하면 이 경우에 해당하며, 알리지 않으면 사용자에게는
     * 버튼이 먹통으로 보인다.</p>
     */
    private boolean hasNotifiableOutcome(Object conflictsObj, Object fileResultsObj) {
        if (conflictsObj instanceof java.util.List && !((java.util.List<?>) conflictsObj).isEmpty()) {
            return true;
        }
        if (!(fileResultsObj instanceof java.util.List)) return false;
        for (Object o : (java.util.List<?>) fileResultsObj) {
            if (!(o instanceof Map)) continue;
            @SuppressWarnings("unchecked")
            Map<String, Object> m = (Map<String, Object>) o;
            if (CONFLICT_OUTCOMES.contains(getStringValue(m, "outcome"))) {
                return true;
            }
        }
        return false;
    }

    private String buildDecisionNotice(Map<String, Object> result, java.util.Set<String> visibleKeys) {
        if (result == null) return null;
        Object conflictsObj = result.get("conflicts");
        Object fileResultsObj = result.get("fileResults");
        if (!hasNotifiableOutcome(conflictsObj, fileResultsObj)) {
            return null;
        }

        // 경로별 1건으로 병합 — 충돌 항목을 우선 남긴다.
        java.util.LinkedHashMap<String, String[]> byPath = new java.util.LinkedHashMap<>();
        if (fileResultsObj instanceof java.util.List && !((java.util.List<?>) fileResultsObj).isEmpty()) {
            for (Object o : (java.util.List<?>) fileResultsObj) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) o;
                String path = getStringValue(m, "path");
                if (path == null) continue;
                boolean isConflict = CONFLICT_OUTCOMES.contains(getStringValue(m, "outcome"));
                // 박스에 없던 파일은 세지 않는다. 단 충돌은 예외 — 사용자가 직접 고친 내용이
                // 어떻게 처리됐는지는 박스 표시 여부와 무관하게 알려야 한다 (DC-1191 계열).
                if (!isConflict && visibleKeys != null && !visibleKeys.isEmpty()
                        && !visibleKeys.contains(normalizePathKey(path))) {
                    continue;
                }
                String message = getStringValue(m, "message");
                if (message == null) message = getStringValue(m, "reason");
                if (message == null) continue;
                putMerged(byPath, path, message, isConflict);
            }
        } else {
            // 구 런타임 폴백 — fileResults 가 없으면 conflicts 로 문구를 만든다.
            for (Object o : (java.util.List<?>) conflictsObj) {
                if (!(o instanceof Map)) continue;
                @SuppressWarnings("unchecked")
                Map<String, Object> m = (Map<String, Object>) o;
                String path = getStringValue(m, "path");
                if (path == null) continue;
                String message = getStringValue(m, "message");
                if (message == null) message = getStringValue(m, "reason");
                if (message == null) continue;
                putMerged(byPath, path, message, true);
            }
        }
        if (byPath.isEmpty()) return null;

        // 같은 문구끼리 묶는다. 충돌 그룹이 먼저 나오도록 두 벌로 모은다.
        java.util.LinkedHashMap<String, List<String>> conflictGroups = new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String, List<String>> normalGroups = new java.util.LinkedHashMap<>();
        for (String[] entry : byPath.values()) {
            String path = entry[0];
            String message = entry[1];
            boolean isConflict = Boolean.parseBoolean(entry[2]);
            java.util.LinkedHashMap<String, List<String>> target = isConflict ? conflictGroups : normalGroups;
            List<String> names = target.get(message);
            if (names == null) {
                names = new ArrayList<>();
                target.put(message, names);
            }
            names.add(baseName(path));
        }

        StringBuilder sb = new StringBuilder();
        appendGroups(sb, conflictGroups);
        appendGroups(sb, normalGroups);
        return sb.length() > 0 ? sb.toString() : null;
    }

    /** 경로 키로 병합하되, 이미 충돌로 기록된 항목은 정상 항목으로 덮어쓰지 않는다. */
    private void putMerged(java.util.LinkedHashMap<String, String[]> byPath,
                           String path, String message, boolean isConflict) {
        String key = normalizePathKey(path);
        String[] prev = byPath.get(key);
        if (prev != null && Boolean.parseBoolean(prev[2]) && !isConflict) return;
        byPath.put(key, new String[] { path, message, Boolean.toString(isConflict) });
    }

    private void appendGroups(StringBuilder sb, java.util.LinkedHashMap<String, List<String>> groups) {
        for (Map.Entry<String, List<String>> e : groups.entrySet()) {
            if (sb.length() > 0) sb.append(" · ");
            List<String> names = e.getValue();
            StringBuilder head = new StringBuilder();
            int shown = Math.min(MAX_NOTICE_NAMES, names.size());
            for (int i = 0; i < shown; i++) {
                if (i > 0) head.append(", ");
                head.append(names.get(i));
            }
            if (names.size() > shown) {
                head.append(" 외 ").append(names.size() - shown).append("개");
            }
            sb.append(head).append(": ").append(e.getKey());
        }
    }

    /**
     * ADR-0002 — chat/rewind 호출. reject 버튼 또는 이전 turn의 rollback 아이콘에서 사용.
     * 응답 + chat/rewound notification 둘 다 도달하지만 notification 핸들러에서 idempotent
     * UI 업데이트를 수행하므로 응답은 실패 로깅만 한다.
     */
    public void rewindToTurn(String workspaceId, String chatId, String targetTurnId) {
        client.rewindChat(workspaceId, chatId, targetTurnId).thenAccept(result -> {
            Boolean ok = (Boolean) result.get("ok");
            String error = getStringValue(result, "error");
            if (Boolean.FALSE.equals(ok)) {
                logger.warn("[ADR-0002-IDE] chat/rewind rejected: target={} error={}", targetTurnId, error);
            } else {
                logger.info("[ADR-0002-IDE] chat/rewind ok: target={} restoredFiles={}",
                    targetTurnId, result.get("filesRestored"));
            }
        }).exceptionally(ex -> {
            logger.error("[ADR-0002-IDE] chat/rewind failed: {}", ex.getMessage());
            return null;
        });
    }

    /**
     * DC-976 — 파일 단위 undo (Soft Reject with filePaths).
     * 사용자가 turn review panel에서 개별 파일의 [되돌리기] 버튼을 클릭할 때 호출.
     * turn의 해당 파일만 원복하고, 나머지 파일은 유지되며 turn은 계속 활성.
     * turnFinalized=false면 해당 파일만 inline diff/패널에서 제거.
     *
     * @param turnId active turn ID
     * @param filePath 되돌릴 파일의 절대경로
     */
    public void rejectTurnFile(String turnId, String filePath) {
        if (turnId == null || filePath == null) return;
        TurnReview review = activeTurnReview;
        if (review == null || !turnId.equals(review.getTurnId())) {
            logger.warn("[DC-976-IDE] rejectTurnFile ignored: turnId mismatch (active={}, requested={})",
                review != null ? review.getTurnId() : null, turnId);
            showIdeNotification("되돌리기 실패", "이미 다음 턴으로 넘어가 되돌릴 수 없습니다.");
            return;
        }
        String workspaceId = activeWorkspaceId;
        if (workspaceId == null) {
            workspaceId = review.getWorkspaceId();
        }
        String chatId = activeChatId != null ? activeChatId : review.getChatId();

        List<String> filePaths = new ArrayList<>();
        filePaths.add(filePath);

        // 표시 목록은 RPC 전에 캡처한다 (parity §4.6).
        final java.util.Set<String> visibleKeys = captureVisiblePathKeys(review);

        logger.info("[DC-976-IDE] turn/reject send (file-level): workspace={} chat={} turn={} file={}",
            workspaceId, chatId, turnId, filePath);
        client.rejectTurn(workspaceId, chatId, turnId, filePaths).thenAccept(result -> {
            // 충돌은 실패가 아니다 — ok=false 는 진짜 실패 전용 (parity §3.1).
            Boolean ok = (Boolean) result.get("ok");
            String error = getStringValue(result, "error");
            if (Boolean.FALSE.equals(ok)) {
                logger.warn("[DC-976-IDE] turn/reject rejected: turn={} file={} error={}", turnId, filePath, error);
                return;
            }
            Boolean turnFinalized = (Boolean) result.get("turnFinalized");
            logger.info("[DC-976-IDE] turn/reject ok: turn={} file={} turnFinalized={} restoredFiles={}",
                turnId, filePath, turnFinalized, result.get("filesRestored"));

            // 디스크 파일 refresh
            Object filesObj = result.get("filesRestored");
            recordRevertedFiles(turnId, filesObj);
            if (filesObj instanceof java.util.List) {
                for (Object f : (java.util.List<?>) filesObj) {
                    if (f instanceof String) {
                        refreshLocalFile((String) f);
                    }
                }
            }

            // 파일 단위 되돌리기도 같은 알림 경로를 탄다 (parity §3.4). 여기에 알림이 없으면
            // 충돌로 복원이 안 됐을 때 "버튼이 먹통"으로만 보인다.
            notifyDecisionOutcome(result, visibleKeys);

            // DC-1603: turnFinalized 값과 무관하게 그 파일의 패널 행은 항상 제거한다.
            // turnFinalized=true(턴의 마지막/유일한 파일을 되돌린 경우)는 이후 turn_status가
            // updateTurnReviewStatus(파일 목록은 보존, footer/상태만 갱신)만 호출해 행 제거
            // 기회가 다시 오지 않으므로, 여기서 명시적으로 지워야 한다.
            removeTurnReviewFileRow(turnId, filePath);

            // turnFinalized=false면 그 파일만 inline diff detach, true면 전체 inline detach + 패널 닫기
            if (Boolean.FALSE.equals(turnFinalized)) {
                detachInlineDiffForFile(filePath);
            } else {
                detachActiveTurnInlineDiff();
                activeTurnReview = null;
            }
        }).exceptionally(ex -> {
            logger.error("[DC-976-IDE] turn/reject failed: {}", ex.getMessage());
            return null;
        });
    }

    /**
     * 해당 파일에 대한 inline diff 시각화만 detach (다른 파일의 inline은 유지).
     * TurnInlineDiffManager의 detach(absolutePath) 메서드를 사용.
     */
    private void detachInlineDiffForFile(String filePath) {
        if (activeTurnInlineDiff != null && filePath != null) {
            try {
                activeTurnInlineDiff.detach(filePath);
                logger.info("[DC-976-IDE] inline diff detached for file: turn={} path={}",
                    activeTurnInlineDiff.getTurnId(), filePath);
            } catch (Exception e) {
                logger.warn("[DC-976-IDE] detach file failed: {}", e.getMessage());
            }
        }
    }

    /**
     * Turn Review 패널에서 해당 파일 행을 제거한다 (JS로 위임).
     */
    private void removeTurnReviewFileRow(String turnId, String filePath) {
        if (browser == null || filePath == null || filePath.isEmpty()) return;
        final String path = filePath;
        final String tId = turnId;
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    if (browser == null || browser.isDisposed()) return;
                    // JS: davisRemoveTurnReviewFileRow(turnId, filePath)
                    String js = "if (typeof davisRemoveTurnReviewFileRow === 'function') {"
                        + " davisRemoveTurnReviewFileRow('" + jsEscape(tId) + "', '" + jsEscape(path) + "'); }";
                    browser.execute(js);
                } catch (Exception e) {
                    logger.warn("[DC-976-IDE] davisRemoveTurnReviewFileRow dispatch failed: {}", e.getMessage());
                }
            }
        });
    }

    /**
     * ADR-0002 — previous-turn rollback icon entry point.
     * Unlike handleTurnDecide(), this is allowed to target any checkpointed turn,
     * not just the active pending TurnReview.
     */
    public void rewindCheckpointTurn(String targetTurnId) {
        if (targetTurnId == null || targetTurnId.isEmpty()) return;
        String workspaceId = activeWorkspaceId;
        String chatId = activeChatId;
        if ((workspaceId == null || chatId == null) && activeTurnReview != null) {
            if (workspaceId == null) workspaceId = activeTurnReview.getWorkspaceId();
            if (chatId == null) chatId = activeTurnReview.getChatId();
        }
        if (workspaceId == null || workspaceId.isEmpty() || chatId == null || chatId.isEmpty()) {
            logger.warn("[ADR-0002-IDE] checkpoint rewind ignored: missing workspace/chat (target={})",
                targetTurnId);
            return;
        }
        rewindToTurn(workspaceId, chatId, targetTurnId);
    }

    private void refreshCheckpoints() {
        String workspaceId = activeWorkspaceId;
        String chatId = activeChatId;
        if ((workspaceId == null || chatId == null) && activeTurnReview != null) {
            if (workspaceId == null) workspaceId = activeTurnReview.getWorkspaceId();
            if (chatId == null) chatId = activeTurnReview.getChatId();
        }
        if (workspaceId == null || workspaceId.isEmpty() || chatId == null || chatId.isEmpty()) {
            return;
        }
        final boolean inProgress = activeTurnReview != null
            && "IN_PROGRESS".equals(activeTurnReview.getStatus());
        client.listCheckpoints(workspaceId, chatId, 10).thenAccept(checkpoints -> {
            lastCheckpoints = checkpoints != null
                ? checkpoints
                : java.util.Collections.emptyList();
            publishRollbackCheckpoints(inProgress);
        }).exceptionally(ex -> {
            logger.warn("[ADR-0002-IDE] chat/list_checkpoints failed: {}", ex.getMessage());
            return null;
        });
    }

    private void publishRollbackCheckpoints(boolean inProgress) {
        if (browser == null) return;
        final List<CheckpointInfo> snapshot = lastCheckpoints != null
            ? new ArrayList<>(lastCheckpoints)
            : java.util.Collections.emptyList();
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    if (browser == null || browser.isDisposed()) return;
                    String json = objectMapper.writeValueAsString(snapshot);
                    String jsString = objectMapper.writeValueAsString(json);
                    browser.execute("if (typeof updateRollbackCheckpoints === 'function') {"
                        + " updateRollbackCheckpoints(" + jsString + ", " + inProgress + "); }");
                } catch (Exception e) {
                    logger.warn("[ADR-0002-IDE] updateRollbackCheckpoints failed: {}", e.getMessage());
                }
            }
        });
    }

    /**
     * 편집 도구가 끝나는 즉시 그 파일 하나만 디스크와 동기화한다.
     *
     * <p>Runtime 은 도구를 실행할 때마다 디스크를 바로 쓰지만, 턴 단위 {@code turn_changes} 는
     * 턴이 끝나고 결정 대기에 진입할 때 도착한다. 그 사이를 메우지 않으면 턴 중간의 편집이
     * 전부 턴 종료 시점에 한꺼번에 나타난다. 변경 검토 UI(패널·inline diff)는 그대로
     * {@code turn_changes} 가 담당하고, 여기서는 에디터 버퍼만 디스크에 맞춘다.</p>
     *
     * <p>버퍼를 갱신하기 전에 그 파일의 inline diff 를 먼저 뗀다. 앞선 turn 의 표시가 남은 채
     * 내용만 바뀌면 라인 위치가 어긋나 삭제 블록이 엉뚱한 자리에 그려진다. 턴 종료 시
     * {@code turn_changes} 가 최신 diff 로 다시 부착하므로 표시 손실은 없다.</p>
     *
     * @param absPath 편집된 파일의 절대 경로
     */
    public void refreshFileFromDisk(String absPath) {
        if (absPath == null || absPath.isEmpty()) return;
        display.asyncExec(() -> {
            detachInlineDiffForFile(absPath);
            org.eclipse.core.resources.IFile file = resolveWorkspaceFile(absPath);
            if (file == null) {
                // 파일을 못 찾으면(삭제 등) 부모 컨테이너 refresh 폴백에 맡긴다.
                refreshLocalFile(absPath);
                return;
            }
            org.eclipse.swt.custom.StyledText widget = findEditorWidget(file);
            int topIndex = -1;
            int caretOffset = -1;
            if (widget != null && !widget.isDisposed()) {
                topIndex = widget.getTopIndex();
                caretOffset = widget.getCaretOffset();
            }
            try {
                file.refreshLocal(org.eclipse.core.resources.IResource.DEPTH_ZERO, null);
            } catch (Exception e) {
                logger.warn("[ToolEdit] refresh 실패: {}: {}", absPath, e.getMessage());
                return;
            }
            if (widget == null || topIndex < 0) return;
            // 문서 재로드는 리소스 델타 리스너에서 일어나므로 이번 UI 사이클 뒤에 복원한다.
            // 재로드가 조금 늦게 끝나는 경우를 대비해 짧은 지연 뒤 한 번 더 맞춘다.
            final org.eclipse.swt.custom.StyledText w = widget;
            final int savedTop = topIndex;
            final int savedCaret = caretOffset;
            display.asyncExec(() -> restoreViewport(w, savedTop, savedCaret));
            display.timerExec(80, () -> restoreViewport(w, savedTop, savedCaret));
        });
    }

    /**
     * 열려 있는 텍스트 에디터 중 해당 파일의 편집 위젯을 찾는다. 없으면 null.
     * UI 스레드에서 호출한다.
     */
    /**
     * 되돌리기로 사라진 워크스페이스 밖 파일의 편집기를 닫는다. UI 스레드에서 호출한다.
     *
     * <p>워크스페이스 리소스가 아니면 {@code refreshLocal} 이 닿지 않아, 지워진 파일의
     * 편집기가 옛 내용을 그대로 띄운 채 남는다. 그 상태로 두면 Eclipse 가 "저장할지
     * 닫을지" 를 묻고, 사용자가 저장을 고르면 **되돌린 파일이 되살아난다.** 워크스페이스
     * 파일은 리소스 삭제를 받아 편집기가 알아서 닫히므로, 같은 결과를 만들어 준다.</p>
     *
     * <p>사용자가 손으로 고친 내용이 있으면(dirty) 건드리지 않는다. 그 경우는 잃을 것이
     * 있으므로 Eclipse 의 물음을 그대로 두는 편이 안전하다.</p>
     */
    private void closeExternalEditorIfFileGone(String absPath) {
        try {
            java.io.File disk = new java.io.File(absPath);
            if (disk.exists()) return;
            IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            if (page == null) return;
            java.io.File target = disk.getAbsoluteFile();
            for (org.eclipse.ui.IEditorReference ref : page.getEditorReferences()) {
                IEditorPart part = ref.getEditor(false);  // 안 열린 에디터를 깨우지 않는다
                if (part == null) continue;
                org.eclipse.ui.IEditorInput input = part.getEditorInput();
                if (!(input instanceof org.eclipse.ui.IURIEditorInput)) continue;
                java.net.URI uri = ((org.eclipse.ui.IURIEditorInput) input).getURI();
                if (uri == null || !"file".equalsIgnoreCase(uri.getScheme())) continue;
                java.io.File open;
                try {
                    open = new java.io.File(uri).getAbsoluteFile();
                } catch (Exception ignored) {
                    continue;
                }
                if (!target.equals(open)) continue;
                if (part.isDirty()) {
                    logger.info("[DiffCtrl] external editor kept (dirty): path={}", absPath);
                    return;
                }
                logger.info("[DiffCtrl] external editor closed: path={}", absPath);
                page.closeEditor(part, false);
                return;
            }
        } catch (Exception e) {
            logger.warn("[DiffCtrl] external editor close failed: {}: {}", absPath, e.getMessage());
        }
    }

    private org.eclipse.swt.custom.StyledText findEditorWidget(org.eclipse.core.resources.IFile file) {
        try {
            IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            if (page == null) return null;
            for (org.eclipse.ui.IEditorReference ref : page.getEditorReferences()) {
                IEditorPart part = ref.getEditor(false);  // 안 열린 에디터를 깨우지 않는다
                if (!(part instanceof ITextEditor)) continue;
                org.eclipse.ui.IEditorInput input = part.getEditorInput();
                if (!(input instanceof org.eclipse.ui.IFileEditorInput)) continue;
                if (!file.equals(((org.eclipse.ui.IFileEditorInput) input).getFile())) continue;
                Object control = part.getAdapter(org.eclipse.swt.widgets.Control.class);
                if (control instanceof org.eclipse.swt.custom.StyledText) {
                    return (org.eclipse.swt.custom.StyledText) control;
                }
                return null;
            }
        } catch (Exception e) {
            logger.debug("[ToolEdit] 에디터 위젯 조회 실패: {}", e.getMessage());
        }
        return null;
    }

    /**
     * refresh 로 문서가 다시 읽힌 뒤 스크롤·캐럿을 되돌린다.
     *
     * <p>AI 가 파일을 고치는 동안 사용자가 보고 있던 위치가 맨 위로 튀지 않게 한다.
     * 편집으로 줄 수가 줄었을 수 있으므로 문서 범위 안으로 잘라서 적용한다.</p>
     */
    private void restoreViewport(org.eclipse.swt.custom.StyledText widget, int topIndex, int caretOffset) {
        if (widget == null || widget.isDisposed()) return;
        try {
            int maxLine = Math.max(0, widget.getLineCount() - 1);
            widget.setTopIndex(Math.min(topIndex, maxLine));
            if (caretOffset >= 0) {
                widget.setCaretOffset(Math.min(caretOffset, widget.getCharCount()));
            }
        } catch (Exception e) {
            logger.debug("[ToolEdit] 스크롤 복원 실패: {}", e.getMessage());
        }
    }

    /**
     * 절대 경로 한 개를 Eclipse 워크스페이스 리소스로 refresh.
     * onChatRewound 의 batch refresh 로직과 동일한 패턴 (파일 사라진 경우 부모 dir refresh).
     * UI thread 에서 비동기 실행한다.
     */
    private void refreshLocalFile(String absPath) {
        if (absPath == null || absPath.isEmpty()) return;
        final String path = absPath;
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    org.eclipse.core.resources.IFile f = resolveWorkspaceFile(path);
                    if (f != null) {
                        f.refreshLocal(org.eclipse.core.resources.IResource.DEPTH_ZERO, null);
                    } else {
                        org.eclipse.core.runtime.IPath p =
                            new org.eclipse.core.runtime.Path(path).removeLastSegments(1);
                        org.eclipse.core.resources.IContainer parent =
                            org.eclipse.core.resources.ResourcesPlugin.getWorkspace()
                                .getRoot().getContainerForLocation(p);
                        if (parent != null) {
                            parent.refreshLocal(org.eclipse.core.resources.IResource.DEPTH_ONE, null);
                        } else {
                            // 부모까지 워크스페이스 밖이면 리소스 갱신이 닿지 않는다.
                            closeExternalEditorIfFileGone(path);
                        }
                    }
                } catch (Exception e) {
                    logger.warn("[ADR-0002-IDE] refresh failed: {}: {}", path, e.getMessage());
                }
            }
        });
    }

    private String getStringValue(Map<String, Object> data, String key) {
        if (data == null) return null;
        Object value = data.get(key);
        return value != null ? String.valueOf(value) : null;
    }

    private void detachActiveTurnInlineDiff() {
        if (activeTurnInlineDiff != null) {
            logger.info("[DC-603-IDE] inline detach: turn={} attachedPaths={}",
                activeTurnInlineDiff.getTurnId(), activeTurnInlineDiff.getAttachedPaths());
            activeTurnInlineDiff.detachAll();
            activeTurnInlineDiff = null;
        } else {
            logger.info("[DC-603-IDE] inline detach skipped: no active manager");
        }
    }

    /**
     * Turn Review Panel에서 파일 클릭 시 호출. Runtime이 이미 디스크에 write 했으므로
     * IDE는 IFile.refreshLocal 후 editor를 활성화만 한다 — 절대 디스크/document에 쓰지 않는다.
     */
    public void openTurnReviewFile(String turnId, String absolutePath) {
        if (absolutePath == null || absolutePath.isEmpty()) return;
        logger.info("[DC-603-IDE] openTurnReviewFile requested: turn={} path={}", turnId, absolutePath);
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    IWorkbenchPage page = PlatformUI.getWorkbench()
                        .getActiveWorkbenchWindow().getActivePage();
                    if (page == null) return;
                    org.eclipse.ui.IEditorPart part = openTurnReviewEditor(page, turnId, absolutePath);
                    if (part == null) return;
                    // 요청한 turnId 의 review 를 캐시에서 조회(활성/과거/확정 무관) → 첫 변경
                    // 위치로 이동 후 inline diff 부착. 파일클릭 경로는 확정된 턴도 표시(read-only 시각화).
                    TurnReview reviewForTurn = resolveReviewForTurn(turnId);
                    // 과거 턴이면 이후 턴들의 변경만큼 줄 번호를 현재 문서 위치로 옮긴다.
                    com.skax.davis.ui.chat.editor.v2.TurnLineShift.LaterTurns later = collectLaterTurns(reviewForTurn, absolutePath);
                    if (later.replaced) {
                        logger.info("[DiffCtrl] openTurnReviewFile: later turn replaced file — no inline diff turn={} path={}",
                            turnId, absolutePath);
                        return;
                    }
                    revealFirstChange(part, reviewForTurn, absolutePath, later.blocks);
                    // 구조화 페이로드의 대용량 ref(baseline)가 필요하면 해석 후 부착.
                    // 부착은 activeTurnInlineDiff 를 만지므로 UI 스레드로 되돌린다.
                    resolveStructuredRefsThen(reviewForTurn, () -> display.asyncExec(() ->
                        attachInlineDiffForOpenedFile(part, absolutePath, reviewForTurn, later.blocks)));
                } catch (Exception e) {
                    logger.error("[DiffCtrl] openTurnReviewFile failed for {}: {}", absolutePath, e.getMessage());
                }
            }
        });
    }

    /**
     * 변경 검토 대상 파일을 편집기로 연다. UI 스레드에서 호출한다.
     *
     * <p>워크스페이스 리소스면 디스크 내용을 인덱스에 동기화한 뒤 연다 — Runtime 이
     * Eclipse 밖에서 디스크를 직접 썼기 때문이다.</p>
     *
     * <p>워크스페이스 밖 파일은 {@code IFile} 로 성립하지 않는다. 이때는 로컬 파일
     * 시스템 저장소로 열어 편집기만 띄운다. 리소스가 아니므로 refresh 대상도 아니다.</p>
     *
     * @return 열린 편집기, 열 수 없으면 null
     */
    private org.eclipse.ui.IEditorPart openTurnReviewEditor(IWorkbenchPage page, String turnId, String absolutePath)
            throws org.eclipse.ui.PartInitException {
        org.eclipse.core.resources.IFile file = resolveWorkspaceFile(absolutePath);
        if (file != null && file.exists()) {
            logger.info("[DC-603-IDE] openTurnReviewFile resolved: turn={} path={} workspacePath={} location={}",
                turnId, absolutePath, file.getFullPath(), file.getLocation());
            // 디스크 내용을 workspace 인덱스로 동기화 (Runtime이 외부에서 쓴 파일).
            try {
                file.refreshLocal(org.eclipse.core.resources.IResource.DEPTH_ZERO, null);
                logger.info("[DC-603-IDE] openTurnReviewFile refresh ok: turn={} path={}", turnId, absolutePath);
            } catch (Exception e) {
                logger.warn("[DC-603-IDE] openTurnReviewFile refresh failed: turn={} path={} err={}",
                    turnId, absolutePath, e.getMessage());
            }
            return IDE.openEditor(page, file);
        }
        java.io.File diskFile = new java.io.File(absolutePath);
        if (!diskFile.isFile()) {
            logger.warn("[DiffCtrl] openTurnReviewFile unresolved: turn={} path={} — 워크스페이스 밖이고 디스크에도 없다",
                turnId, absolutePath);
            return null;
        }
        logger.info("[DiffCtrl] openTurnReviewFile external: turn={} path={}", turnId, absolutePath);
        org.eclipse.core.filesystem.IFileStore store =
            org.eclipse.core.filesystem.EFS.getLocalFileSystem().getStore(diskFile.toURI());
        return IDE.openEditorOnFileStore(page, store);
    }

    private org.eclipse.core.resources.IFile resolveWorkspaceFile(String path) {
        if (path == null || path.isEmpty()) return null;
        org.eclipse.core.resources.IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
        org.eclipse.core.runtime.IPath ipath = org.eclipse.core.runtime.Path.fromOSString(path);
        try {
            if (ipath.isAbsolute()) {
                org.eclipse.core.resources.IFile file = root.getFileForLocation(ipath);
                if (file != null) return file;
                URI uri = ipath.toFile().toURI();
                org.eclipse.core.resources.IFile[] matches = root.findFilesForLocationURI(uri);
                if (matches != null && matches.length > 0) return matches[0];
            }
            try {
                // root.getFile 은 워크스페이스 상대 경로를 전제로 하지만, 파일 시스템
                // 절대 경로를 넘겨도 예외 없이 존재하지 않는 핸들을 만들어 돌려준다.
                // 그 핸들을 그대로 반환하면 호출부가 null 검사를 통과한 뒤 exists()
                // 에서 걸려 조용히 아무 일도 하지 않는다. 실재하는 리소스일 때만 쓴다.
                org.eclipse.core.resources.IFile file = root.getFile(ipath);
                if (file != null && file.exists()) return file;
            } catch (Exception ignored) {
                // absolute filesystem paths are not valid workspace-relative paths.
            }
        } catch (Exception e) {
            logger.debug("[DC-603-IDE] resolveWorkspaceFile failed for {}: {}", path, e.getMessage());
        }
        return null;
    }

    /**
     * V2 후속 (DC-603): inline diff를 표시해야 하는 상태인지 판정.
     *
     * <p>표시 조건: review가 null이 아니고 finalized=false이며 status가 PENDING_DECISION.
     * ACCEPTED/REJECTED/진행/conflict 상태는 사용자가 결정을 내렸거나 디스크 상태가 바뀌는 중이므로
     * highlight를 비활성한다.</p>
     */
    private boolean shouldShowInlineDiff(TurnReview review) {
        if (review == null) return false;
        if (review.isFinalized()) return false;
        String st = review.getStatus();
        return "PENDING_DECISION".equals(st);
    }

    /**
     * 파일 경로 클릭으로 여는 경로의 표시 조건. 활성/미확정 제약을 두지 않고,
     * review 에 표시할 변경 파일이 있으면 확정된(finalized) 턴도 read-only 로 표시한다.
     * (자동 부착 경로 {@link #shouldShowInlineDiff}와 분리 — 스트리밍 중 자동 표시는 기존 조건 유지.)
     */
    private boolean shouldShowInlineDiffForOpen(TurnReview review) {
        return review != null && review.getFiles() != null && !review.getFiles().isEmpty();
    }

    /**
     * 파일 클릭 시 넘어온 turnId 로 캐시된 review 를 조회한다. 캐시에 없으면
     * (구버전 runtime/history 등) 활성 review 로 폴백한다.
     */
    private TurnReview resolveReviewForTurn(String turnId) {
        if (turnId != null) {
            TurnReview cached = turnReviewCache.get(turnId);
            if (cached != null) return cached;
        }
        return activeTurnReview;
    }

    /**
     * DC-2861 — {@code review} 이후 턴들이 같은 파일에 남긴 변경 블록(오래된 순). 되돌린 파일과 거부된 턴은 뺀다.
     * 최신 턴이면 비어 있어 기존과 같다.
     */
    private com.skax.davis.ui.chat.editor.v2.TurnLineShift.LaterTurns collectLaterTurns(TurnReview review, String absolutePath) {
        java.util.List<TurnReview> laterReviews = review != null
            ? turnReviewCache.reviewsAfter(review.getTurnId()) : java.util.Collections.emptyList();
        com.skax.davis.ui.chat.editor.v2.TurnLineShift.LaterTurns later =
            com.skax.davis.ui.chat.editor.v2.TurnLineShift.collectLaterTurns(laterReviews, absolutePath,
                review != null ? review.getChatId() : null,
                (turnId, path) -> revertedTurnFiles.contains(revertedKey(turnId, path)));
        if (!later.blocks.isEmpty() || later.replaced) {
            logger.info("[DC-2861] later turns for path={} turn={} laterReviews={} shiftingTurns={} replaced={}",
                absolutePath, review != null ? review.getTurnId() : null, laterReviews.size(),
                later.blocks.size(), later.replaced);
        }
        return later;
    }

    /** DC-2861 — 되돌린 (턴, 파일) 기록 키. 경로는 구분자·대소문자를 맞춘다. */
    private static String revertedKey(String turnId, String path) {
        return turnId + "\n" + (path != null ? path.replace('\\', '/').toLowerCase(java.util.Locale.ROOT) : "");
    }

    /** DC-2861 — 되돌리기 결과의 filesRestored 를 그 턴의 되돌린 파일로 기록한다. */
    private void recordRevertedFiles(String turnId, Object filesRestored) {
        if (turnId == null || !(filesRestored instanceof java.util.List)) return;
        for (Object f : (java.util.List<?>) filesRestored) {
            if (f instanceof String) revertedTurnFiles.add(revertedKey(turnId, (String) f));
        }
    }

    /**
     * 파일을 연 직후 첫 변경 hunk 위치로 커서/스크롤을 이동한다. 변경이 파일 아래쪽
     * 수천 줄에 있어도 바로 변경점이 보이게 한다. 데이터가 없거나 실패하면 최상단 유지(no-op).
     * DC-2861 — {@code laterTurns} 가 있으면 첫 변경 줄도 현재 문서 위치로 옮겨 계산한다.
     */
    private void revealFirstChange(org.eclipse.ui.IEditorPart part, TurnReview review, String absolutePath,
                                   java.util.List<java.util.List<com.skax.davis.ui.chat.editor.v2.TurnLineShift.LineBlock>> laterTurns) {
        if (!(part instanceof org.eclipse.ui.texteditor.ITextEditor) || review == null) return;
        com.skax.davis.ui.diff.model.TurnFileChange match = null;
        for (com.skax.davis.ui.diff.model.TurnFileChange f : review.getFilesUnmodifiable()) {
            if (absolutePath.equals(f.getPath())) { match = f; break; }
        }
        if (match == null) return;
        org.eclipse.ui.texteditor.ITextEditor textEditor = (org.eclipse.ui.texteditor.ITextEditor) part;
        try {
            org.eclipse.jface.text.IDocument doc =
                textEditor.getDocumentProvider().getDocument(textEditor.getEditorInput());
            if (doc == null) return;
            int firstLine0;
            if (laterTurns != null && !laterTurns.isEmpty()) {
                java.util.List<com.skax.davis.ui.diff.model.HunkInfo> hunks =
                    com.skax.davis.ui.chat.editor.v2.StructuredChangeMapper.toHunks(match);
                if (hunks.isEmpty()) {
                    hunks = com.skax.davis.ui.chat.editor.v2.UnifiedDiffParser.parseHunks(match.getDiffText());
                }
                firstLine0 = com.skax.davis.ui.chat.editor.v2.TurnLineShift.firstChangeLine0(
                    com.skax.davis.ui.chat.editor.v2.TurnLineShift.shiftHunks(hunks, laterTurns, doc.getNumberOfLines()));
            } else {
                // 구조화 변경 블록이 있으면 직접 소비, 없으면 diffText 파싱으로 폴백.
                firstLine0 = com.skax.davis.ui.chat.editor.v2.StructuredChangeMapper.firstChangeLine0(match);
                if (firstLine0 < 0) {
                    firstLine0 = computeFirstChangeLine0(match.getDiffText());
                }
            }
            if (firstLine0 < 0) return;
            int line = Math.min(firstLine0, Math.max(0, doc.getNumberOfLines() - 1));
            int offset = doc.getLineOffset(line);
            textEditor.selectAndReveal(offset, 0);
            logger.info("revealFirstChange: path={} line0={} offset={}", absolutePath, line, offset);
        } catch (Exception e) {
            logger.warn("revealFirstChange 실패 path={} err={}", absolutePath, e.getMessage());
        }
    }

    /**
     * unified diff 에서 첫 변경 라인(0-based, new 파일 기준)을 계산한다. 첫 hunk 의
     * 첫 insert 라인을 우선 쓰고, delete-only hunk 면 header.newStart 로 폴백한다. 없으면 -1.
     */
    private int computeFirstChangeLine0(String diffText) {
        java.util.List<com.skax.davis.ui.diff.model.HunkInfo> hunks =
            com.skax.davis.ui.chat.editor.v2.UnifiedDiffParser.parseHunks(diffText);
        if (hunks.isEmpty()) return -1;
        com.skax.davis.ui.diff.model.HunkInfo first = hunks.get(0);
        for (com.skax.davis.ui.diff.model.ChangeInfo c : first.getChanges()) {
            if ("insert".equals(c.getType()) && c.getNewLineNumber() != null) {
                return Math.max(0, c.getNewLineNumber() - 1);
            }
        }
        if (first.getHeader() != null) {
            return Math.max(0, first.getHeader().getNewStart() - 1);
        }
        return -1;
    }

    /**
     * V2 후속 (DC-603): turn review 활성 + 파일이 review에 포함된 경우, 열린 ITextEditor에
     * inline diff 시각화를 부착한다. activeTurnReview가 없거나 파일이 review 외이면 no-op.
     */
    private void attachInlineDiffForOpenedFile(org.eclipse.ui.IEditorPart part, String absolutePath, TurnReview review,
                                               java.util.List<java.util.List<com.skax.davis.ui.chat.editor.v2.TurnLineShift.LineBlock>> laterTurns) {
        // 파일클릭으로 여는 경로는 확정된(finalized) 턴도 표시한다. TurnInlineDiffManager 는
        // hunk Accept/Reject 버튼 없이 +/- 시각화만 하므로 확정 후 read-only 표시로 안전하다.
        if (!shouldShowInlineDiffForOpen(review)) {
            logger.info("[DC-603-IDE] inline attach opened skip: path={} reason=status reviewStatus={} finalized={}",
                absolutePath, review != null ? review.getStatus() : null, review != null && review.isFinalized());
            return;
        }
        if (!(part instanceof org.eclipse.ui.texteditor.ITextEditor)) {
            logger.info("[DC-603-IDE] inline attach opened skip: path={} reason=notTextEditor part={}",
                absolutePath, part != null ? part.getClass().getName() : null);
            return;
        }
        // 히스토리 재전달 turn 은 진행 중인 활성 turn 의 inline 표시(manager)를 밀어내지 않는다.
        // manager 는 turn 당 하나라 아래 교체 로직이 활성 turn 의 부착을 detach 하기 때문.
        // 파일 열기·위치 이동·패널 read-only 박스는 그대로 동작한다.
        if (TurnReviewDisplayPolicy.shouldSkipReplayInlineAttach(review, activeTurnReview)) {
            logger.info("[TurnReview] inline attach opened skip: turn={} path={} reason=replayWhileActiveTurnInProgress activeTurn={}",
                review.getTurnId(), absolutePath,
                activeTurnReview != null ? activeTurnReview.getTurnId() : null);
            return;
        }
        com.skax.davis.ui.diff.model.TurnFileChange match = null;
        for (com.skax.davis.ui.diff.model.TurnFileChange f : review.getFilesUnmodifiable()) {
            if (absolutePath.equals(f.getPath())) { match = f; break; }
        }
        if (match == null) {
            logger.info("[DC-603-IDE] inline attach opened skip: turn={} path={} reason=noMatchingFile",
                review.getTurnId(), absolutePath);
            return;
        }
        try {
            if (activeTurnInlineDiff == null
                    || !review.getTurnId().equals(activeTurnInlineDiff.getTurnId())) {
                if (activeTurnInlineDiff != null) activeTurnInlineDiff.detachAll();
                activeTurnInlineDiff = new com.skax.davis.ui.chat.editor.v2.TurnInlineDiffManager(review.getTurnId());
            }
            logger.info("[DC-603-IDE] inline attach opened: turn={} path={} laterTurns={}", review.getTurnId(), absolutePath,
                laterTurns != null ? laterTurns.size() : 0);
            activeTurnInlineDiff.attach((org.eclipse.ui.texteditor.ITextEditor) part, match, laterTurns);
        } catch (Exception e) {
            logger.warn("[DiffCtrl] V2 inline diff attach 실패: {}", e.getMessage());
        }
    }

    /**
     * V2 후속 (DC-603): turn_changes 도착 시 review의 모든 파일 중 이미 열려 있는
     * editor에 inline diff를 부착한다. 닫혀 있는 파일은 deferred attach로 처리된다.
     */
    private void attachInlineDiffsForReview(TurnReview review) {
        if (!shouldShowInlineDiff(review)) {
            logger.info("[DC-603-IDE] inline attachAll skip: turn={} status={} finalized={}",
                review != null ? review.getTurnId() : null, review != null ? review.getStatus() : null,
                review != null && review.isFinalized());
            return;
        }
        logger.info("[DC-603-IDE] inline attachAll schedule: turn={} files={}",
            review.getTurnId(), review.getFiles() != null ? review.getFiles().size() : -1);
        display.asyncExec(() -> {
            try {
                if (activeTurnInlineDiff == null
                        || !review.getTurnId().equals(activeTurnInlineDiff.getTurnId())) {
                    if (activeTurnInlineDiff != null) activeTurnInlineDiff.detachAll();
                    activeTurnInlineDiff = new com.skax.davis.ui.chat.editor.v2.TurnInlineDiffManager(review.getTurnId());
                }
                activeTurnInlineDiff.attachAll(review);
                logger.info("[DC-603-IDE] inline attachAll invoked: turn={} attachedPaths={}",
                    review.getTurnId(), activeTurnInlineDiff.getAttachedPaths());
            } catch (Exception e) {
                logger.warn("[DiffCtrl] V2 inline diff attachAll 실패: {}", e.getMessage());
            }
        });
    }

    private void renderTurnReviewPanel(TurnReview review) {
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    if (browser == null || browser.isDisposed()) return;
                    String json = objectMapper.writeValueAsString(review);
                    String jsString = objectMapper.writeValueAsString(json);
                    boolean ok = browser.execute("renderTurnReview(" + jsString + ")");
                    logger.warn("[DC-603-IDE] renderTurnReview execute: turn={} status={} files={} ok={} browserDisposed={}",
                        review.getTurnId(), review.getStatus(),
                        review.getFiles() != null ? review.getFiles().size() : -1,
                        ok, browser.isDisposed());
                } catch (Exception e) {
                    logger.error("[DiffCtrl] renderTurnReviewPanel failed: {}", e.getMessage());
                }
            }
        });
    }

    private void updateTurnReviewStatusInPanel(TurnReview review) {
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    if (browser == null || browser.isDisposed()) return;
                    String json = objectMapper.writeValueAsString(review);
                    String jsString = objectMapper.writeValueAsString(json);
                    boolean ok = browser.execute("updateTurnReviewStatus(" + jsString + ")");
                    logger.warn("[DC-603-IDE] updateTurnReviewStatus execute: turn={} status={} files={} ok={} browserDisposed={}",
                        review.getTurnId(), review.getStatus(),
                        review.getFiles() != null ? review.getFiles().size() : -1,
                        ok, browser.isDisposed());
                } catch (Exception e) {
                    logger.error("[DiffCtrl] updateTurnReviewStatusInPanel failed: {}", e.getMessage());
                }
            }
        });
    }

    /**
     * Runtime이 디스크에 write를 마쳤다고 알린 파일들을 workspace에 동기화한다.
     * editor가 열려 있으면 자동으로 reload prompt가 뜨거나 (수정 안 됨이면) 새 내용으로 갱신된다.
     */
    private void refreshAffectedFiles(TurnReview review) {
        refreshAffectedFiles(review, null);
    }

    private void refreshAffectedFiles(TurnReview review, Runnable afterRefresh) {
        if (review == null || review.getFiles() == null || review.getFiles().isEmpty()) return;
        final java.util.List<String> paths = new java.util.ArrayList<>();
        for (com.skax.davis.ui.diff.model.TurnFileChange f : review.getFiles()) {
            if (f.getPath() != null) paths.add(f.getPath());
        }
        if (paths.isEmpty()) return;
        final String turnIdForLog = review.getTurnId();
        logger.info("[DC-603-IDE] refreshAffectedFiles schedule: turn={} paths={} afterRefresh={}",
            turnIdForLog, paths.size(), afterRefresh != null);

        // UI thread + workspace lock — refreshLocal은 cancel 가능한 짧은 작업이므로 Job으로 빼지 않아도 안전하지만,
        // 다수 파일을 한번에 동기화하는 경우를 대비해 background Job으로 처리.
        org.eclipse.core.runtime.jobs.Job job = new org.eclipse.core.runtime.jobs.Job("AXGentic: refresh turn-affected files") {
            @Override
            protected org.eclipse.core.runtime.IStatus run(org.eclipse.core.runtime.IProgressMonitor monitor) {
                logger.info("[DC-603-IDE] refreshAffectedFiles start: turn={} thread={} paths={}",
                    turnIdForLog, Thread.currentThread().getName(), paths.size());
                for (String path : paths) {
                    try {
                        // path가 workspace 절대 경로일 수도, IDE 상대 경로일 수도 있어 양쪽을 시도.
                        org.eclipse.core.resources.IFile file = resolveWorkspaceFile(path);
                        if (file != null) {
                            logger.info("[DC-603-IDE] refresh path resolved: turn={} path={} workspacePath={} exists={} location={}",
                                turnIdForLog, path, file.getFullPath(), file.exists(), file.getLocation());
                            // 파일이 새로 생기거나 삭제됐을 수 있으므로 부모 컨테이너부터 깊이 1로 refresh.
                            try {
                                if (file.getParent() != null) {
                                    file.getParent().refreshLocal(
                                        org.eclipse.core.resources.IResource.DEPTH_ONE, monitor);
                                } else {
                                    file.refreshLocal(
                                        org.eclipse.core.resources.IResource.DEPTH_ZERO, monitor);
                                }
                                logger.info("[DC-603-IDE] refresh path ok: turn={} path={}", turnIdForLog, path);
                            } catch (Exception e) {
                                logger.warn("[DC-603-IDE] refresh path failed: turn={} path={} err={}",
                                    turnIdForLog, path, e.getMessage());
                            }
                        } else {
                            logger.warn("[DC-603-IDE] refresh path unresolved: turn={} path={}", turnIdForLog, path);
                        }
                    } catch (Exception e) {
                        logger.warn("[DC-603-IDE] refresh path unexpected error: turn={} path={} err={}",
                            turnIdForLog, path, e.getMessage());
                    }
                }
                if (afterRefresh != null && display != null && !display.isDisposed()) {
                    logger.info("[DC-603-IDE] refreshAffectedFiles schedule afterRefresh: turn={} displayDisposed={}",
                        turnIdForLog, display.isDisposed());
                    display.asyncExec(new Runnable() {
                        @Override
                        public void run() {
                            if (!display.isDisposed()) {
                                display.timerExec(200, afterRefresh);
                            }
                        }
                    });
                }
                logger.info("[DC-603-IDE] refreshAffectedFiles done: turn={}", turnIdForLog);
                return org.eclipse.core.runtime.Status.OK_STATUS;
            }
        };
        job.setRule(ResourcesPlugin.getWorkspace().getRoot());
        job.setSystem(true);
        job.schedule();
    }
}
