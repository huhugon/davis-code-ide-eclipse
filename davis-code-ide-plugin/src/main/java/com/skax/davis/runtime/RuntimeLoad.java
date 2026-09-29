package com.skax.davis.runtime;

import java.util.Map;

/**
 * Runtime {@code /health} 의 {@code load} — 붙어 있는 WebSocket 연결 수와 진행 중인 작업 수 (ADR-063).
 *
 * <p>옛 Runtime 은 이 키를 보내지 않는다. 키가 없거나 값 하나라도 0 이상의 정수가 아니면 "모름"(null)이다.
 *
 * <p>Platform 의존(static 로거 등)을 두지 않는다 — 순수 단위 테스트 대상이다.
 */
final class RuntimeLoad {

    /** 붙어 있는 WebSocket 연결 수 (이 클라이언트의 연결 포함). */
    final int connections;
    /** 열린 채팅 턴 수 (승인·질문 대기 포함). */
    final int activeTurns;
    /** 활성·승인 대기 백그라운드 잡 수. */
    final int activeJobs;

    RuntimeLoad(int connections, int activeTurns, int activeJobs) {
        this.connections = connections;
        this.activeTurns = activeTurns;
        this.activeJobs = activeJobs;
    }

    /** {@code /health} 응답 본문에서 load 를 읽는다. 응답이 없거나 load 를 모르면 null. */
    static RuntimeLoad fromHealth(Map<String, Object> health) {
        Object load = health == null ? null : health.get("load");
        if (!(load instanceof Map)) {
            return null;
        }
        Map<?, ?> values = (Map<?, ?>) load;
        int connections = count(values.get("connections"));
        int activeTurns = count(values.get("active_turns"));
        int activeJobs = count(values.get("active_jobs"));
        if (connections < 0 || activeTurns < 0 || activeJobs < 0) {
            return null;
        }
        return new RuntimeLoad(connections, activeTurns, activeJobs);
    }

    /** 0 이상의 정수면 그 값, 아니면(실수·문자열·불린·음수·없음) -1. Jackson 은 JSON 정수를 Integer/Long 으로 준다. */
    private static int count(Object value) {
        if (!(value instanceof Integer) && !(value instanceof Long)) {
            return -1;
        }
        long n = ((Number) value).longValue();
        return n >= 0 && n <= Integer.MAX_VALUE ? (int) n : -1;
    }

    @Override
    public String toString() {
        return "connections=" + connections + ", active_turns=" + activeTurns + ", active_jobs=" + activeJobs;
    }
}
