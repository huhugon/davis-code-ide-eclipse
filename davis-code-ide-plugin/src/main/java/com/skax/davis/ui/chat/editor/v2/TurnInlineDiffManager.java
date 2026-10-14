package com.skax.davis.ui.chat.editor.v2;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.eclipse.jface.text.ITextViewer;
import org.eclipse.jface.text.ITextViewerExtension5;
import org.eclipse.swt.custom.LineBackgroundEvent;
import org.eclipse.swt.custom.LineBackgroundListener;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.widgets.Display;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.texteditor.ITextEditor;

import com.skax.davis.ui.chat.editor.DiffLineSpacingProvider;
import com.skax.davis.ui.chat.editor.DiffPaintListener;
import com.skax.davis.ui.diff.model.ChangeInfo;
import com.skax.davis.ui.diff.model.HunkInfo;
import com.skax.davis.ui.diff.model.TurnFileChange;
import com.skax.davis.ui.diff.model.TurnReview;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * Diff Engine V2 (DC-603): 활성 TurnReview의 변경 파일들에 대해 IDE 에디터에
 * inline diff 시각 표시를 부착/해제하는 관리자.
 *
 * <p>{@link DiffPaintListener}로 정확한 +/- 라인 표시를 얻는다 — 추가 라인은
 * 초록 배경 + "+" 기호, 삭제 라인은 빨강 가상 라인. 단 hunk-level Accept/Reject 버튼과
 * navigation bar는 부착하지 않는다 (V2는 turn-level 결정 모델).</p>
 *
 * <p>diff_text는 Runtime의 difflib.unified_diff 출력으로 정확/일관. 클라이언트에서 LCS를
 * 다시 계산하지 않는다 — IDE의 tab/space 변환 등으로 인한 false-positive 노이즈 제거.</p>
 *
 * <p>한 turn 동안 하나의 인스턴스가 살아 있다. DiffController가 turn lifecycle에 맞춰
 * attach/detachAll을 호출한다.</p>
 */
public class TurnInlineDiffManager {

    private static final Logger logger = LoggerFactory.getLogger(TurnInlineDiffManager.class);

    private static final class EditorState {
        final ITextEditor editor;
        final ITextViewer viewer;
        final StyledText widget;
        final String absolutePath;
        DiffPaintListener paintListener;
        DiffLineSpacingProvider spacingProvider;
        LineBackgroundListener bgListener;
        Color insertBg;
        int originalLeftMargin;
        int originalTopMargin;
        Set<Integer> insertLines = new HashSet<>();

        EditorState(ITextEditor editor, ITextViewer viewer, StyledText widget, String absolutePath) {
            this.editor = editor;
            this.viewer = viewer;
            this.widget = widget;
            this.absolutePath = absolutePath;
        }
    }

    private final String turnId;
    private final Map<String, EditorState> states = new HashMap<>();
    private IPartListener2 partListener;
    private final List<TurnFileChange> deferredFiles = new ArrayList<>();
    /**
     * DC-2861 — 경로별 "이 턴 이후 턴들의 변경 블록"(오래된 순). 과거 턴을 다시 열 때 hunk 줄 번호를
     * 현재 문서 위치로 옮기는 데 쓴다. 활성 턴 부착(attachAll)은 비어 있어 기존과 같다.
     */
    private final Map<String, List<List<TurnLineShift.LineBlock>>> laterTurnsByPath = new HashMap<>();
    /** detachAll 호출 후 set. 이후 attach 호출은 모두 무시 — race 방지. */
    private volatile boolean disposed = false;

    public TurnInlineDiffManager(String turnId) {
        this.turnId = turnId;
    }

    public String getTurnId() {
        return turnId;
    }

    /**
     * DC-2861 — 과거 턴 파일 부착. {@code laterTurns} 는 이 턴 이후 같은 파일을 고친 턴들의 변경 블록
     * (오래된 순)이며, hunk 줄 번호를 그만큼 옮겨 현재 문서에 칠한다. 비어 있으면 {@link #attach(ITextEditor, TurnFileChange)} 와 같다.
     */
    public void attach(ITextEditor editor, TurnFileChange file, List<List<TurnLineShift.LineBlock>> laterTurns) {
        if (disposed || file == null || file.getPath() == null) return;
        synchronized (this) {
            if (laterTurns == null || laterTurns.isEmpty()) {
                laterTurnsByPath.remove(file.getPath());
            } else {
                laterTurnsByPath.put(file.getPath(), laterTurns);
            }
        }
        attach(editor, file);
    }

