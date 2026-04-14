package com.skax.davis.ui.chat.editor;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

import org.eclipse.jface.text.BadLocationException;
import org.eclipse.jface.text.IDocument;
import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.Position;
import org.eclipse.jface.text.source.Annotation;
import org.eclipse.jface.text.source.IAnnotationModel;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Layout;
import org.eclipse.ui.texteditor.ITextEditor;

import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.ChangeSetInfo;
import com.skax.davis.ui.diff.model.FileDiffInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 에디터에 Diff 시각화 컴포넌트(LineSpacing, PaintListener, CodeMining, NavigationBar)를
 * 부착/해제하는 오케스트레이터입니다.
 *
 * <p>자동 적용 모드(diffAutoApply=true)에서는 CodeMining(Hunk별 Accept/Reject 버튼)을 표시하지 않고,
 * 수동 모드(diffAutoApply=false)에서는 모든 컴포넌트를 표시합니다.</p>
 */
public class DiffEditorManager implements DiffPaintListener.ButtonClickCallback,
                                          DiffNavigationBar.NavigationCallback {

    private static final Logger logger = LoggerFactory.getLogger(DiffEditorManager.class);
    private static final String DIFF_INSERT_ANNOTATION_TYPE = "org.eclipse.ui.workbench.texteditor.info";

    // ──────────────────────────────────────────────
    //  에디터별 상태
    // ──────────────────────────────────────────────

    private static class EditorState {
        ITextEditor editor;
        ITextViewer textViewer;
        FileDiffInfo fileDiff;
        DiffLineSpacingProvider spacingProvider;
        org.eclipse.swt.custom.LineBackgroundListener lineBackgroundListener;
        java.util.Set<Integer> insertLines = new java.util.HashSet<>(); // LineBackgroundListener용
        DiffPaintListener paintListener;
        DiffNavigationBar navBar;
        List<Annotation> annotations = new ArrayList<>();
        Composite originalParent;
        Layout originalLayout;
        Object originalLayoutData; // StyledText의 원래 layoutData
        int originalLeftMargin; // setLeftMargin 원복용
        org.eclipse.ui.IPropertyListener saveListener; // Ctrl+S 감지용
    }

    // key: fileId
    private final Map<String, EditorState> editorStates = new HashMap<>();
    private ChangeSetInfo changeSet;
    private final boolean isAutoApply;

    private int currentFileIndex = 0;
    private int currentHunkIndex = 0;

    /** DCI-667: 스트리밍 중 인라인 버튼 클릭을 무시하기 위한 플래그 */
    private volatile boolean decisionEnabled = true;

    // ──────────────────────────────────────────────
    //  콜백
    // ──────────────────────────────────────────────

    /** DiffController와의 콜백 인터페이스 */
    public interface EditorManagerCallback {
        void onHunkDecided(String fileId, String hunkId, String action);
        void onFileDecided(String fileId, String action);
        void onAllDecided();
        /** document 변경 전후 호출 — DiffController의 suppressDocumentListener 제어 */
        default void onBeforeDocumentChange() {}
        default void onAfterDocumentChange() {}
        /** navBar에서 파일 단위 Accept/Reject 요청 시 DiffController 경유 */
        default void onFileAcceptRequested(String fileId) {}
        default void onFileRejectRequested(String fileId) {}
    }

    private EditorManagerCallback managerCallback;

    // ──────────────────────────────────────────────
    //  생성자
    // ──────────────────────────────────────────────

    public DiffEditorManager(ChangeSetInfo changeSet, boolean isAutoApply) {
        this.changeSet = changeSet;
        this.isAutoApply = isAutoApply;
    }

    public void setManagerCallback(EditorManagerCallback callback) {
        this.managerCallback = callback;
    }

    /** 병합된 ChangeSet으로 갱신 (추가 파일 도착 시) + 기존 navBar 파일 수 갱신 */
    public void updateChangeSet(ChangeSetInfo merged) {
        this.changeSet = merged;
        // 기존에 부착된 에디터의 navBar 파일 수를 갱신 (UI 스레드에서)
        Display.getDefault().asyncExec(new Runnable() {
            @Override
            public void run() {
                int totalFiles = merged.getFiles().size();
                for (Map.Entry<String, EditorState> entry : editorStates.entrySet()) {
                    EditorState state = entry.getValue();
                    if (state.navBar != null && !state.navBar.isDisposed()) {
                        int fileIndex = getFileIndex(entry.getKey()) + 1;
                        String fileName = getFileName(state.fileDiff.getPath());
                        state.navBar.updateFileInfo(fileIndex, totalFiles, fileName);
                    }
                }
            }
        });
    }


    // ──────────────────────────────────────────────
    //  attachToEditor
    // ──────────────────────────────────────────────

    /**
     * 에디터에 Diff 시각화 컴포넌트를 부착합니다.
     *
     * @param editor   대상 텍스트 에디터
     * @param fileDiff 파일별 Diff 정보
     */
    public void attachToEditor(ITextEditor editor, FileDiffInfo fileDiff) {
        // [TIMING] T3: attachToEditor 시작
        long t3 = System.currentTimeMillis();
        long t0ref = com.skax.davis.ui.chat.service.DiffController.getTimingSendMs();
        System.out.println("[TIMING] T3 attachToEditor START +" + (t3 - t0ref) + "ms (" + fileDiff.getPath() + ")");

        String fileId = fileDiff.getId();

        // 이미 부착된 경우 스킵
        if (editorStates.containsKey(fileId)) {
            logger.debug("Editor already attached for fileId: {}", fileId);
            return;
        }

        EditorState state = new EditorState();
        state.editor = editor;
        state.fileDiff = fileDiff;

        // 1. ITextViewer 획득
        ITextViewer textViewer = getTextViewer(editor);
        if (textViewer == null) {
            logger.warn("Cannot obtain ITextViewer from editor for file: {}", fileDiff.getPath());
            return;
        }
        state.textViewer = textViewer;

        // 2. StyledText widget
        StyledText widget = textViewer.getTextWidget();
        if (widget == null || widget.isDisposed()) {
            logger.warn("StyledText widget is null or disposed for file: {}", fileDiff.getPath());
            return;
        }

        // 3. leftMargin 확보 (+/- 기호 영역)
        state.originalLeftMargin = widget.getLeftMargin();
        widget.setLeftMargin(15);

        // 4. DiffLineSpacingProvider
        state.spacingProvider = new DiffLineSpacingProvider();
        widget.setLineSpacingProvider(state.spacingProvider);

        // 4. DiffPaintListener
        state.paintListener = new DiffPaintListener(widget);
        widget.addPaintListener(state.paintListener);

        // 5. Hunk 데이터로 spacing/paint 설정
        setupHunkVisuals(state, fileDiff, widget);

        // 6. IAnnotationModel — 미사용 (초록 배경은 LineBackgroundListener로 처리)

        // 7. Accept/Reject 버튼 가상 라인 (수동 모드만)
        if (!isAutoApply) {
            setupButtonLines(state, fileDiff, widget);
        }

        // 8. NavigationBar
        setupNavigationBar(state, widget);

        editorStates.put(fileId, state);

        // 9. Ctrl+S 감지 — 저장 시 pending hunk를 Accept 처리 (수동 모드만)
        if (!isAutoApply) {
            final String fId = fileId;
            org.eclipse.ui.IPropertyListener saveListener = new org.eclipse.ui.IPropertyListener() {
                @Override
                public void propertyChanged(Object source, int propId) {
                    if (propId == org.eclipse.ui.IWorkbenchPartConstants.PROP_DIRTY) {
                        if (source instanceof ITextEditor && !((ITextEditor) source).isDirty()) {
                            EditorState s = editorStates.get(fId);
                            if (s != null && hasPendingHunks(s) && managerCallback != null) {
                                managerCallback.onFileAcceptRequested(fId);
                            }
                        }
                    }
                }
            };
            editor.addPropertyListener(saveListener);
            state.saveListener = saveListener;
        }

        // 최초 포커스: 해당 파일의 첫 hunk에 포커스 인디케이터 설정
        // navigateToCurrentHunk()는 전역 currentFileIndex에 의존하므로 사용하지 않는다.
        if (!fileDiff.getHunks().isEmpty()) {
            HunkInfo firstHunk = fileDiff.getHunks().get(0);
            if ("pending".equals(firstHunk.getStatus())) {
                int first = getFirstInsertLine(firstHunk);
                int last = getLastInsertLine(firstHunk);
                if (first < 0 && last < 0) {
                    // delete-only hunk → anchor 기준 포커스 (delete 엔트리가 topY 확장)
                    int anchor = findPostDeleteAnchorLine(firstHunk);
                    if (anchor >= 0) {
                        first = anchor;
                        last = anchor > 0 ? anchor - 1 : 0;
                    } else {
                        first = getFirstChangeLine(firstHunk);
                        last = getLastChangeLine(firstHunk);
                    }
                } else {
                    if (first < 0) first = getFirstChangeLine(firstHunk);
                    if (last < 0) last = getLastChangeLine(firstHunk);
                }
                if (first >= 0 && last >= 0 && state.paintListener != null) {
                    state.paintListener.setFocusedHunk(firstHunk.getId(), first, last);
                }
            }
        }
        // widget redraw
        if (!widget.isDisposed()) {
            widget.redraw();
        }

        // [TIMING] T4: attachToEditor 완료
        long t4 = System.currentTimeMillis();
        System.out.println("[TIMING] T4 attachToEditor END +" + (t4 - t0ref) + "ms (" + fileDiff.getPath() + ", 시각화 " + (t4 - t3) + "ms)");

        logger.debug("Attached diff visuals to editor for file: {} (fileId: {})", fileDiff.getPath(), fileId);
        printVisualsState("attachToEditor", fileId, state);
    }

    // ──────────────────────────────────────────────
    //  ITextViewer 획득
    // ──────────────────────────────────────────────

    /**
     * ITextEditor에서 ITextViewer(ISourceViewer)를 리플렉션으로 획득합니다.
     * AbstractTextEditor.getSourceViewer()는 protected이므로 리플렉션이 필요합니다.
     */
    private ITextViewer getTextViewer(ITextEditor editor) {
        try {
            // AbstractTextEditor.getSourceViewer() 리플렉션 호출
            Method method = findMethod(editor.getClass(), "getSourceViewer");
            if (method != null) {
                method.setAccessible(true);
                Object result = method.invoke(editor);
                if (result instanceof ITextViewer) {
                    return (ITextViewer) result;
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to get ITextViewer via reflection: {}", e.getMessage());
        }
        return null;
    }

    /**
     * 클래스 계층을 탐색하여 메서드를 찾습니다.
     */
    private Method findMethod(Class<?> clazz, String methodName) {
        Class<?> current = clazz;
        while (current != null) {
            try {
                return current.getDeclaredMethod(methodName);
            } catch (NoSuchMethodException e) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    // ──────────────────────────────────────────────
    //  Hunk → 에디터 라인 시각화
    // ──────────────────────────────────────────────

    /**
     * Hunk 데이터를 spacing/paint로 변환합니다.
     * delete 라인이 있는 Hunk에 대해:
     * - insert 첫 라인 위에 spacing 확보
     * - 해당 spacing에 paint entry 등록
     */
    private void setupHunkVisuals(EditorState state, FileDiffInfo fileDiff, StyledText widget) {
        int lineHeight = widget.getLineHeight();

        // insert 라인 번호 수집 (LineBackgroundListener용) — EditorState에 저장하여 hunk별 제거 가능
        state.insertLines.clear();

        for (HunkInfo hunk : fileDiff.getHunks()) {
            List<String> deleteLines = new ArrayList<>();
            int firstInsertLine = -1;

            for (ChangeInfo change : hunk.getChanges()) {
                if ("delete".equals(change.getType())) {
                    deleteLines.add(change.getContent());
                }
                if ("insert".equals(change.getType()) && firstInsertLine == -1) {
                    if (change.getNewLineNumber() != null) {
                        firstInsertLine = change.getNewLineNumber() - 1;
                    }
                }
                if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                    state.insertLines.add(change.getNewLineNumber() - 1);
                }
            }

            if (!deleteLines.isEmpty() && firstInsertLine >= 0) {
                int anchorLine = firstInsertLine > 0 ? firstInsertLine - 1 : 0;
                state.spacingProvider.setSpacing(anchorLine, deleteLines.size(), lineHeight);

                state.paintListener.addDeleteEntry(
                    new DiffPaintListener.DeleteLineEntry(firstInsertLine, deleteLines, hunk.getId()));
            } else if (!deleteLines.isEmpty()) {
                // delete-only hunk: 삭제 블록 이후 첫 context 라인을 anchor로 사용
                // spacing = delete + button(1줄), delete를 위로 밀어 아래에 버튼 공간 확보
                int postDeleteAnchor = findPostDeleteAnchorLine(hunk);
                if (postDeleteAnchor >= 0) {
                    int spacingLine = postDeleteAnchor > 0 ? postDeleteAnchor - 1 : 0;
                    state.spacingProvider.setSpacing(spacingLine, deleteLines.size() + 1, lineHeight);
                    DiffPaintListener.DeleteLineEntry entry =
                        new DiffPaintListener.DeleteLineEntry(postDeleteAnchor, deleteLines, hunk.getId());
                    entry.bottomPadding = lineHeight;
                    state.paintListener.addDeleteEntry(entry);
                }
            }
            System.out.println("[임시..이관국] setupHunkVisuals: hunkId=" + hunk.getId()
                + " deleteCount=" + deleteLines.size()
                + " firstInsertLine=" + firstInsertLine);
        }

        // PaintListener에 insert 라인 참조 전달 ("+" 기호 그리기용)
        state.paintListener.setInsertLines(state.insertLines);

        // LineBackgroundListener — 소스 뷰어 syntax highlighting 이후에도 배경색 유지
        if (!state.insertLines.isEmpty()) {
            Color editorBg = widget.getBackground();
            boolean isDark = (editorBg.getRed() + editorBg.getGreen() + editorBg.getBlue()) / 3 < 128;
            final Color insertBg = isDark
                ? new Color(widget.getDisplay(), 40, 56, 40)
                : new Color(widget.getDisplay(), 220, 255, 220);
            final java.util.Set<Integer> linesRef = state.insertLines; // 참조 — hunk accept 시 set에서 제거하면 즉시 반영

            org.eclipse.swt.custom.LineBackgroundListener listener =
                new org.eclipse.swt.custom.LineBackgroundListener() {
                    @Override
                    public void lineGetBackground(org.eclipse.swt.custom.LineBackgroundEvent event) {
                        int line = widget.getLineAtOffset(event.lineOffset);
                        if (linesRef.contains(line)) {
                            event.lineBackground = insertBg;
                        }
                    }
                };
            widget.addLineBackgroundListener(listener);
            state.lineBackgroundListener = listener;
        }
    }

    // ──────────────────────────────────────────────
    //  Insert 라인 Annotation (초록 배경)
    // ──────────────────────────────────────────────

    private void setupInsertAnnotations(EditorState state, ITextEditor editor, FileDiffInfo fileDiff) {
        try {
            IAnnotationModel model = editor.getDocumentProvider()
                .getAnnotationModel(editor.getEditorInput());
            IDocument document = editor.getDocumentProvider()
                .getDocument(editor.getEditorInput());
            if (model == null || document == null) return;

            for (HunkInfo hunk : fileDiff.getHunks()) {
                for (ChangeInfo change : hunk.getChanges()) {
                    if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                        int lineNumber = change.getNewLineNumber() - 1; // 0-based
                        if (lineNumber >= 0 && lineNumber < document.getNumberOfLines()) {
                            int offset = document.getLineOffset(lineNumber);
                            int length = document.getLineLength(lineNumber);
                            Annotation annotation = new Annotation(
                                DIFF_INSERT_ANNOTATION_TYPE, false, "Diff: 추가됨 (hunk=" + hunk.getId() + ")");
                            model.addAnnotation(annotation, new Position(offset, length));
                            state.annotations.add(annotation);
                        }
                    }
                }
            }
        } catch (Exception e) {
            logger.error("Failed to setup insert annotations: {}", e.getMessage());
        }
    }

    // ──────────────────────────────────────────────
    //  CodeMining 설정
    // ──────────────────────────────────────────────

    private void setupButtonLines(EditorState state, FileDiffInfo fileDiff, StyledText widget) {
        String fileId = fileDiff.getId();
        int lineHeight = widget.getLineHeight();

        state.paintListener.setButtonCallback(this);

        for (HunkInfo hunk : fileDiff.getHunks()) {
            int lastInsertLine = -1;
            for (ChangeInfo change : hunk.getChanges()) {
                if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                    lastInsertLine = change.getNewLineNumber() - 1;
                }
            }
            if (lastInsertLine >= 0) {
                // 버튼 가상 라인: hunk 마지막 insert 라인 아래에 1줄 spacing 확보
                state.spacingProvider.setSpacing(lastInsertLine, 1, lineHeight);
                state.paintListener.addButtonEntry(
                    new DiffPaintListener.ButtonLineEntry(lastInsertLine, fileId, hunk.getId()));
                System.out.println("[임시..이관국] setupButtonLines: hunkId=" + hunk.getId()
                    + " buttonAnchor=" + lastInsertLine + " aboveAnchor=false");
            } else {
                // delete-only hunk: delete spacing에 포함 (별도 spacing 불필요)
                // 버튼은 anchor 위(delete 직후)에 표시
                int postDeleteAnchor = findPostDeleteAnchorLine(hunk);
                if (postDeleteAnchor >= 0) {
                    DiffPaintListener.ButtonLineEntry btnEntry =
                        new DiffPaintListener.ButtonLineEntry(postDeleteAnchor, fileId, hunk.getId());
                    btnEntry.aboveAnchor = true;
                    state.paintListener.addButtonEntry(btnEntry);
                    System.out.println("[임시..이관국] setupButtonLines: hunkId=" + hunk.getId()
                        + " buttonAnchor=" + postDeleteAnchor + " aboveAnchor=true");
                }
            }
        }
    }

    // ──────────────────────────────────────────────
    //  NavigationBar 부착
    // ──────────────────────────────────────────────

    private void setupNavigationBar(EditorState state, StyledText widget) {
        Composite sourceViewerComposite = widget.getParent();
        Composite editorArea = sourceViewerComposite.getParent();

        // 기존 navBar가 이미 있으면 제거 (이전 세션 잔존 방지)
        for (org.eclipse.swt.widgets.Control child : editorArea.getChildren()) {
            if (child instanceof DiffNavigationBar && !child.isDisposed()) {
                child.dispose();
            }
        }

        state.originalParent = editorArea;
        state.originalLayout = editorArea.getLayout();
        state.originalLayoutData = sourceViewerComposite.getLayoutData();

        // 에디터 영역에 GridLayout 적용 (SourceViewer 컴포지트는 그대로 유지)
        GridLayout gridLayout = new GridLayout(1, false);
        gridLayout.marginHeight = 0;
        gridLayout.marginWidth = 0;
        gridLayout.verticalSpacing = 0;
        editorArea.setLayout(gridLayout);
        sourceViewerComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        // NavigationBar 생성 + 부착 (에디터 영역 하단)
        state.navBar = new DiffNavigationBar(editorArea, SWT.NONE);
        state.navBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        state.navBar.setCallback(this);

        // 파일 정보 설정
        int fileIndex = getFileIndex(state.fileDiff.getId()) + 1;
        int totalFiles = changeSet.getFiles().size();
        String fileName = getFileName(state.fileDiff.getPath());
        state.navBar.updateFileInfo(fileIndex, totalFiles, fileName);

        // Hunk 정보 설정
        int totalHunks = state.fileDiff.getHunks().size();
        state.navBar.updateHunkInfo(1, totalHunks);

        editorArea.layout(true);
    }

    // ──────────────────────────────────────────────
    //  detachFromEditor / detachAll
    // ──────────────────────────────────────────────

    /**
     * 특정 에디터에서 모든 Diff 시각화 컴포넌트를 제거합니다.
     */
    public void detachFromEditor(ITextEditor editor) {
        String fileId = findFileIdByEditor(editor);
        if (fileId != null) {
            detachByFileId(fileId);
        }
    }

    /**
     * fileId로 에디터에서 Diff 시각화 컴포넌트를 제거합니다.
     */
    public void detachByFileId(String fileId) {
        EditorState state = editorStates.remove(fileId);
        if (state == null) return;

        detachState(state);

        logger.debug("Detached diff visuals from editor for fileId: {}", fileId);
    }

    /**
     * 모든 에디터에서 Diff 시각화 컴포넌트를 제거합니다.
     */
    public void detachAll() {
        for (EditorState state : editorStates.values()) {
            detachState(state);
        }
        editorStates.clear();

        System.out.println("[임시..이관국] detachAll: editorStates 수=" + editorStates.size());
        logger.debug("Detached all diff visuals");
    }

    private void detachState(EditorState state) {
        try {
            // saveListener 제거
            if (state.editor != null && state.saveListener != null) {
                state.editor.removePropertyListener(state.saveListener);
                state.saveListener = null;
            }

            StyledText widget = null;
            if (state.textViewer != null) {
                widget = state.textViewer.getTextWidget();
            }

            // leftMargin 원복
            if (widget != null && !widget.isDisposed()) {
                widget.setLeftMargin(state.originalLeftMargin);
            }

            // spacing provider 제거
            if (widget != null && !widget.isDisposed()) {
                widget.setLineSpacingProvider(null);
            }

            // paint listener 제거
            if (widget != null && !widget.isDisposed() && state.paintListener != null) {
                widget.removePaintListener(state.paintListener);
            }
            if (state.paintListener != null) {
                state.paintListener.dispose();
            }

            // LineBackgroundListener 제거 + 배경색 초기화
            if (widget != null && !widget.isDisposed() && state.lineBackgroundListener != null) {
                widget.removeLineBackgroundListener(state.lineBackgroundListener);
                // 전체 라인 배경 초기화
                widget.setLineBackground(0, widget.getLineCount(), null);
            }

            // annotation 제거
            removeAnnotations(state);


            // nav bar dispose
            if (state.navBar != null && !state.navBar.isDisposed()) {
                state.navBar.dispose();
            }

            // 에디터 영역 레이아웃 복원 (grandparent)
            if (state.originalParent != null && !state.originalParent.isDisposed()) {
                if (state.originalLayout != null) {
                    state.originalParent.setLayout(state.originalLayout);
                }
                // sourceViewerComposite의 layoutData 복원 (GridData → 원래 값)
                if (widget != null && !widget.isDisposed()) {
                    Composite sourceViewerComposite = widget.getParent();
                    if (sourceViewerComposite != null && !sourceViewerComposite.isDisposed()) {
                        sourceViewerComposite.setLayoutData(state.originalLayoutData);
                    }
                }
                state.originalParent.layout(true);
            }

            // widget redraw
            if (widget != null && !widget.isDisposed()) {
                widget.redraw();
            }
        } catch (Exception e) {
            logger.error("Error during detach: {}", e.getMessage());
        }
    }

    private void removeAnnotations(EditorState state) {
        try {
            if (state.editor == null || state.annotations.isEmpty()) return;

            IAnnotationModel model = state.editor.getDocumentProvider()
                .getAnnotationModel(state.editor.getEditorInput());
            if (model != null) {
                for (Annotation annotation : state.annotations) {
                    model.removeAnnotation(annotation);
                }
            }
            state.annotations.clear();
        } catch (Exception e) {
            logger.error("Failed to remove annotations: {}", e.getMessage());
        }
    }

    // ──────────────────────────────────────────────
    //  Hunk Accept / Reject
    // ──────────────────────────────────────────────

    /**
     * Hunk를 수락합니다 (가상 라인만 제거, IDocument 수정 없음).
     * 에디터에는 이미 새 코드가 들어있으므로 삭제 라인 시각화만 해제합니다.
     */
    public void handleHunkAccept(String fileId, String hunkId) {
        EditorState state = editorStates.get(fileId);
        if (state == null) return;

        HunkInfo hunk = findHunk(state.fileDiff, hunkId);
        if (hunk == null) return;

        hunk.setStatus("accepted");

        // 빨강 가상 라인 제거 (spacing + paint)
        removeSpacingForHunk(state, hunk);
        state.paintListener.removeDeleteEntriesByHunkId(hunkId);

        // 초록 배경 제거 (insertLines에서 해당 hunk 라인 제거 → LineBackgroundListener 즉시 반영)
        for (ChangeInfo change : hunk.getChanges()) {
            if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                state.insertLines.remove(change.getNewLineNumber() - 1);
            }
        }

        // Annotation 제거
        removeAnnotationsForHunk(state, hunk);

        // 버튼 가상 라인 제거 (spacing + paintEntry)
        removeButtonSpacingForHunk(state, hunk);
        state.paintListener.removeButtonEntriesByHunkId(hunkId);

        // 포커스 인디케이터 정리
        state.paintListener.clearFocusedHunk();

        // widget redraw
        redrawWidget(state);

        // NavigationBar 갱신
        updateNavigationBarForState(state);

        // 콜백
        if (managerCallback != null) {
            managerCallback.onHunkDecided(fileId, hunkId, "accept");
        }
        System.out.println("[임시..이관국] Hunk accepted: fileId=" + fileId + ", hunkId=" + hunkId);
        logger.debug("Hunk accepted: fileId={}, hunkId={}", fileId, hunkId);
    }

    /**
     * Hunk를 거부합니다 (IDocument에서 insert 라인 삭제 + 원래 delete 라인 복원).
     */
    public void handleHunkReject(String fileId, String hunkId) {
        EditorState state = editorStates.get(fileId);
        if (state == null) return;

        HunkInfo hunk = findHunk(state.fileDiff, hunkId);
        if (hunk == null) return;

        // document 변경 전 suppress
        if (managerCallback != null) managerCallback.onBeforeDocumentChange();

        try {
            // document 수정 + 후속 hunk delta 보정
            restoreAndAdjustDelta(state, hunk);

            // Hunk 상태 갱신
            hunk.setStatus("rejected");

            // 시각화 전체 재구성
            reattachFileVisuals(fileId);

        } finally {
            if (managerCallback != null) managerCallback.onAfterDocumentChange();
        }

        // 콜백
        if (managerCallback != null) {
            managerCallback.onHunkDecided(fileId, hunkId, "reject");
        }
        System.out.println("[임시..이관국] Hunk rejected (reattach): fileId=" + fileId + ", hunkId=" + hunkId);
        logger.debug("Hunk rejected (reattach): fileId={}, hunkId={}", fileId, hunkId);
    }

    /**
     * 파일 전체의 모든 Hunk를 Accept합니다.
     */
    /** 특정 파일이 에디터에 부착되어 있는지 확인 */
    public boolean isAttached(String fileId) {
        return editorStates.containsKey(fileId);
    }

    /**
     * fileId에 해당하는 에디터의 IDocument를 반환한다.
     * 문서 복원(originalCode로 전체 교체) 시 사용.
     */
    public IDocument getDocumentForFile(String fileId) {
        EditorState state = editorStates.get(fileId);
        if (state == null || state.editor == null) return null;
        try {
            return state.editor.getDocumentProvider()
                .getDocument(state.editor.getEditorInput());
        } catch (Exception e) {
            return null;
        }
    }

    public void handleFileAccept(String fileId) {
        EditorState state = editorStates.get(fileId);
        if (state == null) return;

        // 각 hunk를 개별 Accept 처리 (시각 정리 + CodeMining "✓ Accepted")
        for (HunkInfo hunk : state.fileDiff.getHunks()) {
            if ("pending".equals(hunk.getStatus())) {
                handleHunkAccept(fileId, hunk.getId());
            }
        }

        // 네비게이션 바 Accept/Reject 비활성
        if (state.navBar != null && !state.navBar.isDisposed()) {
            state.navBar.disableDecisionButtons();
        }

        if (managerCallback != null) {
            managerCallback.onFileDecided(fileId, "accept");
        }
    }

    /**
     * 인터랙티브 요소만 제거합니다 (CodeMining, +/- 기호).
     * 배경 음영(spacing, paint, annotation)과 네비게이션 바 자체는 유지합니다.
     * 네비게이션 바의 Accept/Reject 버튼만 비활성화합니다.
     */
    public void removeInteractiveElements(String fileId) {
        EditorState state = editorStates.get(fileId);
        if (state == null) return;

        // 네비게이션 바 Accept/Reject 비활성
        if (state.navBar != null && !state.navBar.isDisposed()) {
            state.navBar.disableDecisionButtons();
        }

        // widget redraw
        redrawWidget(state);

        logger.debug("Removed interactive elements for fileId: {}", fileId);
    }

    /**
     * 모든 파일의 인터랙티브 요소를 제거합니다 (배경 음영은 유지).
     */
    public void removeAllInteractiveElements() {
        for (String fileId : editorStates.keySet()) {
            removeInteractiveElements(fileId);
        }
    }

    /**
     * pending hunk를 역순으로 restoreAndAdjustDelta 실행.
     * 시각화는 건드리지 않는다. reattachFileVisuals와 함께 사용.
     */
    private void restorePendingHunksReverse(EditorState state) {
        List<HunkInfo> pendingHunks = new ArrayList<HunkInfo>();
        for (HunkInfo hunk : state.fileDiff.getHunks()) {
            if ("pending".equals(hunk.getStatus())) {
                pendingHunks.add(hunk);
            }
        }
        // 역순 (아래쪽 hunk부터 → 위쪽 라인 번호 영향 없음)
        for (int i = pendingHunks.size() - 1; i >= 0; i--) {
            HunkInfo hunk = pendingHunks.get(i);
            restoreAndAdjustDelta(state, hunk);
            hunk.setStatus("rejected");
        }
    }

    /**
     * 파일 전체의 모든 pending Hunk를 역순 Reject합니다.
     * Accept된 hunk의 코드는 보존됩니다.
     */
    public void handleFileReject(String fileId) {
        EditorState state = editorStates.get(fileId);
        if (state == null) return;

        // document 변경 전 suppress (documentListener 오발동 방지)
        if (managerCallback != null) managerCallback.onBeforeDocumentChange();

        try {
            // pending hunk만 역순 reject + 시각화 재구성
            restorePendingHunksReverse(state);
            reattachFileVisuals(fileId);
        } finally {
            if (managerCallback != null) managerCallback.onAfterDocumentChange();
        }

        if (managerCallback != null) {
            managerCallback.onFileDecided(fileId, "reject");
        }
    }

    /**
     * pending hunk만 역순 reject + 시각화 재구성.
     * Accept된 hunk는 보존된다.
     * @return pending hunk가 있었으면 true
     */
    public boolean rejectPendingHunksAndReattach(String fileId) {
        EditorState state = editorStates.get(fileId);
        if (state == null) return false;

        boolean hasPending = false;
        for (HunkInfo hunk : state.fileDiff.getHunks()) {
            if ("pending".equals(hunk.getStatus())) {
                hasPending = true;
                break;
            }
        }
        if (!hasPending) return false;

        restorePendingHunksReverse(state);
        reattachFileVisuals(fileId);
        return true;
    }

    // ──────────────────────────────────────────────
    //  Hunk Reject — IDocument 복원
    // ──────────────────────────────────────────────

    /**
     * Reject 시 IDocument에서 insert 라인을 삭제하고 원래 delete 라인을 복원합니다.
     */
    private void restoreOriginalCode(EditorState state, HunkInfo hunk) {
        try {
            IDocument document = state.editor.getDocumentProvider()
                .getDocument(state.editor.getEditorInput());
            if (document == null) return;

            // insert 라인 범위 계산
            int firstInsertLine = -1;
            int lastInsertLine = -1;
            List<String> deleteContents = new ArrayList<>();

            for (ChangeInfo change : hunk.getChanges()) {
                if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                    int line = change.getNewLineNumber() - 1; // 0-based
                    if (firstInsertLine == -1) {
                        firstInsertLine = line;
                    }
                    lastInsertLine = line;
                }
                if ("delete".equals(change.getType())) {
                    deleteContents.add(change.getContent());
                }
            }

            if (firstInsertLine < 0) {
                // delete-only hunk: 삭제된 라인을 post-delete anchor 위치에 삽입
                if (!deleteContents.isEmpty()) {
                    int anchorLine = findPostDeleteAnchorLine(hunk);
                    if (anchorLine >= 0 && anchorLine < document.getNumberOfLines()) {
                        int insertOffset = document.getLineOffset(anchorLine);
                        StringBuilder restoreText = new StringBuilder();
                        for (String line : deleteContents) {
                            restoreText.append(line).append("\n");
                        }
                        document.replace(insertOffset, 0, restoreText.toString());
                    }
                }
                return;
            }

            // insert 라인 영역의 offset/length 계산
            int startOffset = document.getLineOffset(firstInsertLine);
            int endOffset;
            if (lastInsertLine + 1 < document.getNumberOfLines()) {
                endOffset = document.getLineOffset(lastInsertLine + 1);
            } else {
                endOffset = document.getLength();
            }
            int replaceLength = endOffset - startOffset;

            // 복원할 텍스트 (delete 라인들)
            StringBuilder restoreText = new StringBuilder();
            for (String line : deleteContents) {
                restoreText.append(line).append("\n");
            }

            // IDocument 수정
            document.replace(startOffset, replaceLength, restoreText.toString());

        } catch (BadLocationException e) {
            logger.error("Failed to restore original code for hunk {}: {}", hunk.getId(), e.getMessage());
        } catch (Exception e) {
            logger.error("Error restoring code for hunk {}: {}", hunk.getId(), e.getMessage());
        }
    }

    /**
     * document 수정(insert 라인 삭제 + delete 라인 복원) + 후속 hunk의 newLineNumber delta 보정.
     * 시각화는 건드리지 않는다. reattachFileVisuals와 함께 사용.
     * @return delta (복원된 delete 라인 수 - 삭제된 insert 라인 수)
     */
    private int restoreAndAdjustDelta(EditorState state, HunkInfo targetHunk) {
        // 1) insert/delete 라인 수 계산
        int insertCount = 0;
        int deleteCount = 0;
        for (ChangeInfo change : targetHunk.getChanges()) {
            if ("insert".equals(change.getType())) {
                insertCount++;
            } else if ("delete".equals(change.getType())) {
                deleteCount++;
            }
        }

        // 2) document 수정 (기존 restoreOriginalCode 로직 재사용)
        restoreOriginalCode(state, targetHunk);

        // 3) delta 계산: 복원된 delete 라인 수 - 삭제된 insert 라인 수
        int delta = deleteCount - insertCount;

        // 4) 후속 hunk의 ChangeInfo.newLineNumber를 delta만큼 보정
        if (delta != 0) {
            boolean found = false;
            for (HunkInfo hunk : state.fileDiff.getHunks()) {
                if (found) {
                    for (ChangeInfo change : hunk.getChanges()) {
                        if (change.getNewLineNumber() != null) {
                            change.setNewLineNumber(change.getNewLineNumber() + delta);
                        }
                    }
                }
                if (hunk.getId().equals(targetHunk.getId())) {
                    found = true;
                }
            }
        }

        return delta;
    }

    // ──────────────────────────────────────────────
    //  시각화 재구성 (reattach)
    // ──────────────────────────────────────────────

    /**
     * 시각화 요소만 해제 (spacing, paint, lineBackground, leftMargin, annotation).
     * EditorState는 유지하고, navBar는 건드리지 않는다.
     */
    private void clearVisualsOnly(EditorState state) {
        StyledText widget = null;
        if (state.textViewer != null) {
            widget = state.textViewer.getTextWidget();
        }

        // leftMargin 원복
        if (widget != null && !widget.isDisposed()) {
            widget.setLeftMargin(state.originalLeftMargin);
        }

        // spacing provider 초기화
        if (state.spacingProvider != null) {
            state.spacingProvider.clear();
        }

        // paint listener 제거
        if (widget != null && !widget.isDisposed() && state.paintListener != null) {
            widget.removePaintListener(state.paintListener);
        }
        if (state.paintListener != null) {
            state.paintListener.dispose();
            state.paintListener = null;
        }

        // lineBackgroundListener 제거 + 배경 초기화
        if (widget != null && !widget.isDisposed() && state.lineBackgroundListener != null) {
            widget.removeLineBackgroundListener(state.lineBackgroundListener);
            widget.setLineBackground(0, widget.getLineCount(), null);
            state.lineBackgroundListener = null;
        }

        // annotation 제거
        removeAnnotations(state);

        // insertLines 초기화
        if (state.insertLines != null) {
            state.insertLines.clear();
        }
    }

    /**
     * 해당 파일의 시각화를 전체 재구성한다.
     * clearVisualsOnly → hunk 상태별 시각화 재구성 → navBar 갱신.
     * setRedraw(false/true)로 깜빡임 억제.
     */
    public void reattachFileVisuals(String fileId) {
        EditorState state = editorStates.get(fileId);
        if (state == null) return;

        StyledText widget = null;
        if (state.textViewer != null) {
            widget = state.textViewer.getTextWidget();
        }
        if (widget == null || widget.isDisposed()) return;

        final StyledText w = widget;

        // 깜빡임 억제
        w.setRedraw(false);
        try {
            // 1) 기존 시각화 전체 해제
            clearVisualsOnly(state);

            // 2) 새 PaintListener 생성
            state.paintListener = new DiffPaintListener(w);
            w.addPaintListener(state.paintListener);

            // 3) leftMargin 재설정
            w.setLeftMargin(15);

            // 4) hunk 상태별 시각화 재구성
            int lineHeight = w.getLineHeight();
            state.insertLines.clear();

            for (HunkInfo hunk : state.fileDiff.getHunks()) {
                String status = hunk.getStatus();
                if ("pending".equals(status)) {
                    // delete 가상 라인 + insert 배경 — setupHunkVisuals 패턴 재사용
                    List<String> deleteLines = new ArrayList<>();
                    int firstInsertLine = -1;

                    for (ChangeInfo change : hunk.getChanges()) {
                        if ("delete".equals(change.getType())) {
                            deleteLines.add(change.getContent());
                        }
                        if ("insert".equals(change.getType()) && firstInsertLine == -1) {
                            if (change.getNewLineNumber() != null) {
                                firstInsertLine = change.getNewLineNumber() - 1;
                            }
                        }
                        if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                            state.insertLines.add(change.getNewLineNumber() - 1);
                        }
                    }

                    if (!deleteLines.isEmpty() && firstInsertLine >= 0) {
                        int anchorLine = firstInsertLine > 0 ? firstInsertLine - 1 : 0;
                        state.spacingProvider.setSpacing(anchorLine, deleteLines.size(), lineHeight);

                        state.paintListener.addDeleteEntry(
                            new DiffPaintListener.DeleteLineEntry(firstInsertLine, deleteLines, hunk.getId()));
                    } else if (!deleteLines.isEmpty()) {
                        // delete-only hunk: post-delete anchor 기준, spacing에 버튼 1줄 포함
                        int postDeleteAnchor = findPostDeleteAnchorLine(hunk);
                        if (postDeleteAnchor >= 0) {
                            int spacingLine = postDeleteAnchor > 0 ? postDeleteAnchor - 1 : 0;
                            state.spacingProvider.setSpacing(spacingLine, deleteLines.size() + 1, lineHeight);
                            DiffPaintListener.DeleteLineEntry delEntry =
                                new DiffPaintListener.DeleteLineEntry(postDeleteAnchor, deleteLines, hunk.getId());
                            delEntry.bottomPadding = lineHeight;
                            state.paintListener.addDeleteEntry(delEntry);
                        }
                    }

                    // 버튼 entry (pending만 시각화)
                    setupButtonEntryForHunk(state, hunk);
                }
                // accepted/rejected hunk는 시각화 없음 (코드 변경 자체가 피드백)
            }

            // 5) PaintListener에 insertLines 참조 전달 + 콜백 설정
            state.paintListener.setInsertLines(state.insertLines);
            state.paintListener.setButtonCallback(this);

            // 6) LineBackgroundListener 재등록
            if (!state.insertLines.isEmpty()) {
                Color editorBg = w.getBackground();
                boolean isDark = (editorBg.getRed() + editorBg.getGreen() + editorBg.getBlue()) / 3 < 128;
                final Color insertBg = isDark
                    ? new Color(w.getDisplay(), 40, 56, 40)
                    : new Color(w.getDisplay(), 220, 255, 220);
                final java.util.Set<Integer> linesRef = state.insertLines;

                org.eclipse.swt.custom.LineBackgroundListener listener =
                    new org.eclipse.swt.custom.LineBackgroundListener() {
                        @Override
                        public void lineGetBackground(org.eclipse.swt.custom.LineBackgroundEvent event) {
                            int line = w.getLineAtOffset(event.lineOffset);
                            if (linesRef.contains(line)) {
                                event.lineBackground = insertBg;
                            }
                        }
                    };
                w.addLineBackgroundListener(listener);
                state.lineBackgroundListener = listener;
            }

            // 7) navBar 갱신
            updateNavigationBarForState(state);

            printVisualsState("reattachFileVisuals", fileId, state);
        } finally {
            w.setRedraw(true);
            w.redraw();
        }
    }

    // [임시..이관국] 에디터 시각화 상태 전체 출력
    private void printVisualsState(String caller, String fileId, EditorState state) {
        System.out.println("[임시..이관국] ========== " + caller + " 시각화 상태 (fileId=" + fileId + ") ==========");
        System.out.println("[임시..이관국] hunks=" + state.fileDiff.getHunks().size()
            + ", insertLines=" + state.insertLines.size());
        // hunk별 상태
        for (int i = 0; i < state.fileDiff.getHunks().size(); i++) {
            HunkInfo h = state.fileDiff.getHunks().get(i);
            int del = 0, ins = 0, ctx = 0;
            for (ChangeInfo c : h.getChanges()) {
                if ("delete".equals(c.getType())) del++;
                else if ("insert".equals(c.getType())) ins++;
                else ctx++;
            }
            System.out.println("[임시..이관국]   HUNK[" + i + "] id=" + h.getId()
                + " status=" + h.getStatus() + " del=" + del + " ins=" + ins + " ctx=" + ctx);
        }
        // PaintListener 엔트리
        if (state.paintListener != null) {
            System.out.println("[임시..이관국]   deleteEntries=" + state.paintListener.getDeleteEntries().size());
            for (DiffPaintListener.DeleteLineEntry de : state.paintListener.getDeleteEntries()) {
                System.out.println("[임시..이관국]     DEL anchor=" + de.anchorWidgetLine
                    + " lines=" + de.lines.size() + " hunkId=" + de.hunkId
                    + " bottomPadding=" + de.bottomPadding);
            }
            System.out.println("[임시..이관국]   buttonEntries=" + state.paintListener.getButtonEntries().size());
            for (DiffPaintListener.ButtonLineEntry be : state.paintListener.getButtonEntries()) {
                System.out.println("[임시..이관국]     BTN anchor=" + be.anchorWidgetLine
                    + " status=" + be.status + " hunkId=" + be.hunkId
                    + " aboveAnchor=" + be.aboveAnchor);
            }
        }
        // spacing 상태
        if (state.spacingProvider != null) {
            System.out.println("[임시..이관국]   spacings=" + state.spacingProvider.toString());
        }
    }

    /**
     * 단일 hunk에 대한 button entry를 추가한다.
     * hunk의 마지막 insert 라인 아래에 1줄 spacing을 확보하고 ButtonLineEntry를 등록한다.
     * insert가 없는 hunk(delete만)는 첫 delete 기준으로 위치를 결정한다.
     */
    private void setupButtonEntryForHunk(EditorState state, HunkInfo hunk) {
        // hunk의 마지막 insert 라인 찾기
        int lastInsertLine = -1;
        for (ChangeInfo change : hunk.getChanges()) {
            if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                lastInsertLine = change.getNewLineNumber() - 1; // 0-based
            }
        }

        boolean isDeleteOnly = (lastInsertLine < 0);

        if (isDeleteOnly) {
            // insert 없는 hunk (delete만) — post-delete anchor 사용
            int postDeleteAnchor = findPostDeleteAnchorLine(hunk);
            if (postDeleteAnchor < 0) return;
            // delete spacing에 포함 (별도 spacing 불필요), anchor 위에 표시
            DiffPaintListener.ButtonLineEntry btnEntry =
                new DiffPaintListener.ButtonLineEntry(postDeleteAnchor, state.fileDiff.getId(), hunk.getId());
            btnEntry.aboveAnchor = true;
            state.paintListener.addButtonEntry(btnEntry);
        } else {
            // spacing 1줄 추가 (버튼 가상 라인용)
            StyledText widget = state.textViewer.getTextWidget();
            int lineHeight = widget.getLineHeight();
            state.spacingProvider.setSpacing(lastInsertLine, 1, lineHeight);
            state.paintListener.addButtonEntry(
                new DiffPaintListener.ButtonLineEntry(lastInsertLine, state.fileDiff.getId(), hunk.getId()));
        }
    }

    /**
     * 단일 hunk의 버튼 가상 라인 spacing을 제거한다.
     * setupButtonEntryForHunk의 역연산.
     */
    private void removeButtonSpacingForHunk(EditorState state, HunkInfo hunk) {
        int lastInsertLine = -1;
        for (ChangeInfo change : hunk.getChanges()) {
            if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                lastInsertLine = change.getNewLineNumber() - 1; // 0-based
            }
        }
        if (lastInsertLine < 0) {
            // delete-only hunk — button이 delete spacing에 포함되어 있으므로
            // 별도 spacing 제거 불필요 (removeSpacingForHunk에서 combined spacing 제거)
            return;
        }
        state.spacingProvider.removeSpacing(lastInsertLine);
    }

    // ──────────────────────────────────────────────
    //  Spacing/Annotation 제거 헬퍼
    // ──────────────────────────────────────────────

    /**
     * Hunk에 해당하는 spacing을 제거합니다.
     */
    private void removeSpacingForHunk(EditorState state, HunkInfo hunk) {
        System.out.println("[임시..이관국] removeSpacingForHunk: hunkId=" + hunk.getId()
            + " spacings=" + state.spacingProvider.toString());
        int firstInsertLine = -1;
        for (ChangeInfo change : hunk.getChanges()) {
            if ("insert".equals(change.getType()) && firstInsertLine == -1) {
                if (change.getNewLineNumber() != null) {
                    firstInsertLine = change.getNewLineNumber() - 1; // 0-based
                }
            }
        }
        if (firstInsertLine >= 0) {
            int anchorLine = firstInsertLine > 0 ? firstInsertLine - 1 : 0;
            state.spacingProvider.removeSpacing(anchorLine);
        } else {
            // delete-only hunk — post-delete anchor 기준으로 spacing 제거
            int postDeleteAnchor = findPostDeleteAnchorLine(hunk);
            if (postDeleteAnchor >= 0) {
                int spacingLine = postDeleteAnchor > 0 ? postDeleteAnchor - 1 : 0;
                state.spacingProvider.removeSpacing(spacingLine);
            }
        }
    }

    /**
     * 특정 Hunk에 해당하는 insert 라인 annotation들을 제거합니다.
     */
    private void removeAnnotationsForHunk(EditorState state, HunkInfo hunk) {
        try {
            IAnnotationModel model = state.editor.getDocumentProvider()
                .getAnnotationModel(state.editor.getEditorInput());
            if (model == null) return;

            String hunkSuffix = "hunk=" + hunk.getId() + ")";
            Iterator<Annotation> iter = state.annotations.iterator();
            while (iter.hasNext()) {
                Annotation annotation = iter.next();
                String text = annotation.getText();
                if (text != null && text.contains(hunkSuffix)) {
                    model.removeAnnotation(annotation);
                    iter.remove();
                }
            }
        } catch (Exception e) {
            logger.error("Failed to remove annotations for hunk {}: {}", hunk.getId(), e.getMessage());
        }
    }

    // ──────────────────────────────────────────────
    //  Navigation
    // ──────────────────────────────────────────────

    /**
     * 이전 Hunk로 이동합니다.
     */
    public void navigateToPrevHunk() {
        if (currentHunkIndex > 0) {
            currentHunkIndex--;
            navigateToCurrentHunk();
        }
    }

    /**
     * 다음 Hunk로 이동합니다.
     */
    public void navigateToNextHunk() {
        FileDiffInfo currentFile = getCurrentFile();
        if (currentFile != null && currentHunkIndex < currentFile.getHunks().size() - 1) {
            currentHunkIndex++;
            navigateToCurrentHunk();
        }
    }

    /**
     * 이전 파일로 이동합니다 (에디터 탭 전환).
     */
    public void navigateToPrevFile() {
        if (currentFileIndex > 0) {
            currentFileIndex--;
            currentHunkIndex = 0;
            activateFileEditor(currentFileIndex);
        }
    }

    /**
     * 다음 파일로 이동합니다 (에디터 탭 전환).
     */
    public void navigateToNextFile() {
        if (currentFileIndex < changeSet.getFiles().size() - 1) {
            currentFileIndex++;
            currentHunkIndex = 0;
            activateFileEditor(currentFileIndex);
        }
    }

    /**
     * 지정된 파일 인덱스의 에디터를 활성화합니다.
     */
    private void activateFileEditor(int fileIndex) {
        if (fileIndex < 0 || fileIndex >= changeSet.getFiles().size()) return;
        FileDiffInfo file = changeSet.getFiles().get(fileIndex);
        EditorState state = editorStates.get(file.getId());
        if (state != null && state.editor != null) {
            try {
                org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench()
                    .getActiveWorkbenchWindow().getActivePage();
                if (page != null) {
                    // IDE.openEditor: 분할 창에서도 해당 에디터를 정확히 찾아 활성화
                    org.eclipse.ui.IEditorInput input = state.editor.getEditorInput();
                    if (input instanceof org.eclipse.ui.IFileEditorInput) {
                        org.eclipse.core.resources.IFile iFile =
                            ((org.eclipse.ui.IFileEditorInput) input).getFile();
                        org.eclipse.ui.ide.IDE.openEditor(page, iFile);
                    } else {
                        page.activate(state.editor);
                    }
                    // navBar 갱신
                    if (state.navBar != null && !state.navBar.isDisposed()) {
                        int totalFiles = changeSet.getFiles().size();
                        String fileName = getFileName(file.getPath());
                        state.navBar.updateFileInfo(fileIndex + 1, totalFiles, fileName);
                        state.navBar.updateHunkInfo(1, file.getHunks().size());
                    }
                    // 첫 hunk 위치로 스크롤
                    navigateToCurrentHunk();
                }
            } catch (Exception e) {
                logger.warn("Failed to activate editor for file: {}", file.getPath());
            }
        }
    }

    private void navigateToCurrentHunk() {
        FileDiffInfo currentFile = getCurrentFile();
        if (currentFile == null) {
            System.out.println("[임시..이관국] navigateToCurrentHunk: currentFile=null, fileIndex=" + currentFileIndex);
            return;
        }

        EditorState state = editorStates.get(currentFile.getId());
        if (state == null) {
            System.out.println("[임시..이관국] navigateToCurrentHunk: state=null for fileId=" + currentFile.getId());
            return;
        }
        System.out.println("[임시..이관국] navigateToCurrentHunk: fileIndex=" + currentFileIndex + ", hunkIndex=" + currentHunkIndex);
        List<HunkInfo> hunks = currentFile.getHunks();
        if (currentHunkIndex >= 0 && currentHunkIndex < hunks.size()) {
            HunkInfo hunk = hunks.get(currentHunkIndex);
            // Accept/Reject 버튼은 마지막 insert 라인 아래 spacing 영역(가상 라인)에 있다.
            // revealRange는 문서 오프셋 기준이라 spacing 픽셀을 반영하지 못하므로,
            // StyledText.setTopPixel()로 픽셀 단위 스크롤을 직접 제어한다.
            int firstInsertLine = getFirstInsertLine(hunk);
            int lastInsertLine = getLastInsertLine(hunk);
            // delete만 있는 hunk → anchor 기준 스크롤
            int scrollTarget;
            int scrollStart;
            if (firstInsertLine >= 0) {
                scrollTarget = lastInsertLine >= 0 ? lastInsertLine : getLastChangeLine(hunk);
                scrollStart = firstInsertLine;
            } else {
                int anchor = findPostDeleteAnchorLine(hunk);
                if (anchor >= 0) {
                    int spacingLine = anchor > 0 ? anchor - 1 : 0;
                    scrollTarget = spacingLine;
                    scrollStart = spacingLine;
                } else {
                    scrollTarget = getLastChangeLine(hunk);
                    scrollStart = getFirstChangeLine(hunk);
                }
            }
            if (scrollTarget >= 0 && state.textViewer != null) {
                StyledText widget = state.textViewer.getTextWidget();
                if (widget != null && !widget.isDisposed()) {
                    int lineHeight = widget.getLineHeight();
                    int topPixel = widget.getTopPixel();

                    // hunk 시작 라인 (0-based, context 2줄 위부터)
                    // sub-hunk(splitHunksWithContextGaps 분할)는 header가 null일 수 있음
                    int hunkStartLine;
                    if (hunk.getHeader() != null) {
                        hunkStartLine = Math.max(0, hunk.getHeader().getNewStart() - 1 - 2);
                    } else {
                        hunkStartLine = Math.max(0, scrollStart - 2);
                    }
                    int absHunkTop = topPixel + widget.getLinePixel(hunkStartLine);

                    // 버튼 영역 하단: scrollTarget 아래 spacing(1 lineHeight) + 여유 1줄
                    int absButtonBottom = topPixel + widget.getLinePixel(scrollTarget) + 2 * lineHeight;

                    int clientHeight = widget.getClientArea().height;
                    int hunkTotalHeight = absButtonBottom - absHunkTop;

                    int desiredTop;
                    if (hunkTotalHeight <= clientHeight) {
                        // hunk 전체가 뷰포트에 들어감 → hunk 시작을 약간의 여백과 함께 표시
                        desiredTop = absHunkTop - lineHeight;
                    } else {
                        // hunk가 뷰포트보다 큼 → 버튼이 하단에 보이도록
                        desiredTop = absButtonBottom - clientHeight + lineHeight;
                    }
                    if (desiredTop < 0) desiredTop = 0;
                    widget.setTopPixel(desiredTop);

                    // 포커스 인디케이터: 현재 hunk 좌측에 파란 바 표시
                    int focusStart;
                    int focusEnd;
                    if (firstInsertLine >= 0) {
                        focusStart = firstInsertLine;
                        focusEnd = lastInsertLine >= 0 ? lastInsertLine : getLastChangeLine(hunk);
                    } else {
                        // delete-only → anchor 기준 포커스 (delete 엔트리가 topY 확장)
                        int anchor = findPostDeleteAnchorLine(hunk);
                        if (anchor >= 0) {
                            focusStart = anchor;
                            focusEnd = anchor > 0 ? anchor - 1 : 0;
                        } else {
                            focusStart = getFirstChangeLine(hunk);
                            focusEnd = getLastChangeLine(hunk);
                        }
                    }
                    if (focusStart >= 0 && focusEnd >= 0) {
                        state.paintListener.setFocusedHunk(hunk.getId(), focusStart, focusEnd);
                    }
                    redrawWidget(state);

                    // ∧∨ 클릭 후 에디터로 포커스 반환 (navBar 버튼에 포커스 남는 것 방지)
                    widget.setFocus();
                }
            }
        }

        // NavigationBar 갱신
        if (state.navBar != null && !state.navBar.isDisposed()) {
            state.navBar.updateHunkInfo(currentHunkIndex + 1, hunks.size());
        }
    }

    private void updateNavigationBarForCurrentFile() {
        FileDiffInfo currentFile = getCurrentFile();
        if (currentFile == null) return;

        EditorState state = editorStates.get(currentFile.getId());
        if (state == null) return;

        if (state.navBar != null && !state.navBar.isDisposed()) {
            int totalFiles = changeSet.getFiles().size();
            String fileName = getFileName(currentFile.getPath());
            state.navBar.updateFileInfo(currentFileIndex + 1, totalFiles, fileName);
            state.navBar.updateHunkInfo(currentHunkIndex + 1, currentFile.getHunks().size());
        }
    }

    private void updateNavigationBarForState(EditorState state) {
        if (state.navBar == null || state.navBar.isDisposed()) return;

        int pendingCount = 0;
        int pendingIndex = 0;
        boolean foundCurrent = false;
        for (HunkInfo hunk : state.fileDiff.getHunks()) {
            if ("pending".equals(hunk.getStatus())) {
                pendingCount++;
                if (!foundCurrent) {
                    pendingIndex++;
                }
            }
        }

        if (pendingCount == 0) {
            // 모든 hunk 결정 완료 → navBar 제거
            state.navBar.dispose();
            state.navBar = null;
            // 레이아웃 원복
            if (state.originalParent != null && !state.originalParent.isDisposed()) {
                state.originalParent.setLayout(state.originalLayout);
                // sourceViewerComposite의 layoutData 복원
                if (state.textViewer != null) {
                    StyledText w = state.textViewer.getTextWidget();
                    if (w != null && !w.isDisposed()) {
                        Composite svc = w.getParent();
                        if (svc != null && !svc.isDisposed()) {
                            svc.setLayoutData(state.originalLayoutData);
                        }
                    }
                }
                state.originalParent.layout(true);
            }
        } else {
            // pending hunk만 표시 (분자: 현재 위치, 분모: pending 수)
            state.navBar.updateHunkInfo(Math.min(pendingIndex, pendingCount), pendingCount);
        }
    }

    // ──────────────────────────────────────────────
    //  DiffPaintListener.ButtonClickCallback 구현
    // ──────────────────────────────────────────────

    @Override
    public void onAccept(String fileId, String hunkId) {
        if (!decisionEnabled) return;  // DCI-667: 스트리밍 중 무시
        // PaintListener의 MouseListener에서 호출됨 (이미 UI 스레드)
        handleHunkAccept(fileId, hunkId);
    }

    @Override
    public void onReject(String fileId, String hunkId) {
        if (!decisionEnabled) return;  // DCI-667: 스트리밍 중 무시
        handleHunkReject(fileId, hunkId);
    }

    // ──────────────────────────────────────────────
    //  DiffNavigationBar.NavigationCallback 구현
    // ──────────────────────────────────────────────

    @Override
    public void onPrevHunk() {
        syncCurrentFileIndex();
        navigateToPrevHunk();
    }

    @Override
    public void onNextHunk() {
        syncCurrentFileIndex();
        navigateToNextHunk();
    }

    @Override
    public void onAcceptFile() {
        if (!decisionEnabled) return;  // DCI-667: 스트리밍 중 무시
        syncCurrentFileIndex();
        FileDiffInfo currentFile = getCurrentFile();
        if (currentFile != null && managerCallback != null) {
            managerCallback.onFileAcceptRequested(currentFile.getId());
        }
    }

    @Override
    public void onRejectFile() {
        if (!decisionEnabled) return;  // DCI-667: 스트리밍 중 무시
        syncCurrentFileIndex();
        FileDiffInfo currentFile = getCurrentFile();
        if (currentFile != null && managerCallback != null) {
            managerCallback.onFileRejectRequested(currentFile.getId());
        }
    }

    @Override
    public void onPrevFile() {
        syncCurrentFileIndex();
        navigateToPrevFile();
    }

    @Override
    public void onNextFile() {
        syncCurrentFileIndex();
        navigateToNextFile();
    }

    /**
     * 현재 활성 에디터 기준으로 currentFileIndex를 동기화합니다.
     */
    private void syncCurrentFileIndex() {
        try {
            org.eclipse.ui.IWorkbenchPage page = org.eclipse.ui.PlatformUI.getWorkbench()
                .getActiveWorkbenchWindow().getActivePage();
            if (page == null) return;
            org.eclipse.ui.IEditorPart activeEditor = page.getActiveEditor();
            if (activeEditor == null) return;

            for (Map.Entry<String, EditorState> entry : editorStates.entrySet()) {
                if (activeEditor.equals(entry.getValue().editor)) {
                    int idx = getFileIndex(entry.getKey());
                    if (idx >= 0) {
                        if (currentFileIndex != idx) {
                            // 파일이 바뀌면 hunkIndex를 0으로 리셋
                            // (이전 파일의 hunkIndex가 남아 있으면 ∧∨ 무반응 또는 오동작)
                            currentHunkIndex = 0;
                        }
                        currentFileIndex = idx;
                    }
                    break;
                }
            }
        } catch (Exception e) {
            logger.warn("Failed to sync current file index: {}", e.getMessage());
        }
    }

    // ──────────────────────────────────────────────
    //  유틸리티
    // ──────────────────────────────────────────────

    private FileDiffInfo getCurrentFile() {
        List<FileDiffInfo> files = changeSet.getFiles();
        if (currentFileIndex >= 0 && currentFileIndex < files.size()) {
            return files.get(currentFileIndex);
        }
        return null;
    }

    private int getFileIndex(String fileId) {
        List<FileDiffInfo> files = changeSet.getFiles();
        for (int i = 0; i < files.size(); i++) {
            if (fileId.equals(files.get(i).getId())) {
                return i;
            }
        }
        return 0;
    }

    private String getFileName(String path) {
        if (path == null) return "";
        int lastSlash = path.lastIndexOf('/');
        if (lastSlash < 0) {
            lastSlash = path.lastIndexOf('\\');
        }
        return lastSlash >= 0 ? path.substring(lastSlash + 1) : path;
    }

    private String findFileIdByEditor(ITextEditor editor) {
        for (Map.Entry<String, EditorState> entry : editorStates.entrySet()) {
            if (entry.getValue().editor == editor) {
                return entry.getKey();
            }
        }
        return null;
    }

    private boolean hasPendingHunks(EditorState state) {
        if (state.fileDiff == null) return false;
        for (HunkInfo hunk : state.fileDiff.getHunks()) {
            if ("pending".equals(hunk.getStatus())) {
                return true;
            }
        }
        return false;
    }

    private HunkInfo findHunk(FileDiffInfo fileDiff, String hunkId) {
        for (HunkInfo hunk : fileDiff.getHunks()) {
            if (hunkId.equals(hunk.getId())) {
                return hunk;
            }
        }
        return null;
    }

    private int getFirstInsertLine(HunkInfo hunk) {
        for (ChangeInfo change : hunk.getChanges()) {
            if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                return change.getNewLineNumber() - 1;
            }
        }
        return -1;
    }

    /**
     * hunk에서 newLineNumber가 있는 첫 번째 라인 (타입 무관).
     * delete 라인은 newLineNumber=null이므로, context 라인의 위치를 대신 사용.
     */
    private int getFirstChangeLine(HunkInfo hunk) {
        for (ChangeInfo change : hunk.getChanges()) {
            if (change.getNewLineNumber() != null) {
                return change.getNewLineNumber() - 1;
            }
        }
        return -1;
    }

    /**
     * hunk에서 newLineNumber가 있는 마지막 라인 (타입 무관).
     */
    private int getLastChangeLine(HunkInfo hunk) {
        int last = -1;
        for (ChangeInfo change : hunk.getChanges()) {
            if (change.getNewLineNumber() != null) {
                last = change.getNewLineNumber() - 1;
            }
        }
        return last;
    }

    private int getLastInsertLine(HunkInfo hunk) {
        int last = -1;
        for (ChangeInfo change : hunk.getChanges()) {
            if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                last = change.getNewLineNumber() - 1;
            }
        }
        return last;
    }

    /**
     * delete-only hunk에서 삭제 블록 이후 첫 context 라인의 newLineNumber를 반환한다 (0-indexed).
     * 삭제 블록 이후 context/insert가 없으면 -1을 반환한다.
     */
    private int findPostDeleteAnchorLine(HunkInfo hunk) {
        boolean seenDelete = false;
        for (ChangeInfo change : hunk.getChanges()) {
            if ("delete".equals(change.getType())) {
                seenDelete = true;
            } else if (seenDelete && change.getNewLineNumber() != null) {
                return change.getNewLineNumber() - 1;
            }
        }
        return -1;
    }

    private void redrawWidget(EditorState state) {
        if (state.textViewer != null) {
            StyledText widget = state.textViewer.getTextWidget();
            if (widget != null && !widget.isDisposed()) {
                widget.redraw();
            }
        }
    }

    /**
     * 특정 파일에 대해 EditorState가 존재하는지 확인합니다.
     */
    public boolean hasEditorState(String fileId) {
        return editorStates.containsKey(fileId);
    }

    /**
     * 현재 관리 중인 ChangeSetInfo를 반환합니다.
     */
    public ChangeSetInfo getChangeSet() {
        return changeSet;
    }

    /**
     * 현재 관리 중인 EditorState 맵의 키(fileId) 목록을 반환합니다.
     */
    public List<String> getAttachedFileIds() {
        return new ArrayList<>(editorStates.keySet());
    }

    /** DCI-667: 스트리밍 중 false, STREAM_END 후 true */
    public void setDecisionEnabled(boolean enabled) {
        this.decisionEnabled = enabled;
    }

    public boolean isDecisionEnabled() {
        return decisionEnabled;
    }
}
