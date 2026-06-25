package com.skax.davis.worktree;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * DC-777: WorktreeStatusBroker push/notify 동작 검증.
 */
class WorktreeStatusBrokerTest {

    private WorktreeStatusBroker broker;

    @BeforeEach
    void setUp() {
        broker = WorktreeStatusBroker.getInstance();
        broker.update(WorktreeStatusBroker.State.inactive()); // 싱글톤 상태 초기화
    }

    @AfterEach
    void tearDown() {
        broker.update(WorktreeStatusBroker.State.inactive());
    }

    @Test
    @DisplayName("update(active) → listener에 active 상태 broadcast + getCurrent 반영")
    void updateActiveNotifiesListener() {
        AtomicReference<WorktreeStatusBroker.State> received = new AtomicReference<>();
        WorktreeStatusBroker.Listener l = received::set;
        broker.addListener(l);
        try {
            broker.update(new WorktreeStatusBroker.State(true, "refactor-main",
                "davis/wt/refactor-main", "/repo/.davis-worktrees/refactor-main", "proj"));

            WorktreeStatusBroker.State s = received.get();
            assertTrue(s.active);
            assertEquals("refactor-main", s.name);
            assertEquals("davis/wt/refactor-main", s.branch);
            assertTrue(broker.getCurrent().active);
        } finally {
            broker.removeListener(l);
        }
    }

    @Test
    @DisplayName("addListener → 등록 즉시 현재 상태 전달(동기화)")
    void addListenerImmediatelyNotifiesCurrent() {
        broker.update(new WorktreeStatusBroker.State(true, "exp", "davis/wt/exp", "/p", "proj"));
        AtomicReference<WorktreeStatusBroker.State> received = new AtomicReference<>();
        WorktreeStatusBroker.Listener l = received::set;
        broker.addListener(l);
        try {
            assertTrue(received.get().active);
            assertEquals("exp", received.get().name);
        } finally {
            broker.removeListener(l);
        }
    }

    @Test
    @DisplayName("update(inactive) → active=false, name=null")
    void updateInactive() {
        AtomicReference<WorktreeStatusBroker.State> received = new AtomicReference<>();
        WorktreeStatusBroker.Listener l = received::set;
        broker.addListener(l);
        try {
            broker.update(WorktreeStatusBroker.State.inactive());
            assertFalse(received.get().active);
            assertNull(received.get().name);
        } finally {
            broker.removeListener(l);
        }
    }

    @Test
    @DisplayName("removeListener 후에는 broadcast 안 됨")
    void removeListenerStopsNotify() {
        AtomicReference<WorktreeStatusBroker.State> received = new AtomicReference<>();
        WorktreeStatusBroker.Listener l = received::set;
        broker.addListener(l);
        broker.removeListener(l);
        received.set(null);
        broker.update(new WorktreeStatusBroker.State(true, "x", "davis/wt/x", "/p", "proj"));
        assertNull(received.get());
    }

    @Test
    @DisplayName("notifyExitResult → exit-result listener에 ok/message 전달")
    void notifyExitResult() {
        AtomicReference<String> msg = new AtomicReference<>();
        AtomicReference<Boolean> ok = new AtomicReference<>();
        WorktreeStatusBroker.ExitResultListener l = (o, m) -> { ok.set(o); msg.set(m); };
        broker.addExitResultListener(l);
        try {
            broker.notifyExitResult(true, "Merged into master");
            assertTrue(ok.get());
            assertEquals("Merged into master", msg.get());
        } finally {
            broker.removeExitResultListener(l);
        }
    }
}
