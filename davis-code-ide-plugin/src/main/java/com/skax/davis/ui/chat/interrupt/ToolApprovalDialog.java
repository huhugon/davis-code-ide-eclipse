package com.skax.davis.ui.chat.interrupt;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;

import com.fasterxml.jackson.databind.ObjectMapper;

/**
 * DC-631: Tool approval request dialog (ADR-011).
 *
 * 도구명 · 인자 · 사유 표시 + 30초 카운트다운 자동 거부.
 * "이 세션 동안 자동 승인" 체크박스 포함 (in-memory, ADR-011 §5 MVP).
 *
 * open() 반환값: APPROVED(0) 또는 DENIED(1)
 * isSessionAutoApprove(): 체크박스 선택 여부
 */
public class ToolApprovalDialog extends TitleAreaDialog {

    public static final int APPROVED = 0;
    public static final int DENIED   = 1;

    private static final int COUNTDOWN_SECONDS = 30;
    private static final ObjectMapper MAPPER = new ObjectMapper();

    private final String toolName;
    private final Object args;
    private final String reasonMessage;
    private final String reasonSource;

    private final ScheduledExecutorService countdownScheduler =
            Executors.newSingleThreadScheduledExecutor(r -> {
                Thread t = new Thread(r, "ToolApprovalDialog-countdown");
                t.setDaemon(true);
                return t;
            });
    private ScheduledFuture<?> countdownFuture;
    private final AtomicInteger secondsLeft = new AtomicInteger(COUNTDOWN_SECONDS);

    private int     dialogResult      = DENIED;
    private boolean sessionAutoApprove = false;

    private Label  countdownLabel;
    private Button autoApproveCheck;

    public ToolApprovalDialog(Shell parentShell, String toolName, Object args,
                              String reasonMessage, String reasonSource) {
        super(parentShell);
        this.toolName      = toolName      != null ? toolName      : "unknown";
        this.args          = args;
        this.reasonMessage = reasonMessage != null ? reasonMessage : "";
        this.reasonSource  = reasonSource  != null ? reasonSource  : "조직 정책";
        setShellStyle(getShellStyle() | SWT.RESIZE);
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("도구 실행 승인");
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite) super.createDialogArea(parent);
        setTitle("도구 실행 승인 (" + COUNTDOWN_SECONDS + "s)");
        setMessage("에이전트가 아래 도구를 실행하려 합니다.");

        Composite body = new Composite(area, SWT.NONE);
        body.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        body.setLayout(new GridLayout(2, false));

        addRow(body, "도구", toolName);
        addRow(body, "사유", reasonSource);

        // 인자 (코드블록 스타일 멀티라인)
        createFieldLabel(body, "인자");
        Text argsText = new Text(body, SWT.BORDER | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL | SWT.MULTI);
        GridData argsGd = new GridData(SWT.FILL, SWT.FILL, true, true);
        argsGd.heightHint = 72;
        argsText.setLayoutData(argsGd);
        argsText.setText(formatArgs(args));

        // 상세 사유
        if (!reasonMessage.isEmpty()) {
            createFieldLabel(body, "설명");
            Text reasonText = new Text(body, SWT.BORDER | SWT.READ_ONLY | SWT.WRAP | SWT.V_SCROLL);
            GridData rd = new GridData(SWT.FILL, SWT.FILL, true, true);
            rd.heightHint = 48;
            reasonText.setLayoutData(rd);
            reasonText.setText(reasonMessage);
        }

        // 이 세션 동안 자동 승인 체크박스
        new Label(body, SWT.NONE); // spacer
        autoApproveCheck = new Button(body, SWT.CHECK);
        autoApproveCheck.setText("이 세션 동안 자동 승인");
        autoApproveCheck.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));

        // 카운트다운 레이블
        new Label(body, SWT.NONE); // spacer
        countdownLabel = new Label(body, SWT.NONE);
        countdownLabel.setLayoutData(new GridData(SWT.LEFT, SWT.CENTER, false, false));
        countdownLabel.setText("자동 거부까지 " + COUNTDOWN_SECONDS + "초");

        startCountdown();
        return area;
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, APPROVED, "승인", true);
        createButton(parent, DENIED,   "거부", false);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        dialogResult = buttonId;
        if (autoApproveCheck != null && !autoApproveCheck.isDisposed()) {
            sessionAutoApprove = autoApproveCheck.getSelection();
        }
        stopCountdown();
        super.buttonPressed(buttonId == APPROVED ? OK : CANCEL);
    }

    @Override
    public boolean close() {
        stopCountdown();
        return super.close();
    }

    /** Opens the dialog and returns APPROVED or DENIED. */
    @Override
    public int open() {
        super.open();
        return dialogResult;
    }

    /** 체크박스 선택 여부 — 승인 후 InterruptManager에서 session 자동 승인 등록에 사용 */
    public boolean isSessionAutoApprove() {
        return sessionAutoApprove;
    }

    // -------------------------------------------------------------------------

    private void startCountdown() {
        countdownFuture = countdownScheduler.scheduleAtFixedRate(() -> {
            int remaining = secondsLeft.decrementAndGet();
            Display display = countdownLabel.getDisplay();
            if (display.isDisposed()) { stopCountdown(); return; }
            display.asyncExec(() -> {
                if (countdownLabel.isDisposed()) return;
                countdownLabel.setText("자동 거부까지 " + remaining + "초");
                countdownLabel.getParent().layout();
                // 제목도 갱신
                Shell s = countdownLabel.getShell();
                if (s != null && !s.isDisposed()) {
                    setTitle("도구 실행 승인 (" + remaining + "s)");
                }
            });
            if (remaining <= 0) {
                stopCountdown();
                display.asyncExec(() -> {
                    dialogResult = DENIED;
                    cancelPressed();
                });
            }
        }, 1, 1, TimeUnit.SECONDS);
    }

    private void stopCountdown() {
        if (countdownFuture != null) countdownFuture.cancel(false);
        countdownScheduler.shutdown();
    }

    private String formatArgs(Object argsObj) {
        if (argsObj == null) return "";
        try {
            String json = MAPPER.writerWithDefaultPrettyPrinter().writeValueAsString(argsObj);
            return json.length() > 400 ? json.substring(0, 400) + "\n…" : json;
        } catch (Exception e) {
            return argsObj.toString();
        }
    }

    private void addRow(Composite parent, String labelText, String value) {
        createFieldLabel(parent, labelText);
        Text text = new Text(parent, SWT.BORDER | SWT.READ_ONLY);
        text.setText(value != null ? value : "");
        text.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
    }

    private void createFieldLabel(Composite parent, String text) {
        Label label = new Label(parent, SWT.NONE);
        label.setText(text);
        label.setLayoutData(new GridData(SWT.RIGHT, SWT.TOP, false, false));
    }
}
