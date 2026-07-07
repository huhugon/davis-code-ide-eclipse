package com.skax.davis.ui.chat.service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.skax.davis.ui.chat.protocol.DiffAction;
import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.MessageKind;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.diff.model.ApplyFileContentNotification;
import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.ChatRewoundNotification;
import com.skax.davis.ui.diff.model.CheckpointInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;
import com.skax.davis.ui.diff.model.HunkHeaderInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.diff.model.TurnFileChange;
import com.skax.davis.ui.diff.model.TurnReview;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Diff Engine WebSocket 통신 클라이언트.
 * Runtime의 Diff Engine과 요청-응답 기반으로 통신하며,
 * ChangeSet 파싱, Hunk 결정, 적용 등의 기능을 제공한다.
 */
public class DiffEngineClient {

    private static final Logger logger = LoggerFactory.getLogger(DiffEngineClient.class);
    private static final long REQUEST_TIMEOUT_MS = 30_000;

    private final ChatWebSocketManager wsManager;
    private final ConcurrentHashMap<String, CompletableFuture<Map<String, Object>>> pendingRequests = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<String, ChangeSetInfo> changeSets = new ConcurrentHashMap<>();
    private final ScheduledExecutorService timeoutScheduler = Executors.newSingleThreadScheduledExecutor();
    private final List<DiffEngineListener> listeners = new ArrayList<>();

    public DiffEngineClient(ChatWebSocketManager wsManager) {
        this.wsManager = wsManager;
    }

    // ──────────────────────────────────────────────
    //  메시지 수신 처리
    // ──────────────────────────────────────────────