    public void attach(ITextEditor editor, TurnFileChange file) {
        if (disposed || file == null || file.getPath() == null) return;
        if (editor == null) {
            registerDeferredAttach(file);
            return;
        }
        runOnUiThread(() -> {
            if (disposed) return;
            attachOnUiThread(editor, file);
        });
    }

    public boolean isDisposed() {
        return disposed;
    }

    private void attachOnUiThread(ITextEditor editor, TurnFileChange file) {
        String path = file.getPath();
        ITextViewer viewer = adaptToTextViewer(editor);
        if (viewer == null) {
            logger.warn("V2 inline diff: ITextViewer 어댑팅 실패 path=" + path);
            return;
        }
        StyledText widget = viewer.getTextWidget();
        if (widget == null || widget.isDisposed()) return;

        EditorState existing;
        synchronized (this) {
            existing = states.get(path);
        }
        if (existing != null) {
            // 같은 widget이든 다른 widget이든 기존 상태 정리 후 재구성.
            detach(existing);
            synchronized (this) {
                states.remove(path);
            }
        }

        // 구조화 변경 블록(changeBlocks)이 있으면 직접 소비한다 — diff 텍스트 재파싱 제거.
        // 없거나(구버전 Runtime) 삭제 원문을 확보할 수 없으면 unified diff 텍스트 파싱으로 폴백.
        List<HunkInfo> hunks = StructuredChangeMapper.toHunks(file);
        boolean structured = !hunks.isEmpty();
        if (!structured) {
            hunks = UnifiedDiffParser.parseHunks(file.getDiffText());
        }
        if (hunks.isEmpty()) {
            logger.info("V2 inline diff: 파싱된 hunk 없음 path=" + path
                + " blocks=" + (file.getChangeBlocks() != null ? file.getChangeBlocks().size() : 0)
                + " diffTextLen=" + (file.getDiffText() != null ? file.getDiffText().length() : 0));
            return;
        }
        logger.info("V2 inline diff source: path=" + path + " structured=" + structured
            + " hunks=" + hunks.size());

        // DC-2861 — 과거 턴이면 이후 턴들의 변경만큼 줄 번호를 현재 문서 위치로 옮긴다.
        List<List<TurnLineShift.LineBlock>> laterTurns;
        synchronized (this) {
            laterTurns = laterTurnsByPath.get(path);
        }
        if (laterTurns != null && !laterTurns.isEmpty()) {
            int lineCount = viewer.getDocument() != null
                ? viewer.getDocument().getNumberOfLines() : widget.getLineCount();
            hunks = TurnLineShift.shiftHunks(hunks, laterTurns, lineCount);
            logger.info("[DC-2861] past turn shifted: turn=" + turnId + " path=" + path
                + " laterTurns=" + laterTurns.size() + " hunks=" + hunks.size());
            if (hunks.isEmpty()) return;
        }

        EditorState state = new EditorState(editor, viewer, widget, path);
        // [V2 debug] widget vs viewer 정보
        try {
            String fullText = widget.getText();
            int nl = fullText.indexOf('\n');
            String firstLine = nl >= 0 ? fullText.substring(0, Math.min(120, nl)) : fullText.substring(0, Math.min(120, fullText.length()));
            logger.info("[V2-attach] path=" + path
                + " viewer=" + viewer.getClass().getName()
                + " ext5=" + (viewer instanceof ITextViewerExtension5)
                + " widget.lineCount=" + widget.getLineCount()
                + " widget.firstLine='" + firstLine + "'");
        } catch (Exception ignored) {}

        // 부착 순서: leftMargin 확보 + spacingProvider + paintListener.
        state.originalLeftMargin = widget.getLeftMargin();
        widget.setLeftMargin(15);
        state.originalTopMargin = widget.getTopMargin();
        state.spacingProvider = new DiffLineSpacingProvider();
        widget.setLineSpacingProvider(state.spacingProvider);
        state.paintListener = new DiffPaintListener(widget);
        widget.addPaintListener(state.paintListener);

        // hunk 시각 표시 부착 (표시 전용 — 결정 버튼 없음).
        setupHunkVisuals(state, hunks, widget);

        // 초록 배경 — LineBackgroundListener로 syntax highlight 위에 칠한다.
        if (!state.insertLines.isEmpty()) {
            boolean isDark = isDarkTheme(widget);
            state.insertBg = isDark
                ? new Color(widget.getDisplay(), 40, 56, 40)
                : new Color(widget.getDisplay(), 220, 255, 220);
            final Set<Integer> linesRef = state.insertLines;
            final EditorState stateRef = state;
            state.bgListener = new LineBackgroundListener() {
                @Override
                public void lineGetBackground(LineBackgroundEvent event) {
                    // detach race: widget/Color disposed 후에도 paint가 한 번 더 들어올 수 있다.
                    if (widget.isDisposed()) return;
                    Color bg = stateRef.insertBg;
                    if (bg == null || bg.isDisposed()) return;
                    int line = widget.getLineAtOffset(event.lineOffset);
                    if (linesRef.contains(line)) {
                        event.lineBackground = bg;
                    }
                }
            };
            widget.addLineBackgroundListener(state.bgListener);
        }

        if (!widget.isDisposed()) widget.redraw();
        synchronized (this) {
            states.put(path, state);
        }
        logger.info("V2 inline diff attached: turn=" + turnId + " path=" + path
            + " hunks=" + hunks.size() + " insertLines=" + state.insertLines.size());
    }

