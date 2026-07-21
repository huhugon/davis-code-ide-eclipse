package com.skax.davis.worktree;

import java.util.concurrent.CopyOnWriteArrayList;

/**
 * IDE 전역 현재 작업 경로 상태 broker (ADR-036).
 *
 * <p>Runtime이 {@code set_working_directory} 전환/복귀 시 push하는
 * {@code working_dir_state}를 {@link com.skax.davis.ui.chat.service.ChatWebSocketManager}가 받아
 * {@link #update}로 반영하면, 등록된 listener(상태바)에 broadcast한다. {@link WorktreeStatusBroker}와
 * 동일한 순수 push 기반 singleton 패턴이며, worktree 상태는 별도 broker가 담당한다.</p>
 *
 * <p>작업 경로는 세션 단위지만 상태바는 워크벤치 전역이므로, 활성 세션의 상태를 단일
 * singleton으로 표시한다(VSCode single status bar 패턴과 동등).</p>
 */
public class WorkingDirStatusBroker {

    private static final WorkingDirStatusBroker INSTANCE = new WorkingDirStatusBroker();

    public static WorkingDirStatusBroker getInstance() {
        return INSTANCE;
    }

    /** 현재 작업 경로 상태 (runtime WorkingDirStateMessage). */
    public static final class State {
        public final boolean active;
        /** "directory" | "external" (active일 때). */
        public final String kind;
        public final String path;
        public final String projectName;

        public State(boolean active, String kind, String path, String projectName) {
            this.active = active;
            this.kind = kind;
            this.path = path;
            this.projectName = projectName;
        }

        public static State inactive() {
            return new State(false, null, null, null);
        }
    }

    public interface Listener {
        void onWorkingDirChanged(State state);
    }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private volatile State current = State.inactive();

    private WorkingDirStatusBroker() {
        // Singleton
    }

    public void addListener(Listener listener) {
        if (listener == null) {
            return;
        }
        listeners.add(listener);
        // 즉시 현재 상태 전달 (지연 없이 UI 동기화)
        try {
            listener.onWorkingDirChanged(current);
        } catch (Exception e) {
            // listener(UI 갱신) 실패는 비치명적 — 방어적으로 무시
        }
    }

    public void removeListener(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public State getCurrent() {
        return current;
    }

    /** 상태 갱신 + 모든 listener에 broadcast. ChatWebSocketManager가 호출. */
    public void update(State state) {
        current = (state != null) ? state : State.inactive();
        for (Listener listener : listeners) {
            try {
                listener.onWorkingDirChanged(current);
            } catch (Exception e) {
                // listener(UI 갱신) 실패는 비치명적 — 방어적으로 무시
            }
        }
    }
}
