package com.skax.davis.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.runtime.SharedRuntimeStopPolicy.ExitAction;

/**
 * 함께 쓰는 Runtime 의 종료·명시적 정지 판정 (ADR-063).
 */
class SharedRuntimeStopPolicyTest {

    private static RuntimeLoad load(int connections, int turns, int jobs) {
        return new RuntimeLoad(connections, turns, jobs);
    }

    /** 차례로 값을 돌려주고, 다 쓰면 마지막 값을 계속 돌려주는 가짜 /health 조회. 호출 수를 센다. */
    private static final class FakeProbe implements Supplier<RuntimeLoad> {
        private final Deque<RuntimeLoad> answers;
        private RuntimeLoad last;
        int calls;

        FakeProbe(RuntimeLoad... answers) {
            this.answers = new ArrayDeque<>();
            for (RuntimeLoad a : answers) {
                // ArrayDeque 는 null 을 못 담으므로 표식으로 바꾼다
                this.answers.add(a == null ? NULL : a);
            }
        }

        private static final RuntimeLoad NULL = new RuntimeLoad(-1, -1, -1);

        @Override
        public RuntimeLoad get() {
            calls++;
            if (!answers.isEmpty()) {
                last = answers.poll();
            }
            return last == NULL ? null : last;
        }
    }

    // ── 종료 경로 판정: (load | null, 자기 연결 수) → stop | detach ──

    @Test
    @DisplayName("종료 — 다른 연결이 있으면 멈추지 않는다")
    void exitWithOtherConnectionsDetaches() {
        assertEquals(ExitAction.DETACH, SharedRuntimeStopPolicy.onExit(load(1, 0, 0), 0));
    }

    @Test
    @DisplayName("종료 — 연결은 없어도 백그라운드 잡이 있으면 멈추지 않는다")
    void exitWithActiveJobsDetaches() {
        assertEquals(ExitAction.DETACH, SharedRuntimeStopPolicy.onExit(load(0, 0, 1), 0));
    }

    @Test
    @DisplayName("종료 — 연결·잡이 모두 0 이면 종전처럼 멈춘다")
    void exitIdleStops() {
        assertEquals(ExitAction.STOP, SharedRuntimeStopPolicy.onExit(load(0, 0, 0), 0));
    }

    @Test
    @DisplayName("종료 — load 를 모르면(옛 Runtime·무응답) 종전처럼 멈춘다")
    void exitUnknownLoadStops() {
        assertEquals(ExitAction.STOP, SharedRuntimeStopPolicy.onExit(null, 0));
    }

    @Test
    @DisplayName("종료 — 아직 열린 자기 연결은 다른 연결로 세지 않는다 (JVM 종료 훅)")
    void exitOwnOpenConnectionsAreNotOthers() {
        assertEquals(ExitAction.STOP, SharedRuntimeStopPolicy.onExit(load(2, 1, 0), 2));
        assertEquals(ExitAction.DETACH, SharedRuntimeStopPolicy.onExit(load(3, 0, 0), 2));
    }

    // ── 자기 연결이 빠지길 기다리는 짧은 재조회 ──

    @Test
    @DisplayName("재조회 — 자기 연결이 빠져 0 이 되면 거기서 멈추고 그 값으로 판정한다")
    void awaitStopsWhenConnectionsDrop() {
        FakeProbe probe = new FakeProbe(load(1, 0, 0), load(1, 0, 0), load(0, 0, 0), load(5, 0, 0));

        RuntimeLoad settled = SharedRuntimeStopPolicy.awaitOwnDisconnect(probe, 0, 2000, 1);

        assertEquals(0, settled.connections);
        assertEquals(3, probe.calls);
    }

    @Test
    @DisplayName("재조회 — 다른 연결이 계속 있으면 전체 상한 안에서 멈춘다")
    void awaitRespectsBudget() {
        FakeProbe probe = new FakeProbe(load(2, 0, 0));
        long start = System.nanoTime();

        RuntimeLoad settled = SharedRuntimeStopPolicy.awaitOwnDisconnect(probe, 0, 100, 10);

        long elapsedMillis = (System.nanoTime() - start) / 1_000_000;
        assertEquals(2, settled.connections);
        assertTrue(elapsedMillis < 1000, "상한 100ms 인데 " + elapsedMillis + "ms 걸렸다");
        assertTrue(probe.calls >= 2, "상한 안에서 다시 조회해야 한다: " + probe.calls);
    }

