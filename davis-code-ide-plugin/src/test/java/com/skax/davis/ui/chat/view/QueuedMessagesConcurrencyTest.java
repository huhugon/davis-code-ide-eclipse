package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * DC-2376 — {@code ChatContentView} 의 {@code queuedMessages} 를 WebSocket 리더 스레드(ack·injected
 * 처리)와 렌더링 코드가 동시에 건드리면 나던 {@code IndexOutOfBoundsException} 재현·회귀 테스트.
 *
 * <p>{@code ChatContentView} 자체는 SWT {@code Composite}·{@code ChatView} 를 요구해 이 레포의
 * plain JVM(OSGi 밖) 유닛 테스트 환경에서 인스턴스화할 수 없다({@code QueuedChatMessageTest} 처럼
 * 순수 로직만 분리해 검증하는 것과 같은 이유). 그래서 실제 필드와 같은 타입(plain
 * {@code ArrayList<QueuedChatMessage>})에, 두 메서드가 쓰는 것과 똑같은 락 규율을 그대로
 * 재현한다 — 클래스 이름이 아니라 락 규율 자체가 검증 대상이다.</p>
 *
 * <p>{@link #unsynchronizedIteration_throwsWhenListShrinksMidIteration()} 은 순회 도중 항목이
 * 사라지는 그 순간을 {@link CountDownLatch} 로 정확히 맞춰 예외를 결정적으로(운에 안 맡기고) 낸다 —
 * 큰 리스트로 수천 번 반복하는 순수 부하 테스트로는 몇 나노초짜리 레이스 창을 우연히 맞히기가
 * 너무 어려워서(실제로 4000회×3000개 규모로 시도했지만 재현 안 됨) 핸드셰이크로 그 순간을 직접
 * 만든다. {@link #synchronizedIteration_survivesConcurrentMutation()} 은 반대로, 고친 뒤(현재
 * {@code renderQueuedChipsInBrowser}·{@code restoreQueuedMessagesToInput} 이 쓰는) 락 규율이
 * 실제 부하 아래서도 안전한 것을 확인한다 — 같은 락을 쓰는 한 상호배제가 항상 보장되므로 부하
 * 테스트로 충분하다.</p>
 */
class QueuedMessagesConcurrencyTest {

	private static QueuedChatMessage item(int id) {
		return new QueuedChatMessage(id, "m" + id, Collections.emptyList());
	}

	/**
	 * ✕ 클릭(즉시 제거)이나 ack·injected 처리처럼, WebSocket 리더 스레드가
	 * {@code synchronized(queue)} 로 마지막 항목들을 지운다.
	 */
	private static void shrinkUnderLock(List<QueuedChatMessage> queue, int removeCount) {
		synchronized (queue) {
			for (int i = 0; i < removeCount; i++) {
				queue.remove(queue.size() - 1);
			}
		}
	}

	/**
	 * DC-2376 재현 — {@code renderQueuedChipsInBrowser} 수정 전 그대로: 락 없이 {@code size()} 를
	 * 한 번 잡고 그 상한까지 인덱스로 순회한다. 마지막 인덱스를 읽기 바로 전에, 다른 스레드가 리스트를
	 * 줄이는 순간을 {@code midpoint}/{@code shrunk} 로 정확히 맞춘다 — 사용자가 대기열 칩 ✕를
	 * 누르는 순간과 렌더링이 겹치는 것과 같은 타이밍.
	 */
	private static void renderLikeIterationUnlocked(
			List<QueuedChatMessage> queue, CountDownLatch atLastIndex, CountDownLatch shrunk) throws InterruptedException {
		int size = queue.size();
		for (int i = 0; i < size; i++) {
			if (i == size - 1) {
				atLastIndex.countDown();
				if (!shrunk.await(5, TimeUnit.SECONDS)) {
					fail("writer 가 시간 안에 리스트를 줄이지 못했다");
				}
			}
			queue.get(i); // i == size-1 시점엔 리스트가 이미 줄어든 뒤라 여기서 IndexOutOfBoundsException
		}
	}

	@Test
	@Timeout(10)
	@DisplayName("DC-2376 재현: render가 락 없이 순회 중일 때 리더 스레드가 리스트를 줄이면 IndexOutOfBoundsException")
	void unsynchronizedIteration_throwsWhenListShrinksMidIteration() throws Exception {
		List<QueuedChatMessage> queue = new ArrayList<>();
		for (int i = 0; i < 5; i++) {
			queue.add(item(i));
		}
		CountDownLatch readerAtLastIndex = new CountDownLatch(1);
		CountDownLatch writerShrunk = new CountDownLatch(1);

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Future<?> readerDone = pool.submit((Callable<Void>) () -> {
				renderLikeIterationUnlocked(queue, readerAtLastIndex, writerShrunk);
				return null;
			});
			Future<?> writerDone = pool.submit((Callable<Void>) () -> {
				if (!readerAtLastIndex.await(5, TimeUnit.SECONDS)) {
					fail("reader 가 시간 안에 마지막 인덱스에 도달하지 못했다");
				}
				// 사용자가 대기열 칩 ✕ 두 개를 눌러 리스트가 5개 → 3개로 줄어든다.
				shrinkUnderLock(queue, 2);
				writerShrunk.countDown();
				return null;
			});

			writerDone.get(5, TimeUnit.SECONDS);
			ExecutionException ex = assertThrows(ExecutionException.class,
					() -> readerDone.get(5, TimeUnit.SECONDS));
			assertInstanceOf(IndexOutOfBoundsException.class, ex.getCause());
		} finally {
			pool.shutdownNow();
		}
	}

	/**
	 * 변경 스레드 반복 횟수. {@code ArrayList.remove(0)} 은 나머지 전체를 시프트하는 O(n) 연산이라,
	 * 리스트를 {@link #QUEUE_SIZE} 만큼 크게 유지해 그 시프트가 눈에 보이는 시간을 차지하게 만든다.
	 */
	private static final int MUTATIONS = 4_000;
	private static final int QUEUE_SIZE = 3_000;
	/** 순회 스레드가 리스트 전체를 훑는 횟수 — 매 스캔이 O(QUEUE_SIZE) 라 MUTATIONS 보다 훨씬 작게 둔다. */
	private static final int READER_SCANS = 300;

	private static List<QueuedChatMessage> filledQueue() {
		List<QueuedChatMessage> queue = new ArrayList<>();
		for (int i = 0; i < QUEUE_SIZE; i++) {
			queue.add(item(i));
		}
		return queue;
	}

	/**
	 * WebSocket 리더 스레드가 하는 일 — {@code handleMidTurnQueueAck}·{@code handleUserMessageInjected}
	 * 처럼 {@code synchronized(queue)} 로 항목을 추가·제거한다. add·remove 를 각각 별도 락 구간으로
	 * 나눈다 — 한 락 안에서 같이 하면 사이즈가 항상 원상복구돼 순회 스레드가 "줄어든 순간"을 볼 창이
	 * 없어진다.
	 */
	private static void mutateUnderLock(List<QueuedChatMessage> queue, AtomicInteger nextId) {
		for (int i = 0; i < MUTATIONS; i++) {
			synchronized (queue) {
				if (!queue.isEmpty()) {
					queue.remove(0);
				}
			}
			synchronized (queue) {
				queue.add(item(nextId.getAndIncrement()));
			}
		}
	}

	/** {@code renderQueuedChipsInBrowser} 의 인덱스 순회 그대로 (수정 후: 락 안에서). */
	private static void renderLikeIterationLocked(List<QueuedChatMessage> queue) {
		synchronized (queue) {
			for (int i = 0; i < queue.size(); i++) {
				String ignored = queue.get(i).wire;
			}
		}
	}

	/** {@code restoreQueuedMessagesToInput} 의 for-each 그대로 (수정 후: 락 안에서). */
	private static void restoreLikeIterationLocked(List<QueuedChatMessage> queue) {
		synchronized (queue) {
			for (QueuedChatMessage q : queue) {
				String ignored = q.wire;
			}
		}
	}

	@Test
	@Timeout(30)
	@DisplayName("DC-2376 회귀: render/restore 가 synchronized(queue) 로 순회하면 동시 변경 부하에도 예외가 안 난다")
	void synchronizedIteration_survivesConcurrentMutation() throws InterruptedException {
		List<QueuedChatMessage> queue = filledQueue();
		AtomicReference<Throwable> failure = new AtomicReference<>();
		AtomicInteger nextId = new AtomicInteger(QUEUE_SIZE);

		ExecutorService pool = Executors.newFixedThreadPool(3);
		CountDownLatch done = new CountDownLatch(3);
		try {
			pool.submit(() -> {
				try {
					mutateUnderLock(queue, nextId);
				} catch (Throwable t) {
					failure.compareAndSet(null, t);
				} finally {
					done.countDown();
				}
			});
			for (int reader = 0; reader < 2; reader++) {
				pool.submit(() -> {
					try {
						for (int i = 0; i < READER_SCANS; i++) {
							renderLikeIterationLocked(queue);
							restoreLikeIterationLocked(queue);
						}
					} catch (Throwable t) {
						failure.compareAndSet(null, t);
					} finally {
						done.countDown();
					}
				});
			}
			boolean finished = done.await(25, TimeUnit.SECONDS);
			if (!finished) {
				fail("동시성 테스트가 시간 안에 끝나지 않았다 — 데드락 의심");
			}
		} finally {
			pool.shutdownNow();
		}

		assertNull(failure.get(), () -> "락을 잡고 순회했는데도 예외가 났다: " + failure.get());
	}
}
