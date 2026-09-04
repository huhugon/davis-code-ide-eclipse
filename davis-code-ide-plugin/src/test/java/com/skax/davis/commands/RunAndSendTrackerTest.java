package com.skax.davis.commands;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.jupiter.api.Test;

/**
 * {@code tool_invoke} 수명 관리 — 30초를 기다리지 않고 수동 발화기로 검증한다.
 *
 * <p>고정하는 불변식은 하나다 — <b>어떤 경로로 끝나든 중복 억제 키가 풀린다.</b>
 * 안 풀리면 그 명령은 세션 내내 재실행이 막힌다.
 */
class RunAndSendTrackerTest {

    /** 수동 발화 스케줄러 — 예약을 모아 두고 테스트가 원할 때 터뜨린다. */
    private static final class ManualScheduler implements RunAndSendTracker.Scheduler {
        private final List<Runnable> tasks = new ArrayList<>();
        private final List<Long> delays = new ArrayList<>();
        private final AtomicInteger cancelled = new AtomicInteger();

        @Override
        public RunAndSendTracker.Cancellable schedule(Runnable task, long delayMs) {
            int index = tasks.size();
            tasks.add(task);
            delays.add(delayMs);
            return () -> {
                if (tasks.get(index) != null) {
                    tasks.set(index, null);
                    cancelled.incrementAndGet();
                }
            };
        }

        void fireAll() {
            for (int i = 0; i < tasks.size(); i++) {
                Runnable task = tasks.get(i);
                if (task != null) {
                    tasks.set(i, null);
                    task.run();
                }
            }
        }

        int scheduledCount() {
            return tasks.size();
        }

        int cancelledCount() {
            return cancelled.get();
        }
    }

    private static final class RecordingListener implements RunAndSendTracker.TimeoutListener {
        private final List<String> reqIds = new ArrayList<>();
        private final List<String> commands = new ArrayList<>();

        @Override
        public void onTimeout(String reqId, RunAndSendTracker.Completion completion) {
            reqIds.add(reqId);
            commands.add(completion != null ? completion.getCommand() : null);
        }
    }

    private final ManualScheduler scheduler = new ManualScheduler();
    private final RecordingListener listener = new RecordingListener();
    private final RunAndSendTracker tracker = new RunAndSendTracker(scheduler, listener);

    private static final String KEY = "my-project:npm test";

    @Test
    void duplicateBeginIsRejectedUntilCompleted() {
        assertTrue(tracker.tryBegin(KEY));
        assertFalse(tracker.tryBegin(KEY), "응답 전 같은 명령 재클릭은 막혀야 한다");

        tracker.bind("req-1", KEY, "turn-9");
        assertNotNull(tracker.complete("req-1"));

        assertTrue(tracker.tryBegin(KEY), "완료 후에는 다시 실행할 수 있어야 한다");
    }

    @Test
    void completeReturnsKeyAndContext() {
        tracker.tryBegin(KEY);
        tracker.bind("req-1", KEY, "turn-9");

        RunAndSendTracker.Completion done = tracker.complete("req-1");

        assertNotNull(done);
        assertEquals(KEY, done.getKey());
        assertEquals("turn-9", done.getContext());
        assertEquals("npm test", done.getCommand());
        assertEquals(0, tracker.pendingCount());
    }

    @Test
    void completeCancelsTheTimeoutSoListenerNeverFires() {
        tracker.tryBegin(KEY);
        tracker.bind("req-1", KEY, "turn-9");
        tracker.complete("req-1");

        scheduler.fireAll();

        assertTrue(listener.reqIds.isEmpty(), "완료된 요청에 타임아웃이 발화하면 안 된다");
        assertEquals(1, scheduler.cancelledCount());
    }

    @Test
    void unknownReqIdIsNotTreatedAsRunAndSend() {
        tracker.tryBegin(KEY);
        tracker.bind("req-1", KEY, "turn-9");

        // 일반 채팅 턴의 에러가 남의 추적을 건드리면 안 된다
        assertNull(tracker.complete("some-other-req"));
        assertNull(tracker.complete(null));
        assertNull(tracker.complete("   "));
        assertEquals(1, tracker.pendingCount());
    }

    @Test
    void timeoutReleasesKeyAndNotifiesOnce() {
        tracker.tryBegin(KEY);
        tracker.bind("req-1", KEY, "turn-9");

        scheduler.fireAll();

        assertEquals(1, listener.reqIds.size());
        assertEquals("req-1", listener.reqIds.get(0));
        assertEquals("npm test", listener.commands.get(0));
        assertEquals(0, tracker.pendingCount());
        assertTrue(tracker.tryBegin(KEY), "타임아웃 뒤에도 재실행이 가능해야 한다");
    }

