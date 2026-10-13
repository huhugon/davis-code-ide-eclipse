package com.skax.davis.ui.notification;

import java.io.File;
import java.nio.file.Paths;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.filesystem.IFileStore;
import org.eclipse.jface.dialogs.Dialog;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.SashForm;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.FontData;
import org.eclipse.swt.graphics.GC;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableItem;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.ide.IDE;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;

/**
 * 알림 센터 — 보관된 알림 목록 + 선택 항목 전문/첨부.
 *
 * <p>토스트는 요약만 보여주고 사라진다. 전문 확인·첨부 열기·읽음 관리는 여기가 담당한다.
 * 상태바 배지 클릭 또는 토스트 본문 클릭으로 열린다.</p>
 *
 * <p>항목을 선택하면 그 자리에서 읽음 처리된다 — "열어봤다"가 곧 읽음이라는 관례를 따른다.</p>
 */
public final class NotificationCenterDialog extends Dialog {

    private static final Logger logger = LoggerFactory.getLogger(NotificationCenterDialog.class);

    private static final int MARK_ALL_READ_ID = IDialogConstants.CLIENT_ID + 1;
    private static final int CLEAR_ID = IDialogConstants.CLIENT_ID + 2;
    private static final int OPEN_ATTACHMENT_ID = IDialogConstants.CLIENT_ID + 3;
    /** 예약 작업 전용 대화 열기 */
    private static final int OPEN_CHAT_ID = IDialogConstants.CLIENT_ID + 4;

    private static final SimpleDateFormat TIMESTAMP = new SimpleDateFormat("yyyy-MM-dd HH:mm");

    /** 미읽음 표식. 자리를 항상 차지해 읽음/미읽음 행의 제목 시작 x가 흔들리지 않게 한다. */
    private static final String UNREAD_MARKER = "● ";
    private static final int ROW_PADDING = 4;
    private static final int COLUMN_GAP = 12;
    /** 선택 행 배경을 전경 쪽으로 당기는 정도(%). 높일수록 진해진다. */
    private static final int SELECTION_TINT_PERCENT = 14;

    /** 동시에 여러 개가 뜨지 않도록 열려 있는 인스턴스를 추적한다. */
    private static NotificationCenterDialog current;

    private List<NotificationInboxItem> items;
    private Table table;
    private Text detail;
    /** owner-draw 전용 리소스 — table dispose 시 함께 해제한다. */
    private Font titleFont;
    private Color dimColor;
    private Color selectionColor;

    private NotificationCenterDialog(Shell parentShell) {
        super(parentShell);
        setShellStyle(getShellStyle() | SWT.RESIZE);
        setBlockOnOpen(false);
    }

    /**
     * 알림 센터를 연다. 이미 열려 있으면 새로 만들지 않고 그 창을 앞으로 가져온다
     * (토스트를 여러 번 클릭해도 창이 쌓이지 않게).
     *
     * <p>UI 스레드에서 호출해야 한다.</p>
     */
    public static void openCenter() {
        Display display = Display.getDefault();
        if (display == null || display.isDisposed()) {
            return;
        }
        if (current != null && current.getShell() != null && !current.getShell().isDisposed()) {
            current.getShell().setActive();
            current.refresh();
            return;
        }
        Shell parent = display.getActiveShell();
        current = new NotificationCenterDialog(parent);
        current.open();
    }

    @Override
    protected void configureShell(Shell shell) {
        super.configureShell(shell);
        shell.setText("AXGentic 알림 센터");
        shell.setSize(720, 460);
    }

    @Override
    protected Control createDialogArea(Composite parent) {
        Composite area = (Composite) super.createDialogArea(parent);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 8;
        layout.marginHeight = 8;
        area.setLayout(layout);

        SashForm sash = new SashForm(area, SWT.VERTICAL);
        sash.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        table = new Table(sash, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL);
        table.setHeaderVisible(false);
        table.setLinesVisible(false);
        table.addListener(SWT.Selection, e -> onSelectionChanged());
        installRowRenderer();

        detail = new Text(sash, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | SWT.READ_ONLY);

        sash.setWeights(new int[] { 55, 45 });

        refresh();
        return area;
    }