    /**
     * WebSocket 메시지를 처리한다.
     * DIFF kind 메시지만 처리하며, 그 외 메시지는 false를 반환한다.
     *
     * @param wsMessage 수신된 WebSocket 메시지
     * @return DIFF kind 메시지를 처리했으면 true, 아니면 false
     */
    public boolean handleMessage(WebSocketMessage wsMessage) {
        if (!MessageKind.DIFF.equals(wsMessage.getKind())) {
            return false;
        }

        String replyTo = wsMessage.getReplyTo();
        Map<String, Object> data = wsMessage.getData();

        // V2 action 기반 라우팅 우선 — turn_changes / turn_status는 push notification이므로 replyTo 없이 도착.
        // turn_decide 응답은 아래 replyTo 매칭으로 처리되어 sendAndWait future를 완료시킨다.
        String action = wsMessage.getAction();
        if (DiffAction.TURN_CHANGES.equals(action)) {
            logger.warn("[DC-603-IDE] diff client turn_changes inbound: replyTo={} streamId={} dataKeys={}",
                wsMessage.getReplyTo(), wsMessage.getStreamId(), data != null ? data.keySet() : null);
            TurnReview review = parseTurnReviewFromData(data);
            if (review != null) {
                // 런타임 envelope의 streamId를 박스 앵커로 주입 — UI가 도착 시점 추측 대신 정확한 턴에 고정.
                review.setStreamId(wsMessage.getStreamId());
                logger.warn("[DC-603-IDE] diff client turn_changes parsed: turnId={} status={} finalized={} files={} actions={}",
                    review.getTurnId(), review.getStatus(), review.isFinalized(), review.getFiles().size(),
                    review.getActions());
                for (DiffEngineListener l : listeners) {
                    l.onTurnChanges(review);
                }
            } else {
                logger.warn("[DC-603-IDE] diff client turn_changes parse failed");
            }
            return true;
        }
        if (DiffAction.TURN_STATUS.equals(action)) {
            logger.warn("[DC-603-IDE] diff client turn_status inbound: replyTo={} streamId={} dataKeys={}",
                wsMessage.getReplyTo(), wsMessage.getStreamId(), data != null ? data.keySet() : null);
            TurnReview review = parseTurnReviewFromData(data);
            if (review != null) {
                logger.warn("[DC-603-IDE] diff client turn_status parsed: turnId={} status={} finalized={} actions={}",
                    review.getTurnId(), review.getStatus(), review.isFinalized(), review.getActions());
                for (DiffEngineListener l : listeners) {
                    l.onTurnStatus(review);
                }
            } else {
                logger.warn("[DC-603-IDE] diff client turn_status parse failed");
            }
            return true;
        }
        if (DiffAction.CHAT_REWOUND.equals(action)) {
            // ADR-0002 broadcast — workspace 전체 세션이 수신. 호출자 본인도 포함.
            logger.warn("[ADR-0002-IDE] chat_rewound inbound: replyTo={} streamId={} dataKeys={}",
                wsMessage.getReplyTo(), wsMessage.getStreamId(), data != null ? data.keySet() : null);
            ChatRewoundNotification notif = parseChatRewoundFromData(data);
            if (notif != null) {
                logger.warn("[ADR-0002-IDE] chat_rewound parsed: target={} restored={} removedMsg={}",
                    notif.getTargetTurnId(), notif.getFilesRestored().size(),
                    notif.getRewoundMessageCount());
                for (DiffEngineListener l : listeners) {
                    l.onChatRewound(notif);
                }
            } else {
                logger.warn("[ADR-0002-IDE] chat_rewound parse failed");
            }
            return true;
        }

        // 요청-응답 매칭
        if (replyTo != null) {
            CompletableFuture<Map<String, Object>> future = pendingRequests.remove(replyTo);
            if (future != null) {
                future.complete(data);
                return true;
            }
        }

        // Notification 처리 (replyTo 없거나 매칭 안됨)
        String messageType = wsMessage.getDataString("messageType");
        logger.debug("[DiffEngine] messageType={}, replyTo={}", messageType, replyTo);

        if ("diff_parse_result".equals(messageType)) {
            String modifiedCode = getStringValue(data, "modifiedCode");
            String originalCode = getStringValue(data, "originalCode");
            String filePath = getStringValue(data, "filePath");
            logger.debug("[DiffEngine] diff_parse_result: filePath={}, hasModifiedCode={}, hasOriginalCode={}",
                filePath, modifiedCode != null, originalCode != null);

            ChangeSetInfo cs = parseChangeSetFromData(data);
            if (cs != null) {
                logger.debug("[DiffEngine] ChangeSet parsed: id={}, files={}, totalHunks={}",
                    cs.getId(), cs.getFiles().size(), cs.getTotalHunks());

                if (modifiedCode != null && filePath != null) {
                    for (FileDiffInfo file : cs.getFiles()) {
                        if (filePath.equals(file.getPath())) {
                            file.setModifiedCode(modifiedCode);
                            file.setOriginalCode(originalCode);
                            logger.debug("[DiffEngine] Injected modifiedCode to FileDiffInfo: {}", filePath);
                        }
                    }
                }

                changeSets.put(cs.getId(), cs);
                for (DiffEngineListener l : listeners) {
                    l.onChangeSetParsed(cs);
                }
            } else {
                logger.warn("[DiffEngine] Failed to parse ChangeSet from data");
            }
        } else if ("apply_file_content".equals(messageType)) {
            ApplyFileContentNotification n = parseNotificationFromData(data);
            if (n != null) {
                for (DiffEngineListener l : listeners) {
                    l.onFileContentReceived(n);
                }
            }
        } else if ("conflict_detected".equals(messageType)) {
            for (DiffEngineListener l : listeners) {
                l.onConflictDetected(data);
            }
        }

        return true;
    }

    // ──────────────────────────────────────────────
    //  요청-응답 통신
    // ──────────────────────────────────────────────

    /**
     * 메시지를 전송하고 응답을 비동기로 대기한다.
     * 타임아웃(30초) 초과 시 TimeoutException으로 완료된다.
     */
    private CompletableFuture<Map<String, Object>> sendAndWait(WebSocketMessage msg) {
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        String reqId = msg.getReqId();

        // 타임아웃 스케줄링
        ScheduledFuture<?> timeout = timeoutScheduler.schedule(() -> {
            CompletableFuture<Map<String, Object>> removed = pendingRequests.remove(reqId);
            if (removed != null) {
                removed.completeExceptionally(
                    new TimeoutException("Diff engine request timeout: " + msg.getAction()));
            }
        }, REQUEST_TIMEOUT_MS, TimeUnit.MILLISECONDS);

        // 응답 수신 시 타임아웃 취소
        future.whenComplete((result, ex) -> timeout.cancel(false));

        pendingRequests.put(reqId, future);
        wsManager.sendWebSocketMessage(msg);
        return future;
    }

