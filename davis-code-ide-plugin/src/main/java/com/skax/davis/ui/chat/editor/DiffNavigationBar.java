package com.skax.davis.ui.chat.editor;

import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;

public class DiffNavigationBar extends Composite {

    public interface NavigationCallback {
        void onPrevHunk();
        void onNextHunk();
        void onAcceptFile();
        void onRejectFile();
        void onPrevFile();
        void onNextFile();
    }

    private Label hunkLabel;
    private Button prevHunkBtn;
    private Button nextHunkBtn;
    private Button rejectBtn;
    private Button acceptBtn;
    private Button prevFileBtn;
    private Button nextFileBtn;
    private Label fileLabel;
    private Label fileNameLabel;
    private NavigationCallback callback;

    // 색상 (dispose 필요)
    private Color bgColor;
    private Color fgColor;
    private Color fgDimColor;
    private Color acceptBg;
    private Color acceptFg;
    private Color borderColor;

    public DiffNavigationBar(Composite parent, int style) {
        super(parent, style);
        initColors();
        createControls();

        addDisposeListener(e -> disposeColors());
    }

    private void initColors() {
        Display display = getDisplay();
        bgColor = new Color(display, 240, 240, 240);      // 옅은 회색 배경
        fgColor = new Color(display, 60, 60, 60);          // 어두운 텍스트
        fgDimColor = new Color(display, 140, 140, 140);    // 흐린 텍스트
        acceptBg = new Color(display, 46, 160, 67);        // Accept 초록 배경
        acceptFg = new Color(display, 255, 255, 255);      // Accept 흰 텍스트
        borderColor = new Color(display, 200, 200, 200);   // 상단 구분선
    }

    private void disposeColors() {
        if (bgColor != null && !bgColor.isDisposed()) bgColor.dispose();
        if (fgColor != null && !fgColor.isDisposed()) fgColor.dispose();
        if (fgDimColor != null && !fgDimColor.isDisposed()) fgDimColor.dispose();
        if (acceptBg != null && !acceptBg.isDisposed()) acceptBg.dispose();
        if (acceptFg != null && !acceptFg.isDisposed()) acceptFg.dispose();
        if (borderColor != null && !borderColor.isDisposed()) borderColor.dispose();
    }