    /**
     * VSCode 알림 센터(QuickPick)와 같은 2단 행 렌더러를 설치한다.
     *
     * <pre>
     * ● Tests finished            에이전트 · 2026-07-29 16:53
     *   All 128 tests passed…     첨부 1건
     * </pre>
     *
     * <p>SWT {@code Table}은 셀당 한 줄만 그리므로 owner-draw({@code MeasureItem}/
     * {@code EraseItem}/{@code PaintItem})로 직접 그린다. 배경·선택 하이라이트는 플랫폼이
     * 그대로 그리게 두고({@code EraseItem}에서 FOREGROUND 만 해제) 텍스트만 우리가 그린다 —
     * 그래야 OS 테마·다크 모드 선택색이 유지된다.</p>
     */
    private void installRowRenderer() {
        Display display = table.getDisplay();

        FontData[] titleData = table.getFont().getFontData();
        for (FontData fd : titleData) {
            fd.setStyle(fd.getStyle() | SWT.BOLD);
        }
        titleFont = new Font(display, titleData);

        // 보조 텍스트(발신원·시각·본문 미리보기)용 흐린 색 — 전경/배경을 절반 섞어
        // 만든다. 고정 회색을 쓰면 다크 테마에서 뭉개진다.
        dimColor = mix(display, table.getForeground(), table.getBackground(), 50);
        // 선택 배경 — OS 기본 선택색(진한 파랑)은 이 목록처럼 여러 줄 텍스트를 담는 행에
        // 넓게 깔리면 눈이 피로하다. 배경을 전경 쪽으로 살짝만 당겨 은은한 톤으로 만든다.
        selectionColor = mix(display, table.getBackground(), table.getForeground(),
                SELECTION_TINT_PERCENT);

        table.addListener(SWT.MeasureItem, event -> {
            int lineHeight = event.gc.getFontMetrics().getHeight();
            event.height = lineHeight * 2 + ROW_PADDING * 2;
        });

        // 텍스트는 PaintItem 에서 직접 그리므로 기본 전경 그리기를 끈다. 마우스 오버(HOT)와
        // 선택(SELECTED) 하이라이트도 OS 에 맡기지 않는다 — Windows 테마가 행 전체에 진한
        // 파란 배경을 깔아 여러 줄 텍스트 위에서 눈이 피로해진다. 선택 표시는 아래에서
        // 은은한 톤으로 직접 칠한다.
        table.addListener(SWT.EraseItem, event -> {
            boolean selected = (event.detail & SWT.SELECTED) != 0;
            event.detail &= ~(SWT.FOREGROUND | SWT.HOT | SWT.SELECTED);
            if (!selected || selectionColor == null || selectionColor.isDisposed()) {
                return;
            }
            GC gc = event.gc;
            Color previous = gc.getBackground();
            gc.setBackground(selectionColor);
            // event.width 는 컬럼 폭이라 단일 컬럼에서도 행 전체를 덮지 못할 수 있다.
            gc.fillRectangle(event.x, event.y, table.getClientArea().width, event.height);
            gc.setBackground(previous);
        });

        table.addListener(SWT.PaintItem, event -> {
            Object data = event.item.getData();
            if (!(data instanceof NotificationInboxItem)) {
                return;
            }
            paintRow(event, (NotificationInboxItem) data);
        });

        table.addDisposeListener(e -> {
            if (titleFont != null && !titleFont.isDisposed()) {
                titleFont.dispose();
            }
            if (dimColor != null && !dimColor.isDisposed()) {
                dimColor.dispose();
            }
            if (selectionColor != null && !selectionColor.isDisposed()) {
                selectionColor.dispose();
            }
        });
    }

    private void paintRow(Event event, NotificationInboxItem item) {
        GC gc = event.gc;
        NotificationPayload payload = item.getPayload();

        // 선택 배경을 은은한 톤으로 직접 칠하므로(EraseItem), 텍스트 색은 선택 여부와
        // 무관하게 평소와 같다. OS 선택색을 쓸 때 필요했던 흰 글씨 전환이 여기서는 오히려
        // 배경에 묻힌다.
        Color primary = table.getForeground();
        Color secondary = dimColor;

        Font originalFont = gc.getFont();
        int x = event.x + ROW_PADDING;
        int lineHeight = gc.getFontMetrics().getHeight();
        int topY = event.y + ROW_PADDING;
        int bottomY = topY + lineHeight;

        // ── 1행: 미읽음 마커 + 제목(굵게) + 발신원·시각(흐리게, 오른쪽 이어붙임)
        gc.setForeground(primary);
        if (!item.isRead()) {
            gc.drawText(UNREAD_MARKER, x, topY, true);
        }
        int titleX = x + gc.textExtent(UNREAD_MARKER).x;

        gc.setFont(titleFont);
        String title = payload.getDisplayTitle();
        gc.drawText(title, titleX, topY, true);
        int metaX = titleX + gc.textExtent(title).x + COLUMN_GAP;
        gc.setFont(originalFont);

        gc.setForeground(secondary);
        gc.drawText(payload.getSourceLabel() + " · "
                + TIMESTAMP.format(new Date(item.getReceivedAt())), metaX, topY, true);

        // ── 2행: 본문 미리보기(개행은 공백으로) + 첨부 건수
        String preview = payload.getMessage().replaceAll("\\s+", " ").trim();
        int attachmentCount = payload.getAttachments().size();
        if (attachmentCount > 0) {
            preview = preview + "    첨부 " + attachmentCount + "건";
        }
        gc.drawText(preview, titleX, bottomY, true);
    }

