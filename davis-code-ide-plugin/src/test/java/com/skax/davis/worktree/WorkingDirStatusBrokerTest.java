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
 * ADR-036: WorkingDirStatusBroker push/notify 동작 검증.
 */
class WorkingDirStatusBrokerTest {

    private WorkingDirStatusBroker broker;

    @BeforeEach
    void setUp() {
        broker = WorkingDirStatusBroker.getInstance();
        broker.update(WorkingDirStatusBroker.State.inactive());
    }

    @AfterEach
    void tearDown() {
        broker.update(WorkingDirStatusBroker.State.inactive());
    }

    @Test
    @DisplayName("update(directory) → listener에 directory 상태 broadcast + getCurrent 반영")
    void updateDirectoryNotifiesListener() {
        AtomicReference<WorkingDirStatusBroker.State> received = new AtomicReference<>();
        WorkingDirStatusBroker.Listener l = received::set;
        broker.addListener(l);
        try {
            broker.update(new WorkingDirStatusBroker.State(true, "directory", "/ws/proj/sub", "proj"));

            WorkingDirStatusBroker.State s = received.get();
            assertTrue(s.active);
            assertEquals("directory", s.kind);
            assertEquals("/ws/proj/sub", s.path);
            assertEquals("proj", s.projectName);
            assertTrue(broker.getCurrent().active);
        } finally {
            broker.removeListener(l);
        }
    }

    @Test
    @DisplayName("update(external) → external kind 상태 전달")
    void updateExternal() {
        AtomicReference<WorkingDirStatusBroker.State> received = new AtomicReference<>();
        WorkingDirStatusBroker.Listener l = received::set;
        broker.addListener(l);
        try {
            broker.update(new WorkingDirStatusBroker.State(true, "external", "/outside/docs", "external:docs"));
            assertEquals("external", received.get().kind);
            assertEquals("/outside/docs", received.get().path);
        } finally {
            broker.removeListener(l);
        }
    }

    @Test
    @DisplayName("addListener → 등록 즉시 현재 상태 전달(동기화)")
    void addListenerImmediatelyNotifiesCurrent() {
        broker.update(new WorkingDirStatusBroker.State(true, "directory", "/p/sub", "p"));
        AtomicReference<WorkingDirStatusBroker.State> received = new AtomicReference<>();
        WorkingDirStatusBroker.Listener l = received::set;
        broker.addListener(l);
        try {
            assertTrue(received.get().active);
            assertEquals("/p/sub", received.get().path);
        } finally {
            broker.removeListener(l);
        }
    }

    @Test
    @DisplayName("update(inactive) → active=false, path=null")
    void updateInactive() {
        AtomicReference<WorkingDirStatusBroker.State> received = new AtomicReference<>();
        WorkingDirStatusBroker.Listener l = received::set;
        broker.addListener(l);
        try {
            broker.update(WorkingDirStatusBroker.State.inactive());
            assertFalse(received.get().active);
            assertNull(received.get().path);
        } finally {
            broker.removeListener(l);
        }
    }

    @Test
    @DisplayName("removeListener 후에는 broadcast 안 됨")
    void removeListenerStopsNotify() {
        AtomicReference<WorkingDirStatusBroker.State> received = new AtomicReference<>();
        WorkingDirStatusBroker.Listener l = received::set;
        broker.addListener(l);
        broker.removeListener(l);
        received.set(null);
        broker.update(new WorkingDirStatusBroker.State(true, "directory", "/p", "p"));
        assertNull(received.get());
    }
}
