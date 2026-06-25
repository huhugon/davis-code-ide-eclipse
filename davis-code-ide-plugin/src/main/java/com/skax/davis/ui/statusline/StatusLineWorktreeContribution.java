package com.skax.davis.ui.statusline;

import org.eclipse.jface.action.ContributionItem;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.MouseAdapter;
import org.eclipse.swt.events.MouseEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Shell;

import com.skax.davis.ui.chat.service.ChatWebSocketManager;
import com.skax.davis.ui.chat.service.ChatWebSocketManagerRegistry;
import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.worktree.WorktreeStatusBroker;

/**
 * Status Line contribution that shows the active isolated worktree (DC-777).
 *
 * <p>VSCode 상태바와 동등: worktree 진입 시 {@code worktree: <name>}을 표시하고, 클릭하면
 * 병합(merge)/폐기(discard)를 선택해 Runtime에 {@code worktree_exit}를 보낸다. 변경은 Runtime이
 * 매 turn 자동 커밋하므로 보존(keep) 단계는 없다.</p>
 *
 * <p>{@link StatusLineRuntimeContribution}을 템플릿으로 하되, polling 대신 push 기반
 * {@link WorktreeStatusBroker}를 구독한다. broker 콜백은 WebSocket 스레드에서 오므로
 * {@link Display#asyncExec}로 UI를 갱신한다.</p>
 */
public class StatusLineWorktreeContribution extends ContributionItem
        implements WorktreeStatusBroker.Listener, WorktreeStatusBroker.ExitResultListener {

    private static final Logger logger = LoggerFactory.getLogger(StatusLineWorktreeContribution.class);
    private static final String ID = "davis.worktree.statusline";

    private Composite container;
    private Label label;
    private volatile boolean disposed = false;
    private volatile WorktreeStatusBroker.State current = WorktreeStatusBroker.State.inactive();

    public StatusLineWorktreeContribution() {
        super(ID);
        // 리스너는 인스턴스당 1회만 등록한다. fill()은 status line이 여러 번 호출할 수
        // 있어(레이아웃 갱신 등) 거기서 등록하면 listener가 누적되어 다이얼로그가 N개
        // 뜨는 버그가 생긴다. 등록은 생성자에서, 해제는 dispose()에서.
        WorktreeStatusBroker.getInstance().addListener(this);
        WorktreeStatusBroker.getInstance().addExitResultListener(this);
    }

    @Override
    public void fill(Composite parent) {
        container = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginHeight = 0;
        layout.marginWidth = 4;
        container.setLayout(layout);

        label = new Label(container, SWT.NONE);
        label.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, false, false));
        label.addMouseListener(new MouseAdapter() {
            @Override
            public void mouseUp(MouseEvent e) {
                onClick();
            }
        });

        render();
        logger.debug("StatusLine Worktree contribution filled");
    }

    @Override
    public void onWorktreeChanged(WorktreeStatusBroker.State state) {
        current = (state != null) ? state : WorktreeStatusBroker.State.inactive();
        uiAsync(this::render);
    }

    @Override
    public void onExitResult(boolean ok, String message) {
        uiAsync(() -> {
            Shell shell = activeShell();
            if (shell == null) {
                return;
            }
            String text = (message != null ? message : (ok ? "완료" : "실패"));
            if (ok) {
                MessageDialog.openInformation(shell, "Davis Worktree", text);
            } else {
                MessageDialog.openWarning(shell, "Davis Worktree", text);
            }
        });
    }

    private void render() {
        if (disposed || label == null || label.isDisposed()) {
            return;
        }
        WorktreeStatusBroker.State s = current;
        if (s.active && s.name != null) {
            // 오른쪽 Runtime 상태(● AXGentic: Connected)와 시각적으로 분리되도록 뒤에 구분 여백
            label.setText("worktree: " + s.name + "    ");
            StringBuilder tip = new StringBuilder("worktree: ").append(s.name);
            if (s.branch != null) {
                tip.append("\nbranch: ").append(s.branch);
            }
            tip.append("\nclick → merge / discard");
            label.setToolTipText(tip.toString());
        } else {
            label.setText("");
            label.setToolTipText(null);
        }
        // 텍스트 길이가 바뀌면 status line trim의 폭을 다시 계산해야 한다
        // (안 하면 첫 렌더(빈 텍스트) 폭에 갇혀 글자가 잘려 깨져 보인다).
        if (container != null && !container.isDisposed()) {
            container.layout(true);
            Composite parent = container.getParent();
            if (parent != null && !parent.isDisposed()) {
                parent.layout(true, true);
            }
        }
    }

    @Override
    public boolean isDynamic() {
        // 내용(폭)이 런타임에 바뀌므로 동적 기여로 표시 → 매니저가 폭을 재계산한다.
        return true;
    }

    private void onClick() {
        WorktreeStatusBroker.State s = current;
        if (!s.active || s.name == null) {
            return;
        }
        Shell shell = activeShell();
        if (shell == null) {
            return;
        }

        String[] buttons = new String[] { "병합 (merge)", "폐기 (discard)", "취소" };
        MessageDialog dialog = new MessageDialog(
            shell,
            "worktree '" + s.name + "' 작업 선택",
            null,
            "worktree를 원본 브랜치로 병합할지, 폐기할지 선택하세요.",
            MessageDialog.QUESTION,
            buttons,
            0
        );
        int result = dialog.open();
        String mode;
        if (result == 0) {
            mode = "merge";
        } else if (result == 1) {
            mode = "discard";
        } else {
            return; // 취소 또는 닫힘
        }

        if ("discard".equals(mode)) {
            boolean confirmed = MessageDialog.openConfirm(shell, "Davis Worktree",
                "worktree '" + s.name + "'를 폐기할까요?");
            if (!confirmed) {
                return;
            }
        }

        ChatWebSocketManager manager = ChatWebSocketManagerRegistry.getInstance().getFirstConnectedManager();
        if (manager == null) {
            MessageDialog.openWarning(shell, "Davis Worktree", "Runtime에 연결되어 있지 않습니다.");
            return;
        }
        manager.sendWorktreeExit(mode);
    }

    private Shell activeShell() {
        Display display = Display.getDefault();
        return display != null ? display.getActiveShell() : null;
    }

    private void uiAsync(Runnable r) {
        Display display = Display.getDefault();
        if (display == null) {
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
        WorktreeStatusBroker.getInstance().removeListener(this);
        WorktreeStatusBroker.getInstance().removeExitResultListener(this);
        super.dispose();
        logger.debug("StatusLine Worktree contribution disposed");
    }

    public boolean isDisposed() {
        return disposed;
    }
}