    /**
     * {@code base} 를 {@code toward} 쪽으로 {@code percent}% 만큼 당긴 색.
     *
     * <p>고정 색상값 대신 테마의 전경·배경에서 파생시켜, 라이트/다크 어느 쪽에서도
     * 대비가 유지되게 한다.</p>
     */
    private static Color mix(Display display, Color base, Color toward, int percent) {
        int p = Math.max(0, Math.min(100, percent));
        return new Color(display,
                base.getRed() + (toward.getRed() - base.getRed()) * p / 100,
                base.getGreen() + (toward.getGreen() - base.getGreen()) * p / 100,
                base.getBlue() + (toward.getBlue() - base.getBlue()) * p / 100);
    }

    @Override
    protected void createButtonsForButtonBar(Composite parent) {
        createButton(parent, OPEN_CHAT_ID, "대화 열기", false);
        createButton(parent, OPEN_ATTACHMENT_ID, "첨부 열기", false);
        createButton(parent, MARK_ALL_READ_ID, "전체 읽음", false);
        createButton(parent, CLEAR_ID, "모두 지우기", false);
        createButton(parent, IDialogConstants.CLOSE_ID, IDialogConstants.CLOSE_LABEL, true);
    }

    @Override
    protected void buttonPressed(int buttonId) {
        if (buttonId == IDialogConstants.CLOSE_ID) {
            close();
            return;
        }
        if (buttonId == MARK_ALL_READ_ID) {
            NotificationCenter.getInstance().getInbox().markAllRead();
            NotificationCenter.getInstance().broadcast();
            refresh();
            return;
        }
        if (buttonId == CLEAR_ID) {
            boolean confirmed = MessageDialog.openConfirm(getShell(), "AXGentic 알림 센터",
                    "보관된 알림을 모두 지울까요? 되돌릴 수 없습니다.");
            if (confirmed) {
                NotificationCenter.getInstance().getInbox().clear();
                NotificationCenter.getInstance().broadcast();
                refresh();
            }
            return;
        }
        if (buttonId == OPEN_ATTACHMENT_ID) {
            openSelectedAttachments();
            return;
        }
        if (buttonId == OPEN_CHAT_ID) {
            NotificationInboxItem item = selectedItem();
            if (item != null && ScheduleChatOpener.canOpen(item.getPayload(), item.getChatId())) {
                close();
                ScheduleChatOpener.open(item.getChatId());
            }
            return;
        }
        super.buttonPressed(buttonId);
    }

    @Override
    public boolean close() {
        current = null;
        return super.close();
    }

    /** 목록·상세를 저장소 스냅샷으로 다시 그린다. */
    private void refresh() {
        if (table == null || table.isDisposed()) {
            return;
        }
        int previousIndex = table.getSelectionIndex();
        items = NotificationCenter.getInstance().list();
        table.removeAll();

        for (NotificationInboxItem item : items) {
            TableItem row = new TableItem(table, SWT.NONE);
            // 실제 그리기는 owner-draw(paintRow)가 담당한다. setText는 접근성 도구·
            // 키보드 탐색이 읽는 평문 표현이며, 화면에는 그려지지 않는다(EraseItem에서
            // 기본 전경 그리기를 껐다).
            row.setText(plainSummary(item));
            row.setData(item);
        }

        if (items.isEmpty()) {
            setDetailText("보관된 알림이 없습니다.");
            updateAttachmentButton(false);
            updateOpenChatButton(null);
            return;
        }
        int index = previousIndex >= 0 && previousIndex < items.size() ? previousIndex : 0;
        table.setSelection(index);
        onSelectionChanged();
    }

