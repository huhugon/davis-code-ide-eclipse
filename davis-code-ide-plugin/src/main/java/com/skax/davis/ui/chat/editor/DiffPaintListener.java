package com.skax.davis.ui.chat.editor;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;

/**
 * Diff 시각화를 위한 PaintListener.
 *
 * <ul>
 *   <li>삭제 라인: 빨강 배경 가상 라인 (spacing 공간에 렌더링)</li>
 *   <li>삽입 라인: "+" 기호 (leftMargin 영역에 렌더링)</li>
 *   <li>Accept/Reject 버튼: 가상 라인 (spacing 공간에 버튼 스타일로 렌더링)</li>
 * </ul>
 */
public class DiffPaintListener implements PaintListener {

    // ──────────────────────────────────────────────
    //  삭제 라인 엔트리
    // ──────────────────────────────────────────────

    public static class DeleteLineEntry {
        public final int anchorWidgetLine;
        public final List<String> lines;
        public final String hunkId;
        public int bottomPadding; // delete 라인 아래에 버튼 공간 확보용 (px)

        public DeleteLineEntry(int anchorWidgetLine, List<String> lines, String hunkId) {
            this.anchorWidgetLine = anchorWidgetLine;
            this.lines = lines;
            this.hunkId = hunkId;
        }
    }

    // ──────────────────────────────────────────────
    //  버튼 가상 라인 엔트리
    // ──────────────────────────────────────────────

    public static class ButtonLineEntry {
        public final int anchorWidgetLine; // 이 라인 아래(또는 위)에 그림
        public final String fileId;
        public final String hunkId;
        public String status; // "pending" | "accepted" | "rejected"
        public boolean aboveAnchor; // true: anchor 위에 그림 (delete-only hunk)

        public ButtonLineEntry(int anchorWidgetLine, String fileId, String hunkId) {
            this.anchorWidgetLine = anchorWidgetLine;
            this.fileId = fileId;
            this.hunkId = hunkId;
            this.status = "pending";
        }
    }

    // ──────────────────────────────────────────────
    //  콜백
    // ──────────────────────────────────────────────

    public interface ButtonClickCallback {
        void onAccept(String fileId, String hunkId);
        void onReject(String fileId, String hunkId);
    }

    // ──────────────────────────────────────────────
    //  필드
    // ──────────────────────────────────────────────

    private final StyledText widget;
    private final List<DeleteLineEntry> deleteEntries = new ArrayList<>();
    private final List<ButtonLineEntry> buttonEntries = new ArrayList<>();
    private java.util.Set<Integer> insertLines;
    private ButtonClickCallback buttonCallback;
    private MouseAdapter mouseListener;
    private org.eclipse.swt.events.MouseMoveListener mouseMoveListener;
    private org.eclipse.swt.graphics.Cursor handCursor;
    private org.eclipse.swt.graphics.Cursor defaultCursor;

    // 색상
    private final boolean isDark;
    private Color redBg;
    private Color textColor;
    private Color prefixColor;
    private Color greenFg;
    private Color acceptBtnBg;
    private Color acceptBtnFg;
    private Color rejectBtnBg;
    private Color rejectBtnFg;
    private Color btnBorder;
    private Color statusFg;
    private Color barBg;
    private Color focusBarColor;

    // 포커스 인디케이터 (∧∨ hunk 이동 시 현재 hunk 좌측 파란 바)
    private String focusedHunkId;
    private int focusFirstLine = -1; // 0-based widget line
    private int focusLastLine = -1;  // 0-based widget line (button anchor)

    // 버튼 영역 (클릭 감지용, 매 paint마다 갱신)
    private final List<ButtonHitArea> hitAreas = new ArrayList<>();

    private static class ButtonHitArea {
        Rectangle rect;
        String fileId;
        String hunkId;
        String action; // "accept" or "reject"

        ButtonHitArea(Rectangle rect, String fileId, String hunkId, String action) {
            this.rect = rect;
            this.fileId = fileId;
            this.hunkId = hunkId;
            this.action = action;
        }
    }

    // ──────────────────────────────────────────────
    //  생성자
    // ──────────────────────────────────────────────

