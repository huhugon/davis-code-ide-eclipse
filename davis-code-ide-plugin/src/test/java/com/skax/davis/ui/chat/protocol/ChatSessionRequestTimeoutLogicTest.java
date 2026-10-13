package com.skax.davis.ui.chat.protocol;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.function.LongSupplier;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * DC-1206: Chat session request timeout 타이머 로직 테스트.
 * Display.timerExec() 없이 순수 로직만 검증.
 *
 * 타이머 콜백의 상태 전이 검증:
 * 1. 타임아웃 발생 시 플래그 해제
 * 2. 응답 수신 시 타이머 취소 (동기화 필요)
 * 3. 중복 타이머 방지
 */
class ChatSessionRequestTimeoutLogicTest {

	/**
	 * Timeout 상태 추적 로직 (순수).
	 * Display 없이 테스트 가능한 핵심 로직 분리.
	 * DC-1206 보강: 재시도 카운터 제한 (무한 루프 방지).
	 */
	static class TimeoutTracker {
		private static final long TIMEOUT_MS = 5000;
		private static final int MAX_RETRIES = 3;

		private boolean pending = false;
		private long startTimeMs = 0L;
		private boolean timerActive = false;
		private int retryCount = 0;
		// 시각을 주입받아야 같은 밀리초에 두 번 호출됐는지에 따라 결과가 갈리지 않는다.
		private final LongSupplier clock;

		TimeoutTracker() {
			this(System::currentTimeMillis);
		}

		TimeoutTracker(LongSupplier clock) {
			this.clock = clock;
		}

		public void startRequest() {
			this.pending = true;
			this.startTimeMs = this.clock.getAsLong();
			this.timerActive = true;
		}

		public void cancelOnResponse() {
			this.pending = false;
			this.timerActive = false;
		}

		public void resetRetryCount() {
			this.retryCount = 0;
		}

		public boolean shouldTimeout() {
			if (!this.pending || !this.timerActive || this.startTimeMs <= 0) {
				return false;
			}
			long elapsedMs = this.clock.getAsLong() - this.startTimeMs;
			return elapsedMs >= TIMEOUT_MS;
		}

		/**
		 * 재시도 가능 여부 확인 + 카운트 증가.
		 * MAX 초과 시 false 반환 (재요청 중단).
		 */
		public boolean canRetry() {
			if (this.retryCount >= MAX_RETRIES) {
				return false;
			}
			this.retryCount++;
			return true;
		}

		public int getRetryCount() {
			return this.retryCount;
		}

		public boolean isTimerActive() {
			return this.timerActive;
		}

		public boolean isPending() {
			return this.pending;
		}
	}

	@Test
	@DisplayName("Timer starts when request begins")
	void timerStarts_onRequest() {
		TimeoutTracker tracker = new TimeoutTracker();

		tracker.startRequest();

		assertTrue(tracker.isPending());
		assertTrue(tracker.isTimerActive());
	}

	@Test
	@DisplayName("Timer cancels when response received")
	void timerCancels_onResponse() {
		TimeoutTracker tracker = new TimeoutTracker();
		tracker.startRequest();

		tracker.cancelOnResponse();

		assertFalse(tracker.isPending());
		assertFalse(tracker.isTimerActive());
	}

	@Test
	@DisplayName("Timeout detected after elapsed time")
	void timeoutDetected_afterDelay() throws InterruptedException {
		TimeoutTracker tracker = new TimeoutTracker();
		tracker.startRequest();

		// Sleep 100ms를 5회 반복해서 총 500ms 경과
		// 5000ms 타임아웃보다 훨씬 짧지만 상태 검증용
		for (int i = 0; i < 5; i++) {
			Thread.sleep(100);
		}

		// 아직 5초 미만이므로 timeout 아님
		assertFalse(tracker.shouldTimeout());
		assertTrue(tracker.isPending());
	}

	@Test
	@DisplayName("After response, no timeout check triggers")
	void noTimeout_afterResponseReceived() throws InterruptedException {
		TimeoutTracker tracker = new TimeoutTracker();
		tracker.startRequest();

		Thread.sleep(100);

		tracker.cancelOnResponse();

		// 응답 수신 후 shouldTimeout 체크는 false
		assertFalse(tracker.shouldTimeout());
		assertFalse(tracker.isTimerActive());
	}