    @Test
    void lateResultAfterTimeoutIsIgnored() {
        tracker.tryBegin(KEY);
        tracker.bind("req-1", KEY, "turn-9");
        scheduler.fireAll();

        // 30초 넘게 돌던 명령의 결과가 뒤늦게 와도 두 번 처리되면 안 된다
        assertNull(tracker.complete("req-1"));
        assertEquals(1, listener.reqIds.size());
    }

    @Test
    void bindRefusesWhenClearHappenedBetweenBeginAndBind() {
        tracker.tryBegin(KEY);
        tracker.clear();   // 채팅 전환 / 연결 끊김이 전송 도중에 끼어든 상황

        assertFalse(tracker.bind("req-1", KEY, "turn-9"),
            "폐기된 요청에 타이머를 걸면 30초 뒤 엉뚱한 알림이 뜬다");
        assertEquals(0, scheduler.scheduledCount());
        assertEquals(0, tracker.pendingCount());
    }

    @Test
    void clearCancelsPendingTimeoutsWithoutNotifying() {
        tracker.tryBegin(KEY);
        tracker.bind("req-1", KEY, "turn-9");

        tracker.clear();
        scheduler.fireAll();

        assertTrue(listener.reqIds.isEmpty(), "사용자가 버린 요청에 실패 알림이 뜨면 안 된다");
        assertEquals(0, tracker.pendingCount());
        assertTrue(tracker.tryBegin(KEY));
    }

    @Test
    void abandonReleasesKeyWhenSendNeverHappened() {
        tracker.tryBegin(KEY);

        tracker.abandon(KEY);

        assertTrue(tracker.tryBegin(KEY), "전송이 성립하지 않았으면 키가 즉시 풀려야 한다");
        assertEquals(0, scheduler.scheduledCount());
    }

    @Test
    void bindRejectsBlankReqIdSoNoOrphanTimerIsLeft() {
        tracker.tryBegin(KEY);

        assertFalse(tracker.bind(null, KEY, "turn-9"));
        assertFalse(tracker.bind("   ", KEY, "turn-9"));
        assertEquals(0, scheduler.scheduledCount());
    }

    @Test
    void commandExtractionHandlesProjectlessAndColonBearingCommands() {
        tracker.tryBegin("proj:git log --format=%H:%s");
        tracker.bind("req-1", "proj:git log --format=%H:%s", "");

        // 키의 첫 ':' 만 프로젝트 구분자다 — 명령에 ':' 가 있어도 잘리면 안 된다
        assertEquals("git log --format=%H:%s", tracker.complete("req-1").getCommand());
    }

    @Test
    void defaultTimeoutMatchesVsCodeReference() {
        assertEquals(30_000L, RunAndSendTracker.DEFAULT_TIMEOUT_MS);
    }

    // ── 채팅 전환 판정 ────────────────────────────────────────────
    // 결과 버블은 도착 시점에 부모 턴 밑으로 소급 생성되므로, 다른 채팅으로 넘어가면
    // 붙일 자리가 없다. 호출부(SWT 뷰)는 테스트 대상이 아니라 규칙만 여기서 고정한다.

    @Test
    void switchToAnotherChatDiscardsPendingRequests() {
        assertTrue(RunAndSendTracker.isDiscardingSwitch("chat-1", "chat-2"));
    }

    /** 새 채팅·라이센스 변경은 빈 값으로 떨어진다 — 이것도 떠나는 것이라 버려야 한다. */
    @Test
    void switchToEmptyChatIdDiscardsPendingRequests() {
        assertTrue(RunAndSendTracker.isDiscardingSwitch("chat-1", ""));
        assertTrue(RunAndSendTracker.isDiscardingSwitch("chat-1", null));
    }

    /**
     * 세션을 처음 발급받는 흐름은 전환이 아니다. 여기서 버리면 새 채팅을 여는 정상 경로가
     * 매번 폐기 알림을 띄운다 — 그때는 애초에 진행 중인 경로 B 요청이 있을 수 없다.
     */
    @Test
    void firstAssignmentIsNotASwitch() {
        assertFalse(RunAndSendTracker.isDiscardingSwitch("", "chat-1"));
        assertFalse(RunAndSendTracker.isDiscardingSwitch(null, "chat-1"));
    }

    /** 같은 id 재대입(chatId 회수 경로)은 전환이 아니다 — 진행 중 요청을 건드리면 안 된다. */
    @Test
    void reassigningSameChatIdIsNotASwitch() {
        assertFalse(RunAndSendTracker.isDiscardingSwitch("chat-1", "chat-1"));
    }

    /** 전환 시 clear() 는 bind 전(tryBegin 만 한) 요청의 중복 억제 키도 풀어야 한다. */
    @Test
    void clearReleasesKeysReservedBeforeBind() {
        tracker.tryBegin(KEY);

        tracker.clear();

        assertFalse(tracker.bind("req-1", KEY, "turn-1"), "폐기된 요청은 추적을 시작하지 않는다");
        assertTrue(tracker.tryBegin(KEY), "전환 후에는 같은 명령을 다시 실행할 수 있어야 한다");
    }
}