    public DiffPaintListener(StyledText widget) {
        this.widget = widget;

        Color editorBg = widget.getBackground();
        isDark = (editorBg.getRed() + editorBg.getGreen() + editorBg.getBlue()) / 3 < 128;

        // 삭제 라인 색상
        redBg = isDark
            ? new Color(widget.getDisplay(), 60, 40, 40)
            : new Color(widget.getDisplay(), 255, 220, 220);
        textColor = new Color(widget.getDisplay(), 173, 186, 199);
        prefixColor = new Color(widget.getDisplay(), 118, 131, 144);

        // "+" 기호 색상
        greenFg = isDark
            ? new Color(widget.getDisplay(), 80, 180, 80)
            : new Color(widget.getDisplay(), 0, 128, 0);

        // Accept 버튼 색상
        acceptBtnBg = isDark
            ? new Color(widget.getDisplay(), 30, 80, 40)
            : new Color(widget.getDisplay(), 200, 240, 200);
        acceptBtnFg = isDark
            ? new Color(widget.getDisplay(), 100, 220, 100)
            : new Color(widget.getDisplay(), 0, 120, 0);

        // Reject 버튼 색상
        rejectBtnBg = isDark
            ? new Color(widget.getDisplay(), 80, 30, 30)
            : new Color(widget.getDisplay(), 240, 200, 200);
        rejectBtnFg = isDark
            ? new Color(widget.getDisplay(), 220, 100, 100)
            : new Color(widget.getDisplay(), 180, 0, 0);

        // 버튼 테두리
        btnBorder = isDark
            ? new Color(widget.getDisplay(), 80, 80, 80)
            : new Color(widget.getDisplay(), 180, 180, 180);

        // ✓/✗ 상태 텍스트 색상
        statusFg = isDark
            ? new Color(widget.getDisplay(), 140, 140, 140)
            : new Color(widget.getDisplay(), 100, 100, 100);

        // 버튼 라인 배경
        barBg = isDark
            ? new Color(widget.getDisplay(), 35, 35, 35)
            : new Color(widget.getDisplay(), 245, 245, 245);

        // 포커스 인디케이터 (좌측 파란 바)
        focusBarColor = isDark
            ? new Color(widget.getDisplay(), 40, 100, 180)
            : new Color(widget.getDisplay(), 30, 80, 150);

        // 마우스 클릭 리스너
        mouseListener = new MouseAdapter() {
            @Override
            public void mouseUp(MouseEvent e) {
                for (ButtonHitArea hit : hitAreas) {
                    if (hit.rect.contains(e.x, e.y)) {
                        if (buttonCallback != null) {
                            if ("accept".equals(hit.action)) {
                                buttonCallback.onAccept(hit.fileId, hit.hunkId);
                            } else if ("reject".equals(hit.action)) {
                                buttonCallback.onReject(hit.fileId, hit.hunkId);
                            }
                        }
                        break;
                    }
                }
            }
        };
        widget.addMouseListener(mouseListener);

        // 마우스 이동 리스너 (버튼 위 → 손가락 커서)
        handCursor = new org.eclipse.swt.graphics.Cursor(widget.getDisplay(), SWT.CURSOR_HAND);
        defaultCursor = widget.getCursor();
        mouseMoveListener = new org.eclipse.swt.events.MouseMoveListener() {
            @Override
            public void mouseMove(org.eclipse.swt.events.MouseEvent e) {
                boolean onButton = false;
                for (ButtonHitArea hit : hitAreas) {
                    if (hit.rect.contains(e.x, e.y)) {
                        onButton = true;
                        break;
                    }
                }
                widget.setCursor(onButton ? handCursor : defaultCursor);
            }
        };
        widget.addMouseMoveListener(mouseMoveListener);
    }

    // ──────────────────────────────────────────────
    //  설정
    // ──────────────────────────────────────────────

    public void setInsertLines(java.util.Set<Integer> lines) {
        this.insertLines = lines;
    }

    public void setButtonCallback(ButtonClickCallback callback) {
        this.buttonCallback = callback;
    }

    // ──────────────────────────────────────────────
    //  포커스 인디케이터 관리
    // ──────────────────────────────────────────────

