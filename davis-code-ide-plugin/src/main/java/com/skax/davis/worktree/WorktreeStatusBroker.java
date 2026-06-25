package com.skax.davis.worktree;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * IDE 전역 worktree 상태 broker (DC-777).
 *
 * <p>Runtime이 enter/exit 시 push하는 {@code worktree_state}(및 {@code worktree_status} 응답)를
 * {@link com.skax.davis.ui.chat.service.ChatWebSocketManager}가 받아 {@link #update}로 반영하면,
 * 등록된 listener(상태바)에 broadcast한다. RuntimeStatusBroker와 달리 polling이 없는 순수 push
 * 기반이다.</p>
 *
 * <p>worktree는 워크스페이스/세션 단위지만 상태바는 워크벤치 전역이므로, 활성 세션의 상태를
 * 단일 singleton으로 표시한다(VSCode single status bar 패턴과 동등).</p>
 */
public class WorktreeStatusBroker {

    private static final WorktreeStatusBroker INSTANCE = new WorktreeStatusBroker();

    public static WorktreeStatusBroker getInstance() {
        return INSTANCE;
    }

    /** 활성 worktree 요약 (runtime worktree_ops._brief: name/branch/worktreePath/baseProject). */
    public static final class State {
        public final boolean active;
        public final String name;
        public final String branch;
        public final String worktreePath;
        public final String baseProject;

        public State(boolean active, String name, String branch, String worktreePath, String baseProject) {
            this.active = active;
            this.name = name;
            this.branch = branch;
            this.worktreePath = worktreePath;
            this.baseProject = baseProject;
        }

        public static State inactive() {
            return new State(false, null, null, null, null);
        }
    }

    public interface Listener {
        void onWorktreeChanged(State state);
    }

    /** worktree_exit 응답(병합/폐기 결과) 알림 — 성공/충돌 메시지 표시용. */
    public interface ExitResultListener {
        void onExitResult(boolean ok, String message);
    }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<ExitResultListener> exitResultListeners = new CopyOnWriteArrayList<>();
    private volatile State current = State.inactive();

    private WorktreeStatusBroker() {
        // Singleton
    }

    public void addListener(Listener listener) {
        if (listener == null) {
            return;
        }
        listeners.add(listener);
        // 즉시 현재 상태 전달 (지연 없이 UI 동기화)
        try {
            listener.onWorktreeChanged(current);
        } catch (Exception e) {
            // listener(UI 갱신) 실패는 비치명적 — 방어적으로 무시
        }
    }

    public void removeListener(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public void addExitResultListener(ExitResultListener listener) {
        if (listener != null) {
            exitResultListeners.add(listener);
        }
    }

    public void removeExitResultListener(ExitResultListener listener) {
        if (listener != null) {
            exitResultListeners.remove(listener);
        }
    }

    /** worktree_exit 응답을 listener에 broadcast. ChatWebSocketManager가 호출. */
    public void notifyExitResult(boolean ok, String message) {
        for (ExitResultListener listener : exitResultListeners) {
            try {
                listener.onExitResult(ok, message);
            } catch (Exception e) {
                // listener(UI 알림) 실패는 비치명적 — 방어적으로 무시
            }
        }
    }

    public State getCurrent() {
        return current;
    }

    /** worktree 상태 갱신 + 모든 listener에 broadcast. ChatWebSocketManager가 호출. */
    public void update(State state) {
        current = (state != null) ? state : State.inactive();
        for (Listener listener : listeners) {
            try {
                listener.onWorktreeChanged(current);
            } catch (Exception e) {
                // listener(UI 갱신) 실패는 비치명적 — 방어적으로 무시
            }
        }
    }
}
