package com.skax.davis.commands;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * 경로 B(`✨ Run &amp; Send to AI`)로 보낸 {@code tool_invoke} 요청의 수명을 관리한다 — ADR-012 §결정 3.
 *
 * <p>추적하는 상태는 셋이다.
 * <ul>
 *   <li><b>중복 억제 키</b> — {@code project:command}. 같은 명령을 응답 전에 다시 클릭하면 막는다.</li>
 *   <li><b>reqId → 키</b> — Runtime 의 {@code tool_result}/{@code error} 는 {@code replyTo=reqId} 로 온다.</li>
 *   <li><b>reqId → context</b> — 결과 버블을 붙일 부모 턴 id. Eclipse 는 시작 시점에 버블을 만들지 않고
 *       완료 시점에 소급 생성하므로, 그때 필요한 값을 여기 함께 묶어 둔다.</li>
 * </ul>
 *
 * <p><b>타임아웃이 이 클래스의 존재 이유다.</b> {@code tool_invoke} 는 fire-and-forget 이라 Runtime 이
 * 결과도 에러도 보내지 않으면(그래프 밖 실행 중 예외, 승인 대기 중 세션 증발 등) 중복 억제 키가 풀리지
 * 않아 <b>같은 명령을 세션 내내 다시 실행할 수 없게 된다</b>. VSCode {@code AiWebsocket} 의
 * {@code TOOL_INVOKE_TIMEOUT_MS}(30초)와 같은 상한을 둔다.
 *
 * <p>SWT/Platform 의존이 없도록 스케줄러를 인터페이스로 받아 단위 테스트에서 수동 발화기로 검증한다.
 * 모든 메서드는 스레드 안전하다 — 발신은 검증 스레드, 수신은 WebSocket 스레드에서 온다.
 */
public final class RunAndSendTracker {
    /** VSCode {@code TOOL_INVOKE_TIMEOUT_MS} 와 동일. */
    public static final long DEFAULT_TIMEOUT_MS = 30_000L;

    /** 예약 취소 핸들. 이미 발화했거나 취소된 뒤의 재호출도 안전해야 한다. */
    @FunctionalInterface
    public interface Cancellable {
        void cancel();
    }

    /** 지연 실행 예약기. 프로덕션은 {@link #daemonScheduler}, 테스트는 수동 발화기를 넣는다. */
    @FunctionalInterface
    public interface Scheduler {
        Cancellable schedule(Runnable task, long delayMs);
    }

    /** 상한을 넘긴 요청 1건당 정확히 한 번 호출된다. 스케줄러 스레드에서 호출된다. */
    @FunctionalInterface
    public interface TimeoutListener {
        void onTimeout(String reqId, Completion completion);
    }

    /** 추적이 끝난 요청의 부속 정보 — 중복 억제 키와 호출자가 맡겨 둔 context. */
    public static final class Completion {
        private final String key;
        private final String context;

        Completion(String key, String context) {
            this.key = key;
            this.context = context;
        }

        /** {@code project:command} 형태의 중복 억제 키. */
        public String getKey() {
            return key;
        }

        /** {@link RunAndSendTracker#bind} 에 넘긴 값(부모 턴 reqId). null 가능. */
        public String getContext() {
            return context;
        }

        /** 키에서 명령 부분만 — 키 형식은 {@code project:command} 이고 project 에는 ':' 가 없다. */
        public String getCommand() {
            if (key == null) {
                return "";
            }
            int idx = key.indexOf(':');
            return idx >= 0 ? key.substring(idx + 1) : key;
        }
    }

    private static final class Pending {
        private final String key;
        private final String context;
        private final Cancellable timeout;

        Pending(String key, String context, Cancellable timeout) {
            this.key = key;
            this.context = context;
            this.timeout = timeout;
        }
    }

    private final Scheduler scheduler;
    private final TimeoutListener timeoutListener;
    private final long timeoutMs;

    private final Map<String, Pending> pendingByReqId = new ConcurrentHashMap<>();
    private final Set<String> inFlightKeys = ConcurrentHashMap.newKeySet();
    /** {@link #bind} 와 {@link #clear()} 의 상호 배제 전용 — 안에서 콜백을 부르지 않아 데드락이 없다. */
    private final Object lifecycleLock = new Object();

    public RunAndSendTracker(Scheduler scheduler, TimeoutListener timeoutListener) {
        this(scheduler, timeoutListener, DEFAULT_TIMEOUT_MS);
    }

    public RunAndSendTracker(Scheduler scheduler, TimeoutListener timeoutListener, long timeoutMs) {
        this.scheduler = scheduler;
        this.timeoutListener = timeoutListener;
        this.timeoutMs = timeoutMs;
    }

    /**
     * 중복 억제 키를 선점한다. 전송 전에 호출한다.
     *
     * @return 이미 실행 중인 명령이면 false — 호출자는 경고만 띄우고 아무것도 보내지 않는다.
     */
    public boolean tryBegin(String key) {
        return key != null && inFlightKeys.add(key);
    }

