package com.skax.davis.ui.chat.service;

import java.io.ByteArrayInputStream;
import java.net.URI;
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
import com.skax.davis.ui.chat.protocol.DiffAction;
import com.skax.davis.ui.chat.protocol.WebSocketMessage;
import com.skax.davis.ui.diff.model.ApplyFileContentNotification;
import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.CheckpointInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.diff.model.TurnReview;
import com.skax.davis.ui.diff.model.TurnStatusRenderPolicy;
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
    private final ChatWebSocketManager wsManager;  // DC-810: 머지 판정 chat RPC 송신 경로
    private final Browser browser;  // chatview.js 호출용
    private final Display display;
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

    // Diff Engine V2 (DC-603): 현재 활성 turn review.
    // V1 mergedChangeSet과 별도로 관리되며, V2 페이로드가 도착하면 활성화된다.
    // V2 흐름에서는 IDE가 디스크에 write/restore 하지 않고 reload/refresh만 한다.
    private volatile TurnReview activeTurnReview;
    private String activeTurnId;
    private String activeChatId;
    private String activeWorkspaceId;
    // V2 후속 (DC-603): 활성 turn에 대응하는 inline diff 시각화 manager. turn finalize 시 detach.
    private com.skax.davis.ui.chat.editor.v2.TurnInlineDiffManager activeTurnInlineDiff;
    // turnId → TurnReview 캐시. 확정된/과거 턴의 파일을 열 때도 변경 위치 이동 및
    // inline diff 표시를 위해 최근 수신한 turn_changes 를 turnId 별로 보관한다 (access-order LRU).
    // 히스토리 재전달(isReplay) 소비 시에도 이 캐시가 재구축된다. 저장하는 review 는 mutable —
    // onTurnStatus 의 in-place 갱신(finalized/status)이 캐시에도 반영되며 (확정 상태 표시 의도),
    // 표시 여부는 조회처의 shouldShowInlineDiffForOpen(files 유무)으로 검증한다.
    private final TurnReviewCache turnReviewCache = new TurnReviewCache();
    private final ObjectMapper objectMapper = new ObjectMapper();
    private volatile List<CheckpointInfo> lastCheckpoints = java.util.Collections.emptyList();

    // ──────────────────────────────────────────────
    //  내부 클래스
    // ──────────────────────────────────────────────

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
        // DC-863: reviewMode='external' 이면 davis 자체 diff UI(V1 스니펫 hunk accept/reject)
        // 를 렌더하지 않는다. 외부 플러그인이 자체 diff view + decideProposedDiff(turn 단위)
        // 로 검토하므로, davis 가 에디터에 스니펫 단위 버튼을 띄우면 안 된다. turn_changes 의
        // V2 패널/inline 도 reviewMode=external 분기에서 이미 생략되는데(onTurnChanges),
        // 스트리밍 중 도착하는 code_diff 의 V1 렌더가 누락 게이트되어 새던 갭을 막는다.
        if (isCurrentRequestExternalReviewMode()) {
            logger.info("[DC-863] reviewMode=external — skip V1 code_diff editor render (외부 view 위임)");
            return;
        }
        this.activeWorkspacePath = workspacePath;
        client.parse(rawDiff, workspacePath).thenAccept(changeSet -> {
            if (changeSet == null) {
                throw new RuntimeException("Failed to parse ChangeSet");
            }
            activeChangeSetId = changeSet.getId();
            boolean autoApply = DavisPreferenceUtil.isDiffAutoApply();

            // DiffEditorManager 초기화
            // [DC-929] 스트리밍 단계 V1 렌더는 미리보기 모드(diff 색칠만, navBar·Accept/Reject 버튼 없음).
            //          turn_changes 도착 시 V2 turn 패널이 검토를 인계(DC-914)하므로 V1 결정 UI 는 불필요.
            this.editorManager = new DiffEditorManager(changeSet, autoApply, true);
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
     *
     * <p>V1 legacy — DC-603 IDE V2 migration이 완료된 후 제거 예정.
     * V2 turn review가 활성 상태이면 no-op (Runtime이 디스크를 직접 다루므로).</p>
     */
    public void handleFileAccept(String fileId, String chatPanelStatus) {
        if (isV2Active()) {
            logger.debug("[DiffCtrl] handleFileAccept ignored: V2 turn active");
            return;
        }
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
     *
     * <p>V1 legacy — DC-603 IDE V2 migration이 완료된 후 제거 예정.
     * V2 turn review가 활성 상태이면 no-op.</p>
     */
    public void handleFileReject(String fileId, String chatPanelStatus) {
        if (isV2Active()) {
            logger.debug("[DiffCtrl] handleFileReject ignored: V2 turn active");
            return;
        }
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
        resetV2TurnReviewSession();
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
        if (mergedChangeSet == null && editorManager == null) {
            boolean hadV2 = activeTurnReview != null || activeTurnInlineDiff != null;
            if (hadV2) {
                resetV2TurnReviewSession();
            }
            return hadV2;
        }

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
        // DC-863: reviewMode='external' 이면 davis 자체 diff UI(V1 스니펫 hunk accept/reject)
        // 를 렌더하지 않는다. Runtime 은 edit_file 결과를 code_diff 로 스트리밍하고 IDE diff
        // engine 이 ChangeSet 으로 파싱해 본 콜백으로 전달하는데, 외부 IDE 가 자체 diff view +
        // decideProposedDiff(turn 단위)로 검토하는 external 모드에서는 davis 가 에디터에
        // 스니펫 단위 버튼을 띄우면 안 된다. (turn_changes 의 V2 패널/inline 은 onTurnChanges
        // 의 reviewMode=external 분기에서 이미 생략 — 본 게이트는 그 누락된 V1 경로를 막는다.)
        if (isCurrentRequestExternalReviewMode()) {
            logger.info("[DC-863] reviewMode=external — skip V1 ChangeSet editor render (외부 view 위임)");
            return;
        }

        // DC-914: 이미 V2 턴 검토가 활성이면 V1 DiffEditorManager(파일/hunk 단위 navBar·
        // Accept/Reject)를 새로 만들지 않는다. ADR-0002 턴 단위 모델에서 V1 navBar 의
        // Accept/Reject 는 isV2Active 가드로 이미 no-op 인 죽은 UI 이며, VS Code 처럼 턴 단위
        // 검토만 남겨야 한다. (턴 도착 후 늦게 오는 code_diff / detach 후 재생성 방지.)
        if (isV2Active()) {
            logger.debug("[DC-914] V2 turn active — skip V1 ChangeSet editor render (턴 단위 검토 위임)");
            return;
        }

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

            // [DC-929] 스트리밍 단계 V1 렌더는 미리보기 모드(diff 색칠만, navBar·Accept/Reject 버튼 없음).
            //          turn_changes 도착 시 V2 turn 패널이 검토를 인계(DC-914)하므로 V1 결정 UI 는 불필요.
            this.editorManager = new DiffEditorManager(mergedChangeSet, autoApply, true);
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
     *
     * <p>V1 legacy — DC-603. V2 turn review가 활성 상태이면 no-op (hunk 단위 결정 UI 자체가 제거됨).</p>
     */
    public void handleHunkDecide(String changeSetId, String fileId, String hunkId, String action) {
        if (isV2Active()) {
            logger.debug("[DiffCtrl] handleHunkDecide ignored: V2 turn active");
            return;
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
     *
     * <p>V1 legacy — DC-603. V2 turn review가 활성 상태이면 no-op. V2에서는
     * Runtime이 PENDING_DECISION 시점에 디스크 write를 끝낸 상태이며,
     * 사용자가 turn-level Accept/Reject로만 결정한다 (auto-apply 의미 제거됨).</p>
     */
    public void applyAllIfAutoApply() {
        if (isV2Active()) {
            logger.debug("[DiffCtrl] applyAllIfAutoApply ignored: V2 turn active");
            return;
        }
        if (!DavisPreferenceUtil.isDiffAutoApply()) return;
        if (mergedChangeSet == null) return;
        handleApplyAll(mergedChangeSet.getId());
    }

    /**
     * ChangeSet의 모든 변경 사항을 워크스페이스에 적용한다.
     *
     * @param changeSetId 적용할 ChangeSet ID
     *
     * <p>V1 legacy — DC-603. V2 turn review가 활성 상태이면 no-op.</p>
     */
    public void handleApplyAll(String changeSetId) {
        if (isV2Active()) {
            logger.debug("[DiffCtrl] handleApplyAll ignored: V2 turn active");
            return;
        }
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
     *
     * <p>V1 legacy — DC-603. V2 turn review가 활성 상태이면 no-op.</p>
     */
    public void handleCancel(String changeSetId) {
        if (isV2Active()) {
            logger.debug("[DiffCtrl] handleCancel ignored: V2 turn active");
            return;
        }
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
        resetV2TurnReviewSession();
        unregisterDocumentListeners();
        client.dispose();
        activeChangeSetId = null;
        mergedChangeSet = null;
        // DC-602: 추적 중인 폴더 경로를 초기화해 컨트롤러 재사용/장기 세션 시 누적을 방지.
        aiCreatedFolders.clear();
    }

    // ──────────────────────────────────────────────
    //  Diff Engine V2 (DC-603) — Turn Review Surface
    // ──────────────────────────────────────────────
    //
    // V2에서 Runtime은 디스크에 직접 write/restore를 완료한 상태로 IDE에 알린다.
    // IDE는 다음만 담당한다:
    //   1) TurnReviewPanel 렌더링 (preview + footer 턴 단위 버튼)
    //   2) affected file을 IFile.refreshLocal로 reload — 디스크 → editor buffer 동기화
    //   3) 사용자 선택을 turn/decide로 Runtime에 전달
    //
    // V2 경로에서는 document.set / IFile.setContents / IFile.delete / IFile.create 호출 금지.
    // V1 경로 (V1 페이로드 도착 시)는 그대로 유지된다.

    /**
     * Diff Engine V2 (DC-603): 현재 V2 turn review가 활성 상태인지 검사.
     *
     * <p>true 반환 시 V1 경로 메서드 ({@link #handleFileAccept}, {@link #handleFileReject},
     * {@link #handleApplyAll}, {@link #handleCancel}, {@link #handleHunkDecide},
     * {@link #applyAllIfAutoApply})는 모두 no-op이 되어야 한다. V2 흐름에서 IDE는
     * Turn Review Surface 역할만 하며 디스크 write/restore를 직접 수행하지 않는다.</p>
     */
    private boolean isV2Active() {
        return activeTurnReview != null;
    }

    private void resetV2TurnReviewSession() {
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
     * true 면 davis 는 자체 diff UI(V1 스니펫 / V2 패널·inline)를 렌더하지 않고 외부
     * 플러그인의 자체 view + decideProposedDiff 에 검토를 위임한다.
     *
     * <p>currentExternalReqId 는 handleSendMessageFromExternal 에서 chat 발신 직후
     * 설정되므로 code_diff 스트림 chunk 도착 시점에는 이미 바인딩돼 있다.</p>
     */
    private boolean isCurrentRequestExternalReviewMode() {
        String ext = this.currentExternalReqId;
        if (ext == null) {
            return false;
        }
        return com.skax.davis.ui.chat.bridge.ExternalChatBridge.getInstance().isReviewModeExternal(ext);
    }

    /**
     * DC-914: V2 턴 검토가 인계받을 때 스트리밍 중 생성된 V1 DiffEditorManager(파일/hunk
     * 단위 navBar·Accept/Reject)를 에디터에서 제거한다. ADR-0002 턴 단위 모델에서 V1 navBar
     * 의 Accept/Reject 는 isV2Active 가드로 이미 no-op 인 죽은 UI 이며, VS Code 처럼 턴 단위
     * 검토만 남겨 IDE 간 동작을 정합화한다.
     *
     * <p>onTurnChanges 는 UI 스레드가 아닐 수 있으므로(renderTurnReviewPanel 도 asyncExec)
     * 에디터 위젯을 만지는 detach 는 display.asyncExec 로 감싼다. renderTurnReviewPanel 보다
     * 먼저 enqueue 되어 V2 렌더 전에 V1 이 정리된다.</p>
     */
    private void detachV1EditorManagerForTurnTakeover() {
        display.asyncExec(() -> {
            if (editorManager != null) {
                try {
                    editorManager.detachAll();
                } catch (Exception e) {
                    logger.warn("[DC-914] V1 editorManager detach 실패: {}", e.getMessage());
                }
                editorManager = null;
                logger.info("[DC-914] V1 editorManager detached on V2 turn takeover (턴 단위 검토로 통일)");
            }
        });
    }

    @Override
    public void onTurnChanges(TurnReview review) {
        if (review == null) return;

        // 히스토리 재전달(재시작 후 과거 turn 복원) — 캐시 재구축 + read-only 박스 렌더만 수행.
        // 활성 turn 전환/외부 브릿지 캐시/V1 정리/에디터 동기화·inline 부착은 모두 생략한다.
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

        // DC-914: V2 턴 검토(inline)가 시작되면 스트리밍 중 생성된 V1 DiffEditorManager
        // (파일/hunk 단위 navBar·Accept/Reject)를 제거해 턴 단위 검토만 남긴다. VS Code 는
        // 이미 턴 단위만 표시하므로 Eclipse 를 그에 정합화한다. (external 은 위에서 early
        // return — DC-863 으로 V1 이 애초에 생성되지 않아 무관.)
        detachV1EditorManagerForTurnTakeover();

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
        if (review.isTerminal() || "RESOLVED_MANUALLY".equals(review.getStatus())) {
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
     * DC-1542 — 되돌리기가 불가능한 상황(예: 이미 다음 turn으로 넘어가 대상 turn이 더
     * 이상 활성이 아님)을 무반응 대신 토스트로 안내한다.
     */
    private void showToast(String message) {
        if (browser == null || message == null) return;
        final String msg = message;
        display.asyncExec(new Runnable() {
            @Override
            public void run() {
                try {
                    if (browser == null || browser.isDisposed()) return;
                    String js = "if (typeof showToast === 'function') {"
                        + " showToast('" + jsEscape(msg) + "'); }";
                    browser.execute(js);
                } catch (Exception e) {
                    logger.warn("[DC-1542] showToast dispatch failed: {}", e.getMessage());
                }
            }
        });
    }

    /**
     * 사용자가 V2 turn-level 버튼을 누른 직후 호출.
     *
     * <p>ADR-0002 — turn/decide RPC는 폐기됨. action 별로 신규 RPC에 매핑:</p>
     * <ul>
     *   <li>{@code accept} → {@code turn/ack} (USER_ACKED 등가)</li>
     *   <li>{@code reject} / {@code accept_current} / {@code mark_resolved} → {@code chat/rewind}
     *       (target=현 turn) — disk를 turn 시작 직전으로 복원하고 대화 history를 잘라낸다</li>
     * </ul>
     */
    public void handleTurnDecide(String turnId, String action) {
        if (turnId == null || action == null) return;
        TurnReview review = activeTurnReview;
        if (review == null || !turnId.equals(review.getTurnId())) {
            logger.warn("[DiffCtrl] handleTurnDecide ignored: turnId mismatch (active={}, requested={})",
                review != null ? review.getTurnId() : null, turnId);
            showToast("되돌리기 실패: 이미 다음 턴으로 넘어가 되돌릴 수 없습니다.");
            return;
        }
        String workspaceId = activeWorkspaceId;
        if (workspaceId == null) {
            workspaceId = review.getWorkspaceId();
        }
        String chatId = activeChatId != null ? activeChatId : review.getChatId();

        // ADR-0002 라우팅:
        //   accept   → turn/ack (USER_ACKED 등가 finalize)
        //   reject   → turn/reject (Soft Reject: 디스크만 원복, 대화 유지)
        //   accept_current / mark_resolved → chat/rewind (충돌 시점 직전으로 복원)
        if (DiffAction.DECISION_ACCEPT.equals(action)) {
            logger.info("[ADR-0002-IDE] turn/ack send: workspace={} chat={} turn={}",
                workspaceId, chatId, turnId);
            client.ackTurn(workspaceId, chatId, turnId).thenAccept(result -> {
                String status = getStringValue(result, "status");
                logger.info("[ADR-0002-IDE] turn/ack result: turn={} status={}", turnId, status);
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
                Boolean ok = (Boolean) result.get("ok");
                String error = getStringValue(result, "error");
                if (Boolean.FALSE.equals(ok)) {
                    logger.warn("[ADR-0002-IDE] turn/reject rejected: turn={} error={}", turnId, error);
                    return;
                }
                logger.info("[ADR-0002-IDE] turn/reject ok: turn={} restoredFiles={} toolMessagesPatched={}",
                    turnId, result.get("filesRestored"), result.get("toolMessagesPatched"));
                // 디스크가 원복됐으므로 외부 편집된 파일 IFile.refreshLocal 필요.
                Object filesObj = result.get("filesRestored");
                if (filesObj instanceof java.util.List) {
                    for (Object f : (java.util.List<?>) filesObj) {
                        if (f instanceof String) {
                            refreshLocalFile((String) f);
                        }
                    }
                }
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

        // accept_current / mark_resolved → 기존 chat/rewind 흐름.
        logger.info("[ADR-0002-IDE] chat/rewind send: workspace={} chat={} target={} (via action={})",
            workspaceId, chatId, turnId, action);
        rewindToTurn(workspaceId, chatId, turnId);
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
            showToast("되돌리기 실패: 이미 다음 턴으로 넘어가 되돌릴 수 없습니다.");
            return;
        }
        String workspaceId = activeWorkspaceId;
        if (workspaceId == null) {
            workspaceId = review.getWorkspaceId();
        }
        String chatId = activeChatId != null ? activeChatId : review.getChatId();

        List<String> filePaths = new ArrayList<>();
        filePaths.add(filePath);

        logger.info("[DC-976-IDE] turn/reject send (file-level): workspace={} chat={} turn={} file={}",
            workspaceId, chatId, turnId, filePath);
        client.rejectTurn(workspaceId, chatId, turnId, filePaths).thenAccept(result -> {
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
            if (filesObj instanceof java.util.List) {
                for (Object f : (java.util.List<?>) filesObj) {
                    if (f instanceof String) {
                        refreshLocalFile((String) f);
                    }
                }
            }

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
                    org.eclipse.core.resources.IFile file = resolveWorkspaceFile(absolutePath);
                    if (file == null || !file.exists()) {
                        logger.warn("[DC-603-IDE] openTurnReviewFile unresolved: turn={} path={} file={} exists={}",
                            turnId, absolutePath, file, file != null && file.exists());
                        return;
                    }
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
                    IWorkbenchPage page = PlatformUI.getWorkbench()
                        .getActiveWorkbenchWindow().getActivePage();
                    if (page != null) {
                        org.eclipse.ui.IEditorPart part = IDE.openEditor(page, file);
                        // 요청한 turnId 의 review 를 캐시에서 조회(활성/과거/확정 무관) → 첫 변경
                        // 위치로 이동 후 inline diff 부착. 파일클릭 경로는 확정된 턴도 표시(read-only 시각화).
                        TurnReview reviewForTurn = resolveReviewForTurn(turnId);
                        revealFirstChange(part, reviewForTurn, absolutePath);
                        // 구조화 페이로드의 대용량 ref(baseline)가 필요하면 해석 후 부착.
                        // 부착은 activeTurnInlineDiff 를 만지므로 UI 스레드로 되돌린다.
                        resolveStructuredRefsThen(reviewForTurn, () -> display.asyncExec(() ->
                            attachInlineDiffForOpenedFile(part, absolutePath, reviewForTurn)));
                    }
                } catch (Exception e) {
                    logger.error("[DiffCtrl] openTurnReviewFile failed for {}: {}", absolutePath, e.getMessage());
                }
            }
        });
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
                org.eclipse.core.resources.IFile file = root.getFile(ipath);
                if (file != null) return file;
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
     * 파일을 연 직후 첫 변경 hunk 위치로 커서/스크롤을 이동한다. 변경이 파일 아래쪽
     * 수천 줄에 있어도 바로 변경점이 보이게 한다. 데이터가 없거나 실패하면 최상단 유지(no-op).
     */
    private void revealFirstChange(org.eclipse.ui.IEditorPart part, TurnReview review, String absolutePath) {
        if (!(part instanceof org.eclipse.ui.texteditor.ITextEditor) || review == null) return;
        com.skax.davis.ui.diff.model.TurnFileChange match = null;
        for (com.skax.davis.ui.diff.model.TurnFileChange f : review.getFilesUnmodifiable()) {
            if (absolutePath.equals(f.getPath())) { match = f; break; }
        }
        if (match == null) return;
        // 구조화 변경 블록이 있으면 직접 소비, 없으면 diffText 파싱으로 폴백.
        int firstLine0 = com.skax.davis.ui.chat.editor.v2.StructuredChangeMapper.firstChangeLine0(match);
        if (firstLine0 < 0) {
            firstLine0 = computeFirstChangeLine0(match.getDiffText());
        }
        if (firstLine0 < 0) return;
        org.eclipse.ui.texteditor.ITextEditor textEditor = (org.eclipse.ui.texteditor.ITextEditor) part;
        try {
            org.eclipse.jface.text.IDocument doc =
                textEditor.getDocumentProvider().getDocument(textEditor.getEditorInput());
            if (doc == null) return;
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
    private void attachInlineDiffForOpenedFile(org.eclipse.ui.IEditorPart part, String absolutePath, TurnReview review) {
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
            logger.info("[DC-603-IDE] inline attach opened: turn={} path={}", review.getTurnId(), absolutePath);
            activeTurnInlineDiff.attach((org.eclipse.ui.texteditor.ITextEditor) part, match);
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