    /**
     * hunk 시각 표시 부착 — 표시 전용이므로 button line은 없다 (ADR-038 §1).
     *
     * Runtime이 보내는 line 번호는 document(model) line 기준. 에디터에 fold가 있으면
     * widget line과 model line이 다르므로 ITextViewerExtension5로 변환한 후 paint에 전달한다.
     */
    private void setupHunkVisuals(EditorState state, List<HunkInfo> hunks, StyledText widget) {
        int lineHeight = widget.getLineHeight();
        int widgetLineCount = -1;
        try { widgetLineCount = widget.getLineCount(); } catch (Exception ignored) {}
        logger.info("[V2-visual] setupHunkVisuals turn=" + turnId + " path=" + state.absolutePath
            + " widgetLines=" + widgetLineCount + " hunks=" + hunks.size());
        for (HunkInfo hunk : hunks) {
            List<String> deleteLines = new ArrayList<>();
            int firstInsertModelLine = -1;
            int firstInsertWidgetLine = -1;
            for (ChangeInfo change : hunk.getChanges()) {
                if ("delete".equals(change.getType())) {
                    deleteLines.add(change.getContent() != null ? change.getContent() : "");
                }
                if ("insert".equals(change.getType()) && change.getNewLineNumber() != null) {
                    int modelLine = change.getNewLineNumber() - 1;
                    int widgetLine = modelLineToWidgetLine(state.viewer, modelLine);
                    if (widgetLine < 0) continue; // fold 안에 있어 invisible
                    if (firstInsertModelLine == -1) {
                        firstInsertModelLine = modelLine;
                        firstInsertWidgetLine = widgetLine;
                    }
                    state.insertLines.add(widgetLine);
                }
            }
            logger.info("[V2-visual] hunk " + hunk.getId()
                + " firstInsertModel(0-based)=" + firstInsertModelLine
                + " firstInsertWidget(0-based)=" + firstInsertWidgetLine
                + " deleteLineCount=" + deleteLines.size()
                + " hunkHeader=+" + (hunk.getHeader() != null ? hunk.getHeader().getNewStart() : -1)
                + "," + (hunk.getHeader() != null ? hunk.getHeader().getNewCount() : -1));

            if (!deleteLines.isEmpty() && firstInsertWidgetLine >= 0) {
                reserveDeleteSpace(state, widget, firstInsertWidgetLine, deleteLines.size(), lineHeight);
                state.paintListener.addDeleteEntry(
                    new DiffPaintListener.DeleteLineEntry(firstInsertWidgetLine, deleteLines, hunk.getId()));
                logger.info("[V2-visual] addDeleteEntry anchor(widget)=" + firstInsertWidgetLine
                    + " lines=" + deleteLines.size());
            } else if (!deleteLines.isEmpty()) {
                // delete-only hunk: anchor = header.newStart의 model line → widget line 변환.
                int postDeleteModelLine = DeleteHunkAnchorCalculator.findPostDeleteModelLine(hunk);
                int postDeleteWidgetLine = postDeleteModelLine >= 0
                    ? modelLineToWidgetLine(state.viewer, postDeleteModelLine) : -1;
                if (postDeleteWidgetLine >= 0) {
                    reserveDeleteSpace(state, widget, postDeleteWidgetLine, deleteLines.size(), lineHeight);
                    state.paintListener.addDeleteEntry(
                        new DiffPaintListener.DeleteLineEntry(postDeleteWidgetLine, deleteLines, hunk.getId()));
                    logger.info("[V2-visual] delete-only anchor(widget)=" + postDeleteWidgetLine
                        + " (model=" + postDeleteModelLine + ") lines=" + deleteLines.size());
                }
            }
        }
        state.paintListener.setInsertLines(state.insertLines);
        logger.info("[V2-visual] insertLines(widget,0-based)=" + state.insertLines);
    }

