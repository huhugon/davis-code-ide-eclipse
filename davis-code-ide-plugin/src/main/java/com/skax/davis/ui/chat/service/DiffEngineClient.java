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

import com.skax.davis.ui.chat.protocol.MessageFactory;
import com.skax.davis.ui.chat.protocol.MessageKind;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.diff.model.ApplyFileContentNotification;
import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;
import com.skax.davis.ui.diff.model.HunkHeaderInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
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
            // [TIMING] T1: diff_parse_result 소켓 수신
            long t1 = System.currentTimeMillis();
            long t0ref = DiffController.getTimingSendMs();
            System.out.println("[TIMING] T1 diff_parse_result +" + (t1 - t0ref) + "ms");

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
     */
    public CompletableFuture<Map<String, Object>> decideHunk(String fileId, String hunkId, String action) {
        WebSocketMessage msg = MessageFactory.createHunkDecide(fileId, hunkId, action);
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
