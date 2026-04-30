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
    // AI 응답이 새로 만든 폴더 경로를 컨트롤러 전역으로 누적 추적한다.
    // 파일이 reject/cancel되어 디스크에서 사라질 때마다 이 셋을 통째로 훑어,
    // 비어 있는 폴더만 깊은 깊이부터 정리한다 (DC-602).
    // 사용자가 원래 가지고 있던 폴더는 셋에 들어가지 않으므로 절대 삭제되지 않는다.
    //
    // 동시성: cleanup은 백그라운드 Job(scheduleAiCreatedFolderCleanup)에서 실행되고,
    // add는 EDT의 openFileInEditorOnUiThread에서 실행되므로 두 스레드가 셋을 공유한다.
    // synchronizedSet으로 add/remove를 원자화하고, iteration 시점에는 명시적 lock으로
    // ConcurrentModificationException을 방지한다.
    private final java.util.Set<org.eclipse.core.runtime.IPath> aiCreatedFolders =
        java.util.Collections.synchronizedSet(new java.util.LinkedHashSet<>());
    private volatile boolean suppressDocumentListener = false;  // document.set() 중 listener 억제
    private String activeChangeSetId;
    private String activeWorkspacePath;
    private DiffEditorManager editorManager;
    private ChangeSetInfo mergedChangeSet;  // 여러 ChangeSet 알림을 누적 병합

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
            this.editorManager = new DiffEditorManager(changeSet, autoApply);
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
        Display display = Display.getDefault();
        if (display.getThread() == Thread.currentThread()) {
            // 이미 UI 스레드 → 동기 실행 (호출 직전 상태 그대로 보고 진행: race 방지)
            openFileInEditorOnUiThread(fileId);
        } else {
            display.asyncExec(() -> openFileInEditorOnUiThread(fileId));
        }
    }

    /**
     * UI 스레드에서만 호출되는 실제 오픈/부착 로직.
     */
    private void openFileInEditorOnUiThread(String fileId) {
        if (editorManager == null) return;

        // 이미 부착된 파일이면 에디터 활성화만 (document.set 재실행 방지)
        if (editorManager.isAttached(fileId)) {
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
                    // 부모 폴더 생성 (이번 호출에서 새로 만든 경로만 컨트롤러 전역 셋에 누적 — DC-602)
                    org.eclipse.core.resources.IContainer parent = newFile.getParent();
                    List<org.eclipse.core.runtime.IPath> createdFolders = new ArrayList<>();
                    createParentFolders(parent, createdFolders);
                    aiCreatedFolders.addAll(createdFolders);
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

    /**
     * IContainer의 부모 폴더를 재귀적으로 생성하고, 이번 호출에서 새로 만든
     * 폴더 경로만 created 리스트에 누적한다 (얕은 깊이 → 깊은 깊이 순).
     *
     * <p>이미 존재하던 폴더는 created에 포함되지 않으므로, 전체취소 시 정리 단계에서
     * 사용자의 기존 폴더가 잘못 삭제되는 일이 없다 (DC-602).
     */
    private void createParentFolders(org.eclipse.core.resources.IContainer container,
            List<org.eclipse.core.runtime.IPath> created)
            throws org.eclipse.core.runtime.CoreException {
        if (container == null || container.exists()) return;
        if (!(container instanceof org.eclipse.core.resources.IFolder)) return;
        createParentFolders(container.getParent(), created);
        ((org.eclipse.core.resources.IFolder) container).create(true, true, null);
        created.add(container.getFullPath());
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
        } finally {
            // 파일 삭제 성공 여부와 무관하게, AI가 새로 만든 폴더 중 비어 있는 것을 정리한다 (DC-602).
            // UI 스레드 블로킹을 피하기 위해 백그라운드 Job으로 스케줄.
            scheduleAiCreatedFolderCleanup();
        }
    }

    /**
     * {@link #cleanupAiCreatedEmptyFolders()}를 워크스페이스 락을 잡는 백그라운드 Job으로 실행한다.
     * UI 스레드(EDT)에서 호출되어도 폴더 I/O가 비동기로 빠지므로 IDE 프리즈를 방지한다 (DC-602).
     */
    private void scheduleAiCreatedFolderCleanup() {
        if (aiCreatedFolders.isEmpty()) return;
        org.eclipse.core.runtime.jobs.Job job = new org.eclipse.core.runtime.jobs.Job("AXGentic: cleanup AI-created empty folders") {
            @Override
            protected org.eclipse.core.runtime.IStatus run(org.eclipse.core.runtime.IProgressMonitor monitor) {
                try {
                    cleanupAiCreatedEmptyFolders();
                } catch (Exception e) {
                    logger.warn("Failed during AI-created folder cleanup: {}", e.getMessage());
                }
                return org.eclipse.core.runtime.Status.OK_STATUS;
            }
        };
        // 워크스페이스 변경을 일관되게 직렬화하기 위해 워크스페이스 루트 스케줄링 룰 부여.
        job.setRule(ResourcesPlugin.getWorkspace().getRoot());
        job.setSystem(true);  // UI 진행 표시기에 노출하지 않음 (정리 잡)
        job.setPriority(org.eclipse.core.runtime.jobs.Job.SHORT);
        job.schedule();
    }

    /**
     * AI 응답이 이번 세션에서 새로 만든 폴더 중 디스크에서 비어 있는 것만 깊은 깊이부터
     * 정리한다. 추적되지 않은 폴더(원래 사용자가 가지고 있던 폴더)는 건드리지 않는다 (DC-602).
     *
     * <p>같은 폴더 안에 여러 신규 파일이 있을 때 한 파일이 reject 되어도 폴더가 비지 않으면
     * 그대로 두고, 이후 나머지 파일들이 모두 reject 되어 폴더가 비는 시점에 정리되도록
     * 컨트롤러 전역 셋({@code aiCreatedFolders})을 매번 통째로 훑는다.
     */
    private void cleanupAiCreatedEmptyFolders() {
        // 스냅샷 단계: synchronizedSet의 iterator는 외부 락 없이 사용 시 ConcurrentModificationException
        // 위험이 있으므로, 명시적 lock으로 보호된 영역에서 List 복사본을 만든다.
        List<org.eclipse.core.runtime.IPath> sorted;
        synchronized (aiCreatedFolders) {
            if (aiCreatedFolders.isEmpty()) return;
            sorted = new ArrayList<>(aiCreatedFolders);
        }
        // 깊은 깊이부터 정리해야 자식 폴더가 정리된 뒤 부모 폴더가 비게 되어 연쇄 삭제가 가능하다.
        sorted.sort((a, b) -> Integer.compare(b.segmentCount(), a.segmentCount()));

        org.eclipse.core.resources.IWorkspaceRoot root = ResourcesPlugin.getWorkspace().getRoot();
        for (org.eclipse.core.runtime.IPath path : sorted) {
            try {
                org.eclipse.core.resources.IFolder folder = root.getFolder(path);
                if (!folder.exists()) {
                    aiCreatedFolders.remove(path);  // synchronizedSet — remove는 원자적
                    continue;
                }
                if (folder.members().length == 0) {
                    folder.delete(true, null);
                    aiCreatedFolders.remove(path);
                    logger.debug("Deleted empty AI-created folder: {}", path);
                }
            } catch (Exception e) {
                logger.warn("Failed to delete empty folder {}: {}", path, e.getMessage());
            }
        }
    }

    // ──────────────────────────────────────────────
    //  파일 전체 Accept / Reject
    // ──────────────────────────────────────────────

    /**
     * 파일 Accept. chatPanelStatus로 채팅 패널 표시를 제어한다.
     * @param fileId 대상 파일 ID
     * @param chatPanelStatus "accept" (채팅 ✓ 클릭) 또는 "disabled" (에디터/navBar 결정)
     */
    public void handleFileAccept(String fileId, String chatPanelStatus) {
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
     * 파일 Reject. chatPanelStatus로 채팅 패널 표시를 제어한다.
     * @param fileId 대상 파일 ID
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
    //  Diff 세션 초기화 (에디터 시각화 전체 제거)
    // ──────────────────────────────────────────────

    /**
     * 현재 diff 세션의 모든 에디터 시각화를 제거하고 상태를 초기화한다.
     * navBar, spacing, paint, lineBackground, leftMargin 모두 정리.
     * 새 채팅, 새 질문, 세션 종료 등에서 호출.
     */
    public void resetDiffSession() {
        // 에디터 시각화 전체 정리
        if (editorManager != null) {
            editorManager.detachAll();
            editorManager = null;
        }
        unregisterDocumentListeners();
        activeChangeSetId = null;
        mergedChangeSet = null;
        client.clearCache();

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
        if (mergedChangeSet == null && editorManager == null) return false;

        boolean hadPending = false;

        // pending hunk가 있는 파일 → 역순 reject + re-attach
        if (editorManager != null && mergedChangeSet != null) {
            suppressDocumentListener = true;
            try {
                for (FileDiffInfo fileDiff : mergedChangeSet.getFiles()) {
                    String fId = fileDiff.getId();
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
            return;
        }

        // 이미 결정 완료된 파일이면 채팅 패널 상태를 건드리지 않음
        if (!hasPendingHunksForFile(fileId)) {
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
            f.setOperation(inferOperation(f));
        }

        boolean autoApply = DavisPreferenceUtil.isDiffAutoApply();
        boolean isFirstArrival = (mergedChangeSet == null);
        logger.debug("[DiffCtrl] onChangeSetParsed: isFirst={}, autoApply={}, files={}", isFirstArrival, autoApply, changeSet.getFiles().size());
        for (FileDiffInfo f : changeSet.getFiles()) {
            logger.debug("[DiffCtrl]   file: id={}, path={}, op={}, hunks={}, hasModifiedCode={}", f.getId(), f.getPath(), f.getOperation(), f.getHunks().size(), f.getModifiedCode() != null);
        }

        if (isFirstArrival) {
            // ── 첫 번째 ChangeSet 도착: 초기화 ──
            mergedChangeSet = changeSet;
            activeChangeSetId = changeSet.getId();

            this.editorManager = new DiffEditorManager(mergedChangeSet, autoApply);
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

            // autoApply: STREAM_END에서 일괄 적용하므로 여기서는 스킵
        } else {
            // ── 추가 ChangeSet 도착: 파일 병합 (같은 파일이면 hunk 추가) ──
            for (FileDiffInfo newFile : changeSet.getFiles()) {
                FileDiffInfo existingFile = null;
                for (FileDiffInfo existing : mergedChangeSet.getFiles()) {
                    if (existing.getPath() != null && existing.getPath().equals(newFile.getPath())) {
                        existingFile = existing;
                        break;
                    }
                }
                if (existingFile != null) {
                    // 같은 파일 → hunk 교체 (누적 아닌 덮어쓰기)
                    int oldHunkCount = existingFile.getHunks().size();

                    // decided hunk 확인 → 문서 복원 필요 여부
                    boolean hasDecided = false;
                    for (HunkInfo h : existingFile.getHunks()) {
                        if (!"pending".equals(h.getStatus())) {
                            hasDecided = true;
                            break;
                        }
                    }

                    // decided hunk가 있으면 원본 문서로 복원 (UI 스레드 필수)
                    // asyncExec 사용: syncExec은 UI 스레드가 바쁠 때 데드락 유발
                    boolean restored = false;
                    if (hasDecided && existingFile.getOriginalCode() != null) {
                        final IDocument doc = (editorManager != null)
                            ? editorManager.getDocumentForFile(existingFile.getId())
                            : null;
                        if (doc != null) {
                            final String origCode = existingFile.getOriginalCode();
                            suppressDocumentListener = true;
                            Display.getDefault().asyncExec(new Runnable() {
                                @Override
                                public void run() {
                                    try {
                                        doc.set(origCode);
                                    } finally {
                                        suppressDocumentListener = false;
                                    }
                                }
                            });
                            restored = true;
                        }
                    }

                    // hunk 교체
                    mergedChangeSet.setTotalHunks(
                        mergedChangeSet.getTotalHunks() - oldHunkCount + newFile.getHunks().size());
                    existingFile.setHunks(newFile.getHunks());

                    // modifiedCode / originalCode 갱신
                    if (newFile.getModifiedCode() != null) {
                        existingFile.setModifiedCode(newFile.getModifiedCode());
                    }
                    if (newFile.getOriginalCode() != null) {
                        existingFile.setOriginalCode(newFile.getOriginalCode());
                    }

                    logger.debug("[DiffCtrl] Replaced hunks for file: {}, old={}, new={}, decided={}, restored={}",
                        existingFile.getPath(), oldHunkCount, newFile.getHunks().size(), hasDecided, restored);
                } else {
                    // 새 파일 추가
                    mergedChangeSet.getFiles().add(newFile);
                    mergedChangeSet.setTotalHunks(
                        mergedChangeSet.getTotalHunks() + (newFile.getHunks() != null ? newFile.getHunks().size() : 0));
                }
            }

            // 병합된 ChangeSet을 DiffEngineClient 캐시에도 갱신
            client.updateChangeSet(mergedChangeSet);

            // 에디터 매니저에 새 파일 정보 갱신
            if (editorManager != null) {
                editorManager.updateChangeSet(mergedChangeSet);
            }

            // Diff 패널 다시 렌더링 (병합된 전체)
            showDiffPanel(mergedChangeSet);

            // 파일별 처리: 기존 파일은 detach→재부착, 새 파일은 신규 열기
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
            // asyncExec 사용: syncExec은 UI 스레드가 바쁠 때 데드락 유발
            // 기존 파일: detach 후 같은 UI 사이클 안에서 즉시 재부착
            // — openFileInEditor가 UI 스레드 감지 시 동기 실행되므로
            //   detach가 isAttached=false로 반영된 직후 풀 어태치 경로로 진입 (race 제거)
            if (!reattachFileIds.isEmpty()) {
                Display.getDefault().asyncExec(new Runnable() {
                    @Override
                    public void run() {
                        for (String fId : reattachFileIds) {
                            if (editorManager != null) {
                                editorManager.detachByFileId(fId);
                                logger.debug("[DiffCtrl] Detached editor for re-attach: {}", fId);
                            }
                        }
                        for (String fId : reattachFileIds) {
                            openFileInEditor(fId);
                            logger.debug("[DiffCtrl] Re-attached editor for merged file: {}", fId);
                        }
                    }
                });
            }

            // 새 파일 열기 (race 없음, 기존 비동기 경로 유지)
            for (String fId : newFileIds) {
                openFileInEditor(fId);
                logger.debug("[DiffCtrl] Opened new file in editor: {}", fId);
            }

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

        return subHunks;
    }

    private FileDiffInfo findFileByPathInMergedChangeSet(String path) {
        if (mergedChangeSet == null) return null;
        for (FileDiffInfo f : mergedChangeSet.getFiles()) {
            if (path != null && path.equals(f.getPath())) return f;
        }
        return null;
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
        // DC-602: 추적 중인 폴더 경로를 초기화해 컨트롤러 재사용/장기 세션 시 누적을 방지.
        aiCreatedFolders.clear();
    }
}
