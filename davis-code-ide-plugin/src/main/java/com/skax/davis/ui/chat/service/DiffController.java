package com.skax.davis.ui.chat.service;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.jface.text.DocumentEvent;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.IDocumentListener;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.texteditor.ITextEditor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.skax.davis.ui.chat.editor.DiffEditorManager;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.chat.service.merge.DiffMergeEngine;
import com.skax.davis.ui.chat.service.merge.MergeResult;
import com.skax.davis.ui.chat.service.merge.MergeStatus;
import com.skax.davis.ui.diff.model.ApplyFileContentNotification;
import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.preference.DavisPreferenceUtil;
import com.skax.davis.util.DiffUtil;
import com.skax.davis.ui.chat.view.function.FileInfo;

/**
 * Diff Engine의 전체 흐름을 오케스트레이션하는 컨트롤러.
 *
 * LLM 응답(code_diff)을 수신하면 DiffEngineClient를 통해 파싱하고,
 * 자동 적용 모드이면 순차적으로 파일에 반영하며,
 * 수동 모드이면 chatview.js에 Diff 패널을 렌더링한다.
 */
public class DiffController implements DiffEngineListener {

    private static final Logger logger = LoggerFactory.getLogger(DiffController.class);

    private final DiffEngineClient client;
    private final Browser browser;  // chatview.js 호출용
    // IDocumentUndoListener(Undo만 감지)로 변경 여지 있음..20260403
    private final Map<String, IDocumentListener> documentListeners = new HashMap<>();
    private volatile boolean suppressDocumentListener = false;  // document.set() 중 listener 억제
    private static volatile long timingSendMs = 0;  // [TIMING] T0 기준 시각
    private String activeChangeSetId;
    private String activeWorkspacePath;
    private DiffEditorManager editorManager;
    private ChangeSetInfo mergedChangeSet;  // 여러 ChangeSet 알림을 누적 병합

    // DCI-667: 누적 병합 엔진 및 스트리밍 상태
    private final DiffMergeEngine mergeEngine = new DiffMergeEngine();
    private volatile boolean isStreaming = false;

    // ──────────────────────────────────────────────
    //  내부 클래스
    // ──────────────────────────────────────────────

    // ──────────────────────────────────────────────
    //  생성자
    // ──────────────────────────────────────────────