    /** anchor 위에 삭제 블록 그릴 공간 확보. anchor=0(파일 맨 위)은 앞 줄이 없어 top margin으로 우회 (DC-1543). */
    private void reserveDeleteSpace(EditorState state, StyledText widget, int anchorWidgetLine,
                                     int deleteLineCount, int lineHeight) {
        if (DeleteHunkAnchorCalculator.needsTopMarginPush(anchorWidgetLine)) {
            int pushPixels = deleteLineCount * lineHeight;
            widget.setTopMargin(state.originalTopMargin + pushPixels);
            logger.info("[V2-visual] anchor=0(파일 맨 위) — top margin +" + pushPixels + "px 확보");
        } else {
            int spacingLine = DeleteHunkAnchorCalculator.spacingLineFor(anchorWidgetLine);
            state.spacingProvider.setSpacing(spacingLine, deleteLineCount, lineHeight);
        }
    }

    /**
     * model line(0-based) → widget line 변환. fold 안에 있어 invisible이면 -1 반환.
     */
    private int modelLineToWidgetLine(ITextViewer viewer, int modelLine) {
        if (viewer instanceof ITextViewerExtension5) {
            try {
                return ((ITextViewerExtension5) viewer).modelLine2WidgetLine(modelLine);
            } catch (Exception e) {
                logger.warn("modelLine2WidgetLine 실패 modelLine=" + modelLine + " err=" + e.getMessage());
            }
        }
        return modelLine;
    }

    public void detachAll() {
        disposed = true;  // 이후 attach 호출 차단 (partListener race 등 방어)
        // states drain은 호출 스레드(WS 콜백일 수 있음)에서 안전하게 수행한다.
        final java.util.List<EditorState> toDispose;
        synchronized (this) {
            toDispose = new java.util.ArrayList<>(states.values());
            states.clear();
            deferredFiles.clear();
        }
        // 실제 widget dispose / listener 제거는 SWT UI 스레드에서.
        runOnUiThread(() -> {
            for (EditorState s : toDispose) detach(s);
            unregisterDeferredAttach();
        });
    }

    public void detach(String absolutePath) {
        final EditorState s;
        synchronized (this) {
            s = states.remove(absolutePath);
        }
        if (s == null) return;
        runOnUiThread(() -> detach(s));
    }

    private void runOnUiThread(Runnable r) {
        Display d = Display.getDefault();
        if (Display.getCurrent() == d) {
            r.run();
        } else {
            d.asyncExec(r);
        }
    }

    public Set<String> getAttachedPaths() {
        return states.keySet();
    }

    public void attachAll(TurnReview review) {
        if (disposed || review == null) return;
        IWorkbenchPage page = null;
        try {
            page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
        } catch (Exception ignored) {}
        for (TurnFileChange file : review.getFilesUnmodifiable()) {
            ITextEditor editor = findOpenEditorForPath(page, file.getPath());
            attach(editor, file);
        }
    }

    // ──────────────────────────────────────────────
    //  내부
    // ──────────────────────────────────────────────

    private void detach(EditorState state) {
        try {
            if (state.widget != null && !state.widget.isDisposed()) {
                if (state.bgListener != null) {
                    try { state.widget.removeLineBackgroundListener(state.bgListener); } catch (Exception ignored) {}
                    state.bgListener = null;
                }
                if (state.paintListener != null) {
                    try { state.widget.removePaintListener(state.paintListener); } catch (Exception ignored) {}
                }
                if (state.spacingProvider != null) {
                    try { state.spacingProvider.clear(); } catch (Exception ignored) {}
                    try { state.widget.setLineSpacingProvider(null); } catch (Exception ignored) {}
                }
                try { state.widget.setLeftMargin(state.originalLeftMargin); } catch (Exception ignored) {}
                try { state.widget.setTopMargin(state.originalTopMargin); } catch (Exception ignored) {}
                try { state.widget.redraw(); } catch (Exception ignored) {}
            }
            // DiffPaintListener는 자체 dispose()로 color 등을 정리한다.
            if (state.paintListener != null) {
                try { state.paintListener.dispose(); } catch (Exception ignored) {}
                state.paintListener = null;
            }
        } catch (Exception e) {
            logger.warn("V2 inline diff detach 실패 path=" + state.absolutePath + " err=" + e.getMessage());
        }
        if (state.insertBg != null && !state.insertBg.isDisposed()) {
            try { state.insertBg.dispose(); } catch (Exception ignored) {}
        }
        state.insertBg = null;
    }