    public void setFocusedHunk(String hunkId, int firstLine, int lastLine) {
        this.focusedHunkId = hunkId;
        this.focusFirstLine = firstLine;
        this.focusLastLine = lastLine;
    }

    public void clearFocusedHunk() {
        this.focusedHunkId = null;
        this.focusFirstLine = -1;
        this.focusLastLine = -1;
    }

    // ──────────────────────────────────────────────
    //  삭제 라인 엔트리 관리
    // ──────────────────────────────────────────────

    public void addDeleteEntry(DeleteLineEntry entry) {
        deleteEntries.add(entry);
    }

    public void removeDeleteEntriesByHunkId(String hunkId) {
        deleteEntries.removeIf(new java.util.function.Predicate<DeleteLineEntry>() {
            @Override
            public boolean test(DeleteLineEntry e) {
                return hunkId.equals(e.hunkId);
            }
        });
    }

    // ──────────────────────────────────────────────
    //  버튼 라인 엔트리 관리
    // ──────────────────────────────────────────────

    public void addButtonEntry(ButtonLineEntry entry) {
        buttonEntries.add(entry);
    }

    public void updateButtonStatus(String hunkId, String status) {
        for (ButtonLineEntry entry : buttonEntries) {
            if (hunkId.equals(entry.hunkId)) {
                entry.status = status;
            }
        }
    }

    public void removeButtonEntriesByHunkId(String hunkId) {
        buttonEntries.removeIf(new java.util.function.Predicate<ButtonLineEntry>() {
            @Override
            public boolean test(ButtonLineEntry e) {
                return hunkId.equals(e.hunkId);
            }
        });
    }

    public List<DeleteLineEntry> getDeleteEntries() {
        return deleteEntries;
    }

    public List<ButtonLineEntry> getButtonEntries() {
        return buttonEntries;
    }

    // ──────────────────────────────────────────────
    //  Paint
    // ──────────────────────────────────────────────

    @Override
    public void paintControl(PaintEvent event) {
        Font originalFont = event.gc.getFont();
        event.gc.setFont(widget.getFont());
        event.gc.setAdvanced(true);
        event.gc.setAntialias(SWT.ON);

        int lineHeight = widget.getLineHeight();
        int clientWidth = widget.getClientArea().width;
        int horizontalScroll = widget.getHorizontalPixel();

        // 클릭 영역 초기화 (매 paint마다 갱신)
        hitAreas.clear();

        // 1) 삭제 라인 그리기
        paintDeleteLines(event, lineHeight, clientWidth, horizontalScroll);

        // 2) "+" 기호 그리기
        paintInsertPrefixes(event, lineHeight);

        // 3) Accept/Reject 버튼 가상 라인 그리기
        paintButtonLines(event, lineHeight, clientWidth);

        // 4) 포커스 인디케이터 (좌측 파란 바, 항상 최상위에 표시)
        paintFocusIndicator(event, lineHeight);

        event.gc.setFont(originalFont);
    }

    private void paintFocusIndicator(PaintEvent event, int lineHeight) {
        if (focusedHunkId == null || focusFirstLine < 0 || focusLastLine < 0) return;

        try {
            int start = Math.max(0, Math.min(focusFirstLine, widget.getLineCount() - 1));
            int end = Math.max(0, Math.min(focusLastLine, widget.getLineCount() - 1));

            int startOffset = widget.getOffsetAtLine(start);
            Point startLoc = widget.getLocationAtOffset(startOffset);

            int endOffset = widget.getOffsetAtLine(end);
            Point endLoc = widget.getLocationAtOffset(endOffset);

            // Top Y: 삭제 라인 spacing이 위로 확장될 수 있음
            int topY = startLoc.y;
            for (DeleteLineEntry entry : deleteEntries) {
                if (focusedHunkId.equals(entry.hunkId)) {
                    try {
                        int anchorOffset = widget.getOffsetAtLine(entry.anchorWidgetLine);
                        Point anchorLoc = widget.getLocationAtOffset(anchorOffset);
                        int deleteTopY = anchorLoc.y - (entry.lines.size() * lineHeight) - entry.bottomPadding;
                        topY = Math.min(topY, deleteTopY);
                    } catch (Exception e) {
                        // ignore
                    }
                }
            }

            // Bottom Y: 버튼 spacing 영역까지 포함
            int bottomY = endLoc.y + lineHeight;
            for (ButtonLineEntry entry : buttonEntries) {
                if (focusedHunkId.equals(entry.hunkId)) {
                    try {
                        int anchorOffset = widget.getOffsetAtLine(entry.anchorWidgetLine);
                        Point anchorLoc = widget.getLocationAtOffset(anchorOffset);
                        int btnBottom = entry.aboveAnchor
                            ? anchorLoc.y  // 버튼이 anchor 위 → anchor 시작이 bottom
                            : anchorLoc.y + lineHeight + lineHeight;
                        if (btnBottom > bottomY) bottomY = btnBottom;
                    } catch (Exception e) {
                        // ignore
                    }
                }
            }

            // 뷰포트 클리핑
            int visibleHeight = widget.getClientArea().height;
            int clipTop = Math.max(topY, 0);
            int clipBottom = Math.min(bottomY, visibleHeight);
            if (clipTop < clipBottom) {
                event.gc.setBackground(focusBarColor);
                event.gc.fillRectangle(0, clipTop, 3, clipBottom - clipTop);
            }
        } catch (Exception e) {
            // ignore
        }
    }

