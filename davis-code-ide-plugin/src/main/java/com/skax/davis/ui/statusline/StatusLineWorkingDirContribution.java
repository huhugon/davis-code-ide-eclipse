package com.skax.davis.ui.statusline;

import org.eclipse.jface.action.ContributionItem;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;

import com.skax.davis.ui.logger.Logger;
import com.skax.davis.ui.logger.LoggerFactory;
import com.skax.davis.worktree.WorkingDirStatusBroker;

/**
 * Status Line contribution that shows the current session working directory (ADR-036).
 *
 * <p>{@code set_working_directory} 전환 시 현재 작업 경로가 워크스페이스 기본과 다름을
 * 표시한다. {@link StatusLineWorktreeContribution}을 템플릿으로 하되, 클릭 액션은 없다
 * (worktree와 달리 표시 전용). push 기반 {@link WorkingDirStatusBroker}를 구독하며, 콜백은
 * WebSocket 스레드에서 오므로 {@link Display#asyncExec}로 UI를 갱신한다.</p>
 */
public class StatusLineWorkingDirContribution extends ContributionItem
        implements WorkingDirStatusBroker.Listener {

    private static final Logger logger = LoggerFactory.getLogger(StatusLineWorkingDirContribution.class);
    private static final String ID = "davis.workingdir.statusline";

    private Composite container;
    private Label label;
    private volatile boolean disposed = false;
    private volatile WorkingDirStatusBroker.State current = WorkingDirStatusBroker.State.inactive();

    public StatusLineWorkingDirContribution() {
        super(ID);
        // 리스너는 인스턴스당 1회만 등록(생성자), 해제는 dispose(). fill()에서 등록하면
        // status line 재호출로 listener가 누적된다(StatusLineWorktreeContribution 선례).
        WorkingDirStatusBroker.getInstance().addListener(this);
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

        render();
        logger.debug("StatusLine WorkingDir contribution filled");
    }

    @Override
    public void onWorkingDirChanged(WorkingDirStatusBroker.State state) {
        current = (state != null) ? state : WorkingDirStatusBroker.State.inactive();
        uiAsync(this::render);
    }

    private void render() {
        if (disposed || label == null || label.isDisposed()) {
            return;
        }
        WorkingDirStatusBroker.State s = current;
        if (s.active && s.path != null) {
            boolean external = "external".equals(s.kind);
            String prefix = external ? "ext: " : "dir: ";
            label.setText(prefix + basename(s.path) + "    ");
            StringBuilder tip = new StringBuilder("현재 작업 경로: ").append(s.path);
            if (s.projectName != null) {
                tip.append("\n프로젝트: ").append(s.projectName);
            }
            tip.append(external
                ? "\n워크스페이스 밖 경로 (이 세션에서만 읽기·실행 허용)"
                : "\n워크스페이스 내부 하위 경로");
            label.setToolTipText(tip.toString());
        } else {
            label.setText("");
            label.setToolTipText(null);
        }
        // 텍스트 폭 변경 시 status line trim 폭 재계산 (StatusLineWorktreeContribution 선례).
        if (container != null && !container.isDisposed()) {
            container.layout(true);
            Composite parent = container.getParent();
            if (parent != null && !parent.isDisposed()) {
                parent.layout(true, true);
            }
        }
    }

    private String basename(String p) {
        if (p == null) {
            return "";
        }
        String norm = p;
        while (norm.endsWith("/") || norm.endsWith("\\")) {
            norm = norm.substring(0, norm.length() - 1);
        }
        int idx = Math.max(norm.lastIndexOf('/'), norm.lastIndexOf('\\'));
        return idx >= 0 ? norm.substring(idx + 1) : norm;
    }

    @Override
    public boolean isDynamic() {
        return true;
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
        WorkingDirStatusBroker.getInstance().removeListener(this);
        super.dispose();
        logger.debug("StatusLine WorkingDir contribution disposed");
    }

    public boolean isDisposed() {
        return disposed;
    }
}
