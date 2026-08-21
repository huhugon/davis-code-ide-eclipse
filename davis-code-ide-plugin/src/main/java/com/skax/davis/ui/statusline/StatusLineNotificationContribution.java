package com.skax.davis.ui.statusline;

import org.eclipse.jface.action.ContributionItem;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.graphics.Point;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Canvas;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.ui.notification.NotificationCenter;
import com.skax.davis.ui.notification.NotificationCenterDialog;

/**
 * Status Line contribution that shows unread user-facing notifications as a bell glyph.
 *
 * <p>보관된 알림이 없으면 아무것도 표시하지 않는다 — 상태바는 좁고, 볼 게 없을 때까지 자리를
 * 차지할 이유가 없다. 클릭하면 알림 센터가 열린다. 전부 읽어도 보관분이 있으면 종만 남겨
 * 진입점을 유지한다(감추면 알림 센터를 닫은 뒤 다시 열 방법이 없어진다).</p>
 *
 * <p>종 아이콘은 PNG 를 번들하지 않고 {@link GC} 로 직접 그린다 — 상태바 전경색을 그대로
 * 쓰므로 라이트/다크 테마에 자동으로 맞고, 아이콘 두 벌 관리와 build.properties 등재가
 * 필요 없다. 이 플러그인에는 종 아이콘 리소스가 없다.</p>
 *
 * <p>{@link StatusLineWorktreeContribution}을 템플릿으로 하며, {@link NotificationCenter}
 * 콜백은 WebSocket 스레드에서 오므로 {@link Display#asyncExec}로 UI를 갱신한다.</p>
 */
