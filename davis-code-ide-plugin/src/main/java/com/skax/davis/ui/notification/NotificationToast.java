package com.skax.davis.ui.notification;

import java.util.ArrayList;
import java.util.List;

import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Monitor;
import org.eclipse.swt.widgets.Shell;

import com.skax.davis.ui.preference.DavisPreferenceUtil;

/**
 * 사용자 대면 알림 토스트 — 화면 우하단에 쌓이는 비모달 팝업.
 *
 * <p>Eclipse 플랫폼에는 IntelliJ의 {@code NotificationGroup} 벌룬 같은 표준 토스트가 없다.
 * {@code MessageDialog}는 모달이라 턴 밖에서 도착하는 알림에 쓰면 작업을 가로막고,
 * 상태바만으로는 사용자가 알림 도착 자체를 인지하지 못한다. 그래서 <b>포커스를 빼앗지 않는</b>
 * 경량 SWT 팝업을 쓴다 — {@code open()} 대신 {@code setVisible(true)}로 띄워 활성 편집기의
 * 포커스를 유지한다.</p>
 *
 * <p>표시 수명은 status로 갈린다:</p>
 * <ul>
 *   <li>{@code normal} — 요청에 대한 결과. {@value #AUTO_CLOSE_MILLIS}ms 뒤 자동 소멸.</li>
 *   <li>{@code proactive} — 사용자가 시작하지 않은 알림. 자동 소멸하지 않는다 — 놓치면
 *       안 되는 게 이 채널의 존재 이유다. 사용자가 닫거나 알림 센터로 이동해야 사라진다.</li>
 * </ul>
 *
 * <p>본문 클릭 시 알림 센터가 열린다. 토스트는 요약만 보여주고, 첨부 열기·전문 확인은
 * 알림 센터가 담당한다.</p>
 */
public final class NotificationToast {

    /** normal 알림 자동 소멸까지의 시간. */
    private static final int AUTO_CLOSE_MILLIS = 10_000;

    /** 동시에 쌓이는 토스트 상한 — 초과 시 가장 오래된 것부터 닫는다. */
    private static final int MAX_VISIBLE = 4;

    private static final int TOAST_WIDTH = 380;
    private static final int SCREEN_MARGIN = 16;
    private static final int TOAST_GAP = 8;

    /** 현재 떠 있는 토스트 (아래→위 순서). UI 스레드에서만 접근한다. */
    private static final List<Shell> VISIBLE = new ArrayList<>();

    private NotificationToast() {
        // Utility class
    }

    /**
     * 토스트 1건 표시. <b>UI 스레드에서 호출해야 한다</b>
     * ({@link NotificationCenter}가 {@code Display.asyncExec}로 넘겨준다).
     */
    public static void show(NotificationPayload payload) {
        show(payload, null);
    }

    /**
     * 토스트 1건 표시 — 예약 작업 알림이고 chatId 가 있으면 [대화 열기] 링크를 붙인다.
     * <b>UI 스레드에서 호출해야 한다.</b>
     */
    public static void show(NotificationPayload payload, String chatId) {
        if (payload == null) {
            return;
        }
        Display display = Display.getDefault();
        if (display == null || display.isDisposed()) {
            return;
        }

        // 상한 초과 시 가장 오래된 토스트부터 정리 — 화면을 알림으로 덮지 않는다.
        while (VISIBLE.size() >= MAX_VISIBLE) {
            close(VISIBLE.get(0));
        }

        try {
            Shell shell = build(display, payload, chatId);
            VISIBLE.add(shell);
            layoutStack(display);
            // open()이 아니라 setVisible() — 활성 편집기의 포커스를 빼앗지 않기 위해서다.
            shell.setVisible(true);

            if (!payload.isProactive()) {
                display.timerExec(AUTO_CLOSE_MILLIS, () -> close(shell));
            }
        } catch (Exception e) {
            // 토스트는 부가 표시다 — 실패해도 알림 센터 보관·배지는 이미 끝나 있다.
        }
    }