    /**
     * {@code tool_invoke} 전송 성공 직후 reqId 를 키에 묶고 타임아웃을 건다.
     *
     * <p>{@link #tryBegin} 이 true 를 돌려준 뒤에만 호출한다.
     *
     * <p><b>{@code tryBegin} 과 이 호출 사이에 {@link #clear()} 가 끼면 false 를 돌려준다.</b>
     * 전송 중에 채팅이 전환되거나 연결이 끊긴 경우다. 그대로 타이머를 걸면 {@code clear()} 가 이미
     * 지나가 아무도 취소하지 않는 예약이 남아, 30초 뒤 사용자가 버린 명령에 엉뚱한 실패 알림이 뜬다.
     *
     * @return 추적을 시작했으면 true. false 면 이 요청은 이미 폐기된 것이니 UI 도 만들지 않는다.
     */
    public boolean bind(String reqId, String key, String context) {
        if (reqId == null || reqId.trim().isEmpty() || key == null) {
            return false;
        }
        synchronized (lifecycleLock) {
            if (!inFlightKeys.contains(key)) {
                return false;
            }
            Cancellable handle = scheduler.schedule(() -> fireTimeout(reqId), timeoutMs);
            Pending previous = pendingByReqId.put(reqId, new Pending(key, context, handle));
            if (previous != null) {
                // reqId 는 유일하므로 정상 흐름에선 도달하지 않는다. 도달했다면 옛 예약을 남기지 않는다.
                previous.timeout.cancel();
            }
            return true;
        }
    }

    /** 전송이 성립하지 않았을 때({@code reqId} 미발급, 예외) 키만 되돌린다. */
    public void abandon(String key) {
        if (key != null) {
            inFlightKeys.remove(key);
        }
    }

    /**
     * {@code tool_result} / {@code error} 수신 — 타임아웃을 끄고 키를 해제한다.
     *
     * @return 이 tracker 가 추적하던 요청이면 부속 정보, 아니면 {@code null}. 무관한 replyTo 는
     *     null 이라 호출자가 "경로 B 응답인지" 판별하는 데 그대로 쓸 수 있다.
     */
    public Completion complete(String reqId) {
        if (reqId == null || reqId.trim().isEmpty()) {
            return null;
        }
        Pending pending = pendingByReqId.remove(reqId);
        if (pending == null) {
            return null;
        }
        inFlightKeys.remove(pending.key);
        pending.timeout.cancel();
        return new Completion(pending.key, pending.context);
    }

    /** 채팅 전환·연결 끊김 — 예약을 전부 취소하고 비운다(타임아웃 리스너는 호출되지 않는다). */
    public void clear() {
        synchronized (lifecycleLock) {
            for (String reqId : new HashSet<>(pendingByReqId.keySet())) {
                Pending pending = pendingByReqId.remove(reqId);
                if (pending != null) {
                    pending.timeout.cancel();
                }
            }
            inFlightKeys.clear();
        }
    }

    /**
     * 채팅 세션 id 변경이 <b>추적을 버려야 하는 전환</b>인지 판정한다.
     *
     * <p>경로 B 의 결과 버블은 도착 시점에 부모 턴 밑으로 소급 생성되므로, 다른 채팅으로
     * 넘어가면 붙일 자리가 사라진다. 반대로 <b>빈 값에서 처음 발급받는 경우는 전환이 아니다</b> —
     * 세션이 없던 동안에는 경로 B 요청도 있을 수 없고, 여기서 버리면 새 채팅을 여는 정상 흐름이
     * 매번 폐기 알림을 띄운다.
     *
     * <p>규칙 자체는 순수 함수라 여기 두고 단위 테스트로 고정한다 — 호출부인 SWT 뷰는
     * {@code Browser} 수명에 묶여 자동화 테스트 대상이 아니다.
     *
     * <p>VSCode {@code AiWebsocket.setChatSessionId} 의
     * {@code if (this.chatSessionId && this.chatSessionId !== sessionId)} 와 같은 기준이다.
     */
    public static boolean isDiscardingSwitch(String previousChatId, String nextChatId) {
        if (previousChatId == null || previousChatId.isEmpty()) {
            return false;
        }
        String next = nextChatId != null ? nextChatId : "";
        return !previousChatId.equals(next);
    }

    /** 테스트·진단용 — 현재 응답 대기 중인 요청 수. */
    public int pendingCount() {
        return pendingByReqId.size();
    }

    private void fireTimeout(String reqId) {
        Pending pending = pendingByReqId.remove(reqId);
        if (pending == null) {
            // 취소와 발화가 경합해도 여기서 걸러진다 — 리스너는 요청당 최대 1회.
            return;
        }
        inFlightKeys.remove(pending.key);
        timeoutListener.onTimeout(reqId, new Completion(pending.key, pending.context));
    }

    /**
     * 데몬 스레드 1개짜리 프로덕션 스케줄러를 만든다.
     *
     * <p>호출자가 {@link ScheduledExecutorService#shutdownNow()} 로 정리할 수 있도록 executor 를
     * 인자로 받는다 — 뷰 dispose 시 스레드 누수를 막는 책임은 호출자에게 있다.
     */
    public static Scheduler daemonScheduler(ScheduledExecutorService executor) {
        return (task, delayMs) -> {
            ScheduledFuture<?> future = executor.schedule(task, delayMs, TimeUnit.MILLISECONDS);
            return () -> future.cancel(false);
        };
    }

    /** {@link #daemonScheduler(ScheduledExecutorService)} 에 넣을 데몬 executor. */
    public static ScheduledExecutorService newDaemonExecutor(String threadName) {
        return Executors.newSingleThreadScheduledExecutor(runnable -> {
            Thread thread = new Thread(runnable, threadName);
            thread.setDaemon(true);
            return thread;
        });
    }
}