    private void paintDeleteLines(PaintEvent event, int lineHeight, int clientWidth, int hScroll) {
        for (DeleteLineEntry entry : deleteEntries) {
            try {
                int widgetLine = entry.anchorWidgetLine;
                if (widgetLine < 0 || widgetLine >= widget.getLineCount()) continue;

                int lineOffset = widget.getOffsetAtLine(widgetLine);
                Point location = widget.getLocationAtOffset(lineOffset);

                int deleteCount = entry.lines.size();
                int startY = location.y - (deleteCount * lineHeight) - entry.bottomPadding;

                for (int i = 0; i < deleteCount; i++) {
                    int y = startY + (i * lineHeight);
                    if (y + lineHeight < 0 || y > widget.getClientArea().height) continue;

                    event.gc.setBackground(redBg);
                    event.gc.fillRectangle(0, y, clientWidth, lineHeight);

                    event.gc.setForeground(prefixColor);
                    event.gc.drawText("- ", -hScroll + 5, y, true);

                    event.gc.setForeground(textColor);
                    int prefixWidth = event.gc.textExtent("- ").x;
                    event.gc.drawText(entry.lines.get(i), -hScroll + 5 + prefixWidth, y, true);
                }
            } catch (Exception e) {
                // ignore
            }
        }
    }

    private void paintInsertPrefixes(PaintEvent event, int lineHeight) {
        if (insertLines == null || insertLines.isEmpty()) return;

        int topLine = widget.getTopIndex();
        int visibleLines = widget.getClientArea().height / lineHeight + 2;

        for (int line = topLine; line < topLine + visibleLines && line < widget.getLineCount(); line++) {
            if (insertLines.contains(line)) {
                try {
                    int lineOffset = widget.getOffsetAtLine(line);
                    Point location = widget.getLocationAtOffset(lineOffset);
                    event.gc.setForeground(greenFg);
                    event.gc.drawText("+", 2, location.y, true);
                } catch (Exception e) {
                    // ignore
                }
            }
        }
    }

    private void paintButtonLines(PaintEvent event, int lineHeight, int clientWidth) {
        for (ButtonLineEntry entry : buttonEntries) {
            try {
                int widgetLine = entry.anchorWidgetLine;
                if (widgetLine < 0 || widgetLine >= widget.getLineCount()) continue;

                int lineOffset = widget.getOffsetAtLine(widgetLine);
                Point location = widget.getLocationAtOffset(lineOffset);

                // 버튼 가상 라인 위치: anchor 아래(일반) 또는 위(delete-only)
                int y = entry.aboveAnchor
                    ? location.y - lineHeight
                    : location.y + lineHeight;

                if (y + lineHeight < 0 || y > widget.getClientArea().height) continue;

                // 배경
                event.gc.setBackground(barBg);
                event.gc.fillRectangle(0, y, clientWidth, lineHeight);

                if ("pending".equals(entry.status)) {
                    drawPendingButtons(event, y, lineHeight, entry);
                } else if ("accepted".equals(entry.status)) {
                    drawStatusText(event, y, lineHeight, "\u2713 Accepted", acceptBtnFg);
                } else if ("rejected".equals(entry.status)) {
                    drawStatusText(event, y, lineHeight, "\u2717 Rejected", rejectBtnFg);
                }
            } catch (Exception e) {
                // ignore
            }
        }
    }