    public DiffController(ChatWebSocketManager wsManager, Browser browser) {
        this.client = new DiffEngineClient(wsManager);
        this.browser = browser;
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
    //  [TIMING] 메시지 전송 시각 공유
    // ──────────────────────────────────────────────

    public static void setTimingSendMs(long ms) { timingSendMs = ms; }
    public static long getTimingSendMs() { return timingSendMs; }

    // ──────────────────────────────────────────────
    //  LLM 응답 처리 진입점
    // ──────────────────────────────────────────────

    /**
     * code_diff 메시지 수신 시 호출되는 진입점.
     * Runtime에 파싱을 요청하고 결과에 따라 자동 적용 또는 Diff 패널 표시.
     *
     * @param rawDiff LLM이 생성한 diff 원문
     * @param workspacePath 워크스페이스 루트 경로
     */
    public void handleLLMResponse(String rawDiff, String workspacePath) {
        this.activeWorkspacePath = workspacePath;
        client.parse(rawDiff, workspacePath).thenAccept(changeSet -> {
            if (changeSet == null) {
                throw new RuntimeException("Failed to parse ChangeSet");
            }
            activeChangeSetId = changeSet.getId();
            boolean autoApply = DavisPreferenceUtil.isDiffAutoApply();

            // DiffEditorManager 초기화
            this.editorManager = new DiffEditorManager(changeSet, false);
            this.editorManager.setManagerCallback(new DiffEditorManager.EditorManagerCallback() {
                @Override
                public void onHunkDecided(String fileId, String hunkId, String action) {
                    // Runtime에 hunk_decide 전송
                    client.decideHunk(fileId, hunkId, action);
                    // 채팅 패널 hunk 상태 갱신
                    updateChatPanelStatus(fileId, hunkId, action);
                    // 해당 파일의 pending hunk가 0이면 저장 + 채팅 비활성화 + 전체 완료 체크
                    if (!hasPendingHunksForFile(fileId)) {
                        saveEditorOnly(fileId);
                        // 에디터 hunk 버튼으로 결정 → 채팅 ✓/✗ 양쪽 다 비활성
                        updateChatPanelFileStatus(fileId, "disabled");
                        checkAllFilesDecided();
                    }
                }
                @Override
                public void onFileDecided(String fileId, String action) {
                    updateChatPanelFileStatus(fileId, action);
                }
                @Override
                public void onAllDecided() {
                    // checkAllFilesDecided()에서 처리 (DiffEditorManager에서는 더 이상 호출하지 않음)
                }
                @Override
                public void onFileAcceptRequested(String fileId) {
                    handleFileAccept(fileId, "disabled");
                }
                @Override
                public void onFileRejectRequested(String fileId) {
                    handleFileReject(fileId, "disabled");
                }
            });

            showDiffPanel(changeSet);

            // 모든 파일 에디터 열기 + 부착
            for (FileDiffInfo f : changeSet.getFiles()) {
                openFileInEditor(f.getId());
            }

            // autoApply: STREAM_END에서 일괄 적용하므로 여기서는 스킵
            // (매 ChangeSet마다 즉시 Accept하면 후속 ChangeSet 도착 시 깜빡임 + 마지막만 남음)
        }).exceptionally(ex -> {
            logger.warn("Diff Engine parse failed: {}", ex.getMessage());
            return null;
        });
    }


    // ──────────────────────────────────────────────
    //  Diff 패널 렌더링
    // ──────────────────────────────────────────────

    /**
     * chatview.js에 Diff 패널 렌더링을 요청한다.
     */
    private void showDiffPanel(ChangeSetInfo changeSet) {
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    String json = serializeChangeSetToJson(changeSet);
                    String escaped = json.replace("\\", "\\\\")
                        .replace("'", "\\'")
                        .replace("\n", "\\n")
                        .replace("\r", "\\r");
                    browser.execute("renderDiffPanel('" + escaped + "')");
                    registerDocumentListeners(changeSet);
                } catch (Exception e) {
                    logger.error("Failed to show diff panel: {}", e.getMessage());
                }
            }
        });
    }

    // ──────────────────────────────────────────────
    //  JSON 직렬화
    // ──────────────────────────────────────────────

    /**
     * ChangeSetInfo를 JSON 문자열로 변환한다.
     * Jackson ObjectMapper 사용.
     */
    private String serializeChangeSetToJson(ChangeSetInfo cs) {
        try {
            ObjectMapper mapper = new ObjectMapper();
            return mapper.writeValueAsString(cs);
        } catch (Exception e) {
            logger.error("Failed to serialize ChangeSet", e);
            return "{}";
        }
    }

    // ──────────────────────────────────────────────
    //  에디터 열기
    // ──────────────────────────────────────────────

    private void openInEditor(IFile file) {
        try {
            IWorkbenchPage page = PlatformUI.getWorkbench()
                .getActiveWorkbenchWindow().getActivePage();
            if (page != null && file != null && file.exists()) {
                IDE.openEditor(page, file);
            }
        } catch (Exception e) {
            logger.error("Failed to open editor: {}", e.getMessage());
        }
    }

    // ──────────────────────────────────────────────
    //  파일 에디터 열기 + DiffEditorManager 부착
    // ──────────────────────────────────────────────

    /**
     * 지정된 파일을 에디터에 열고 DiffEditorManager를 부착한다.
     *
     * @param fileId 대상 파일 ID
     */
    public void openFileInEditor(String fileId) {
        logger.debug("[DiffCtrl] openFileInEditor: fileId={}, editorManager={}", fileId, editorManager != null);
        if (editorManager == null) return;

        // 이미 부착된 파일이면 에디터 활성화만 (document.set 재실행 방지)
        if (editorManager.isAttached(fileId)) {
            Display.getDefault().asyncExec(new Runnable() {
                @Override
                public void run() {
                    try {
                        FileDiffInfo fd = findFileInMergedChangeSet(fileId);
                        if (fd == null) return;
                        FileInfo fi = DiffUtil.getFileInfoFromResourcePath(fd.getPath());
                        if (fi != null && fi.file != null) {
                            IWorkbenchPage page = PlatformUI.getWorkbench()
                                .getActiveWorkbenchWindow().getActivePage();
                            if (page != null) {
                                IDE.openEditor(page, fi.file);
                            }
                        }
                    } catch (Exception e) {
                        logger.error("Failed to activate editor: {}", e.getMessage());
                    }
                }
            });
            return;
        }

        // mergedChangeSet에서 먼저 찾고, 없으면 client 캐시에서 검색
        FileDiffInfo fileDiff = null;
        if (mergedChangeSet != null) {
            for (FileDiffInfo f : mergedChangeSet.getFiles()) {
                if (fileId.equals(f.getId())) {
                    fileDiff = f;
                    break;
                }
            }
        }
        if (fileDiff == null) {
            ChangeSetInfo cs = client.getChangeSet(activeChangeSetId);
            if (cs == null) return;
            for (FileDiffInfo f : cs.getFiles()) {
                if (fileId.equals(f.getId())) {
                    fileDiff = f;
                    break;
                }
            }
        }
        if (fileDiff == null) return;

        final FileDiffInfo finalFileDiff = fileDiff;

        // 파일 삭제 패턴 감지: delete 라인만 있고 insert 라인 없음
        // → 에디터에 열지 않음 (채팅 패널에만 표시, Accept 시 IFile.delete)
        if ("delete".equals(finalFileDiff.getOperation())) {
            logger.debug("Skipping editor open for delete-only file: {}", finalFileDiff.getPath());
            return;
        }

        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    String filePath = finalFileDiff.getPath();
                    FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(filePath);

                    // 신규 파일: 워크스페이스에 파일이 없으면 생성
                    if (fileInfo == null || fileInfo.file == null || !fileInfo.file.exists()) {
                        org.eclipse.core.resources.IFile newFile = DiffUtil.getVirtualFileReference(filePath);
                        if (newFile == null) {
                            logger.warn("Cannot create virtual file reference for: {}", filePath);
                            return;
                        }
                        if (!newFile.exists()) {
                            // 부모 폴더 생성
                            org.eclipse.core.resources.IContainer parent = newFile.getParent();
                            createParentFolders(parent);
                            // 빈 파일 생성
                            newFile.create(new java.io.ByteArrayInputStream(new byte[0]), true, null);
                            logger.debug("Created new file: {}", filePath);
                        }
                        fileInfo = new FileInfo(newFile, "", null);
                    }

                    IWorkbenchPage page = PlatformUI.getWorkbench()
                        .getActiveWorkbenchWindow().getActivePage();
                    if (page != null && fileInfo.file != null) {
                        IEditorPart editorPart = IDE.openEditor(page, fileInfo.file);
                        if (editorPart instanceof ITextEditor) {
                            // modifiedCode가 있으면 IDocument에 직접 적용 (IFile 리소스 변경 없이)
                            String modifiedCode = finalFileDiff.getModifiedCode();
                            if (modifiedCode != null) {
                                ITextEditor textEditor = (ITextEditor) editorPart;
                                IDocument document = textEditor.getDocumentProvider()
                                    .getDocument(textEditor.getEditorInput());
                                if (document != null) {
                                    suppressDocumentListener = true;
                                    try {
                                        document.set(modifiedCode);
                                    } finally {
                                        suppressDocumentListener = false;
                                    }
                                    logger.debug("Applied modifiedCode to IDocument: {}", filePath);
                                }
                            }
                            editorManager.attachToEditor((ITextEditor) editorPart, finalFileDiff);
                        }
                    }
                } catch (Exception e) {
                    logger.error("Failed to open file in editor: {}", e.getMessage());
                }
            }
        });
    }

    /**
     * IContainer의 부모 폴더를 재귀적으로 생성한다 (신규 파일 생성 시 사용).
     */
    private void createParentFolders(org.eclipse.core.resources.IContainer container)
            throws org.eclipse.core.runtime.CoreException {
        if (container == null || container.exists()) return;
        if (!(container instanceof org.eclipse.core.resources.IFolder)) return;
        createParentFolders(container.getParent());
        ((org.eclipse.core.resources.IFolder) container).create(true, true, null);
    }

    /**
     * Runtime이 operation을 보내지 않은 경우, 파일 데이터로 operation을 추론한다.
     * ChangeSet 최초 수신 시 한번만 호출되며, 결과는 fileDiff.setOperation()으로 저장된다.
     */
    private String inferOperation(FileDiffInfo fileDiff) {
        // 1) originalCode가 null/empty → 신규 파일 (원본이 없으면 create)
        String original = fileDiff.getOriginalCode();
        if (original == null || original.isEmpty()) {
            return "create";
        }

        // 2) originalCode가 있고, hunk에 delete만 있고 insert 없음 + modifiedCode가 빈 문자열 → 파일 삭제
        //    modifiedCode에 내용이 있으면 코드 일부 삭제(modify)이지 파일 삭제가 아님
        if (fileDiff.getHunks() != null && !fileDiff.getHunks().isEmpty()) {
            boolean hasDelete = false;
            boolean hasInsert = false;
            for (HunkInfo hunk : fileDiff.getHunks()) {
                for (ChangeInfo change : hunk.getChanges()) {
                    if ("delete".equals(change.getType())) hasDelete = true;
                    if ("insert".equals(change.getType())) hasInsert = true;
                }
            }
            if (hasDelete && !hasInsert) {
                String modified = fileDiff.getModifiedCode();
                if (modified == null || modified.isEmpty()) {
                    return "delete";
                }
            }
        }

        // 3) 기본: 수정
        return "modify";
    }

    /**
     * delete 파일 Accept 시 또는 create 파일 Reject 시: 에디터 닫기 + 파일 삭제.
     */
    private void deleteFileAndCloseEditor(FileDiffInfo fileDiff) {
        try {
            String filePath = fileDiff.getPath();
            FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(filePath);
            if (fileInfo != null && fileInfo.file != null && fileInfo.file.exists()) {
                // 에디터가 열려 있으면 닫기
                IWorkbenchPage page = PlatformUI.getWorkbench()
                    .getActiveWorkbenchWindow().getActivePage();
                if (page != null) {
                    org.eclipse.ui.IEditorReference[] editorRefs = page.getEditorReferences();
                    for (org.eclipse.ui.IEditorReference ref : editorRefs) {
                        IEditorPart editor = ref.getEditor(false);
                        if (editor != null) {
                            org.eclipse.ui.IEditorInput input = editor.getEditorInput();
                            if (input instanceof org.eclipse.ui.IFileEditorInput) {
                                org.eclipse.core.resources.IFile editorFile =
                                    ((org.eclipse.ui.IFileEditorInput) input).getFile();
                                if (fileInfo.file.equals(editorFile)) {
                                    page.closeEditor(editor, false);
                                    break;
                                }
                            }
                        }
                    }
                }
                // 파일 삭제
                fileInfo.file.delete(true, null);
                logger.debug("Deleted file: {}", filePath);
            }
        } catch (Exception e) {
            logger.error("Failed to delete file: {}", e.getMessage());
        }
    }

    // ──────────────────────────────────────────────
    //  파일 전체 Accept / Reject
    // ──────────────────────────────────────────────

    /**
     * 파일의 모든 Hunk를 일괄 Accept 처리한다.
     *
     * @param fileId 대상 파일 ID
     */
    /**
     * 파일 Accept. chatPanelStatus로 채팅 패널 표시를 제어한다.
     * @param chatPanelStatus "accept" (채팅 ✓ 클릭) 또는 "disabled" (에디터/navBar 결정)
     */
    public void handleFileAccept(String fileId, String chatPanelStatus) {
        System.out.println("[임시..이관국] handleFileAccept: fileId=" + fileId + ", chatPanelStatus=" + chatPanelStatus);
        if (editorManager == null) return;

        // 파일 삭제 패턴 (delete≥1, insert=0) → 파일 삭제 + 에디터 닫기
        FileDiffInfo fileDiff = findFileInMergedChangeSet(fileId);
        if (fileDiff != null && "delete".equals(fileDiff.getOperation())) {
            markAllHunksStatus(fileId, "accepted");
            deleteFileAndCloseEditor(fileDiff);
            updateChatPanelFileStatus(fileId, chatPanelStatus);
            checkAllFilesDecided();
            return;
        }

        if (!editorManager.isAttached(fileId)) {
            markAllHunksStatus(fileId, "accepted");
            suppressDocumentListener = true;
            try {
                saveModifiedCodeToFile(fileId);
            } finally {
                suppressDocumentListener = false;
            }
        } else {
            suppressDocumentListener = true;
            try {
                editorManager.handleFileAccept(fileId);
                saveEditorOnly(fileId);
            } finally {
                suppressDocumentListener = false;
            }
            markAllHunksStatus(fileId, "accepted");
        }
        updateChatPanelFileStatus(fileId, chatPanelStatus);
        checkAllFilesDecided();
    }

    /** 채팅 ✓ 클릭용 (하위 호환) */
    public void handleFileAccept(String fileId) {
        handleFileAccept(fileId, "accept");
    }

    /**
     * 파일의 모든 Hunk를 일괄 Reject 처리한다.
     *
     * @param fileId 대상 파일 ID
     */
    /**
     * 파일 Reject. chatPanelStatus로 채팅 패널 표시를 제어한다.
     * @param chatPanelStatus "reject" (채팅 ✗ 클릭) 또는 "disabled" (에디터/navBar 결정)
     */
    public void handleFileReject(String fileId, String chatPanelStatus) {
        if (editorManager == null) return;

        // 신규 파일(create) Reject → 파일 삭제 + 에디터 닫기
        FileDiffInfo fileDiff = findFileInMergedChangeSet(fileId);
        if (fileDiff != null && "create".equals(fileDiff.getOperation())) {
            markAllPendingHunksStatus(fileId, "rejected");
            if (editorManager.isAttached(fileId)) {
                editorManager.detachByFileId(fileId);
            }
            deleteFileAndCloseEditor(fileDiff);
            updateChatPanelFileStatus(fileId, chatPanelStatus);
            checkAllFilesDecided();
            return;
        }

        if (!editorManager.isAttached(fileId)) {
            // 에디터에 아직 안 열린 파일: modifiedCode 미적용 상태이므로 파일 변경 불필요
        } else {
            suppressDocumentListener = true;
            try {
                editorManager.rejectPendingHunksAndReattach(fileId);
                saveEditorOnly(fileId);
            } finally {
                suppressDocumentListener = false;
            }
        }
        markAllPendingHunksStatus(fileId, "rejected");
        updateChatPanelFileStatus(fileId, chatPanelStatus);
        checkAllFilesDecided();
    }

    /** 채팅 ✗ 클릭용 (하위 호환) */
    public void handleFileReject(String fileId) {
        handleFileReject(fileId, "reject");
    }

    // ──────────────────────────────────────────────
    //  파일 저장 + 에디터 시각 정리 헬퍼
    // ──────────────────────────────────────────────

    /**
     * 에디터의 IDocument 내용을 IFile로 저장(dirty 제거)하고 Diff 시각화를 해제한다.
     */
    /**
     * 에디터를 통해 파일 저장 (dirty 제거) + Diff 시각화 전체 해제.
     * Reject 시 사용.
     */
    private void saveEditorAndDetach(String fileId) {
        saveEditorOnly(fileId);
        if (editorManager != null) {
            editorManager.detachByFileId(fileId);
        }
    }

    /**
     * 에디터를 통해 파일 저장만 수행 (dirty 제거). Diff 시각화는 유지.
     * Accept 시 사용 — 배경 음영을 남겨두고 저장만.
     */
    private void saveEditorOnly(String fileId) {
        FileDiffInfo fileDiff = findFileInMergedChangeSet(fileId);
        if (fileDiff == null) return;

        try {
            FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(fileDiff.getPath());
            if (fileInfo != null && fileInfo.editor != null && fileInfo.editor.isDirty()) {
                fileInfo.editor.doSave(null);
                logger.debug("[DiffCtrl] Saved editor: {}", fileDiff.getPath());
            }
        } catch (Exception e) {
            logger.error("[DiffCtrl] Failed to save editor {}: {}", fileDiff.getPath(), e.getMessage());
        }
    }

    /**
     * 에디터에 열리지 않은 파일의 modifiedCode를 IFile에 직접 저장한다.
     * IDocument를 거치지 않으므로 dirty가 발생하지 않는다.
     */
    private void saveModifiedCodeToFile(String fileId) {
        FileDiffInfo fileDiff = findFileInMergedChangeSet(fileId);
        if (fileDiff == null) return;

        String modifiedCode = fileDiff.getModifiedCode();
        if (modifiedCode == null) return;

        try {
            String operation = fileDiff.getOperation();
            if ("create".equals(operation)) {
                IFile file = DiffUtil.createFileForDiff(fileDiff.getPath());
                if (file != null) {
                    ByteArrayInputStream stream = new ByteArrayInputStream(
                        modifiedCode.getBytes(StandardCharsets.UTF_8));
                    if (file.exists()) {
                        file.setContents(stream, true, true, null);
                    } else {
                        file.create(stream, true, null);
                    }
                }
            } else if (!"delete".equals(operation)) {
                FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(fileDiff.getPath());
                if (fileInfo != null && fileInfo.file != null) {
                    ByteArrayInputStream stream = new ByteArrayInputStream(
                        modifiedCode.getBytes(StandardCharsets.UTF_8));
                    fileInfo.file.setContents(stream, true, true, null);
                }
            }
            logger.debug("[DiffCtrl] Saved modifiedCode to file: {}", fileDiff.getPath());
        } catch (Exception e) {
            logger.error("[DiffCtrl] Failed to save modifiedCode for {}: {}", fileDiff.getPath(), e.getMessage());
        }
    }

    /**
     * mergedChangeSet에서 fileId로 FileDiffInfo를 찾는다.
     */
    private FileDiffInfo findFileInMergedChangeSet(String fileId) {
        if (mergedChangeSet == null) return null;
        for (FileDiffInfo f : mergedChangeSet.getFiles()) {
            if (fileId.equals(f.getId())) return f;
        }
        return null;
    }

    /**
     * 특정 파일의 모든 hunk 상태를 일괄 변경한다.
     */
    private boolean hasPendingHunksForFile(String fileId) {
        if (mergedChangeSet == null) return false;
        for (FileDiffInfo f : mergedChangeSet.getFiles()) {
            if (fileId.equals(f.getId())) {
                for (HunkInfo h : f.getHunks()) {
                    if ("pending".equals(h.getStatus())) return true;
                }
                return false;
            }
        }
        return false;
    }

    private void markAllHunksStatus(String fileId, String status) {
        if (mergedChangeSet == null) return;
        for (FileDiffInfo f : mergedChangeSet.getFiles()) {
            if (fileId.equals(f.getId())) {
                for (HunkInfo h : f.getHunks()) {
                    h.setStatus(status);
                }
                break;
            }
        }
    }

    private void markAllPendingHunksStatus(String fileId, String status) {
        if (mergedChangeSet == null) return;
        for (FileDiffInfo f : mergedChangeSet.getFiles()) {
            if (fileId.equals(f.getId())) {
                for (HunkInfo hunk : f.getHunks()) {
                    if ("pending".equals(hunk.getStatus())) {
                        hunk.setStatus(status);
                    }
                }
                break;
            }
        }
    }

    /**
     * 모든 파일의 모든 hunk가 결정(accepted/rejected)되었는지 확인한다.
     * mergedChangeSet 전체를 기준으로 체크한다 (editorStates가 아닌).
     */
    private void checkAllFilesDecided() {
        if (mergedChangeSet == null) return;
        boolean hasRejected = false;
        for (FileDiffInfo f : mergedChangeSet.getFiles()) {
            for (HunkInfo h : f.getHunks()) {
                if ("pending".equals(h.getStatus())) {
                    return; // 아직 미결정 hunk 있음
                }
                if ("rejected".equals(h.getStatus())) {
                    hasRejected = true;
                }
            }
        }

        // 모든 hunk 결정 완료
        System.out.println("[임시..이관국] All files decided (hasRejected=" + hasRejected + ")");
        unregisterDocumentListeners();

        if (hasRejected) {
            // rejected 파일이 있으면 해당 파일은 이미 detach됨
            // accepted 파일의 배경 음영은 유지 — 새 질문 시 제거
        }

        // 채팅 패널 하단 footer만 비활성화 (개별 파일 상태는 이미 설정됨, 덮어쓰지 않음)
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                if (browser != null && !browser.isDisposed()) {
                    browser.execute("disableDiffPanelFooter()");
                }
            }
        });
    }

    // ──────────────────────────────────────────────
    //  채팅 패널 상태 갱신
    // ──────────────────────────────────────────────

    private void updateChatPanelStatus(String fileId, String hunkId, String action) {
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                String status = "accept".equals(action) ? "accepted" : "rejected";
                browser.execute("updateHunkStatus('" + fileId + "','" + hunkId + "','" + status + "')");
            }
        });
    }

    private void updateChatPanelFileStatus(String fileId, String action) {
        // 파일 전체 Accept/Reject/Disabled 시 채팅 패널 갱신
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                String status;
                if ("accept".equals(action)) {
                    status = "accepted";
                } else if ("disabled".equals(action)) {
                    status = "disabled";
                } else {
                    status = "rejected";
                }
                browser.execute("updateFileStatus('" + fileId + "','" + status + "')");
            }
        });
    }

    // ──────────────────────────────────────────────
    //  DCI-667: Diff 결정 UI 활성/비활성 제어
    // ──────────────────────────────────────────────

    /**
     * 스트리밍 중 Diff 결정 UI(에디터 인라인 + 채팅 패널 버튼)를 비활성화한다.
     * 파일 열기 링크는 활성 유지. 첫 CS 도착 시 호출.
     */
    void disableDecisionButtons() {
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                if (browser != null && !browser.isDisposed()) {
                    browser.execute("setDiffDecisionEnabled(false)");
                }
            }
        });
        if (editorManager != null) {
            editorManager.setDecisionEnabled(false);
        }
    }

    /**
     * STREAM_END 수신 시 모든 결정 UI를 활성화한다.
     * ChatContentView.STREAM_END 핸들러에서 호출.
     */
    public void enableDecisionButtons() {
        isStreaming = false;
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                if (browser != null && !browser.isDisposed()) {
                    browser.execute("setDiffDecisionEnabled(true)");
                }
            }
        });
        if (editorManager != null) {
            editorManager.setDecisionEnabled(true);
        }
    }

    /**
     * 파일별 "hunk 병합 실패" 배지 상태를 갱신한다.
     * Task 17(else 분기 재구성)에서 FALLBACK 파일 감지 시 호출.
     */
    void setFileFallbackBadge(String fileId, boolean show) {
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                if (browser != null && !browser.isDisposed()) {
                    browser.execute("setFileFallbackBadge('" + fileId + "'," + (show ? "true" : "false") + ")");
                }
            }
        });
    }

    // ──────────────────────────────────────────────
    //  Diff 세션 초기화 (에디터 시각화 전체 제거)
    // ──────────────────────────────────────────────

    /**
     * 현재 diff 세션의 모든 에디터 시각화를 제거하고 상태를 초기화한다.
     * navBar, spacing, paint, lineBackground, leftMargin 모두 정리.
     * 새 채팅, 새 질문, 세션 종료 등에서 호출.
     */
    public void resetDiffSession() {
        System.out.println("[임시..이관국] ★ resetDiffSession 실행: editorManager=" + (editorManager != null) + ", mergedChangeSet=" + (mergedChangeSet != null));
        // 에디터 시각화 전체 정리
        if (editorManager != null) {
            editorManager.detachAll();
            editorManager = null;
        }
        unregisterDocumentListeners();
        activeChangeSetId = null;
        mergedChangeSet = null;
        client.clearCache();

        // DCI-667: 누적 병합 엔진 상태 해제
        mergeEngine.clear();
        isStreaming = false;

        // 채팅 패널은 건드리지 않음 (이전 답변 기록으로 유지)
        // DOM 정리는 clearChat()이 담당
    }

    // ──────────────────────────────────────────────
    //  새 질문 전송 시 미결정 diff 자동 Discard
    // ──────────────────────────────────────────────

    /**
     * 미결정(pending) Hunk를 모두 Reject(원래 코드 복원)하고 diff 세션을 정리한다.
     * 이미 Accept된 파일은 그대로 유지된다.
     * 새 질문 전송 전에 호출된다.
     *
     * @return true: 정리할 pending diff가 있었음, false: 없었음
     */
    public boolean discardPendingDiffs() {
        System.out.println("[임시..이관국] discardPendingDiffs 진입 (rejectPendingHunksAndReattach 사용)");
        if (mergedChangeSet == null && editorManager == null) return false;

        boolean hadPending = false;

        // pending hunk가 있는 파일 → 역순 reject + re-attach
        if (editorManager != null && mergedChangeSet != null) {
            suppressDocumentListener = true;
            try {
                for (FileDiffInfo fileDiff : mergedChangeSet.getFiles()) {
                    String fId = fileDiff.getId();
                    System.out.println("[임시..이관국] discardPendingDiffs: path=" + fileDiff.getPath() + ", op=" + fileDiff.getOperation() + ", hasPending=" + hasPendingHunksForFile(fId));
                    // 신규 파일(create) → 파일 삭제 + 에디터 닫기
                    if ("create".equals(fileDiff.getOperation()) && hasPendingHunksForFile(fId)) {
                        hadPending = true;
                        if (editorManager.isAttached(fId)) {
                            editorManager.detachByFileId(fId);
                        }
                        deleteFileAndCloseEditor(fileDiff);
                        continue;
                    }
                    if (editorManager.isAttached(fId)) {
                        boolean fileHadPending = editorManager.rejectPendingHunksAndReattach(fId);
                        if (fileHadPending) {
                            hadPending = true;
                            saveEditorOnly(fId);
                        }
                    }
                }
            } finally {
                suppressDocumentListener = false;
            }
        }

        // 채팅 패널에 rejected 상태 표시 (패널은 유지, 버튼 비활성)
        if (hadPending) {
            Display.getDefault().asyncExec(new Runnable() {
                @Override
                public void run() {
                    if (browser != null && !browser.isDisposed()) {
                        browser.execute("completeDiffPanel('rejected')");
                    }
                }
            });
        }

        // 에디터 시각화 + 상태 전체 초기화
        resetDiffSession();

        logger.debug("Cleared diff session (hadPending={})", hadPending);
        return hadPending;
    }



    // ──────────────────────────────────────────────
    //  Document 수동 편집 감지 (Diff 무효화)
    // ──────────────────────────────────────────────

    private void registerDocumentListeners(ChangeSetInfo changeSet) {
        unregisterDocumentListeners(); // 이전 리스너 정리

        try {
            for (FileDiffInfo fileDiff : changeSet.getFiles()) {
                final String filePath = fileDiff.getPath();
                final String fileId = fileDiff.getId();
                FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(filePath);
                if (fileInfo != null && fileInfo.editor != null) {
                    IDocument document = fileInfo.editor.getDocumentProvider()
                        .getDocument(fileInfo.editor.getEditorInput());
                    if (document != null) {
                        IDocumentListener listener = new IDocumentListener() {
                            @Override
                            public void documentAboutToBeChanged(DocumentEvent event) {
                            }

                            @Override
                            public void documentChanged(DocumentEvent event) {
                                // suppress 체크는 이벤트 발생 시점(동기)에 수행해야 함.
                                // asyncExec 안에서 체크하면 suppress가 이미 해제된 후 실행되어 오탐함.
                                if (suppressDocumentListener) return;
                                // asyncExec: StyledText가 키 이벤트 처리를 완료한 후에 실행.
                                // 동기 실행 시 spacing provider 제거가 위젯 레이아웃 캐시를 깨뜨림.
                                org.eclipse.swt.widgets.Display.getDefault().asyncExec(new Runnable() {
                                    @Override
                                    public void run() {
                                        onDocumentManuallyEdited(filePath, fileId);
                                    }
                                });
                            }
                        };
                        document.addDocumentListener(listener);
                        documentListeners.put(filePath, listener);
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Failed to register document listeners: {}", e.getMessage());
        }
    }

    private void unregisterDocumentListeners() {
        for (Map.Entry<String, IDocumentListener> entry : documentListeners.entrySet()) {
            try {
                FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(entry.getKey());
                if (fileInfo != null && fileInfo.editor != null) {
                    IDocument document = fileInfo.editor.getDocumentProvider()
                        .getDocument(fileInfo.editor.getEditorInput());
                    if (document != null) {
                        document.removeDocumentListener(entry.getValue());
                    }
                }
            } catch (Exception e) {
                logger.error("Failed to unregister listener for {}: {}", entry.getKey(), e.getMessage());
            }
        }
        documentListeners.clear();
    }

    /**
     * document 수동 편집 감지 시 해당 파일의 diff 시각화만 정리한다.
     * 다른 파일의 diff는 유지된다.
     */
    private void onDocumentManuallyEdited(String filePath, String fileId) {
        if (suppressDocumentListener) {
            System.out.println("[임시..이관국] onDocumentManuallyEdited SUPPRESSED: " + filePath);
            return;
        }

        System.out.println("[임시..이관국] onDocumentManuallyEdited 감지: filePath=" + filePath + ", fileId=" + fileId);

        // 이미 결정 완료된 파일이면 채팅 패널 상태를 건드리지 않음
        if (!hasPendingHunksForFile(fileId)) {
            System.out.println("[임시..이관국] onDocumentManuallyEdited: 이미 결정 완료된 파일, 무시 fileId=" + fileId);
            return;
        }

        if (editorManager != null) {
            editorManager.detachByFileId(fileId);
        }

        // 해당 파일의 pending hunk 상태를 모두 rejected로 변경
        if (mergedChangeSet != null) {
            for (FileDiffInfo f : mergedChangeSet.getFiles()) {
                if (fileId.equals(f.getId())) {
                    for (HunkInfo hunk : f.getHunks()) {
                        if ("pending".equals(hunk.getStatus())) {
                            hunk.setStatus("rejected");
                        }
                    }
                    break;
                }
            }
        }

        // 채팅 패널 — Ctrl+Z 등 에디터 수동 편집이므로 양쪽 비활성
        updateChatPanelFileStatus(fileId, "disabled");

        // 전체 파일 결정 완료 여부 확인
        checkAllFilesDecided();
    }

    // ──────────────────────────────────────────────
    //  DiffEngineListener 구현
    // ──────────────────────────────────────────────

    @Override
    public void onChangeSetParsed(ChangeSetInfo changeSet) {
        // Notification 경로에서는 workspacePath를 Eclipse workspace에서 직접 취득
        if (this.activeWorkspacePath == null) {
            try {
                this.activeWorkspacePath = ResourcesPlugin.getWorkspace()
                    .getRoot().getLocation().toOSString();
            } catch (Exception e) {
                logger.warn("Failed to get workspace path: {}", e.getMessage());
            }
        }

        // Runtime이 보낸 hunk를 insert 그룹 갭 기준으로 분할
        try {
            splitHunksWithContextGaps(changeSet);
        } catch (Exception e) {
            logger.error("[DiffCtrl] splitHunksWithContextGaps failed, using original hunks: {}", e.getMessage());
        }

        // operation 추론: Runtime의 operation을 신뢰하지 않고 항상 Eclipse에서 추론
        // (Runtime이 create_file/delete_file에도 "modify"로 보내는 현황)
        for (FileDiffInfo f : changeSet.getFiles()) {
            String beforeOp = f.getOperation();
            f.setOperation(inferOperation(f));
            System.out.println("[임시..이관국] inferOperation: path=" + f.getPath()
                + ", runtimeOp=" + beforeOp
                + ", finalOp=" + f.getOperation()
                + ", originalCode=" + (f.getOriginalCode() == null ? "null" : "len=" + f.getOriginalCode().length())
                + ", modifiedCode=" + (f.getModifiedCode() == null ? "null" : "len=" + f.getModifiedCode().length())
                + ", hunks=" + f.getHunks().size());
        }

        boolean autoApply = DavisPreferenceUtil.isDiffAutoApply();
        boolean isFirstArrival = (mergedChangeSet == null);
        logger.debug("[DiffCtrl] onChangeSetParsed: isFirst={}, autoApply={}, files={}", isFirstArrival, autoApply, changeSet.getFiles().size());
        for (FileDiffInfo f : changeSet.getFiles()) {
            logger.debug("[DiffCtrl]   file: id={}, path={}, op={}, hunks={}, hasModifiedCode={}", f.getId(), f.getPath(), f.getOperation(), f.getHunks().size(), f.getModifiedCode() != null);
        }

        // [TIMING] T2: onChangeSetParsed 완료
        long t2 = System.currentTimeMillis();
        System.out.println("[TIMING] T2 onChangeSetParsed +" + (t2 - timingSendMs) + "ms (isFirst=" + isFirstArrival + ", files=" + changeSet.getFiles().size() + ")");

        // [임시..이관국] ChangeSet 수신 시 hunk 상세 내용 로그
        System.out.println("[임시..이관국] ========== onChangeSetParsed ==========");
        System.out.println("[임시..이관국] isFirst=" + isFirstArrival + ", changeSetId=" + changeSet.getId());
        for (FileDiffInfo f : changeSet.getFiles()) {
            System.out.println("[임시..이관국] FILE: " + f.getPath() + " (op=" + f.getOperation() + ", hunks=" + f.getHunks().size() + ")");
            for (int hi = 0; hi < f.getHunks().size(); hi++) {
                HunkInfo hunk = f.getHunks().get(hi);
                System.out.println("[임시..이관국]   HUNK[" + hi + "] id=" + hunk.getId() + " status=" + hunk.getStatus());
                for (ChangeInfo c : hunk.getChanges()) {
                    String prefix = "context".equals(c.getType()) ? " " : ("insert".equals(c.getType()) ? "+" : "-");
                    System.out.println("[임시..이관국]     " + prefix + " old=" + c.getOldLineNumber() + " new=" + c.getNewLineNumber() + " | " + c.getContent());
                }
            }
        }

        if (isFirstArrival) {
            // ── 첫 번째 ChangeSet 도착: 초기화 ──
            // DCI-667: 누적 병합 엔진 초기화 + 스트리밍 상태 전환
            isStreaming = true;
            try {
                mergeEngine.initialize(changeSet.getId(), changeSet);
            } catch (Exception initEx) {
                logger.warn("[DiffMerge] initialize failed, falling back to raw changeSet: {}", initEx.getMessage());
            }

            mergedChangeSet = changeSet;
            activeChangeSetId = changeSet.getId();

            this.editorManager = new DiffEditorManager(mergedChangeSet, false);
            this.editorManager.setManagerCallback(new DiffEditorManager.EditorManagerCallback() {
                @Override
                public void onHunkDecided(String fileId, String hunkId, String action) {
                    client.decideHunk(fileId, hunkId, action);
                    updateChatPanelStatus(fileId, hunkId, action);
                    // 해당 파일의 pending hunk가 0이면 저장 + 채팅 비활성화 + 전체 완료 체크
                    if (!hasPendingHunksForFile(fileId)) {
                        saveEditorOnly(fileId);
                        // 에디터 hunk 버튼으로 결정 → 채팅 ✓/✗ 양쪽 다 비활성
                        updateChatPanelFileStatus(fileId, "disabled");
                        checkAllFilesDecided();
                    }
                }
                @Override
                public void onFileDecided(String fileId, String action) {
                    updateChatPanelFileStatus(fileId, action);
                }
                @Override
                public void onAllDecided() {
                    // checkAllFilesDecided()에서 처리
                }
                @Override
                public void onBeforeDocumentChange() {
                    suppressDocumentListener = true;
                }
                @Override
                public void onAfterDocumentChange() {
                    suppressDocumentListener = false;
                }
                @Override
                public void onFileAcceptRequested(String fileId) {
                    handleFileAccept(fileId, "disabled");
                }
                @Override
                public void onFileRejectRequested(String fileId) {
                    handleFileReject(fileId, "disabled");
                }
            });

            showDiffPanel(mergedChangeSet);

            // 모든 파일 에디터 열기 + 부착
            for (FileDiffInfo f : mergedChangeSet.getFiles()) {
                openFileInEditor(f.getId());
            }

            // DCI-667: 스트리밍 중 결정 UI 비활성화
            disableDecisionButtons();

            // autoApply: STREAM_END에서 일괄 적용하므로 여기서는 스킵
        } else {
            // ── 추가 ChangeSet 도착: DiffMergeEngine으로 누적 병합 (DCI-667) ──
            MergeResult mergeResult = null;
            ChangeSetInfo regenerated = null;
            try {
                mergeResult = mergeEngine.applyIncremental(activeChangeSetId, changeSet);
                regenerated = mergeEngine.regenerateMerged(activeChangeSetId);
            } catch (Exception mergeEx) {
                logger.warn("[DiffMerge] applyIncremental/regenerate 실패, 전체 legacy 교체 모드로 폴백: {}", mergeEx.getMessage());
                mergeResult = null;
                regenerated = null;
            }

            if (mergeResult == null) {
                // 엔진 전체 폴백 → 기존 교체 로직
                legacyReplaceHunks(changeSet);
            } else {
                // [DCI-667 진단] FALLBACK 발생 시 사유 로그
                for (Map.Entry<String, String> wEntry : mergeResult.getWarnings().entrySet()) {
                    System.out.println("[DiffMerge] FALLBACK reason — file=" + wEntry.getKey()
                        + ", reason=" + wEntry.getValue());
                }

                // 파일별 SUCCESS/FALLBACK 처리
                for (FileDiffInfo newFile : changeSet.getFiles()) {
                    String path = newFile.getPath();
                    MergeStatus status = mergeResult.getStatus(path);
                    FileDiffInfo existingFile = findFileByPathInMergedChangeSet(path);
                    FileDiffInfo regenFile = findFileByPath(regenerated, path);

                    if (status == MergeStatus.SUCCESS && regenFile != null) {
                        // merged hunks로 교체 (decided status 보존)
                        if (existingFile != null) {
                            int oldCount = existingFile.getHunks().size();
                            preserveDecidedStatus(existingFile, regenFile);
                            existingFile.setModifiedCode(regenFile.getModifiedCode());
                            if (regenFile.getOriginalCode() != null) {
                                existingFile.setOriginalCode(regenFile.getOriginalCode());
                            }
                            mergedChangeSet.setTotalHunks(
                                mergedChangeSet.getTotalHunks() - oldCount + regenFile.getHunks().size());
                            setFileFallbackBadge(existingFile.getId(), false);
                        } else {
                            // 신규 파일
                            mergedChangeSet.getFiles().add(regenFile);
                            mergedChangeSet.setTotalHunks(
                                mergedChangeSet.getTotalHunks() + regenFile.getHunks().size());
                            setFileFallbackBadge(regenFile.getId(), false);
                        }
                    } else {
                        // FALLBACK: workingBuffer는 snapshot 롤백되어 변하지 않았음 →
                        // regenFile.hunks가 곧 "마지막 SUCCESS 누적 상태"를 반영함.
                        // newFile.hunks(LLM이 보낸 raw incremental view)로 덮어쓰면
                        // 잘 누적된 화면이 1개 hunk로 망가지므로, regenFile을 그대로 사용하고 배지만 표시.
                        // ⚠ DCI-667: 사용자가 같은 작업을 LLM이 반복 전송하는 케이스에서 화면 유지 핵심
                        if (regenFile != null && existingFile != null) {
                            int oldCount = existingFile.getHunks().size();
                            preserveDecidedStatus(existingFile, regenFile);
                            existingFile.setModifiedCode(regenFile.getModifiedCode());
                            if (regenFile.getOriginalCode() != null) {
                                existingFile.setOriginalCode(regenFile.getOriginalCode());
                            }
                            mergedChangeSet.setTotalHunks(
                                mergedChangeSet.getTotalHunks() - oldCount + regenFile.getHunks().size());
                            setFileFallbackBadge(existingFile.getId(), true);
                        } else if (regenFile != null) {
                            // 신규 파일 (CS에서 처음 도착했는데 FALLBACK) — regenFile은 빈 origMap 진입 시 null이므로 드물게만 도달
                            mergedChangeSet.getFiles().add(regenFile);
                            mergedChangeSet.setTotalHunks(
                                mergedChangeSet.getTotalHunks() + regenFile.getHunks().size());
                            setFileFallbackBadge(regenFile.getId(), true);
                        } else if (existingFile != null) {
                            // regenFile이 null인 비정상 케이스: 기존 hunks 유지 (덮어쓰지 않음)
                            setFileFallbackBadge(existingFile.getId(), true);
                        } else {
                            // 마지막 안전망: newFile 사용 (workingBuffer 미존재)
                            String workBuf = mergeEngine.getWorkingBuffer(activeChangeSetId, path);
                            if (workBuf != null) {
                                newFile.setModifiedCode(workBuf);
                            }
                            mergedChangeSet.getFiles().add(newFile);
                            mergedChangeSet.setTotalHunks(
                                mergedChangeSet.getTotalHunks() + newFile.getHunks().size());
                            setFileFallbackBadge(newFile.getId(), true);
                        }
                    }
                }

                // [DiffMerge] 병합 후 현황 로그
                System.out.println("[DiffMerge] ========== 누적 병합 후 mergedChangeSet 전체 현황 ==========");
                for (FileDiffInfo mf : mergedChangeSet.getFiles()) {
                    MergeStatus st = mergeResult.getStatus(mf.getPath());
                    System.out.println("[DiffMerge] MERGED FILE: " + mf.getPath()
                        + " (totalHunks=" + mf.getHunks().size() + ", status=" + st + ")");
                }

                client.updateChangeSet(mergedChangeSet);
                if (editorManager != null) {
                    editorManager.updateChangeSet(mergedChangeSet);
                }
                showDiffPanel(mergedChangeSet);

                // 에디터 재부착 + 문서를 workingBuffer 기준으로 갱신
                final List<String> reattachFileIds = new ArrayList<>();
                final List<String> newFileIds = new ArrayList<>();
                for (FileDiffInfo newFile : changeSet.getFiles()) {
                    FileDiffInfo mergedFile = findFileByPathInMergedChangeSet(newFile.getPath());
                    if (mergedFile == null) continue;
                    if (editorManager != null && editorManager.isAttached(mergedFile.getId())) {
                        reattachFileIds.add(mergedFile.getId());
                    } else {
                        newFileIds.add(mergedFile.getId());
                    }
                }

                // 기존 파일 detach (UI 스레드)
                if (!reattachFileIds.isEmpty()) {
                    Display.getDefault().syncExec(new Runnable() {
                        @Override
                        public void run() {
                            for (String fId : reattachFileIds) {
                                if (editorManager != null) {
                                    editorManager.detachByFileId(fId);
                                    logger.debug("[DiffCtrl] Detached editor for re-attach: {}", fId);
                                }
                            }
                        }
                    });
                }

                // 문서 내용을 workingBuffer로 갱신 (SUCCESS는 regen modifiedCode와 동일,
                // FALLBACK은 마지막 성공 상태 = newFile.hunks의 baseline)
                updateEditorDocumentsFromMergeEngine(reattachFileIds);

                // 재부착 + 새 파일 열기
                for (String fId : reattachFileIds) {
                    openFileInEditor(fId);
                    logger.debug("[DiffCtrl] Re-attached editor for merged file: {}", fId);
                }
                for (String fId : newFileIds) {
                    openFileInEditor(fId);
                    logger.debug("[DiffCtrl] Opened new file in editor: {}", fId);
                }
            }

            // 스트리밍 중 결정 버튼 계속 비활성 — STREAM_END에서만 enable
        }
    }

    // ──────────────────────────────────────────────
    //  Hunk 분할 (context 갭 기준)
    // ──────────────────────────────────────────────

    /**
     * 1 hunk 안에 context 라인으로 구분되는 insert 그룹이 여러 개 있으면
     * 별도 hunk로 분할한다. totalHunks도 갱신한다.
     */
    private void splitHunksWithContextGaps(ChangeSetInfo changeSet) {
        int totalHunks = 0;
        for (FileDiffInfo file : changeSet.getFiles()) {
            List<HunkInfo> newHunks = new ArrayList<>();
            for (HunkInfo hunk : file.getHunks()) {
                List<HunkInfo> split = splitSingleHunk(hunk);
                newHunks.addAll(split);
            }
            file.setHunks(newHunks);
            totalHunks += newHunks.size();
        }
        changeSet.setTotalHunks(totalHunks);
    }

    /**
     * 단일 hunk를 insert 그룹 갭 기준으로 분할한다.
     * insert 그룹이 1개이면 원본 그대로 반환.
     */
    private List<HunkInfo> splitSingleHunk(HunkInfo hunk) {
        List<ChangeInfo> changes = hunk.getChanges();
        if (changes == null || changes.isEmpty()) {
            List<HunkInfo> result = new ArrayList<>();
            result.add(hunk);
            return result;
        }

        // insert 그룹 경계 찾기
        List<int[]> insertGroups = new ArrayList<>(); // [startIdx, endIdx] (inclusive)
        int groupStart = -1;
        for (int i = 0; i < changes.size(); i++) {
            boolean isInsert = "insert".equals(changes.get(i).getType());
            if (isInsert && groupStart == -1) {
                groupStart = i;
            } else if (!isInsert && groupStart != -1) {
                insertGroups.add(new int[]{groupStart, i - 1});
                groupStart = -1;
            }
        }
        if (groupStart != -1) {
            insertGroups.add(new int[]{groupStart, changes.size() - 1});
        }

        // insert 그룹이 1개 이하면 → delete 그룹 갭으로 분할 시도
        if (insertGroups.size() <= 1) {
            List<int[]> deleteGroups = new ArrayList<>();
            int delGroupStart = -1;
            for (int i = 0; i < changes.size(); i++) {
                boolean isDelete = "delete".equals(changes.get(i).getType());
                if (isDelete && delGroupStart == -1) {
                    delGroupStart = i;
                } else if (!isDelete && delGroupStart != -1) {
                    deleteGroups.add(new int[]{delGroupStart, i - 1});
                    delGroupStart = -1;
                }
            }
            if (delGroupStart != -1) {
                deleteGroups.add(new int[]{delGroupStart, changes.size() - 1});
            }

            // delete 그룹이 1개 이하면 분할 불필요
            if (deleteGroups.size() <= 1) {
                List<HunkInfo> result = new ArrayList<>();
                result.add(hunk);
                return result;
            }

            // 분할: 각 delete 그룹 + 앞뒤 context를 하나의 sub-hunk로
            // insert 분할과 달리, 트레일링 context를 현재 sub-hunk에 포함해야
            // findPostDeleteAnchorLine이 anchor를 찾을 수 있다.
            List<HunkInfo> subHunks = new ArrayList<>();
            int prevEnd = 0;

            for (int g = 0; g < deleteGroups.size(); g++) {
                int contextStart = prevEnd;
                // 다음 delete 그룹 시작까지를 현재 sub-hunk에 포함 (트레일링 context 확보)
                int subEnd = (g < deleteGroups.size() - 1) ? deleteGroups.get(g + 1)[0] : changes.size();

                HunkInfo sub = new HunkInfo();
                sub.setId(hunk.getId() + "_" + g);
                sub.setStatus(hunk.getStatus());

                List<ChangeInfo> subChanges = new ArrayList<>();
                for (int i = contextStart; i < subEnd; i++) {
                    subChanges.add(changes.get(i));
                }
                sub.setChanges(subChanges);
                subHunks.add(sub);

                prevEnd = subEnd;
            }

            System.out.println("[임시..이관국] Split delete-only hunk " + hunk.getId() + " into " + subHunks.size() + " sub-hunks");
            return subHunks;
        }

        // 분할: 각 insert 그룹 + 앞의 context/delete를 하나의 sub-hunk로
        List<HunkInfo> subHunks = new ArrayList<>();
        int prevEnd = 0; // 이전 sub-hunk가 가져간 changes 끝 인덱스 (exclusive)

        for (int g = 0; g < insertGroups.size(); g++) {
            int[] group = insertGroups.get(g);
            int insertStart = group[0];
            int insertEnd = group[1];

            // context/delete 라인 시작: 이전 sub-hunk 끝부터
            int contextStart = prevEnd;
            // 다음 그룹이 있으면 이 그룹의 insert 끝까지, 없으면 전체 끝까지
            int subEnd = (g < insertGroups.size() - 1) ? insertEnd + 1 : changes.size();

            HunkInfo sub = new HunkInfo();
            sub.setId(hunk.getId() + "_" + g);
            sub.setStatus(hunk.getStatus());
            // header는 null (분할된 sub-hunk에는 불필요)

            List<ChangeInfo> subChanges = new ArrayList<>();
            for (int i = contextStart; i < subEnd; i++) {
                subChanges.add(changes.get(i));
            }
            sub.setChanges(subChanges);
            subHunks.add(sub);

            prevEnd = subEnd;
        }

        System.out.println("[임시..이관국] Split hunk " + hunk.getId() + " into " + subHunks.size() + " sub-hunks");
        return subHunks;
    }

    private FileDiffInfo findFileByPathInMergedChangeSet(String path) {
        if (mergedChangeSet == null) return null;
        for (FileDiffInfo f : mergedChangeSet.getFiles()) {
            if (path != null && path.equals(f.getPath())) return f;
        }
        return null;
    }

    // ──────────────────────────────────────────────
    //  DCI-667: Task 17 helpers
    // ──────────────────────────────────────────────

    /**
     * DiffMergeEngine이 전체 폴백되는 드문 경우에 사용되는 기존 "hunk 교체" 로직.
     * isFirstArrival != true 일 때만 호출된다.
     */
    private void legacyReplaceHunks(ChangeSetInfo changeSet) {
        for (FileDiffInfo newFile : changeSet.getFiles()) {
            FileDiffInfo existingFile = findFileByPathInMergedChangeSet(newFile.getPath());
            if (existingFile != null) {
                int oldCount = existingFile.getHunks().size();
                existingFile.setHunks(newFile.getHunks());
                if (newFile.getModifiedCode() != null) {
                    existingFile.setModifiedCode(newFile.getModifiedCode());
                }
                if (newFile.getOriginalCode() != null) {
                    existingFile.setOriginalCode(newFile.getOriginalCode());
                }
                mergedChangeSet.setTotalHunks(
                    mergedChangeSet.getTotalHunks() - oldCount + newFile.getHunks().size());
                setFileFallbackBadge(existingFile.getId(), true);
            } else {
                mergedChangeSet.getFiles().add(newFile);
                mergedChangeSet.setTotalHunks(
                    mergedChangeSet.getTotalHunks() + newFile.getHunks().size());
                setFileFallbackBadge(newFile.getId(), true);
            }
        }
        client.updateChangeSet(mergedChangeSet);
        if (editorManager != null) {
            editorManager.updateChangeSet(mergedChangeSet);
        }
        showDiffPanel(mergedChangeSet);
    }

    /**
     * 임의의 ChangeSetInfo에서 path로 FileDiffInfo를 찾는다. (regenerated ChangeSet 조회용)
     */
    private static FileDiffInfo findFileByPath(ChangeSetInfo cs, String path) {
        if (cs == null || path == null) return null;
        for (FileDiffInfo f : cs.getFiles()) {
            if (path.equals(f.getPath())) return f;
        }
        return null;
    }

    /**
     * 에디터 문서를 DiffMergeEngine의 workingBuffer 내용으로 갱신한다.
     * SUCCESS 파일: workingBuffer == regenerated modifiedCode (누적 후 상태)
     * FALLBACK 파일: workingBuffer == 마지막 성공 상태 (newFile.hunks의 baseline)
     *
     * detach는 호출자가 수행했다고 가정한다.
     */
    private void updateEditorDocumentsFromMergeEngine(List<String> fileIds) {
        if (editorManager == null || fileIds == null || fileIds.isEmpty()) return;
        for (String fId : fileIds) {
            FileDiffInfo f = null;
            for (FileDiffInfo mf : mergedChangeSet.getFiles()) {
                if (fId.equals(mf.getId())) { f = mf; break; }
            }
            if (f == null) continue;

            final String bufferText = mergeEngine.getWorkingBuffer(activeChangeSetId, f.getPath());
            if (bufferText == null) continue;

            final IDocument doc = editorManager.getDocumentForFile(fId);
            if (doc == null) continue;

            suppressDocumentListener = true;
            try {
                Display.getDefault().syncExec(new Runnable() {
                    @Override
                    public void run() {
                        doc.set(bufferText);
                    }
                });
            } finally {
                suppressDocumentListener = false;
            }
        }
    }

    @Override
    public void onFileContentReceived(ApplyFileContentNotification notification) {
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    String filePath = notification.getFilePath();
                    String content = notification.getPatchedContent();
                    String operation = notification.getOperation();

                    if ("create".equals(operation)) {
                        IFile file = DiffUtil.createFileForDiff(filePath);
                        if (file != null && content != null) {
                            ByteArrayInputStream stream = new ByteArrayInputStream(
                                content.getBytes(StandardCharsets.UTF_8));
                            if (file.exists()) {
                                file.setContents(stream, true, true, null);
                            } else {
                                file.create(stream, true, null);
                            }
                            openInEditor(file);
                        }
                    } else if ("delete".equals(operation)) {
                        FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(filePath);
                        if (fileInfo != null && fileInfo.file != null && fileInfo.file.exists()) {
                            fileInfo.file.delete(true, null);
                        }
                    } else {
                        // modify / rename
                        FileInfo fileInfo = DiffUtil.getFileInfoFromResourcePath(filePath);
                        if (fileInfo != null && fileInfo.file != null && content != null) {
                            ByteArrayInputStream stream = new ByteArrayInputStream(
                                content.getBytes(StandardCharsets.UTF_8));
                            fileInfo.file.setContents(stream, true, true, null);
                            openInEditor(fileInfo.file);
                        }
                    }
                } catch (Exception e) {
                    logger.error("Failed to apply file content: {}", e.getMessage());
                }
            }
        });
    }

    @Override
    public void onConflictDetected(Map<String, Object> data) {
        logger.warn("Diff conflict detected: {}", data);
    }

    // ──────────────────────────────────────────────
    //  Hunk 결정 (BrowserFunction 콜백에서 호출)
    // ──────────────────────────────────────────────

    /**
     * 특정 Hunk에 대한 수락/거부 결정을 처리한다.
     *
     * @param changeSetId ChangeSet ID
     * @param fileId 대상 파일 ID
     * @param hunkId 대상 Hunk ID
     * @param action "accept" 또는 "reject"
     */
    public void handleHunkDecide(String changeSetId, String fileId, String hunkId, String action) {
        if ("accept".equals(action)) {
            System.out.println("[임시..이관국] hunk Accept: fileId=" + fileId + " hunkId=" + hunkId);
        } else if ("reject".equals(action)) {
            System.out.println("[임시..이관국] hunk Reject: fileId=" + fileId + " hunkId=" + hunkId);
        }
        client.decideHunk(fileId, hunkId, action).thenAccept(result -> {
            Display.getDefault().asyncExec(new Runnable() {
                @Override
                public void run() {
                    String status = "accept".equals(action) ? "accepted" : "rejected";
                    browser.execute("updateHunkStatus('" + fileId + "','" + hunkId + "','" + status + "')");
                }
            });
        }).exceptionally(ex -> {
            logger.error("Hunk decide failed: {}", ex.getMessage());
            return null;
        });
    }

    public ChangeSetInfo getMergedChangeSet() {
        return mergedChangeSet;
    }

    /**
     * autoApply=true일 때 STREAM_END 시점에 호출.
     * pending hunk가 있으면 전체 적용한다.
     */
    public void applyAllIfAutoApply() {
        if (!DavisPreferenceUtil.isDiffAutoApply()) return;
        if (mergedChangeSet == null) return;
        System.out.println("[임시..이관국] ★ " + new java.text.SimpleDateFormat("HH:mm:ss").format(new java.util.Date()) + " STREAM_END → autoApply 최종 상태:");
        for (FileDiffInfo f : mergedChangeSet.getFiles()) {
            int pendingCount = 0;
            int totalDel = 0;
            int totalIns = 0;
            for (HunkInfo h : f.getHunks()) {
                if ("pending".equals(h.getStatus())) pendingCount++;
                for (ChangeInfo c : h.getChanges()) {
                    if ("delete".equals(c.getType())) totalDel++;
                    else if ("insert".equals(c.getType())) totalIns++;
                }
            }
            String verdict = (f.getHunks().size() >= 2) ? "✅ 누적" : "⚠️ 마지막만";
            System.out.println("[임시..이관국]   FILE: " + f.getPath()
                + " hunks=" + f.getHunks().size()
                + " pending=" + pendingCount
                + " del=" + totalDel + " ins=" + totalIns
                + " → " + verdict);
        }
        handleApplyAll(mergedChangeSet.getId());
    }

    /**
     * ChangeSet의 모든 변경 사항을 워크스페이스에 적용한다.
     *
     * @param changeSetId 적용할 ChangeSet ID
     */
    public void handleApplyAll(String changeSetId) {
        unregisterDocumentListeners();

        if (mergedChangeSet != null) {
            suppressDocumentListener = true;
            try {
                for (FileDiffInfo f : mergedChangeSet.getFiles()) {
                    // 이미 결정된 파일은 건너뜀 (pending hunk가 있는 파일만)
                    if (!hasPendingHunksForFile(f.getId())) continue;

                    if (editorManager != null && editorManager.isAttached(f.getId())) {
                        editorManager.handleFileAccept(f.getId());
                        saveEditorOnly(f.getId());
                    } else {
                        saveModifiedCodeToFile(f.getId());
                    }
                    markAllHunksStatus(f.getId(), "accepted");
                }
            } finally {
                suppressDocumentListener = false;
            }
        }

        // pending 0 → navBar는 updateNavigationBarForState에서 자동 제거됨

        // 채팅 패널: 전체 적용 시각 피드백
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                browser.execute("completeDiffPanel('accepted')");
            }
        });
    }

    /**
     * Diff 패널을 취소하고 닫는다.
     *
     * @param changeSetId 취소할 ChangeSet ID
     */
    public void handleCancel(String changeSetId) {
        unregisterDocumentListeners();

        if (mergedChangeSet != null) {
            suppressDocumentListener = true;
            try {
                for (FileDiffInfo f : mergedChangeSet.getFiles()) {
                    // 이미 결정된 파일은 건너뜀 (pending hunk가 있는 파일만)
                    if (!hasPendingHunksForFile(f.getId())) continue;

                    // 신규 파일(create) → 파일 삭제 + 에디터 닫기
                    if ("create".equals(f.getOperation())) {
                        if (editorManager != null && editorManager.isAttached(f.getId())) {
                            editorManager.detachByFileId(f.getId());
                        }
                        deleteFileAndCloseEditor(f);
                        markAllPendingHunksStatus(f.getId(), "rejected");
                        continue;
                    }
                    if (editorManager != null && editorManager.isAttached(f.getId())) {
                        editorManager.rejectPendingHunksAndReattach(f.getId());
                        saveEditorOnly(f.getId());
                    }
                    markAllPendingHunksStatus(f.getId(), "rejected");
                }
            } finally {
                suppressDocumentListener = false;
            }
        }

        // pending 0 → navBar는 updateNavigationBarForState에서 자동 제거됨

        // 채팅 패널: 전체 취소 시각 피드백 (패널 유지)
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                browser.execute("completeDiffPanel('rejected')");
            }
        });
    }

    // ──────────────────────────────────────────────
    //  리소스 정리
    // ──────────────────────────────────────────────

    public void dispose() {
        if (editorManager != null) {
            editorManager.detachAll();
            editorManager = null;
        }
        unregisterDocumentListeners();
        client.dispose();
        activeChangeSetId = null;
        mergedChangeSet = null;

        // DCI-667: 누적 병합 엔진 상태 해제
        mergeEngine.clear();
        isStreaming = false;
    }

    // ──────────────────────────────────────────────
    //  DCI-667: decided hunk status 보존
    // ──────────────────────────────────────────────

    /**
     * setHunks() 전에 기존 decided(accepted/rejected) status를 백업하고,
     * 새 hunks에 content hash 기준으로 복원한다.
     * 내용이 달라진 hunk는 매칭되지 않아 pending으로 유지된다.
     */
    private void preserveDecidedStatus(FileDiffInfo existingFile, FileDiffInfo regenFile) {
        Map<String, String> decidedStatus = new HashMap<>();
        for (HunkInfo old : existingFile.getHunks()) {
            if (!"pending".equals(old.getStatus())) {
                decidedStatus.put(hunkContentHash(old), old.getStatus());
            }
        }

        existingFile.setHunks(regenFile.getHunks());

        if (!decidedStatus.isEmpty()) {
            for (HunkInfo newH : existingFile.getHunks()) {
                String key = hunkContentHash(newH);
                String prevStatus = decidedStatus.get(key);
                if (prevStatus != null) {
                    newH.setStatus(prevStatus);
                }
            }
        }
    }

    private String hunkContentHash(HunkInfo hunk) {
        StringBuilder sb = new StringBuilder();
        if (hunk.getHeader() != null) {
            sb.append(hunk.getHeader().getOldStart()).append(",");
            sb.append(hunk.getHeader().getNewStart()).append(";");
        }
        for (ChangeInfo c : hunk.getChanges()) {
            sb.append(c.getType()).append(":").append(c.getContent()).append("|");
        }
        return sb.toString();
    }
}