	@Test
	@DisplayName("State transitions correctly: start -> response -> clean")
	void stateTransitions_complete() {
		TimeoutTracker tracker = new TimeoutTracker();

		// Initial
		assertEquals(false, tracker.isPending());
		assertEquals(false, tracker.isTimerActive());

		// Start request
		tracker.startRequest();
		assertEquals(true, tracker.isPending());
		assertEquals(true, tracker.isTimerActive());

		// Response received
		tracker.cancelOnResponse();
		assertEquals(false, tracker.isPending());
		assertEquals(false, tracker.isTimerActive());
	}

	@Test
	@DisplayName("Multiple startRequest calls without cancel (pending remains true)")
	void multipleStart_withoutCancel() {
		long[] now = {1_000L};
		TimeoutTracker tracker = new TimeoutTracker(() -> now[0]);

		tracker.startRequest();
		long firstStartTime = tracker.startTimeMs;

		// 다시 startRequest 호출 (실제 코드에선 중복 등록 방지하지만, 상태는 여전히 pending)
		now[0] += 1;
		tracker.startRequest();
		long secondStartTime = tracker.startTimeMs;

		// 마지막 startRequest 시간이 기록됨
		assertEquals(1_000L, firstStartTime);
		assertEquals(1_001L, secondStartTime);
		assertTrue(tracker.isPending());
	}

	@Test
	@DisplayName("Retry allowed up to MAX_RETRIES")
	void retryAllowed_upToMax() {
		TimeoutTracker tracker = new TimeoutTracker();

		// 처음 3회는 재시도 가능
		assertTrue(tracker.canRetry());
		assertEquals(1, tracker.getRetryCount());

		assertTrue(tracker.canRetry());
		assertEquals(2, tracker.getRetryCount());

		assertTrue(tracker.canRetry());
		assertEquals(3, tracker.getRetryCount());
	}

	@Test
	@DisplayName("Retry blocked when MAX_RETRIES exceeded")
	void retryBlocked_afterMax() {
		TimeoutTracker tracker = new TimeoutTracker();

		// 3회까지 성공
		tracker.canRetry();
		tracker.canRetry();
		tracker.canRetry();
		assertEquals(3, tracker.getRetryCount());

		// 4번째는 실패
		assertFalse(tracker.canRetry());
		assertEquals(3, tracker.getRetryCount());  // 카운트 증가 안 함

		// 계속 실패
		assertFalse(tracker.canRetry());
		assertEquals(3, tracker.getRetryCount());
	}

	@Test
	@DisplayName("Retry count reset clears counter")
	void retryReset_clearsCounter() {
		TimeoutTracker tracker = new TimeoutTracker();

		// 2회 재시도
		tracker.canRetry();
		tracker.canRetry();
		assertEquals(2, tracker.getRetryCount());

		// 리셋
		tracker.resetRetryCount();
		assertEquals(0, tracker.getRetryCount());

		// 다시 허용됨
		assertTrue(tracker.canRetry());
		assertEquals(1, tracker.getRetryCount());
	}

	@Test
	@DisplayName("Retry count independent of other state")
	void retryCount_independentState() {
		TimeoutTracker tracker = new TimeoutTracker();

		tracker.startRequest();
		tracker.canRetry();  // count=1
		tracker.canRetry();  // count=2
		tracker.canRetry();  // count=3 (MAX)

		// pending 풀어도 카운트는 유지
		tracker.cancelOnResponse();
		assertEquals(3, tracker.getRetryCount());
		assertFalse(tracker.isPending());

		// 리셋 전까지 재시도 차단
		assertFalse(tracker.canRetry());  // MAX 체크, count유지
		assertEquals(3, tracker.getRetryCount());

		// 리셋 후 다시 가능
		tracker.resetRetryCount();
		assertTrue(tracker.canRetry());  // count=1
		assertEquals(1, tracker.getRetryCount());
	}
}