    private void drawPendingButtons(PaintEvent event, int y, int lineHeight, ButtonLineEntry entry) {
        GC gc = event.gc;
        int btnHeight = lineHeight - 6;
        int btnY = y + 3;
        int margin = 20;

        // Accept 버튼 (좌측)
        String acceptText = "  Accept  ";
        Point acceptSize = gc.textExtent(acceptText);
        int acceptW = acceptSize.x + 8;
        int acceptX = margin;

        gc.setBackground(acceptBtnBg);
        gc.fillRoundRectangle(acceptX, btnY, acceptW, btnHeight, 4, 4);
        gc.setForeground(acceptBtnFg);
        gc.drawText(acceptText, acceptX + 4, btnY + (btnHeight - acceptSize.y) / 2, true);

        hitAreas.add(new ButtonHitArea(
            new Rectangle(acceptX, btnY, acceptW, btnHeight),
            entry.fileId, entry.hunkId, "accept"));

        // Reject 버튼 (우측)
        String rejectText = "  Reject  ";
        Point rejectSize = gc.textExtent(rejectText);
        int rejectW = rejectSize.x + 8;
        int rejectX = acceptX + acceptW + 6;

        gc.setBackground(rejectBtnBg);
        gc.fillRoundRectangle(rejectX, btnY, rejectW, btnHeight, 4, 4);
        gc.setForeground(rejectBtnFg);
        gc.drawText(rejectText, rejectX + 4, btnY + (btnHeight - rejectSize.y) / 2, true);

        hitAreas.add(new ButtonHitArea(
            new Rectangle(rejectX, btnY, rejectW, btnHeight),
            entry.fileId, entry.hunkId, "reject"));
    }

    private void drawStatusText(PaintEvent event, int y, int lineHeight, String text, Color fg) {
        event.gc.setForeground(fg);
        Point size = event.gc.textExtent(text);
        event.gc.drawText(text, 20, y + (lineHeight - size.y) / 2, true);
    }

    // ──────────────────────────────────────────────
    //  정리
    // ──────────────────────────────────────────────

    public void clear() {
        deleteEntries.clear();
        buttonEntries.clear();
        hitAreas.clear();
    }

    public void dispose() {
        clear();
        insertLines = null;
        buttonCallback = null;

        if (mouseListener != null && !widget.isDisposed()) {
            widget.removeMouseListener(mouseListener);
        }
        mouseListener = null;
        if (mouseMoveListener != null && !widget.isDisposed()) {
            widget.removeMouseMoveListener(mouseMoveListener);
            widget.setCursor(defaultCursor);
        }
        mouseMoveListener = null;
        if (handCursor != null && !handCursor.isDisposed()) handCursor.dispose();
        handCursor = null;

        if (redBg != null && !redBg.isDisposed()) redBg.dispose();
        if (textColor != null && !textColor.isDisposed()) textColor.dispose();
        if (prefixColor != null && !prefixColor.isDisposed()) prefixColor.dispose();
        if (greenFg != null && !greenFg.isDisposed()) greenFg.dispose();
        if (acceptBtnBg != null && !acceptBtnBg.isDisposed()) acceptBtnBg.dispose();
        if (acceptBtnFg != null && !acceptBtnFg.isDisposed()) acceptBtnFg.dispose();
        if (rejectBtnBg != null && !rejectBtnBg.isDisposed()) rejectBtnBg.dispose();
        if (rejectBtnFg != null && !rejectBtnFg.isDisposed()) rejectBtnFg.dispose();
        if (btnBorder != null && !btnBorder.isDisposed()) btnBorder.dispose();
        if (statusFg != null && !statusFg.isDisposed()) statusFg.dispose();
        if (barBg != null && !barBg.isDisposed()) barBg.dispose();
        if (focusBarColor != null && !focusBarColor.isDisposed()) focusBarColor.dispose();
    }
}