    /**
     * LLM 응답 원문을 파싱하여 ChangeSet을 생성한다.
     *
     * @param rawResponse LLM이 생성한 diff 원문
     * @param workspacePath 워크스페이스 루트 경로
     * @return ChangeSetInfo를 담은 CompletableFuture
     */
    public CompletableFuture<ChangeSetInfo> parse(String rawResponse, String workspacePath) {
        WebSocketMessage msg = MessageFactory.createDiffParse(rawResponse, workspacePath);
        return sendAndWait(msg).thenApply(data -> {
            ChangeSetInfo cs = parseChangeSetFromData(data);
            if (cs != null) {
                changeSets.put(cs.getId(), cs);
            }
            return cs;
        });
    }

    /**
     * 특정 Hunk에 대한 수락/거부 결정을 전송한다.
     *
     * @param fileId 대상 파일 ID
     * @param hunkId 대상 Hunk ID
     * @param action "accept" 또는 "reject"
     * @return 응답 데이터를 담은 CompletableFuture
     * @deprecated DC-603 V2 전환. {@link #decideTurn(String, String, String, String)} 사용.
     *             Runtime은 본 메서드 응답에 deprecation 표시를 포함한다 (rpc-contract §6).
     */
    @Deprecated
    public CompletableFuture<Map<String, Object>> decideHunk(String fileId, String hunkId, String action) {
        WebSocketMessage msg = MessageFactory.createHunkDecide(fileId, hunkId, action);
        return sendAndWait(msg);
    }

    /**
     * Diff Engine V2 (DC-603): 턴 단위 결정을 전송한다.
     *
     * <p>action은 rpc-contract §2.2의 enum 중 하나:</p>
     * <ul>
     *   <li>{@code "accept"} — PENDING_DECISION에서 정상 Accept</li>
     *   <li>{@code "reject"} — PENDING_DECISION에서 정상 Reject</li>
     *   <li>{@code "accept_current"} — ACCEPT_CONFLICT / RESTORE_CONFLICT 해소</li>
     *   <li>{@code "mark_resolved"} — RESTORE_CONFLICT 후 수동 정리 완료</li>
     * </ul>
     *
     * <p>응답은 turn_decide_result 페이로드 (rpc-contract §3.2). 결과 status에 따라
     * IDE는 패널을 닫거나 conflict UI로 전환한다. 별도의 turn_status notification도 따라온다.</p>
     */
    public CompletableFuture<Map<String, Object>> decideTurn(String workspaceId, String chatId, String turnId, String action) {
        WebSocketMessage msg = MessageFactory.createTurnDecide(workspaceId, chatId, turnId, action);
        return sendAndWait(msg);
    }

    /**
     * ADR-0002 — turn/ack: 사용자가 마지막 turn에서 명시 accept 클릭 시 호출.
     * 응답은 {@code turn_ack_result} (ok + status). Runtime은 idempotent로 처리한다.
     */
    public CompletableFuture<Map<String, Object>> ackTurn(String workspaceId, String chatId, String turnId) {
        WebSocketMessage msg = MessageFactory.createTurnAck(workspaceId, chatId, turnId);
        return sendAndWait(msg);
    }

    /**
     * ADR-0002 — turn/reject (Soft Reject): 마지막 turn의 변경만 디스크에서 원복하고
     * 대화/LangGraph state는 유지한다. Runtime은 code_diff ToolMessage의 content를
     * 거부 통지로 in-place 교체하여 LLM이 다음 응답에서 거부 사실을 인지하도록 한다.
     * 응답은 {@code turn_reject_result} (ok + filesRestored + toolMessagesPatched + turnFinalized).
     * chat/rewind 와 달리 broadcast notification 없음 (단일 세션 동작).
     *
     * <p>DC-976 파일 단위 undo: filePaths 미지정/빈배열 → turn 전체 soft reject (turnFinalized=true).
     * turn의 일부만 지정 → 그 파일만 복원, turn 유지 (turnFinalized=false).</p>
     *
     * @param workspaceId workspace ID
     * @param chatId chat ID
     * @param turnId turn ID
     * @param filePaths 되돌릴 파일 절대경로 목록 (optional, null/empty = 전체 turn)
     * @return 응답 (ok, filesRestored, toolMessagesPatched, turnFinalized)
     */
    public CompletableFuture<Map<String, Object>> rejectTurn(String workspaceId, String chatId, String turnId,
                                                            List<String> filePaths) {
        WebSocketMessage msg = MessageFactory.createTurnReject(workspaceId, chatId, turnId, filePaths);
        return sendAndWait(msg);
    }

