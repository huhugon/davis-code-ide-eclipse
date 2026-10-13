package com.skax.davis.job;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * JobEventBroker envelope 전달·거부 broadcast 단위 테스트 (ADR-051 결정 7).
 *
 * <p>broker 는 workbench 전역 singleton 이며 상태를 보유하지 않는다. 리스너는 테스트 종료 시
 * 반드시 해제한다 (테스트 간 오염 방지).</p>
 */
@DisplayName("JobEventBroker")
class JobEventBrokerTest {

    private static Map<String, Object> envelope(String action, Map<String, Object> data) {
        Map<String, Object> m = new HashMap<>();
        m.put("kind", "job");
        m.put("action", action);
        m.put("replyTo", null);
        m.put("data", data);
        return m;
    }

    @Test
    @DisplayName("publish — envelope 원문을 listener 에 같은 참조로 전달한다")
    void testPublishForwardsEnvelope() {
        JobEventBroker broker = JobEventBroker.getInstance();
        List<Map<String, Object>> received = new ArrayList<>();
        JobEventBroker.Listener listener = received::add;
        broker.addListener(listener);
        try {
            Map<String, Object> env = envelope("job_status", new HashMap<>());
            broker.publish(env);
            assertEquals(1, received.size());
            assertSame(env, received.get(0));
        } finally {
            broker.removeListener(listener);
        }
    }

    @Test
    @DisplayName("publish — kind/action 없는 값은 버린다")
    void testPublishDropsMalformed() {
        JobEventBroker broker = JobEventBroker.getInstance();
        List<Map<String, Object>> received = new ArrayList<>();
        JobEventBroker.Listener listener = received::add;
        broker.addListener(listener);
        try {
            broker.publish(null);
            broker.publish(new HashMap<>());
            Map<String, Object> noAction = new HashMap<>();
            noAction.put("kind", "job");
            broker.publish(noAction);
            assertTrue(received.isEmpty());
        } finally {
            broker.removeListener(listener);
        }
    }

    @Test
    @DisplayName("notifyRejected — 거부 메시지를 rejection listener 에 broadcast, 일반 listener 는 무관")
    void testNotifyRejected() {
        JobEventBroker broker = JobEventBroker.getInstance();
        List<String> rejected = new ArrayList<>();
        List<Map<String, Object>> received = new ArrayList<>();
        JobEventBroker.RejectionListener rejectionListener = rejected::add;
        JobEventBroker.Listener listener = received::add;
        broker.addRejectionListener(rejectionListener);
        broker.addListener(listener);
        try {
            broker.notifyRejected("잡을 찾을 수 없습니다: job-x");
            assertEquals(List.of("잡을 찾을 수 없습니다: job-x"), rejected);
            assertTrue(received.isEmpty());
        } finally {
            broker.removeRejectionListener(rejectionListener);
            broker.removeListener(listener);
        }
    }

    @Test
    @DisplayName("removeListener 후에는 전달되지 않는다; listener 예외는 다른 listener 를 막지 않는다")
    void testRemoveAndIsolation() {
        JobEventBroker broker = JobEventBroker.getInstance();
        List<Map<String, Object>> received = new ArrayList<>();
        JobEventBroker.Listener throwing = env -> { throw new IllegalStateException("boom"); };
        JobEventBroker.Listener listener = received::add;
        broker.addListener(throwing);
        broker.addListener(listener);
        try {
            broker.publish(envelope("job_list", new HashMap<>()));
            assertEquals(1, received.size());

            broker.removeListener(listener);
            broker.publish(envelope("job_list", new HashMap<>()));
            assertEquals(1, received.size());
        } finally {
            broker.removeListener(throwing);
            broker.removeListener(listener);
        }
    }
}
