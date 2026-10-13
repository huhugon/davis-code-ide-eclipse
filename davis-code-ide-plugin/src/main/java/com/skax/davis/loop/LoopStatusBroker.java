package com.skax.davis.loop;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * workbench 전역 세션 루프 상태 broker (ADR-039).
 *
 * <p>Runtime의 kind=loop 응답(loop_list/loop_status/loop_cancel + 반복 경계의
 * loop_status unsolicited push)을 {@code ChatWebSocketManager}가 받아 {@link #replaceAll}/
 * {@link #upsert}로 반영하면, 등록된 listener(채팅 뷰)에 목록 전체를 broadcast한다.
 * 루프 종료 알림(kind=notification, source='loop')을 감지한 쪽이 loop_list 재조회를
 * 트리거해 endReason 확정치를 반영한다 — 토스트 표시는 NotificationCenter 몫이고
 * 여기서는 상태 동기화만 담당한다.</p>
 *
 * <p>루프 요약은 wire 형태 그대로의 {@code Map}으로 보유한다 — 소비자(SWT Browser
 * 웹뷰)가 JSON 직렬화로 즉시 넘겨받으므로 별도 POJO 변환이 불필요하다. Runtime 계약:
 * {@code app/websocket/domains/loop.py} (LoopInfo).</p>
 *
 * <p>listener 콜백은 WebSocket 수신 스레드에서 호출된다 — UI 갱신은 listener 쪽에서
 * {@code Display.asyncExec}로 marshal할 것 (WorktreeStatusBroker와 동일). Eclipse
 * Platform을 의존하지 않아(plain) 단위 테스트가 IDE 런타임 없이 가능하다.</p>
 */
public final class LoopStatusBroker {

    private static final LoopStatusBroker INSTANCE = new LoopStatusBroker();

    public static LoopStatusBroker getInstance() {
        return INSTANCE;
    }

    /** 종료 상태 집합 — state 기반 활성 판정용 (runtime LoopInfo.state 계약). */
    public static final Set<String> ENDED_STATES = Set.of("completed", "cancelled", "stopped");

    /** 루프 요약(wire Map)의 활성 여부 — 패널 표시/카운트 공통 판정. */
    public static boolean isActive(Map<String, Object> loop) {
        if (loop == null) {
            return false;
        }
        Object state = loop.get("state");
        return state != null && !ENDED_STATES.contains(state.toString());
    }

    public interface Listener {
        void onLoopsChanged(List<Map<String, Object>> loops);
    }

    /** kind=loop 거부 응답(ok=false — 미존재·상한 초과 등) 알림 — warning 토스트 표시용. */
    public interface RejectionListener {
        void onLoopRejected(String message);
    }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<RejectionListener> rejectionListeners = new CopyOnWriteArrayList<>();
    private final List<Map<String, Object>> loops = new ArrayList<>();
    private final Object lock = new Object();

    private LoopStatusBroker() {
        // Singleton
    }

    public void addListener(Listener listener) {
        if (listener == null) {
            return;
        }
        listeners.add(listener);
        try {
            listener.onLoopsChanged(getLoops()); // 즉시 현재 상태 전달
        } catch (Exception ignored) {
            // listener(UI 갱신) 실패는 비치명적
        }
    }

    public void removeListener(Listener listener) {
        if (listener != null) {
            listeners.remove(listener);
        }
    }

    public void addRejectionListener(RejectionListener listener) {
        if (listener != null) {
            rejectionListeners.add(listener);
        }
    }

    public void removeRejectionListener(RejectionListener listener) {
        if (listener != null) {
            rejectionListeners.remove(listener);
        }
    }

    /** 현재 루프 목록 스냅샷 (불변 사본). */
    public List<Map<String, Object>> getLoops() {
        synchronized (lock) {
            return Collections.unmodifiableList(new ArrayList<>(loops));
        }
    }

    /** loop_list 응답 반영 — 목록 전체 교체 + broadcast. ChatWebSocketManager가 호출. */
    public void replaceAll(List<Map<String, Object>> newLoops) {
        synchronized (lock) {
            loops.clear();
            if (newLoops != null) {
                for (Map<String, Object> loop : newLoops) {
                    if (loop != null && loop.get("loopId") != null) {
                        loops.add(loop);
                    }
                }
            }
        }
        broadcast();
    }

    /** loop_status/loop_cancel 단건 응답·push 반영 — loopId 기준 upsert + broadcast. */
    public void upsert(Map<String, Object> loop) {
        if (loop == null || loop.get("loopId") == null) {
            return;
        }
        Object loopId = loop.get("loopId");
        synchronized (lock) {
            boolean replaced = false;
            for (int i = 0; i < loops.size(); i++) {
                if (loopId.equals(loops.get(i).get("loopId"))) {
                    loops.set(i, loop);
                    replaced = true;
                    break;
                }
            }
            if (!replaced) {
                loops.add(loop);
            }
        }
        broadcast();
    }

    /** 거부 응답(ok=false)을 listener에 broadcast. ChatWebSocketManager가 호출. */
    public void notifyRejected(String message) {
        for (RejectionListener listener : rejectionListeners) {
            try {
                listener.onLoopRejected(message);
            } catch (Exception ignored) {
                // 비치명적
            }
        }
    }

    private void broadcast() {
        List<Map<String, Object>> snapshot = getLoops();
        for (Listener listener : listeners) {
            try {
                listener.onLoopsChanged(snapshot);
            } catch (Exception ignored) {
                // 비치명적
            }
        }
    }
}