    /**
     * 하위호환: filePaths 없이 호출 (전체 turn 거부).
     */
    public CompletableFuture<Map<String, Object>> rejectTurn(String workspaceId, String chatId, String turnId) {
        return rejectTurn(workspaceId, chatId, turnId, null);
    }

    /**
     * ADR-0002 — chat/list_checkpoints: shadow git의 lifecycle:post commit 목록을 조회한다.
     * 응답에서 checkpoints 배열을 파싱해 {@link CheckpointInfo} 리스트로 변환한다.
     */
    public CompletableFuture<List<CheckpointInfo>> listCheckpoints(String workspaceId, String chatId, int limit) {
        WebSocketMessage msg = MessageFactory.createChatListCheckpoints(workspaceId, chatId, limit);
        return sendAndWait(msg).thenApply(this::parseCheckpointsFromData);
    }

    /**
     * ADR-0002 — chat/rewind: target_turn_id 직전 상태로 disk + 대화 이력을 복원한다.
     * 응답은 {@code chat_rewind_result}. Runtime은 응답 직후 chat/rewound notification을
     * 같은 workspace 모든 세션에 broadcast — 호출자도 본 콜백을 받는다.
     */
    public CompletableFuture<Map<String, Object>> rewindChat(String workspaceId, String chatId, String targetTurnId) {
        WebSocketMessage msg = MessageFactory.createChatRewind(workspaceId, chatId, targetTurnId);
        return sendAndWait(msg);
    }

    /**
     * ChangeSet을 워크스페이스에 적용한다.
     *
     * @param changeSetId 적용할 ChangeSet ID
     * @param workspacePath 워크스페이스 루트 경로
     * @return 응답 데이터를 담은 CompletableFuture
     */
    public CompletableFuture<Map<String, Object>> apply(String changeSetId, String workspacePath) {
        WebSocketMessage msg = MessageFactory.createChangesetApply(changeSetId, workspacePath);
        return sendAndWait(msg);
    }

    // ──────────────────────────────────────────────
    //  ChangeSet 캐시
    // ──────────────────────────────────────────────

    public ChangeSetInfo getChangeSet(String id) {
        return changeSets.get(id);
    }

    public void updateChangeSet(ChangeSetInfo cs) {
        if (cs != null && cs.getId() != null) {
            changeSets.put(cs.getId(), cs);
        }
    }

    public void clearCache() {
        changeSets.clear();
    }

    // ──────────────────────────────────────────────
    //  리스너 관리
    // ──────────────────────────────────────────────

    public void addListener(DiffEngineListener listener) {
        listeners.add(listener);
    }

    public void removeListener(DiffEngineListener listener) {
        listeners.remove(listener);
    }

    // ──────────────────────────────────────────────
    //  리소스 정리
    // ──────────────────────────────────────────────

    public void dispose() {
        timeoutScheduler.shutdownNow();
        for (CompletableFuture<Map<String, Object>> f : pendingRequests.values()) {
            f.completeExceptionally(new RuntimeException("DiffEngineClient disposed"));
        }
        pendingRequests.clear();
        changeSets.clear();
        listeners.clear();
    }

    // ──────────────────────────────────────────────
    //  Map → 모델 파싱
    // ──────────────────────────────────────────────

