package com.skax.davis.runtime.status;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import com.skax.davis.commands.RunAndSendTracker;

/**
 * 런타임이 관리 서버에 닿지 못해 auth_request 를 invalid + AUTH_SERVER_UNAVAILABLE 로 답하면(일시 장애),
 * 연결을 유지한 채 5·10·20·30초(이후 30초 간격) 뒤 auth_request 를 다시 보낸다. 응답을 받은 뒤에만
 * 예약하므로 요청이 겹치지 않는다. 인증 성공·연결 끊김·뷰 dispose 때 예약을 취소한다.
 */
@DisplayName("관리 서버 연결 실패 뒤 인증 재요청")
class AuthServerRetryTest {

    /** 예약만 기록하고, 시험이 원할 때 발화한다. */
    private static final class ManualScheduler implements RunAndSendTracker.Scheduler {
        final List<Long> delays = new ArrayList<>();
        final List<Runnable> tasks = new ArrayList<>();
        final List<boolean[]> cancelled = new ArrayList<>();

        @Override
        public RunAndSendTracker.Cancellable schedule(Runnable task, long delayMs) {
            boolean[] flag = {false};
            delays.add(delayMs);
            tasks.add(task);
            cancelled.add(flag);
            return () -> flag[0] = true;
        }

        void fireLast() {
            int i = tasks.size() - 1;
            if (!cancelled.get(i)[0]) {
                tasks.get(i).run();
            }
        }
    }

    private final ManualScheduler scheduler = new ManualScheduler();
    private int authRequests = 0;
    private final AuthServerRetry retry = new AuthServerRetry(scheduler, () -> authRequests++);

    @Test
    @DisplayName("실패할 때마다 5·10·20·30·30초 뒤로 auth_request 를 예약하고, 때가 되면 보낸다")
    void schedulesWithBackoffAndSends() {
        for (int i = 0; i < 5; i++) {
            retry.onServerUnavailable();
            assertTrue(retry.isWaiting());
            assertEquals(i, authRequests, "응답 대기 중에는 바로 다시 보내지 않는다");
            scheduler.fireLast();
            assertEquals(i + 1, authRequests);
        }
        assertEquals(List.of(5_000L, 10_000L, 20_000L, 30_000L, 30_000L), scheduler.delays);
    }

    @Test
    @DisplayName("한 번 보낸 뒤 응답이 없으면 더 보내지 않는다")
    void noOverlapWhileAwaitingResponse() {
        retry.onServerUnavailable();
        scheduler.fireLast();
        scheduler.fireLast();
        assertEquals(1, authRequests);
        assertEquals(1, scheduler.tasks.size());
    }

    @Test
    @DisplayName("인증에 성공하면(clear) 예약을 취소하고 대기 표시를 끝낸다")
    void clearCancelsAndEndsWaiting() {
        retry.onServerUnavailable();

        assertTrue(retry.clear(), "대기 중이었으면 true — 호출자가 표시를 다시 그린다");

        assertFalse(retry.isWaiting());
        assertTrue(scheduler.cancelled.get(0)[0], "예약한 재요청을 취소해야 한다");
        scheduler.fireLast();
        assertEquals(0, authRequests);
    }

    @Test
    @DisplayName("성공·끊김 뒤 다시 실패하면 간격을 5초부터 다시 센다")
    void backoffRestartsAfterClear() {
        retry.onServerUnavailable();
        retry.onServerUnavailable();
        retry.clear();
        retry.onServerUnavailable();
        assertEquals(5_000L, scheduler.delays.get(2));
    }

    @Test
    @DisplayName("대기 중이 아니면 clear 는 아무것도 하지 않는다")
    void clearWhenIdle() {
        assertFalse(retry.clear());
        assertFalse(retry.isWaiting());
    }

    @Test
    @DisplayName("대기 중 인증 반려(AUTH_REQUIRED 등)에는 바로 재인증하지 않는다 — 예약한 재요청이 맡고 시도 횟수에도 넣지 않는다")
    void rejectionWhileWaiting_doesNotReauthenticate() {
        assertTrue(retry.shouldReauthenticateOnRejection(), "대기 중이 아니면 지금처럼 바로 재인증한다");

        retry.onServerUnavailable();
        assertFalse(retry.shouldReauthenticateOnRejection());

        retry.clear();
        assertTrue(retry.shouldReauthenticateOnRejection());
    }

    @Test
    @DisplayName("대기 중에는 auth 외 요청(채팅·도구 실행·승인 응답)을 막고 auth_request 는 보낸다")
    void blocksNonAuthOutboundWhileWaiting() {
        String chat = "{\"kind\":\"chat\",\"action\":\"chat_request\",\"reqId\":\"r1\",\"data\":{}}";
        String approval = "{\"kind\":\"chat\",\"action\":\"tool_approval_response\",\"reqId\":\"r2\",\"data\":{}}";
        String toolInvoke = "{\"kind\":\"tool\",\"action\":\"tool_invoke\",\"reqId\":\"r3\",\"data\":{}}";
        String auth = "{\"kind\":\"auth\",\"action\":\"auth_request\",\"reqId\":\"r4\",\"data\":{}}";

        assertTrue(AuthServerRetry.blocksOutbound(true, chat));
        assertTrue(AuthServerRetry.blocksOutbound(true, approval));
        assertTrue(AuthServerRetry.blocksOutbound(true, toolInvoke));
        assertFalse(AuthServerRetry.blocksOutbound(true, auth));
        assertFalse(AuthServerRetry.blocksOutbound(false, chat), "대기 중이 아니면 막지 않는다");
    }
}
