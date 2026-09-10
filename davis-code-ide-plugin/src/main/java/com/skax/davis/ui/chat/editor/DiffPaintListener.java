package com.skax.davis.ui.chat.editor;

import java.util.ArrayList;
import java.util.List;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.events.PaintEvent;
import org.eclipse.swt.events.PaintListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Point;

/**
 * Diff 시각화를 위한 PaintListener.
 *
 * <ul>
 *   <li>삭제 라인: 빨강 배경 가상 라인 (spacing 공간에 렌더링)</li>
 *   <li>삽입 라인: "+" 기호 (leftMargin 영역에 렌더링)</li>
 * </ul>
 *
 * <p>표시 전용이다 — hunk 단위 결정 UI는 ADR-038 §1로 폐지됐다.</p>
 */
public class DiffPaintListener implements PaintListener {

    // ──────────────────────────────────────────────
    //  삭제 라인 엔트리
    // ──────────────────────────────────────────────

    public static class DeleteLineEntry {
        public final int anchorWidgetLine;
        public final List<String> lines;
        public final String hunkId;

        public DeleteLineEntry(int anchorWidgetLine, List<String> lines, String hunkId) {
            this.anchorWidgetLine = anchorWidgetLine;
            this.lines = lines;
            this.hunkId = hunkId;
        }
    }

    // ──────────────────────────────────────────────
    //  필드
    // ──────────────────────────────────────────────

    private final StyledText widget;
    private final List<DeleteLineEntry> deleteEntries = new ArrayList<>();
    private java.util.Set<Integer> insertLines;

    // 색상
    private final boolean isDark;
    private Color redBg;
    private Color textColor;
    private Color prefixColor;
    private Color greenFg;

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
    }

    // ──────────────────────────────────────────────
    //  설정
    // ──────────────────────────────────────────────

    public void setInsertLines(java.util.Set<Integer> lines) {
        this.insertLines = lines;
    }

    // ──────────────────────────────────────────────
    //  삭제 라인 엔트리 관리
    // ──────────────────────────────────────────────

    public void addDeleteEntry(DeleteLineEntry entry) {
        deleteEntries.add(entry);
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

        // 1) 삭제 라인 그리기
        paintDeleteLines(event, lineHeight, clientWidth, horizontalScroll);

        // 2) "+" 기호 그리기
        paintInsertPrefixes(event, lineHeight);

        event.gc.setFont(originalFont);
    }

    private void paintDeleteLines(PaintEvent event, int lineHeight, int clientWidth, int hScroll) {
        for (DeleteLineEntry entry : deleteEntries) {
            try {
                int widgetLine = entry.anchorWidgetLine;
                if (widgetLine < 0 || widgetLine >= widget.getLineCount()) continue;

                int lineOffset = widget.getOffsetAtLine(widgetLine);
                Point location = widget.getLocationAtOffset(lineOffset);

                int deleteCount = entry.lines.size();
                int startY = location.y - (deleteCount * lineHeight);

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

    // ──────────────────────────────────────────────
    //  정리
    // ──────────────────────────────────────────────

    public void clear() {
        deleteEntries.clear();
    }

    public void dispose() {
        clear();
        insertLines = null;

        if (redBg != null && !redBg.isDisposed()) redBg.dispose();
        if (textColor != null && !textColor.isDisposed()) textColor.dispose();
        if (prefixColor != null && !prefixColor.isDisposed()) prefixColor.dispose();
        if (greenFg != null && !greenFg.isDisposed()) greenFg.dispose();
    }
}