public class StatusLineNotificationContribution extends ContributionItem
        implements NotificationCenter.Listener {

    private static final Logger logger = LoggerFactory.getLogger(StatusLineNotificationContribution.class);
    private static final String ID = "davis.notification.statusline";

    /** 종 글리프가 차지하는 정사각 영역의 한 변. 상태바 높이에 맞춘 크기. */
    private static final int BELL_SIZE = 14;
    /** 종과 개수 텍스트 사이 간격. */
    private static final int GLYPH_TEXT_GAP = 3;
    /** 오른쪽 표시들과 시각적으로 분리하기 위한 꼬리 여백. */
    private static final int TRAILING_MARGIN = 8;

    private Composite container;
    private Canvas canvas;
    private volatile boolean disposed = false;
    private volatile int unreadCount = 0;
    private volatile int totalCount = 0;

    public StatusLineNotificationContribution() {
        super(ID);
        // 리스너는 인스턴스당 1회만 등록(생성자), 해제는 dispose(). fill()에서 등록하면
        // status line 재호출로 listener가 누적된다(StatusLineWorktreeContribution 선례).
        NotificationCenter.getInstance().addListener(this);
    }

    @Override
    public void fill(Composite parent) {
        container = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginHeight = 0;
        layout.marginWidth = 4;
        container.setLayout(layout);

        canvas = new Canvas(container, SWT.NONE);
        canvas.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        canvas.addPaintListener(e -> paint(e.gc));
        canvas.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseUp(MouseEvent e) {
                if (totalCount > 0) {
                    NotificationCenterDialog.openCenter();
                }
            }
        });

        render();
        logger.debug("StatusLine Notification contribution filled");
    }

    @Override
    public void onInboxChanged(int unread, int total) {
        unreadCount = Math.max(0, unread);
        totalCount = Math.max(0, total);
        uiAsync(this::render);
    }

    private void render() {
        if (disposed || canvas == null || canvas.isDisposed()) {
            return;
        }
        int unread = unreadCount;
        int total = totalCount;

        if (total > 0) {
            canvas.setToolTipText(unread > 0
                    ? "읽지 않은 알림 " + unread + "건 — 클릭하여 알림 센터 열기"
                    : "보관된 알림 " + total + "건 (모두 읽음) — 클릭하여 알림 센터 열기");
        } else {
            canvas.setToolTipText(null);
        }

        // 표시 내용에 따라 폭이 달라지므로 hint 를 갱신한 뒤 상위까지 재배치한다.
        // 안 하면 첫 렌더(빈 상태) 폭에 갇혀 종이 잘린다(StatusLineWorktreeContribution 선례).
        GridData data = (GridData) canvas.getLayoutData();
        data.widthHint = computeWidth();
        data.heightHint = BELL_SIZE + 2;
        canvas.redraw();

        if (container != null && !container.isDisposed()) {
            container.layout(true);
            Composite parent = container.getParent();
            if (parent != null && !parent.isDisposed()) {
                parent.layout(true, true);
            }
        }
    }

    /** 종 + (미읽음 개수) + 꼬리 여백. 보관분이 없으면 0 → 상태바에서 사라진다. */
    private int computeWidth() {
        if (totalCount <= 0) {
            return 0;
        }
        int width = BELL_SIZE;
        if (unreadCount > 0) {
            width += GLYPH_TEXT_GAP + textExtent(String.valueOf(unreadCount)).x;
        }
        return width + TRAILING_MARGIN;
    }

    private Point textExtent(String text) {
        GC gc = new GC(canvas);
        try {
            return gc.textExtent(text);
        } finally {
            gc.dispose();
        }
    }

    private void paint(GC gc) {
        if (totalCount <= 0) {
            return;
        }
        gc.setAntialias(SWT.ON);
        gc.setForeground(canvas.getForeground());
        gc.setBackground(canvas.getForeground()); // 글리프는 전경색으로 채운다

        int top = Math.max(0, (canvas.getSize().y - BELL_SIZE) / 2);
        drawBell(gc, 0, top);

        if (unreadCount > 0) {
            String count = String.valueOf(unreadCount);
            Point extent = gc.textExtent(count);
            int textY = top + (BELL_SIZE - extent.y) / 2;
            gc.drawText(count, BELL_SIZE + GLYPH_TEXT_GAP, textY, true);
        }
    }

    /**
     * {@value #BELL_SIZE}px 정사각 영역에 종을 그린다 — 꼭지, 위가 둥글고 아래로 벌어지는
     * 몸통, 바닥 림, 추. 좌표는 크기에 비례하지 않고 이 크기 기준으로 손으로 맞춘 값이다.
     */
    private void drawBell(GC gc, int x, int y) {
        // 좌표는 0..13(=BELL_SIZE-1) 안에 들어가야 한다. 벗어나면 Canvas 밖으로 잘린다.
        // 꼭지(손잡이) — y 0..1
        gc.fillOval(x + 6, y, 2, 2);
        // 몸통 상단 — 반원 돔 (arc 박스 y+1..y+10 의 위쪽 절반) — y 1..6
        gc.fillArc(x + 2, y + 1, 10, 10, 0, 180);
        // 몸통 하단 — 아래로 살짝 벌어지는 사다리꼴 — y 6..10
        gc.fillPolygon(new int[] {
            x + 2, y + 6,
            x + 12, y + 6,
            x + 13, y + 10,
            x + 1, y + 10
        });
        // 바닥 림 — y 10..11
        gc.fillRectangle(x + 1, y + 10, 12, 2);
        // 추 — y 11..13
        gc.fillOval(x + 5, y + 11, 3, 3);
    }

    @Override
    public boolean isDynamic() {
        return true;
    }

    private void uiAsync(Runnable r) {
        Display display = Display.getDefault();
        if (display == null || display.isDisposed()) {
            return;
        }
        display.asyncExec(() -> {
            if (!disposed) {
                r.run();
            }
        });
    }

    @Override
    public void dispose() {
        disposed = true;
        NotificationCenter.getInstance().removeListener(this);
        super.dispose();
        logger.debug("StatusLine Notification contribution disposed");
    }

    public boolean isDisposed() {
        return disposed;
    }
}