    private boolean isDarkTheme(StyledText widget) {
        try {
            Color bg = widget.getBackground();
            if (bg == null) return false;
            return (bg.getRed() + bg.getGreen() + bg.getBlue()) / 3 < 128;
        } catch (Exception e) {
            return false;
        }
    }

    private ITextViewer adaptToTextViewer(ITextEditor editor) {
        Class<?> current = editor.getClass();
        while (current != null) {
            try {
                Method m = current.getDeclaredMethod("getSourceViewer");
                m.setAccessible(true);
                Object v = m.invoke(editor);
                if (v instanceof ITextViewer) return (ITextViewer) v;
            } catch (NoSuchMethodException ignored) {
            } catch (Exception e) {
                logger.warn("getSourceViewer 호출 실패: " + e.getMessage());
                break;
            }
            current = current.getSuperclass();
        }
        return null;
    }

    private void registerDeferredAttach(TurnFileChange file) {
        synchronized (deferredFiles) {
            // 같은 path가 이미 등록되어 있으면 갱신
            deferredFiles.removeIf(f -> f.getPath() != null && f.getPath().equals(file.getPath()));
            deferredFiles.add(file);
        }
        if (partListener != null) return;
        try {
            IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            if (page == null) return;
            partListener = new IPartListener2() {
                @Override public void partActivated(IWorkbenchPartReference ref) { tryAttach(ref); }
                @Override public void partVisible(IWorkbenchPartReference ref) { tryAttach(ref); }
                @Override public void partOpened(IWorkbenchPartReference ref) { tryAttach(ref); }
                @Override public void partBroughtToTop(IWorkbenchPartReference ref) { tryAttach(ref); }
                @Override public void partClosed(IWorkbenchPartReference ref) {}
                @Override public void partDeactivated(IWorkbenchPartReference ref) {}
                @Override public void partHidden(IWorkbenchPartReference ref) {}
                @Override public void partInputChanged(IWorkbenchPartReference ref) {}

                private void tryAttach(IWorkbenchPartReference ref) {
                    try {
                        Object part = ref.getPart(false);
                        if (!(part instanceof ITextEditor)) return;
                        ITextEditor te = (ITextEditor) part;
                        String absPath = inputAbsolutePath(te);
                        if (absPath == null) return;
                        TurnFileChange match;
                        synchronized (deferredFiles) {
                            match = null;
                            for (TurnFileChange f : deferredFiles) {
                                if (absPath.equals(f.getPath())) { match = f; break; }
                            }
                        }
                        if (match != null) attach(te, match);
                    } catch (Exception ignored) {}
                }
            };
            page.addPartListener(partListener);
        } catch (Exception e) {
            logger.warn("deferred attach 등록 실패: " + e.getMessage());
        }
    }

    private void unregisterDeferredAttach() {
        if (partListener == null) return;
        try {
            IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            if (page != null) page.removePartListener(partListener);
        } catch (Exception ignored) {}
        partListener = null;
    }

    private ITextEditor findOpenEditorForPath(IWorkbenchPage page, String absolutePath) {
        if (page == null || absolutePath == null) return null;
        try {
            for (org.eclipse.ui.IEditorReference ref : page.getEditorReferences()) {
                org.eclipse.ui.IEditorPart part = ref.getEditor(false);
                if (!(part instanceof ITextEditor)) continue;
                String inputPath = inputAbsolutePath((ITextEditor) part);
                if (absolutePath.equals(inputPath)) return (ITextEditor) part;
            }
        } catch (Exception e) {
            logger.warn("findOpenEditorForPath 실패: " + e.getMessage());
        }
        return null;
    }

    private String inputAbsolutePath(ITextEditor editor) {
        try {
            org.eclipse.ui.IEditorInput input = editor.getEditorInput();
            if (input == null) return null;
            Object fileAdapter = input.getAdapter(java.io.File.class);
            if (fileAdapter instanceof java.io.File) {
                return ((java.io.File) fileAdapter).getAbsolutePath();
            }
            org.eclipse.core.resources.IFile f = input.getAdapter(org.eclipse.core.resources.IFile.class);
            if (f != null && f.getLocation() != null) {
                return f.getLocation().toFile().getAbsolutePath();
            }
        } catch (Exception ignored) {}
        return null;
    }
}