    @SuppressWarnings("unchecked")
    private ChangeSetInfo parseChangeSetFromData(Map<String, Object> data) {
        try {
            Object csObj = data.get("changeSet");
            if (csObj == null) {
                csObj = data;
            }
            if (!(csObj instanceof Map)) {
                return null;
            }
            Map<String, Object> csMap = (Map<String, Object>) csObj;

            ChangeSetInfo cs = new ChangeSetInfo();
            cs.setId(getStringValue(csMap, "id"));
            cs.setTimestamp(getStringValue(csMap, "timestamp"));
            cs.setTotalHunks(getIntValue(csMap, "totalHunks"));
            cs.setPendingHunks(getIntValue(csMap, "pendingHunks"));

            Object filesObj = csMap.get("files");
            if (filesObj instanceof List) {
                List<Object> filesList = (List<Object>) filesObj;
                for (Object fileObj : filesList) {
                    if (fileObj instanceof Map) {
                        cs.getFiles().add(parseFileDiffInfo((Map<String, Object>) fileObj));
                    }
                }
            }
            return cs;
        } catch (Exception e) {
            logger.error("Failed to parse ChangeSet", e);
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private FileDiffInfo parseFileDiffInfo(Map<String, Object> map) {
        FileDiffInfo file = new FileDiffInfo();
        file.setId(getStringValue(map, "id"));
        file.setOldPath(getStringValue(map, "oldPath"));
        file.setNewPath(getStringValue(map, "newPath"));
        file.setPath(getStringValue(map, "path"));
        file.setOperation(getStringValue(map, "operation"));

        Object hunksObj = map.get("hunks");
        if (hunksObj instanceof List) {
            List<Object> hunksList = (List<Object>) hunksObj;
            for (Object hunkObj : hunksList) {
                if (hunkObj instanceof Map) {
                    file.getHunks().add(parseHunkInfo((Map<String, Object>) hunkObj));
                }
            }
        }
        return file;
    }

    @SuppressWarnings("unchecked")
    private HunkInfo parseHunkInfo(Map<String, Object> map) {
        HunkInfo hunk = new HunkInfo();
        hunk.setId(getStringValue(map, "id"));
        hunk.setStatus(getStringValue(map, "status"));

        Object headerObj = map.get("header");
        if (headerObj instanceof Map) {
            hunk.setHeader(parseHunkHeaderInfo((Map<String, Object>) headerObj));
        }

        Object changesObj = map.get("changes");
        if (changesObj instanceof List) {
            List<Object> changesList = (List<Object>) changesObj;
            for (Object changeObj : changesList) {
                if (changeObj instanceof Map) {
                    hunk.getChanges().add(parseChangeInfo((Map<String, Object>) changeObj));
                }
            }
        }
        return hunk;
    }

    private HunkHeaderInfo parseHunkHeaderInfo(Map<String, Object> map) {
        HunkHeaderInfo header = new HunkHeaderInfo();
        header.setOldStart(getIntValue(map, "oldStart"));
        header.setOldCount(getIntValue(map, "oldCount"));
        header.setNewStart(getIntValue(map, "newStart"));
        header.setNewCount(getIntValue(map, "newCount"));
        header.setSectionHeader(getStringValue(map, "sectionHeader"));
        return header;
    }

    private ChangeInfo parseChangeInfo(Map<String, Object> map) {
        ChangeInfo change = new ChangeInfo();
        change.setType(getStringValue(map, "type"));
        change.setContent(getStringValue(map, "content"));

        Object oldLine = map.get("oldLineNumber");
        if (oldLine instanceof Number) {
            change.setOldLineNumber(((Number) oldLine).intValue());
        }

        Object newLine = map.get("newLineNumber");
        if (newLine instanceof Number) {
            change.setNewLineNumber(((Number) newLine).intValue());
        }

        return change;
    }

    /**
     * Diff Engine V2 (DC-603): turn_changes / turn_status 페이로드를 TurnReview로 파싱.
     * 페이로드 스펙은 rpc-contract §3.1 (turn_changes) / §3.3 (turn_status) 참조.
     */
    @SuppressWarnings("unchecked")
    private TurnReview parseTurnReviewFromData(Map<String, Object> data) {
        if (data == null) return null;
        try {
            TurnReview review = new TurnReview();
            review.setWorkspaceId(getStringValue(data, "workspaceId"));
            review.setChatId(getStringValue(data, "chatId"));
            review.setTurnId(getStringValue(data, "turnId"));
            // DC-1072: 채팅 턴 앵커. envelope streamId(setStreamId)와 달리 payload에서 온다.
            review.setChatTurnId(getStringValue(data, "chatTurnId"));
            review.setStatus(getStringValue(data, "status"));
            review.setCommitSha(getStringValue(data, "commitSha"));
            review.setResolution(getStringValue(data, "resolution"));
            Object isFinalizedObj = data.get("isFinalized");
            if (isFinalizedObj instanceof Boolean) {
                review.setFinalized((Boolean) isFinalizedObj);
            } else if (isFinalizedObj != null) {
                review.setFinalized(Boolean.parseBoolean(isFinalizedObj.toString()));
            }
            review.setDecisionCount(getIntValue(data, "decisionCount"));

            Object summaryObj = data.get("summary");
            if (summaryObj instanceof Map) {
                Map<String, Object> summary = (Map<String, Object>) summaryObj;
                review.setTotalFiles(getIntValue(summary, "files"));
                review.setTotalAdditions(getIntValue(summary, "additions"));
                review.setTotalDeletions(getIntValue(summary, "deletions"));
            }

            Object filesObj = data.get("files");
            if (filesObj instanceof List) {
                List<Object> filesList = (List<Object>) filesObj;
                for (Object fileObj : filesList) {
                    if (fileObj instanceof Map) {
                        review.getFiles().add(parseTurnFileChange((Map<String, Object>) fileObj));
                    }
                }
            }

            // conflicts는 turn_decide_result에 동봉되지만 TurnReview로 변환할 때는
            // 각 conflict의 path를 매칭해 files[i].conflictReason에 주입한다.
            Object conflictsObj = data.get("conflicts");
            if (conflictsObj instanceof List) {
                List<Object> conflicts = (List<Object>) conflictsObj;
                for (Object cObj : conflicts) {
                    if (!(cObj instanceof Map)) continue;
                    Map<String, Object> c = (Map<String, Object>) cObj;
                    String path = getStringValue(c, "path");
                    String reason = getStringValue(c, "reason");
                    if (path == null) continue;
                    for (TurnFileChange f : review.getFiles()) {
                        if (path.equals(f.getPath())) {
                            f.setConflictReason(reason);
                            break;
                        }
                    }
                }
            }

            Object actionsObj = data.get("actions");
            if (actionsObj instanceof List) {
                for (Object a : (List<Object>) actionsObj) {
                    if (a != null) review.getActions().add(String.valueOf(a));
                }
            }
            // turn_decide_result에서는 actions 대신 allowedActions가 올 수 있다 (rpc-contract §3.2 conflict 응답).
            Object allowedActionsObj = data.get("allowedActions");
            if (allowedActionsObj instanceof List) {
                for (Object a : (List<Object>) allowedActionsObj) {
                    if (a != null) review.getActions().add(String.valueOf(a));
                }
            }

            // ADR-037: verification 필드 파싱 (하위호환: 필드 없거나 null이면 무시)
            Object verificationObj = data.get("verification");
            if (verificationObj instanceof Map) {
                Map<String, Object> verMap = (Map<String, Object>) verificationObj;
                TurnReview.VerificationInfo verInfo = new TurnReview.VerificationInfo();
                verInfo.setStatus(getStringValue(verMap, "status"));
                verInfo.setReason(getStringValue(verMap, "reason"));
                verInfo.setBasis(getStringValue(verMap, "basis"));
                Object commandsObj = verMap.get("commands");
                if (commandsObj instanceof List) {
                    java.util.List<String> commandsList = new ArrayList<>();
                    for (Object cmd : (List<Object>) commandsObj) {
                        if (cmd != null) commandsList.add(String.valueOf(cmd));
                    }
                    verInfo.setCommands(commandsList);
                }
                review.setVerification(verInfo);
            }

            // turnId가 없으면 의미 있는 review가 아님 → null로 무시
            if (review.getTurnId() == null) {
                return null;
            }
            return review;
        } catch (Exception e) {
            logger.error("Failed to parse TurnReview", e);
            return null;
        }
    }

    private TurnFileChange parseTurnFileChange(Map<String, Object> map) {
        TurnFileChange file = new TurnFileChange();
        file.setPath(getStringValue(map, "path"));
        file.setOperation(getStringValue(map, "operation"));
        file.setAdditions(getIntValue(map, "additions"));
        file.setDeletions(getIntValue(map, "deletions"));
        file.setDiffText(getStringValue(map, "diffText"));
        file.setConflictReason(getStringValue(map, "conflictReason"));
        file.setOriginalContent(getStringValue(map, "originalContent"));
        Object truncated = map.get("originalTruncated");
        if (truncated instanceof Boolean) {
            file.setOriginalTruncated((Boolean) truncated);
        } else if (truncated != null) {
            file.setOriginalTruncated(Boolean.parseBoolean(truncated.toString()));
        }
        Object openable = map.get("openable");
        if (openable instanceof Boolean) {
            file.setOpenable((Boolean) openable);
        } else if (openable != null) {
            file.setOpenable(Boolean.parseBoolean(openable.toString()));
        } else {
            // 기본값: 명시 안 됐으면 열 수 있다고 가정 (text file 가정)
            file.setOpenable(true);
        }
        return file;
    }

    private ApplyFileContentNotification parseNotificationFromData(Map<String, Object> data) {
        try {
            ApplyFileContentNotification notification = new ApplyFileContentNotification();
            notification.setFilePath(getStringValue(data, "filePath"));
            notification.setPatchedContent(getStringValue(data, "patchedContent"));
            notification.setOperation(getStringValue(data, "operation"));
            return notification;
        } catch (Exception e) {
            logger.error("Failed to parse ApplyFileContentNotification", e);
            return null;
        }
    }

    /**
     * ADR-0002 — chat/rewound notification payload parsing.
     */
    @SuppressWarnings("unchecked")
    private ChatRewoundNotification parseChatRewoundFromData(Map<String, Object> data) {
        if (data == null) return null;
        try {
            ChatRewoundNotification notif = new ChatRewoundNotification();
            notif.setWorkspaceId(getStringValue(data, "workspaceId"));
            notif.setChatId(getStringValue(data, "chatId"));
            notif.setTargetTurnId(getStringValue(data, "targetTurnId"));
            notif.setShadowCommit(getStringValue(data, "shadowCommit"));
            notif.setRewoundMessageCount(getIntValue(data, "rewoundMessageCount"));
            notif.setTs(getStringValue(data, "ts"));
            Object filesObj = data.get("filesRestored");
            if (filesObj instanceof List) {
                List<String> files = new ArrayList<>();
                for (Object o : (List<Object>) filesObj) {
                    if (o != null) files.add(String.valueOf(o));
                }
                notif.setFilesRestored(files);
            }
            return notif;
        } catch (Exception e) {
            logger.error("Failed to parse ChatRewoundNotification", e);
            return null;
        }
    }

    /**
     * ADR-0002 — chat/list_checkpoints 응답의 checkpoints 배열 파싱.
     */
    @SuppressWarnings("unchecked")
    private List<CheckpointInfo> parseCheckpointsFromData(Map<String, Object> data) {
        List<CheckpointInfo> result = new ArrayList<>();
        if (data == null) return result;
        Object cpsObj = data.get("checkpoints");
        if (!(cpsObj instanceof List)) return result;
        for (Object o : (List<Object>) cpsObj) {
            if (!(o instanceof Map)) continue;
            Map<String, Object> m = (Map<String, Object>) o;
            CheckpointInfo cp = new CheckpointInfo();
            cp.setTurnId(getStringValue(m, "turnId"));
            cp.setShadowCommitPre(getStringValue(m, "shadowCommitPre"));
            cp.setShadowCommitPost(getStringValue(m, "shadowCommitPost"));
            cp.setTs(getStringValue(m, "ts"));
            cp.setUserMessagePreview(getStringValue(m, "userMessagePreview"));
            result.add(cp);
        }
        return result;
    }

    // ──────────────────────────────────────────────
    //  유틸
    // ──────────────────────────────────────────────

    private String getStringValue(Map<String, Object> map, String key) {
        Object val = map.get(key);
        return val != null ? String.valueOf(val) : null;
    }

    private int getIntValue(Map<String, Object> map, String key) {
        Object val = map.get(key);
        if (val instanceof Number) {
            return ((Number) val).intValue();
        }
        if (val instanceof String) {
            try {
                return Integer.parseInt((String) val);
            } catch (NumberFormatException e) {
                return 0;
            }
        }
        return 0;
    }
}