    @Test
    @DisplayName("재조회 — 첫 조회가 load 를 모르면 다시 묻지 않고 null")
    void awaitUnknownLoadReturnsNullAtOnce() {
        FakeProbe probe = new FakeProbe((RuntimeLoad) null);

        assertNull(SharedRuntimeStopPolicy.awaitOwnDisconnect(probe, 0, 2000, 1));
        assertEquals(1, probe.calls);
    }

    @Test
    @DisplayName("재조회 — 도중에 응답이 끊기면 마지막으로 읽은 load 로 판정한다")
    void awaitKeepsLastKnownLoad() {
        FakeProbe probe = new FakeProbe(load(1, 0, 0), null);

        RuntimeLoad settled = SharedRuntimeStopPolicy.awaitOwnDisconnect(probe, 0, 2000, 1);

        assertEquals(1, settled.connections);
    }

    // ── 종료 순서: 다른 사용자가 있으면 종료 요청도 프로세스 종료도 하지 않는다 ──

    private final List<String> calls = new ArrayList<>();

    private void runExit(RuntimeLoad... answers) {
        SharedRuntimeStopPolicy.runExit(new FakeProbe(answers), 0, 100, 1,
                () -> calls.add("stop"),
                l -> calls.add("detach:" + l.connections + "/" + l.activeJobs));
    }

    @Test
    @DisplayName("플러그인 정지 — 다른 연결이 있으면 /api/shutdown·destroy 없이 핸들만 놓는다")
    void pluginStopWithOthersDetachesOnly() {
        runExit(load(2, 0, 0));

        assertEquals(Arrays.asList("detach:2/0"), calls);
    }

    @Test
    @DisplayName("플러그인 정지 — 자기 연결이 빠진 뒤 0 이면 종전처럼 멈춘다")
    void pluginStopAfterOwnDisconnectStops() {
        runExit(load(1, 0, 0), load(0, 0, 0));

        assertEquals(Arrays.asList("stop"), calls);
    }

    @Test
    @DisplayName("플러그인 정지 — load 가 없는 옛 Runtime 은 종전처럼 멈춘다")
    void pluginStopOldRuntimeStops() {
        runExit((RuntimeLoad) null);

        assertEquals(Arrays.asList("stop"), calls);
    }

    // ── 명시적 정지·재시작 확인: (load | null, 자기 연결 수) → 확인 문구 | null ──

    @Test
    @DisplayName("명시적 재시작 — 다른 연결과 진행 중인 작업이 있으면 숫자를 보여 주고 묻는다")
    void explicitStopWithOthersAndWorkAsks() {
        assertEquals("다른 연결 2개와 진행 중인 작업 1개가 끊깁니다. 계속할까요?",
                SharedRuntimeStopPolicy.confirmation(load(3, 1, 0), 1));
    }

    @Test
    @DisplayName("명시적 재시작 — 다른 연결만 있으면 연결 수만 보여 준다")
    void explicitStopWithOthersOnlyAsks() {
        assertEquals("다른 연결 1개가 끊깁니다. 계속할까요?",
                SharedRuntimeStopPolicy.confirmation(load(2, 0, 0), 1));
    }

    @Test
    @DisplayName("명시적 재시작 — 자기 연결뿐이어도 진행 중인 턴·잡이 있으면 묻는다")
    void explicitStopWithWorkOnlyAsks() {
        assertEquals("진행 중인 작업 3개가 끊깁니다. 계속할까요?",
                SharedRuntimeStopPolicy.confirmation(load(1, 1, 2), 1));
    }

    @Test
    @DisplayName("명시적 재시작 — 자기 연결뿐이고 작업이 없으면 묻지 않는다")
    void explicitStopIdleDoesNotAsk() {
        assertNull(SharedRuntimeStopPolicy.confirmation(load(2, 0, 0), 2));
    }

