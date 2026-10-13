package com.skax.davis.job;

import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * workbench 전역 백그라운드 잡 이벤트 broker (ADR-051 결정 7).
 *
 * <p>Runtime의 kind=job 메시지(job_list/job_status/job_cancel 응답 + job_status 상태 push +
 * 재접속 catch-up job_list push)를 {@code ChatWebSocketManager}가 받아 {@link #publish}로
 * 넘기면, 등록된 listener(채팅 뷰)에 envelope 를 그대로 broadcast 한다.</p>
 *
 * <p>{@code LoopStatusBroker} 와 달리 <b>목록을 보유하지 않는다.</b> 잡 목록 계산(스냅샷
 * upsert·종결 sticky·job_list 통째 교체)은 webview 가 공통 모듈 axgentic-jobs(IIFE, 전역
 * {@code AxgenticJobs})의 리듀서로 한다 — 같은 규칙을 Java 에 다시 두지 않기 위해서다.
 * 뷰 재오픈 복원은 인증 완료·연결 경로의 job_list 재조회가 담당한다.</p>
 *
 * <p>envelope 는 wire 형태 그대로의 {@code Map}(kind·action·replyTo·data)이다 — 소비자(SWT
 * Browser)가 JSON 직렬화로 즉시 넘겨받는다. Runtime 계약: {@code app/websocket/domains/job.py}.</p>
 *
 * <p>플러그인 Logger를 의존하지 않아(plain) 단위 테스트가 워크벤치 없이 가능하다.</p>
 */
public final class JobEventBroker {

    private static final JobEventBroker INSTANCE = new JobEventBroker();

    public static JobEventBroker getInstance() {
        return INSTANCE;
    }

    public interface Listener {
        void onJobEnvelope(Map<String, Object> envelope);
    }

    /** kind=job 거부 응답(ok=false — 미존재·스코프 밖·kill 실패) 알림 — warning 토스트 표시용. */
    public interface RejectionListener {
        void onJobRejected(String message);
    }

    private final CopyOnWriteArrayList<Listener> listeners = new CopyOnWriteArrayList<>();
    private final CopyOnWriteArrayList<RejectionListener> rejectionListeners = new CopyOnWriteArrayList<>();

    private JobEventBroker() {
        // Singleton
    }

    public void addListener(Listener listener) {
        if (listener != null) {
            listeners.add(listener);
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

    /** kind=job envelope 를 listener 에 broadcast. ChatWebSocketManager가 호출. kind/action 없는 값은 버린다. */
    public void publish(Map<String, Object> envelope) {
        if (envelope == null || envelope.get("kind") == null || envelope.get("action") == null) {
            return;
        }
        for (Listener listener : listeners) {
            try {
                listener.onJobEnvelope(envelope);
            } catch (Exception ignored) {
                // listener(UI 갱신) 실패는 비치명적
            }
        }
    }

    /** 거부 응답(ok=false)을 listener에 broadcast. ChatWebSocketManager가 호출. */
    public void notifyRejected(String message) {
        for (RejectionListener listener : rejectionListeners) {
            try {
                listener.onJobRejected(message);
            } catch (Exception ignored) {
                // 비치명적
            }
        }
    }
}