    private void createControls() {
        // 전체를 감싸는 외곽 레이아웃: 상단 구분선 + 콘텐츠
        GridLayout outerLayout = new GridLayout(1, false);
        outerLayout.marginHeight = 0;
        outerLayout.marginWidth = 0;
        outerLayout.verticalSpacing = 0;
        setLayout(outerLayout);
        setBackground(bgColor);

        // 상단 구분선
        Label topBorder = new Label(this, SWT.NONE);
        GridData borderData = new GridData(SWT.FILL, SWT.CENTER, true, false);
        borderData.heightHint = 1;
        topBorder.setLayoutData(borderData);
        topBorder.setBackground(borderColor);

        // 콘텐츠 영역 (중앙 정렬)
        Composite content = new Composite(this, SWT.NONE);
        content.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, false));
        content.setBackground(bgColor);

        GridLayout contentLayout = new GridLayout(11, false);
        contentLayout.marginHeight = 6;
        contentLayout.marginWidth = 16;
        contentLayout.horizontalSpacing = 6;
        content.setLayout(contentLayout);

        // ∧ 이전 Hunk
        prevHunkBtn = createFlatButton(content, "\u2227", "이전 Hunk");
        prevHunkBtn.addListener(SWT.Selection, e -> {
            if (callback != null) callback.onPrevHunk();
        });

        // Hunk 카운터
        hunkLabel = createStyledLabel(content, "0/0", fgColor);

        // ∨ 다음 Hunk
        nextHunkBtn = createFlatButton(content, "\u2228", "다음 Hunk");
        nextHunkBtn.addListener(SWT.Selection, e -> {
            if (callback != null) callback.onNextHunk();
        });

        // 구분자
        createSeparator(content);

        // [Accept] — 강조 (초록 텍스트)
        acceptBtn = new Button(content, SWT.PUSH);
        acceptBtn.setText("Accept");
        acceptBtn.setToolTipText("현재 파일 전체 Accept");
        acceptBtn.setForeground(acceptBg);
        acceptBtn.addListener(SWT.Selection, e -> {
            if (callback != null) callback.onAcceptFile();
        });

        // [Reject] — 빨간 텍스트
        Color rejectFg = new Color(getDisplay(), 200, 60, 60);
        rejectBtn = new Button(content, SWT.PUSH | SWT.FLAT);
        rejectBtn.setText("Reject");
        rejectBtn.setToolTipText("현재 파일 전체 Reject");
        rejectBtn.setForeground(rejectFg);
        rejectBtn.addDisposeListener(e -> rejectFg.dispose());
        rejectBtn.addListener(SWT.Selection, e -> {
            if (callback != null) callback.onRejectFile();
        });

        // 구분자
        createSeparator(content);

        // < 이전 파일
        prevFileBtn = createFlatButton(content, "<", "이전 파일");
        prevFileBtn.addListener(SWT.Selection, e -> {
            if (callback != null) callback.onPrevFile();
        });

        // 파일 카운터
        fileLabel = createStyledLabel(content, "0/0", fgColor);

        // > 다음 파일
        nextFileBtn = createFlatButton(content, ">", "다음 파일");
        nextFileBtn.addListener(SWT.Selection, e -> {
            if (callback != null) callback.onNextFile();
        });

        // 파일명 (우측으로 밀기)
        fileNameLabel = new Label(content, SWT.NONE);
        fileNameLabel.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        fileNameLabel.setBackground(bgColor);
        fileNameLabel.setForeground(fgDimColor);
        fileNameLabel.setText("");
    }

    private Button createFlatButton(Composite parent, String text, String tooltip) {
        Button btn = new Button(parent, SWT.PUSH | SWT.FLAT);
        btn.setText(text);
        btn.setToolTipText(tooltip);
        btn.setForeground(fgColor);
        return btn;
    }

    private Label createStyledLabel(Composite parent, String text, Color fg) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(text);
        label.setBackground(bgColor);
        label.setForeground(fg);
        return label;
    }

    private void createSeparator(Composite parent) {
        Label sep = new Label(parent, SWT.SEPARATOR | SWT.VERTICAL);
        GridData sepData = new GridData(SWT.CENTER, SWT.FILL, false, true);
        sepData.heightHint = 20;
        sep.setLayoutData(sepData);
    }

    public void setCallback(NavigationCallback callback) {
        this.callback = callback;
    }

    /**
     * Accept/Reject 버튼을 비활성화한다 (결정 완료 시).
     */
    public void disableDecisionButtons() {
        if (acceptBtn != null && !acceptBtn.isDisposed()) {
            acceptBtn.setEnabled(false);
        }
        if (rejectBtn != null && !rejectBtn.isDisposed()) {
            rejectBtn.setEnabled(false);
        }
    }

    public void updateFileInfo(int current, int total, String fileName) {
        if (!fileLabel.isDisposed()) {
            fileLabel.setText(current + "/" + total);
        }
        if (!fileNameLabel.isDisposed()) {
            fileNameLabel.setText(fileName != null ? fileName : "");
        }
        // 경계 disable
        if (prevFileBtn != null && !prevFileBtn.isDisposed()) {
            prevFileBtn.setEnabled(current > 1);
        }
        if (nextFileBtn != null && !nextFileBtn.isDisposed()) {
            nextFileBtn.setEnabled(current < total);
        }
        if (!fileLabel.isDisposed()) {
            fileLabel.getParent().layout(true);
        }
    }

    public void updateHunkInfo(int current, int total) {
        if (!hunkLabel.isDisposed()) {
            hunkLabel.setText(current + "/" + total);
            // 경계 disable
            if (prevHunkBtn != null && !prevHunkBtn.isDisposed()) {
                prevHunkBtn.setEnabled(current > 1);
            }
            if (nextHunkBtn != null && !nextHunkBtn.isDisposed()) {
                nextHunkBtn.setEnabled(current < total);
            }
            hunkLabel.getParent().layout(true);
        }
    }
}