    @Test
    @DisplayName("명시적 재시작 — load 가 없으면(옛 Runtime) 종전 절차대로 묻지 않는다")
    void explicitStopUnknownLoadDoesNotAsk() {
        assertNull(SharedRuntimeStopPolicy.confirmation(null, 1));
    }

    // ── 정지 대상: (프로세스 핸들, 이번 세션에 띄움·이어받음, 그 포트에 붙은 자기 연결 수) → 대상 여부 ──

    @Test
    @DisplayName("정지 대상 — 다른 IDE 런타임이 포트를 잡고 있어도 이 Eclipse 가 띄우지도 접속하지도 않았으면 대상이 아니다")
    void foreignRuntimeOnPortIsNotStopTarget() {
        // 관측: Eclipse 런타임 미설치, 8000 은 VS Code 런타임(연결 1). 포트 변경 재시작이 그 /health 만 보고 정지를 물었다
        assertFalse(SharedRuntimeStopPolicy.isStopTarget(false, false, 0));
    }

    @Test
    @DisplayName("정지 대상 — 이 Eclipse 가 띄운 프로세스(핸들)는 대상이다")
    void launchedRuntimeIsStopTarget() {
        assertTrue(SharedRuntimeStopPolicy.isStopTarget(true, true, 0));
        assertTrue(SharedRuntimeStopPolicy.isStopTarget(true, false, 0));
    }

    @Test
    @DisplayName("정지 대상 — 핸들 없이 이번 세션에 이어받은 이 Eclipse 의 런타임은 대상이다")
    void adoptedRuntimeIsStopTarget() {
        assertTrue(SharedRuntimeStopPolicy.isStopTarget(false, true, 0));
    }

    @Test
    @DisplayName("정지 대상 — 이 Eclipse 가 접속한 채택 런타임은 대상이고, 다른 연결이 있으면 묻는다")
    void connectedRuntimeIsStopTargetAndAsksWhenShared() {
        assertTrue(SharedRuntimeStopPolicy.isStopTarget(false, false, 1));
        assertEquals("다른 연결 1개가 끊깁니다. 계속할까요?",
                SharedRuntimeStopPolicy.confirmation(load(2, 0, 0), 1));
    }

    // ── /health load 파싱 ──

    private static Map<String, Object> health(Object load) {
        Map<String, Object> health = new HashMap<>();
        health.put("status", "ok");
        if (load != null) {
            health.put("load", load);
        }
        return health;
    }

    private static Map<String, Object> loadMap(Object connections, Object turns, Object jobs) {
        Map<String, Object> load = new HashMap<>();
        load.put("connections", connections);
        load.put("active_turns", turns);
        load.put("active_jobs", jobs);
        return load;
    }

    @Test
    @DisplayName("load 파싱 — 정수 세 값을 읽는다 (Long 포함)")
    void parsesLoad() {
        RuntimeLoad parsed = RuntimeLoad.fromHealth(health(loadMap(2, 1, 3L)));

        assertEquals(2, parsed.connections);
        assertEquals(1, parsed.activeTurns);
        assertEquals(3, parsed.activeJobs);
    }

    @Test
    @DisplayName("load 파싱 — 키가 없거나 응답이 없으면 모름")
    void missingLoadIsUnknown() {
        assertNull(RuntimeLoad.fromHealth(health(null)));
        assertNull(RuntimeLoad.fromHealth(null));
    }

    @Test
    @DisplayName("load 파싱 — 정수가 아니거나 음수인 값이 하나라도 있으면 모름")
    void nonIntegerLoadIsUnknown() {
        assertNull(RuntimeLoad.fromHealth(health(loadMap(1.5, 0, 0))));
        assertNull(RuntimeLoad.fromHealth(health(loadMap("2", 0, 0))));
        assertNull(RuntimeLoad.fromHealth(health(loadMap(1, -1, 0))));
        assertNull(RuntimeLoad.fromHealth(health(loadMap(1, 0, null))));
        assertNull(RuntimeLoad.fromHealth(health("busy")));
    }
}
