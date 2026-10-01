package com.skax.davis.ui.chat.view;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.fail;

import java.util.Collections;
import java.util.ConcurrentModificationException;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/**
 * DC-2486 — {@code ChatContentView} 의 {@code subTaskTextBuffers} 를 WebSocket 리더 스레드(서브태스크
 * chunk 처리, {@code handleSubTaskChatMessage} 의 {@code computeIfAbsent} 호출)와 Display 스레드
 * ({@code clearChatKeepSession} → {@code setHistoryLoading} → {@code clearSubTaskStreamState} 의
 * {@code clear()} 호출)가 동시에 건드리면 나는 실패 재현·회귀 테스트.
 *
 * <p>{@code ChatContentView} 자체는 SWT 의존이라 plain JVM 유닛 테스트에서 인스턴스화할 수 없으므로
 * ({@code QueuedMessagesConcurrencyTest} 와 같은 이유), 실제 필드와 같은 타입({@code HashMap}, 수정
 * 후엔 {@code synchronizedMap})에 실제 코드와 같은 호출(computeIfAbsent / clear)을 그대로 재현한다.</p>
 *
 * <p>{@code HashMap} 은 {@code ArrayList} 의 "인덱스 경계"처럼 외부에서 조준하기 쉬운 지점이 없어
 * 처음엔 순수 부하 테스트(2 만회 반복)로 시도했으나, 어떤 실행은 예외가 나고 어떤 실행은 끝까지 안
 * 나는 식으로 들쭉날쭉했다(플레이키 — {@code QueuedMessagesConcurrencyTest} 가 순수 부하로
 * {@code IndexOutOfBoundsException} 을 못 맞혔던 것과 같은 이유). 그래서 대신 {@code computeIfAbsent}
 * 의 매핑 함수 자체를 핸드셰이크 지점으로 쓴다 — 매핑 함수가 실행되는 바로 그 순간(= 리더 스레드가 새
 * taskId 를 등록하는 그 순간) Display 스레드가 {@code clear()} 를 끼워 넣도록 {@link CountDownLatch}
 * 로 정확히 맞춘다. {@code HashMap.computeIfAbsent} 는 매핑 함수 실행 전후의 {@code modCount} 를
 * 비교해 바뀌었으면 {@code ConcurrentModificationException} 을 던지므로, 이 타이밍에서는 100%
 * 결정적으로 재현된다(실제 확인: {@code HashMap.computeIfAbsent(HashMap.java:1229)} 에서 던짐).</p>
 */
class SubTaskBufferConcurrencyTest {

	@Test
	@Timeout(10)
	@DisplayName("DC-2486 재현: computeIfAbsent 매핑 함수 실행 중 다른 스레드가 clear() 하면 ConcurrentModificationException")
	void unsynchronizedMap_throwsWhenClearedDuringComputeIfAbsent() throws Exception {
		Map<String, StringBuilder> buffers = new HashMap<>();
		buffers.put("existing", new StringBuilder("warm up so the map isn't trivially empty"));
		CountDownLatch mappingEntered = new CountDownLatch(1);
		CountDownLatch clearDone = new CountDownLatch(1);

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			// 리더 스레드 — handleSubTaskChatMessage 의 computeIfAbsent(taskId, k -> new
			// StringBuilder()) 그대로. 매핑 함수 안에서만 핸드셰이크를 끼워, Display 스레드의
			// clear() 가 정확히 매핑 함수 실행 중(= computeIfAbsent 가 진행 중)에 끼어들게 한다.
			Future<?> readerDone = pool.submit((Callable<Void>) () -> {
				buffers.computeIfAbsent("task-1", k -> {
					mappingEntered.countDown();
					awaitOrFail(clearDone, "Display 스레드가 시간 안에 clear() 를 끝내지 못했다");
					return new StringBuilder();
				});
				return null;
			});
			// Display 스레드 — clearChatKeepSession → clearSubTaskStreamState 의 clear() 그대로.
			Future<?> displayDone = pool.submit((Callable<Void>) () -> {
				awaitOrFail(mappingEntered, "리더 스레드가 시간 안에 computeIfAbsent 매핑 함수에 들어가지 못했다");
				buffers.clear();
				clearDone.countDown();
				return null;
			});

			displayDone.get(5, TimeUnit.SECONDS);
			ExecutionException ex = getExpectingFailure(readerDone);
			assertInstanceOf(ConcurrentModificationException.class, ex.getCause());
		} finally {
			pool.shutdownNow();
		}
	}

	@Test
	@Timeout(10)
	@DisplayName("DC-2486 회귀: synchronizedMap 로 감싸면 computeIfAbsent 가 진행 중인 동안 clear() 가 블록돼 예외가 안 난다")
	void synchronizedMap_blocksClearUntilComputeIfAbsentFinishes() throws Exception {
		Map<String, StringBuilder> buffers = Collections.synchronizedMap(new HashMap<>());
		buffers.put("existing", new StringBuilder("warm up so the map isn't trivially empty"));
		CountDownLatch mappingEntered = new CountDownLatch(1);
		CountDownLatch displayAttemptedClear = new CountDownLatch(1);

		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			Future<?> readerDone = pool.submit((Callable<Void>) () -> {
				buffers.computeIfAbsent("task-1", k -> {
					mappingEntered.countDown();
					// Display 스레드가 clear() 를 시도하게 둔다 — synchronizedMap 이면 이
					// computeIfAbsent 가 맵의 락을 쥔 채로 돌기 때문에 Display 스레드는 여기서
					// 블록돼 있어야 한다(아래에서 그 사실 자체를 검증한다).
					boolean displayFinishedTooEarly = awaitWithoutFailing(displayAttemptedClear, 300);
					if (displayFinishedTooEarly) {
						fail("synchronizedMap 인데도 clear() 가 computeIfAbsent 완료 전에 끝났다 — 락이 안 걸렸다");
					}
					return new StringBuilder();
				});
				return null;
			});
			Future<?> displayDone = pool.submit((Callable<Void>) () -> {
				awaitOrFail(mappingEntered, "리더 스레드가 시간 안에 computeIfAbsent 매핑 함수에 들어가지 못했다");
				buffers.clear(); // computeIfAbsent 가 끝나 락을 놓을 때까지 여기서 블록된다.
				displayAttemptedClear.countDown();
				return null;
			});

			readerDone.get(5, TimeUnit.SECONDS);
			displayDone.get(5, TimeUnit.SECONDS);
		} finally {
			pool.shutdownNow();
		}
	}

	private static void awaitOrFail(CountDownLatch latch, String timeoutMessage) {
		try {
			if (!latch.await(5, TimeUnit.SECONDS)) {
				fail(timeoutMessage);
			}
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	/** 기다리다 신호가 오면 true, 타임아웃 안에 안 오면(=기대한 대로 블록 중) false. */
	private static boolean awaitWithoutFailing(CountDownLatch latch, long timeoutMillis) {
		try {
			return latch.await(timeoutMillis, TimeUnit.MILLISECONDS);
		} catch (InterruptedException e) {
			throw new IllegalStateException(e);
		}
	}

	private static ExecutionException getExpectingFailure(Future<?> future) throws Exception {
		try {
			future.get(5, TimeUnit.SECONDS);
		} catch (ExecutionException e) {
			return e;
		}
		fail("예외가 나지 않았다 — computeIfAbsent 가 동시 clear() 를 감지하지 못했다");
		throw new IllegalStateException("unreachable");
	}
}