    private void onSelectionChanged() {
        int index = table.getSelectionIndex();
        if (items == null || index < 0 || index >= items.size()) {
            setDetailText("");
            updateAttachmentButton(false);
            updateOpenChatButton(null);
            return;
        }
        NotificationInboxItem item = items.get(index);
        NotificationPayload payload = item.getPayload();

        StringBuilder text = new StringBuilder();
        text.append(payload.getDisplayTitle()).append(System.lineSeparator())
                .append(System.lineSeparator())
                .append(payload.getMessage()).append(System.lineSeparator());
        if (payload.getDetail() != null) {
            // 전문 — 상세 창은 크기 조절·스크롤이 되므로 그대로 보여 준다
            text.append(System.lineSeparator()).append(payload.getDetail().replace("\n", System.lineSeparator()))
                    .append(System.lineSeparator());
        }
        if (!payload.getAttachments().isEmpty()) {
            text.append(System.lineSeparator()).append("첨부:").append(System.lineSeparator());
            for (String attachment : payload.getAttachments()) {
                text.append("  ").append(attachment).append(System.lineSeparator());
            }
        }
        text.append(System.lineSeparator())
                .append("발신원: ").append(payload.getSourceLabel());
        if (payload.getRefId() != null && !payload.getRefId().trim().isEmpty()) {
            text.append("  ·  참조: ").append(payload.getRefId());
        }
        text.append("  ·  수신: ").append(TIMESTAMP.format(new Date(item.getReceivedAt())));
        setDetailText(text.toString());

        updateAttachmentButton(!payload.getAttachments().isEmpty());
        updateOpenChatButton(item);

        // 선택 = 열람 → 읽음 처리.미읽음 마커도 즉시 지워야 하지만 refresh()는
        // 선택을 다시 트리거해 재귀하므로, 해당 행만 다시 그린다.
        if (!item.isRead()) {
            NotificationCenter.getInstance().getInbox().markRead(item.getId());
            NotificationCenter.getInstance().broadcast();
            item.setRead(true);
            TableItem row = table.getItem(index);
            row.setText(plainSummary(item));
            table.redraw();
        }
    }

    /** 접근성·키보드 탐색용 평문 요약 (owner-draw가 그리는 내용과 같은 정보). */
    private static String plainSummary(NotificationInboxItem item) {
        NotificationPayload payload = item.getPayload();
        return (item.isRead() ? "" : "읽지 않음 ")
                + payload.getDisplayTitle()
                + " · " + payload.getSourceLabel()
                + " · " + TIMESTAMP.format(new Date(item.getReceivedAt()))
                + " · " + payload.getMessage().replaceAll("\\s+", " ").trim();
    }

    private void setDetailText(String text) {
        if (detail != null && !detail.isDisposed()) {
            detail.setText(text != null ? text : "");
        }
    }

    private NotificationInboxItem selectedItem() {
        if (table == null || table.isDisposed() || items == null) {
            return null;
        }
        int index = table.getSelectionIndex();
        return index >= 0 && index < items.size() ? items.get(index) : null;
    }

    /** [대화 열기] 는 예약 작업 알림이고 전용 대화가 있을 때만 켠다. */
    private void updateOpenChatButton(NotificationInboxItem item) {
        var button = getButton(OPEN_CHAT_ID);
        if (button != null && !button.isDisposed()) {
            button.setEnabled(item != null && ScheduleChatOpener.canOpen(item.getPayload(), item.getChatId()));
        }
    }

    private void updateAttachmentButton(boolean enabled) {
        var button = getButton(OPEN_ATTACHMENT_ID);
        if (button != null && !button.isDisposed()) {
            button.setEnabled(enabled);
        }
    }

    /**
     * 선택 항목의 첨부를 에디터로 연다. 첨부는 <b>절대경로 계약</b>이라 IDE는 상대경로를
     * 해석하지 않는다 — 경로가 그대로 열리지 않으면 안내만 하고 추측하지 않는다.
     */
    private void openSelectedAttachments() {
        int index = table.getSelectionIndex();
        if (items == null || index < 0 || index >= items.size()) {
            return;
        }
        for (String attachment : items.get(index).getPayload().getAttachments()) {
            openAttachment(attachment);
        }
    }

    private void openAttachment(String path) {
        String trimmed = path != null ? path.trim() : "";
        if (trimmed.isEmpty()) {
            return;
        }
        File file = new File(trimmed);
        if (!file.isFile()) {
            MessageDialog.openWarning(getShell(), "AXGentic 알림 센터",
                    "첨부 파일을 찾을 수 없습니다:" + System.lineSeparator() + trimmed);
            return;
        }
        try {
            IWorkbenchPage page = PlatformUI.getWorkbench().getActiveWorkbenchWindow().getActivePage();
            // 워크스페이스 밖 경로도 열 수 있어야 하므로 IFile이 아닌 file store로 연다
            // (첨부는 워크스페이스 내부라는 보장이 없다).
            IFileStore store = EFS.getLocalFileSystem().getStore(Paths.get(trimmed).toUri());
            IDE.openEditorOnFileStore(page, store);
        } catch (Exception e) {
            logger.warn("첨부 파일 열기 실패 {}: {}", trimmed, e.getMessage());
            MessageDialog.openWarning(getShell(), "AXGentic 알림 센터",
                    "첨부 파일을 열 수 없습니다:" + System.lineSeparator() + trimmed);
        }
    }
}