    private static Shell build(Display display, NotificationPayload payload, String chatId) {
        boolean dark = isDarkTheme();
        Color background = dark ? new Color(display, 43, 45, 48) : new Color(display, 250, 250, 250);
        Color foreground = dark ? new Color(display, 220, 221, 222) : new Color(display, 32, 33, 36);
        Color subtle = dark ? new Color(display, 150, 152, 156) : new Color(display, 110, 112, 116);
        Color border = dark ? new Color(display, 70, 73, 77) : new Color(display, 200, 202, 206);

        // NO_TRIM + ON_TOP + TOOL: 타이틀바 없는 항상 위 팝업. 작업표시줄에 뜨지 않는다.
        Shell shell = new Shell(display, SWT.NO_TRIM | SWT.ON_TOP | SWT.TOOL);
        shell.setBackground(border);
        GridLayout shellLayout = new GridLayout(1, false);
        // marginWidth/Height 1px = 배경(border 색) 이 테두리처럼 보이게 하는 얇은 프레임
        shellLayout.marginWidth = 1;
        shellLayout.marginHeight = 1;
        shell.setLayout(shellLayout);

        Composite body = new Composite(shell, SWT.NONE);
        body.setBackground(background);
        body.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        GridLayout bodyLayout = new GridLayout(2, false);
        bodyLayout.marginWidth = 12;
        bodyLayout.marginHeight = 10;
        bodyLayout.verticalSpacing = 4;
        body.setLayout(bodyLayout);

        Label title = new Label(body, SWT.NONE);
        title.setBackground(background);
        title.setForeground(foreground);
        title.setText(truncate(payload.getDisplayTitle(), 60));
        title.setFont(boldFont(display, title));
        title.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        Label close = new Label(body, SWT.NONE);
        close.setBackground(background);
        close.setForeground(subtle);
        close.setText("✕");
        close.setToolTipText("닫기");
        close.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));
        close.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseUp(MouseEvent e) {
                close(shell);
            }
        });

        // 본문은 WRAP — 여러 줄 알림이 잘리지 않게 폭을 고정하고 높이를 계산시킨다.
        Label message = new Label(body, SWT.WRAP);
        message.setBackground(background);
        message.setForeground(foreground);
        message.setText(truncate(payload.getMessage(), 400));
        GridData messageData = new GridData(SWT.FILL, SWT.TOP, true, false, 2, 1);
        messageData.widthHint = TOAST_WIDTH - 30;
        message.setLayoutData(messageData);

        Label meta = new Label(body, SWT.NONE);
        meta.setBackground(background);
        meta.setForeground(subtle);
        int attachmentCount = payload.getAttachments().size();
        String metaText = payload.getSourceLabel()
                + (attachmentCount > 0 ? "  ·  첨부 " + attachmentCount + "건" : "")
                + "  ·  알림 센터";
        meta.setText(metaText);
        boolean canOpenChat = ScheduleChatOpener.canOpen(payload, chatId);
        meta.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, canOpenChat ? 1 : 2, 1));

        // 예약 작업 결과는 전용 대화에 있다 — 토스트에서 바로 그 대화로 간다.
        Label openChat = null;
        if (canOpenChat) {
            openChat = new Label(body, SWT.NONE);
            openChat.setBackground(background);
            openChat.setForeground(display.getSystemColor(SWT.COLOR_LINK_FOREGROUND));
            openChat.setText("대화 열기");
            openChat.setCursor(display.getSystemCursor(SWT.CURSOR_HAND));
            openChat.setLayoutData(new GridData(SWT.END, SWT.CENTER, false, false));
            openChat.addMouseListener(new MouseAdapter() {
                @Override
                public void mouseUp(MouseEvent e) {
                    close(shell);
                    ScheduleChatOpener.open(chatId);
                }
            });
        }

        // 본문 어디를 눌러도 알림 센터로 — 닫기(✕)만 예외.
        MouseAdapter openCenter = new MouseAdapter() {
            @Override
            public void mouseUp(MouseEvent e) {
                close(shell);
                NotificationCenterDialog.openCenter();
            }
        };
        for (Control control : new Control[] { body, title, message, meta }) {
            control.addMouseListener(openCenter);
        }

        shell.addDisposeListener(e -> {
            background.dispose();
            foreground.dispose();
            subtle.dispose();
            border.dispose();
            Font font = title.getFont();
            if (font != null && !font.isDisposed() && font != display.getSystemFont()) {
                font.dispose();
            }
        });

        Point size = shell.computeSize(TOAST_WIDTH, SWT.DEFAULT);
        shell.setSize(TOAST_WIDTH, size.y);
        return shell;
    }

    /** 우하단 기준으로 토스트를 아래에서 위로 쌓는다. */
    private static void layoutStack(Display display) {
        Monitor monitor = display.getPrimaryMonitor();
        Rectangle area = monitor != null ? monitor.getClientArea() : display.getBounds();

        int y = area.y + area.height - SCREEN_MARGIN;
        // 최근 것이 가장 아래에 오도록 역순 배치 (사용자 시선이 먼저 닿는 위치)
        for (int i = VISIBLE.size() - 1; i >= 0; i--) {
            Shell shell = VISIBLE.get(i);
            if (shell.isDisposed()) {
                continue;
            }
            Point size = shell.getSize();
            y -= size.y;
            shell.setLocation(area.x + area.width - size.x - SCREEN_MARGIN, y);
            y -= TOAST_GAP;
        }
    }

    private static void close(Shell shell) {
        if (shell == null) {
            return;
        }
        VISIBLE.remove(shell);
        if (!shell.isDisposed()) {
            shell.dispose();
        }
        Display display = Display.getDefault();
        if (display != null && !display.isDisposed()) {
            layoutStack(display);
        }
    }

    private static Font boldFont(Display display, Control control) {
        FontData[] data = control.getFont().getFontData();
        for (FontData fd : data) {
            fd.setStyle(fd.getStyle() | SWT.BOLD);
        }
        return new Font(display, data);
    }

    private static String truncate(String text, int max) {
        if (text == null) {
            return "";
        }
        String trimmed = text.trim();
        return trimmed.length() <= max ? trimmed : trimmed.substring(0, max - 1) + "…";
    }

    private static boolean isDarkTheme() {
        // 비-OSGi 환경(순수 유닛 테스트)에서 preference store 초기화가 Error를 던질 수 있다.
        try {
            return DavisPreferenceUtil.isDarkTheme();
        } catch (Throwable e) {
            return false;
        }
    }
}
